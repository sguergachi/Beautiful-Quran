import {
  afterAll,
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from 'vitest'
import type { Reciter, SurahContent } from '../../data/models'
import type { AudioPrefetcher } from '../audioPrefetch'
import { wantsGapless5Transport } from '../gaplessPolicy'
import { FakeAudio } from './fakeAudio'
import { PLAYBACK_MESSAGES } from '../playbackErrors'
import { PreparedTimings } from '../../shared/HighlightEngine'
import { highlightFrame, sampleHighlight, suspendHighlight, type HighlightSyncState } from '../../shared/HighlightSync'

let PlayerController: typeof import('../player').PlayerController

const reciter: Reciter = {
  id: 1,
  slug: 'Alafasy_128kbps',
  name: 'Mishary Rashid Alafasy',
  style: 'Murattal',
  hasTimings: true,
}

const content: SurahContent = {
  surah: {
    id: 1,
    nameArabic: '',
    nameTransliteration: 'Al-Fatihah',
    nameTranslation: '',
    revelationPlace: '',
    ayahCount: 3,
  },
  ayahs: [1, 2, 3].map((number) => ({
    surahId: 1,
    number,
    text: '',
    translation: '',
    page: 1,
    words: [],
  })),
}

function instantPrefetcher(): AudioPrefetcher {
  return {
    ensure: vi.fn(async (url: string) => `blob:${url}`),
    resolveSrc: vi.fn((url: string) => `blob:${url}`),
    isWarm: vi.fn(() => true),
    warmSurah: vi.fn(),
    readAhead: vi.fn(),
    pauseWarm: vi.fn(),
    resumeWarm: vi.fn(),
    forget: vi.fn(async () => {}),
  } as unknown as AudioPrefetcher
}

describe('PlayerController event sequences', () => {
  // A player left reciting would run its timers into the next test.
  const live: { stop(): void }[] = []

  beforeAll(async () => {
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('navigator', {})
    const { PlayerController: Real } = await import('../player')
    PlayerController = class extends Real {
      constructor(...args: ConstructorParameters<typeof Real>) {
        super(...args)
        live.push(this)
      }
    }
  })

  beforeEach(() => {
    const raf = vi.fn(() => 1)
    const caf = vi.fn()
    vi.stubGlobal('window', {
      requestAnimationFrame: raf,
      cancelAnimationFrame: caf,
      setTimeout,
      clearTimeout,
    })
    vi.stubGlobal('requestAnimationFrame', raf)
    vi.stubGlobal('cancelAnimationFrame', caf)
  })

  afterEach(() => {
    live.splice(0).forEach((player) => player.stop())
    vi.unstubAllGlobals()
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('navigator', {})
    vi.restoreAllMocks()
  })

  afterAll(() => vi.unstubAllGlobals())

  it('publishes authoritative restart generations while pause, buffer and speed preserve ink', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () => audio.asAudio())
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    const initial = player.getState().inkGeneration!
    player.pause()
    player.setSpeed(1.5)
    audio.emit('waiting')
    expect(player.getState().inkGeneration).toBe(initial)
    player.seekMs(3000)
    expect(player.getState().inkGeneration).toBe(initial + 1)
    expect(player.getState().clockRevision).toBeGreaterThan(0)
    player.seekMs(3000)
    expect(player.getState().inkGeneration).toBe(initial + 2)
    player.pause()
  })

  it.each([1, 2])('restarts V2 highlighting on ayah %i after playback is dismissed', async (ayah) => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () => audio.asAudio())
    const timing = { revision: 1, voiceStartMs: 0, timings: PreparedTimings.prepare([
      { position: 1, startMs: 0, endMs: 1000 },
      { position: 2, startMs: 1000, endMs: 2000 },
    ]) }
    let sync: HighlightSyncState | null = null
    let atNanos = 0
    // Keep V2 alive across the same null-source interval as AppStore.
    const unsubscribe = player.subscribe(state => {
      atNanos += 1e6
      const item = state.nowPlaying
      if (!item) {
        if (sync) sync = suspendHighlight(sync, atNanos)
        return
      }
      sync = sampleHighlight(sync, {
        item: { surah: item.surahId, ayah: item.ayah, reciter: item.reciterId },
        positionMs: state.positionMs, sampledAtNanos: atNanos,
        isPlaying: state.isPlaying, isBuffering: state.isBuffering || state.isPlaying && state.advances === false,
        speed: state.speed, clockRevision: state.clockRevision!, inkGeneration: state.inkGeneration!,
      }, timing)
    })
    try {
      player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
      await player.play()
      player.seekMs(1200)
      player.seekMs(1500)
      const prior = player.getState()
      expect(highlightFrame(sync!, atNanos).active?.position).toBe(2)

      player.stop()
      player.loadSurah(content, reciter, ayah, { quiet: true, warm: false })
      await player.play()
      const frame = highlightFrame(sync!, atNanos)
      expect(frame.item.ayah).toBe(ayah)
      expect(frame.inkGeneration).toBeGreaterThan(prior.inkGeneration!)
      expect(frame.active?.position).toBe(1)
      expect(sync!.suspended).not.toBe(true)
      expect(highlightFrame(sync!, atNanos + 100e6).inkMs).toBeGreaterThan(frame.inkMs)
    } finally {
      unsubscribe()
      player.stop()
    }
  })

  it('keeps play intent separate from actual advancement until the audio element starts', async () => {
    const audio = new FakeAudio()
    audio.readyState = 0
    const player = new PlayerController(instantPrefetcher(), true, null, () => audio.asAudio())
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    const starting = player.play()
    expect(player.getState().isPlaying).toBe(true)
    expect(player.getState().advances).toBe(false)
    audio.readyState = 4
    audio.emit('canplay')
    await starting
    expect(player.getState().advances).toBe(true)
    audio.emit('waiting')
    expect(player.getState().advances).toBe(false)
    audio.emit('playing')
    expect(player.getState().advances).toBe(true)
    player.pause()
    expect(player.getState().advances).toBe(false)
  })

  it('native loop seeking rearms even when background polling missed the clip tail', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () => audio.asAudio())
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    audio.loop = true
    audio.currentTime = 4
    audio.emit('timeupdate')
    const before = player.getState().inkGeneration!
    audio.currentTime = 0
    audio.emit('seeking')
    expect(player.getState().inkGeneration).toBe(before + 1)
    expect(player.getState().positionMs).toBe(0)
    player.seekMs(2000)
    const explicit = player.getState().inkGeneration
    audio.emit('seeking')
    expect(player.getState().inkGeneration).toBe(explicit)
    player.pause()
  })

  it('dismisses an error without changing the verse or playback, then reports another failure', () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    audio.emit('error')
    const failed = player.getState()
    expect(failed.error).not.toBeNull()

    player.clearError()
    expect(player.getState()).toEqual({ ...failed, error: null })
    expect(audio.play).not.toHaveBeenCalled()

    audio.emit('error')
    expect(player.getState().error).toBe(failed.error)
  })

  it('does not resume when pause wins while play is waiting for canplay', async () => {
    const audio = new FakeAudio()
    audio.readyState = 0
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })

    const pendingPlay = player.play()
    expect(player.getState()).toMatchObject({
      isPlaying: true,
      isBuffering: true,
    })
    player.pause()
    audio.emit('canplay')
    await pendingPlay

    expect(player.getState()).toMatchObject({
      isPlaying: false,
      isBuffering: false,
    })
    expect(audio.play).not.toHaveBeenCalled()
  })

  it('resumes mid-ayah after pause without rewinding the clip', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    audio.currentTime = 4.2
    player.pause()
    expect(player.getState()).toMatchObject({ isPlaying: false })

    await player.play()
    expect(player.getState()).toMatchObject({ isPlaying: true })
    expect(audio.currentTime).toBeCloseTo(4.2, 5)
    expect(audio.play).toHaveBeenCalledTimes(2)
  })

  it('keeps Gapless-5 off at non-1× even when the join preference is on', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.setSpeed(0.75)
    await player.setGapless5Enabled(true)
    expect(player.isGapless5Enabled()).toBe(false)
    expect(player.getState().speed).toBe(0.75)

    player.setSpeed(1)
    // Preference is on and speed is 1× — may enable after the module loads, or
    // stay off if Gapless-5 fails in this test environment. Non-1× must stay off.
    await vi.waitFor(() => {
      // Either gapless loaded at 1× or failed cleanly; never stuck mid-swap.
      expect(player.getState().speed).toBe(1)
    })
    player.setSpeed(1.25)
    await vi.waitFor(() => expect(player.isGapless5Enabled()).toBe(false))
  })

  it('leaves Gapless-5 when a range-sourced reciter loads', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    const internal = player as unknown as {
      gapless5Enabled: boolean
      gapless5: { dispose: ReturnType<typeof vi.fn>; clear: ReturnType<typeof vi.fn> } | null
    }
    const backend = { dispose: vi.fn(), clear: vi.fn() }
    internal.gapless5Enabled = true
    internal.gapless5 = backend
    player.loadSurah(content, { ...reciter, id: 20, slug: 'Tawfeek_As-Sawaigh_128kbps', rangeSourced: true })
    expect(player.isGapless5Enabled()).toBe(false)
    // Silenced but kept: the library never frees an instance.
    expect(backend.clear).toHaveBeenCalled()
    expect(backend.dispose).not.toHaveBeenCalled()
  })

  it('keeps a saved non-1× rate after the first loadActive (not only after cycling)', async () => {
    const audio = new FakeAudio()
    // Browser-like: load() re-seeds playbackRate from defaultPlaybackRate.
    audio.load.mockImplementation(() => {
      audio.playbackRate = audio.defaultPlaybackRate
    })
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    // Preference applied before any clip is loaded (boot path).
    player.setSpeed(0.75)
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()

    expect(player.getState().speed).toBe(0.75)
    expect(audio.defaultPlaybackRate).toBe(0.75)
    expect(audio.playbackRate).toBe(0.75)
  })

  it('ignores a stale pause event from the retired element after a join', async () => {
    const created: FakeAudio[] = []
    const player = new PlayerController(
      instantPrefetcher(),
      false,
      null,
      () => {
        const audio = new FakeAudio()
        created.push(audio)
        return audio.asAudio()
      },
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await vi.waitFor(() => expect(created[1]?.src).toContain('001002.mp3'))
    await player.play()
    await player.next()

    expect(player.getState()).toMatchObject({ isPlaying: true })
    created[0]!.emit('pause')
    expect(player.getState()).toMatchObject({ isPlaying: true })
  })

  it('suppresses multiple pause events during an autoplay src swap', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    expect(player.getState().isPlaying).toBe(true)

    // Next ayah must wait for canplay so play/playing do not clear suppress yet.
    audio.readyState = 0
    const advancing = player.next()
    // playIndex is async (ensure + load); wait until suppress is armed.
    await vi.waitFor(() => expect(player.getState().isBuffering).toBe(true))
    // loadActive already emitted one pause; extra pause events during the
    // swap must not clear isPlaying.
    audio.emit('pause')
    audio.emit('pause')
    expect(player.getState().isPlaying).toBe(true)

    audio.readyState = 4
    audio.emit('canplay')
    await advancing
    expect(player.getState().isPlaying).toBe(true)
  })

  it('retries silent-stall recovery before hard-stopping', async () => {
    vi.useFakeTimers()
    const audio = new FakeAudio()
    let playCalls = 0
    audio.play.mockImplementation(async () => {
      playCalls++
      if (playCalls === 1) {
        // Initial user play succeeds.
        audio.paused = false
        audio.emit('play')
        audio.emit('playing')
        return
      }
      // Recovery attempts fail.
      throw new Error('NotAllowedError')
    })

    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    expect(player.getState().isPlaying).toBe(true)

    audio.currentTime = 2
    const recovery = (
      player as unknown as { recoverSilentStall(): Promise<void> }
    ).recoverSilentStall()
    await vi.runAllTimersAsync()
    await recovery

    expect(player.getState().isPlaying).toBe(false)
    expect(player.getState().error).toBe(PLAYBACK_MESSAGES.stalled)
    expect(playCalls).toBeGreaterThanOrEqual(3)
    vi.useRealTimers()
  })

  it("does not publish the old clip's position under the next verse while its clip loads", async () => {
    const audio = new FakeAudio()
    const prefetcher = instantPrefetcher()
    const player = new PlayerController(prefetcher, true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()

    // The next clip is slow to arrive.
    let arrive: (src: string) => void = () => {}
    vi.mocked(prefetcher.ensure).mockImplementationOnce(
      () =>
        new Promise<string>((resolve) => {
          arrive = resolve
        }),
    )
    audio.currentTime = 4.5
    audio.ended = true
    audio.emit('ended')
    await vi.waitFor(() => expect(player.getState().nowPlaying?.ayah).toBe(2))

    // The element still holds verse 1, 4.5 s in. That is not verse 2's time.
    audio.emit('timeupdate')
    expect(player.getState()).toMatchObject({
      nowPlaying: { ayah: 2 },
      positionMs: 0,
    })

    audio.ended = false
    audio.currentTime = 0
    arrive('blob:next')
    await vi.waitFor(() => expect(audio.play).toHaveBeenCalledTimes(2))
    audio.currentTime = 0.3
    audio.emit('timeupdate')
    expect(player.getState()).toMatchObject({
      nowPlaying: { ayah: 2 },
      positionMs: 300,
    })
  })

  it('advances on natural ended when gapless path is not used', async () => {
    const audio = new FakeAudio()
    const player = new PlayerController(instantPrefetcher(), true, null, () =>
      audio.asAudio(),
    )
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    const ayahBefore = player.getState().nowPlaying?.ayah
    audio.ended = true
    audio.emit('ended')
    await vi.waitFor(() => {
      expect(player.getState().nowPlaying?.ayah).not.toBe(ayahBefore)
    })
    expect(player.getState().isPlaying).toBe(true)
  })
})

describe('wantsGapless5Transport', () => {
  it('is only true when preferred and speed is exactly 1×', () => {
    expect(wantsGapless5Transport(true, 1)).toBe(true)
    expect(wantsGapless5Transport(true, 0.75)).toBe(false)
    expect(wantsGapless5Transport(true, 1.25)).toBe(false)
    expect(wantsGapless5Transport(true, 1.5)).toBe(false)
    expect(wantsGapless5Transport(false, 1)).toBe(false)
  })
})

// Exercise the actual controller callbacks without loading a browser-only UMD
// transport. Every subscriber must receive a coherent verse/clock pair.
describe('gapless verse-clock publication', () => {
  it('publishes the new verse, position and duration in one notification', async () => {
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('navigator', {})
    const { PlayerController } = await import('../player')
    const p = new PlayerController(instantPrefetcher(), true, null, () =>
      new FakeAudio().asAudio(),
    )
    p.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    const internal = p as unknown as {
      gapless5Enabled: boolean
      createGapless5Backend(): {
        handlers: { onTime(ms: number, duration: number, index: number): void }
      }
    }
    internal.gapless5Enabled = true
    const states: unknown[] = []
    const unsubscribe = p.subscribe((s) => states.push(s))
    states.length = 0
    internal.createGapless5Backend().handlers.onTime(24, 4100, 1)
    expect(states).toHaveLength(1)
    expect(states[0]).toMatchObject({
      nowPlaying: { ayah: 2 },
      positionMs: 24,
      durationMs: 4100,
    })
    unsubscribe()
    vi.unstubAllGlobals()
  })
})

describe('repeat sheet playback application', () => {
  afterEach(() => vi.unstubAllGlobals())
  async function fixture(start: number, playing: boolean, ayah: number) {
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('navigator', {})
    const { PlayerController } = await import('../player')
    const p = new PlayerController(instantPrefetcher(), true, null, () => new FakeAudio().asAudio())
    p.loadSurah(content, reciter, start, { quiet: true, warm: false })
    const internal = p as unknown as {
      state: import('../player').PlayerState
      playlist: { ayah: number; url: string }[]
      index: number
      playIndex: ReturnType<typeof vi.fn>
      gapless5Enabled: boolean
      gapless5: { goto: ReturnType<typeof vi.fn>; getDurationMs: () => number; isPlaying: () => boolean; isAdvancing: () => boolean; getOutputLatencyMs: () => number }
      createGapless5Backend(): { handlers: { onFinishedAll(): void } }
    }
    internal.state = { ...p.getState(), nowPlaying: { surahId: 1, reciterId: 1, ayah }, isPlaying: playing, positionMs: 432 }
    internal.index = internal.playlist.findIndex(item => item.ayah === ayah)
    internal.playIndex = vi.fn(async () => {})
    return { p, internal }
  }
  it('keeps an in-range live utterance at its position', async () => {
    const { p, internal } = await fixture(1, true, 2)
    await p.applyRepeat('range', { first: 1, last: 3 })
    expect(internal.playIndex).not.toHaveBeenCalled()
    expect(p.getState()).toMatchObject({ positionMs: 432, repeatRange: { first: 1, last: 3 } })
  })
  it('does not reload a live range already present in a truncated playlist', async () => {
    const { p, internal } = await fixture(2, true, 2)
    await p.applyRepeat('range', { first: 2, last: 3 })
    expect(internal.playIndex).not.toHaveBeenCalled()
    expect(p.getState().positionMs).toBe(432)
  })
  it('abandons an old position restore after a newer repeat choice', async () => {
    const { p, internal } = await fixture(3, false, 3)
    let finish!: () => void
    internal.playIndex = vi.fn(() => new Promise<void>(resolve => { finish = resolve }))
    const seek = vi.spyOn(p, 'seekMs')
    const pending = p.applyRepeat('surah', null)
    await p.applyRepeat('off', null)
    finish()
    await pending
    expect(seek).not.toHaveBeenCalled()
    expect(p.getState().repeatMode).toBe('off')
  })
  it('rebuilds a truncated playlist for a whole-chapter loop', async () => {
    const { p, internal } = await fixture(3, false, 3)
    await p.applyRepeat('surah', null)
    expect(internal.playlist.map(item => item.ayah)).toEqual([1, 2, 3])
    expect(internal.playIndex).toHaveBeenCalledWith(2, false, { fadeIn: false, startMs: 432 })
    expect(p.getState().repeatMode).toBe('surah')
  })
  it('starts from the range beginning when playback is outside it', async () => {
    const { p, internal } = await fixture(1, true, 1)
    await p.applyRepeat('range', { first: 2, last: 3 })
    expect(internal.playIndex).toHaveBeenCalledWith(1, true, { fadeIn: false, startMs: 0 })
  })
  it('wraps a range ending at the final clip, including a single final ayah', async () => {
    const { p, internal } = await fixture(1, true, 3)
    internal.gapless5Enabled = true
    internal.gapless5 = { goto: vi.fn(), getDurationMs: () => 4000, isPlaying: () => true, isAdvancing: () => true, getOutputLatencyMs: () => 0 }
    internal.state = { ...internal.state, repeatMode: 'range', repeatRange: { first: 3, last: 3 } }
    internal.createGapless5Backend().handlers.onFinishedAll()
    expect(internal.gapless5.goto).toHaveBeenCalledWith(2, true)
    expect(p.getState()).toMatchObject({ nowPlaying: { ayah: 3 }, isPlaying: true, positionMs: 0 })
  })
})

describe('changing speed, chapter and place', () => {
  beforeEach(() => {
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('navigator', {})
    vi.stubGlobal('window', { requestAnimationFrame: () => 1, cancelAnimationFrame() {}, setTimeout, clearTimeout })
  })
  // A player left reciting would run its timers into the next test.
  let live: { stop(): void } | undefined
  afterEach(() => {
    live?.stop()
    vi.unstubAllGlobals()
  })

  async function setup(prefetcher = instantPrefetcher()) {
    const { PlayerController } = await import('../player')
    const audio = new FakeAudio()
    const player = new PlayerController(prefetcher, true, null, () => audio.asAudio())
    live = player
    let loadModule!: () => void
    let ready = false
    const backend = {
      preloadModule: vi.fn(() => new Promise<void>((resolve) => { loadModule = resolve })),
      isReady: () => ready, bootSync: () => (ready = true), resumeContext: async () => {},
      syncPlaylist: vi.fn(), applyRepeat: vi.fn(), setSpeed: vi.fn(), startAt: vi.fn(), goto: vi.fn(),
      play: vi.fn(), pause: vi.fn(), clear: vi.fn(), seekMs: vi.fn(), currentFailed: () => false,
      isPlaying: () => true, isAdvancing: () => true, getOutputLatencyMs: () => 0, getIndex: () => 0, getPositionMs: () => 0, getDurationMs: () => 4000,
    }
    const internal = player as unknown as {
      createGapless5Backend: () => unknown
      transportChain: Promise<void>
    }
    const handlersOf = internal.createGapless5Backend.bind(player) as () => { handlers: { onFinishedAll(): void } }
    internal.createGapless5Backend = () => backend
    const settle = async () => { await Promise.resolve(); loadModule?.(); await internal.transportChain }
    return { player, audio, backend, settle, internal, handlersOf }
  }

  it('honours a speed chosen while the 1x transport was loading', async () => {
    const { player, audio, backend, settle } = await setup()
    player.setSpeed(1.25)
    void player.setGapless5Enabled(true)
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    player.setSpeed(1)
    await Promise.resolve()
    player.setSpeed(1.5)
    await settle()
    expect(player.getState()).toMatchObject({ speed: 1.5, isPlaying: true })
    expect(player.isGapless5Enabled()).toBe(false)
    expect(audio.playbackRate).toBe(1.5)
    expect(backend.goto).not.toHaveBeenCalled()
  })

  it('keeps a pause, and the verse gone to, made while the 1x transport was loading', async () => {
    const { player, audio, backend, settle } = await setup()
    player.setSpeed(1.25)
    void player.setGapless5Enabled(true)
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    player.setSpeed(1)
    await player.seekToAyah(3, 700)
    player.pause()
    await settle()
    expect(player.isGapless5Enabled()).toBe(true)
    expect(backend.goto).toHaveBeenLastCalledWith(2, false)
    expect(backend.startAt).toHaveBeenLastCalledWith(700)
    expect(player.getState()).toMatchObject({ isPlaying: false, nowPlaying: { ayah: 3 } })
    // The parked element's late events no longer speak for playback.
    audio.emit('play')
    expect(player.getState().isPlaying).toBe(false)
  })

  it('stops the old chapter when another is opened', async () => {
    const { player } = await setup()
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    player.loadSurah(content, reciter, 2, { quiet: true, warm: false })
    expect(player.getState().isPlaying).toBe(false)
  })

  it('plays the verse that was asked for when Play follows a pause during its download', async () => {
    const prefetcher = instantPrefetcher()
    const { player, audio } = await setup(prefetcher)
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    vi.mocked(prefetcher.isWarm).mockReturnValue(false)
    vi.mocked(prefetcher.ensure).mockImplementationOnce(() => new Promise(() => {}))
    void player.seekToAyah(3)
    // The verse left behind falls silent while the new one downloads.
    expect(audio.src).toMatch(/^data:audio\/wav/)
    player.pause()
    expect(audio.paused).toBe(true)
    await player.play()
    expect(audio.src).toContain('001003')
  })

  it('reports a chapter that played out, not one that was paused', async () => {
    const { player, audio } = await setup()
    player.loadSurah(content, reciter, 3, { quiet: true, warm: false })
    await player.play()
    player.pause()
    expect(player.getState().finishedSurahId).toBeNull()
    await player.play()
    audio.ended = true
    audio.emit('pause')
    audio.emit('ended')
    await vi.waitFor(() => expect(player.getState().finishedSurahId).toBe(1))
    expect(player.getState().isPlaying).toBe(false)
    await player.play()
    expect(player.getState().finishedSurahId).toBeNull()
  })

  it('returns to the verse a repeat turned from, once', async () => {
    const { player, audio } = await setup()
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.applyRepeat('range', { first: 1, last: 2 })
    await player.next()
    expect(player.getState().nowPlaying?.ayah).toBe(2)
    audio.ended = true
    audio.emit('ended')
    await vi.waitFor(() => expect(player.getState().nowPlaying?.ayah).toBe(1))
    audio.currentTime = 0
    await player.prev()
    expect(player.getState().nowPlaying?.ayah).toBe(2)
    expect(player.consumeRepeatBackAyah()).toBeNull()
  })

  it('repeats a chapter without its basmalah once that has been heard', async () => {
    const { player, internal, handlersOf } = await setup()
    const two = { ...content, surah: { ...content.surah, id: 2 }, ayahs: content.ayahs.map(a => ({ ...a, surahId: 2 })) }
    player.loadSurah(two, reciter, 1, { quiet: true, warm: false })
    await player.play()
    player.setRepeatMode('surah')
    const live = internal as unknown as { index: number; playlist: unknown[]; gapless5Enabled: boolean; gapless5: unknown }
    const goto = vi.fn()
    live.index = live.playlist.length - 1
    live.gapless5Enabled = true
    live.gapless5 = { clear() {}, goto, getDurationMs: () => 1, isPlaying: () => true, isAdvancing: () => true, getOutputLatencyMs: () => 0 }
    handlersOf().handlers.onFinishedAll()
    expect(goto).toHaveBeenCalledWith(1, true)
  })

  it('recites a clip fetched again after the first copy failed to start', async () => {
    const { player, audio } = await setup()
    audio.readyState = 0
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    void player.playLoadedFromAyah(2)
    await vi.waitFor(() => expect(audio.src).toContain('001002'))
    Object.assign(audio, { error: { code: 4 } })
    audio.emit('error')
    audio.readyState = 4
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(player.getState()).toMatchObject({ isPlaying: true, error: null, nowPlaying: { ayah: 2 } })
    expect(audio.paused).toBe(false)
  })

  it('fetches a clip again, once, when the browser cannot decode it', async () => {
    const prefetcher = instantPrefetcher()
    const { player, audio } = await setup(prefetcher)
    player.loadSurah(content, reciter, 1, { quiet: true, warm: false })
    await player.play()
    Object.assign(audio, { error: { code: 3 } })
    audio.emit('error')
    await vi.waitFor(() => expect(audio.play).toHaveBeenCalledTimes(2))
    expect(prefetcher.forget).toHaveBeenCalledTimes(1)
    expect(player.getState().error).toBeNull()
    audio.emit('error')
    expect(player.getState().error).not.toBeNull()
  })
})

describe('a phone reciting with its screen locked', () => {
  beforeEach(() => {
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('navigator', {})
    vi.stubGlobal('document', { visibilityState: 'hidden' })
    vi.stubGlobal('window', { requestAnimationFrame: () => 1, cancelAnimationFrame() {}, setTimeout, clearTimeout })
  })
  // A player left reciting would run its timers into the next test.
  let live: { stop(): void } | undefined
  afterEach(() => {
    live?.stop()
    vi.unstubAllGlobals()
  })

  async function reciting(prefetcher = instantPrefetcher(), from = 1) {
    const { PlayerController } = await import('../player')
    const audio = new FakeAudio()
    const player = new PlayerController(prefetcher, true, null, () => audio.asAudio(), true)
    live = player
    await player.setGapless5Enabled(true)
    player.loadSurah(content, reciter, from, { quiet: true, warm: false })
    await player.play()
    return { player, audio }
  }
  const at = (audio: FakeAudio, seconds: number) => {
    audio.currentTime = seconds
    audio.emit('timeupdate')
  }

  it('uses the media element at 1x whatever the join preference', async () => {
    const { player } = await reciting()
    expect(player.getState()).toMatchObject({ speed: 1, isPlaying: true })
    expect(player.isGapless5Enabled()).toBe(false)
  })

  it('moves on just before the clip would end, asking to play at once', async () => {
    const { player, audio } = await reciting()
    const calls = audio.play.mock.calls.length
    at(audio, 9)
    audio.readyState = 0
    at(audio, 9.96)
    await vi.waitFor(() => expect(audio.src).toContain('001002'))
    // Before the new clip can play: iOS would refuse a later request.
    expect(audio.play.mock.calls.length).toBe(calls + 1)
    expect(audio.src).toMatch(/^blob:/)
    audio.readyState = 4
    audio.emit('canplay')
    expect(player.getState()).toMatchObject({ isPlaying: true, nowPlaying: { ayah: 2 } })
  })

  it('takes a clip that looped before anyone looked as ended', async () => {
    const { player, audio } = await reciting()
    expect(audio.loop).toBe(true)
    at(audio, 9)
    audio.currentTime = 0.02
    audio.emit('seeking')
    await vi.waitFor(() => expect(player.getState().nowPlaying?.ayah).toBe(2))
  })

  it('repeats a verse in place rather than moving on at its end', async () => {
    const { player, audio } = await reciting()
    player.setRepeatMode('ayah')
    at(audio, 9.97)
    audio.currentTime = 0.02
    audio.emit('seeking')
    await Promise.resolve()
    expect(player.getState().nowPlaying?.ayah).toBe(1)
  })

  it('sounds silence while a verse is still downloading, then recites it', async () => {
    const prefetcher = instantPrefetcher()
    const { player, audio } = await reciting(prefetcher)
    let arrive!: (src: string) => void
    vi.mocked(prefetcher.isWarm).mockReturnValue(false)
    vi.mocked(prefetcher.ensure).mockImplementation((url) => new Promise((resolve) => {
      if (url.includes('001002')) arrive = resolve
    }))
    at(audio, 9.96)
    expect(audio.src).toMatch(/^data:audio/)
    expect(audio.paused).toBe(false)
    expect(player.getState()).toMatchObject({ isPlaying: true, isBuffering: true })
    vi.mocked(prefetcher.isWarm).mockReturnValue(true)
    arrive('blob:001002')
    await vi.waitFor(() => expect(audio.src).toBe('blob:001002'))
    expect(audio.paused).toBe(false)
  })

  it('holds the session open for the next chapter, and closes it when none follows', async () => {
    const { player, audio } = await reciting(instantPrefetcher(), 3)
    player.setPlaysOn(true)
    at(audio, 9.96)
    await vi.waitFor(() => expect(player.getState().finishedSurahId).toBe(1))
    expect(audio.src).toMatch(/^data:audio/)
    const next = { ...content, surah: { ...content.surah, id: 2 } }
    player.loadSurah(next, reciter, 1, { quiet: true, warm: false })
    await Promise.resolve()
    expect(audio.paused).toBe(false)
    await player.play()
    expect(audio.src).toContain('/001001') // the basmalah lead-in clip
    player.setPlaysOn(false)
    await player.seekToAyah(3)
    at(audio, 9.96)
    await vi.waitFor(() => expect(player.getState().isPlaying).toBe(false))
    expect(audio.paused).toBe(true)
  })

  it('recites the last verse again when Play follows a finished chapter', async () => {
    const { player, audio } = await reciting(instantPrefetcher(), 3)
    at(audio, 9.96)
    await vi.waitFor(() => expect(player.getState().finishedSurahId).toBe(1))
    expect(audio.paused).toBe(true)
    const loads = audio.load.mock.calls.length
    await player.play()
    expect(audio.load.mock.calls.length).toBe(loads + 1)
    expect(audio.paused).toBe(false)
    expect(player.getState()).toMatchObject({ isPlaying: true, positionMs: 0, nowPlaying: { ayah: 3 } })
  })
})

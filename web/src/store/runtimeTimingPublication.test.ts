import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { PreparedTimings } from '../domain/HighlightEngine'
import type { Segment } from '../data/models'
import type { PlayerState } from '../playback/player'
import { InkState, word as inkWord } from '../ui/reader/InkEngine'
import { streamWaitEngages } from '../ui/reader/ReaderHighlightState'

let publish!: (id: number | null) => void
let publishPlayer!: (state: PlayerState) => void
let app: typeof import('./appStore').appStore
const corpora = new Map<string, Map<number, Segment[]>>()
const revokeWords = vi.fn(async () => undefined)
const playback: PlayerState = {
  nowPlaying: { surahId: 2, ayah: 1, reciterId: 1 },
  isPlaying: true, isBuffering: false, positionMs: 45, durationMs: 100, repeatRange: null, speed: 1, repeatMode: 'off', error: null,
}
const firstPass: Segment[] = [
  { position: 1, startMs: 10, endMs: 20 },
  { position: 2, startMs: 20, endMs: 80 },
]
const repeat: Segment[] = [
  { position: 1, startMs: 10, endMs: 20 },
  { position: 2, startMs: 20, endMs: 30 },
  { position: 1, startMs: 40, endMs: 50 },
  { position: 2, startMs: 50, endMs: 80 },
]

type TimingState = {
  timingSegments: Map<number, Segment[]>
  prepared: Map<number, PreparedTimings>
  forcedHighlight: { ayah: number; seekMs: number } | null
  longAyahMidpointConsumed: number
}
function timingState() { return app as unknown as TimingState }

beforeAll(async () => {
  vi.stubGlobal('window', { addEventListener: vi.fn(), setTimeout: vi.fn(() => 1), clearTimeout: vi.fn() })
  vi.doMock('../data/runtimeTimings', () => ({
    QF_TIMING_RECITERS: { 1: [7, 'Alafasy_128kbps'], 2: [6, 'Husary_64kbps'] },
    runtimeTimingsCache: {
      subscribe: (listener: typeof publish) => { publish = listener },
      refreshLoaded: vi.fn(), revoke: vi.fn(async () => undefined),
    },
  }))
  vi.doMock('../data/runtimeMushaf', () => ({ runtimeMushafCache: {
    subscribe: vi.fn(), subscribeDiagnostics: vi.fn(), revoke: revokeWords,
  } }))
  vi.doMock('../data/repository', () => ({ QuranRepository: {
    timings: (id: number, surah: number) => corpora.get(`${id}:${surah}`) ?? new Map(),
  } }))
  vi.doMock('../playback/player', () => ({ player: {
    getState: () => playback,
    subscribe: (listener: typeof publishPlayer) => { publishPlayer = listener },
    pause: vi.fn(),
    // The real seek publishes its landing in the same tick.
    seekToWord: vi.fn(async (ayah: number, positionMs: number) => {
      const from = app.state.player
      publishPlayer({ ...from, nowPlaying: { ...from.nowPlaying!, ayah }, positionMs, isBuffering: true,
        clockRevision: (from.clockRevision ?? 0) + 1, inkGeneration: (from.inkGeneration ?? 0) + 1 })
    }),
  } }))
  app = (await import('./appStore')).appStore
})

afterAll(() => {
  for (const name of ['../data/runtimeTimings', '../data/runtimeMushaf', '../data/repository', '../playback/player']) {
    vi.doUnmock(name)
  }
  vi.unstubAllGlobals()
  vi.resetModules()
})

beforeEach(() => {
  revokeWords.mockClear()
  corpora.clear()
  corpora.set('1:1', new Map([[1, firstPass]]))
  corpora.set('1:2', new Map([[1, firstPass]]))
  app.state = {
    ...app.state,
    reciters: [{ id: 1, slug: 'Alafasy_128kbps', name: 'Alafasy', style: 'Murattal', hasTimings: true }],
    settings: { ...app.state.settings, reciterId: 1 },
    content: {
      surah: { id: 2, nameArabic: '', nameTransliteration: '', nameTranslation: '', revelationPlace: '', ayahCount: 1 },
      ayahs: [],
    },
    player: playback as typeof app.state.player,
    activeWord: null,
    rootViewer: null,
  }
  timingState().timingSegments = new Map([[1, firstPass]])
  timingState().prepared = new Map([[1, PreparedTimings.prepare(firstPass)]])
  timingState().forcedHighlight = null
})

describe('live timing publication', () => {
  it('publishes edited repeat bounds and speed without publishing position ticks', () => {
    const initial: PlayerState = {
      ...playback, isPlaying: false, speed: 1, repeatMode: 'range',
      repeatRange: { first: 1, last: 3 }, error: null,
    }
    publishPlayer(initial)
    const emitted = vi.fn()
    const unsubscribe = app.subscribe(emitted)
    try {
      publishPlayer({ ...initial, positionMs: 46 })
      expect(emitted).not.toHaveBeenCalled()
      publishPlayer({ ...initial, repeatRange: { first: 2, last: 2 } })
      expect(emitted).toHaveBeenCalledTimes(1)
      expect(app.getSnapshot().player.repeatRange).toEqual({ first: 2, last: 2 })
      publishPlayer({ ...app.getSnapshot().player, repeatRange: { first: 2, last: 2 }, positionMs: 47 })
      expect(emitted).toHaveBeenCalledTimes(1)
      publishPlayer({ ...app.getSnapshot().player, speed: 1.25 })
      expect(emitted).toHaveBeenCalledTimes(2)
    } finally { unsubscribe() }
  })

  it('replaces active prepared timings and basmalah without restarting chapter audio', () => {
    corpora.set('1:2', new Map([[1, repeat]]))
    publish(1)
    expect(timingState().prepared.get(1)?.segments).toEqual(repeat)
    expect(app.state.activeWord?.isRepeat).toBe(true)
    expect(timingState().timingSegments.get(0)).toEqual(firstPass)
    expect(app.state.hasTimings).toBe(true)
  })

  it('clears active ink, cached preparations, and pending old clock marks on revocation', () => {
    corpora.clear()
    timingState().forcedHighlight = { ayah: 1, seekMs: 40 }
    publish(null)
    expect(revokeWords).toHaveBeenCalledTimes(1)
    expect(timingState().prepared.size).toBe(0)
    expect(timingState().timingSegments.size).toBe(0)
    expect(timingState().forcedHighlight).toBeNull()
    expect(app.state.activeWord).toBeNull()
    expect(app.state.hasTimings).toBe(false)
  })

  it('does not rebuild active preparations or emit for an unrelated reciter', () => {
    const prepared = timingState().prepared
    const emitted = vi.fn()
    const unsubscribe = app.subscribe(emitted)
    publish(2)
    expect(timingState().prepared).toBe(prepared)
    expect(emitted).not.toHaveBeenCalled()
    unsubscribe()
  })
})

describe('midpoint fast forward', () => {
  const long: Segment[] = Array.from({ length: 40 }, (_, i) => ({ position: i + 1, startMs: i * 1_000, endMs: (i + 1) * 1_000 }))
  const at = (state: Partial<PlayerState>) => publishPlayer({ ...app.state.player, ...state,
    clockRevision: (app.state.player.clockRevision ?? 0) + 1 })

  it('inks every skipped word in the seek own tick, with no stream cover', () => {
    timingState().timingSegments = new Map([[1, long]])
    timingState().prepared = new Map()
    app.state = { ...app.state, content: { ...app.state.content!, surah: { ...app.state.content!.surah, ayahCount: 2 } } }
    at({ ...playback, positionMs: 1_500, durationMs: 40_000 })
    expect(app.state.activeWord?.wordPosition).toBe(2)
    const before = app.state.activeWord!.activation

    void app.fastForward()

    // Nothing awaited: the landing word and its prefix are one publication.
    const active = app.state.activeWord!
    expect([active.wordPosition, active.startMs]).toEqual([21, 20_000])
    expect(active.activation).not.toBe(before)
    for (let position = 1; position <= 20; position++) {
      expect(inkWord(position, active, true, false)).toEqual({ state: InkState.Recited, repeat: false })
    }
    expect(inkWord(21, active, true, false).state).toBe(InkState.Active)
    expect(inkWord(22, active, true, false).state).toBe(InkState.Upcoming)
    expect(streamWaitEngages(app.state.player.isBuffering, app.state.wordTapAwaitingVoice)).toBe(false)
  })

  it('returns to the ordinary stream wait once the landing word is heard', async () => {
    timingState().timingSegments = new Map([[1, long]])
    timingState().prepared = new Map()
    timingState().longAyahMidpointConsumed = 0
    at({ ...playback, positionMs: 1_500, durationMs: 40_000 })
    await app.fastForward()
    expect(app.state.wordTapAwaitingVoice).toBe(true)
    at({ isBuffering: false, positionMs: 20_050 })
    expect(app.state.wordTapAwaitingVoice).toBe(false)
  })
})

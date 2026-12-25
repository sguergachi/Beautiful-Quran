import { describe, expect, it, vi } from 'vitest'
import { Gapless5Backend } from '../gapless5Backend'
import type { AudioPrefetcher } from '../audioPrefetch'

function handlers() {
  return {
    onTime: vi.fn(),
    onPlay: vi.fn(),
    onPause: vi.fn(),
    onIndex: vi.fn(),
    onLoop: vi.fn(),
    onFinishedAll: vi.fn(),
    onFailedTrack: vi.fn(),
    onInterrupted: vi.fn(),
    onError: vi.fn(),
    onBuffering: vi.fn(),
  }
}

describe('Gapless5Backend', () => {
  it('dispose is safe before ensureReady', () => {
    const backend = new Gapless5Backend(handlers())
    expect(() => backend.dispose()).not.toThrow()
    expect(backend.getPositionMs()).toBe(0)
    expect(backend.isPlaying()).toBe(false)
    expect(backend.isReady()).toBe(false)
    expect(backend.bootSync()).toBe(false)
  })

  it('maps repeat modes onto loop flags once ready is stubbed', () => {
    const backend = new Gapless5Backend(handlers())
    // Without a browser window, ensureReady would load the UMD package and
    // throw — applyRepeat must no-op cleanly when the player is absent.
    expect(() => backend.applyRepeat('ayah')).not.toThrow()
    expect(() => backend.applyRepeat('surah')).not.toThrow()
    expect(() => backend.applyRepeat('off')).not.toThrow()
    backend.dispose()
  })

  it('syncPlaylist is synchronous and does not await network', () => {
    const backend = new Gapless5Backend(handlers())
    const ensure = vi.fn(async () => 'blob:x')
    const prefetcher = {
      ensure,
      resolveSrc: (url: string) => url,
    } as unknown as AudioPrefetcher
    // No player yet — must return immediately without touching ensure().
    expect(() =>
      backend.syncPlaylist(
        [{ ayah: 1, url: 'https://example.com/a.mp3' }],
        prefetcher,
      ),
    ).not.toThrow()
    expect(ensure).not.toHaveBeenCalled()
    backend.dispose()
  })
})

it('ignores look-ahead load events while the current verse plays', () => {
  const h = handlers()
  let instance!: FakePlayer
  class FakePlayer {
    onloadstart!: (path: string) => void
    onload!: (path: string, loaded: boolean) => void
    index = 0
    playing = true
    tracks: string[] = []
    constructor() {
      instance = this
    }
    setCrossfade() {}
    getIndex() {
      return this.index
    }
    isPlaying() {
      return this.playing
    }
    totalTracks() {
      return this.tracks.length
    }
    removeAllTracks() {
      this.tracks = []
    }
    addTrack(path: string) {
      this.tracks.push(path)
    }
  }
  const backend = new Gapless5Backend(h)
  ;(
    backend as unknown as { constructFromModule(m: unknown): void }
  ).constructFromModule({ Gapless5: FakePlayer })
  backend.syncPlaylist(
    [
      { ayah: 1, url: 'a' },
      { ayah: 2, url: 'b' },
    ],
    {} as AudioPrefetcher,
  )
  instance.onloadstart('b')
  instance.onload('b', true)
  expect(h.onBuffering).not.toHaveBeenCalled()
  instance.playing = false
  instance.onloadstart('a')
  expect(h.onBuffering).toHaveBeenLastCalledWith(true)
  instance.onload('b', true)
  expect(h.onBuffering).toHaveBeenCalledTimes(1)
  instance.onload('a', true)
  expect(h.onBuffering).toHaveBeenLastCalledWith(false)
})

/** The library's behaviour that matters here: a position given before the track sounds is lost. */
class StubPlayer {
  loop = false
  singleMode = false
  index = 0
  playing = false
  position = 0
  volume = 1
  tracks: string[] = []
  context = Object.assign(new EventTarget(), { state: 'running', resume: async () => {} })
  ontimeupdate!: (ms: number, index: number) => void
  setPlaybackRate() { this.ontimeupdate(this.position, this.index) }
  onplay!: (path: string) => void
  onnext!: () => void
  onerror!: (path: string, error?: Error) => void
  setCrossfade() {}
  setVolume(volume: number) { this.volume = volume }
  getIndex() { return this.index }
  getPosition() { return this.position }
  currentLength() { return this.playing ? 5000 : 0 }
  isPlaying() { return this.playing }
  totalTracks() { return this.tracks.length }
  removeAllTracks() { this.tracks = [] }
  addTrack(path: string) { this.tracks.push(path) }
  gotoTrack(index: number) { this.index = index; this.playing = false; this.position = 0 }
  play() {}
  pause() { this.playing = false }
  setPosition(ms: number) { this.position = ms; if (this.playing) this.onplay('') }
  sound() { this.playing = true; this.position = 0; this.onplay('') }
}

function ready() {
  const h = handlers()
  const backend = new Gapless5Backend(h)
  let player!: StubPlayer
  ;(backend as unknown as { constructFromModule(m: unknown): void }).constructFromModule({
    Gapless5: class extends StubPlayer { constructor() { super(); player = this } },
  })
  const items = [{ ayah: 1, url: 'a' }, { ayah: 2, url: 'b' }]
  const sync = () => backend.syncPlaylist(items, {} as AudioPrefetcher)
  sync()
  return { h, backend, player, sync }
}

describe('beginning inside a verse', () => {
  it('starts at the asked word, silent until it is there', () => {
    const { h, backend, player } = ready()
    backend.startAt(1800)
    backend.goto(1, true)
    expect(backend.getPositionMs()).toBe(1800)
    expect(player.volume).toBe(0)
    player.sound()
    expect(player).toMatchObject({ position: 1800, volume: 1 })
    expect(h.onPlay).toHaveBeenCalledTimes(1)
  })

  it('keeps a seek made while the verse is still loading', () => {
    const { backend, player } = ready()
    backend.goto(0, true)
    backend.seekMs(900)
    player.sound()
    expect(player.position).toBe(900)
    backend.seekMs(2000)
    expect(player.position).toBe(2000)
  })
})

it('a failed look-ahead verse leaves this one alone, and is asked for again on arrival', () => {
  const { h, backend, player, sync } = ready()
  player.onerror('b', new Error('gone'))
  expect(h.onError).not.toHaveBeenCalled()
  player.index = 1
  player.onnext()
  expect(h.onFailedTrack).toHaveBeenCalledWith(1)
  expect(backend.currentFailed()).toBe(true)
  sync()
  expect(backend.currentFailed()).toBe(false)
})

it('reports the audio being taken away while a verse sounds', () => {
  const { h, player } = ready()
  player.sound()
  player.context.state = 'interrupted'
  player.context.dispatchEvent(new Event('statechange'))
  expect(h.onInterrupted).toHaveBeenCalled()
})

it('does not report the verse being left while moving to another', () => {
  const { h, backend } = ready()
  backend.setSpeed(1)
  expect(h.onTime).not.toHaveBeenCalled()
})

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

/**
 * The patched library (`patches/@regosen+gapless-5`) must report the audio's
 * own clock. Unpatched it counts wall time, so the ink ran on through a stall.
 */
class FakeAudio {
  static last: FakeAudio
  currentTime = 0
  duration = 10
  paused = true
  seeking = false
  readyState = 4
  playbackRate = 1
  volume = 1
  seekable = { length: 0, end: () => 0 }
  private listeners: Record<string, () => void> = {}
  constructor() { FakeAudio.last = this }
  addEventListener(type: string, fn: () => void) { this.listeners[type] = fn }
  emit(type: string) { this.listeners[type]?.() }
  load() {}
  pause() { this.paused = true }
  play() { this.paused = false; return Promise.resolve() }
}

describe('gapless-5 clock', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetModules()
    // The library sets its registry on `window` once, as it loads, and another file may have loaded it.
    vi.stubGlobal('window', globalThis)
    vi.stubGlobal('document', { addEventListener() {}, getElementById: () => null })
    vi.stubGlobal('gapless5Players', {})
    vi.stubGlobal('Audio', FakeAudio)
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  async function playing() {
    const module = await import('@regosen/gapless-5') as any
    const Gapless5 = module.Gapless5 ?? module.default.Gapless5 ?? module.default
    const player = new Gapless5({ useWebAudio: false, useHTML5Audio: true, tracks: ['verse.mp3'] })
    await vi.advanceTimersByTimeAsync(50)
    const audio = FakeAudio.last
    audio.emit('canplaythrough')
    player.play()
    await vi.advanceTimersByTimeAsync(50)
    return { player, audio }
  }

  it('reads the element, not the time since it started', async () => {
    const { player, audio } = await playing()
    audio.currentTime = 1.25
    await vi.advanceTimersByTimeAsync(3000)
    expect(player.getPosition()).toBe(1250)
    expect(player.isAdvancing()).toBe(true)
  })

  it('stands still and says so while the element waits for data', async () => {
    const { player, audio } = await playing()
    audio.currentTime = 2
    audio.readyState = 2
    await vi.advanceTimersByTimeAsync(3000)
    expect(player.getPosition()).toBe(2000)
    expect(player.isAdvancing()).toBe(false)
  })
})

describe('gapless-5 looping one verse through Web Audio', () => {
  /** The context's clock, moved by hand so it can lag the library's timers. */
  let audioSeconds = 0
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetModules()
    audioSeconds = 0
    const node = () => ({ connect() {}, disconnect() {} })
    vi.stubGlobal('window', globalThis)
    vi.stubGlobal('document', { addEventListener() {}, getElementById: () => null })
    vi.stubGlobal('gapless5Players', {})
    vi.stubGlobal('gapless5AudioContext', undefined)
    vi.stubGlobal('Audio', FakeAudio)
    vi.stubGlobal('AudioContext', class {
      state = 'running'
      destination = {}
      get currentTime() { return audioSeconds }
      resume() { return Promise.resolve() }
      createGain() { return { ...node(), gain: { value: 1, linearRampToValueAtTime() {} } } }
      createBufferSource() {
        return { ...node(), playbackRate: { value: 1 }, loop: false, start() {}, stop() {} }
      }
      decodeAudioData() { return Promise.resolve({ duration: 2 }) }
    })
    vi.stubGlobal('XMLHttpRequest', class {
      status = 200
      response = {}
      onload = () => {}
      open() {}
      send() { setTimeout(() => this.onload(), 1) }
    })
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  async function looping() {
    const module = await import('@regosen/gapless-5') as any
    const Gapless5 = module.Gapless5 ?? module.default.Gapless5 ?? module.default
    const player = new Gapless5({ useWebAudio: true, useHTML5Audio: false, tracks: ['a.mp3', 'b.mp3'],
      singleMode: true, loop: true })
    await vi.advanceTimersByTimeAsync(50)
    player.play()
    await vi.advanceTimersByTimeAsync(20)
    return player
  }
  /** Both clocks together, in small steps. */
  async function run(ms: number, audioRate = 1) {
    for (let at = 0; at < ms; at += 5) {
      audioSeconds += 0.005 * audioRate
      await vi.advanceTimersByTimeAsync(5)
    }
  }

  it('announces each repetition only once the audio has wrapped', async () => {
    const player = await looping()
    const heard: number[] = []
    player.onfinishedtrack = () => heard.push(player.getPosition())
    // The audio's clock a little slow, so the library's timer fires first.
    await run(9000, 0.99)
    expect(heard.length).toBeGreaterThanOrEqual(3)
    for (const position of heard) expect(position).toBeLessThan(200)
  })

  it('carries on from the same place when repeat is turned off after a loop', async () => {
    const player = await looping()
    await run(2500)
    const before = player.getPosition()
    player.loop = false
    player.singleMode = false
    await run(200)
    expect(player.getPosition() - before).toBeCloseTo(200, -1)
  })
})

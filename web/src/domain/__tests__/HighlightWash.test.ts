import { describe, expect, it } from 'vitest'
import { WashClock } from '../HighlightWash'

describe('gloss clock (Android GlossTailTest parity)', () => {
  it('a short word\'s gloss settles on after its arabic', () => {
    const w = new WashClock({ startMs: 0, durationMs: 720, glossMinMs: 1000 })
    expect(w.progressAt(720)).toBe(1)
    expect(w.glossProgressAt(720)).toBeCloseTo(0.72, 6)
    expect(w.glossProgressAt(1000)).toBe(1)
  })
  it('a long word\'s gloss ends with its voice', () => {
    const w = new WashClock({ startMs: 0, durationMs: 2000, glossMinMs: 1000 })
    expect(w.glossProgressAt(1000)).toBeCloseTo(0.5, 6)
    expect(w.glossProgressAt(2000)).toBe(1)
  })
})

/** Android VoiceGateTest: silence is not part of a word. */
describe('voice gate', () => {
  const at = (startMs: number, durationMs: number, quiet: [number, number][] = [], voicedEndMs?: number) => {
    const clock = new WashClock({ startMs, durationMs, voicedEndMs,
      quiet: quiet.map(([a, b]) => ({ startMs: a, endMs: b })) })
    return (inkMs: number) => clock.progressAt(inkMs)
  }

  it('without pauses the clock is the timed span', () => {
    const p = at(0, 1000)
    expect([p(400), p(1000)]).toEqual([0.4, 1])
  })
  it('ink stands still through a pause and finishes with the voice', () => {
    const p = at(0, 1000, [[400, 800]])
    for (const [t, audible] of [[200, 200], [400, 400], [600, 400], [800, 400], [900, 500], [1000, 600]] as const) {
      expect(p(t)).toBeCloseTo(audible / 600, 6)
    }
  })
  it('a word whose voice stops before its timed end lands when the voice stops', () => {
    const p = at(0, 1000, [[700, 1000]])
    expect([p(700), p(950)]).toEqual([1, 1])
  })
  it("the previous word's echo at the boundary is not this word's voice", () => {
    // Minshawi 5:2 إِنَّ, timed from 74.36 s; he breathes 74.45–75.48.
    const p = at(74_360, 2_170, [[74_450, 75_480]])
    expect([p(74_440), p(75_480)]).toEqual([0, 0])
    expect(p(76_005)).toBeCloseTo(0.5, 3)
    expect(p(76_530)).toBe(1)
  })
  it('a real opening before a pause still counts', () => {
    expect(at(0, 1000, [[300, 600]])(300)).toBeCloseTo(300 / 700, 6)
  })
  it('pauses outside the word and overlapping its edges are clipped', () => {
    const p = at(1000, 1000, [[0, 500], [1800, 2600]])
    expect(p(1400)).toBeCloseTo(0.5, 6)
    expect(p(1800)).toBe(1)
  })
  it('a detection that leaves the word nearly silent is not trusted', () => {
    expect(at(0, 1000, [[0, 950]])(500)).toBe(0.5)
  })
  it("a short word's own voice is not taken for the last word's echo", () => {
    const p = at(0, 700, [[200, 500]], 500)
    expect(p(200)).toBeCloseTo(0.5, 6)
    expect(p(450)).toBeCloseTo(0.5, 6)
    expect(p(700)).toBe(1)
  })
  it("a paced word's timed gap is left to its letter curve", () => {
    const p = at(0, 1000, [[600, 1000]], 600)
    expect(p(600)).toBeCloseTo(0.6, 6)
    expect(p(800)).toBeCloseTo(0.8, 6)
  })
  it("the echo rule still holds when the word's voice follows", () => {
    const p = at(0, 1000, [[0, 0], [150, 400]], 1000)
    expect(p(400)).toBe(0)
    expect(p(700)).toBeCloseTo(0.5, 6)
  })
  it('the gloss holds in a pause, then settles on in plain time', () => {
    // Android GlossTailTest: quiet 300–500 and 700–1000 of a 1000 ms word.
    const clock = new WashClock({ startMs: 0, durationMs: 1000, glossMinMs: 1000,
      quiet: [{ startMs: 300, endMs: 500 }, { startMs: 700, endMs: 1000 }] })
    expect(clock.progressAt(700)).toBe(1)
    expect([700, 1000, 1200].map((t) => clock.glossProgressAt(t))).toEqual([0.5, 0.8, 1])
  })
  it('always reaches exactly 1 and never runs back, at any speed', () => {
    for (const speed of [0.75, 1.1, 1.25, 1.7]) {
      const duration = (1234 / speed) * speed + 1 / 3
      const p = at(987.3, duration, [[1100.7, 1400.2], [1900.9, 2150.4]])
      let last = 0
      for (let t = 980; t <= 2230; t++) {
        expect(p(t)).toBeGreaterThanOrEqual(last)
        last = p(t)
      }
      expect(last).toBe(1)
    }
  })
})

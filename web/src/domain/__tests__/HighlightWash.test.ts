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

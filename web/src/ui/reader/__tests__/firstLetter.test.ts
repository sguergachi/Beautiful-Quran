import { afterEach, describe, expect, it } from 'vitest'
import type { ActiveWord } from '../../../data/models'
import { getHighlightLeadMs, pacing, setHighlightLeadMs, unseenShare, washOpening } from '../InkEngine'

/** 19:5 as As-Sawaigh says it: 2160 ms, its tanwīn hummed into فَهَبۡ for the last half. */
const aqiran: ActiveWord = {
  ayah: 5, wordPosition: 8, startMs: 8840, durationMs: 2160, nextWordPosition: 9,
  isRepeat: false, highWater: 8, repeatStart: 8, activation: 0,
}
const lead = getHighlightLeadMs()

describe('a long word is inked from its first letter as it is said', () => {
  afterEach(() => setHighlightLeadMs(lead))

  it('holds the nūn hummed into the next word, and says the letters at the verse\'s beat', () => {
    const curve = pacing('عَاقِرٗا', aqiran, false, 'ٱمۡرَأَتِي', undefined, 'فَهَبۡ', { voicedMs: 2160, beatMs: 200 })!
    expect(curve.atLetters(0.5)).toBeCloseTo(0.8, 1)
    expect(curve.atLetters(0.85) - curve.atLetters(0.52)).toBeLessThan(0.12)
    // At a stop there is no next word to hum into.
    expect(pacing('عَاقِرٗا', aqiran, false, 'ٱمۡرَأَتِي')).toBeNull()
  })

  it('shows a long plain word\'s ink as the lead is spent, and leaves a short one alone', () => {
    setHighlightLeadMs(240)
    expect(washOpening(650)).toBeNull()
    const opening = washOpening(2000)!
    expect(opening.at(240 / 2000)).toBeCloseTo(unseenShare(false), 3)
    expect(opening.at(1)).toBeCloseTo(1, 5)
  })
})

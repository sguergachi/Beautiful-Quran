import { describe, expect, it } from 'vitest'
import { glintGlowAlpha, glintLetterLight } from '../glintLight'

describe('Android glint light fidelity', () => {
  it('keeps still wet ink at rest', () => {
    expect(glintGlowAlpha(0.4, 1)).toBeCloseTo(0.4)
  })
  it('preserves headroom and makes crests brighter than troughs', () => {
    expect(glintLetterLight(1)).toBeCloseTo(0.8858)
    expect(glintLetterLight(2)).toBe(1)
    expect(glintGlowAlpha(0.4, 1.1)).toBeGreaterThan(0.4)
    expect(glintGlowAlpha(0.4, 0.95)).toBeLessThan(0.4)
  })
})

import { beforeEach, describe, expect, it } from 'vitest'
import { getTuning, resetTuning } from '../InkEngine'
import {
  ayahTranslationAlpha,
  wordFadeAlpha,
} from '../WordHighlight'

describe('WordHighlight', () => {
  beforeEach(() => resetTuning())

  it('the gloss spends its fade in perceived ink', () => {
    const rest = getTuning().upcomingAlpha
    expect(wordFadeAlpha(0)).toBeCloseTo(rest, 6)
    expect(wordFadeAlpha(1)).toBeCloseTo(1, 6)
    // Equal steps of progress are equal ratios of ink.
    expect(wordFadeAlpha(0.25) / wordFadeAlpha(0)).toBeCloseTo(wordFadeAlpha(1) / wordFadeAlpha(0.75), 5)
    // Softer than a straight blend at the opening.
    expect(wordFadeAlpha(0.2)).toBeLessThan(rest + (1 - rest) * 0.2)
  })

  it('recesses translation ink with the upcoming floor', () => {
    expect(ayahTranslationAlpha(false)).toBeCloseTo(0.66, 5)
    expect(ayahTranslationAlpha(true)).toBeCloseTo(0.66 * getTuning().upcomingAlpha, 5)
  })
})

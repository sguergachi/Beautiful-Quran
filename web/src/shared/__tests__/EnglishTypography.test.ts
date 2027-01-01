import { describe, expect, it } from 'vitest'
import {
  coalescedGlossOwnerIndex,
  lyricizeEnglishGlosses,
} from '../EnglishTypography'

describe('the English gloss as prose', () => {
  it('adds no stop, and keeps the punctuation the source has', () => {
    const arabic = ['وَإِلَيۡنَا', 'يُرۡجَعُونَ']
    for (const glosses of [['and to Us', 'they will be returned'], ['Why?', 'listen!']]) {
      expect(lyricizeEnglishGlosses(glosses, arabic)).toEqual(glosses)
    }
  })

  it('coalesces a shared phrase spanning different Arabic words', () => {
    expect(lyricizeEnglishGlosses(
      ['guide', 'the wrongdoing people', 'the wrongdoing people'],
      ['يَهۡدِي', 'ٱلۡقَوۡمَ', 'ٱلظَّـٰلِمِينَ'],
    )).toEqual(['guide', 'the wrongdoing people', ''])
  })

  it('keeps a genuine repeated Arabic word', () => {
    expect(lyricizeEnglishGlosses(
      ['a saying', 'Peace', 'Peace'],
      ['قِيلٰا', 'سَلَـٰمٰا', 'سَلَـٰمٰا'],
    )).toEqual(['a saying', 'Peace', 'Peace'])
  })

  it('resolves a shared-gloss flash to its visible owner', () => {
    const glosses = ['Except', 'righteous deeds', 'righteous deeds', 'then']
    const arabic = ['إِلَّا', 'وَعَمِلَ', 'صَٰلِحٗا', 'فَأُوْلَٰٓئِكَ']
    expect(coalescedGlossOwnerIndex(glosses, arabic, 2)).toBe(1)
    expect(coalescedGlossOwnerIndex(glosses, arabic, 1)).toBe(1)
    expect(coalescedGlossOwnerIndex(glosses, arabic, -1)).toBeNull()
  })
})

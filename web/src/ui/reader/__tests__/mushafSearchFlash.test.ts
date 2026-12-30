import { describe, expect, it } from 'vitest'
import { englishFlashWords, mushafFlashPositions, mushafFlashRole, mushafSearchHit } from '../mushafSearchFlash'

describe('mushafFlashPositions', () => {
  it('lights the found words of the verse', () => {
    expect(mushafFlashPositions({ wordPosition: 2, wordPositions: [2, 3] }, [1, 2, 3, 4])).toEqual([2, 3])
    expect(mushafFlashPositions({ wordPosition: 4, wordPositions: [] }, [1, 2, 3, 4])).toEqual([4])
  })
  it('lights the whole verse for a translation-only hit', () => {
    expect(mushafFlashPositions({ wordPosition: 0, wordPositions: [] }, [1, 2, 3])).toEqual([1, 2, 3])
    expect(mushafFlashPositions({ wordPosition: 9, wordPositions: [9] }, [1, 2])).toEqual([1, 2])
  })
})

describe('mushafFlashRole', () => {
  const flash = { surahId: 2, ayah: 255, positions: new Set([3]), focusActive: true }
  it('breathes the hit and recedes the rest while focused', () => {
    expect(mushafFlashRole(flash, 2, 255, 3)).toBe('hit')
    expect(mushafFlashRole(flash, 2, 255, 4)).toBe('recessed')
    expect(mushafFlashRole(flash, 2, 256, 3)).toBe('recessed')
    expect(mushafFlashRole({ ...flash, focusActive: false }, 2, 256, 3)).toBeNull()
    expect(mushafFlashRole(null, 2, 255, 3)).toBeNull()
  })
})

describe('englishFlashWords', () => {
  const verse = 'Say, He is God, the One, God the Eternal'
  const fragment = (text: string) => ({ text, wordRanges: [...text.matchAll(/\S+/g)].flatMap((word) => [word.index, word.index + word[0].length]) })
  // Which Arabic word each printed word plays from; the third has no English of its own.
  const said = [1, 2, 2, 4, 5, 5, 6, 7, 7]
  const lit = (hit: Parameters<typeof englishFlashWords>[0], text = verse, here = [1, 2, 3, 4, 5, 6, 7]) =>
    englishFlashWords(hit, fragment(text), verse, (index) => said[index]!, here)

  it('lights the English of the words that were found', () => {
    expect(lit({ positions: new Set([5]) })).toEqual([4, 5])
    expect(lit({ positions: new Set([1, 4]) })).toEqual([0, 3])
  })

  it('lights the word before one that English leaves out, on the leaf that counts it', () => {
    expect(lit({ positions: new Set([3]) })).toEqual([1, 2])
    expect(lit({ positions: new Set([3]) }, verse, [1, 2])).toEqual([])
  })

  it('lights typed words where the English shows them, and only there', () => {
    const typed = (text: string) => mushafSearchHit({ wordPosition: 0, wordPositions: [], text }, [1, 2, 3])
    expect(lit(typed('god'))).toEqual([3, 6])
    expect(lit(typed('eternal'), 'Say, He is God, the One,')).toEqual([])
    // A name the leaf's own words do not carry: the whole verse answers.
    expect(lit(typed('ikhlas'))).toHaveLength(9)
  })

  it('goes by the word when one was found', () => {
    expect(mushafSearchHit({ wordPosition: 2, wordPositions: [], text: 'god' }, [1, 2, 3])).toEqual({ positions: new Set([2]), text: undefined })
  })
})

import { describe, expect, it } from 'vitest'
import type { InkWord } from '../inkStage'
import { NEXT_VERSE_WARM, WARM_AHEAD, warmWords } from '../warmWords'

const word = (verse: string, position: number) => ({ parts: { verse, position } } as unknown as InkWord)

function inksOf(counts: Record<string, number>): Map<string, InkWord> {
  const map = new Map<string, InkWord>()
  for (const [verse, count] of Object.entries(counts)) {
    for (let position = 1; position <= count; position++) {
      map.set(`${verse}:${position}`, word(verse, position))
    }
  }
  return map
}

describe('warming the ink ahead of the voice', () => {
  it('takes the next words of the verse first, then the opening of the next verse', () => {
    const inks = inksOf({ '2:1': 20, '2:2': 20 })
    const warm = warmWords(inks, 2, 1, 5)
    const keys = warm.map((it) => `${it.parts.verse}:${it.parts.position}`)
    expect(keys.slice(0, WARM_AHEAD)).toEqual(['2:1:6', '2:1:7', '2:1:8', '2:1:9'])
    expect(keys.slice(WARM_AHEAD)).toEqual(
      Array.from({ length: NEXT_VERSE_WARM }, (_, i) => `2:2:${i + 1}`))
  })

  it('spills into the next verse when this one ends before the warm window', () => {
    const inks = inksOf({ '2:1': 2, '2:2': 20 })
    const warm = warmWords(inks, 2, 1, 1)
    const keys = warm.map((it) => `${it.parts.verse}:${it.parts.position}`)
    expect(new Set(keys).size).toBe(keys.length)
    expect(keys.slice(0, 4)).toEqual(['2:1:2', '2:2:1', '2:2:2', '2:2:3'])
    expect(keys.slice(4)).toEqual(
      Array.from({ length: NEXT_VERSE_WARM - 3 }, (_, i) => `2:2:${i + 4}`))
  })

  it('does not preload past the verse that is not mounted yet', () => {
    const inks = inksOf({ '2:1': 5, '2:2': 3 })
    const warm = warmWords(inks, 2, 1, 1)
    expect(warm.map((it) => it.parts.position)).toEqual([2, 3, 4, 5, 1, 2, 3])
  })
})

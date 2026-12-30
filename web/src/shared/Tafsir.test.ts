import { describe, expect, it } from 'vitest'
import { tafsirExplaining, type TafsirPassage } from './Tafsir'

const passage = (fromAyah: number, toAyah: number): TafsirPassage =>
  ({ scholar: '', surahId: 2, fromAyah, toAyah, excerpt: () => '', blocks: () => [] })

describe('tafsirExplaining', () => {
  it('finds the passage from every verse of it, and nothing for a verse without one', () => {
    const group = passage(3, 5)
    const wider = passage(3, 9)
    const own = passage(4, 4)
    const passages = new Map([wider, group, own].map((item) => [item.toAyah, item]))
    expect(tafsirExplaining(passages, 3)).toBe(group)
    expect(tafsirExplaining(passages, 4)).toBe(own)
    expect(tafsirExplaining(passages, 5)).toBe(group)
    expect(tafsirExplaining(passages, 7)).toBe(wider)
    expect(tafsirExplaining(passages, 10)).toBeNull()
  })
})

import { describe, expect, it } from 'vitest'
import { englishAlignment, EnglishBookBuilder, type EnglishVerse } from '../../../shared/EnglishBook'
import { mushafLeadsTurn, mushafWordPage } from '../mushafFollow'
import { englishLeafBook, samePlace, searchHitPlace, spreadPlaces } from '../leafBook'

const WORDS = 12
const text = (ayah: number) => `Verse ${ayah} says a thing worth reading and then ${'goes on and on '.repeat(14)}until its end.`
const verses: EnglishVerse[] = Array.from({ length: 40 }, (_, i) => ({ ayah: i + 1, page: 2 + Math.floor(i / 6), text: text(i + 1) }))
const builder = new EnglishBookBuilder()
builder.chapter(2, verses)
const book = builder.build()
const words = Array.from({ length: WORDS }, (_, i) => ({ position: i + 1, arabic: `w${i}`, translation: '', transliteration: '' }))
const alignmentOf = (_: number, ayah: number) => englishAlignment(text(ayah), words, words.map(() => ''), false)
const open = (facing: boolean) => englishLeafBook(book, 'translation', facing, () => WORDS, alignmentOf)

describe('the English book of leaves', () => {
  it('gives a spread an even number of places, leaf 1 on the right', () => {
    expect([1, 2, 3, 826, 827].map(spreadPlaces)).toEqual([2, 4, 4, 828, 828])
    const map = open(true)
    // An odd place stands on the right, and the one after it faces it from the left.
    expect(map.placeOf(1) % 2).toBe(1)
    expect(map.leafOf(map.placeOf(1) + 1)).toBe(0)
    expect(map.placeOf(2)).toBe(map.placeOf(1) - 1)
    expect(map.english!(map.placeOf(1) + 1)).toEqual([])
  })

  it('goes on to the left leaf from the right one of the spread before', () => {
    const map = open(true)
    expect(map.step).toBe(-1)
    expect(map.placeOf(3)).toBe(map.placeOf(2) + map.step)
    expect(map.placeOf(3) % 2).toBe(1)
    expect(map.placeOf(2) % 2).toBe(0)
  })

  it('counts a single leaf as it is numbered', () => {
    const map = open(false)
    expect([map.places, map.step, map.leafOf(3), map.placeOf(3)]).toEqual([book.leafCount, 1, 3, 3])
  })

  it('puts every word of every verse on exactly one leaf, in order', () => {
    for (const map of [open(false), open(true)]) {
      const rows = Array.from({ length: map.leafCount }, (_, i) => map.pageWords(map.placeOf(i + 1)) ?? []).flat()
      expect(rows.map((row) => `${row.ayah_number}:${row.position}`))
        .toEqual(verses.flatMap((verse) => words.map((word) => `${verse.ayah}:${word.position}`)))
    }
  })

  it('follows a carried verse to the leaf its words are on, and leads that turn', () => {
    for (const map of [open(false), open(true)]) {
      const carried = verses.find((verse) => {
        const at = mushafWordPage(map, 2, verse.ayah, 1)
        return mushafWordPage(map, 2, verse.ayah, WORDS) !== at
      })!
      const from = mushafWordPage(map, 2, carried.ayah, 1)!
      expect(from).toBe(map.pageOfAyah(2, carried.ayah))
      expect(mushafWordPage(map, 2, carried.ayah, WORDS)).toBe(from + map.step)
      const last = map.pageWords(from)!.at(-1)!
      expect(mushafLeadsTurn(map, from, map.places, 2, { ayah: last.ayah_number, wordPosition: last.position })).toBe(true)
      expect(mushafLeadsTurn(map, from, map.places, 2, { ayah: last.ayah_number, wordPosition: last.position - 1 })).toBe(false)
    }
  })

  it('keeps the words being read when the same kind of book is set anew', () => {
    const shorter = new EnglishBookBuilder()
    shorter.chapter(2, verses.map((verse) => ({ ...verse, text: verse.text.slice(0, 90) })))
    for (const facing of [false, true]) {
      const from = open(facing)
      const to = englishLeafBook(shorter.build(), 'translation', facing, () => WORDS, alignmentOf, 1)
      expect(to.key).not.toBe(from.key)
      expect(to.places).not.toBe(from.places)
      const place = from.pageOfAyah(2, 30)!
      const first = from.pageWords(place)![0]!
      expect(to.pageWords(samePlace(from, to, place))).toContainEqual(first)
    }
  })

  it('opens a search hit on the leaf its word is on', () => {
    const map = open(true)
    const carried = verses.find((verse) => mushafWordPage(map, 2, verse.ayah, WORDS) !== map.pageOfAyah(2, verse.ayah))!
    expect(searchHitPlace(map, 2, carried.ayah, { positions: new Set([1]) })).toBe(map.pageOfAyah(2, carried.ayah))
    expect(searchHitPlace(map, 2, carried.ayah, { positions: new Set([WORDS]) })).toBe(map.pageOfAyah(2, carried.ayah)! + map.step)
  })
})

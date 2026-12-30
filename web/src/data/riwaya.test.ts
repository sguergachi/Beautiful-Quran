import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import initSqlJs, { type Database, type SqlValue } from 'sql.js'
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest'
import { wordTiles } from '../render/wordTiles'

/** The shipped database, read as the app reads it. */
let db: Database
vi.mock('./database', () => ({
  openDatabase: vi.fn(),
  queryAll: <T>(sql: string, params: SqlValue[], map: (row: Record<string, SqlValue>) => T): T[] => {
    const statement = db.prepare(sql, params)
    const rows: T[] = []
    while (statement.step()) rows.push(map(statement.getAsObject()))
    statement.free()
    return rows
  },
  queryOne: vi.fn(),
}))
/** Quran Foundation's fields, invented: theirs never enter Git. */
const runtime = new Map([
  ['1:4:1', { translation_en: 'Owner', transliteration: 'māliki', ayah_page: 1 }],
  ['1:4:2', { translation_en: 'of the Day', transliteration: 'yawmi', ayah_page: 1 }],
])
vi.mock('./runtimeMushaf', () => ({
  runtimeMushafCache: { word: (surah: number, ayah: number, position: number) => runtime.get(`${surah}:${ayah}:${position}`) ?? null },
}))
vi.mock('./translations', () => ({ translationOf: () => undefined }))
const own = new Map<string, string>()
vi.mock('./readingEnglish', () => ({ readingEnglish: { words: (asked: string) => asked === 'duri' ? own : new Map() } }))
const { glossLine, invalidateReading, reciters, riwaya, surahContent, writeForReciter } = await import('./repository')
// The worker's other files share its modules and globals: leave none of these behind.
afterAll(() => { vi.unstubAllGlobals(); vi.resetModules() })

const root = { dataset: {} as Record<string, string> }
vi.stubGlobal('document', { documentElement: root })

beforeAll(async () => {
  const SQL = await initSqlJs()
  db = new SQL.Database(readFileSync(resolve(__dirname, '../../../data/quran.db')))
})

const word = (surah: number, ayah: number, position: number) =>
  surahContent(surah).ayahs[ayah - 1]!.words[position - 1]!

describe("the reciter's own words", () => {
  it('writes the book in the reading the chosen reciter recites, and back', () => {
    expect(reciters().filter((reciter) => reciter.riwaya !== 'hafs').map((reciter) => [reciter.id, reciter.riwaya]))
      .toEqual([[26, 'duri']])
    const hafs = surahContent(1)
    expect(writeForReciter(7)).toBe(false)

    expect(writeForReciter(26)).toBe(true)
    expect(riwaya()).toBe('duri')
    expect(root.dataset.riwaya).toBe('duri')
    expect(word(1, 4, 1).arabic.normalize()).toBe('مَلِكِ'.normalize())
    expect(word(1, 4, 1).hafs).toBe(hafs.ayahs[3]!.words[0]!.arabic)
    expect(surahContent(1).ayahs[3]!.text.normalize()).toContain('مَلِكِ'.normalize())

    expect(writeForReciter(1)).toBe(true)
    expect(root.dataset.riwaya).toBe('hafs')
    expect(surahContent(1)).toBe(hafs)
  })

  it('keeps every word slot, so timings and glosses still fit', () => {
    const hafs = surahContent(40).ayahs.map((ayah) => ayah.words.length)
    writeForReciter(26)
    expect(surahContent(40).ayahs.map((ayah) => ayah.words.length)).toEqual(hafs)
    expect(word(40, 26, 14)).toMatchObject({ arabic: '', position: 14 })
    expect(surahContent(40).ayahs[25]!.text).not.toMatch(/ {2}/)
  })

  it('stands the English of both slots under the one word that covers them', () => {
    writeForReciter(26)
    for (const [surah, ayah, slot] of [[40, 26, 13], [73, 20, 21]] as const) {
      const words = surahContent(surah).ayahs[ayah - 1]!.words
        .map((slotWord) => ({ ...slotWord, translation: `g${slotWord.position}` }))
      const tiles = wordTiles(words)
      expect(tiles[slot - 1]!.word.translation).toBe(`g${slot} g${slot + 1}`)
      expect(tiles[slot]).toBeNull()
      expect(tiles[slot + 1]!.word).toBe(words[slot + 1])
      expect(tiles.filter(Boolean)).toHaveLength(words.length - 1)
    }
  })

  it("shows the reading's own English and Latin, and leaves the English Mushaf Hafs's", () => {
    writeForReciter(26)
    invalidateReading('duri')
    expect(word(1, 4, 1)).toMatchObject({ translation: 'Owner', transliteration: 'maliki' })

    own.set('1:4:1', 'Sovereign').set('1:5:1', 'no such word yet')
    invalidateReading('duri')
    expect(word(1, 4, 1)).toMatchObject({ translation: 'Sovereign', hafsTranslation: 'Owner', transliteration: 'maliki' })
    expect(word(1, 4, 2)).toMatchObject({ translation: 'of the Day', transliteration: 'yawmi' })
    // The Mushaf's words are withheld here, so its English is too.
    expect(word(1, 5, 1).translation).toBe('')
    expect(glossLine(surahContent(1).ayahs[3]!.words)).toMatch(/^Owner/)

    writeForReciter(7)
    expect(word(1, 4, 1)).toMatchObject({ translation: 'Owner', transliteration: 'māliki' })
    expect(word(1, 4, 1).hafsTranslation).toBeUndefined()
  })
})

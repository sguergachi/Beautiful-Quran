import { describe, expect, it } from 'vitest'
import { policy } from '../../ui/reader/InkEngine'
import { EnglishBookBuilder, EnglishInk, englishAlignment, englishPlan, type EnglishVerse } from '../EnglishBook'
import { PreparedTimings } from '../HighlightEngine'

const glosses = ['(This is) the Book', 'no', 'doubt', 'in it', 'a Guidance', 'for the God-conscious']
const words = glosses.map((translation, i) => ({ position: i + 1, arabic: `w${i + 1}`, translation, transliteration: '' }))
const text = 'This is the Book about which there is no doubt, a guidance for the God-conscious'
const segments = words.map((word, i) => ({ position: word.position, startMs: i * 600, endMs: (i + 1) * 600 }))
const alignment = englishAlignment(text, words, words.map(() => ''), false)
const bookOf = (...chapters: EnglishVerse[][]) => {
  const builder = new EnglishBookBuilder()
  chapters.forEach((verses, i) => builder.chapter(i + 2, verses))
  return builder.build()
}
const fragment = bookOf([{ ayah: 2, page: 2, text }]).leaf(1).at(-1)!.verses![0]!
const none = new Float32Array(words.length)

describe('the English leaf from Kotlin', () => {
  it('prints the verse and knows its words', () => {
    expect(fragment.text).toBe(text)
    expect([fragment.startsVerse, fragment.endsVerse]).toEqual([true, true])
    expect(fragment.wordRanges.length / 2).toBe(text.split(' ').length)
  })

  it('charges a chapter opening once: three lines of panel and basmalah', () => {
    const book = bookOf(Array.from({ length: 60 }, (_, i) => ({ ayah: i + 1, page: 2, text })))
    const mass = (leaf: number) => book.leaf(leaf).flatMap((block) => block.verses ?? [])
      .reduce((sum, verse) => sum + verse.text.length + (verse.endsVerse ? 5 : 0), 0)
    expect(mass(2) - mass(1)).toBeGreaterThan(100)
    expect(mass(2) - mass(1)).toBeLessThan(200)
  })

  it('opens each chapter on a leaf of its own, and finds its verses there', () => {
    const chapter = (page: number) => Array.from({ length: 9 }, (_, i) => ({ ayah: i + 1, page, text }))
    const book = bookOf(chapter(2), chapter(3))
    const opens = book.leafOfVerse(3, 1, 0)
    expect(opens).toBe(bookOf(chapter(2)).leafCount + 1)
    expect(book.leaf(opens)[0]!.surahId).toBe(3)
    expect(book.leafOfVerse(2, 1, 0)).toBe(1)
  })

  it('plays a printed word from the Arabic word it renders', () => {
    const printed = text.split(' ')
    expect(alignment.positionAt(fragment, printed.indexOf('doubt,'))).toBe(3)
    expect(alignment.positionAt(fragment, printed.indexOf('guidance'))).toBe(5)
  })

  it('lays the ink once, in reading order, with one soft edge', () => {
    const plan = englishPlan(alignment, PreparedTimings.prepare(segments), words, [], null, policy)
    plan.conduct()
    const ink = new EnglishInk(fragment, plan)
    const count = text.split(' ').length
    let before = Array.from({ length: count }, () => 0)
    for (let ms = 0; ms <= 5200; ms += 40) {
      const frame = ink.frame(ms, null, none, 1, 900)
      const now = before.map((_, i) => EnglishInk.word(frame, i).ink)
      now.forEach((share, i) => expect(share).toBeGreaterThanOrEqual(before[i]! - 1e-3))
      // Never a word read past one the voice has not reached.
      expect(now.findIndex((share) => share <= 0) === -1 ||
        now.slice(now.findIndex((share) => share <= 0)).every((share) => share <= 0)).toBe(true)
      before = now
    }
    expect(before.every((share) => share === 1)).toBe(true)
  })

  it('moves on the beat through a word that hums into the next, and slows over the hum', () => {
    const said = (next: string) => {
      const arabic = ['وَكَانَتِ', 'ٱمۡرَأَتِي', 'عَاقِرٗا', next, 'لِي']
      const verse = arabic.map((word, i) => ({
        position: i + 1, arabic: word, translation: ['and is', 'my wife', 'barren', 'so grant', 'me'][i]!, transliteration: '',
      }))
      const spoken = [6900, 7700, 8840, 11000, 11600, 12200]
      const timings = verse.map((word, i) => ({ position: word.position, startMs: spoken[i]!, endMs: spoken[i + 1]! }))
      return englishPlan(englishAlignment('and my wife is barren so grant me', verse, verse.map(() => ''), false),
        PreparedTimings.prepare(timings), verse, [], null, policy)
    }
    const hummed = said('فَهَبۡ')
    const plain = said('أَهَبۡ')
    // Halfway through عَاقِرٗا the letters are said and the nūn has begun.
    expect(hummed.through(9800)).toBeGreaterThan(plain.through(9800) + 0.01)
    expect(hummed.through(10_700) - hummed.through(10_200)).toBeLessThan(plain.through(10_700) - plain.through(10_200))
    // It never stands still on the way into the next word.
    for (let ms = 9000; ms < 11_400; ms += 100) expect(hummed.through(ms + 100)).toBeGreaterThan(hummed.through(ms))
  })
})

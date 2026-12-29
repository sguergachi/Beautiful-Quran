import { describe, expect, it } from 'vitest'
import { policy } from '../../ui/reader/InkEngine'
import { EnglishInk, englishAlignment, englishBook, englishPlan } from '../EnglishBook'
import { PreparedTimings } from '../HighlightEngine'

const glosses = ['(This is) the Book', 'no', 'doubt', 'in it', 'a Guidance', 'for the God-conscious']
const words = glosses.map((translation, i) => ({ position: i + 1, arabic: `w${i + 1}`, translation, transliteration: '' }))
const text = 'This is the Book about which there is no doubt, a guidance for the God-conscious'
const segments = words.map((word, i) => ({ position: word.position, startMs: i * 600, endMs: (i + 1) * 600 }))
const alignment = englishAlignment(text, words, words.map(() => ''), false)
const fragment = englishBook([{ surahId: 2, ayah: 2, page: 2, text }]).leaf(1).at(-1)!.verses![0]!
const none = new Float32Array(words.length)

describe('the English leaf from Kotlin', () => {
  it('prints the verse and knows its words', () => {
    expect(fragment.text).toBe(text)
    expect([fragment.startsVerse, fragment.endsVerse]).toEqual([true, true])
    expect(fragment.wordRanges.length / 2).toBe(text.split(' ').length)
  })

  it('charges a chapter opening once: three lines of panel and basmalah', () => {
    const book = englishBook(Array.from({ length: 60 }, (_, i) => ({ surahId: 2, ayah: i + 1, page: 2, text })))
    const mass = (leaf: number) => book.leaf(leaf).flatMap((block) => block.verses ?? [])
      .reduce((sum, verse) => sum + verse.text.length + (verse.endsVerse ? 5 : 0), 0)
    expect(mass(2) - mass(1)).toBeGreaterThan(100)
    expect(mass(2) - mass(1)).toBeLessThan(200)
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
})

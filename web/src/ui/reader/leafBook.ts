/**
 * The book the Mushaf layout turns through. The reader moves by *place*: the
 * 604 Madinah pages for Arabic; for English, the translation's own leaves
 * (`EnglishBook.kt`).
 *
 * A mushaf is bound on the right and a book of the translation on the left. A
 * spread's machinery (piles, hinges, the leaf in the air) is built for the
 * first, so on a spread an English leaf's place counts from the far end: a
 * place further on still stands further left, and going on in English goes
 * down through the places. One leaf at a time needs no such thing.
 */
import { QuranRepository } from '../../data/repository'
import { runtimeMushafCache, type RuntimeMushafWord } from '../../data/runtimeMushaf'
import type { EnglishLeafText } from '../../data/settings'
import { MUSHAF_PAGE_COUNT } from '../../domain/mushafPage'
import {
  englishAlignment, englishBook, type EnglishAlignment, type EnglishBook, type EnglishFragment, type EnglishLeafBlock,
} from '../../shared/EnglishBook'
import type { PageMap, PageWord } from './mushafFollow'

export interface LeafBook extends PageMap {
  /** Which book: a change of it is a different set of places. */
  key: string
  /** Places a leaf can stand at. */
  places: number
  /** Leaves a reader can turn to, and what the dial counts. */
  leafCount: number
  /** Going on by one leaf, in places. */
  step: 1 | -1
  leafOf: (place: number) => number
  placeOf: (leaf: number) => number
  /** The leaf's paragraphs; null for the Arabic pages, which print lines. */
  english: ((place: number) => EnglishLeafBlock[]) | null
}

type MushafMap = { pageOfAyah: PageMap['pageOfAyah']; pageWords: (page: number) => RuntimeMushafWord[] | null }

export function arabicLeafBook(map: MushafMap): LeafBook {
  return {
    key: 'ar', places: MUSHAF_PAGE_COUNT, leafCount: MUSHAF_PAGE_COUNT, step: 1,
    leafOf: (place) => place, placeOf: (leaf) => leaf, english: null,
    pageOfAyah: (surahId, ayah) => map.pageOfAyah(surahId, ayah),
    pageWords: (page) => map.pageWords(page),
  }
}

/** The leaves of a spread, blank ones at the ends included: leaf 1 stands on the right, as a book opens. */
export function spreadPlaces(leafCount: number): number {
  return leafCount % 2 === 1 ? leafCount + 1 : leafCount + 2
}

export function englishLeafBook(
  book: EnglishBook,
  kind: EnglishLeafText,
  facing: boolean,
  wordCount: (surahId: number, ayah: number) => number,
  alignmentOf: (surahId: number, ayah: number) => EnglishAlignment,
): LeafBook {
  const places = facing ? spreadPlaces(book.leafCount) : book.leafCount
  const flip = (at: number) => facing ? places - at : at
  const rows = new Map<number, PageWord[]>()
  return {
    key: `en:${kind}:${facing ? 'spread' : 'leaf'}`,
    places,
    leafCount: book.leafCount,
    step: facing ? -1 : 1,
    leafOf: flip,
    placeOf: flip,
    english: (place) => book.leaf(flip(place)),
    pageOfAyah: (surahId, ayah) => flip(book.leafOfVerse(surahId, ayah, 0)),
    // The Arabic words whose English the leaf prints: what the voice is followed by.
    pageWords: (place) => {
      const leaf = flip(place)
      const known = rows.get(leaf)
      if (known) return known
      const words: PageWord[] = []
      for (const block of book.leaf(leaf)) for (const verse of block.verses ?? []) {
        const whole = verse.startsVerse && verse.endsVerse
        const positions = whole
          ? Array.from({ length: wordCount(verse.surahId, verse.ayah) }, (_, index) => index + 1)
          : alignmentOf(verse.surahId, verse.ayah).positionsIn(verse)
        for (const position of positions) words.push({ surah_id: verse.surahId, ayah_number: verse.ayah, position })
      }
      rows.set(leaf, words)
      return words
    },
  }
}

const verseOf = (surahId: number, ayah: number) =>
  QuranRepository.surahContent(surahId).ayahs.find((verse) => verse.number === ayah)

/** The books and alignments built so far; the printed words arrive, and expire, at run time. */
const books = new Map<EnglishLeafText, EnglishBook>()
const alignments = new Map<string, EnglishAlignment>()
let printed: Map<string, string> | null = null
runtimeMushafCache?.subscribe(() => {
  books.clear()
  alignments.clear()
  printed = null
})

/** The verse as a leaf of [kind] prints it. */
function printedText(kind: EnglishLeafText, surahId: number, ayah: number): string {
  if (kind === 'translation') return verseOf(surahId, ayah)?.translation ?? ''
  printed ??= new Map()
  const key = `${surahId}:${ayah}`
  let text = printed.get(key)
  if (text == null) {
    text = QuranRepository.glossLine(verseOf(surahId, ayah)?.words ?? [])
    printed.set(key, text)
  }
  return text
}

export function leafAlignment(kind: EnglishLeafText, surahId: number, ayah: number): EnglishAlignment {
  const key = `${kind}:${surahId}:${ayah}`
  let alignment = alignments.get(key)
  if (!alignment) {
    const words = verseOf(surahId, ayah)?.words ?? []
    alignment = englishAlignment(printedText(kind, surahId, ayah), words,
      QuranRepository.wordLemmas(surahId, ayah, words.length), kind === 'gloss')
    alignments.set(key, alignment)
  }
  return alignment
}

/** The Arabic word a printed word of the leaf plays from. */
export function leafWordPosition(kind: EnglishLeafText, fragment: EnglishFragment, index: number): number {
  return leafAlignment(kind, fragment.surahId, fragment.ayah).positionAt(fragment, index)
}

/** Null until the page map is on this device. */
export function openLeafBook(english: boolean, kind: EnglishLeafText, facing: boolean): LeafBook | null {
  const cache = runtimeMushafCache
  if (!cache?.layoutReady()) return null
  if (!english) return arabicLeafBook(cache)
  let book = books.get(kind)
  if (!book) {
    book = englishBook(QuranRepository.englishVerses().map(({ surahId, ayah, translation }) => ({
      surahId, ayah,
      page: cache.pageOfAyah(surahId, ayah) ?? 0,
      text: kind === 'translation' ? translation : printedText(kind, surahId, ayah),
    })))
    books.set(kind, book)
  }
  return englishLeafBook(book, kind, facing, (surahId, ayah) => verseOf(surahId, ayah)?.words.length ?? 0,
    (surahId, ayah) => leafAlignment(kind, surahId, ayah))
}

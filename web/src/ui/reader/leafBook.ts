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
  englishAlignment, EnglishBookBuilder, type EnglishAlignment, type EnglishBook, type EnglishFragment,
  type EnglishLeafBlock, type EnglishVerse,
} from '../../shared/EnglishBook'
import { mushafWordPage, type PageMap, type PageWord } from './mushafFollow'
import { englishFlashWords, type MushafSearchHit } from './mushafSearchFlash'

export interface LeafBook extends PageMap {
  /** Which book, and which setting of it: a change of it is a different set of places. */
  key: string
  /** What an English book prints; null for the Arabic pages. */
  kind: EnglishLeafText | null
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
    key: 'ar', kind: null, places: MUSHAF_PAGE_COUNT, leafCount: MUSHAF_PAGE_COUNT, step: 1,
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
  setting = 0,
): LeafBook {
  const places = facing ? spreadPlaces(book.leafCount) : book.leafCount
  const flip = (at: number) => facing ? places - at : at
  const rows = new Map<number, PageWord[]>()
  return {
    key: `en:${kind}:${setting}:${facing ? 'spread' : 'leaf'}`,
    kind,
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

/** The place in [to] of the words that open [place] in [from]: a change of book keeps the reader's words. */
export function samePlace(from: LeafBook, to: LeafBook, place: number): number {
  // A spread's outer page can be blank: its words are then on the page that faces it.
  const first = [place, place + 1, place - 1].map((at) => from.pageWords(at)?.[0]).find((word) => word != null)
  return (first && mushafWordPage(to, first.surah_id, first.ayah_number, first.position)) ?? to.placeOf(1)
}

const verseOf = (surahId: number, ayah: number) =>
  QuranRepository.surahContent(surahId).ayahs.find((verse) => verse.number === ayah)

/** One setting of an English book, and everything that belongs to its text. */
interface Edition {
  /** The [printing] of the word cache it was set from. */
  printing: number
  /** Counts the settings: leaves cut anew are other places. */
  setting: number
  book: EnglishBook
  chapters: EnglishVerse[][]
  alignments: Map<string, EnglishAlignment>
}

/**
 * The books set so far. The page map and the words' own English arrive, and expire, at run
 * time: a book set from an older printing stays open until the new one is ready
 * ([prepareEnglishBook]), with the text and the alignments its leaves were cut from.
 */
const editions = new Map<EnglishLeafText, Edition>()
let printing = 0
let settings = 0
runtimeMushafCache?.subscribe(() => { printing++ })

const textOf = (kind: EnglishLeafText, surahId: number, ayah: number) =>
  editions.get(kind)?.chapters[surahId - 1]?.find((verse) => verse.ayah === ayah)?.text ?? ''

/** The most work done between two frames, so the ink and the hand never wait for the book. */
const SLICE_MS = 8

function chapterVerses(kind: EnglishLeafText, surahId: number): EnglishVerse[] {
  return QuranRepository.surahContent(surahId).ayahs.map((verse) => ({
    ayah: verse.number,
    page: runtimeMushafCache?.pageOfAyah(surahId, verse.number) ?? 0,
    text: kind === 'translation' ? verse.translation : QuranRepository.glossLine(verse.words),
  }))
}

const sameChapter = (a: readonly EnglishVerse[] | undefined, b: readonly EnglishVerse[]) =>
  a?.length === b.length && a.every((verse, i) => verse.page === b[i]!.page && verse.text === b[i]!.text)

/**
 * Sets the English book of [kind] in slices, then calls [onReady]: the whole of it is half a
 * second's work and more. Does nothing when it is already set. Returns the way to give it up.
 */
export function prepareEnglishBook(kind: EnglishLeafText, onReady: () => void): () => void {
  const from = printing
  const before = editions.get(kind)
  if (!runtimeMushafCache?.layoutReady() || before?.printing === from) return () => {}
  const chapters: EnglishVerse[][] = []
  const builder = new EnglishBookBuilder()
  const count = QuranRepository.surahs().length
  let timer = 0
  const slice = () => {
    const until = performance.now() + SLICE_MS
    while (chapters.length < count) {
      if (performance.now() >= until) {
        timer = window.setTimeout(slice, 0)
        return
      }
      const surahId = chapters.length + 1
      const verses = chapterVerses(kind, surahId)
      builder.chapter(surahId, verses)
      chapters.push(verses)
    }
    // Set the same as before, it is the same book: nothing moves under the reader.
    const same = before != null && chapters.every((verses, i) => sameChapter(before.chapters[i], verses))
    editions.set(kind, {
      printing: from, chapters, alignments: new Map(),
      setting: same ? before.setting : ++settings,
      book: same ? before.book : builder.build(),
    })
    onReady()
  }
  timer = window.setTimeout(slice, 0)
  return () => window.clearTimeout(timer)
}

export function leafAlignment(kind: EnglishLeafText, surahId: number, ayah: number): EnglishAlignment {
  const alignments = editions.get(kind)?.alignments
  const key = `${surahId}:${ayah}`
  let alignment = alignments?.get(key)
  if (!alignment) {
    const words = verseOf(surahId, ayah)?.words ?? []
    alignment = englishAlignment(textOf(kind, surahId, ayah), words,
      QuranRepository.wordLemmas(surahId, ayah, words.length), kind === 'gloss')
    alignments?.set(key, alignment)
  }
  return alignment
}

/** The Arabic word a printed word of the leaf plays from. */
export function leafWordPosition(kind: EnglishLeafText, fragment: EnglishFragment, index: number): number {
  return leafAlignment(kind, fragment.surahId, fragment.ayah).positionAt(fragment, index)
}

/** The printed words of [fragment] that answer a search. */
export function leafFlashWords(kind: EnglishLeafText, fragment: EnglishFragment, hit: MushafSearchHit): number[] {
  return englishFlashWords(hit, fragment, textOf(kind, fragment.surahId, fragment.ayah),
    (index) => leafWordPosition(kind, fragment, index), leafAlignment(kind, fragment.surahId, fragment.ayah).positionsIn(fragment))
}

/** The place a search hit stands at: a verse the book carries over can have it on a later leaf. */
export function searchHitPlace(book: LeafBook, surahId: number, ayah: number, hit: MushafSearchHit): number | null {
  const { english, kind } = book
  if (!english || !kind || hit.text == null) return mushafWordPage(book, surahId, ayah, Math.min(...hit.positions))
  const first = book.pageOfAyah(surahId, ayah)
  if (first == null) return null
  for (let place = first; ; place += book.step) {
    const fragment = english(place).flatMap((block) => block.verses ?? [])
      .find((verse) => verse.surahId === surahId && verse.ayah === ayah)
    if (!fragment) return first
    if (leafFlashWords(kind, fragment, hit).length > 0) return place
    if (fragment.endsVerse) return first
  }
}

/** Null until the page map is on this device and, in English, the book is set ([prepareEnglishBook]). */
export function openLeafBook(english: boolean, kind: EnglishLeafText, facing: boolean): LeafBook | null {
  const cache = runtimeMushafCache
  if (!cache?.layoutReady()) return null
  if (!english) return arabicLeafBook(cache)
  const edition = editions.get(kind)
  if (!edition) return null
  return englishLeafBook(edition.book, kind, facing, (surahId, ayah) => verseOf(surahId, ayah)?.words.length ?? 0,
    (surahId, ayah) => leafAlignment(kind, surahId, ayah), edition.setting)
}

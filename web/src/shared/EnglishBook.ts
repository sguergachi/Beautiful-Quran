/** `EnglishBook.kt`, `EnglishLeaf.kt`, `EnglishWordAlignment.kt` and the English reading's plan. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { Word } from '../data/models'
import type { PreparedTimings } from './HighlightEngine'
import type { AudibleSilence } from './WaslByVoice'
import type { Rewind, RewindCovers } from './RepeatRewind'

/** One verse of a chapter's translation, in the order it is printed. */
export interface EnglishVerse {
  ayah: number
  /** The Madinah page the verse begins on. */
  page: number
  text: string
}

/** One verse on a leaf, or the part of it the leaf carries. */
export type EnglishFragment = shared.JsEnglishFragment
export type EnglishLeafBlock =
  | { surahId: number; basmalah: boolean; verses?: undefined }
  | { verses: EnglishFragment[]; surahId?: undefined; basmalah?: undefined }

/** The translation as leaves, numbered from 1. */
export interface EnglishBook {
  readonly leafCount: number
  /** [through], 0 to 1, picks among the leaves of a verse the book carried over. */
  leafOfVerse(surahId: number, ayah: number, through: number): number
  leaf(leaf: number): EnglishLeafBlock[]
}

/** Sets the book a chapter at a time, in order: the chapters are independent, so a frame can go between two. */
export class EnglishBookBuilder {
  private readonly core = new shared.JsEnglishBookBuilder()

  chapter(surahId: number, verses: readonly EnglishVerse[]): void {
    this.core.chapter(surahId, Int32Array.from(verses, (verse) => verse.ayah),
      Int32Array.from(verses, (verse) => verse.page), verses.map((verse) => verse.text))
  }

  build(): EnglishBook {
    return this.core.build() as EnglishBook
  }
}

export type EnglishAlignment = shared.JsEnglishAlignment

/** [text] as the book prints it; [wordByWord] when that is the words' own glosses. */
export function englishAlignment(
  text: string, words: readonly Word[], lemmas: readonly string[], wordByWord: boolean,
): EnglishAlignment {
  return shared.englishAlignment(text, words.map((word) => word.hafsTranslation ?? word.translation), lemmas.slice(),
    words.map((word) => word.hafs ?? word.arabic), wordByWord)
}

export type EnglishPlan = shared.JsEnglishPlan

export function englishPlan(
  alignment: EnglishAlignment,
  timings: PreparedTimings,
  words: readonly Word[],
  pauses: readonly AudibleSilence[],
  rewind: Rewind | null,
  policy: shared.JsInkPolicy,
): EnglishPlan {
  return shared.englishPlan(alignment, timings.core, words as Word[], pauses as AudibleSilence[], rewind, policy)
}

/** What one printed word of a leaf shows at one moment. */
export interface EnglishWordInk {
  /** How much of it is read ink, and how soft the edge is (shares of the word). */
  ink: number
  feather: number
  /** A repeat's orange: the letters it covers, how much of them is laid, its edge. */
  tintFrom: number
  tintTo: number
  tint: number
  tintFeather: number
  /** 1 while the edge is in the word, drying to 0 after it: the glimmer of fresh ink. */
  fresh: number
}

const STRIDE = shared.ENGLISH_INK_STRIDE.get()

/** The ink of one fragment, frame by frame. */
export class EnglishInk {
  private readonly core: shared.JsEnglishInk
  constructor(fragment: EnglishFragment, plan: EnglishPlan) {
    this.core = shared.englishInk(fragment, plan)
  }

  /** [coats]: how much orange each Arabic word wears, by position from 1. Read [word] before the next frame. */
  frame(inkMs: number, covers: RewindCovers | null, coats: Float32Array, rewindFeather: number, dryMs: number): Float32Array {
    return this.core.frame(inkMs, covers, coats, rewindFeather, dryMs)
  }

  static word(frame: Float32Array, index: number): EnglishWordInk {
    const at = index * STRIDE
    return {
      ink: frame[at]!, feather: frame[at + 1]!, tintFrom: frame[at + 2]!, tintTo: frame[at + 3]!,
      tint: frame[at + 4]!, tintFeather: frame[at + 5]!, fresh: frame[at + 6]!,
    }
  }
}

export const englishReferenceBlock: () => string = shared.englishReferenceBlock
export const englishHandPx: (probePx: number, measuredPx: number, wellPx: number) => number = shared.englishHandPx
export const englishLeadingEm: (measuredPx: number, wellPx: number, pitchesPx: number) => number = shared.englishLeadingEm
export const ENGLISH_LEADING_EM: number = shared.ENGLISH_LEADING_EM.get()
export const ENGLISH_MIN_LEADING_EM: number = shared.ENGLISH_MIN_LEADING_EM.get()

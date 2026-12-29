/** `EnglishTypography.kt`: how the English is set. From Kotlin/JS. */
import * as shared from '@bq/shared'

/** [typesetEnglish] undone character for character, for matching typed queries. */
export const foldEnglish = (text: string): string => shared.englishFold(text)

/** Closes the ayah without guessing sentence boundaries from capitalization. */
export function punctuateEnglishGlosses(glosses: readonly string[]): string[] {
  return shared.englishPunctuate(glosses as string[])
}

/** Coalesces Quran.com's shared multi-word phrases for continuous English prose. */
export function lyricizeEnglishGlosses(glosses: readonly string[], arabicWords: readonly string[]): string[] {
  return shared.englishLyricize(glosses as string[], arabicWords as string[])
}

/** Visible owner of a shared gloss when `requestedIndex` was coalesced. */
export function coalescedGlossOwnerIndex(
  glosses: readonly string[],
  arabicWords: readonly string[],
  requestedIndex: number,
): number | null {
  return shared.englishGlossOwner(glosses as string[], arabicWords as string[], requestedIndex) ?? null
}

/**
 * The translation as a typographer would set it. One character for one, so
 * ranges measured on the stored text land on the same letters; only a still-open
 * quotation gains its closers at the end, unless it runs on (`quoteContinues`).
 */
export const typesetEnglish = (raw: string, quoteContinues = false): string =>
  shared.englishTypeset(raw, quoteContinues)

/** Whether a quotation open at a verse's end carries on into the `next` one. */
export const quoteContinuesInto = (next: string | null | undefined): boolean =>
  shared.englishQuoteContinuesInto(next)

/** A surah name or gloss: apostrophes curled, nothing else touched. */
export const typesetEnglishName = (raw: string): string => shared.englishTypesetName(raw)

/** `TextParts.kt`: the order to download a work's parts in, and how far it has come. From Kotlin/JS. */
import * as shared from '@bq/shared'

/** Indexes into [firsts], the first verse (1..6236) of each part. */
export const textPartsNearest = (firsts: number[], verseId: number): number[] => shared.textPartsNearest(firsts, verseId)

/** How far a first download has come, in words; [verse] while the passage on it is still to come. */
export const textProgress = (share: number, waiting: boolean, verse: number | null): string =>
  shared.textProgressLine(share, waiting, verse)

/** Said of a work the reader asked for that Quran Foundation has withdrawn. */
export const TEXT_WITHDRAWN: string = shared.textWithdrawnLine()

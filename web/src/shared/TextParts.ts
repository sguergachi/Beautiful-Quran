/** `TextParts.kt`: the order to download a work's parts in, nearest the reader first. From Kotlin/JS. */
import * as shared from '@bq/shared'

/** Indexes into [firsts], the first verse (1..6236) of each part. */
export const textPartsNearest = (firsts: number[], verseId: number): number[] => shared.textPartsNearest(firsts, verseId)

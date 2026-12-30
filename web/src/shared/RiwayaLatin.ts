/** `RiwayaLatin.kt`: the Latin under a word another riwāya recites differently. From Kotlin/JS. */
import * as shared from '@bq/shared'

export const riwayaLatin = (hafs: string, reading: string, latin: string, opensVerse: boolean): string =>
  shared.riwayaLatin(hafs, reading, latin, opensVerse)

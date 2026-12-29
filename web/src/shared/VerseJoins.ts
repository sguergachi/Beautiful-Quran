/** `VerseJoins.kt`: whether a verse's end runs into the next one. From Kotlin/JS. */
import * as shared from '@bq/shared'

export function runsOn(verse: {
  joined: boolean
  ayah: number
  ayahCount: number
  pausesBetweenVerses: boolean
  repeatsVerse: boolean
  repeatRangeLast: number | null
}): boolean {
  return shared.verseRunsOn(verse.joined, verse.ayah, verse.ayahCount, verse.pausesBetweenVerses,
    verse.repeatsVerse, verse.repeatRangeLast)
}

/** Labels for Settings → Playback (Android `PlaybackScreen.kt`). */

export function verseGapLabel(seconds: number): string {
  return seconds === 0 ? 'None' : `${seconds} s`
}

/** The note under Settings' Playback row. */
export function playbackSummary(autoplayNextChapter: boolean, verseGapSeconds: number): string {
  const chapters = autoplayNextChapter ? 'Plays on to the next chapter' : "Stops at the chapter's end"
  return verseGapSeconds > 0 ? `${chapters} · ${verseGapSeconds} s between verses` : chapters
}

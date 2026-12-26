import { VERSE_GAP_AUTO } from './settings'

/** Labels for Settings → Playback (Android `PlaybackScreen.kt`). */

export function verseGapLabel(seconds: number): string {
  if (seconds === VERSE_GAP_AUTO) return 'Auto'
  return seconds === 0 ? 'None' : `${seconds} s`
}

/** The note under Settings' Playback row. */
export function playbackSummary(autoplayNextChapter: boolean, verseGapSeconds: number): string {
  const chapters = autoplayNextChapter ? 'Plays on to the next chapter' : "Stops at the chapter's end"
  if (verseGapSeconds === VERSE_GAP_AUTO) return `${chapters} · time to read each verse`
  return verseGapSeconds > 0 ? `${chapters} · ${verseGapSeconds} s between verses` : chapters
}

import { VERSE_GAP_AUTO } from '../data/settings'
import { BASMALAH_PLAYLIST_AYAH } from '../domain/Basmalah'

/**
 * The pause between verses (Settings → Playback): a moment of silence after
 * each verse before the next begins — Android `VerseGap.kt`.
 *
 * The player stops at the verse's audible end and starts the next clip after
 * the chosen silence. Nothing is spliced into the audio, so the files, their
 * clocks and the word timings stay exactly as they are. To the reader the
 * silence is still recitation: play intent holds throughout, the way a
 * reciter's own pause does.
 */

/**
 * Whether the verse that has just ended is followed by the silence. Only a
 * chapter's verses take it: not the basmalah that opens a chapter, and not
 * the end of the queue (nothing follows it) unless a repeat carries on.
 */
export function verseGapFollows(
  endedAyah: number | undefined,
  continues: boolean,
): boolean {
  if (endedAyah == null || endedAyah === BASMALAH_PLAYLIST_AYAH) return false
  return continues
}

/**
 * How long before the silence ends the next verse's cover begins to lift, so
 * it is clear of the first word's wash (the reader's FADE_LEAD_MS).
 */
export const VERSE_OPENING_LEAD_MS = 500

/** Unhurried silent reading, about 200 words a minute. */
const AUTO_MS_PER_WORD = 300
/** Even a two-word verse is given a breath. */
const AUTO_MIN_MS = 2_000

/**
 * How long the silence lasts. [setting] is milliseconds, or [VERSE_GAP_AUTO]
 * to give the verse's translation time to be read — Android `verseGapMs`.
 */
export function verseGapDurationMs(setting: number, translation: string): number {
  if (setting !== VERSE_GAP_AUTO) return setting
  const words = translation.split(/\s+/).filter(Boolean).length
  return Math.max(AUTO_MIN_MS, words * AUTO_MS_PER_WORD)
}

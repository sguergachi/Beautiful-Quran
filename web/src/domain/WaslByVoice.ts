/**
 * Whether the reciter joined two words or stopped between them, heard in the
 * verse's own audio rather than assumed from the text. Port of Android
 * `domain/WaslByVoice.kt`; the measurements behind the numbers are there and
 * in docs/TAJWEED_PACING.md.
 */
import type { Segment } from '../data/models'

export interface AudibleSilence { startMs: number; endMs: number }

/** How far from the next word's timed start the silence may begin or end. */
const JUNCTION_MS = 120
/** The shortest silence at an unmarked junction that is a stop, not a sound of the join. */
const BREATH_MS = 350

/** Waqf signs a reciter may stop at; ۙ (U+06D9) forbids a stop and is not one. */
export const marksStop = (arabic: string) => /[\u06D6\u06D7\u06D8\u06DA\u06DB\u06DC]/.test(arabic)

/** Whether [pauses] show a stop after [previousArabic], before the word timed from [boundaryMs]. */
export function stoppedBefore(previousArabic: string, boundaryMs: number, pauses: readonly AudibleSilence[]): boolean {
  const shortest = marksStop(previousArabic) ? 0 : BREATH_MS
  return pauses.some((p) => p.startMs <= boundaryMs + JUNCTION_MS && p.endMs >= boundaryMs - JUNCTION_MS &&
    p.endMs - p.startMs >= shortest)
}

/** First timed starts of the words that follow a marked stop: a pause there can be shallow. */
export function stopBoundaries(words: readonly { position: number; arabic: string }[], segments: readonly Segment[]): number[] {
  const firstStart = new Map<number, number>()
  let highWater = -Infinity
  for (const s of segments) {
    if (s.position <= highWater) continue
    highWater = s.position
    firstStart.set(s.position, s.startMs)
  }
  return words.slice(1).flatMap((next, i) =>
    marksStop(words[i]!.arabic) ? firstStart.get(next.position) ?? [] : [])
}

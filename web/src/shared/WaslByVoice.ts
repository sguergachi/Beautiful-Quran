/** `WaslByVoice.kt`: whether the reciter joined two words or stopped between them. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { Segment } from '../data/models'

/** A stretch of a verse with no voice in it, in media milliseconds. */
export interface AudibleSilence {
  startMs: number
  endMs: number
}

/** Whether the page marks a place to stop after this word. */
export const marksStop = (arabic: string): boolean => shared.waslMarksStop(arabic)

/** Whether one of [pauses] is a stop between [previousArabic] and the word timed from [boundaryMs]. */
export function stoppedBefore(
  previousArabic: string,
  boundaryMs: number,
  pauses: readonly AudibleSilence[],
): boolean {
  return pauses.length > 0 && shared.waslStopped(boundaryMs, pauses as AudibleSilence[], marksStop(previousArabic))
}

/** When each word that follows a marked stop is first timed. */
export function stopBoundaries(
  words: readonly { position: number; arabic: string }[],
  segments: readonly Segment[],
): number[] {
  return Array.from(shared.waslStopBoundaries(words as { position: number; arabic: string }[], segments as Segment[]))
}

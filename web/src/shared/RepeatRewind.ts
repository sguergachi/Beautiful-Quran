/** `RepeatRewind.kt`: the edge that leads the eye back to words a reciter is about to repeat. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { PreparedTimings } from './HighlightEngine'
import type { AudibleSilence } from './WaslByVoice'

export interface RewindSettings {
  minWords: number
  landMs: number
  easeIn: number
  /** How far the ink clock runs ahead of the voice: the run is laid on what is heard. */
  leadMs: number
}

/**
 * One frame: words `from` back to `to`, `at(position)` how much of each still
 * shows its old coat (1: untouched). `running` while the edge travels;
 * `orangeTarget` is the word still wearing an earlier repeat's orange;
 * `travel` is the edge's share of the run, for text in another word order.
 */
export type RewindCovers = shared.JsRewindCovers

/** A verse's rewinds. `heldWashMs` and `openingHoldMs` time the word before the jump and the word after it. */
export type Rewind = shared.JsRewind

/** [words] give each word's printed letters: a long word is crossed for longer. */
export function rewindPlan(
  timings: PreparedTimings,
  words: readonly { position: number; arabic: string }[],
  pauses: readonly AudibleSilence[],
  nearJumps: readonly AudibleSilence[],
  { minWords, landMs, easeIn, leadMs }: RewindSettings,
): Rewind {
  return shared.rewindPlan(timings.core, words as { position: number; arabic: string }[],
    pauses as AudibleSilence[], nearJumps as AudibleSilence[], minWords, landMs, easeIn, leadMs)
}

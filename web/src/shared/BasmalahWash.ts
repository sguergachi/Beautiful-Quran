/** `BasmalahWash.kt`: the calligraphy inked word by word with the voice. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { Segment } from '../data/models'
import type { Hold } from './tajweedPacing'

export const BASMALAH_WASH_WORDS: string[] = shared.BASMALAH_WASH_WORD_LIST.get()

/** How far across the artwork, right to left, each word ends. */
export const WORD_END_PROGRESS: number[] = Array.from(shared.BASMALAH_WASH_WORD_ENDS.get())

/** The widest soft edge that leaves the closing word untouched until its turn. */
export const MAX_FEATHER: number = shared.BASMALAH_WASH_MAX_FEATHER.get()

const BASMALAH_HOLD: Partial<Hold> = { maddAaridWaqf: true }

/** How far the wash has crossed the artwork, or null when [segments] do not time the four words. */
export function basmalahWashProgress(
  positionMs: number,
  segments: Segment[] | null | undefined,
  clipDurationMs = 0,
  hold: Partial<Hold> | null = BASMALAH_HOLD,
): number | null {
  if (!segments) return null
  return shared.basmalahWashAt(positionMs, segments, clipDurationMs, hold) ?? null
}

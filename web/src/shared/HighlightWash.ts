/** `HighlightWash.kt`: one word's ink, which stands still while the reciter is silent. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { AudibleSilence } from './WaslByVoice'

/** The media time one word's ink is laid over. */
export interface WashSpan {
  startMs: number
  durationMs: number
  /** The least time the word's meaning takes to settle, however short the word. */
  glossMinMs?: number
  /** The verse's silences. */
  quiet?: readonly AudibleSilence[]
  /** Where the voice ends, when the word is timed past it. */
  voicedEndMs?: number
  /** The ink waits until here to begin: a rewind is still crossing the word. */
  holdUntilMs?: number
  /** The share of the wash already run when held ink begins: its slow, unseen start. */
  openShare?: number
}

/** `progressAt(inkMs)` for the Arabic and `glossProgressAt(inkMs)` for the meaning under it, 0…1. */
export type WashClock = shared.JsWashClock

export const washClock = (span: WashSpan): WashClock => shared.washClock(span)

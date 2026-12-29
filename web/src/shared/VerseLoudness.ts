/** `VerseLoudness.kt`: where a verse's own audio falls quiet. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { PreparedTimings } from './HighlightEngine'
import type { AudibleSilence } from './WaslByVoice'

/** Decibels per hop, any reference; hop 0 is heard at [originMs]. */
export interface VerseLevels { hopMs: number; originMs: number; db: Float32Array }

export class VerseLoudness {
  private readonly core: shared.JsVerseLoudness

  constructor({ db, hopMs, originMs }: VerseLevels) {
    this.core = shared.verseLoudness(db, hopMs, originMs)
  }

  /** Every pause, given when each word after a marked stop is timed ([stopBoundaries]). */
  pauses(boundaries: readonly number[] = []): AudibleSilence[] {
    return this.core.pauses(Float64Array.from(boundaries))
  }

  /** The quiet, however shallow, before each place the reciter goes back to repeat. */
  quietBeforeJumps(timings: PreparedTimings): AudibleSilence[] {
    return this.core.quietBeforeJumps(timings.core)
  }
}

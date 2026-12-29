/** Web facade over the Kotlin/JS `:shared` module's `WaslByVoice` (Phase 1 KMP pilot). */
import * as shared from '@bq/shared'

export interface AudibleSilence {
  startMs: number
  endMs: number
}

export const JUNCTION_MS: number = shared.WASL_JUNCTION_MS_VALUE.get()
export const BREATH_MS: number = shared.WASL_BREATH_MS_VALUE.get()

export function stopped(
  boundaryMs: number,
  pauses: readonly AudibleSilence[],
  marked: boolean,
): boolean {
  const starts = new Float64Array(pauses.length)
  const ends = new Float64Array(pauses.length)
  for (let i = 0; i < pauses.length; i++) {
    starts[i] = pauses[i]!.startMs
    ends[i] = pauses[i]!.endMs
  }
  return shared.waslStopped(boundaryMs, starts, ends, marked)
}

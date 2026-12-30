/** `OutputLatency.kt`'s clock arithmetic, from Kotlin/JS. The web knows no route, only the delay Web Audio reports (`PlayerState.outputLagMs`). */
import * as shared from '@bq/shared'

/** The player's clock less what has not reached the ear yet; never negative. */
export function heardMs(mediaPositionMs: number, latencyMs: number): number {
  return shared.outputHeardMs(mediaPositionMs, latencyMs)
}

/** The clock words light on: [heardMs] plus a lead that never crosses into silence before [leadNotBeforeMs]. */
export function highlightMs(
  mediaPositionMs: number,
  latencyMs: number,
  leadMs = 0,
  leadNotBeforeMs?: number | null,
): number {
  return shared.outputHighlightMs(mediaPositionMs, latencyMs, leadMs, leadNotBeforeMs)
}

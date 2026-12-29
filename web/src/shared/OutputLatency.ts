/** Web facade over the Kotlin/JS `:shared` module's `OutputLatency` (Phase 1 KMP pilot). */
import * as shared from '@bq/shared'

export const NON_BLUETOOTH_LEAD_MS: number = shared.OUTPUT_NON_BLUETOOTH_LEAD_MS.get()

export function routeLeadMs(bluetoothOutput: boolean): number {
  return shared.outputRouteLeadMs(bluetoothOutput)
}

export function mediaLagMs(additionalLagMs: number | null, playbackSpeed: number): number {
  return shared.outputMediaLagMs(additionalLagMs, playbackSpeed)
}

export function heardMs(mediaPositionMs: number, latencyMs: number): number {
  return shared.outputHeardMs(mediaPositionMs, latencyMs)
}

export function highlightMs(
  mediaPositionMs: number,
  latencyMs: number,
  leadMs = 0,
  leadNotBeforeMs?: number | null,
  openingWordMs = 0,
  openingFadeMs = 0,
): number {
  return shared.outputHighlightMs(
    mediaPositionMs,
    latencyMs,
    leadMs,
    leadNotBeforeMs,
    openingWordMs,
    openingFadeMs,
  )
}

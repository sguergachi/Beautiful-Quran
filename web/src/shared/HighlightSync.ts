/** `HighlightSync.kt`: the player's coarse clock turned into the smooth one ink runs on. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { ActiveInfo, PreparedTimings } from './HighlightEngine'

export interface HighlightItem { surah: number; ayah: number; reciter: number }

export interface HighlightPlaybackSample {
  item: HighlightItem
  positionMs: number
  sampledAtNanos: number
  isPlaying: boolean
  isBuffering: boolean
  speed: number
  clockRevision: number
  inkGeneration: number
}

export interface HighlightTimingContext { revision: number; timings: PreparedTimings; voiceStartMs: number }

export interface HighlightCalibration {
  outputLagWallMs: number
  wordLeadMs: number
  /** Wall time a verse's first word is given to ink before the lead builds up. 0 unless set. */
  openingFadeMs?: number
  /** Slew small corrections out of the clock instead of snapping to them. On unless false. */
  smoothCorrections?: boolean
}

/** What was last heard from the player. The clock itself lives in [core], on the Kotlin side. */
export interface HighlightSyncState {
  readonly sample: HighlightPlaybackSample
  readonly suspended: boolean
  /** How far the ink runs ahead as the voice ends. */
  readonly closingLeadMs: number
  readonly core: shared.JsHighlightState
}

export interface HighlightFrame {
  item: HighlightItem
  inkGeneration: number
  timingRevision: number
  mediaMs: number
  heardMs: number
  inkMs: number
  occurrence: number | null
  active: ActiveInfo | null
  phase: 'MissingTimings' | 'WaitingForVoice' | 'Speaking' | 'GapHold' | 'Paused' | 'Buffering' | 'Completed'
  linearProgress: number
}

const UNCALIBRATED: HighlightCalibration = { outputLagWallMs: 0, wordLeadMs: 0 }

/** The state after hearing [sample]; [previous] itself when the sample is older than what is already known. */
export function sampleHighlight(
  previous: HighlightSyncState | null,
  sample: HighlightPlaybackSample,
  timing: HighlightTimingContext,
  calibration: HighlightCalibration = UNCALIBRATED,
): HighlightSyncState {
  const core = shared.highlightSample(
    previous?.core, sample, timing.revision, timing.timings.core, timing.voiceStartMs, calibration,
  )
  return previous && core === previous.core ? previous : { sample, suspended: core.suspended, closingLeadMs: core.closingLeadMs, core }
}

export function highlightFrame(state: HighlightSyncState, atNanos: number): HighlightFrame {
  const frame: HighlightFrame = shared.highlightFrame(state.core, atNanos)
  frame.item = state.sample.item
  return frame
}

/** Stops the clock while the page is out of sight: it must not run on without being told where the voice is. */
export function suspendHighlight(state: HighlightSyncState, atNanos: number): HighlightSyncState {
  const core = shared.highlightSuspend(state.core, atNanos)
  return { ...state, suspended: core.suspended, core }
}

import type { HighlightPlaybackSample } from '../shared/HighlightSync'
import type { PlayerState } from './player'

/** Route delay past this is a bad reading, not a speaker. */
const MAX_OUTPUT_LAG_MS = 500
const OUTPUT_LAG_STEP_MS = 20

/** The reported route delay, held steady while the browser's estimate jitters. */
export function steadyOutputLag(previousMs: number, reportedMs: number): number {
  const lag = Math.min(MAX_OUTPUT_LAG_MS, Math.max(0, Number.isFinite(reportedMs) ? reportedMs : 0))
  return Math.abs(lag - previousMs) < OUTPUT_LAG_STEP_MS ? previousMs : Math.round(lag)
}

/**
 * The player's published state as the highlight clock hears it. The sample is
 * timed by when the position was read, not by when this state is handled.
 */
export function clockSample(ps: PlayerState, inkGeneration = ps.inkGeneration ?? 0): HighlightPlaybackSample | null {
  const np = ps.nowPlaying
  if (!np) return null
  return {
    item: { surah: np.surahId, ayah: np.ayah, reciter: np.reciterId },
    positionMs: Math.max(0, ps.positionMs),
    sampledAtNanos: (ps.positionReadAtMs ?? performance.now()) * 1e6,
    isPlaying: ps.isPlaying,
    isBuffering: ps.isBuffering || (ps.isPlaying && ps.advances === false),
    speed: ps.speed,
    clockRevision: ps.clockRevision ?? 0,
    inkGeneration,
  }
}

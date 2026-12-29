/** `FastForwardPolicy.kt`: a skip lands mid-way through a long verse before leaving it. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { Segment } from '../data/models'

export type FastForwardAction =
  | { kind: 'midpoint'; ayah: number; positionMs: number }
  | { kind: 'ayah'; ayah: number }
  | { kind: 'none' }

export const MIDPOINT_SEEK_GRACE_MS: number = shared.FAST_FORWARD_MIDPOINT_GRACE_MS.get()

export function fastForwardAction(args: {
  ayah: number
  positionMs: number
  ayahCount: number
  midpointMs: number | null
  /** The verse whose midpoint was already used, so a slow seek is not asked for twice. 0 for none. */
  midpointConsumedForAyah: number
}): FastForwardAction {
  return shared.fastForwardAction(
    args.ayah, args.positionMs, args.ayahCount, args.midpointMs, args.midpointConsumedForAyah, MIDPOINT_SEEK_GRACE_MS,
  )
}

/** What to pass as `midpointConsumedForAyah` after [action]. */
export function nextConsumedAyah(action: FastForwardAction): number {
  return action.kind === 'midpoint' ? action.ayah : 0
}

/** Where a long verse's second half begins, or null for one too short to split. */
export function midpointMs(segments: readonly Segment[]): number | null {
  return shared.fastForwardMidpointMs(segments as Segment[]) ?? null
}

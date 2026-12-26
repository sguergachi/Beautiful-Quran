import { inkAlpha, InkState } from './InkEngine'

/**
 * A fade spent evenly in *perceived* ink: the eye reads it by ratio, so
 * 27% → 35% looks as big a step as 77% → 100%. Android `glossFadeAlpha`.
 */
export function glossFadeAlpha(progress: number, resting: number, full: number): number {
  const p = Math.min(1, Math.max(0, progress))
  if (resting <= 0 || full <= 0) return resting + (full - resting) * p
  return resting * (full / resting) ** p
}

/** Upcoming → Active ink for secondary lines that never letter-reveal. */
export function wordFadeAlpha(progress: number): number {
  return glossFadeAlpha(progress, inkAlpha(InkState.Upcoming), 1)
}

/** Combined block-translation ink strength used for diagnostics and tests. */
export function ayahTranslationAlpha(dimmed: boolean): number {
  const base = 0.66
  return dimmed ? base * inkAlpha(InkState.Upcoming) : base
}

export const TRANSLITERATION_COLOR_ALPHA = 0.55

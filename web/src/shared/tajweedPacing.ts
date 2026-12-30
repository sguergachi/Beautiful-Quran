/** `TajweedPacing.kt`: how a word's ink dwells on its held letters. From Kotlin/JS. */
import * as shared from '@bq/shared'

export interface Hold {
  madd: boolean
  ghunnah: boolean
  waqf: boolean
  connect: boolean
  isAyahFinal: boolean
  cruiseCap: number
  waqfShare: number
  waqfLengthScale: number
  creep: number
  maddAaridWaqf: boolean
}

/** Ink position by share of the word's time: `at(t)`, `atLetters(t)`, `forWash(feather)`, `cutTo(share)`, `tempo(…)`. */
export type PacingCurve = shared.JsPacingCurve

/** The word's curve, or null when nothing in it is held. What [options] leaves out keeps Kotlin's default. */
export function tajweedCurve(
  arabic: string,
  spokenFraction = 1,
  options: Partial<Hold> = {},
  prevArabic?: string,
): PacingCurve | null {
  return shared.tajweedCurve(arabic, spokenFraction, options, prevArabic) ?? null
}

/** Letters the reciter voices: silent wasl, assimilated lām and silent alif excluded. */
export function voicedLetters(arabic: string): number {
  return shared.tajweedVoicedLetters(arabic)
}

/** Whether [prevArabic]'s noon runs into [arabic], and the share of it the shared letter takes. */
export function connection(prevArabic: string, arabic: string): { prefixFraction: number } | null {
  const prefixFraction = shared.tajweedConnectionPrefix(prevArabic, arabic)
  return prefixFraction == null ? null : { prefixFraction }
}

export function waslPrefixStart(sweepMs: number, minPrefixMs: number = shared.TAJWEED_DEFAULT_WASL_PREFIX_MS.get()): number {
  return shared.tajweedWaslPrefixStart(sweepMs, minPrefixMs)
}

export function waslPrefixCompletion(
  sweepMs: number,
  minPrefixMs: number = shared.TAJWEED_DEFAULT_WASL_PREFIX_MS.get(),
  maxCompletion: number = shared.TAJWEED_DEFAULT_WASL_HANDOFF.get(),
): number {
  return shared.tajweedWaslPrefixCompletion(sweepMs, minPrefixMs, maxCompletion)
}

/** How far the next word's shared letter is inked at [t] of this word. */
export function connectionProgress(t: number, start?: number, completion = 1): number {
  return start == null ? shared.tajweedConnectionDefaultAt(t) : shared.tajweedConnectionAt(t, start, completion)
}

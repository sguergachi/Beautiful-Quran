import { tajweedCurve, voicedLetters, type PacingCurve } from '../../domain/tajweedPacing'
import { cubicBezierEase } from '../theme/Fade'
/**
 * Visual word-ink policy — port of Android `ui/reader/InkEngine.kt`.
 * Pure decision functions; no DOM.
 */
import type { ActiveWord, Segment } from '../../data/models'
import { MAX_FEATHER, basmalahWashProgress } from '../../domain/BasmalahWash'

export enum InkState {
  Plain = 'Plain',
  Upcoming = 'Upcoming',
  Active = 'Active',
  Recited = 'Recited',
}

export interface InkWord {
  state: InkState
  repeat: boolean
}

export interface InkTuning {
  tajweedPacing: boolean
  pacedFeather: number
  holdMadd: boolean
  holdGhunnah: boolean
  holdWaqf: boolean
  holdConnect: boolean
  /** Ink stands still while the reciter is silent ([WashClock]). */
  silenceGate: boolean
  /** Draw a written join only where the reciter made it ([stoppedBefore]). */
  waslByVoice: boolean
  cruiseCap: number
  waqfShare: number
  waqfLengthScale: number
  holdCreep: number
  waslPrefixMs: number
  waslHandoff: number
  upcomingAlpha: number
  inkFadeMs: number
  ayahMarkFadeMs: number
  recessMs: number
  minSweepMs: number
  maxSweepMs: number
  /** Shortest wall time the gloss under a word takes to fade in ([glossMinWordMs]). */
  glossFadeMinMs: number
  /** Tempo floor for short Arabic words, in voiced letters (0 = off). Android `Tuning.tempoSweepLetters`. */
  tempoSweepLetters: number
  repeatSweepMs: number
  repeatFadeOutMs: number
  /** Dissolve of the white-gold first-gloss glint (see [glinting]) back to
   * plain recited ink once the voice moves on to the next word. */
  glintFadeMs: number
  washFeather: number
  sweepEaseX1: number
  sweepEaseY1: number
  sweepEaseX2: number
  sweepEaseY2: number
}

/** Matches --chrome-recede-ms: surrounding ink and controls fade together. */
export const CHROME_RECEDE_MS = 520

export const DEFAULT_TUNING: InkTuning = {
  tajweedPacing: true,
  pacedFeather: 1.1092,
  holdMadd: true,
  holdGhunnah: true,
  holdWaqf: true,
  holdConnect: true,
  silenceGate: true,
  waslByVoice: true,
  cruiseCap: 1.4185,
  waqfShare: 0.5932,
  waqfLengthScale: 1,
  holdCreep: 0.3,
  waslPrefixMs: 120,
  waslHandoff: 0.45,
  upcomingAlpha: 0.2661,
  inkFadeMs: CHROME_RECEDE_MS,
  ayahMarkFadeMs: CHROME_RECEDE_MS,
  recessMs: CHROME_RECEDE_MS,
  minSweepMs: 260,
  maxSweepMs: 8_000,
  glossFadeMinMs: 1_000,
  tempoSweepLetters: 3,
  repeatSweepMs: 450,
  repeatFadeOutMs: 1_800,
  glintFadeMs: 1_000,
  washFeather: 1.8,
  // A real ease-in: the first 30% of the word inks about 10% of it.
  sweepEaseX1: 0.55,
  sweepEaseY1: 0,
  sweepEaseX2: 0.75,
  sweepEaseY2: 0.9,
}

let tuning: InkTuning = { ...DEFAULT_TUNING }

export function getTuning(): InkTuning {
  return tuning
}

export function setTuning(next: Partial<InkTuning> | InkTuning): void {
  tuning = { ...tuning, ...next }
}

export function resetTuning(): void {
  tuning = { ...DEFAULT_TUNING }
  highlightLeadMs = DEFAULT_HIGHLIGHT_LEAD_MS
}

export function inkAlpha(state: InkState): number {
  return state === InkState.Upcoming ? tuning.upcomingAlpha : 1
}

export function wordState(
  position: number,
  activeWord: ActiveWord | null | undefined,
  isActiveAyah: boolean,
  dimmed: boolean,
): InkState {
  if (!isActiveAyah) return dimmed ? InkState.Upcoming : InkState.Plain
  if (!activeWord) return InkState.Upcoming
  if (position === activeWord.wordPosition) return activeWord.finished ? InkState.Recited : InkState.Active
  if (position < activeWord.wordPosition) return InkState.Recited
  if (position <= activeWord.highWater) return InkState.Recited
  return InkState.Upcoming
}

export function inRepeatChain(
  position: number,
  activeWord: ActiveWord | null | undefined,
): boolean {
  if (!activeWord) return false
  return activeWord.isRepeat && !activeWord.finished &&
    position >= activeWord.repeatStart &&
    position <= activeWord.wordPosition
}

export function word(
  position: number,
  activeWord: ActiveWord | null | undefined,
  isActiveAyah: boolean,
  dimmed: boolean,
): InkWord {
  return {
    state: wordState(position, activeWord, isActiveAyah, dimmed),
    repeat: isActiveAyah && inRepeatChain(position, activeWord),
  }
}

/** Android ships 240 (`InkEngine.DEFAULT_HIGHLIGHT_LEAD_MS`), tuned on the phone's clock; the web clock is its own. */
export const DEFAULT_HIGHLIGHT_LEAD_MS = 0

/** Word-ink lead (ms). Live-tunable on Android; web keeps the shipped default. */
let highlightLeadMs = DEFAULT_HIGHLIGHT_LEAD_MS

export function getHighlightLeadMs(): number {
  return highlightLeadMs
}

export function setHighlightLeadMs(ms: number): void {
  highlightLeadMs = Math.max(0, Math.trunc(ms))
}

/**
 * Effective min letter-sweep duration. Short holds scale up to this so the
 * wash still breathes; highlight lead already starts word ink early, so that
 * lead is spent on a longer soft reveal. Port of Android `minSweepFloorMs`.
 */
export function minSweepFloorMs(): number {
  return Math.min(
    tuning.maxSweepMs,
    Math.max(1, tuning.minSweepMs + Math.max(0, highlightLeadMs)),
  )
}

export function sweepMs(
  activeWord: ActiveWord | null | undefined,
  playbackSpeed: number,
): number | null {
  if (!activeWord) return null
  // Kotlin `toInt()` truncates; use the same boundary semantics on web.
  const raw = Math.max(0, Math.trunc(activeWord.durationMs / playbackSpeed))
  // Floor at minSweep + lead so short holds / wasl still breathe. Incomplete
  // washes finish after handoff (WordUnit / HafsWord) rather than snapping.
  const floor = minSweepFloorMs()
  if (raw <= 0) return floor
  return Math.min(tuning.maxSweepMs, Math.max(floor, raw))
}

/** One-letter words would otherwise trail for three letters' time. */
export const MAX_TEMPO_STRETCH = 2

/**
 * Port of Android `InkEngine.tempoSweepMs`: stretch a short Arabic word's
 * wash so its letters bloom at the reciter's per-letter pace (3:8 إِذۡ, 503 ms,
 * used to ink each letter ~2.4x faster than هَدَيۡتَنَا). Visual only — the wasl
 * carry-in stays on the voiced duration; paced words are left alone.
 */
export function tempoSweepMs(
  sweep: number | null,
  arabic: string | null | undefined,
  paced: boolean,
): number | null {
  if (sweep == null) return null
  const letters = tuning.tempoSweepLetters
  if (paced || arabic == null || letters <= 0) return sweep
  const voiced = voicedLetters(arabic)
  if (voiced <= 0 || voiced >= letters) return sweep
  const stretch = Math.min(letters / voiced, MAX_TEMPO_STRETCH)
  return Math.min(tuning.maxSweepMs, Math.max(sweep, Math.trunc(sweep * stretch)))
}

/** Android `InkEngine.ShortWordLead`: a short next word borrows its bloom
 * time from the end of the active word instead of trailing past its own end. */
export interface ShortWordLead {
  borrowMs: number
  share: number
  reach: number
}
export const MAX_LEAD_SHARE = 0.35
export const MIN_LEAD_MS = 40
/** The wash's eased clock at the tuned curve. Android `InkEngine.sweepEasing`. */
export const sweepEase = (x: number) =>
  cubicBezierEase(x, tuning.sweepEaseX1, tuning.sweepEaseY1, tuning.sweepEaseX2, tuning.sweepEaseY2)
/** Lead-in progress of the short word at [u] (0..1 across the borrowed tail). */
export function leadAt(lead: ShortWordLead, u: number): number {
  return sweepEase(Math.min(1, Math.max(0, u)) * lead.share)
}
/**
 * The gloss under a word fades on its own clock, never in less than
 * [InkTuning.glossFadeMinMs] of wall time, a short-word lead included. This is
 * what the word's own part must at least take: [sweepWallMs] is its wash,
 * [leadShare] the share of the whole fade a lead ran before it.
 * Android `InkEngine.glossMinWordMs`.
 */
export function glossMinWordMs(sweepWallMs: number | null, leadShare: number): number {
  if (sweepWallMs == null || sweepWallMs <= 0) return 0
  const share = Math.min(0.9, Math.max(0, leadShare))
  return Math.max(0, Math.round(tuning.glossFadeMinMs - (sweepWallMs * share) / (1 - share)))
}
/** The gloss fade's shape (smoothstep): the wash's ease-in, right for a moving
 * edge, reads as the whole line snapping dark. Android `InkEngine.glossFade`. */
export function glossFade(u: number): number {
  const t = Math.min(1, Math.max(0, u))
  return t * t * (3 - 2 * t)
}
/** The time 0..1 at which [glossFade] reaches [v]. */
export function glossFadeInverse(v: number): number {
  const c = Math.min(1, Math.max(0, v))
  return 0.5 - Math.sin(Math.asin(1 - 2 * c) / 3)
}
/** Android `InkEngine.nextSweepMs`. */
export function nextSweepMs(activeWord: ActiveWord | null | undefined, playbackSpeed: number): number | null {
  const next = activeWord?.nextDurationMs
  if (next == null) return null
  const raw = Math.max(0, Math.trunc(next / playbackSpeed))
  return Math.min(tuning.maxSweepMs, Math.max(minSweepFloorMs(), raw))
}
/** Android `InkEngine.shortWordLead`. */
export function shortWordLead(
  activeSweepMs: number | null,
  activePaced: boolean,
  activeRepeat: boolean,
  nextArabic: string | null | undefined,
  nextSweep: number | null,
  nextPaced: boolean,
  connected: boolean,
): ShortWordLead | null {
  if (activeSweepMs == null || nextSweep == null || nextArabic == null) return null
  if (activePaced || activeRepeat || nextPaced || connected) return null
  const visual = tempoSweepMs(nextSweep, nextArabic, false)
  if (visual == null) return null
  const borrow = Math.min(visual - nextSweep, Math.trunc(activeSweepMs * MAX_LEAD_SHARE))
  if (borrow < MIN_LEAD_MS) return null
  const share = borrow / (nextSweep + borrow)
  return { borrowMs: borrow, share, reach: sweepEase(share) }
}
/** Android `InkEngine.visualSweepMs`. */
export function visualSweepMs(
  sweep: number | null,
  arabic: string | null | undefined,
  paced: boolean,
  ledIn: boolean,
  lending: ShortWordLead | null,
): number | null {
  const base = ledIn ? sweep : tempoSweepMs(sweep, arabic, paced)
  if (base == null) return null
  return lending ? Math.max(minSweepFloorMs(), base - lending.borrowMs) : base
}
/** Android `InkEngine.paces`: the tajweed gate alone. */
export function paces(arabic: string, isAyahFinal: boolean, prevArabic?: string): boolean {
  const t = getTuning()
  if (!t.tajweedPacing) return false
  return tajweedCurve(arabic, 1, {
    madd: t.holdMadd, ghunnah: t.holdGhunnah, waqf: t.holdWaqf, connect: t.holdConnect,
    isAyahFinal, cruiseCap: t.cruiseCap, waqfShare: t.waqfShare, waqfLengthScale: t.waqfLengthScale,
    creep: t.holdCreep,
  }, prevArabic) != null
}

/** Android InkEngine.pacing: capture the tuned curve once at Active entry. */
/** The held sound a next verse's first letter is already said in (Android `InkEngine.MEETING_BLOOM_MS` and after). */
export const MEETING_BLOOM_MS = 480
export const MIN_MEETING_MS = 220
export const HELD_LETTER_FEATHER = 0.2
export const heldLetterProgress = (prefixFraction: number) =>
  Math.min(1, (prefixFraction + HELD_LETTER_FEATHER) / (1 + HELD_LETTER_FEATHER))

export function pacing(arabic: string, word: ActiveWord, isAyahFinal: boolean, prevArabic?: string, feather?: number): PacingCurve | null {
  const t = getTuning()
  if (!t.tajweedPacing) return null
  return tajweedCurve(arabic, word.durationMs > 0 ? (word.spokenMs ?? word.durationMs) / word.durationMs : 1, {
    madd: t.holdMadd, ghunnah: t.holdGhunnah, waqf: t.holdWaqf, connect: t.holdConnect,
    isAyahFinal, cruiseCap: t.cruiseCap, waqfShare: t.waqfShare, waqfLengthScale: t.waqfLengthScale,
    creep: t.holdCreep,
  }, prevArabic)?.forWash(feather ?? t.pacedFeather) ?? null
}

/**
 * Whether the word should wear the fresh-ink glint. Being Active *is* the
 * whole word-side gate — every Active entry re-runs the wash (including
 * seeks / repeats), and the sheen rides that wash. Themes opt in via the
 * `--glint` accent (see `glintEnabled` in render/inkWash).
 * Port of Android `InkEngine.glinting`.
 */
export function glinting(state: InkState): boolean {
  return state === InkState.Active
}

export function prefaceState(isActive: boolean, dimmed: boolean): InkState {
  if (isActive) return InkState.Active
  if (dimmed) return InkState.Upcoming
  return InkState.Plain
}

/**
 * How far the basmalah calligraphy wash has traveled (0..1) across the SVG.
 *
 * With the lead-in clip's word [segments] (Al-Fatihah 1:1, always the same
 * file) the wash is locked to the voice: each word owns the band of artwork its
 * glyphs cover — see `domain/BasmalahWash`. That is the shipped path; the ramp
 * below is the fallback for timings that are missing, still loading, or not the
 * plain four words. The fallback settles at [PREFACE_WASH_SETTLE_FRACTION] so
 * the feathered edge finishes before audio ends.
 * Port of Android `InkEngine.prefaceWashProgress`.
 */
export function prefaceWashProgress(
  positionMs: number,
  durationMs: number,
  segments?: Segment[] | null,
): number {
  const t = getTuning()
  const paced = basmalahWashProgress(positionMs, segments, durationMs, t.tajweedPacing ? {
    madd: t.holdMadd, ghunnah: t.holdGhunnah, waqf: t.holdWaqf, connect: t.holdConnect,
    cruiseCap: t.cruiseCap, waqfShare: t.waqfShare, waqfLengthScale: t.waqfLengthScale,
    creep: t.holdCreep, maddAaridWaqf: true,
  } : null)
  if (paced != null) return paced
  return prefaceRampProgress(positionMs, durationMs)
}

/**
 * Feather of the calligraphy wash: the tuned `washFeather`, capped by what this
 * four-word-wide artwork can carry without inking the closing word before the
 * reciter reaches it. Port of Android `InkEngine.prefaceFeather`.
 */
export function prefaceFeather(): number {
  return Math.min(tuning.washFeather, MAX_FEATHER)
}

/** Plain clip-clock ramp — the no-timings fallback of [prefaceWashProgress]. */
export function prefaceRampProgress(positionMs: number, durationMs: number): number {
  if (durationMs <= 0) return 0
  if (positionMs <= 0) return 0
  const settleAt = Math.max(1, Math.trunc(durationMs * PREFACE_WASH_SETTLE_FRACTION))
  if (positionMs >= settleAt) return 1
  return Math.min(1, Math.max(0, positionMs / settleAt))
}

/**
 * Advance the calligraphy wash without allowing a playlist clock reset to
 * uncover ink that has already settled.
 */
export function advancePrefaceWashProgress(
  previousProgress: number,
  positionMs: number,
  durationMs: number,
  segments?: Segment[] | null,
): number {
  return Math.max(previousProgress, prefaceWashProgress(positionMs, durationMs, segments))
}

/** Fraction of the lead-in clip at which the SVG wash must be fully settled. */
export const PREFACE_WASH_SETTLE_FRACTION = 0.88

export const InkEngine = {
  State: InkState,
  get tuning() {
    return getTuning()
  },
  set tuning(v: InkTuning) {
    setTuning(v)
  },
  wordState,
  pacing,
  inRepeatChain,
  word,
  minSweepFloorMs,
  sweepMs,
  glinting,
  prefaceState,
  prefaceWashProgress,
  prefaceRampProgress,
  prefaceFeather,
  advancePrefaceWashProgress,
  PREFACE_WASH_SETTLE_FRACTION,
  DEFAULT_HIGHLIGHT_LEAD_MS,
  getHighlightLeadMs,
  setHighlightLeadMs,
  inkAlpha,
  resetTuning,
  setTuning,
  getTuning,
}

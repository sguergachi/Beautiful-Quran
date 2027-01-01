/**
 * How a word's ink behaves: Android's `InkPolicy.kt`, from Kotlin/JS, over the
 * web's own tuning, word lead and easing. No decisions live here.
 */
import * as shared from '@bq/shared'
import { cubicBezierEase } from '../theme/Fade'
import { highlightAdvanceMs } from '../../shared/ReciterSync'
import type { PacingCurve } from '../../shared/tajweedPacing'
import type { ActiveWord, Segment } from '../../data/models'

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
  /** English reading's extra word lead. */
  englishLeadMs: number
  /** Wall time a verse's first word is given to ink before the lead builds up. */
  openingFadeMs: number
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
  /** Tempo floor for short Arabic words, in voiced letters (0 = off).  */
  tempoSweepLetters: number
  repeatSweepMs: number
  repeatFadeOutMs: number
  /** The edge that washes back over read words before a repeat ([RepeatRewind]). */
  rewindPulse: boolean
  rewindFeather: number
  /** A jump back of at least this many words gets one. */
  rewindMinWords: number
  /** How long after the voice returns the edge lands. */
  rewindLandMs: number
  /** Where in the run its breath draws hardest. */
  rewindEaseIn: number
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
export const CHROME_RECEDE_MS: number = shared.INK_CHROME_RECEDE_MS.get()

/** The shipped feel, the same numbers Android ships (`InkKnobs.kt`). */
export const DEFAULT_TUNING = shared.inkTuningDefaults() as InkTuning

let tuning: InkTuning = { ...DEFAULT_TUNING }

export function getTuning(): InkTuning {
  return tuning
}

export function setTuning(next: Partial<InkTuning>): void {
  tuning = { ...tuning, ...next }
}

/** Unread ink alpha on Nightfall: a touch above paper so faded words stay visible. */
const NIGHT_UPCOMING_ALPHA = 0.45

/** Upcoming (unread) ink alpha, lifted on Nightfall where faint cream dims fast. */
export function upcomingAlpha(): number {
  const theme = typeof document === 'undefined' ? '' : document.documentElement?.getAttribute('data-theme')
  const base = getTuning().upcomingAlpha
  return theme === 'dark' ? Math.max(base, NIGHT_UPCOMING_ALPHA) : base
}

export function resetTuning(): void {
  tuning = { ...DEFAULT_TUNING }
  highlightLeadMs = DEFAULT_HIGHLIGHT_LEAD_MS
}

/** Android's lead (`OutputLatency.WORD_LEAD_MS`). */
export const DEFAULT_HIGHLIGHT_LEAD_MS = shared.outputWordLeadMs()

let highlightLeadMs = DEFAULT_HIGHLIGHT_LEAD_MS

/** How far word ink runs ahead of the voice, in ms. */
export function getHighlightLeadMs(): number {
  return highlightLeadMs
}

/**
 * Android `readerHighlightCalibration` and `closingInkLeadMs`. The ink runs
 * [wordLeadMs] ahead of the voice. A verse's last word is held [closingLeadMs]
 * longer, never more than [reachedMs] (what the clock has built up), so it ends
 * with the voice; the reciter's advance is a correction and not a lead, and
 * English keeps its own verse clock. The browser does not say where the sound
 * goes, so every output gets the non-Bluetooth lead.
 */
export function readerLead(reciterId: number, english: boolean, reachedMs = Infinity) {
  const ahead = getHighlightLeadMs() + shared.outputNonBluetoothLeadMs() +
    (english ? Math.trunc(getTuning().englishLeadMs) : 0)
  return {
    wordLeadMs: ahead + highlightAdvanceMs(reciterId),
    closingLeadMs: english ? 0 : Math.max(0, Math.min(ahead, reachedMs)),
  }
}

export function setHighlightLeadMs(ms: number): void {
  highlightLeadMs = Math.max(0, Math.trunc(ms))
}

/** The wash's eased clock at the tuned curve. */
export const sweepEase = (x: number) =>
  cubicBezierEase(x, tuning.sweepEaseX1, tuning.sweepEaseY1, tuning.sweepEaseX2, tuning.sweepEaseY2)

/** Android's ink policy at the live tuning; exported for the Kotlin that plans whole verses. */
export const policy = new shared.JsInkPolicy(getTuning, getHighlightLeadMs, sweepEase)

type Lit = ActiveWord | null | undefined

export function inkAlpha(state: InkState): number {
  return policy.inkAlpha(state)
}

/** [activeWord] counts only while its verse is the active one: the web hands focus over with the voice. */
export function wordState(position: number, activeWord: Lit, isActiveAyah: boolean, dimmed: boolean): InkState {
  return policy.wordState(position, isActiveAyah ? activeWord : null, isActiveAyah, dimmed) as InkState
}

/** Whether the word belongs to the run of words the reciter went back to. */
export function inRepeatChain(position: number, activeWord: Lit): boolean {
  return policy.inRepeatChain(position, activeWord)
}

export function word(position: number, activeWord: Lit, isActiveAyah: boolean, dimmed: boolean): InkWord {
  return {
    state: wordState(position, activeWord, isActiveAyah, dimmed),
    repeat: isActiveAyah && inRepeatChain(position, activeWord),
  }
}

/** Shortest wash a word gets, however briefly it is said. */
export function minSweepFloorMs(): number {
  return policy.minSweepFloorMs()
}

/** Wall time of the active word's wash, or null when nothing is lit. */
export function sweepMs(activeWord: Lit, playbackSpeed: number): number | null {
  return policy.sweepMs(activeWord, playbackSpeed) ?? null
}

/** The same for the word after it. */
export function nextSweepMs(activeWord: Lit, playbackSpeed: number): number | null {
  return policy.nextSweepMs(activeWord, playbackSpeed) ?? null
}

/** A short word's wash, stretched so its letters bloom at the reciter's pace. */
export function tempoSweepMs(sweep: number | null, arabic: string | null | undefined, paced: boolean): number | null {
  return policy.tempoSweepMs(sweep, arabic, paced) ?? null
}

/** What a short next word borrows from the end of the active one. */
export interface ShortWordLead {
  borrowMs: number
  share: number
  reach: number
}

export function shortWordLead(
  activeSweepMs: number | null,
  activePaced: boolean,
  activeRepeat: boolean,
  nextArabic: string | null | undefined,
  nextSweep: number | null,
  nextPaced: boolean,
  connected: boolean,
): ShortWordLead | null {
  return policy.shortWordLead(activeSweepMs, activePaced, activeRepeat, nextArabic, nextSweep, nextPaced, connected)
}

/** Lead-in progress of the short word at [u] (0..1 across the borrowed tail). */
export function leadAt(lead: ShortWordLead, u: number): number {
  return policy.leadAt(lead, u)
}

/** The active word's drawn wash, after what it borrowed or lends. */
export function visualSweepMs(
  sweep: number | null,
  arabic: string | null | undefined,
  paced: boolean,
  ledIn: boolean,
  lending: ShortWordLead | null,
): number | null {
  return policy.visualSweepMs(sweep, arabic, paced, ledIn, lending) ?? null
}

/** Least wall time the word's own part of its gloss fade takes; [leadShare] ran before it. */
export function glossMinWordMs(sweepWallMs: number | null, leadShare: number): number {
  return policy.glossMinWordMs(sweepWallMs, leadShare)
}

/** The gloss fade's shape, and the time 0..1 at which it reaches [v]. */
export function glossFade(u: number): number {
  return policy.glossFade(u)
}

export function glossFadeInverse(v: number): number {
  return policy.glossFadeInverse(v)
}

/** Whether tajweed would pace this word: the gate alone. */
export function paces(arabic: string, isAyahFinal: boolean, prevArabic?: string): boolean {
  return policy.paces(arabic, isAyahFinal, prevArabic)
}

/**
 * How the word's ink dwells on its held letters, or null for the plain sweep.
 * [next] is the word the reciter runs on to, undefined at a stop; [voice] is how
 * long he sounds this one and the verse's beat, in ms of the recording.
 */
export function pacing(
  arabic: string,
  activeWord: ActiveWord,
  isAyahFinal: boolean,
  prevArabic?: string,
  feather: number = tuning.pacedFeather,
  next?: string,
  voice: { voicedMs: number; beatMs: number | null } = { voicedMs: activeWord.durationMs, beatMs: null },
): PacingCurve | null {
  return policy.pacing(arabic, activeWord, isAyahFinal, prevArabic, feather, next ?? null, voice.voicedMs, voice.beatMs) ?? null
}

/** A long plain word's ink shows as its voice arrives: the clock its wash eases from, or null for the plain one. */
export function washOpening(voicedMs: number, start = 0) {
  return policy.washOpening(voicedMs, start) ?? null
}

/** The held sound a next verse's first letter is already said in. */
export const MEETING_BLOOM_MS: number = shared.INK_MEETING_BLOOM_MS.get()
export const MIN_MEETING_MS: number = shared.INK_MIN_MEETING_MS.get()
export const HELD_LETTER_FEATHER: number = shared.INK_HELD_LETTER_FEATHER.get()

/** The share of a wash that runs before any ink can be seen. */
export function unseenShare(paced: boolean): number {
  return policy.unseenShare(paced)
}

export function heldLetterProgress(prefixFraction: number): number {
  return policy.heldLetterProgress(prefixFraction)
}

/** Whether the word wears the fresh-ink glint. Themes opt in via `--glint` (`glintEnabled` in render/inkWash). */
export function glinting(state: InkState): boolean {
  return policy.glinting(state)
}

/** The chapter's basmalah. The web never dims it while it is being recited. */
export function prefaceState(isActive: boolean, dimmed: boolean): InkState {
  return policy.prefaceState(isActive, dimmed && !isActive) as InkState
}

/** How far the calligraphy's wash has crossed (0..1): by its words' [segments], or a plain ramp without them. */
export function prefaceWashProgress(positionMs: number, durationMs: number, segments?: Segment[] | null): number {
  return policy.prefaceWashProgress(positionMs, durationMs, segments)
}

export function prefaceRampProgress(positionMs: number, durationMs: number): number {
  return policy.prefaceRampProgress(positionMs, durationMs)
}

export function prefaceFeather(): number {
  return policy.prefaceFeather()
}

/** [prefaceWashProgress], never uncovering settled ink when the playlist clock resets. */
export function advancePrefaceWashProgress(
  previousProgress: number,
  positionMs: number,
  durationMs: number,
  segments?: Segment[] | null,
): number {
  return Math.max(previousProgress, prefaceWashProgress(positionMs, durationMs, segments))
}

/** Fraction of the lead-in clip at which the calligraphy must be fully inked. */
export const PREFACE_WASH_SETTLE_FRACTION: number = shared.INK_PREFACE_WASH_SETTLE_FRACTION.get()

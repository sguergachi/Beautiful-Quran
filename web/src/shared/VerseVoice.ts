/** `VerseVoice.kt`, `LightGraph.kt`, `SpokenLight.kt`: what a reciter's voice does, and the light it gives a word. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { Segment } from '../data/models'
import type { WashClock } from './HighlightWash'

/** A recording's strength and pitch by the hop of some 20 ms, as the engine measures them (`VoiceHops.kt`). */
export interface VoiceHops {
  rows: Float32Array
  hopMs: number
  /** Where the first hop begins on the player's clock. */
  originMs: number
}

/** A verse's voice as judged (`VoiceTrack`); opaque, but for what a worker hands over. */
export interface VoiceTrack {
  hopMs: number
  originMs: number
  rms: Float32Array
  pitchHz: Float32Array
  pitchLeadHops: Float32Array
  voiced: Int8Array
  rateHz: Float32Array
  usesAmplitude: Int8Array
  gain: Float32Array
  eventStart: Int32Array
}

/** Finds the tarjīʿ worth showing, by the rules and dials this reciter ships with. */
export const judgeVoice = ({ rows, hopMs, originMs }: VoiceHops, reciterId: number): VoiceTrack =>
  shared.judgeVoice(rows, hopMs, originMs, reciterId)

/** A verse's voice shared out among the words it is said in. */
export type VerseLight = shared.JsVerseLight
export const verseLight = (track: VoiceTrack, segments: readonly Segment[], reciterId: number): VerseLight =>
  new shared.JsVerseLight(track, segments as Segment[], reciterId)

/** One saying of a word as light: `hear` the moment, then read `level` (1 at rest) and `heat`. */
export type SpokenLight = shared.JsSpokenLight
export const spokenLight = (position: number, clock: WashClock, speed: number, heldFromMs: number | null): SpokenLight =>
  new shared.JsSpokenLight(position, clock, speed, heldFromMs)

/** The reciter's beat through the verse, which tells a held letter from a slow one. */
export const verseBeatMs = (words: readonly { position: number; arabic: string }[], segments: readonly Segment[]): number | null =>
  shared.voiceBeatMs(words as { position: number; arabic: string }[], segments as Segment[]) ?? null

/** When the reciter begins to hold a letter of [arabic]; null where tajweed holds nothing. */
export const heldFromMs = (arabic: string, clock: WashClock, beatMs: number | null, stops: boolean, prevArabic?: string): number | null =>
  shared.voiceHeldFromMs(arabic, clock, beatMs, stops, prevArabic ?? null) ?? null

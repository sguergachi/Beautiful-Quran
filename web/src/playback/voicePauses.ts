/**
 * Where the reciter actually stops, read from the verse's own audio. Port of
 * the detection rules in Android `EnglishPauses.kt`; see docs/TAJWEED_PACING.md.
 *
 * Word timings rarely mark a pause, so a breath or a waqf sits inside a word.
 * Android reads the loudness from the MP3's coded spectrum; here it comes from
 * the 8 kHz mono PCM the tarjīʿ worker already has, on the same ~13 ms hop.
 */
import type { AudibleSilence } from '../domain/WaslByVoice'

const QUIET_DB = -20
const MIN_MS = 180
const MEDIAN_MS = 70
const BRIDGE_MS = 80
/** A marked stop can be shallow: Alafasy's in 3:7 sits only 15–19 dB under his voice. */
const MARKED_DB = -12
const MARKED_MIN_MS = 150
const MARKED_BEFORE_MS = 600
const MARKED_AFTER_MS = 800

/** A verse's loudness, median-filtered, in dB under its 95th percentile; hop 0 is heard at [originMs]. */
export interface Loudness { hopMs: number; originMs: number; db: Float32Array }

/** [levels] in dB per hop, median-filtered and put relative to the verse's 95th percentile. */
export function loudness(levels: ArrayLike<number>, hopMs: number, originMs = 0): Loudness {
  const hops = levels.length
  if (hops < 4) return { hopMs, originMs, db: new Float32Array(0) }
  const half = Math.max(1, Math.trunc(MEDIAN_MS / hopMs / 2))
  const reference = Float32Array.from(levels).sort()[Math.trunc((hops - 1) * 0.95)]!
  const window = new Float32Array(2 * half + 1)
  const db = new Float32Array(hops)
  for (let h = 0; h < hops; h++) {
    for (let k = 0; k < window.length; k++) window[k] = levels[Math.min(hops - 1, Math.max(0, h - half + k))]!
    db[h] = window.sort()[half]! - reference
  }
  return { hopMs, originMs, db }
}

/** [loudness] of 8 kHz mono [pcm]. */
export function pcmLoudness(pcm: Float32Array, hopSamples = 104): Loudness {
  const levels = new Float32Array(Math.floor(pcm.length / hopSamples))
  for (let h = 0; h < levels.length; h++) {
    let sum = 0
    for (let i = h * hopSamples; i < (h + 1) * hopSamples; i++) sum += pcm[i]! ** 2
    levels[h] = 10 * Math.log10(sum / hopSamples + 1e-12)
  }
  return loudness(levels, hopSamples / 8)
}

function runs({ hopMs, originMs, db }: Loudness, threshold: number, from = 0, to = db.length): AudibleSilence[] {
  const at = (hop: number) => Math.max(0, Math.trunc(originMs + hop * hopMs))
  const out: AudibleSilence[] = []
  for (let h = from; h < to; h++) {
    if (db[h]! >= threshold) continue
    const startMs = at(h)
    while (h < to && db[h]! < threshold) h++
    const last = out.at(-1)
    if (last && startMs - last.endMs <= BRIDGE_MS) last.endMs = at(h)
    else out.push({ startMs, endMs: at(h) })
  }
  return out
}

/** The longest shallow quiet around a marked stop whose next word starts at [boundaryMs]. */
function pauseNear(verse: Loudness, boundaryMs: number): AudibleSilence[] {
  const hop = (ms: number) => Math.min(verse.db.length, Math.max(0, Math.trunc((ms - verse.originMs) / verse.hopMs)))
  return runs(verse, MARKED_DB, hop(boundaryMs - MARKED_BEFORE_MS), hop(boundaryMs + MARKED_AFTER_MS))
    .filter((p) => p.endMs - p.startMs >= MARKED_MIN_MS)
    .sort((a, b) => b.endMs - b.startMs - (a.endMs - a.startMs))
    .slice(0, 1)
}

/** Every pause of a verse whose marked stops lead into words timed at [stopBoundaries], in order, none overlapping. */
export function voicePauses(verse: Loudness, stopBoundaries: readonly number[] = []): AudibleSilence[] {
  const all = [
    ...runs(verse, QUIET_DB).filter((p) => p.endMs - p.startMs >= MIN_MS),
    ...stopBoundaries.flatMap((boundary) => pauseNear(verse, boundary)),
  ].sort((a, b) => a.startMs - b.startMs)
  const merged: AudibleSilence[] = []
  for (const pause of all) {
    const last = merged.at(-1)
    if (last && pause.startMs <= last.endMs) last.endMs = Math.max(last.endMs, pause.endMs)
    else merged.push(pause)
  }
  return merged
}

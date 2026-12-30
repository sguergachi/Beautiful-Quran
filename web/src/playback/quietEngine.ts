/**
 * Android's `QuietLevels.kt` for the web: a verse's loudness and its voice,
 * read straight from the MP3 by the same C (native/quiet), built to
 * WebAssembly. No decoder and no samples: a minute of recitation takes a few
 * tens of milliseconds of a worker's time.
 */
import type { VerseLevels } from '../shared/VerseLoudness'
import type { VoiceHops } from '../shared/VerseVoice'

/** The speech band the energy is summed over: above it is sibilance and codec noise. */
const BAND_HZ = 4000
/** Samples per MP3 granule, in MPEG-1 and MPEG-2 alike. */
const GRANULE = 576
/** Where in its granule a level is heard (`QS_CENTRE` in quiet.h). */
const CENTRE = 0.8
/** `QS_HOP_FIELDS` in quiet.h. */
const FIELDS = 6

interface Engine {
  memory: WebAssembly.Memory
  alloc(bytes: number): number
  qs_read(mp3: number, bytes: number, db: number, most: number, rate: number, band: number, trim: number, voice: number): number
  qs_step(rate: number): number
  qs_hops(samples: number, n: number, rate: number, hop: number, out: number): number
}

/**
 * The verse in [mp3], or null if no MP3 audio is there. [voice] also measures
 * the voice, for about three times the work.
 */
export function readVerse(engine: WebAssembly.Module, mp3: Uint8Array, voice: boolean): { levels: VerseLevels; voice: VoiceHops | null } | null {
  // An instance to each verse: it is made in no time, and a long verse's memory goes with it.
  const c = new WebAssembly.Instance(engine, { math: { log2: Math.log2, log10: Math.log10, cos: Math.cos } }).exports as unknown as Engine
  const room = (bytes: number): number => {
    const at = c.alloc(bytes)
    if (!at) throw new RangeError('the voice engine is out of memory')
    return at
  }
  const bytes = room(mp3.length)
  new Uint8Array(c.memory.buffer).set(mp3, bytes)
  // A granule takes at least 24 bytes (8 kbit/s at 8 kHz); 64 spare.
  const most = Math.floor(mp3.length / 24) + 64
  const db = room(most * 4)
  const meta = room(12)
  const n = c.qs_read(bytes, mp3.length, db, most, meta, BAND_HZ, meta + 4, voice ? meta + 8 : 0)
  if (n < 0) throw new RangeError('the voice engine is out of memory')
  // Its memory moves as it grows: looked at only now, and again after more is asked for.
  const [rate, trim, samples] = new Int32Array(c.memory.buffer, meta, 3) as unknown as [number, number, number]
  if (n < 4 || rate <= 0) return null
  const hopMs = (GRANULE * 1000) / rate
  const startMs = (-trim * 1000) / rate
  const levels = { db: new Float32Array(c.memory.buffer, db, n).slice(), hopMs, originMs: CENTRE * hopMs + startMs }
  if (!samples) return { levels, voice: null }
  const step = c.qs_step(rate)
  const slow = Math.floor(rate / step)
  /** About 20 ms (`quiet_jni.c`). */
  const hop = Math.floor((slow + 25) / 50)
  const kept = n * (GRANULE / step)
  const out = room(4 * FIELDS * (Math.floor(kept / hop) + 1))
  const count = c.qs_hops(samples, kept, slow, hop, out)
  if (count < 0) throw new RangeError('the voice engine is out of memory')
  return {
    levels,
    voice: count === 0 ? null : {
      rows: new Float32Array(c.memory.buffer, out, count * FIELDS).slice(), hopMs: (hop * step * 1000) / rate, originMs: startMs,
    },
  }
}

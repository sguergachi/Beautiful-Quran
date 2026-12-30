import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { washClock } from '../HighlightWash'
import { heldFromMs, judgeVoice, spokenLight, verseLight, type VoiceHops, type VoiceTrack } from '../VerseVoice'

const FIELDS = 6
/** A word its reciter was recorded saying, as the engine heard it (Android's own fixtures). */
function capture(name: string): { hops: VoiceHops; ms: number } {
  const at = (file: string) => readFileSync(new URL(`../../../../app/src/test/resources/tarji/${file}`, import.meta.url))
  const bytes = at(`${name}.hops`)
  const rows = new Float32Array(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.length))
  const { hopContentDurationMs: hopMs } = JSON.parse(at(`${name}_tuned.json`).toString()) as { hopContentDurationMs: number }
  return { hops: { rows, hopMs, originMs: 0 }, ms: (rows.length / FIELDS) * hopMs }
}
const word = (position: number, startMs: number, endMs: number) => ({ position, startMs, endMs })

/** The levels a word is given, each 10 ms of it, as it is said. */
function levels(track: VoiceTrack, reciterId: number, ms: number, lightInk: boolean, held: number | null = null) {
  const clock = washClock({ startMs: 0, durationMs: ms })
  const light = verseLight(track, [word(1, 0, ms)], reciterId)
  const spoken = spokenLight(1, clock, 1, held)
  const said: { level: number; heat: number }[] = []
  for (let at = 0; at < ms; at += 10) {
    spoken.hear(light, at, true, lightInk)
    said.push({ level: spoken.level, heat: spoken.heat })
  }
  return said
}
const swing = (said: { level: number }[]) => Math.max(...said.map((s) => s.level)) - Math.min(...said.map((s) => s.level))

describe("the voice as a word's light", () => {
  it.each([['abbad_3_7_w36', 24], ['tawfeek_114_2_w2', 20]] as const)(
    '%s trembles, by its own reciter', (name, reciter) => {
      const { hops, ms } = capture(name)
      const track = judgeVoice(hops, reciter)
      expect(track.gain.some((g) => g > 0.5)).toBe(true)
      expect(swing(levels(track, reciter, ms, true))).toBeGreaterThan(0.1)
      // What the page draws without the GPU trembles too.
      expect(swing(levels(track, reciter, ms, false))).toBeGreaterThan(0.1)
    })

  it.each([['minshawi_5_2_w14', 4], ['alafasy_2_51_w8', 1]] as const)(
    '%s keeps still, as its reciter means it to', (name, reciter) => {
      const { hops, ms } = capture(name)
      expect(swing(levels(judgeVoice(hops, reciter), reciter, ms, true))).toBe(0)
    })

  it('survives being handed over by a worker', () => {
    const { hops, ms } = capture('abbad_3_7_w36')
    const track = judgeVoice(hops, 24)
    expect(levels(structuredClone(track), 24, ms, true)).toEqual(levels(track, 24, ms, true))
  })

  it('climbs, and grows hot, as a held letter rises; only in Light Ink', () => {
    const n = 200, hopMs = 20
    const track: VoiceTrack = {
      hopMs, originMs: 0, rms: new Float32Array(n).fill(0.1), pitchLeadHops: new Float32Array(n),
      pitchHz: Float32Array.from({ length: n }, (_, i) => 200 * 2 ** ((i * hopMs) / 1000 / 4)),
      voiced: new Int8Array(n).fill(1), rateHz: new Float32Array(n), usesAmplitude: new Int8Array(n),
      gain: new Float32Array(n), eventStart: new Int32Array(n).fill(-1),
    }
    const said = levels(track, 1, 3000, true, 1000)
    expect(said[80]!.level).toBeCloseTo(1, 2)
    expect(said[290]!.level).toBeGreaterThan(1.02)
    expect(said[290]!.heat).toBeGreaterThan(0)
    expect(swing(levels(track, 1, 3000, false, 1000))).toBe(0)
  })

  it('is at rest until the verse has been heard, then comes in softly', () => {
    const { hops, ms } = capture('abbad_3_7_w36')
    const light = verseLight(judgeVoice(hops, 24), [word(1, 0, ms)], 24)
    const spoken = spokenLight(1, washClock({ startMs: 0, durationMs: ms }), 1, null)
    spoken.hear(null, 500, true, true)
    expect(spoken.level).toBe(1)
    spoken.hear(light, 510, true, true)
    expect(Math.abs(spoken.level - 1)).toBeLessThan(0.02)
  })

  it('knows a letter the reciter holds from a word he does not', () => {
    const clock = washClock({ startMs: 5000, durationMs: 3000 })
    const held = heldFromMs('ٱلضَّآلِّينَ', clock, null, true)
    expect(held).toBeGreaterThan(5000)
    expect(held).toBeLessThan(8000)
    expect(heldFromMs('مِن', clock, null, false)).toBeNull()
  })
})

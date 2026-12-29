import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { pcmLevels } from '../../playback/verseLevels'
import { VerseLoudness } from '../VerseLoudness'

const voicePauses = (levels: { hopMs: number; originMs: number; db: Float32Array }, stops?: number[]) =>
  new VerseLoudness(levels).pauses(stops)
const loudness = (levels: ArrayLike<number>, hopMs: number, originMs = 0) => ({ hopMs, originMs, db: Float32Array.from(levels) })

/** Android EnglishPausesTest: the rules, without its English clocks. */
describe('voice pauses', () => {
  const pcm = (quietFrom: number, quietTo: number) => Float32Array.from({ length: 24_000 }, (_, i) =>
    (i / 8 >= quietFrom && i / 8 < quietTo ? 0.01 : 0.5) * Math.sin(i * 0.3))
  const raw = (levels: number[], hopMs = 20) => ({ hopMs, originMs: 0, db: Float32Array.from(levels) })

  it.each([160, undefined])('finds a breath inside a word, not a short dip (hop %s)', (hop) => {
    const found = voicePauses(pcmLevels(pcm(1200, 1600), hop))
    expect(found).toHaveLength(1)
    expect(Math.abs(found[0]!.startMs - 1200)).toBeLessThanOrEqual(40)
    expect(Math.abs(found[0]!.endMs - 1600)).toBeLessThanOrEqual(40)
    expect(voicePauses(pcmLevels(pcm(1200, 1300), hop))).toEqual([])
  })
  it('counts a shallow quiet only next to a marked stop', () => {
    const verse = raw(Array.from({ length: 3000 }, (_, h) => {
      const ms = h * 20
      return (ms >= 53_140 && ms < 53_540) || (ms >= 25_000 && ms < 25_400) ? -15 : 0
    }))
    expect(voicePauses(verse)).toEqual([])
    expect(voicePauses(verse, [53_135])).toEqual([{ startMs: 53_140, endMs: 53_540 }])
  })
  it('puts granule levels on the player clock', () => {
    const hop = (576 * 1000) / 44_100, origin = 0.8 * hop - (1105 * 1000) / 44_100
    const levels = (from: number, to: number, quiet: number, voice: number) => Array.from({ length: 400 }, (_, g) => {
      const heard = origin + g * hop
      return heard >= from && heard < to ? quiet : voice
    })
    const [deep] = voicePauses(loudness(levels(2000, 2400, -60, -10), hop, origin))
    expect(Math.abs(deep!.startMs - 2000)).toBeLessThanOrEqual(hop)
    expect(Math.abs(deep!.endMs - 2400)).toBeLessThanOrEqual(hop)
    const [marked] = voicePauses(loudness(levels(3000, 3300, -16, -3), hop, origin), [3290])
    expect(Math.abs(marked!.startMs - 3000)).toBeLessThanOrEqual(hop)
  })
  it('hears nothing in audio too short to judge', () => {
    expect(voicePauses(pcmLevels(new Float32Array(300)))).toEqual([])
  })
  it("finds Android's pauses in Android's levels", () => {
    const lines = readFileSync(new URL('../../../../app/src/test/resources/silence-parity.txt', import.meta.url), 'utf8')
      .split('\n').filter((line) => !line.startsWith('#'))
    if (lines.at(-1) === '') lines.pop()
    expect(lines.length % 4).toBe(0)
    expect(lines.length).toBeGreaterThan(0)
    for (let i = 0; i < lines.length; i += 4) {
      const [hop, origin] = lines[i + 1]!.split(' ').map(Number)
      const found = voicePauses(loudness(Float32Array.from(lines[i + 2]!.split(' ').map(Number)), hop!, origin))
      expect(found.map((p) => `${p.startMs}-${p.endMs}`).join(' '), lines[i]).toBe(lines[i + 3]!.trim())
    }
  })
})

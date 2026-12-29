import { describe, expect, it } from 'vitest'
import type { Segment } from '../../data/models'
import { PreparedTimings } from '../HighlightEngine'
import { heardMs, highlightMs } from '../OutputLatency'

const activeWord = (segments: Segment[], ms: number) =>
  PreparedTimings.prepare(segments).activeInfo(ms)?.position ?? null

describe('OutputLatency', () => {
  it('heardMs subtracts latency and never goes negative', () => {
    expect(heardMs(1_000, 180)).toBe(820)
    expect(heardMs(50, 180)).toBe(0)
    expect(heardMs(1_000, 0)).toBe(1_000)
  })

  it('highlightMs advances the clock by lead after lag', () => {
    expect(highlightMs(3_800, 0, 1_200)).toBe(5_000)
    expect(highlightMs(1_000, 180, 1_200)).toBe(2_020)
    expect(highlightMs(1_000, 180, 0)).toBe(heardMs(1_000, 180))
    expect(highlightMs(50, 180, 0)).toBe(0)
  })

  it('word lead does not move the heard clock used by non-word surfaces', () => {
    expect(heardMs(1_000, 180)).toBe(820)
    expect(highlightMs(1_000, 180, 1_200)).toBe(2_020)
  })

  it('word lead cannot cross encoded opening silence', () => {
    const segments: Segment[] = [
      { position: 1, startMs: 1_179, endMs: 2_094 },
      { position: 2, startMs: 2_094, endMs: 2_814 },
    ]
    const duringSilence = highlightMs(1_100, 0, 114, segments[0]!.startMs)
    expect(duringSilence).toBe(1_100)
    expect(activeWord(segments, duringSilence)).toBeNull()

    const voiceStart = highlightMs(1_179, 0, 114, segments[0]!.startMs)
    expect(voiceStart).toBe(1_179)
    expect(activeWord(segments, voiceStart)).toBe(1)
  })

  it('word lead ramps in after the first word so handoff settle cannot skip it', () => {
    const gate = 210
    const lead = 114
    expect(highlightMs(210, 0, lead, gate)).toBe(210)
    expect(highlightMs(260, 0, lead, gate)).toBe(310)
    expect(highlightMs(324, 0, lead, gate)).toBe(438)
    expect(highlightMs(260, 0, lead)).toBe(374)
    // A voice that begins with its file ramps too, so a short first word is seen.
    expect(highlightMs(0, 0, 540, 0)).toBe(0)
    expect(highlightMs(240, 0, 540, 0)).toBe(480)
    expect(highlightMs(600, 0, 540, 0)).toBe(1_140)
  })
})

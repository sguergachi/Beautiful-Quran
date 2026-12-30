import { describe, expect, it } from 'vitest'
import traces from '../../../../shared/src/commonTest/resources/clock_traces.json'
import { PreparedTimings } from '../../shared/HighlightEngine'
import { highlightFrame, sampleHighlight, suspendHighlight, type HighlightSyncState } from '../../shared/HighlightSync'
import { clockSample } from '../clockSample'
import type { PlayerState } from '../player'

/**
 * `ClockTraceReplayTest.kt` replays the same file. Here each sample goes in as
 * the player's published state, so the web adapter is under test too.
 */
describe('recorded clock traces', () => {
  const timings = PreparedTimings.prepare(traces.words.map(([position, startMs, endMs]) =>
    ({ position: position!, startMs: startMs!, endMs: endMs! })))

  for (const scenario of traces.scenarios) {
    it(`${scenario.name}: ${scenario.why}`, () => {
      let state: HighlightSyncState | null = null
      for (const event of scenario.events as Record<string, any>[]) {
        if (event.type === 'sample') {
          const ps = {
            ...event, nowPlaying: { surahId: 1, ayah: 1, reciterId: 1 }, positionReadAtMs: event.readAtMs,
          } as unknown as PlayerState
          state = sampleHighlight(state, clockSample(ps)!, { revision: 0, timings, voiceStartMs: 0 },
            { outputLagWallMs: event.outputLagMs, wordLeadMs: 0 })
        } else if (event.type === 'suspend') {
          state = suspendHighlight(state!, event.atMs * 1e6)
        } else {
          const frame = highlightFrame(state!, event.atMs * 1e6)
          const label = `at ${event.atMs}`
          expect(Math.abs(frame.inkMs - event.voiceMs), label).toBeLessThanOrEqual(event.toleranceMs)
          expect(frame.active?.position, label).toBe(event.word)
          expect(frame.phase, label).toBe(event.phase)
        }
      }
    })
  }

  it('times a sample by when it was read, however late it is handled', () => {
    const ps = { nowPlaying: { surahId: 1, ayah: 1, reciterId: 1 }, positionMs: 40, positionReadAtMs: 1234,
      isPlaying: true, isBuffering: false, speed: 1 } as unknown as PlayerState
    expect(clockSample(ps)!.sampledAtNanos).toBe(1234e6)
  })
})

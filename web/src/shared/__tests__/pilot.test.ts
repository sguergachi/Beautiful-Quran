import * as rawShared from '@bq/shared'
import { describe, expect, it } from 'vitest'
import * as KotlinBasmalah from '../Basmalah'
import * as KotlinOutputLatency from '../OutputLatency'
import { ReciterSync, highlightAdvanceMs } from '../ReciterSync'
import * as KotlinWasl from '../WaslByVoice'
import * as TsBasmalah from '../../domain/Basmalah'
import * as TsOutputLatency from '../../domain/OutputLatency'
import { marksStop, stoppedBefore } from '../../domain/WaslByVoice'

/**
 * Phase-1 KMP pilot parity: proves Vite/Vitest loads and calls the real
 * Kotlin/JS ES module emitted from `:shared` across all four pilot files.
 * `web/src/domain/ReciterSync.ts` is already deleted; the other three twins
 * are cross-checked here until their full Phase-3 migrations.
 */
describe('Kotlin/JS :shared Phase-1 pilot', () => {
  it('ReciterSync runs from Kotlin/JS with expected table', () => {
    const expectedOffsets = new Map<number, number>([
      [1, 50], [2, 50], [3, 50], [4, 50], [5, 50], [6, 50],
      [7, 150],
      [9, 200],
      [14, 50], [16, 50], [17, 50], [18, 50], [19, 50],
      [20, 100], [21, 100], [22, 100], [23, 100], [24, 100], [25, 100], [26, 100],
    ])
    for (let id = 0; id <= 30; id++) {
      const expected = expectedOffsets.get(id) ?? 0
      expect(highlightAdvanceMs(id), `reciter ${id}`).toBe(expected)
      expect(ReciterSync.highlightAdvanceMs(id)).toBe(expected)
    }
    expect(ReciterSync.PHONEME_ALIGNED_IDS).toEqual([1, 2, 3, 4, 5, 6, 14, 16, 17, 18, 19])
  })

  it('Basmalah matches TS twin across all 114 surahs', () => {
    expect(KotlinBasmalah.BASMALAH_UTHMANI).toBe(TsBasmalah.BASMALAH_UTHMANI)
    expect(KotlinBasmalah.SURAH_WITHOUT_BASMALAH).toBe(TsBasmalah.SURAH_WITHOUT_BASMALAH)
    expect(KotlinBasmalah.BASMALAH_PLAYLIST_AYAH).toBe(TsBasmalah.BASMALAH_PLAYLIST_AYAH)
    expect(KotlinBasmalah.SURAH_FATIHA).toBe(TsBasmalah.SURAH_FATIHA)
    expect(KotlinBasmalah.BASMALAH_WORD_COUNT).toBe(4)
    for (let s = 1; s <= 114; s++) {
      expect(KotlinBasmalah.surahOpensWithBasmalahPreface(s), `surah ${s}`).toBe(
        TsBasmalah.surahOpensWithBasmalahPreface(s),
      )
    }
  })

  it('WaslByVoice.stopped matches TS twin over Float64Array boundary', () => {
    const cases: Array<[string, Array<{ startMs: number; endMs: number }>]> = [
      ['رَبِّنَاۗ', [{ startMs: 9_840, endMs: 10_023 }]],
      ['رَبِّنَاۗ', [{ startMs: 9_992, endMs: 11_800 }]],
      ['هُدٗى', [{ startMs: 9_993, endMs: 10_202 }]],
      ['هُدٗى', [{ startMs: 9_967, endMs: 10_267 }]],
      ['هُدٗى', [{ startMs: 9_344, endMs: 10_036 }]],
      ['هُدٗى', [{ startMs: 9_658, endMs: 10_063 }]],
      ['رَبِّنَاۗ', [{ startMs: 8_800, endMs: 9_600 }]],
      ['رَبِّنَاۗ', []],
    ]
    for (const [prev, pauses] of cases) {
      expect(KotlinWasl.stopped(10_000, pauses, marksStop(prev))).toBe(
        stoppedBefore(prev, 10_000, pauses),
      )
    }
    expect(KotlinWasl.JUNCTION_MS).toBe(120)
    expect(KotlinWasl.BREATH_MS).toBe(350)
  })

  it('waslStopped rejects mismatched pauseStart/pauseEnd lengths', () => {
    expect(() =>
      rawShared.waslStopped(
        10_000,
        new Float64Array([9_900, 10_100]),
        new Float64Array([10_050]),
        true,
      ),
    ).toThrow(/equal length/)
  })

  it('OutputLatency matches TS twin on shared API and exposes Kotlin-only helpers', () => {
    expect(KotlinOutputLatency.NON_BLUETOOTH_LEAD_MS).toBe(100)
    expect(KotlinOutputLatency.routeLeadMs(false)).toBe(100)
    expect(KotlinOutputLatency.routeLeadMs(true)).toBe(0)
    expect(KotlinOutputLatency.mediaLagMs(null, 1.5)).toBe(0)
    expect(KotlinOutputLatency.mediaLagMs(120, 1.5)).toBe(180)
    expect(KotlinOutputLatency.heardMs(1_000, 180)).toBe(TsOutputLatency.heardMs(1_000, 180))
    expect(KotlinOutputLatency.heardMs(50, 180)).toBe(TsOutputLatency.heardMs(50, 180))
    expect(KotlinOutputLatency.heardMs(1_000, -100)).toBe(TsOutputLatency.heardMs(1_000, -100))
    expect(KotlinOutputLatency.heardMs(1_000, -100)).toBe(1_000)
    expect(KotlinOutputLatency.highlightMs(3_800, 0, 1_200)).toBe(
      TsOutputLatency.highlightMs(3_800, 0, 1_200),
    )
    expect(KotlinOutputLatency.highlightMs(1_000, 180, 1_200)).toBe(
      TsOutputLatency.highlightMs(1_000, 180, 1_200),
    )
    expect(KotlinOutputLatency.highlightMs(1_100, 0, 114, 1_179)).toBe(
      TsOutputLatency.highlightMs(1_100, 0, 114, 1_179),
    )
    expect(KotlinOutputLatency.highlightMs(260, 0, 114, 210)).toBe(
      TsOutputLatency.highlightMs(260, 0, 114, 210),
    )
    expect(KotlinOutputLatency.highlightMs(324, 0, 114, 210)).toBe(
      TsOutputLatency.highlightMs(324, 0, 114, 210),
    )
    // Kotlin-only opening fade parameters (Phase 1 exposes them ahead of Phase 3).
    expect(KotlinOutputLatency.highlightMs(500, 0, 540, 100, 488, 400)).toBe(588)
  })
})

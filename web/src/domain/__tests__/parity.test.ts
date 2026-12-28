import { describe, expect, it } from 'vitest'
import parity from '../__fixtures__/parity.json'
import { PreparedTimings, type ActiveInfo } from '../HighlightEngine'
import { tajweedCurve, voicedLetters } from '../tajweedPacing'

/**
 * Phase-0 parity: fixtures are generated from the production Kotlin engines
 * by tools/export_parity_fixtures.py. If Kotlin behaviour changes and the
 * TypeScript port is not updated, this test goes red — that is the point.
 */

type FixtureInfo = {
  position: number
  startMs: number
  endMs: number
  holdEndMs: number
  nextPosition: number | null
  isRepeat: boolean
  highWater: number
  repeatStart: number
  nextHoldMs: number | null
} | null

const norm = (info: ActiveInfo | null): FixtureInfo =>
  info == null
    ? null
    : {
        position: info.position,
        startMs: info.startMs,
        endMs: info.endMs,
        holdEndMs: info.holdEndMs,
        nextPosition: info.nextPosition ?? null,
        isRepeat: info.isRepeat,
        highWater: info.highWater,
        repeatStart: info.repeatStart,
        nextHoldMs: info.nextHoldMs ?? null,
      }

describe('parity with Kotlin HighlightEngine (fixture)', () => {
  for (const c of parity.highlight) {
    it(`matches Kotlin on ${c.name}`, () => {
      const prepared = PreparedTimings.prepare(c.segments)
      for (const probe of c.probes) {
        expect(norm(prepared.activeInfo(probe.positionMs)), `active @${probe.positionMs}`).toEqual(probe.active)
        expect(norm(prepared.closingInfo(probe.positionMs)), `closing @${probe.positionMs}`).toEqual(probe.closing)
      }
    })
  }
})

const HOLD_OPTIONS: Record<string, Record<string, boolean>> = {
  default: {},
  ghunnah: { ghunnah: true },
  waqfFinal: { isAyahFinal: true },
  waqfMaddAarid: { isAyahFinal: true, maddAaridWaqf: true },
  noMadd: { madd: false },
  wasl: {},
}

describe('parity with Kotlin TajweedPacing (fixture)', () => {
  for (const w of parity.tajweed) {
    it(`voicedLetters matches Kotlin for ${JSON.stringify(w.word)}`, () => {
      expect(voicedLetters(w.word)).toBe(w.voicedLetters)
    })
    for (const c of w.cases) {
      it(`curve matches Kotlin for ${JSON.stringify(w.word)} [${c.name}]`, () => {
        const curve = tajweedCurve(w.word, 1, HOLD_OPTIONS[c.name] ?? {}, c.prev ?? undefined)
        if (c.curve == null) {
          expect(curve).toBeNull()
          return
        }
        expect(curve).not.toBeNull()
        expect(curve!.letterCount).toBe(c.curve.letterCount)
        expect(curve!.hasStrongHold).toBe(c.curve.hasStrongHold)
        c.curve.samples.forEach((expected, i) => {
          expect(curve!.at(i / 20), `at(${i / 20})`).toBeCloseTo(expected, 4)
        })
      })
    }
  }
})

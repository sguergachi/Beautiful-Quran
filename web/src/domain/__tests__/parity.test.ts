import { describe, expect, it } from 'vitest'
import parity from '../__fixtures__/parity.json'
import { PreparedTimings, type ActiveInfo } from '../HighlightEngine'
import {
  connection,
  connectionProgress,
  tajweedCurve,
  voicedLetters,
  waslPrefixCompletion,
  waslPrefixStart,
} from '../tajweedPacing'

/**
 * Phase-0 parity: fixtures are generated from the production Kotlin engines
 * by tools/export_parity_fixtures.py (and verified fresh in CI with --check).
 * If Kotlin behaviour changes and the TypeScript port is not updated, this
 * test goes red — that is the point.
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
        expect(
          norm(prepared.activeInfo(probe.positionMs, 300)),
          `activeLead300 @${probe.positionMs}`,
        ).toEqual(probe.activeLead300)
      }
    })
  }
})

const HOLD_OPTIONS: Record<string, Record<string, boolean>> = {
  default: {},
  spoken07: {},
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
        const curve = tajweedCurve(
          w.word,
          c.spokenFraction,
          HOLD_OPTIONS[c.name] ?? {},
          c.prev ?? undefined,
        )
        if (c.curve == null) {
          expect(curve).toBeNull()
          return
        }
        expect(curve).not.toBeNull()
        const crv = curve!
        expect(crv.letterCount).toBe(c.curve.letterCount)
        expect(crv.hasStrongHold).toBe(c.curve.hasStrongHold)
        c.curve.samples.forEach((expected, i) => {
          expect(crv.at(i / 20), `at(${i / 20})`).toBeCloseTo(expected, 4)
        })
        const washed = crv.forWash(1.8)
        c.curve.forWash.forEach((expected, i) => {
          expect(washed.at(i / 20), `forWash.at(${i / 20})`).toBeCloseTo(expected, 4)
        })
        const cut = crv.cutTo(0.5)
        c.curve.cutToHalf.forEach((expected, i) => {
          expect(cut.at(i / 20), `cutTo(0.5).at(${i / 20})`).toBeCloseTo(expected, 4)
        })
        const washedCut = washed.cutTo(0.5)
        c.curve.washedCutToHalf.forEach((expected, i) => {
          expect(washedCut.at(i / 20), `forWash.cutTo(0.5).at(${i / 20})`).toBeCloseTo(expected, 4)
        })
        const tempo = crv.tempo(0.5, c.spokenFraction)
        c.curve.tempo.forEach((expected, i) => {
          expect(tempo.at(i / 20), `tempo(0.5, ${c.spokenFraction}).at(${i / 20})`).toBeCloseTo(expected, 4)
        })
        const washedTempo = washed.tempo(0.5, c.spokenFraction)
        c.curve.washedTempo.forEach((expected, i) => {
          expect(
            washedTempo.at(i / 20),
            `forWash.tempo(0.5, ${c.spokenFraction}).at(${i / 20})`,
          ).toBeCloseTo(expected, 4)
        })
        c.curve.atLettersAfterWash.forEach((expected, i) => {
          expect(washed.atLetters(i / 20), `forWash.atLetters(${i / 20})`).toBeCloseTo(expected, 4)
        })
      })
    }
  }

  it('wasl connections match Kotlin', () => {
    for (const c of parity.wasl.connections) {
      const actual = connection(c.prev, c.word)
      if (c.prefixFraction == null) {
        expect(actual, `${c.prev} -> ${c.word}`).toBeNull()
        continue
      }
      expect(actual, `${c.prev} -> ${c.word}`).not.toBeNull()
      expect(actual!.prefixFraction, `${c.prev} -> ${c.word} prefixFraction`).toBeCloseTo(c.prefixFraction, 5)
      c.atSamples!.forEach((expected, i) => {
        expect(connectionProgress(i / 10), `${c.prev} -> ${c.word} at(${i / 10})`).toBeCloseTo(expected, 5)
      })
      c.atCustom!.forEach((expected, i) => {
        expect(
          connectionProgress(i / 10, 0.6, 0.45),
          `${c.prev} -> ${c.word} at(${i / 10}, 0.6, 0.45)`,
        ).toBeCloseTo(expected, 5)
      })
    }
  })

  it('wasl prefix timing helpers match Kotlin', () => {
    for (const p of parity.wasl.prefix) {
      expect(waslPrefixStart(p.sweepMs), `start(${p.sweepMs})`).toBeCloseTo(p.start, 5)
      expect(waslPrefixCompletion(p.sweepMs), `completion(${p.sweepMs})`).toBeCloseTo(p.completion, 5)
    }
  })
})

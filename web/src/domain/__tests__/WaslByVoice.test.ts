import { describe, expect, it } from 'vitest'
import { marksStop, stopBoundaries, stoppedBefore } from '../WaslByVoice'

const MARKED = 'رَبِّنَاۗ', PLAIN = 'هُدٗى'
/** A silence from/to these ms around the next word's timed start. */
const heard = (previous: string, from: number, to: number) =>
  stoppedBefore(previous, 10_000, [{ startMs: 10_000 + from, endMs: 10_000 + to }])

/** Android WaslByVoiceTest, the 2026-12-20 measurements. */
describe('WaslByVoice', () => {
  it('any silence across a marked junction is a stop', () => {
    expect(heard(MARKED, -160, 23)).toBe(true) // Shuraym's shortest
    expect(heard(MARKED, -8, 1_800)).toBe(true) // Husary
  })
  it('a short quiet inside an unmarked join is part of the join', () => {
    expect(heard(PLAIN, -7, 202)).toBe(false) // Husary 49:9
    expect(heard(PLAIN, -33, 267)).toBe(false) // Hani 46:17
  })
  it('a breath at an unmarked junction is a stop', () => {
    expect(heard(PLAIN, -656, 36)).toBe(true) // Alafasy 7:74
    expect(heard(PLAIN, -342, 63)).toBe(true)
  })
  it('a silence away from the junction says nothing about it', () => {
    expect(heard(MARKED, -1_200, -400)).toBe(false)
    expect(heard(MARKED, 300, 900)).toBe(false)
    expect(stoppedBefore(MARKED, 10_000, [])).toBe(false)
  })
  it('knows the signs a reciter may stop at', () => {
    expect([MARKED, 'مُتَشَٰبِهَٰتٞۖ', 'رَبِّنَا', 'رَبِّنَاۙ'].map(marksStop)).toEqual([true, true, false, false])
  })
  it('looks for a marked stop where the next word is first timed', () => {
    const words = [PLAIN, MARKED, PLAIN].map((arabic, i) => ({ arabic, position: i + 1 }))
    const segments = [[1, 0], [2, 500], [1, 900], [2, 1_300], [3, 1_900], [3, 2_500]]
      .map(([position, startMs]) => ({ position: position!, startMs: startMs!, endMs: startMs! + 400 }))
    expect(stopBoundaries(words, segments)).toEqual([1_900])
    expect(stopBoundaries(words, segments.slice(0, 2))).toEqual([])
  })
})

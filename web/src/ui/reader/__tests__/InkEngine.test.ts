import { describe, expect, it, beforeEach } from 'vitest'
import {
  InkState,
  resetTuning,
  wordState,
  inRepeatChain,
  word,
  minSweepFloorMs,
  setHighlightLeadMs,
  DEFAULT_HIGHLIGHT_LEAD_MS,
  sweepMs,
  sweepEase,
  glossFade,
  glossFadeInverse,
  glossMinWordMs,
  glinting,
  prefaceState,
  prefaceWashProgress,
  advancePrefaceWashProgress,
  PREFACE_WASH_SETTLE_FRACTION,
  inkAlpha,
  getTuning,
} from '../InkEngine'
import type { ActiveWord } from '../../../data/models'

function active(
  wordPosition: number,
  durationMs = 600,
  isRepeat = false,
  highWater = wordPosition,
  repeatStart = wordPosition,
): ActiveWord {
  return { ayah: 1, wordPosition, durationMs, isRepeat, highWater, repeatStart }
}

function states(count: number, activeWord: ActiveWord | null): InkState[] {
  return Array.from({ length: count }, (_, i) =>
    wordState(i + 1, activeWord, true, false),
  )
}

describe('InkEngine', () => {
  beforeEach(() => resetTuning())

  it('ships with Android\'s word lead', () => {
    expect(DEFAULT_HIGHLIGHT_LEAD_MS).toBe(240)
  })

  it('idle ayah words are plain, recessed ayah words are upcoming', () => {
    expect(wordState(1, null, false, false)).toBe(InkState.Plain)
    expect(wordState(1, null, false, true)).toBe(InkState.Upcoming)
  })

  it('basmalah preface ink follows active and recess', () => {
    expect(prefaceState(false, false)).toBe(InkState.Plain)
    expect(prefaceState(true, false)).toBe(InkState.Active)
    expect(prefaceState(true, true)).toBe(InkState.Active)
    expect(prefaceState(false, true)).toBe(InkState.Upcoming)
  })

  it('active ayah with no lit word rests every word at upcoming', () => {
    expect(states(4, null)).toEqual([
      InkState.Upcoming,
      InkState.Upcoming,
      InkState.Upcoming,
      InkState.Upcoming,
    ])
  })

  it('words split around the active word', () => {
    expect(states(4, active(3))).toEqual([
      InkState.Recited,
      InkState.Recited,
      InkState.Active,
      InkState.Upcoming,
    ])
  })

  it('high-water keeps already-recited words lit during a repeat', () => {
    expect(states(5, active(2, 600, true, 4, 2))).toEqual([
      InkState.Recited,
      InkState.Active,
      InkState.Recited,
      InkState.Recited,
      InkState.Upcoming,
    ])
  })

  it('no chain while not repeating', () => {
    expect(inRepeatChain(2, active(3))).toBe(false)
    expect(inRepeatChain(2, null)).toBe(false)
  })

  it('chain spans repeat start through the re-recited word', () => {
    const repeating = active(3, 600, true, 4, 2)
    expect(inRepeatChain(1, repeating)).toBe(false)
    expect(inRepeatChain(2, repeating)).toBe(true)
    expect(inRepeatChain(3, repeating)).toBe(true)
    expect(inRepeatChain(4, repeating)).toBe(false)
  })

  it('chain releases once playback advances past the high water', () => {
    const moved = active(5, 600, false, 5)
    for (let position = 1; position <= 5; position++) {
      expect(inRepeatChain(position, moved)).toBe(false)
    }
  })

  it('word bundles state and repeat membership', () => {
    const repeating = active(2, 600, true, 4, 2)
    const w = word(2, repeating, true, false)
    expect(w.state).toBe(InkState.Active)
    expect(w.repeat).toBe(true)
  })

  it('inactive ayah words never wear the repeat wash', () => {
    const repeating = active(2, 600, true, 4, 2)
    const w = word(2, repeating, false, true)
    expect(w.state).toBe(InkState.Upcoming)
    expect(w.repeat).toBe(false)
  })

  it('sweep follows the word duration corrected for speed', () => {
    setHighlightLeadMs(0) // the sweep floor rises with the lead
    expect(sweepMs(active(1, 600), 1)).toBe(600)
    expect(sweepMs(active(1, 600), 2)).toBe(300)
    expect(sweepMs(active(1, 600), 0.5)).toBe(1200)
    expect(sweepMs(active(1, 601), 1.5)).toBe(400)
  })

  it('sweep clamps to the tuned floor and ceiling', () => {
    const floor = minSweepFloorMs()
    expect(sweepMs(active(1, floor), 1)).toBe(floor)
    expect(sweepMs(active(1, 500), 1)).toBe(500)
    expect(sweepMs(active(1, 60_000), 1)).toBe(getTuning().maxSweepMs)
  })

  it('short hold is scaled up to the min sweep floor', () => {
    // Residual wash finishes after handoff so short words still breathe.
    // Floor includes highlight lead so early-started short words breathe longer.
    const floor = minSweepFloorMs()
    expect(sweepMs(active(1, 80), 1)).toBe(floor)
    expect(sweepMs(active(1, 80), 2)).toBe(floor)
    expect(sweepMs(active(1, 10), 1)).toBe(floor)
    expect(sweepMs(active(1, 0), 1)).toBe(floor)
  })

  it('highlight lead raises the short-hold sweep floor', () => {
    setHighlightLeadMs(0)
    expect(minSweepFloorMs()).toBe(getTuning().minSweepMs)
    setHighlightLeadMs(114)
    expect(minSweepFloorMs()).toBe(getTuning().minSweepMs + 114)
    expect(sweepMs(active(1, 80), 1)).toBe(minSweepFloorMs())
    setHighlightLeadMs(DEFAULT_HIGHLIGHT_LEAD_MS)
  })

  it('the wash opens gently and still finishes on time', () => {
    expect(getTuning().minSweepMs).toBe(260)
    expect(getTuning().washFeather).toBe(1.8)
    expect(sweepEase(0.3)).toBeCloseTo(0.1, 1)
    expect(sweepEase(0.5)).toBeCloseTo(0.3, 1)
    expect(sweepEase(1)).toBe(1)
  })

  it('no active word means no sweep', () => {
    expect(sweepMs(null, 1)).toBeNull()
  })

  it('active words wear the fresh-ink glint', () => {
    expect(glinting(InkState.Active)).toBe(true)
    expect(glinting(InkState.Plain)).toBe(false)
    expect(glinting(InkState.Upcoming)).toBe(false)
    expect(glinting(InkState.Recited)).toBe(false)
  })

  it('only upcoming ink is faint', () => {
    expect(inkAlpha(InkState.Upcoming)).toBe(getTuning().upcomingAlpha)
    expect(inkAlpha(InkState.Plain)).toBe(1)
    expect(inkAlpha(InkState.Active)).toBe(1)
    expect(inkAlpha(InkState.Recited)).toBe(1)
  })

  it('calligraphy wash follows the lead-in playback clock', () => {
    expect(prefaceWashProgress(0, 5000)).toBe(0)
    expect(prefaceWashProgress(100, 0)).toBe(0)
    const settleAt = Math.trunc(5000 * PREFACE_WASH_SETTLE_FRACTION)
    expect(prefaceWashProgress(settleAt / 2, 5000)).toBeCloseTo(0.5, 2)
    expect(prefaceWashProgress(settleAt, 5000)).toBe(1)
    expect(prefaceWashProgress(5000, 5000)).toBe(1)
    expect(prefaceWashProgress(settleAt + 1, 5000)).toBe(1)
    expect(settleAt).toBeLessThan(5000)
  })

  it('keeps a completed calligraphy wash settled across the playlist clock reset', () => {
    const completed = advancePrefaceWashProgress(0, 4400, 5000)
    expect(completed).toBe(1)

    // Ayah 1 can take over before the active-preface React prop commits.
    expect(advancePrefaceWashProgress(completed, 0, 7000)).toBe(1)
  })

})

describe('tempo sweep floor (Android InkEngine.tempoSweepMs parity)', () => {
  beforeEach(() => resetTuning())
  it('blooms a short word at the reciter letter pace, not the word pace', async () => {
    const { tempoSweepMs, setTuning } = await import('../InkEngine')
    // 3:8 Alafasy: بَعۡدَ 579, إِذۡ 503, هَدَيۡتَنَا 1208 ms.
    expect(tempoSweepMs(503, 'إِذۡ', false)).toBe(754)
    expect(tempoSweepMs(579, 'بَعۡدَ', false)).toBe(579)
    expect(tempoSweepMs(1208, 'هَدَيۡتَنَا', false)).toBe(1208)
    expect(tempoSweepMs(503, 'إِذۡ', true)).toBe(503)
    expect(tempoSweepMs(null, 'إِذۡ', false)).toBeNull()
    setTuning({ tempoSweepLetters: 6 })
    expect(tempoSweepMs(503, 'إِذۡ', false)).toBe(1006)
    setTuning({ tempoSweepLetters: 0 })
    expect(tempoSweepMs(503, 'إِذۡ', false)).toBe(503)
  })
})

describe('short-word lead (Android InkEngine.shortWordLead parity)', () => {
  beforeEach(() => resetTuning())
  it('borrows the short word bloom from the word before', async () => {
    const { shortWordLead, visualSweepMs, leadAt } = await import('../InkEngine')
    // 3:8 Alafasy: بَعۡدَ 579 ms hands to إِذۡ 503 ms.
    const lead = shortWordLead(579, false, false, 'إِذۡ', 503, false, false)!
    expect(lead.borrowMs).toBe(202)
    expect(lead.share).toBeCloseTo(202 / 705, 6)
    expect(lead.reach).toBeCloseTo(0.091225594, 6)
    expect(shortWordLead(386, false, false, 'إِذۡ', 335, false, false)?.reach).toBeCloseTo(0.09170327, 6)
    expect(leadAt(lead, 0)).toBe(0)
    expect(leadAt(lead, 1)).toBeCloseTo(lead.reach, 6)
    setHighlightLeadMs(0)
    expect(visualSweepMs(579, 'بَعۡدَ', false, false, lead)).toBe(377)
    expect(visualSweepMs(503, 'إِذۡ', false, true, null)).toBe(503)
    expect(visualSweepMs(503, 'إِذۡ', false, false, null)).toBe(754)
    expect(shortWordLead(1500, false, false, 'إِذۡ', 503, false, false)?.borrowMs).toBe(251)
    const none: [number, boolean, boolean, string, number, boolean, boolean][] = [
      [579, true, false, 'إِذۡ', 503, false, false],
      [579, false, true, 'إِذۡ', 503, false, false],
      [579, false, false, 'إِذۡ', 503, true, false],
      [579, false, false, 'إِذۡ', 503, false, true],
      [579, false, false, 'هَدَيۡتَنَا', 503, false, false],
      [100, false, false, 'إِذۡ', 503, false, false],
    ]
    for (const args of none) expect(shortWordLead(...args)).toBeNull()
  })
})

describe('gloss fade (Android GlossTailTest parity)', () => {
  beforeEach(() => resetTuning())
  it('the word\'s own part of the fade takes at least the minimum, its lead counted', () => {
    // Fares Abbad 4:140 ٱللَّهِ, 720 ms, nothing led it in: 1 s of gloss.
    expect(glossMinWordMs(720, 0)).toBe(1000)
    expect(glossMinWordMs(2400, 0)).toBe(1000)
    // Minshawi 5:11 ٱللَّهِ: 1160 ms of its own after a 332 ms lead (share 0.2225).
    expect(glossMinWordMs(1160, 0.2225)).toBe(668)
    expect(glossMinWordMs(600, 1 / 3)).toBe(700)
    expect(glossMinWordMs(null, 0)).toBe(0)
    expect(glossMinWordMs(0, 0)).toBe(0)
  })
  it('starts gently, never surges, and its inverse round-trips', () => {
    expect([glossFade(0), glossFade(0.5), glossFade(1)]).toEqual([0, 0.5, 1])
    expect(glossFade(0.3)).toBeGreaterThan(0.2)
    for (let u = 0; u < 1; u += 0.001)
      expect((glossFade(u + 0.001) - glossFade(u)) / 0.001).toBeLessThanOrEqual(1.501)
    for (const v of [0, 0.05, 0.3, 0.5, 0.9, 1]) expect(glossFade(glossFadeInverse(v))).toBeCloseTo(v, 4)
  })
})

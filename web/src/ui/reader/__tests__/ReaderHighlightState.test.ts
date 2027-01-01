import { describe, expect, it } from 'vitest'
import type { Segment } from '../../../data/models'
import { PreparedTimings } from '../../../shared/HighlightEngine'
import * as InkEngine from '../InkEngine'
import {
  readerAyahInkPolicyActive,
  readerHighlightKey,
  readerHighlightState,
  readerInkAyah,
  streamWaitEngages,
  StreamWaitRelease,
  WordTapVoiceWait,
} from '../ReaderHighlightState'

function prepared(segments: Segment[]) {
  return PreparedTimings.prepare(segments)
}

describe('ReaderHighlightState', () => {
  it('uses karaoke hold duration and repeat metadata', () => {
    const timings = prepared([
      { position: 1, startMs: 0, endMs: 90 },
      { position: 2, startMs: 100, endMs: 200 },
      { position: 1, startMs: 200, endMs: 300 },
    ])
    const state = readerHighlightState(
      { ayah: 1, positionMs: 250, durationMs: 1_000, isPlaying: true, ayahCount: 7, repeatRange: null },
      timings,
    )
    expect(state.activeWord).toEqual({
      ayah: 1,
      wordPosition: 1,
      durationMs: 100,
      startMs: 200,
      spokenMs: 100,
      isRepeat: true,
      highWater: 2,
      repeatStart: 1,
      activation: 0,
      // The final segment: no next word to lead into.
      nextWordPosition: null,
      nextDurationMs: null,
    })
  })

  it('advances ayah focus during fade lead without changing word ownership', () => {
    const state = readerHighlightState(
      { ayah: 1, positionMs: 700, durationMs: 1_000, isPlaying: true, ayahCount: 7, repeatRange: null },
      prepared([{ position: 1, startMs: 0, endMs: 1_000 }]),
    )
    expect(state.activeAyah).toBe(2)
    expect(state.activeWord?.ayah).toBe(1)
    expect(readerInkAyah(state.activeWord, 1)).toBe(1)
  })

  it('turns the page on its own lead, later than the ink focus', () => {
    const at = (positionMs: number, pausesAtVerseEnd = false) => readerHighlightState(
      { ayah: 1, positionMs, durationMs: 1_500, isPlaying: true, ayahCount: 7, repeatRange: null, pausesAtVerseEnd },
      prepared([{ position: 1, startMs: 0, endMs: 1_000 }]),
    )
    expect([at(700).activeAyah, at(700).scrollAyah]).toEqual([1, 1])
    // Counted from the last word's end, not from the file's.
    expect(at(900).scrollAyah).toBe(2)
    expect(at(1_200).scrollAyah).toBe(2)
    expect(at(900, true).scrollAyah).toBe(1)
  })

  it('stays on the recited verse through a pause between verses', () => {
    const state = readerHighlightState(
      {
        ayah: 1, positionMs: 1_000, durationMs: 1_000, isPlaying: true, ayahCount: 7,
        repeatRange: null, pausesAtVerseEnd: true,
      },
      prepared([{ position: 1, startMs: 0, endMs: 1_000 }]),
    )
    expect(state.activeAyah).toBe(1)
  })

  it('keeps the finished verse read until the pause after it is over', () => {
    const at = (positionMs: number, pauseFollows: boolean) => readerHighlightState(
      { ayah: 1, positionMs, durationMs: 1_000, isPlaying: true, ayahCount: 7, repeatRange: null, pauseFollows },
      prepared([{ position: 1, startMs: 100, endMs: 400 }, { position: 2, startMs: 400, endMs: 800 }]),
    ).activeWord?.wordPosition
    expect([at(50, true), at(500, true), at(850, true), at(1_000, true)]).toEqual([undefined, 2, 2, 2])
    expect(at(1_000, false)).toBeUndefined()
  })

  it('carries the closing word alone into a verse the reciter joins to it', () => {
    const at = (positionMs: number, runsOnInto: { ayah: number; arabic: string } | null = { ayah: 6, arabic: 'يَرِثُنِي' }) =>
      readerHighlightState(
        { ayah: 5, positionMs, durationMs: 1_000, isPlaying: true, ayahCount: 98, repeatRange: null, runsOnInto },
        prepared([{ position: 1, startMs: 0, endMs: 400 }, { position: 2, startMs: 400, endMs: 1_000 }]),
      )
    expect(at(200).activeWord?.runsOnInto).toBeUndefined()
    expect(at(600).activeWord?.runsOnInto).toEqual({ ayah: 6, arabic: 'يَرِثُنِي' })
    expect(at(600, null).activeWord?.runsOnInto).toBeUndefined()
    expect(readerHighlightKey(at(600))).not.toBe(readerHighlightKey(at(600, null)))
  })

  it('dries the closing word and its repeat once the verse is over', () => {
    const at = (positionMs: number) => readerHighlightState(
      { ayah: 1, positionMs, durationMs: 1_000, isPlaying: true, ayahCount: 7, repeatRange: null, pauseFollows: true },
      prepared([
        { position: 1, startMs: 0, endMs: 300 }, { position: 2, startMs: 300, endMs: 500 },
        { position: 1, startMs: 500, endMs: 600 }, { position: 2, startMs: 600, endMs: 800 },
      ]),
    )
    const ink = (positionMs: number) => [1, 2].map((p) => InkEngine.word(p, at(positionMs).activeWord, true, false))
    expect(ink(700).map((w) => [w.state, w.repeat])).toEqual([['Recited', true], ['Active', true]])
    expect(ink(900).map((w) => [w.state, w.repeat])).toEqual([['Recited', false], ['Recited', false]])
    expect(readerHighlightKey(at(700))).not.toBe(readerHighlightKey(at(900)))
  })

  it('opens the next verse late in the pause without moving the page to it', () => {
    const at = (openingAyah: number | null, isPlaying = true, ayah = 1) => readerHighlightState(
      {
        ayah, positionMs: 1_000, durationMs: 1_000, isPlaying, ayahCount: 7,
        repeatRange: null, pausesAtVerseEnd: true, openingAyah,
      },
      prepared([{ position: 1, startMs: 0, endMs: 1_000 }]),
    )
    const opening = at(2)
    expect([opening.activeAyah, opening.openingAyah]).toEqual([1, 2])
    expect(readerHighlightKey(opening)).not.toBe(readerHighlightKey(at(null)))
    expect([1, 2, 3].map((n) => readerAyahInkPolicyActive(n, 1, opening.activeAyah, false, opening.openingAyah)))
      .toEqual([true, true, false])
    // Not once paused, nor once that verse is the one being recited.
    expect(at(2, false).openingAyah).toBeNull()
    expect(at(2, true, 2).openingAyah).toBeNull()
  })

  it('uses highlightPositionMs for word ink while fade lead stays on heard position', () => {
    const timings = prepared([
      { position: 1, startMs: 0, endMs: 200 },
      { position: 2, startMs: 200, endMs: 1_000 },
    ])
    // Heard still on word 1; lead-advanced query already on word 2.
    const state = readerHighlightState(
      {
        ayah: 1,
        positionMs: 100,
        highlightPositionMs: 250,
        durationMs: 1_000,
        isPlaying: true,
        ayahCount: 7,
        repeatRange: null,
      },
      timings,
    )
    expect(state.activeAyah).toBe(1)
    expect(state.activeWord?.wordPosition).toBe(2)
  })

  it('keeps ink on the media verse when no word owns the trailing silence', () => {
    expect(readerInkAyah(null, 4)).toBe(4)
    expect(readerInkAyah(null, null)).toBeNull()
  })

  it('prepares the fade-lead verse for Upcoming ink without stealing word ownership', () => {
    // During fade lead: ink stays on ayah 1, focus leads to ayah 2.
    // Both must run active-ayah policy so ayah 2 softens before handoff and
    // its first word can wash in once the media item advances.
    expect(readerAyahInkPolicyActive(1, 1, 2)).toBe(true)
    expect(readerAyahInkPolicyActive(2, 1, 2)).toBe(true)
    expect(readerAyahInkPolicyActive(3, 1, 2)).toBe(false)
    // Mid-verse: ink and lead agree.
    expect(readerAyahInkPolicyActive(4, 4, 4)).toBe(true)
    expect(readerAyahInkPolicyActive(5, 4, 4)).toBe(false)
    // Idle / not reciting.
    expect(readerAyahInkPolicyActive(1, null, null)).toBe(false)
  })

  it('a loading word start focuses only its verse despite a stale lead', () => {
    for (const staleLead of [6, 7, 8]) {
      expect([6, 7, 8].filter(ayah => readerAyahInkPolicyActive(ayah, 7, staleLead, true)))
        .toEqual([7])
    }
  })

  it('distinguishes the real handoff when adjacent words share a position', () => {
    const timings = prepared([{ position: 1, startMs: 0, endMs: 1_000 }])
    const lead = readerHighlightState(
      { ayah: 1, positionMs: 700, durationMs: 1_000, isPlaying: true, ayahCount: 7, repeatRange: null },
      timings,
    )
    const joined = readerHighlightState(
      { ayah: 2, positionMs: 10, durationMs: 1_000, isPlaying: true, ayahCount: 7, repeatRange: null },
      timings,
    )
    expect(lead.activeAyah).toBe(joined.activeAyah)
    expect(lead.activeWord?.wordPosition).toBe(joined.activeWord?.wordPosition)
    expect(readerHighlightKey(lead)).not.toBe(readerHighlightKey(joined))
  })

  it('distinguishes repeat-chain and duration changes', () => {
    const base = {
      activeAyah: 1,
      scrollAyah: 1,
      openingAyah: null,
      activeBasmalah: false,
      activeWord: { ayah: 1, wordPosition: 2, durationMs: 100, isRepeat: true, highWater: 4, repeatStart: 2 },
    }
    expect(readerHighlightKey(base)).not.toBe(
      readerHighlightKey({
        ...base,
        activeWord: { ...base.activeWord, durationMs: 120, repeatStart: 1 },
      }),
    )
  })
})

describe('stream wait and word taps', () => {
  it("never puts the page under the stream wait for a word tap's own download", () => {
    expect(streamWaitEngages(true, false)).toBe(true)
    expect(streamWaitEngages(true, true)).toBe(false)
    expect(streamWaitEngages(false, false)).toBe(false)
  })

  it("a tap's wait ends only when its own seek is actually heard", () => {
    const wait = new WordTapVoiceWait(8)
    // The old performance playing at the tap is not the sought word.
    expect(wait.heard(7, true, false)).toBe(false)
    // The seek's generation arrives while transport is still seeking; its
    // buffering spell has not been reported yet, so releasing here let the
    // whole-page cover flash when buffering began a beat later.
    expect(wait.heard(8, true, false, false)).toBe(false)
    expect(wait.heard(8, true, true, false)).toBe(false)
    expect(wait.heard(8, true, false, true)).toBe(true)
  })

  it('a cold chapter start lands when its buffering spell has been seen', () => {
    const wait = new WordTapVoiceWait(3)
    expect(wait.heard(0, false, true, false)).toBe(false)
    expect(wait.heard(0, true, false, true)).toBe(true)
  })
})

describe('StreamWaitRelease', () => {
  it('wakes with the voice after a seek or a single download, and holds a starving stream', () => {
    const wait = new StreamWaitRelease()
    expect(wait.holdMs(0)).toBe(0)
    // Back, then Back again: two seeks, never a hold.
    wait.engaged(1_000)
    expect(wait.holdMs(1_070)).toBe(0)
    wait.engaged(3_000)
    expect(wait.holdMs(3_070)).toBe(0)
    // One download, then another right after it.
    wait.engaged(5_000)
    expect(wait.holdMs(7_000)).toBe(0)
    wait.engaged(9_000)
    expect(wait.holdMs(11_000)).toBe(700)
    // A seek straight after a stall is still a seek.
    wait.engaged(12_000)
    expect(wait.holdMs(12_070)).toBe(0)
    // Long after, a stall is a fresh one.
    wait.engaged(60_000)
    expect(wait.holdMs(62_000)).toBe(0)
  })
})

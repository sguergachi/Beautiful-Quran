import { describe, expect, it } from 'vitest'
import type { Segment } from '../../../data/models'
import { PreparedTimings } from '../../../domain/HighlightEngine'
import {
  readerAyahInkPolicyActive,
  readerHighlightKey,
  readerHighlightState,
  readerInkAyah,
  streamWaitEngages,
  StreamWaitRelease,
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

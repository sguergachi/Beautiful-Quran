import { describe, expect, it } from 'vitest'
import { PreparedTimings } from '../../../shared/HighlightEngine'
import { readerLead } from '../InkEngine'
import { readerHighlightState } from '../ReaderHighlightState'

describe('readerLead', () => {
  it('leads by Android\'s word lead and non-Bluetooth lead, plus the reciter\'s advance', () => {
    expect(readerLead(7, false)).toEqual({ wordLeadMs: 490, closingLeadMs: 340 })
    expect(readerLead(8, false, 120)).toEqual({ wordLeadMs: 340, closingLeadMs: 120 })
    expect(readerLead(8, true)).toEqual({ wordLeadMs: 540, closingLeadMs: 0 })
  })

  it('holds the last word through the closing lead', () => {
    const prepared = PreparedTimings.prepare([
      { position: 1, startMs: 0, endMs: 1000 },
      { position: 2, startMs: 1000, endMs: 2000 },
    ])
    const at = (highlightPositionMs: number) => readerHighlightState({
      ayah: 1, positionMs: 0, highlightPositionMs, closingLeadMs: 340,
      durationMs: 3000, isPlaying: true, ayahCount: 2, repeatRange: null,
    }, prepared).activeWord
    expect(at(500)?.durationMs).toBe(1000)
    expect(at(2300)).toMatchObject({ wordPosition: 2, durationMs: 1340, spokenMs: 1340 })
    expect(at(2340)).toBeNull()
  })
})

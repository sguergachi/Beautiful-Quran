/** `HighlightEngine.kt`: which word is spoken at a moment. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { Segment } from '../data/models'

/** One occurrence of a word, with what the ink needs to know about its neighbours. */
export interface ActiveInfo {
  position: number
  startMs: number
  endMs: number
  /** When the word gives way: the next word's start, or its own end. */
  holdEndMs: number
  isRepeat: boolean
  /** The furthest word reached so far, repeats included. */
  highWater: number
  /** First word of the run being recited again; [position] itself when not repeating. */
  repeatStart: number
  nextPosition: number | null
  nextHoldMs: number | null
}

/** One verse's word timings, ready to look up. */
export class PreparedTimings {
  private constructor(readonly segments: Segment[], readonly core: shared.JsPreparedTimings) {}

  static prepare(segments: Segment[]): PreparedTimings {
    return new PreparedTimings(segments, shared.highlightPrepare(segments))
  }

  /** With [leadMs], the last word stays lit that long past its end. */
  activeInfo(positionMs: number, leadMs?: number): ActiveInfo | null {
    return leadMs == null ? this.core.activeInfo(positionMs) : this.core.activeInfoLed(positionMs, leadMs)
  }

  /** The last word, once the verse has been recited to its end. */
  closingInfo(positionMs: number): ActiveInfo | null {
    return this.core.closingInfo(positionMs)
  }

  activeOccurrence(positionMs: number): number | null {
    return this.core.activeOccurrence(positionMs) ?? null
  }

  infoAtOccurrence(index: number): ActiveInfo {
    return this.core.infoAtOccurrence(index)
  }
}

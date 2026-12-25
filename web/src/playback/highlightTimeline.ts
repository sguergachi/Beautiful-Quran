import { highlightFrame, type HighlightFrame, type HighlightSyncState } from '../domain/HighlightSync'
import { WashClock, type WashSpan } from '../domain/HighlightWash'

/** Shared frame authority. DOM masks read it without publishing React frame state. */
class HighlightTimeline {
  state: HighlightSyncState | null = null
  frame(nowMs = performance.now()): HighlightFrame | null {
    return this.state ? highlightFrame(this.state, nowMs * 1e6) : null
  }
  /**
   * Capture the calibrated media window once, keeping visual minimum durations
   * at entry speed. [span] adds media-time detail (see [WashSpan]).
   */
  window(startMs: number, wallDurationMs: number, span: Omit<WashSpan, 'startMs' | 'durationMs'> = {}): MediaWashWindow | null {
    const state = this.state
    if (!state) return null
    return { item: state.sample.item, inkGeneration: state.sample.inkGeneration,
      clock: new WashClock({ ...span, startMs, durationMs: Math.max(1, wallDurationMs * state.sample.speed) }) }
  }
}
export interface MediaWashWindow { item: HighlightFrame['item']; inkGeneration: number; clock: WashClock }

const matches = (window: MediaWashWindow, frame: HighlightFrame) => window.inkGeneration === frame.inkGeneration &&
  window.item.surah === frame.item.surah && window.item.ayah === frame.item.ayah && window.item.reciter === frame.item.reciter

export function mediaWashProgress(window: MediaWashWindow, frame: HighlightFrame | null): number {
  return frame && matches(window, frame) ? window.clock.progressAt(frame.inkMs) : 1
}
/** [mediaWashProgress] for the gloss under the word. */
export function mediaGlossProgress(window: MediaWashWindow, frame: HighlightFrame | null): number {
  return frame && matches(window, frame) ? window.clock.glossProgressAt(frame.inkMs) : 1
}
export const highlightTimeline = new HighlightTimeline()

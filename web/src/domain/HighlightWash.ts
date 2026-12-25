/** One spoken word's clocks on the calibrated ink timeline (Android `HighlightWashWindow`). */
export interface WashSpan {
  startMs: number
  durationMs: number
  /** Shortest media time the gloss takes to fade in; 0 fades it with the voice. */
  glossMinMs?: number
}

const unit = (x: number) => Math.min(1, Math.max(0, x))

export class WashClock {
  constructor(private readonly span: WashSpan) {}

  progressAt(inkMs: number): number {
    const { startMs, durationMs } = this.span
    if (durationMs <= 0) return inkMs >= startMs ? 1 : 0
    return unit((inkMs - startMs) / durationMs)
  }

  /**
   * The gloss's linear clock: the voice so far and, once it has stopped, plain
   * time, over the voiced length or [WashSpan.glossMinMs], whichever is longer.
   * So a short word's gloss settles on after its Arabic, not in a blink.
   */
  glossProgressAt(inkMs: number): number {
    const { startMs, durationMs, glossMinMs = 0 } = this.span
    const voiced = Math.max(0, durationMs)
    const voiceEnd = startMs + voiced
    const total = Math.max(voiced, glossMinMs)
    if (total <= 0) return inkMs >= startMs ? 1 : 0
    return unit((inkMs < voiceEnd ? this.progressAt(inkMs) * voiced : voiced + (inkMs - voiceEnd)) / total)
  }
}

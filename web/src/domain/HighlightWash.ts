import type { AudibleSilence } from './WaslByVoice'

/** One spoken word's clocks on the calibrated ink timeline (Android `HighlightWashWindow`). */
export interface WashSpan {
  startMs: number
  durationMs: number
  /** Shortest media time the gloss takes to fade in; 0 fades it with the voice. */
  glossMinMs?: number
  /** The reciter's audible pauses, in order: inside them the ink does not move. */
  quiet?: readonly AudibleSilence[]
  /**
   * End of the word's own timed voice, or the window's end. Later pauses are not
   * this word's to gate: a stretched wash runs into the next word's voice, and a
   * paced word's letter curve already rests through its timed gap.
   */
  voicedEndMs?: number
}

const unit = (x: number) => Math.min(1, Math.max(0, x))

const CARRIED_TAIL_MS = 250
const MIN_AUDIBLE_MS = 80
const MIN_AUDIBLE_SHARE = 0.15

/**
 * The silences a word's clock leaves out (Android `VoiceGate`), or none.
 *
 * A scrap of sound under [CARRIED_TAIL_MS] at the word's start, running into a
 * pause, is the previous word's echo and counts as silence. Pauses that would
 * leave the word almost no voice of its own are not trusted.
 */
function silences({ startMs, durationMs, quiet = [], voicedEndMs = Infinity }: WashSpan): AudibleSilence[] {
  const voicedEnd = Math.min(voicedEndMs, startMs + durationMs)
  const span = voicedEnd - startMs
  const spans = quiet
    .map((p) => ({ startMs: Math.max(p.startMs, startMs), endMs: Math.min(p.endMs, voicedEnd) }))
    .filter((p) => p.endMs > p.startMs)
  const trusted = (gate: AudibleSilence[]) => {
    const audible = gate.reduce((left, p) => left - (p.endMs - p.startMs), span)
    return audible >= MIN_AUDIBLE_MS && audible >= span * MIN_AUDIBLE_SHARE
  }
  const first = spans[0]
  if (first && first.startMs - startMs < CARRIED_TAIL_MS) {
    const withoutEcho = [{ startMs, endMs: first.endMs }, ...spans.slice(1)]
    if (trusted(withoutEcho)) return withoutEcho
  }
  return trusted(spans) ? spans : []
}

/** Counts only the time the reciter is sounding: silence is not part of a word. */
export class WashClock {
  private readonly silent: AudibleSilence[]
  private readonly endMs: number
  private readonly audibleMs: number
  /** Where the voice last stops: a trailing pause's start, else the word's end. */
  private readonly voiceEndMs: number

  constructor(private readonly span: WashSpan) {
    this.silent = silences(span)
    this.endMs = span.startMs + Math.max(0, span.durationMs)
    this.audibleMs = this.audibleUntil(this.endMs)
    const last = this.silent.at(-1)
    this.voiceEndMs = last && last.endMs >= this.endMs ? last.startMs : this.endMs
  }

  private audibleUntil(inkMs: number): number {
    const until = Math.min(this.endMs, Math.max(this.span.startMs, inkMs))
    return this.silent.reduce((left, p) => left - Math.max(0, Math.min(p.endMs, until) - p.startMs), until - this.span.startMs)
  }

  progressAt(inkMs: number): number {
    if (this.audibleMs <= 0) return inkMs >= this.span.startMs ? 1 : 0
    return unit(this.audibleUntil(inkMs) / this.audibleMs)
  }

  /**
   * The gloss's linear clock: the voice so far and, once it has stopped, plain
   * time, over the voiced length or [WashSpan.glossMinMs], whichever is longer.
   * So a short word's gloss settles on after its Arabic, not in a blink.
   */
  glossProgressAt(inkMs: number): number {
    const total = Math.max(this.audibleMs, this.span.glossMinMs ?? 0)
    if (total <= 0) return inkMs >= this.span.startMs ? 1 : 0
    return unit((inkMs < this.voiceEndMs ? this.audibleUntil(inkMs) : this.audibleMs + (inkMs - this.voiceEndMs)) / total)
  }
}

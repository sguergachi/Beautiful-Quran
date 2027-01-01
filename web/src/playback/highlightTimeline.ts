import { highlightFrame, type HighlightFrame, type HighlightSyncState } from '../shared/HighlightSync'
import type { PreparedTimings } from '../shared/HighlightEngine'
import type { ActiveWord } from '../data/models'
import { washClock, type WashClock, type WashSpan } from '../shared/HighlightWash'
import { stoppedBefore, type AudibleSilence } from '../shared/WaslByVoice'
import type { Rewind, RewindCovers } from '../shared/RepeatRewind'
import type { VerseLight } from '../shared/VerseVoice'
import { getTuning } from '../ui/reader/InkEngine'

/** Shared frame authority. DOM masks read it without publishing React frame state. */
class HighlightTimeline {
  state: HighlightSyncState | null = null
  /** The playing verse's audible pauses; empty until its audio is analysed. */
  pauses: readonly AudibleSilence[] = []
  /** The playing verse's word times, for ink that is planned over the whole verse. */
  timings: PreparedTimings | null = null
  /** What the playing verse's voice does to its words' light; null until it has been heard. */
  light: VerseLight | null = null
  /** The reciter's beat through the playing verse, worked out when first asked for. */
  beatMs: () => number | null = () => null
  /** The playing verse's rewinds, and the one holding words at the last sampled frame. */
  rewind: Rewind | null = null
  rewindVerse = ''
  rewindCovers: RewindCovers | null = null
  /** Paints a changed frame ([paintRewind]). */
  onRewind: () => void = () => {}
  setRewind(rewind: Rewind | null, frame: HighlightFrame | null): void {
    this.rewind = rewind
    if (frame) this.rewindVerse = `${frame.item.surah}:${frame.item.ayah}`
    this.rewindCovers = (frame && rewind?.coversAt(frame.occurrence, frame.inkMs, null)) ?? null
    this.onRewind()
  }
  /** The pauses the ink stands still in, for a [window]. */
  get quiet(): readonly AudibleSilence[] { return getTuning().silenceGate ? this.pauses : [] }
  /** Whether the reciter stopped between [previousArabic] and the word timed from [boundaryMs]. False while unknown. */
  stopped(previousArabic: string, boundaryMs: number): boolean {
    return getTuning().waslByVoice && stoppedBefore(previousArabic, boundaryMs, this.pauses)
  }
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
      clock: washClock({ ...span, startMs, durationMs: Math.max(1, wallDurationMs * state.sample.speed) }) }
  }
}
/** How a word is sounded, for [pacing]: its voiced time over [wallDurationMs], and the verse's beat. */
export function spokenVoice(timing: ActiveWord, wallDurationMs: number): { voicedMs: number; beatMs: number | null } | undefined {
  const window = timing.startMs == null ? null : highlightTimeline.window(timing.startMs, wallDurationMs, {
    quiet: highlightTimeline.quiet, voicedEndMs: timing.startMs + (timing.spokenMs ?? timing.durationMs),
  })
  return window ? { voicedMs: window.clock.voicedMs, beatMs: highlightTimeline.beatMs() } : undefined
}
export interface MediaWashWindow { item: HighlightFrame['item']; inkGeneration: number; clock: WashClock }

/** Whether [frame] is of the performance [window] was captured in. */
export const matches = (window: MediaWashWindow, frame: HighlightFrame) => window.inkGeneration === frame.inkGeneration &&
  window.item.surah === frame.item.surah && window.item.ayah === frame.item.ayah && window.item.reciter === frame.item.reciter

export function mediaWashProgress(window: MediaWashWindow, frame: HighlightFrame | null): number {
  return frame && matches(window, frame) ? window.clock.progressAt(frame.inkMs) : 1
}
/** [mediaWashProgress] for a letter met at the end of the verse before its own: whole once that verse
 * plays, null once the voice is anywhere else. */
export function mediaMeetingProgress(window: MediaWashWindow, frame: HighlightFrame | null): number | null {
  if (!frame || window.inkGeneration !== frame.inkGeneration || window.item.reciter !== frame.item.reciter ||
    window.item.surah !== frame.item.surah) return null
  if (frame.item.ayah === window.item.ayah + 1) return 1
  return frame.item.ayah === window.item.ayah ? window.clock.progressAt(frame.inkMs) : null
}
/** [mediaWashProgress] for the gloss under the word. */
export function mediaGlossProgress(window: MediaWashWindow, frame: HighlightFrame | null): number {
  return frame && matches(window, frame) ? window.clock.glossProgressAt(frame.inkMs) : 1
}
export const highlightTimeline = new HighlightTimeline()

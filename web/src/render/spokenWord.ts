import type { ActiveWord } from '../data/models'
import { highlightTimeline, matches, type MediaWashWindow } from '../playback/highlightTimeline'
import { tarjiSignal } from '../playback/tarjiSignal'
import { heldFromMs, spokenLight, type SpokenLight } from '../shared/VerseVoice'
import { inkStage } from './ink/inkStage'

/** How a word is held by the reciter: only Arabic is, and the meaning under it only trembles with him. */
interface Held {
  arabic: string
  /** He stops after it, which lengthens its last letter. */
  stops: boolean
  /** The word he came to it from without stopping. */
  previousArabic?: string
}

/** One saying of a word, as light on the recording's own clock (Android `SaidWord`). */
export class SpokenWord {
  private readonly window: MediaWashWindow | null
  private readonly speed = tarjiSignal.speed
  private light: SpokenLight | null = null

  /** Made as the word begins: the clock is the one of this performance. */
  constructor(private readonly position: number, timing: ActiveWord | null | undefined, private readonly held?: Held) {
    const { startMs, durationMs } = timing ?? {}
    this.window = startMs == null || !durationMs ? null : highlightTimeline.window(startMs, durationMs / this.speed, {
      quiet: highlightTimeline.quiet, voicedEndMs: startMs + durationMs,
    })
  }

  /** The voice's light in it: 1 at rest. */
  get level(): number { return this.light?.level ?? 1 }
  /** How hot his climb has made it. */
  get heat(): number { return this.light?.heat ?? 0 }

  /** Brings the light to this frame; [active], or drying after it. */
  hear(active: boolean, now?: number): void {
    const frame = this.window && highlightTimeline.frame(now)
    // The voice has gone on to another verse: the light dries as it was left.
    if (!frame || !matches(this.window!, frame)) return
    this.light ??= this.speak()
    this.light.hear(highlightTimeline.light, frame.heardMs, active, inkStage.glows)
  }

  private speak(): SpokenLight {
    const { held, window } = this
    const from = held ? heldFromMs(held.arabic, window!.clock, highlightTimeline.beatMs(), held.stops, held.previousArabic) : null
    return spokenLight(this.position, window!.clock, this.speed, from)
  }
}

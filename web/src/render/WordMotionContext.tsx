import { createContext, useContext, useMemo, type ReactNode } from 'react'
import { inkStage, type InkWord } from './ink/inkStage'
import { forgetLead } from './ink/wordClock'
import { InkState } from '../ui/reader/InkEngine'

export interface WashTarget {
  /** [gloss] is where the gloss's own fade stands ([glossFade]d progress); [held] is the wash
   * of its first letter's own ink, or 0 ([WordMotionRegistry.meet]). */
  paint(progress: number, feather: number, gloss: number, held: number): void
}
/** Per rendered verse/page: connected prefixes never escape into another reader. */
export class WordMotionRegistry {
  targets = new Map<string, WashTarget>()
  prefixes = new Map<string, number>()
  /** How far the same bloom has gone among the word's letters, which is what liquid ink follows. */
  letterPrefixes = new Map<string, number>()
  /** The words as the GPU's ink draws them. */
  inks = new Map<string, InkWord>()
  /** The word the voice is coming to. */
  private approached: InkWord | null = null
  progress = new Map<string, number>()
  /** Words a short-word lead-in (not wasl) began, by the lead's share of their fade: they skip the trailing stretch. */
  led = new Map<string, number>()
  /** Whether the reciter stopped before the next word, as the word before it drew it. */
  junction: { key: string; boundaryMs: number; stopped: boolean } | null = null
  /** The word a closing word runs into, in the next verse, and that closing word: its first word enters joined. */
  arrival: { key: string; arabic: string } | null = null
  /** A next verse's first word, by how far its first letter's own ink is laid while the voice holds it. */
  held = new Map<string, number>()
  private meeting: { key: string; frame: number } | null = null
  private activation: number | undefined
  enter(activation: number): void {
    if (this.activation !== undefined && this.activation !== activation) {
      // A seek mid-lead leaves the next word waiting: take back what it was lent.
      this.part()
      for (const key of this.prefixes.keys()) this.targets.get(key)?.paint(0, 1, 0, 0)
      if (this.approached) forgetLead(this.approached.clock)
      this.approached = null
      this.held.clear()
      this.prefixes.clear()
      this.letterPrefixes.clear()
      this.progress.clear()
      this.led.clear()
      this.junction = null
      this.arrival = null
    }
    this.activation = activation
  }
  private comeTo(ink: InkWord): void {
    // The voice went back for a repeat instead: the word it was coming to waits again.
    if (this.approached !== ink && this.approached?.clock.state === InkState.Upcoming) forgetLead(this.approached.clock)
    this.approached = ink
  }
  /** [key] is [ahead] of its start (-1..0 of the word before it): its first letter fades in. */
  approach(key: string, ahead: number): void {
    const ink = this.inks.get(key)
    if (!ink) return
    this.comeTo(ink)
    ink.clock.ahead = Math.min(0, Math.max(-1, ahead))
    inkStage.wake(ink)
  }
  /** Lays [key]'s opening before its turn: [progress] of its wash, or [letters] of its liquid ink. */
  prefix(key: string, progress: number, feather: number, letters: number, gloss = progress): void {
    this.prefixes.set(key, progress)
    this.letterPrefixes.set(key, letters)
    const ink = this.inks.get(key)
    if (ink) {
      this.comeTo(ink)
      Object.assign(ink.clock, {
        joined: progress, joinedLetters: letters, joinedFeather: feather, held: this.held.get(key) ?? 0,
      })
      if (progress > 0) inkStage.wake(ink)
    }
    this.targets.get(key)?.paint(progress, feather, gloss, this.held.get(key) ?? 0)
  }
  /**
   * The voice holds [key]'s first letter at the end of the verse before: ink it there. Runs on its own,
   * since the closing word is over by then. [progress] is 0..1, or null once the voice has gone elsewhere.
   * [end] is where it leaves the word's wash, that letter's own ink, and the liquid ink's place among the letters.
   */
  meet(key: string, progress: () => number | null, end: { wash: number; letter: number; opening: number }, feather: number): void {
    if (this.meeting?.key === key) return
    this.part()
    const meeting = { key, frame: 0 }
    this.meeting = meeting
    const tick = () => {
      const p = progress()
      if (p == null) {
        this.held.delete(key)
        this.prefix(key, 0, feather, 0)
        this.prefixes.delete(key)
        this.letterPrefixes.delete(key)
      } else if (p > 0) {
        this.held.set(key, end.letter * p)
        this.prefix(key, end.wash * p, feather, end.opening * p)
      }
      if (p == null || p >= 1) this.meeting = null
      else meeting.frame = requestAnimationFrame(tick)
    }
    tick()
  }
  /** Ends a meeting where it is: its word has begun, or the voice left. */
  part(key?: string): void {
    if (!this.meeting || key != null && this.meeting.key !== key) return
    cancelAnimationFrame(this.meeting.frame)
    this.meeting = null
  }
}
const Context = createContext<WordMotionRegistry | null>(null)
export function WordMotionProvider({ children }: { children: ReactNode }) {
  const parent = useContext(Context)
  const registry = useMemo(() => parent ?? new WordMotionRegistry(), [parent])
  return <Context.Provider value={registry}>{children}</Context.Provider>
}
export function useWordMotionRegistry(): WordMotionRegistry {
  const registry = useContext(Context)
  return useMemo(() => registry ?? new WordMotionRegistry(), [registry])
}

import { createContext, useContext, useMemo, type ReactNode } from 'react'

export interface WashTarget {
  /** [gloss] is where the gloss's own fade stands ([glossFade]d progress); [held] is the wash
   * of its first letter's own ink, or 0 ([WordMotionRegistry.meet]). */
  paint(progress: number, feather: number, gloss: number, held: number): void
}
/** Per rendered verse/page: connected prefixes never escape into another reader. */
export class WordMotionRegistry {
  targets = new Map<string, WashTarget>()
  prefixes = new Map<string, number>()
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
      this.held.clear()
      this.prefixes.clear()
      this.progress.clear()
      this.led.clear()
      this.junction = null
      this.arrival = null
    }
    this.activation = activation
  }
  prefix(key: string, progress: number, feather: number, gloss = progress): void {
    this.prefixes.set(key, progress)
    this.targets.get(key)?.paint(progress, feather, gloss, this.held.get(key) ?? 0)
  }
  /**
   * The voice holds [key]'s first letter at the end of the verse before: ink it there. Runs on its own,
   * since the closing word is over by then. [progress] is 0..1, or null once the voice has gone elsewhere.
   */
  meet(key: string, progress: () => number | null, end: { wash: number; letter: number }, feather: number): void {
    if (this.meeting?.key === key) return
    this.part()
    const meeting = { key, frame: 0 }
    this.meeting = meeting
    const tick = () => {
      const p = progress()
      if (p == null) {
        this.held.delete(key)
        this.prefix(key, 0, feather)
        this.prefixes.delete(key)
      } else if (p > 0) {
        this.held.set(key, end.letter * p)
        this.prefix(key, end.wash * p, feather)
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

import { createContext, useContext, useMemo, type ReactNode } from 'react'

export interface WashTarget {
  /** [gloss] is where the gloss's own fade stands ([glossFade]d progress). */
  paint(progress: number, feather: number, gloss: number): void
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
  private activation: number | undefined
  enter(activation: number): void {
    if (this.activation !== undefined && this.activation !== activation) {
      // A seek mid-lead leaves the next word waiting: take back what it was lent.
      for (const key of this.prefixes.keys()) this.targets.get(key)?.paint(0, 1, 0)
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
    this.targets.get(key)?.paint(progress, feather, gloss)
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

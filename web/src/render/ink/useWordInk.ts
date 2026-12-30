import { useLayoutEffect, useRef, type RefObject } from 'react'
import type { Word } from '../../data/models'
import type { InkWord as WordState } from '../../ui/reader/InkEngine'
import { InkState } from '../../ui/reader/InkEngine'
import { verseOf } from '../rewindWash'
import type { WordMotion } from '../useWordWash'
import { useWordMotionRegistry } from '../WordMotionContext'
import { InkWord, inkStage } from './inkStage'
import { newWordClock, type WordClock } from './wordClock'

/** Words past the voice whose ink is built before it gets there. */
const WARM_AHEAD = 4

export function useWordClock(): WordClock {
  const clock = useRef<WordClock>(undefined)
  return clock.current ??= newWordClock()
}

/**
 * Has the GPU draw this word while the voice is at it. Called after the hooks
 * that time its ink, whose numbers it follows.
 */
export function useWordInk({ word, text, ink, activation, motion, english, shell, clock }: {
  word: Word
  /** The word as it is printed. */
  text: string
  ink: WordState
  activation: number
  motion?: WordMotion
  english: boolean
  /** Holds the word's glyph and its cover. */
  shell: RefObject<HTMLElement | null>
  clock: WordClock
}): void {
  const registry = useWordMotionRegistry()
  const drawn = useRef<InkWord>(null)
  const { position } = word
  const key = motion?.key ?? ''
  clock.state = ink.state
  clock.repeat = ink.repeat

  useLayoutEffect(() => {
    const el = shell.current
    const glyph = el?.querySelector<HTMLElement>(':scope > .word-ink-slot > :first-child')
    if (!el || !glyph || !key) return
    const verse = verseOf(key)
    const [surah, ayah] = verse.split(':').map(Number)
    const made = new InkWord({ shell: el, glyph, rtl: !english, verse, position, placement: (surah! * 1000 + ayah!) * 1000 + position }, clock)
    drawn.current = made
    registry.inks.set(key, made)
    inkStage.prepare()
    inkStage.hold(made)
    return () => {
      inkStage.drop(made)
      drawn.current = null
      if (registry.inks.get(key) === made) registry.inks.delete(key)
    }
  }, [registry, key, position, english, shell, clock])

  useLayoutEffect(() => drawn.current?.misplace(), [text])

  useLayoutEffect(() => {
    drawn.current?.turn()
    if (ink.state !== InkState.Active) return
    const verse = verseOf(key)
    const [surah, ayah] = verse.split(':').map(Number)
    // Into the next verse too, whose first word may be joined to this one's last.
    const next = Array.from({ length: WARM_AHEAD }, (_, i) =>
      registry.inks.get(`${verse}:${position + 1 + i}`)).filter((it) => it != null)
    for (let i = 1; next.length < WARM_AHEAD; i++) {
      const it = registry.inks.get(`${surah}:${ayah! + 1}:${i}`)
      if (!it) break
      next.push(it)
    }
    inkStage.warm(next)
  }, [ink.state, ink.repeat, activation, registry, key, position])
}

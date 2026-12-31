import { useLayoutEffect, useRef, type MutableRefObject, type RefObject } from 'react'
import { getTuning, InkState, type InkWord } from '../ui/reader/InkEngine'
import { wordFadeAlpha } from '../ui/reader/WordHighlight'
import type { RewindCovers } from '../shared/RepeatRewind'
import { applyMask, applyPaperCover, cachedPaperCoverMask, cachedWashMask, clearPaperCover } from './inkWash'
import { registerRewindWord, rewindCoversOn, verseOf } from './rewindWash'
import type { WordMotion } from './useWordWash'

/** Where the orange wash of a repeat stands ([useRepeatWash]). */
export interface RepeatCoat {
  progress: MutableRefObject<number>
  feather: MutableRefObject<number>
}

/**
 * The rewind before a repeat, over one word (Android `InkMotion.rewindInk`).
 * While the edge travels it lies over all the word shows, any orange included.
 * Once it is home the word is unread until its orange coat comes, and is
 * revealed under that coat, on the coat's own edge. Arabic is dimmed by paper,
 * never by glyph alpha; English, like its own wash, by a mask on the letters.
 */
export function useRewindWash({ position, ink, activation, motion, english, target, secondary, washing, coat, repaint }: {
  position: number
  ink: InkWord
  activation: number
  motion?: WordMotion
  english: boolean
  /** The Arabic word's paper cover, or the English word's letters. */
  target: RefObject<HTMLElement | null>
  /** The gloss and transliteration under the word: they go back with it. */
  secondary: readonly RefObject<HTMLElement | null>[]
  /** The word's own first wash is still running: it owns the cover. */
  washing: MutableRefObject<boolean>
  coat: RepeatCoat
  /** Set to what the orange wash calls as it moves, so coat and reveal are one draw. */
  repaint: MutableRefObject<() => void>
}) {
  const live = useRef(ink)
  live.current = ink
  const painted = useRef(false)
  const verse = motion ? verseOf(motion.key) : ''

  // A filter, so it lies over whatever opacity the word's own wash has given them.
  const fadeSecondary = (inked: number) => {
    for (const { current } of secondary) {
      if (current) current.style.filter = inked < 1 ? `opacity(${wordFadeAlpha(inked)})` : ''
    }
  }

  const paint = useRef((_covers: RewindCovers | null) => {})
  paint.current = (covers) => {
    const el = target.current
    if (!el) return
    const { state, repeat } = live.current
    const slot = english ? el.parentElement : null
    const shade = covers?.at(position) ?? 1
    const over = !repeat || covers?.running === true
    const progress = over ? shade : Math.max(shade, coat.progress.current)
    const waits = state === InkState.Upcoming || state === InkState.Plain || (washing.current && !repeat)
    if (waits || progress >= 1) {
      if (!painted.current) return
      painted.current = false
      fadeSecondary(1)
      if (slot) applyMask(slot, 'none')
      if (waits) return
      if (english) applyMask(el, 'none')
      else clearPaperCover(el)
      return
    }
    painted.current = true
    fadeSecondary(progress)
    const { upcomingAlpha, rewindFeather } = getTuning()
    const feather = over ? rewindFeather : coat.feather.current
    if (slot) {
      const mask = cachedWashMask(progress, upcomingAlpha, false, feather)
      applyMask(slot, over ? mask : 'none')
      applyMask(el, over ? 'none' : mask)
      return
    }
    el.style.transition = 'none'
    el.style.opacity = '1'
    applyPaperCover(el, cachedPaperCoverMask(progress, upcomingAlpha, true, feather))
  }
  repaint.current = () => {
    const covers = rewindCoversOn(verse)
    if (covers || painted.current) paint.current(covers)
  }

  useLayoutEffect(
    () => verse ? registerRewindWord(verse, { position, paint: (covers) => paint.current(covers) }) : undefined,
    [verse, position],
  )
  // After the word's own wash has settled or cleared its cover for this state.
  useLayoutEffect(() => repaint.current(), [ink.state, ink.repeat, activation, motion?.timing?.startMs, repaint])
}

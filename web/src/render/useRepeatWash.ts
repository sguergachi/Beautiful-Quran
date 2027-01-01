import { useLayoutEffect, useRef, type MutableRefObject, type RefObject } from 'react'
import {
  getTuning,
  InkState,
  pacing,
  unseenShare,
  washOpening,
  type InkWord,
} from '../ui/reader/InkEngine'
import type { Word } from '../data/models'
import type { WordMotion } from './useWordWash'
import { tarjiSignal } from '../playback/tarjiSignal'
import { highlightTimeline, mediaWashProgress, spokenVoice } from '../playback/highlightTimeline'
import { cubicBezierEase } from '../ui/theme/Fade'
import { applyMask, cachedWashMask, runRepeatFadeOut } from './inkWash'
import { rewindCoversOn, rewindTiming, verseOf } from './rewindWash'
import { INK_RELEASE } from '../ui/motion/easing'
import type { WordClock } from './ink/wordClock'
import { englishRevealDurationMs } from '../ui/reader/EnglishRevealTiming'

/** Android rememberRepeatWash: measured dwell, concurrent residuals, history
 * already complete on seek. A preceding orange wash never delays live speech.
 */
export function useRepeatWash(
  word: Word,
  ink: InkWord,
  activation: number,
  english: boolean,
  motion: WordMotion | undefined,
  mounted: boolean,
  overlay: RefObject<HTMLSpanElement | null>,
  unmount: () => void,
  /** The rewind reveals the word under this coat, in the same draw. */
  moved: MutableRefObject<() => void>,
  /** What the GPU's ink reads of this coat. */
  clock: WordClock,
) {
  const previous = useRef({ repeat: false, activation: 0, occurrence: -1 })
  const live = useRef(ink)
  live.current = ink
  const stop = useRef<(() => void) | null>(null)
  const fading = useRef<(() => void) | null>(null)
  const running = useRef(false)
  const progress = useRef(1)
  const coatFeather = useRef(getTuning().washFeather)
  const dry = () => {
    const el = overlay.current
    if (!el || live.current.repeat) return
    fading.current?.()
    fading.current = runRepeatFadeOut(el, () => {
      fading.current = null
      if (!live.current.repeat) unmount()
    }, undefined, (left) => { clock.orange = left })
  }
  useLayoutEffect(() => {
    if (!mounted || !overlay.current) return
    const el = overlay.current,
      prev = previous.current
    const reveal =
      ink.repeat &&
      (!prev.repeat || (activation !== 0 && activation !== prev.activation) ||
        ink.state === InkState.Active && motion?.timing?.startMs !== prev.occurrence)
    const release = !ink.repeat && prev.repeat
    previous.current = { repeat: ink.repeat, activation, occurrence: motion?.timing?.startMs ?? -1 }
    if (release) {
      if (!running.current) dry()
      return
    }
    if (!reveal) return
    stop.current?.()
    fading.current?.()
    fading.current = null
    el.style.opacity = '1'
    clock.orange = 1
    if (ink.state !== InkState.Active) {
      // Seeking into an already-spoken chain exposes its history immediately.
      progress.current = clock.coat = clock.coatLetters = 1
      applyMask(el, 'none')
      running.current = false
      stop.current = null
      return
    }
    const t = { ...getTuning() }
    const ordinaryDuration = Math.max(
      1,
      motion?.timing
        ? motion.timing.durationMs / tarjiSignal.speed
        : t.repeatSweepMs,
    )
    const whole = english
      ? englishRevealDurationMs(ordinaryDuration, motion?.timing?.spokenMs, tarjiSignal.speed)
      : ordinaryDuration
    const timing = motion?.timing
    const startMs = timing?.startMs ?? null
    const verse = motion ? verseOf(motion.key) : ''
    const { heldMs, holdUntilMs } = startMs == null ? {} : rewindTiming(verse, word.position, startMs)
    const duration = Math.max(1, Math.min(whole, (heldMs ?? Infinity) / tarjiSignal.speed))
    const paced =
      !english && motion?.timing
        ? pacing(
            word.arabic,
            motion.timing,
            motion.isAyahFinal,
            startMs != null && motion.previousArabic && highlightTimeline.stopped(motion.previousArabic, startMs)
              ? undefined : motion.previousArabic,
            undefined,
            // The nūn he hums into the next word, where he goes straight on to it.
            startMs != null && motion.nextArabic && motion.timing.nextWordPosition === word.position + 1 &&
              !highlightTimeline.stopped(word.arabic, startMs + motion.timing.durationMs)
              ? motion.nextArabic : undefined,
            spokenVoice(motion.timing, whole),
          )
        : null
    // The letters keep their time in a window a rewind cuts short.
    const curve = paced && duration < whole ? paced.cutTo(duration / whole) : paced
    const feather = curve ? t.pacedFeather : t.washFeather
    coatFeather.current = clock.coatFeather = feather
    const mediaWindow = timing && startMs != null ? highlightTimeline.window(startMs, duration, {
      quiet: english ? [] : highlightTimeline.quiet,
      voicedEndMs: startMs + (curve ? timing.spokenMs ?? timing.durationMs : timing.durationMs),
      ...(holdUntilMs == null ? null : { holdUntilMs, openShare: unseenShare(curve != null) }),
    }) : null
    const opening = english || curve || holdUntilMs != null ? null
      : washOpening(mediaWindow?.clock.voicedMs ?? duration * tarjiSignal.speed)
    const ease = english
      ? INK_RELEASE
      : ([t.sweepEaseX1, t.sweepEaseY1, t.sweepEaseX2, t.sweepEaseY2] as const)
    const source = tarjiSignal.sourceKey
    let elapsed = 0,
      last = performance.now(),
      lastMedia = tarjiSignal.positionMs,
      frame = 0,
      cancelled = false
    running.current = true
    progress.current = 0
    const lay = (p: number, letters: number) => {
      clock.coat = p
      clock.coatLetters = letters
      // The page keeps still under the GPU's word, but is left as it is to be found.
      if (clock.drawn && p < 1) return
      // The voice is back but the edge is not: the last repeat's orange stays until the edge takes it.
      const kept = rewindCoversOn(verse)?.orangeTarget === word.position
      applyMask(el, kept ? 'none' : cachedWashMask(p, 0, !english, feather))
      moved.current()
    }
    lay(0, 0)
    const tick = (now: number) => {
      if (cancelled) return
      const delta = Math.max(0, now - last)
      last = now
      const media = tarjiSignal.positionMs
      if (!source || tarjiSignal.isPlaying) {
        elapsed +=
          source &&
          source === tarjiSignal.sourceKey &&
          live.current.state === InkState.Active
            ? Math.max(0, media - lastMedia) / tarjiSignal.speed
            : delta
      }
      lastMedia = media
      const at = mediaWindow ? mediaWashProgress(mediaWindow, highlightTimeline.frame(now)) : Math.min(1, elapsed / duration)
      const p = curve ? curve.at(at) : cubicBezierEase(opening?.at(at) ?? at, ...ease)
      progress.current = p
      lay(p, curve ? curve.atLetters(at) : p)
      if (at >= 1) {
        running.current = false
        stop.current = null
        dry()
      } else frame = requestAnimationFrame(tick)
    }
    frame = requestAnimationFrame(tick)
    stop.current = () => {
      cancelled = true
      cancelAnimationFrame(frame)
      running.current = false
    }
    // Capture tuning/duration at Reveal only; Active→Recited keeps this clock.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ink.repeat, ink.state, activation, motion?.timing?.startMs, mounted, english])
  useLayoutEffect(
    () => () => {
      stop.current?.()
      fading.current?.()
      previous.current = { repeat: false, activation: 0, occurrence: -1 }
      clock.orange = 0
    },
    [],
  )
  return { progress, feather: coatFeather }
}

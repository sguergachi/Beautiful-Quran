import { useLayoutEffect, useRef, type RefObject } from 'react'
import type { ActiveWord, Word } from '../data/models'
import {
  connection,
  connectionProgress,
  waslPrefixCompletion,
  waslPrefixStart,
} from '../shared/tajweedPacing'
import { cubicBezierEase } from '../ui/theme/Fade'
import {
  getTuning,
  upcomingAlpha,
  glossFade,
  glossFadeInverse,
  glossMinWordMs,
  heldLetterProgress,
  InkState,
  MEETING_BLOOM_MS,
  pacing,
  leadAt,
  nextSweepMs,
  paces,
  shortWordLead,
  visualSweepMs,
  washOpening,
  type InkWord,
} from '../ui/reader/InkEngine'
import { tarjiSignal } from '../playback/tarjiSignal'
import { highlightTimeline, mediaGlossProgress, mediaMeetingProgress, mediaWashProgress, spokenVoice } from '../playback/highlightTimeline'
import {
  applyMask,
  applyPaperCover,
  cachedPaperCoverMask,
  cachedWashMask,
  clearPaperCover,
} from './inkWash'
import { INK_RELEASE } from '../ui/motion/easing'
import { rewindTiming, verseOf } from './rewindWash'
import { useWordMotionRegistry } from './WordMotionContext'
import { forgetLead, type WordClock } from './ink/wordClock'
import { SpokenWord } from './spokenWord'
import { englishRevealDurationMs } from '../ui/reader/EnglishRevealTiming'

export interface WordMotion {
  key: string
  timing?: ActiveWord | null
  isAyahFinal: boolean
  previousArabic?: string
  nextArabic?: string
  /** The next word closes its verse (its waqf hold paces it). */
  nextIsAyahFinal?: boolean
}
/** Shared Arabic/English wash lifecycle. Active→Recited keeps the residual;
 * seek/recess/plain cancel it. All entry tuning is latched until completion.
 */
export function useWordWash({
  word,
  ink,
  activation,
  durationMs,
  english,
  target,
  motion,
  secondary: paintGloss,
  onActive,
  clock: live,
}: {
  word: Word
  ink: InkWord
  activation: number
  durationMs: number | null
  english: boolean
  target: RefObject<HTMLSpanElement | null>
  motion?: WordMotion
  /** Paints the gloss at a fade progress; null rests it at the word's state. */
  secondary?: (progress: number | null) => void
  onActive: () => void
  /** What the GPU's ink reads of this wash; while it draws the word, the page's own is left as it is. */
  clock: WordClock
}) {
  const registry = useWordMotionRegistry()
  const washing = useRef(false)
  const stop = useRef<(() => void) | null>(null)
  const prev = useRef<{ state: InkState; activation: number } | null>(null)
  const state = useRef(ink)
  state.current = ink
  const secondary = useRef(paintGloss)
  secondary.current = paintGloss
  const key = motion?.key ?? String(word.position)
  const group = key.slice(0, key.lastIndexOf(':') + 1)
  // A closing word the reciter joins to the next verse lends to that verse's first word.
  const runsOn = motion?.timing?.runsOnInto
  const nextKey = runsOn ? `${group.split(':', 1)[0]}:${runsOn.ayah}:1` : `${group}${word.position + 1}`,
    priorKey = `${group}${word.position - 1}`
  const latched = useRef({
    /** The saying of the word whose light is on it, kept while it dries. */
    spoken: null as SpokenWord | null,
    washProgress: (): number => 0,
  })

  useLayoutEffect(() => {
    const el = target.current
    if (!el) return
    const paint = (progress: number, feather: number, gloss: number, held: number) => {
      if (state.current.state !== InkState.Upcoming || state.current.repeat)
        return
      if (english) return // Meaning text follows its own strictly ordered wash.
      secondary.current?.(gloss)
      if (live.drawn) return
      el.style.transition = 'none'
      el.style.opacity = '1'
      applyPaperCover(
        el,
        cachedPaperCoverMask(
          progress,
          upcomingAlpha(),
          true,
          feather,
        ),
        held,
      )
    }
    registry.targets.set(key, { paint })
    return () => {
      registry.targets.delete(key)
      registry.prefixes.delete(key)
      registry.letterPrefixes.delete(key)
      registry.progress.delete(key)
    }
  }, [registry, key, target, english, live])

  useLayoutEffect(() => {
    const el = target.current
    if (!el) return
    const previous = prev.current
    prev.current = { state: ink.state, activation }
    const cancel = () => {
      stop.current?.()
      stop.current = null
      washing.current = false
    }
    const clear = () => {
      if (english) {
        applyMask(el, 'none')
        el.style.removeProperty('opacity')
      } else clearPaperCover(el)
    }
    // Before a repeat turns aside below: a last word said again is where he joins the next verse.
    const meetingMs = ink.state === InkState.Active && !english ? runsOn?.meetingMs : undefined
    const met = meetingMs ? connection(word.arabic, runsOn!.arabic) : null
    if (meetingMs && met) {
      registry.enter(activation)
      const wallMs = (meetingMs[1] - meetingMs[0]) / tarjiSignal.speed
      const window = highlightTimeline.window(meetingMs[0], wallMs)
      const { washFeather } = getTuning()
      registry.meet(nextKey, () => {
        const at = window && mediaMeetingProgress(window, highlightTimeline.frame())
        return at == null ? null : connectionProgress(at, 0, wallMs / MEETING_BLOOM_MS)
      }, {
        wash: (met.prefixFraction + Math.min(met.prefixFraction + 0.25, 0.55)) / (1 + washFeather),
        letter: heldLetterProgress(met.prefixFraction),
        opening: met.prefixFraction,
      }, washFeather)
    }
    if (ink.repeat && ink.state === InkState.Active) {
      const timing = motion?.timing
      const { startMs } = timing ?? {}
      const stops = startMs != null && highlightTimeline.stopped(word.arabic, startMs + timing!.durationMs)
      const parted = startMs != null && motion?.previousArabic != null && highlightTimeline.stopped(motion.previousArabic, startMs)
      latched.current = {
        spoken: new SpokenWord(word.position, timing, english ? undefined : {
          arabic: word.arabic,
          stops: stops || ((motion?.isAyahFinal ?? false) && !runsOn),
          previousArabic: parted ? undefined : motion?.previousArabic,
        }),
        washProgress: () => 1,
      }
    }
    if (
      ink.repeat ||
      ink.state === InkState.Upcoming ||
      ink.state === InkState.Plain
    ) {
      cancel()
      clear()
      live.wash = live.letters = 1
      registry.progress.delete(key)
      if (ink.state === InkState.Upcoming && !english) {
        const t = getTuning()
        el.style.transition = `opacity ${t.recessMs}ms cubic-bezier(0.4, 0, 0.2, 1)`
        el.style.opacity = String(1 - upcomingAlpha())
      }
      secondary.current?.(null)
      return
    }
    if (ink.state === InkState.Recited) {
      if (!washing.current) {
        clear()
        live.wash = live.letters = 1
        secondary.current?.(null)
      }
      return
    }
    if (
      previous?.state === InkState.Active &&
      previous.activation === activation
    )
      return
    cancel()
    onActive()
    registry.enter(activation)
    const tuning = { ...getTuning() }
    const ordinaryDuration = Math.max(1, durationMs ?? tuning.repeatSweepMs)
    const whole = english
      ? englishRevealDurationMs(ordinaryDuration, motion?.timing?.spokenMs, tarjiSignal.speed)
      : ordinaryDuration
    // A word the voice is about to rewind from is inked as the voice falls, so
    // the rewind starts from its far end with nothing still washing in.
    const heldMs = motion?.timing?.startMs == null ? undefined
      : rewindTiming(verseOf(key), word.position, motion.timing.startMs).heldMs
    const duration = Math.max(1, Math.min(whole, (heldMs ?? Infinity) / tarjiSignal.speed))
    const from = !english ? (registry.prefixes.get(key) ?? 0) : 0
    const lettersFrom = !english ? (registry.letterPrefixes.get(key) ?? 0) : 0
    // A join the text writes is drawn only if the reciter made it. Settled once
    // per word, and inherited from the word before, so a pause detected late
    // never tears a bloom half drawn.
    const timing = motion?.timing
    const startMs = timing?.startMs ?? null
    const wordEndMs = startMs == null ? 0 : startMs + timing!.durationMs
    const inherited = registry.junction?.key === key && registry.junction.boundaryMs === startMs
      ? registry.junction : null
    const joinedFrom = registry.arrival?.key === key ? registry.arrival.arabic : undefined
    // Met at the end of this file, its opening letter needs no second hold in the next.
    registry.arrival = runsOn && !met && !english ? { key: nextKey, arabic: word.arabic } : null
    const previousArabic = joinedFrom ?? motion?.previousArabic
    const nextArabic = runsOn?.arabic ?? motion?.nextArabic
    const isAyahFinal = (motion?.isAyahFinal ?? false) && !runsOn
    const stoppedBefore = joinedFrom == null && (inherited?.stopped ??
      (startMs != null && previousArabic != null && highlightTimeline.stopped(previousArabic, startMs)))
    const stoppedAfter = !runsOn && startMs != null && nextArabic != null && highlightTimeline.stopped(word.arabic, wordEndMs)
    registry.junction = { key: nextKey, boundaryMs: wordEndMs, stopped: stoppedAfter }
    // A short word led in during its predecessor's tail already has its bloom time.
    const leadShare = registry.led.get(key) ?? 0
    const ledIn = registry.led.delete(key)
    // The gloss picks up where that lead, or a wasl bloom's edge, left it.
    const glossFrom = ledIn ? leadShare : glossFadeInverse(from)
    const paced =
      !english && motion?.timing
        ? pacing(
            word.arabic,
            motion.timing,
            isAyahFinal,
            stoppedBefore ? undefined : previousArabic,
            from > 0 ? tuning.washFeather : undefined,
            // The nūn he hums into the next word, where he goes straight on to it.
            !stoppedAfter && motion.timing.nextWordPosition === word.position + 1 ? motion.nextArabic : undefined,
            spokenVoice(motion.timing, whole),
          )
        : null
    // Its letters keep their time: only the rest after them goes.
    const curve = paced && duration < whole ? paced.cutTo(duration / whole) : paced
    latched.current = {
      spoken: new SpokenWord(word.position, timing, english ? undefined : {
        arabic: word.arabic, stops: stoppedAfter || isAyahFinal, previousArabic: stoppedBefore ? undefined : motion?.previousArabic,
      }),
      washProgress: () => registry.progress.get(key) ?? 1,
    }
    // A wasl entry retains the donor's feather; changing it at handoff shifts
    // the already-visible prefix. The new sweep continues from that edge.
    registry.part(key)
    const held = registry.held.get(key) ?? 0
    registry.held.delete(key)
    registry.prefixes.delete(key)
    registry.letterPrefixes.delete(key)
    const feather =
      from > 0
        ? tuning.washFeather
        : curve
          ? tuning.pacedFeather
          : tuning.washFeather
    const connected =
      !english &&
      tuning.tajweedPacing &&
      tuning.holdConnect &&
      !stoppedAfter &&
      !met &&
      nextArabic
        ? connection(word.arabic, nextArabic)
        : null
    const start = waslPrefixStart(duration, tuning.waslPrefixMs)
    const completion = waslPrefixCompletion(
      duration,
      tuning.waslPrefixMs,
      tuning.waslHandoff,
    )
    const prefixEnd = connected
      ? (connected.prefixFraction +
          Math.min(connected.prefixFraction + 0.25, 0.55)) /
        (1 + tuning.washFeather)
      : 0
    // A short next word borrows its bloom from this word's tail (Android
    // InkEngine.shortWordLead); a short word with nothing to borrow from
    // trails instead (tempoSweepMs). The wasl carry-in stays on voiced time.
    // Nor does it lead in across a stop: it waits for its voice.
    const lead =
      !english && timing && !curve && motion?.nextArabic &&
      timing.nextWordPosition === word.position + 1
        ? shortWordLead(
            duration, false, timing.isRepeat, motion.nextArabic,
            nextSweepMs(timing, tarjiSignal.speed),
            paces(motion.nextArabic, motion.nextIsAyahFinal ?? false, word.arabic),
            connected != null || stoppedAfter,
          )
        : null
    const visual = english || heldMs != null
      ? duration
      : (visualSweepMs(duration, word.arabic, curve != null, ledIn, lead) ?? duration)
    // Not the verse's last word: the next verse ends its window, and a gloss
    // still settling there would snap to full.
    const glossMinWallMs = english || !secondary.current || motion?.isAyahFinal ? 0 : glossMinWordMs(visual, leadShare)
    // English keeps the plain timing clock: it has no reading pace of its own here.
    const quiet = english ? [] : highlightTimeline.quiet
    const mediaWindow = startMs != null ? highlightTimeline.window(startMs, visual, {
      glossMinMs: glossMinWallMs * tarjiSignal.speed, quiet,
      voicedEndMs: curve ? startMs + (timing!.spokenMs ?? timing!.durationMs) : wordEndMs,
    }) : null
    const voicedWindow = startMs != null ? highlightTimeline.window(startMs, duration, { quiet, voicedEndMs: wordEndMs }) : null
    const opening = english || curve ? null
      : washOpening(mediaWindow?.clock.voicedMs ?? visual * tarjiSignal.speed, from)
    // English flows word to word: only a word's own edge eases in, so its
    // reading pace keeps the near-linear curve (Android paces it by verse clock).
    const ease = english
      ? INK_RELEASE
      : ([tuning.sweepEaseX1, tuning.sweepEaseY1, tuning.sweepEaseX2, tuning.sweepEaseY2] as const)
    let elapsed = 0,
      last = performance.now(),
      frame = 0,
      inked = false,
      cancelled = false
    const source = tarjiSignal.sourceKey
    let lastMedia = tarjiSignal.positionMs
    washing.current = true
    registry.progress.set(key, 0)
    forgetLead(live)
    live.held = held
    live.feather = feather
    const paint = (progress: number) => {
      live.wash = progress
      if (live.drawn) return
      if (english) {
        el.style.removeProperty('opacity')
        applyMask(
          el,
          cachedWashMask(progress, upcomingAlpha(), false, feather),
        )
      } else {
        el.style.transition = 'none'
        el.style.opacity = '1'
        applyPaperCover(
          el,
          cachedPaperCoverMask(progress, upcomingAlpha(), true, feather),
          held,
        )
      }
    }
    live.letters = lettersFrom
    paint(from)
    secondary.current?.(english ? from : glossFade(glossFrom))
    const tick = (now: number) => {
      if (cancelled) return
      const delta = Math.max(0, now - last)
      last = now
      const currentMedia = tarjiSignal.positionMs
      const running = !source || tarjiSignal.isPlaying
      // English wrapped words wait for the previous residual to finish.
      const prior = english ? registry.progress.get(priorKey) : undefined
      if (running && (prior == null || prior >= 1)) {
        if (
          source &&
          source === tarjiSignal.sourceKey &&
          state.current.state === InkState.Active
        ) {
          // A frozen/buffering media clock must freeze ink too.
          elapsed += Math.max(0, currentMedia - lastMedia) / tarjiSignal.speed
        } else elapsed += delta
      }
      lastMedia = currentMedia
      const priorIncomplete = english && prior != null && prior < 1
      const sample = mediaWindow ? highlightTimeline.frame(now) : null
      const clock = priorIncomplete ? 0 : mediaWindow
        ? mediaWashProgress(mediaWindow, sample)
        : Math.min(1, elapsed / visual)
      const voicedClock = priorIncomplete ? 0 : voicedWindow
        ? mediaWashProgress(voicedWindow, sample ?? highlightTimeline.frame(now))
        : Math.min(1, elapsed / duration)
      const shaped = clock >= 1 ? 1 : curve ? curve.at(clock) : cubicBezierEase(opening?.at(clock) ?? clock, ...ease)
      const progress = from + (1 - from) * shaped
      const glossClock = english || !secondary.current ? clock
        : mediaWindow ? mediaGlossProgress(mediaWindow, sample)
        : Math.min(1, elapsed / Math.max(visual, glossMinWallMs))
      const lettered = clock >= 1 ? 1 : curve ? curve.atLetters(clock) : shaped
      live.letters = lettersFrom + (1 - lettersFrom) * lettered
      // Finished ink has no mask, and a cover without one hides the word.
      if (clock < 1) paint(progress)
      else if (!inked) {
        inked = true
        live.wash = 1
        clear()
      }
      secondary.current?.(english ? progress : glossFade(glossFrom + (1 - glossFrom) * glossClock))
      registry.progress.set(key, progress)
      const current = state.current.state === InkState.Active
      // The next word's first letter fades in until something inks it: the voice, a join, or a lead.
      if (current && !english && !stoppedAfter) {
        const inksAt = connected ? start : lead ? 1 - lead.borrowMs / duration : 1
        registry.approach(nextKey, voicedClock / Math.max(0.01, inksAt) - 1)
      }
      if (connected && current) {
        const joined = connectionProgress(voicedClock, start, completion)
        registry.prefix(nextKey, prefixEnd * joined, tuning.washFeather, connected.prefixFraction * joined)
      }
      const leading = lead != null && current
      if (leading) {
        const tail = lead.borrowMs / duration
        const u = (voicedClock - (1 - tail)) / tail
        if (u > 0) {
          const led = leadAt(lead, u)
          registry.prefix(nextKey, led, tuning.washFeather, led, glossFade((led / lead.reach) * lead.share))
          registry.led.set(nextKey, lead.share)
        }
      }
      // A lending word's own wash ends early; keep ticking to lay the lead.
      if (clock >= 1 && glossClock >= 1 && !(leading && voicedClock < 1)) {
        washing.current = false
        stop.current = null
      } else frame = requestAnimationFrame(tick)
    }
    frame = requestAnimationFrame(tick)
    stop.current = () => {
      cancelled = true
      cancelAnimationFrame(frame)
    }
    // Entry-only: mid-word tuning/duration changes must never rewind the edge.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ink.state, ink.repeat, activation, english, key, registry])

  useLayoutEffect(
    () => () => {
      stop.current?.()
      stop.current = null
      washing.current = false
      prev.current = null
    },
    [],
  )
  return { washing, latched }
}

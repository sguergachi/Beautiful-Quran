/**
 * The ink of the English leaf (Android `MushafEnglishSheet`): the voice's place
 * in the translation, planned over the whole verse in Kotlin and painted here,
 * word by word, on the display's own frames.
 *
 * Every printed word is a span. One the edge has not reached is dim; the few
 * words the edge is in carry the soft directional wash; the rest have no style
 * at all. A repeat's orange and the glimmer of fresh ink are painted through
 * the letters of the same span, so nothing is laid over the line.
 *
 * Where the GPU can, it draws the words the edge is in, and those still drying,
 * from the same numbers; the spans go on beneath it, unseen.
 */
import type { Word } from '../../data/models'
import type { EnglishLeafText } from '../../data/settings'
import { highlightTimeline, mediaWashProgress, type MediaWashWindow } from '../../playback/highlightTimeline'
import { tarjiSignal } from '../../playback/tarjiSignal'
import { applyMask, glintEnabled } from '../../render/inkWash'
import { InkWord, inkStage } from '../../render/ink/inkStage'
import { newWordClock } from '../../render/ink/wordClock'
import { SpokenWord } from '../../render/spokenWord'
import { EnglishInk, englishPlan, type EnglishFragment, type EnglishPlan, type EnglishWordInk } from '../../shared/EnglishBook'
import type { HighlightFrame } from '../../shared/HighlightSync'
import type { RewindCovers } from '../../shared/RepeatRewind'
import { appStore } from '../../store/appStore'
import { INK_RELEASE } from '../motion/easing'
import { cubicBezierEase, INK_PROFILE_STOPS, inkWashAlpha } from '../theme/Fade'
import { getTuning, InkState, policy, unseenShare, word as wordInk } from './InkEngine'
import { leafAlignment } from './leafBook'

/** A word's canvas reaches past its letters by this much, for the arm of an "f" (mushaf.css). */
const REACH = '0.2em'
const STEPS = 256
/** Words past the edge whose ink is built before it gets there. */
const WARM_AHEAD = 4
const GRADIENT_CACHE_LIMIT = 4096
const gradients = new Map<string, string>()

/** [position], a share of the letters, on a canvas that reaches past them. */
const along = (position: number) => `calc(${REACH} + (100% - 2 * ${REACH}) * ${position.toFixed(4)})`

/**
 * The wash's soft edge at [progress] through the letters [from] to [to] of a word, in
 * [colour] or as a mask. Beyond [to] there is none; beyond the edge, [resting].
 */
export function edgeGradient(progress: number, feather: number, resting: number, colour = '#000', from = 0, to = 1): string {
  const p = Math.min(STEPS, Math.max(0, Math.round(progress * STEPS))) / STEPS
  const key = `${p}|${feather.toFixed(3)}|${resting}|${colour}|${from.toFixed(3)}|${to.toFixed(3)}`
  const known = gradients.get(key)
  if (known) return known
  const at = (alpha: number) => `color-mix(in srgb, ${colour} ${(alpha * 100).toFixed(2)}%, transparent)`
  const stops: string[] = []
  if (from > 0) stops.push(`transparent ${along(from)}`)
  for (let i = 0; i < INK_PROFILE_STOPS; i++) {
    const pos = i / (INK_PROFILE_STOPS - 1)
    stops.push(`${at(inkWashAlpha(pos, p, resting, false, feather))} ${along(from + (to - from) * pos)}`)
  }
  if (to < 1) stops.push(`transparent ${along(to)}`)
  const gradient = `linear-gradient(to right, ${stops.join(', ')})`
  if (gradients.size >= GRADIENT_CACHE_LIMIT) gradients.clear()
  gradients.set(key, gradient)
  return gradient
}

/** The verse in hand, planned once for every fragment of it and every leaf that prints it. */
interface Planned {
  key: readonly unknown[]
  plan: EnglishPlan
  ready: boolean
}
let planned: Planned | null = null
let next: Planned | null = null

const sameKey = (a: readonly unknown[], b: readonly unknown[]) => a.length === b.length && a.every((part, i) => part === b[i])

/**
 * The plan to draw now. Conducting it is a verse's worth of arithmetic, so it happens between
 * frames; a verse whose timing was only refined keeps its last plan until the new one is ready
 * (Android `englishPresentedPlans`), or the edge would step back and then on again.
 */
function planFor(kind: EnglishLeafText, surahId: number, ayah: number, words: readonly Word[]): Planned | null {
  const { timings, pauses, rewind } = highlightTimeline
  if (!timings || timings.segments.length === 0) return null
  const tuning = getTuning()
  const verse = `${kind}:${surahId}:${ayah}`
  const alignment = leafAlignment(kind, surahId, ayah)
  const key = [verse, alignment, words, timings, pauses, rewind, tuning.tajweedPacing, tuning.waslByVoice]
  if (planned && sameKey(planned.key, key)) return planned
  if (next && sameKey(next.key, key)) return next.ready || planned?.key[0] !== verse ? (planned = next) : planned
  const plan = englishPlan(alignment, timings, words, pauses, rewind, policy)
  const made: Planned = { key, plan, ready: false }
  next = made
  setTimeout(() => {
    if (next !== made) return
    plan.conduct()
    // A new object: the inks drawn from the plan as it was are drawn again.
    next = { ...made, ready: true }
    if (planned === made) planned = next
  }, 0)
  if (planned?.key[0] !== verse) planned = made
  return planned
}

type Laid = 'read' | 'unread' | 'washing'

export class EnglishLeafPainter {
  private readonly shown: Laid[]
  private readonly tinted: boolean[]
  /** The tint last written, as written: the browser gives it back in other words. */
  private readonly images: string[] = []
  private ink: { of: Planned; ink: EnglishInk } | null = null
  private raf = 0
  private still = false
  private coats = new Float32Array(0)
  /** The repeat being said, and the clock its orange is laid on. */
  private sweep: { startMs: number; window: MediaWashWindow | null } | null = null
  /** Each word as it was last drawn, for what outlives the voice. */
  private readonly last: EnglishWordInk[] = []
  /** When the last repeat was over: its orange dries from there. */
  private driedFrom: number | null = null
  private glimmers = false
  /** The words the GPU has drawn or been readied for. */
  private readonly inks: (InkWord | undefined)[] = []
  private warmed = -1
  /** The Arabic word being said, whose voice moves the light of the words of its meaning. */
  private saying: { key: string; word: SpokenWord } | null = null
  private readonly said: (SpokenWord | undefined)[] = []

  constructor(
    private readonly spans: readonly HTMLElement[],
    private readonly fragment: EnglishFragment,
    private readonly kind: EnglishLeafText,
    private readonly words: readonly Word[],
  ) {
    this.shown = spans.map(() => 'read')
    this.tinted = spans.map(() => false)
  }

  /** Follows the voice from now on. [settle] paints one frame and stops: a picture of the leaf. */
  follow(settle = false) {
    cancelAnimationFrame(this.raf)
    this.still = settle
    const tick = (now: number) => {
      this.paint(now)
      if (!settle) this.raf = requestAnimationFrame(tick)
    }
    tick(performance.now())
  }

  /** The voice has left the verse: it is read, and any orange left on it dries. */
  release() {
    cancelAnimationFrame(this.raf)
    const tick = (now: number) => {
      const alpha = this.dry(now)
      this.lay(null, alpha)
      if (alpha > 0) this.raf = requestAnimationFrame(tick)
    }
    if (this.coats.some((coat) => coat > 0)) tick(performance.now())
    else this.lay(null, 0)
  }

  stop() {
    cancelAnimationFrame(this.raf)
  }

  /** Hands the words back as they were found: another leaf of the verse may be printed in the same spans. */
  dispose() {
    this.stop()
    for (const ink of this.inks) if (ink) inkStage.drop(ink)
    for (const el of this.spans) {
      applyMask(el, 'none')
      for (const property of ['opacity', 'transition', 'color', 'background-image']) el.style.removeProperty(property)
      el.classList.remove('mushaf-english-word--tint')
    }
  }

  private paint(now: number) {
    const { surahId, ayah } = this.fragment
    const frame = highlightTimeline.frame(now)
    const at = frame && frame.item.surah === surahId ? frame.item.ayah : null
    // The lead: the verse waits under its recess until the voice takes it up.
    if (at !== ayah || !frame) {
      this.spans.forEach((_, i) => this.show(i, at != null && at > ayah ? 'read' : 'unread'))
      return
    }
    const plan = planFor(this.kind, surahId, ayah, this.words)
    // No timings: nothing says where the voice is in the verse, so all of it is read ink.
    if (!plan) {
      this.spans.forEach((_, i) => this.show(i, 'read'))
      return
    }
    if (this.ink?.of !== plan) this.ink = { of: plan, ink: new EnglishInk(this.fragment, plan.plan) }
    const covers = highlightTimeline.rewindVerse === `${surahId}:${ayah}` ? highlightTimeline.rewindCovers : null
    const alpha = this.coat(frame, covers, now)
    this.listen()
    const { rewindFeather, glintFadeMs } = getTuning()
    this.lay(this.ink.ink.frame(frame.inkMs, covers, this.coats, rewindFeather, glintFadeMs), alpha)
  }

  /** Takes up the word the voice has come to. */
  private listen() {
    const active = appStore.getSnapshot().activeWord
    if (!glintEnabled() || !active || active.ayah !== this.fragment.ayah || active.finished) return
    const key = `${active.wordPosition}:${active.startMs}:${active.activation}`
    if (this.saying?.key !== key) this.saying = { key, word: new SpokenWord(active.wordPosition, active) }
  }

  /** Brings [coats] to this frame; returns how strong their orange is. */
  private coat(frame: HighlightFrame, covers: RewindCovers | null, now: number): number {
    const count = this.words.length
    if (this.coats.length !== count) this.coats = new Float32Array(count)
    const active = appStore.getSnapshot().activeWord
    if (!active || active.ayah !== this.fragment.ayah || !active.isRepeat) {
      this.sweep = null
      return this.dry(now)
    }
    this.driedFrom = null
    const startMs = active.startMs ?? 0
    if (this.sweep?.startMs !== startMs) {
      const holdUntilMs = highlightTimeline.rewind?.openingHoldMs(active.wordPosition, startMs)
      this.sweep = { startMs, window: highlightTimeline.window(startMs, active.durationMs / tarjiSignal.speed, holdUntilMs == null ? {} : { holdUntilMs, openShare: unseenShare(false) }) }
    }
    const { window } = this.sweep
    const said = window ? cubicBezierEase(mediaWashProgress(window, frame), ...INK_RELEASE) : 1
    for (let position = 1; position <= count; position++) {
      const { state, repeat } = wordInk(position, active, true, false)
      this.coats[position - 1] = !repeat ? 0
        : state !== InkState.Active || covers?.orangeTarget === position ? 1 : said
    }
    return 1
  }

  private dry(now: number): number {
    if (!this.coats.some((coat) => coat > 0)) return 0
    this.driedFrom ??= now
    const alpha = 1 - (now - this.driedFrom) / Math.max(1, getTuning().repeatFadeOutMs)
    if (alpha > 0) return alpha
    this.coats.fill(0)
    this.driedFrom = null
    return 0
  }

  /** Null [frame]: the verse is read through, and only its orange is still to go. */
  private lay(frame: Float32Array | null, tintAlpha: number) {
    const last = this.last
    // The theme can change while the verse is being read.
    this.glimmers = glintEnabled()
    let edge = -1
    for (let i = 0; i < this.spans.length; i++) {
      const was = last[i]
      let word: EnglishWordInk
      if (frame) word = EnglishInk.word(frame, i)
      else word = { ...last[i]!, ink: 1, fresh: 0 }
      last[i] = word
      if (word.ink <= 0) this.show(i, 'unread')
      else if (word.ink >= 1) this.show(i, 'read')
      else this.show(i, 'washing', edgeGradient(word.ink, word.feather, getTuning().upcomingAlpha))
      this.tint(i, word, tintAlpha)
      if (this.still) continue
      if (word.ink > 0 && word.ink < 1) edge = i
      this.press(i, word, was, tintAlpha)
    }
    if (edge < 0 || edge === this.warmed) return
    this.warmed = edge
    inkStage.warm(this.spans.slice(edge + 1, edge + 1 + WARM_AHEAD).map((_, k) => this.inkAt(edge + 1 + k)))
  }

  private inkAt(i: number): InkWord {
    const known = this.inks[i]
    if (known) return known
    const glyph = this.spans[i]!
    const { surahId, ayah } = this.fragment
    inkStage.prepare()
    // No verse to look a rewind up by: the plan has already washed its words back.
    return this.inks[i] = new InkWord({
      shell: glyph, glyph, rtl: false, verse: '', position: 0, placement: (surahId * 1000 + ayah) * 1000 + i,
    }, newWordClock())
  }

  /** Gives the GPU a word the edge has entered, for as long as its ink is wet. */
  private press(i: number, word: EnglishWordInk, was: EnglishWordInk | undefined, tintAlpha: number) {
    const washing = word.ink > 0 && word.ink < 1
    const back = was != null && word.ink < was.ink
    let ink = this.inks[i]
    if (!ink?.clock.drawn && (!washing || back)) {
      // Not taken up in time: read to its end on the page.
      if (ink && ink.clock.state === InkState.Active && !washing) this.settle(ink, word.ink > 0 ? InkState.Recited : InkState.Upcoming)
      return
    }
    ink ??= this.inkAt(i)
    const { clock } = ink
    const orange = word.tint > 0 && tintAlpha > 0
    // The leaf's paper keeps its own orange (Android `addEnglishPaperInk`), and so does part of a word.
    if (orange && (!this.glimmers || word.tintFrom > 0 || word.tintTo < 1)) {
      inkStage.drop(ink)
      this.settle(ink, InkState.Plain)
      return
    }
    clock.wash = clock.letters = word.ink
    clock.feather = word.feather
    clock.repeat = clock.glintRepeat = orange
    clock.coat = clock.coatLetters = word.tint
    clock.coatFeather = word.tintFeather
    clock.orange = orange ? tintAlpha : 0
    clock.glint = this.glimmers ? word.fresh : 0
    if (washing && !back) this.said[i] = this.saying?.word
    const said = this.said[i]
    said?.hear(said === this.saying?.word)
    clock.level = said?.level ?? 1
    clock.heat = said?.heat ?? 0
    this.settle(ink, word.ink <= 0 ? InkState.Upcoming : back ? clock.state : washing ? InkState.Active : InkState.Recited)
  }

  private settle(ink: InkWord, state: InkState) {
    if (ink.clock.state === state) return
    ink.clock.state = state
    ink.turn()
  }

  private show(i: number, laid: Laid, mask = 'none') {
    const el = this.spans[i]!
    const was = this.shown[i]
    if (was !== laid) {
      this.shown[i] = laid
      // Only a word still at rest rises or recedes softly; the edge itself is never eased.
      if (laid === 'washing' || was === 'washing') el.style.transition = 'none'
      else el.style.removeProperty('transition')
      if (laid === 'unread') el.style.opacity = String(getTuning().upcomingAlpha)
      else if (laid === 'washing') el.style.opacity = '1'
      else el.style.removeProperty('opacity')
    }
    applyMask(el, mask)
  }

  private tint(i: number, word: EnglishWordInk, alpha: number) {
    const el = this.spans[i]!
    const orange = word.tint > 0 && alpha > 0
    if (this.still) {
      // A page in the air is a picture, which knows a text's colour but not a paint laid in it.
      if (orange && word.tint >= 0.5) el.style.color = 'var(--repeat)'
      return
    }
    const fresh = this.glimmers && word.fresh > 0 && word.ink > 0
    if (!orange && !fresh) {
      if (!this.tinted[i]) return
      this.tinted[i] = false
      el.classList.remove('mushaf-english-word--tint')
      el.style.removeProperty('background-image')
      this.images[i] = ''
      return
    }
    const layers: string[] = []
    if (orange) layers.push(edgeGradient(word.tint, word.tintFeather, 0, strength('var(--repeat)', alpha), word.tintFrom, word.tintTo))
    if (fresh) layers.push(edgeGradient(word.ink, word.feather, 0, strength('var(--glint, transparent)', 0.88 * word.fresh)))
    layers.push('linear-gradient(var(--leaf-ink), var(--leaf-ink))')
    if (!this.tinted[i]) {
      this.tinted[i] = true
      el.classList.add('mushaf-english-word--tint')
    }
    const image = layers.join(', ')
    if (this.images[i] !== image) el.style.backgroundImage = this.images[i] = image
  }
}

const strength = (colour: string, alpha: number) =>
  alpha >= 1 ? colour : `color-mix(in srgb, ${colour} ${(Math.round(alpha * 64) / 64 * 100).toFixed(1)}%, transparent)`

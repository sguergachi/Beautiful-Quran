/**
 * Draws the words the voice is at in Android's own inks: wet paper ink on
 * Paper, light on the themes that glow. A word is drawn here from the moment
 * the voice nears it until its ink has dried; before and after, and wherever
 * the GPU cannot, the page's own glyph and its wash stand (docs/WEB.md).
 */
import { tarjiSignal } from '../../playback/tarjiSignal'
import {
  INK_LOOK, inkGlowAlpha, LightInkPass, PaperInkDeposits, paperFibreOffset, paperInkWeight, type PaperDeposit,
} from '../../shared/WordInk'
import { INK_RELEASE } from '../../ui/motion/easing'
import { getTuning, HELD_LETTER_FEATHER, InkState } from '../../ui/reader/InkEngine'
import { cubicBezierEase, INK_PROFILE_STOPS, inkWashAlpha } from '../../ui/theme/Fade'
import { glintEnabled } from '../inkWash'
import { rewindCoversOn } from '../rewindWash'
import { cornerOf, pageOrigin, place, type PageOrigin, type Placed } from './inkCapture'
import { cssColor, litColor, REPEAT_LIGHT, restLight, veilTint } from './inkColor'
import type { Light, LightPicture, PaperPicture, Rgb, Wash } from './inkGl'
import { InkPictures, type Inked, type InkKind } from './inkPictures'
import { forgetLead, type WordClock } from './wordClock'

/** Past this much of its wash, a word that began in the plain ink finishes there. */
const LATCH = 0.12
/** Read ink going back to unread (Android `InkEngine.INK_DEPARTURE_MS`). */
const DEPARTURE_MS = 850
/** Reach of the word's wash past its box, in ems: `.ink-paper-cover`, and an English word's own padding. */
const BLEED_RTL = 0.28
const BLEED_LTR = 0.2

export interface InkWordParts {
  /** Holds the word's glyph and its cover, and nothing else; the glyph itself in a leaf's prose. */
  shell: HTMLElement
  glyph: HTMLElement
  rtl: boolean
  verse: string
  position: number
  /** Which patch of the paper the word bleeds into: the same each time it is read. */
  placement: number
}

/** Wet while the voice lays it; then dry over the glimmer's own time. */
class Drying {
  private wet = 0
  private from = 0
  private since: number | null = null
  at(laying: boolean, now: number): number {
    if (laying) {
      this.since = null
      return this.wet = 1
    }
    if (this.wet <= 0) return 0
    if (this.since == null) {
      this.since = now
      this.from = this.wet
    }
    const t = (now - this.since) / Math.max(1, getTuning().glintFadeMs)
    return this.wet = t >= 1 ? 0 : this.from * (1 - cubicBezierEase(t, ...INK_RELEASE))
  }
  clear(): void {
    this.wet = 0
    this.since = null
  }
}

interface Colors {
  theme: string
  paper: Rgb
  ink: Rgb
  inkCss: string
  repeat: Rgb
  glint: Rgb
}

export class InkWord {
  latched = false
  placed: Placed | null = null
  origin: PageOrigin | null = null
  /** The box the word was placed in: any other, and it is placed again. */
  boxWidth = 0
  canvas: HTMLCanvasElement | null = null
  context: CanvasRenderingContext2D | null = null
  /** What the canvas shows, so a word at rest is not drawn again. */
  shown: (number | string)[] = []
  picture: Inked | null = null
  passes: LightInkPass[] = []
  colors: Colors | null = null
  readonly wet = new Drying()
  readonly underWet = new Drying()
  private readonly deposits: PaperInkDeposits
  private departedAt = -Infinity

  constructor(readonly parts: InkWordParts, readonly clock: WordClock) {
    this.deposits = new PaperInkDeposits(clock.state === InkState.Upcoming, isRead(clock.state))
  }

  /** The reader has given the word a new state. */
  turn(): void {
    const { state, repeat } = this.clock
    const upcoming = state === InkState.Upcoming
    this.deposits.transition(upcoming, isRead(state))
    if (upcoming) this.departedAt = performance.now()
    if (state === InkState.Active) {
      this.latched = false
      // The page may have been set again since the word was made ready.
      if (!this.clock.drawn) this.misplace()
    } else forgetLead(this.clock)
    if (state === InkState.Active || repeat) inkStage.wake(this)
  }

  /** Forgets where the word is: its text, its size or the screen has changed. */
  misplace(): void {
    this.placed = null
    this.picture = null
    this.shown = []
  }

  /** What lies on the word, and how much of it has gone back into the paper. */
  deposit(now: number, playing: boolean, orangeHeld: boolean): { deposit: PaperDeposit; evaporation: number; leaving: boolean } {
    const { clock } = this
    const upcoming = clock.state === InkState.Upcoming
    const active = clock.state === InkState.Active
    if (upcoming && clock.joined <= 0) this.wet.clear()
    const wet = this.wet.at(playing && (active || (upcoming && clock.joined > 0)), now)
    const underWet = this.underWet.at(playing && active && !clock.repeat, now)
    const t = Math.min(1, (now - this.departedAt) / DEPARTURE_MS)
    // English is dimmed whole by its own word box, which fades for itself.
    const remaining = !upcoming ? 1 : this.parts.rtl ? 1 - cubicBezierEase(t, 0.4, 0, 0.2, 1) : 0
    const deposit = this.deposits.sample(
      upcoming, !upcoming && (clock.repeat || clock.orange > 0), orangeHeld,
      clock.letters, wet, clock.coatLetters, clock.orange, underWet,
      this.parts.rtl ? clock.ahead : -1, clock.joined > 0 ? clock.joinedLetters : null, upcoming ? wet : 0, remaining,
    ) as PaperDeposit
    const leaving = this.deposits.isEvaporating(remaining)
    return { deposit, evaporation: leaving ? 1 - remaining : 0, leaving }
  }
}

const whenIdle = (run: () => void) =>
  typeof requestIdleCallback === 'function' ? requestIdleCallback(run, { timeout: 200 }) : setTimeout(run, 16)

const isRead = (state: InkState) => state === InkState.Active || state === InkState.Recited

class InkStage {
  private readonly live = new Set<InkWord>()
  private readonly ahead: InkWord[] = []
  private readonly pictures = new InkPictures(() => {
    for (const word of this.live) this.release(word)
  })
  private raf = 0
  private warming = false
  private listening = false
  private prepared: InkKind | null = null

  /** Draws [word] from the next frame, for as long as it has ink to show. */
  wake(word: InkWord): void {
    this.live.add(word)
    if (!this.listening) {
      this.listening = true
      window.addEventListener('resize', () => this.live.forEach((live) => live.misplace()))
    }
    if (!this.raf) this.raf = requestAnimationFrame(this.tick)
  }

  /** Builds [words]' ink before the voice gets to them. */
  warm(words: readonly InkWord[]): void {
    this.ahead.splice(0, this.ahead.length, ...words)
    this.warmNext()
  }

  /** Gets the GPU going, so that the first word read is already its. */
  prepare(): void {
    const kind = this.kind()
    if (this.prepared === kind) return
    this.prepared = kind
    whenIdle(() => this.pictures.prepare(kind))
  }

  drop(word: InkWord): void {
    this.live.delete(word)
    this.release(word)
  }

  private warmNext(): void {
    if (this.warming || this.ahead.length === 0) return
    this.warming = true
    whenIdle(() => {
      this.warming = false
      const word = this.ahead.shift()
      const kind = this.kind()
      if (word && this.pictures.ready(kind)) this.pictureOf(word, kind, performance.now())
      this.warmNext()
    })
  }

  /** Whether the lit words are the GPU's to draw, and so in Light Ink rather than the page's plain glimmer. */
  get glows(): boolean {
    return this.kind() === 'light' && this.pictures.ready('light')
  }

  private kind(): InkKind {
    return glintEnabled() ? 'light' : 'paper'
  }

  private readonly tick = (now: number) => {
    this.raf = 0
    const kind = this.kind()
    const ready = this.pictures.ready(kind)
    for (const word of this.live) {
      if (kind === 'paper' ? this.paper(word, now, ready) : this.light(word, now, ready)) continue
      this.live.delete(word)
      word.latched = false
      this.release(word)
    }
    if (this.live.size > 0) this.raf ||= requestAnimationFrame(this.tick)
  }

  /** Gives the word back to the page. */
  private release(word: InkWord): void {
    word.canvas?.remove()
    word.canvas = word.context = null
    word.shown = []
    if (!word.clock.drawn) return
    word.clock.drawn = false
    word.parts.shell.removeAttribute('data-inked')
  }

  private pictureOf(word: InkWord, kind: InkKind, now: number): Inked | null {
    const { glyph, shell, rtl } = word.parts
    const theme = document.documentElement.getAttribute('data-theme') ?? ''
    if (word.colors?.theme !== theme) word.colors = colorsOf(word.parts, theme)
    if (!glyph.isConnected) return null
    if (word.placed && (glyph.offsetWidth !== word.boxWidth || word.placed.dpr !== (window.devicePixelRatio || 1))) word.misplace()
    if (!word.placed) {
      word.origin ??= pageOrigin(shell)
      word.placed = place(glyph, shell, word.origin, rtl)
      word.boxWidth = glyph.offsetWidth
      if (!word.placed) return null
    }
    const picture = this.pictures.of(kind, word.placed, word.colors.inkCss, now)
    if (picture && picture !== word.picture) {
      word.picture = picture
      word.passes = []
      word.shown = []
    }
    return picture
  }

  /** The word's picture if it is to be drawn; null leaves it to the page. */
  private take(word: InkWord, kind: InkKind, ready: boolean, progress: number, now: number): Inked | null {
    const picture = ready && !word.latched ? this.pictureOf(word, kind, now) : null
    if (picture) return picture
    if (progress > LATCH) word.latched = true
    this.release(word)
    return null
  }

  private paper(word: InkWord, now: number, ready: boolean): boolean {
    const { clock, parts } = word
    const { shade, over, inked, feather, orangeHeld } = rewindOf(word)
    const paused = tarjiSignal.sourceKey !== '' && !tarjiSignal.isPlaying
    const { deposit, evaporation, leaving } = word.deposit(now, !paused, orangeHeld)
    const live = leaving || clock.state === InkState.Active ||
      (!clock.repeat && deposit.progress > 0 && deposit.progress < 1) ||
      deposit.wet > 0 || deposit.repeatTint > 0 || (parts.rtl && clock.state === InkState.Upcoming && clock.ahead > -1)
    // Washed back whole, it is the page's own unread word.
    if (!live || (over && inked <= 0)) return false
    // A word goes back into the paper only from ink that was drawn: a seek can send a whole verse.
    if (leaving && !clock.drawn) return false
    const taken = this.take(word, 'paper', ready, deposit.progress, now)
    if (!taken) return true
    const { padX, padY } = taken
    const picture = taken.picture as PaperPicture
    const { placed, colors } = word
    const underUnread = over ? 0 : 1 - shade
    const { upcomingAlpha } = getTuning()
    const washed = over && inked < 1 ? inked : 1
    const key = [
      deposit.progress, deposit.wet, deposit.repeatPass, deposit.repeatTint, deposit.underProgress, deposit.underWet,
      underUnread, evaporation, washed, colors!.theme,
    ]
    if (same(word.shown, key)) return true
    this.pictures.gl!.drawPaper(picture, {
      ...deposit, underWet: underUnread > 0 ? 0 : deposit.underWet, underUnread, evaporation,
      unreadAlpha: upcomingAlpha, leadEntry: parts.rtl ? 0 : 1,
      weight: paperInkWeight(placed!.fontPx, placed!.dpr),
      dryInk: colors!.ink, repeatColor: colors!.repeat,
      origin: [(placed!.left - padX) / picture.unit, (placed!.top - padY) / picture.unit],
      fibreOffset: paperFibreOffset(parts.placement),
    })
    this.show(word, taken, key)
    if (washed < 1) washBack(word, taken, washed, upcomingAlpha, feather)
    return true
  }

  private light(word: InkWord, now: number, ready: boolean): boolean {
    const { clock, parts } = word
    const { shade, over, inked, feather: rewindFeather, orangeHeld } = rewindOf(word)
    const upcoming = clock.state === InkState.Upcoming
    const live = clock.state === InkState.Active || (upcoming && (clock.joined > 0 || (clock.drawn && clock.glint > 0))) ||
      (!upcoming && (clock.orange > 0 || clock.glint > 0 || clock.wash < 1))
    // Washed back whole, its light went with it: kept until the page's own glow, which did not, is out.
    if (!live || (over && inked <= 0 && clock.glint <= 0)) return false
    const progress = upcoming ? clock.joined : clock.repeat ? clock.coat : clock.wash
    const taken = this.take(word, 'light', ready, progress, now)
    if (!taken) return true
    const picture = taken.picture as LightPicture
    const { placed, colors } = word

    // The letters: washed in, or washed back by a rewind, or lit from unread by a new coat.
    let read = upcoming ? clock.joined : clock.repeat ? 1 : clock.wash
    let readFeather = upcoming ? clock.joinedFeather : clock.feather
    if (inked < read) [read, readFeather] = [inked, rewindFeather]
    const under = clock.repeat ? (over ? 1 : shade) : 0
    const beneath = orangeHeld ? 1 : clock.coat
    const [coat, coatFeather] = over && shade < beneath ? [shade, rewindFeather] : [beneath, clock.coatFeather]
    const wash = shade < clock.wash ? [shade, rewindFeather] : [clock.wash, clock.feather]

    const lights: [flame: boolean, progress: number, feather: number, layer: number, level: number, heat: number, glow: number][] = []
    if (upcoming) lights.push([false, clock.joined, clock.joinedFeather, 1, 1, 0, 1])
    else {
      if (clock.orange > 0) lights.push([true, coat, coatFeather, clock.orange, 1, 0, INK_LOOK.ember])
      if (clock.glint > 0) {
        const [at, edge] = clock.glintRepeat ? [coat, coatFeather] : wash
        lights.push([clock.glintRepeat, at!, edge!, clock.glint, clock.level, clock.heat, 1])
      }
    }
    const key = [read, readFeather, clock.held, under, colors!.theme, ...lights.flat().map(Number)]
    if (same(word.shown, key)) return true

    const box = washBox(word, taken)
    const lit: Light[] = []
    lights.forEach(([flame, at, feather, layer, level, heat, glow], i) => {
      const pass = word.passes[i] ??= new LightInkPass(picture.shape)
      const color = flame && level === 1 && heat === 0 ? REPEAT_LIGHT : litColor(colors!.glint, flame, level, heat)
      const strength = (resting: number) => glow * inkGlowAlpha(resting, level, restLight(flame), Number.MAX_VALUE)
      const edge = box.wash(at, feather)
      if (!pass.lay(
        flame, layer, INK_LOOK.glintGlowRadius, strength(INK_LOOK.glintBloomAlpha), strength(INK_LOOK.glintGlowAlpha),
        strength(INK_LOOK.glintVeilAlpha), veilTint(color, flame), parts.rtl, edge.start, edge.edge, edge.head, at,
      )) return
      lit.push({
        flame, tint: flame ? 1 : INK_LOOK.glintTintAlpha, under, color, wash: edge, layer,
        glow: pass.glow, inkLayer: pass.inkLayer, airLayer: pass.airLayer, frontShift: pass.frontShift,
      })
    })
    this.pictures.gl!.drawLight(picture, {
      page: colors!.paper, letters: colors!.ink, rest: getTuning().upcomingAlpha, rtl: parts.rtl,
      read: read < 1 ? box.wash(read, readFeather) : null,
      opened: clock.held > 0 && read < 1 ? box.wash(clock.held, HELD_LETTER_FEATHER) : null,
      lights: lit, density: placed!.dpr,
    })
    this.show(word, taken, key)
    return true
  }

  /** Puts what the GPU has just drawn on the page, where the word's own glyph stands. */
  private show(word: InkWord, { picture: { width, height }, padX, padY }: Inked, key: (number | string)[]): void {
    const { shell, glyph } = word.parts
    let { canvas, context } = word
    if (!canvas || !context) {
      canvas = word.canvas = document.createElement('canvas')
      canvas.className = 'word-ink-canvas'
      canvas.setAttribute('aria-hidden', 'true')
      context = word.context = canvas.getContext('2d')!
      // A leaf's lines cut off what leaves them, so its ink lies over them all.
      ;(glyph.closest('.mushaf-block') ?? shell).append(canvas)
      word.shown = []
    }
    if (word.shown.length === 0) {
      const { left, top, dpr, shellX, shellY } = word.placed!
      canvas.width = width
      canvas.height = height
      const corner = canvas.parentElement === shell ? { x: shellX, y: shellY } : cornerOf(canvas.parentElement!, word.origin!, dpr)
      canvas.style.width = `${width / dpr}px`
      canvas.style.height = `${height / dpr}px`
      canvas.style.left = `${(left - padX - corner.x) / dpr}px`
      canvas.style.top = `${(top - padY - corner.y) / dpr}px`
    }
    context.globalCompositeOperation = 'copy'
    context.drawImage(this.pictures.gl!.canvas, 0, 0, width, height, 0, 0, width, height)
    word.shown = key
    if (word.clock.drawn) return
    word.clock.drawn = true
    shell.setAttribute('data-inked', '')
  }
}

/** The rewind's hold on the word (Android `InkMotion.rewindInk` and what goes with it). */
function rewindOf({ clock, parts }: InkWord) {
  const waits = clock.state === InkState.Upcoming || clock.state === InkState.Plain
  const covers = waits ? null : rewindCoversOn(parts.verse)
  const shade = covers?.at(parts.position) ?? 1
  const over = !clock.repeat || covers?.running === true
  return {
    shade, over,
    /** How much of the word shows read ink. */
    inked: over ? shade : Math.max(shade, clock.orange > 0 ? clock.coat : 0),
    feather: over ? getTuning().rewindFeather : clock.coatFeather,
    orangeHeld: clock.repeat && covers?.orangeTarget === parts.position,
  }
}

/** The box a word's wash crosses, in its picture's px. */
function washBox({ parts, placed }: InkWord, { padX }: Inked) {
  const bleed = (parts.rtl ? BLEED_RTL : BLEED_LTR) * placed!.fontPx * placed!.stretch
  const width = placed!.width + bleed * 2
  return {
    left: padX - bleed, width,
    wash(progress: number, feather: number): Wash {
      const p = Math.min(1, Math.max(0, progress))
      const edge = Math.max(1, width * feather)
      return { edge, head: p * (width + edge), start: padX + (parts.rtl ? placed!.width + bleed : -bleed) }
    },
  }
}

/** A rewind passing over wet ink: the same soft edge as the page's own wash, back to unread. */
function washBack(word: InkWord, taken: Inked, progress: number, rest: number, feather: number): void {
  const context = word.context!
  const { left, width } = washBox(word, taken)
  const cover = context.createLinearGradient(left, 0, left + width, 0)
  for (let i = 0; i < INK_PROFILE_STOPS; i++) {
    const at = i / (INK_PROFILE_STOPS - 1)
    cover.addColorStop(at, `rgba(0,0,0,${inkWashAlpha(at, progress, rest, word.parts.rtl, feather).toFixed(4)})`)
  }
  context.globalCompositeOperation = 'destination-in'
  context.fillStyle = cover
  context.fillRect(0, 0, taken.picture.width, taken.picture.height)
}

function colorsOf({ shell, rtl }: InkWordParts, theme: string): Colors {
  const style = getComputedStyle(shell)
  const color = (name: string) => cssColor(style.getPropertyValue(name).trim() || '#000')
  // A leaf of prose is printed in a lighter ink, which the shaders are to have as it looks.
  const ink = cssColor(rtl ? style.getPropertyValue('--ink').trim() : style.color, style.getPropertyValue('--paper').trim() || '#000')
  const inkCss = `rgb(${ink.map((v) => Math.round(v * 255)).join(' ')})`
  return { theme, inkCss, ink, paper: color('--paper'), repeat: color('--repeat'), glint: color('--glint') }
}

const same = (a: readonly unknown[], b: readonly unknown[]) => a.length === b.length && a.every((v, i) => v === b[i])

export const inkStage = new InkStage()

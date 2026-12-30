/**
 * One word's glyphs, drawn off the page exactly where the page has them, and
 * where its picture then lies. The ink is only invisible as it takes a word
 * over from the page, and hands it back, if the two are the same pixels.
 */
import { LIGHT_INK_ROOM, PAPER_INK_SHAPE, letterOffsets } from '../../shared/WordInk'
import type { LightJob, PaperJob } from './inkFields.worker'

/** A word as the page has it. All lengths are device px. */
export interface Placed {
  /** The word drawn: the same key is the same picture. */
  key: string
  text: string
  /** As a canvas asks for it, at the size it is painted. */
  font: string
  letterSpacing: string
  rtl: boolean
  dpr: number
  /** The glyphs' own size, and how much a widened line stretches them. */
  fontPx: number
  stretch: number
  /** The word's box: its whole-pixel corner on the page, and how far past it the box really starts. */
  left: number
  top: number
  phase: number
  width: number
  height: number
  /** The corner its shell is painted from. */
  shellX: number
  shellY: number
  /** From [top] to the baseline, on a whole pixel as the page's is. */
  baseline: number
  /** Where each letter's middle is, from the box's left. */
  centers: Float32Array
}

/** Phases closer than this share a picture. */
const PHASES = 64

let scratch: CanvasRenderingContext2D | null = null
function drawing(width: number, height: number): CanvasRenderingContext2D {
  // Read back at once: kept off the GPU, whose copy would have to be waited for.
  scratch ??= document.createElement('canvas').getContext('2d', { willReadFrequently: true })!
  const { canvas } = scratch
  if (canvas.width < width) canvas.width = width
  if (canvas.height < height) canvas.height = height
  scratch.setTransform(1, 0, 0, 1, 0, 0)
  scratch.clearRect(0, 0, width, height)
  return scratch
}

function write(context: CanvasRenderingContext2D, word: Pick<Placed, 'font' | 'letterSpacing' | 'rtl'>) {
  if (context.font !== word.font) context.font = word.font
  if ('letterSpacing' in context) context.letterSpacing = word.letterSpacing
  context.direction = word.rtl ? 'rtl' : 'ltr'
  context.textAlign = 'left'
  context.textBaseline = 'alphabetic'
}

/**
 * What a word's place is counted from. The browser paints a contained, moved
 * or scrolled box from a whole pixel, and what is in it from there.
 */
export interface PageOrigin {
  frame: Element
  scrolls: boolean
  /** A leaf's loose line, which is set a little wide: another such box within [frame]. */
  widened: Element | null
  stretch: number
}
export function pageOrigin(shell: Element): PageOrigin {
  let widened: Element | null = null
  let stretch = 1
  for (let el = shell.parentElement; el; el = el.parentElement) {
    const { transform, contain, willChange, overflowY } = getComputedStyle(el)
    const scrolls = overflowY === 'auto' || overflowY === 'scroll'
    if (!scrolls && transform === 'none' && willChange !== 'transform' && !/layout|paint|strict|content/.test(contain)) continue
    const scale = transform === 'none' ? 1 : new DOMMatrix(transform).a
    if (widened || Math.abs(scale - 1) < 1e-4) return { frame: el, scrolls, widened, stretch }
    widened = el
    stretch = scale
  }
  return { frame: document.documentElement, scrolls: false, widened, stretch }
}
/** Where on the screen what is in [origin] is counted from, scrolled as it is: CSS px. */
function startOf({ frame, scrolls }: PageOrigin): { x: number; y: number } {
  const { left, top } = frame.getBoundingClientRect()
  return scrolls ? { x: left - frame.scrollLeft, y: top - frame.scrollTop } : { x: left, y: top }
}
/** The corner of [host] from there, in device px. */
export function cornerOf(host: Element, origin: PageOrigin, dpr: number): { x: number; y: number } {
  const from = startOf(origin)
  const { left, top } = host.getBoundingClientRect()
  return { x: (left - from.x) * dpr, y: (top - from.y) * dpr }
}

const baselines = new Map<string, number>()
/** From the top of [glyph] to its baseline, CSS px. */
function baselineOf(glyph: HTMLElement, font: string, lineHeight: string): number {
  const key = `${font}|${lineHeight}|${glyph.offsetHeight}`
  let baseline = baselines.get(key)
  if (baseline === undefined) {
    const mark = document.createElement('i')
    mark.style.cssText = 'display:inline-block;width:0;height:0'
    glyph.append(mark)
    baseline = mark.getBoundingClientRect().bottom - glyph.getBoundingClientRect().top
    mark.remove()
    if (baselines.size > 64) baselines.clear()
    baselines.set(key, baseline)
  }
  return baseline
}

/**
 * Where [glyph], which holds one word and nothing else, stands on the page in
 * its [shell]; or, as its own shell, in a line of prose.
 * Null where it cannot be drawn alike: its font still loading, or set over two
 * lines, or in letterforms a canvas has no way to ask for.
 */
export function place(glyph: HTMLElement, shell: HTMLElement, origin: PageOrigin, rtl: boolean): Placed | null {
  const node = glyph.childNodes.length === 1 ? glyph.firstChild : null
  const text = node?.nodeType === Node.TEXT_NODE ? node.nodeValue! : ''
  if (!text.trim()) return null
  const style = getComputedStyle(glyph)
  const font = `${style.fontStyle} ${style.fontWeight} ${style.fontSize} ${style.fontFamily}`
  // The face the word is set in; those after it stand in for it and may never load.
  if (!document.fonts.check(font.split(',')[0]!, text)) return null
  // Junicode's flagged 1 is asked for in CSS (--features-prose), which a canvas has no part in.
  if (!rtl && text.includes('1')) return null
  const range = document.createRange()
  range.selectNodeContents(glyph)
  const lines = range.getClientRects()
  const ink = range.getBoundingClientRect()
  const size = parseFloat(style.fontSize)
  if (ink.width <= 0 || lines[lines.length - 1]!.top - lines[0]!.top > size / 2) return null
  const dpr = window.devicePixelRatio || 1
  // At the size it is painted: a face enlarged from the CSS size spaces its letters otherwise.
  const painted = {
    font: `${style.fontStyle} ${style.fontWeight} ${size * dpr}px ${style.fontFamily}`,
    letterSpacing: `${(parseFloat(style.letterSpacing) || 0) * dpr}px`,
    rtl,
  }
  const context = drawing(1, 1)
  write(context, painted)
  const box = glyph.getBoundingClientRect()
  const { stretch } = origin
  if (Math.abs((context.measureText(text).width / dpr) * stretch - ink.width) > 0.75) return null

  const from = startOf(origin)
  // Words of prose have no box to be painted from but the page's.
  const outer = shell === glyph ? new DOMRect(from.x, from.y) : shell.getBoundingClientRect()
  let shellX = Math.round((outer.left - from.x) * dpr)
  let shellY = Math.round((outer.top - from.y) * dpr)
  if (origin.widened) {
    const line = origin.widened.getBoundingClientRect()
    // The words stand whole pixels along the line as it was laid out, which is
    // then stretched where it stands. Within half a pixel of the page's own.
    shellX = (line.left - from.x) * dpr + Math.round(((outer.left - line.left) * dpr) / stretch) * stretch
  }
  const x = shellX + (ink.left - outer.left) * dpr
  let left = Math.floor(x)
  let phase = Math.round((x - left) * PHASES) / PHASES
  if (phase === 1) {
    left += 1
    phase = 0
  }
  const top = Math.floor((ink.top - from.y) * dpr)
  const baseline = Math.round(shellY + (box.top - outer.top + baselineOf(glyph, font, style.lineHeight)) * dpr) - top
  const offsets = letterOffsets(text, rtl)
  const centers = Float32Array.from(offsets, (at, k) => {
    range.setStart(node!, at)
    range.setEnd(node!, offsets[k + 1] ?? text.length)
    const letter = range.getBoundingClientRect()
    return ((letter.left + letter.right) / 2 - ink.left) * dpr + phase
  })
  return {
    key: `${text}|${painted.font}|${painted.letterSpacing}|${dpr}|${stretch.toFixed(4)}|${phase}|${baseline}`,
    text, ...painted, dpr, fontPx: size * dpr, stretch,
    left, top, phase, shellX, shellY, width: Math.ceil(ink.width * dpr + phase), height: Math.ceil(ink.height * dpr), baseline, centers,
  }
}

/** [word] in [color] at [scale] times the page's own pixels, its box [padX] and [padY] of them in. */
function draw(word: Placed, color: string, scale: number, padX: number, padY: number, width: number, height: number): ArrayBuffer {
  const context = drawing(width * scale, height * scale)
  write(context, word)
  context.fillStyle = color
  context.setTransform(scale * word.stretch, 0, 0, scale, (padX + word.phase) * scale, (padY + word.baseline) * scale)
  context.fillText(word.text, 0, 0)
  context.setTransform(1, 0, 0, 1, 0, 0)
  return context.getImageData(0, 0, width * scale, height * scale).data.buffer as ArrayBuffer
}

/** A word's drawings for the worker, and where the picture's corner lies from the word's box. */
export type Captured<Job> = { job: Omit<Job, 'id'>; padX: number; padY: number }

export function capturePaper(word: Placed, color: string): Captured<PaperJob> {
  const { scale } = PAPER_INK_SHAPE
  const padX = Math.ceil(word.fontPx * PAPER_INK_SHAPE.padX)
  const padY = Math.ceil(word.fontPx * PAPER_INK_SHAPE.padY)
  const width = word.width + padX * 2 + 1
  const height = word.height + padY * 2 + 1
  return {
    padX, padY,
    job: {
      kind: 'paper', width, height,
      mask: draw(word, color, scale, padX, padY, width, height),
      coverage: draw(word, color, 1, padX, padY, width, height),
      centers: word.centers.map((x) => (x + padX) * scale),
      baseline: (word.baseline + padY) * scale,
      rtl: word.rtl, fontPx: word.fontPx, letterCount: word.centers.length,
    },
  }
}

/** How far [word] inks past its box, on whichever side is worst. */
function overhang(word: Placed): number {
  const context = drawing(1, 1)
  write(context, word)
  const reach = context.measureText(word.text)
  const { stretch } = word
  return Math.max(
    0,
    reach.actualBoundingBoxLeft * stretch,
    reach.actualBoundingBoxRight * stretch - word.width,
    reach.actualBoundingBoxAscent - word.baseline,
    reach.actualBoundingBoxDescent + word.baseline - word.height,
  )
}

/** The word's plain coverage, for ink that neither wicks nor glows: the same pixels the others are built on. */
export function capturePlain(word: Placed, color: string) {
  // Room past the glyphs for the search hit's stroke, and whole pixels for the edge.
  const pad = Math.ceil(overhang(word) + word.fontPx * 0.03 + 2)
  const width = word.width + pad * 2 + 1
  const height = word.height + pad * 2 + 1
  return { padX: pad, padY: pad, width, height, mask: draw(word, color, 1, pad, pad, width, height) }
}

export function captureLight(word: Placed, color: string): Captured<LightJob> {
  const { dpr } = word
  const over = overhang(word)
  const pad = Math.ceil(Math.min(over + LIGHT_INK_ROOM.blurRoomDp * dpr, LIGHT_INK_ROOM.coarsePadDp * dpr))
  const width = word.width + pad * 2 + 1
  const height = word.height + pad * 2 + 1
  const outer = Math.ceil(LIGHT_INK_ROOM.coarsePadDp * dpr)
  return {
    padX: outer, padY: outer,
    job: { kind: 'light', width, height, finePad: pad, density: dpr, mask: draw(word, color, 1, pad, pad, width, height) },
  }
}

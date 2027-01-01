/** The words' ink as the GPU holds it: built off the thread, kept while it may be wanted again. */
import { PAPER_INK_SHAPE, type LightInkShape } from '../../shared/WordInk'
import { captureLight, capturePaper, capturePlain, type Placed } from './inkCapture'
import type { InkJob } from './inkFields.worker'
import { InkGl, type WordPicture } from './inkGl'

export type InkKind = 'paper' | 'light'
/** An ink, or the letters alone. */
export type PictureKind = InkKind | 'plain'

/** A picture, and where its corner lies from the word's box. */
export interface Inked {
  picture: WordPicture
  padX: number
  padY: number
  bytes: number
  used: number
}

type Job = InkJob extends infer J ? (J extends InkJob ? Omit<J, 'id'> : never) : never
type Built = Record<string, unknown> | null

/** As Android's two caches together: some thirty words on a phone's screen. */
const CACHE_BYTES = 48 * 1024 * 1024

export class InkPictures {
  gl: InkGl | null = null
  private opened = false
  /** Held while the browser may still say it has the GPU again. */
  private lost: HTMLCanvasElement | null = null
  private worker: Worker | null = null
  private serial = 0
  private readonly jobs = new Map<number, (built: Built) => void>()
  private readonly made = new Map<string, Inked>()
  private bytes = 0
  private readonly pending = new Set<string>()
  /** Words whose drawing held no ink. */
  private readonly empty = new Set<string>()
  private paperAsked = false

  constructor(private readonly onLost: () => void, private readonly onRestored: () => void) {}

  /** Whether [kind] of ink can be drawn at all here, now. */
  ready(kind: PictureKind): boolean {
    if (!this.opened) {
      this.opened = true
      if (typeof Worker !== 'undefined') this.gl = InkGl.open(() => this.lose())
    }
    if (kind === 'paper' && this.gl && !this.paperAsked) this.askPaper()
    return this.gl?.ready(kind) === true
  }

  /** Starts all that [kind]'s first word would otherwise wait for. */
  prepare(kind: InkKind): void {
    this.ready(kind)
    if (this.gl) this.worker ??= this.hire()
  }

  /** The browser took the GPU back. The words go on in plain ink until it gives it again. */
  private lose(): void {
    this.lost = this.gl?.canvas ?? null
    this.lost?.addEventListener('webglcontextrestored', () => {
      this.opened = false
      this.lost = null
      this.onRestored()
    }, { once: true })
    this.gl = null
    this.made.clear()
    this.bytes = 0
    this.pending.clear()
    this.paperAsked = false
    this.onLost()
  }

  /** [word]'s letters alone: quick enough to make where it is asked for. */
  plain(word: Placed, color: string, now: number): Inked | null {
    const { gl } = this
    if (!gl) return null
    // The browser weighs a glyph's edge by its colour, so each ink has its own.
    const key = `plain|${color}|${word.key}`
    let made = this.made.get(key)
    if (!made) {
      const { padX, padY, width, height, mask } = capturePlain(word, color)
      const picture: WordPicture = { kind: 'plain', width, height, mask: gl.texture(new Uint8Array(mask), width, height) }
      this.made.set(key, made = { picture, padX, padY, bytes: width * height * 4, used: now })
      this.bytes += made.bytes
      this.trim()
    }
    made.used = now
    return made
  }

  /** Whether [word]'s [kind] is made or being made. */
  has(kind: InkKind, word: Placed): boolean {
    const key = `${kind}|${word.key}`
    return this.made.has(key) || this.pending.has(key)
  }

  /** [word]'s ink, or null while it is made: asking starts it. */
  of(kind: InkKind, word: Placed, color: string, now: number): Inked | null {
    const key = `${kind}|${word.key}`
    const known = this.made.get(key)
    if (known) {
      known.used = now
      return known
    }
    const { gl } = this
    if (!gl || this.pending.has(key) || this.empty.has(key)) return null
    this.pending.add(key)
    const { job, padX, padY } = kind === 'paper' ? capturePaper(word, color) : captureLight(word, color)
    const drawings = 'coverage' in job ? [job.mask, job.coverage] : [job.mask]
    this.build(job, drawings, (built) => {
      if (this.gl !== gl) return
      this.pending.delete(key)
      if (!built) {
        if (this.empty.size > 256) this.empty.clear()
        this.empty.add(key)
        return
      }
      const { width, height } = job
      let picture: WordPicture
      let bytes: number
      if (job.kind === 'paper') {
        const { scale } = PAPER_INK_SHAPE
        picture = {
          kind: 'paper', width, height,
          field: gl.texture(built.field as Int32Array, width * scale, height * scale),
          normals: gl.texture(built.normals as Int32Array, width, height),
          letterDuration: built.letterDuration as number, unit: built.unit as number,
        }
        bytes = width * height * 4 * (scale * scale + 1)
      } else {
        const shape = built.shape as LightInkShape
        const inset = shape.coarsePad - shape.finePad
        picture = {
          kind: 'light', width: width + inset * 2, height: height + inset * 2, inset, shape,
          fine: gl.texture(built.fine as Int32Array, width, height),
          coarse: gl.texture(built.coarse as Int32Array, shape.coarseWidth, shape.coarseHeight),
        }
        bytes = (width * height + shape.coarseWidth * shape.coarseHeight) * 4
      }
      this.made.set(key, { picture, padX, padY, bytes, used: performance.now() })
      this.bytes += bytes
      this.trim()
    })
    return null
  }

  private trim(): void {
    if (this.bytes <= CACHE_BYTES) return
    // Drawn in the last moment: still on the page.
    const spared = performance.now() - 1000
    for (const [key, word] of [...this.made].sort((a, b) => a[1].used - b[1].used)) {
      if (this.bytes <= CACHE_BYTES || word.used > spared) return
      this.gl?.free(word.picture)
      this.made.delete(key)
      this.bytes -= word.bytes
    }
  }

  private askPaper(): void {
    this.paperAsked = true
    const { gl } = this
    this.build({ kind: 'tile' }, [], (built) => {
      if (built && this.gl === gl) gl?.paper(built.paper as Int8Array, PAPER_INK_SHAPE.tile)
    })
  }

  private build(job: Job, drawings: ArrayBuffer[], done: (built: Built) => void): void {
    this.worker ??= this.hire()
    const id = ++this.serial
    this.jobs.set(id, done)
    this.worker.postMessage({ ...job, id }, drawings)
  }

  private hire(): Worker {
    const worker = new Worker(new URL('./inkFields.worker.ts', import.meta.url), { type: 'module' })
    worker.onmessage = ({ data }: MessageEvent<{ id: number; built: Built }>) => {
      const done = this.jobs.get(data.id)
      this.jobs.delete(data.id)
      done?.(data.built)
    }
    worker.onerror = () => {
      const waiting = [...this.jobs.values()]
      this.jobs.clear()
      worker.terminate()
      this.worker = null
      for (const done of waiting) done(null)
    }
    return worker
  }
}

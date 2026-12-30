/** The basmalah's artwork drawn on the GPU: the page's SVG holds its place and is not seen. */
import { cubicBezierEase } from '../../ui/theme/Fade'
import { getTuning } from '../../ui/reader/InkEngine'
import { cornerOf, pageOrigin } from './inkCapture'
import { cssColor } from './inkColor'
import type { PlainPicture } from './inkGl'
import { inkStage } from './inkStage'

export interface ArtInk {
  /** How far the letters are washed in; 1 is all of them. */
  progress: number
  /** Unwashed letters' alpha. */
  rest: number
  feather: number
  /** Come to [rest] over the recess's time rather than at once. */
  ease: boolean
}

export class InkArt {
  private canvas: HTMLCanvasElement | null = null
  private made: { picture: PlainPicture; key: string } | null = null
  private wanted: ArtInk = { progress: 1, rest: 1, feather: 1, ease: false }
  private shown = 1
  private from = 1
  private since = 0
  private raf = 0
  private readonly size: ResizeObserver

  constructor(private readonly shell: HTMLElement, private readonly svg: SVGSVGElement) {
    this.size = new ResizeObserver(() => this.redraw())
    this.size.observe(shell)
  }

  paint(wanted: ArtInk): void {
    if (wanted.rest !== this.wanted.rest) {
      this.from = this.shown
      this.since = performance.now()
    }
    this.wanted = wanted
    this.draw()
  }

  readonly redraw = (): void => {
    this.free()
    this.draw()
  }

  dispose(): void {
    this.size.disconnect()
    this.release()
  }

  /** Gives the artwork back to the page. */
  readonly release = (): void => {
    cancelAnimationFrame(this.raf)
    this.raf = 0
    this.free()
    this.canvas?.remove()
    this.canvas = null
    this.shell.removeAttribute('data-inked')
  }

  private free(): void {
    if (this.made) inkStage.gl?.free(this.made.picture)
    this.made = null
  }

  private readonly draw = (): void => {
    cancelAnimationFrame(this.raf)
    this.raf = 0
    const ready = inkStage.plainReady()
    if (ready == null) return
    if (!ready) {
      this.raf = requestAnimationFrame(this.draw)
      return
    }
    const gl = inkStage.gl!
    const box = this.svg.getBoundingClientRect()
    if (box.width <= 0) return
    const dpr = window.devicePixelRatio || 1
    const color = getComputedStyle(this.svg).color
    // The browser snaps the artwork to whole pixels, edge by edge: so does its picture.
    const origin = pageOrigin(this.shell)
    const corner = cornerOf(this.svg, origin, dpr)
    const left = Math.round(corner.x), top = Math.round(corner.y)
    const run = Math.round(corner.x + box.width * dpr) - left
    const rise = Math.round(corner.y + box.height * dpr) - top
    const width = run + 2
    const height = rise + 2
    const key = `${width}x${height}|${color}`
    if (this.made?.key !== key) {
      this.free()
      const mask = document.createElement('canvas')
      mask.width = width
      mask.height = height
      const context = mask.getContext('2d', { willReadFrequently: true })!
      const view = this.svg.viewBox.baseVal
      // As the SVG fits itself to its box: whole, and centred.
      const scale = Math.min(run / view.width, rise / view.height)
      context.setTransform(scale, 0, 0, scale, (run - view.width * scale) / 2, (rise - view.height * scale) / 2)
      context.fillStyle = color
      for (const path of this.svg.querySelectorAll('path')) context.fill(new Path2D(path.getAttribute('d')!))
      const pixels = new Uint8Array(context.getImageData(0, 0, width, height).data.buffer)
      this.made = { key, picture: { kind: 'plain', width, height, mask: gl.texture(pixels, width, height) } }
    }
    const { progress, rest, feather, ease } = this.wanted
    const t = ease ? Math.min(1, (performance.now() - this.since) / Math.max(1, getTuning().recessMs)) : 1
    this.shown = t >= 1 ? rest : this.from + (rest - this.from) * cubicBezierEase(t, 0.4, 0, 0.2, 1)
    const edge = Math.max(1, run * feather)
    const ink = cssColor(color)
    gl.drawPlain(this.made.picture, {
      rest: this.shown, rtl: true, ink, repeat: ink, orange: 0, coat: null, flash: 0, stroke: 0,
      read: progress < 1 ? { edge, head: progress * (run + edge), start: run } : null,
    })
    let { canvas } = this
    if (!canvas) {
      canvas = this.canvas = document.createElement('canvas')
      canvas.className = 'word-ink-canvas'
      canvas.setAttribute('aria-hidden', 'true')
      this.shell.append(canvas)
    }
    if (canvas.width !== width || canvas.height !== height) {
      canvas.width = width
      canvas.height = height
    }
    const host = cornerOf(this.shell, origin, dpr)
    Object.assign(canvas.style, {
      width: `${width / dpr}px`, height: `${height / dpr}px`,
      left: `${(left - host.x) / dpr}px`, top: `${(top - host.y) / dpr}px`,
    })
    const context = canvas.getContext('2d')!
    context.globalCompositeOperation = 'copy'
    context.drawImage(gl.canvas, 0, 0, width, height, 0, 0, width, height)
    this.shell.setAttribute('data-inked', '')
    if (t < 1) this.raf = requestAnimationFrame(this.draw)
  }
}

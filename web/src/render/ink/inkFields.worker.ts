/** Builds words' ink textures off the page's thread, with Android's own Kotlin (`WordInk`). */
import * as shared from '@bq/shared'

export interface PaperJob {
  kind: 'paper'
  id: number
  /** The word drawn at twice the screen's pixels, and at them: RGBA, whose alpha is its coverage. */
  mask: ArrayBuffer
  coverage: ArrayBuffer
  width: number
  height: number
  centers: Float32Array
  baseline: number
  rtl: boolean
  fontPx: number
  letterCount: number
}
export interface LightJob {
  kind: 'light'
  id: number
  mask: ArrayBuffer
  width: number
  height: number
  finePad: number
  density: number
}
export interface TileJob {
  kind: 'tile'
  id: number
}
export type InkJob = PaperJob | LightJob | TileJob

/** The coverage of a drawing. */
function alpha(rgba: ArrayBuffer): Int8Array {
  const pixels = new Int8Array(rgba)
  const coverage = new Int8Array(pixels.length >> 2)
  for (let i = 0; i < coverage.length; i++) coverage[i] = pixels[i * 4 + 3]!
  return coverage
}

self.onmessage = ({ data: job }: MessageEvent<InkJob>) => {
  let built: Record<string, unknown> | null = null
  const moved: ArrayBuffer[] = []
  const move = (array: Int32Array | Int8Array) => moved.push(array.buffer as ArrayBuffer)
  try {
    if (job.kind === 'paper') {
      built = shared.paperInkTextures(
        alpha(job.mask), alpha(job.coverage), job.width, job.height,
        job.centers, job.baseline, job.rtl, job.fontPx, job.letterCount,
      )
      if (built) {
        move(built.field as Int32Array)
        move(built.normals as Int32Array)
      }
    } else if (job.kind === 'light') {
      const mask = alpha(job.mask)
      built = shared.lightInkTextures(mask, job.width, job.height, job.finePad, job.density)
      if (built) {
        // The letter's own coverage goes in the spare channel: the web draws the letter too.
        const fine = new Uint8Array((built.fine as Int32Array).buffer)
        for (let i = 0; i < mask.length; i++) fine[i * 4 + 3] = mask[i]!
        move(built.fine as Int32Array)
        move(built.coarse as Int32Array)
      }
    } else {
      const paper = shared.paperInkPaper()
      built = { paper }
      move(paper)
    }
  } catch {
    built = null
  }
  self.postMessage({ id: job.id, built }, { transfer: moved })
}

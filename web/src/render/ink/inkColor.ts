import { INK_LOOK, inkHeat, inkHotOrange, inkLetterLight } from '../../shared/WordInk'
import type { Rgb } from './inkGl'

/** Colour arithmetic as Android's Compose does it: mixing in Oklab, dimming in linear light. */

const toLinear = (v: number) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4)
const toSrgb = (v: number) => {
  const c = Math.min(1, Math.max(0, v))
  return c <= 0.0031308 ? c * 12.92 : 1.055 * c ** (1 / 2.4) - 0.055
}

export function oklabToSrgb([L, a, b]: ArrayLike<number> & Iterable<number>): Rgb {
  const l = (L! + 0.3963377774 * a! + 0.2158037573 * b!) ** 3
  const m = (L! - 0.1055613458 * a! - 0.0638541728 * b!) ** 3
  const s = (L! - 0.0894841775 * a! - 1.291485548 * b!) ** 3
  return [
    toSrgb(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
    toSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
    toSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s),
  ]
}

export function srgbToOklab([red, green, blue]: Rgb): [number, number, number] {
  const r = toLinear(red), g = toLinear(green), b = toLinear(blue)
  const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
  const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
  const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
  return [
    0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s,
    1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s,
    0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s,
  ]
}

export function mixOklab(from: Rgb, to: Rgb, share: number): Rgb {
  if (share <= 0) return from
  if (share >= 1) return to
  const a = srgbToOklab(from), b = srgbToOklab(to)
  return oklabToSrgb(a.map((v, i) => v + (b[i]! - v) * share))
}

const WHITE: Rgb = [1, 1, 1]
/** The eye's own scatter warms toward its edge (Android `GlintVeilWarm`, #FFC98A). */
const VEIL_WARM: Rgb = [1, 201 / 255, 138 / 255]

/** The repeat's orange as light burns it. */
export const REPEAT_LIGHT = oklabToSrgb(INK_LOOK.repeatOklab)

/** The letters' light at rest: white keeps headroom for the voice, a repeat burns full. */
export const restLight = (repeat: boolean): number => (repeat ? 1 : INK_LOOK.glintRestLight)

/** Past full a lamp only burns whiter; a repeat turns to its own flame's gold (Android `lightInkHotter`). */
const HOT_ORANGE: Rgb = [((inkHotOrange >> 16) & 255) / 255, ((inkHotOrange >> 8) & 255) / 255, (inkHotOrange & 255) / 255]

/** The theme's [gold], or a repeat's orange, as lit letters at the voice's [level] and [heat] (Android `litColor`). */
export function litColor(gold: Rgb, repeat: boolean, level: number, heat = 0): Rgb {
  const base = repeat ? REPEAT_LIGHT : mixOklab(WHITE, gold, INK_LOOK.warmth)
  const scale = inkLetterLight(level, restLight(repeat))
  const lit: Rgb = scale === 1 ? base : [
    toSrgb(toLinear(base[0]) * scale), toSrgb(toLinear(base[1]) * scale), toSrgb(toLinear(base[2]) * scale),
  ]
  return heat <= 0 ? lit : mixOklab(lit, repeat ? HOT_ORANGE : WHITE, inkHeat(heat, repeat))
}

/** The veil's colour over [lit]'s, channel by channel: terracotta warms no further. */
export function veilTint(lit: Rgb, repeat: boolean): Float32Array {
  const veil = mixOklab(lit, VEIL_WARM, repeat ? 0 : INK_LOOK.glintVeilWarmth * INK_LOOK.warmth)
  return Float32Array.from(veil, (v, i) => (lit[i]! <= 0.01 ? 1 : v / lit[i]!))
}

const parsed = new Map<string, Rgb>()
let pixel: CanvasRenderingContext2D | null = null

/** Any CSS colour as the bytes the screen would show, laid [on] another where it is not solid. */
export function cssColor(value: string, on = '#000'): Rgb {
  const key = `${value}|${on}`
  const known = parsed.get(key)
  if (known) return known
  if (!pixel) {
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = 1
    pixel = canvas.getContext('2d', { willReadFrequently: true })!
  }
  for (const layer of [on, value]) {
    pixel.fillStyle = '#000'
    pixel.fillStyle = layer
    pixel.fillRect(0, 0, 1, 1)
  }
  const [r, g, b] = pixel.getImageData(0, 0, 1, 1).data
  const rgb: Rgb = [r! / 255, g! / 255, b! / 255]
  if (parsed.size > 64) parsed.clear()
  parsed.set(key, rgb)
  return rgb
}

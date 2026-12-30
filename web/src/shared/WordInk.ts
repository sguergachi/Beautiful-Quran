/** Android's word inks (`ui/theme/paperink`, `ui/theme/lightink`), from Kotlin/JS: geometry, dials and per-frame numbers. */
import * as shared from '@bq/shared'

/** The shipped dials of both inks (`InkKnobs.kt`). */
export interface InkLook {
  repeatInkAlpha: number
  glintTintAlpha: number
  glintGlowAlpha: number
  glintGlowRadius: number
  glintBloomAlpha: number
  glintVeilAlpha: number
  glintVeilWarmth: number
  glintRestLight: number
  tarjiLightSmoothMs: number
  paperInkPooling: number
  paperInkReflection: number
  paperInkLeadFade: number
  paperInkFlowing: boolean
  paperInkFibreFringe: boolean
  warmth: number
  /** The repeat's orange as Oklab lightness, a and b. */
  repeatOklab: Float32Array
  definition: number
  fringe: number
  glass: number
  film: number
  filmDry: number
  ember: number
}

export const INK_LOOK = shared.inkLook() as InkLook

/** How a paper ink word is drawn before its field is built. */
export const PAPER_INK_SHAPE = shared.paperInkShape() as {
  scale: number
  /** Room round the word, as shares of its font size. */
  padX: number
  padY: number
  aa: number
  tile: number
}

/** The room a light ink word needs round its ink. */
export const LIGHT_INK_ROOM = shared.lightInkRoom() as { coarsePadDp: number; blurRoomDp: number }

/** Offsets of the letters a word's ink paces across. */
export const letterOffsets = (text: string, rtl: boolean): Int32Array => shared.inkLetterOffsets(text, rtl)

export const paperFibreOffset = (placement: number): Float32Array => shared.paperInkFibreOffset(placement)

/** How much a wet stroke gains, in device px. */
export const paperInkWeight = (fontPx: number, density: number): number =>
  shared.paperInkWeight(INK_LOOK.paperInkPooling, fontPx, density)

/** What lies on a word this frame (`PaperInkDeposit`). */
export interface PaperDeposit {
  progress: number
  wet: number
  repeatPass: number
  repeatTint: number
  retained: number
  underProgress: number
  underWet: number
}

/** A word's deposits, and the last one while it leaves (`PaperInkEvaporation`). */
export const PaperInkDeposits = shared.JsPaperInkDeposits
export type PaperInkDeposits = shared.JsPaperInkDeposits

export const LightInkPass = shared.JsLightInkPass
export type LightInkPass = shared.JsLightInkPass

/** Opaque to the web: what the worker's textures hand to [LightInkPass]. */
export type LightInkShape = {
  peaks: Float32Array
  finePad: number
  coarsePad: number
  cell: number
  coarseWidth: number
  coarseHeight: number
  rims: Float32Array[]
}

/** Brightness of a word's light for the smoothed pulse [glow] (-1..1); 1 is rest. */
export const inkLightLevel = (glow: number, brightness: number): number => shared.inkLightLevel(glow, brightness)
/** Linear-light scale of the letters at [level]. */
export const inkLetterLight = (level: number, rest: number): number => shared.inkLetterLight(level, rest)
/** Strength of one glow layer at [level]; [most] caps it. */
export const inkGlowAlpha = (resting: number, level: number, rest: number, most = 1): number =>
  shared.inkGlowAlpha(resting, level, rest, most)

/** How far the voice's [climb] takes a light toward white, or a repeat's toward [inkHotOrange]. */
export const inkHeat = (climb: number, repeat: boolean): number => shared.inkHeat(climb, repeat)
/** `0xRRGGBB` */
export const inkHotOrange: number = shared.inkHotOrange.get()

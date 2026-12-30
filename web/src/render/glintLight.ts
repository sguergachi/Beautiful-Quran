import { inkGlowAlpha, inkLetterLight } from '../shared/WordInk'

/** Android ui/theme/GlintColor.kt: pulse in linear light, never opacity strobing. */
export const GLINT_REST_LIGHT = 0.8858
export const glintLetterLight = (level: number): number => inkLetterLight(level, GLINT_REST_LIGHT)
export const glintGlowAlpha = (resting: number, level: number): number => inkGlowAlpha(resting, level, GLINT_REST_LIGHT)

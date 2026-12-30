import { inkGlowAlpha, inkLetterLight, inkLightLevel } from '../shared/WordInk'

/** Android ui/theme/GlintColor.kt: pulse in linear light, never opacity strobing. */
const clamp = (x: number, lo = 0, hi = 1) => Math.min(hi, Math.max(lo, x))
export const GLINT_REST_LIGHT = 0.8858
export const glintLightLevel = (glow: number, brightness = 1): number => inkLightLevel(glow, brightness)
export const glintLetterLight = (level: number): number => inkLetterLight(level, GLINT_REST_LIGHT)
export const glintGlowAlpha = (resting: number, level: number): number => inkGlowAlpha(resting, level, GLINT_REST_LIGHT)
export function glintLightLagMs(
  smoothMs: number,
  rateHz: number,
  speed = 1,
): number {
  if (smoothMs <= 0 || speed <= 0) return 0
  const omega = 2 * Math.PI * (rateHz > 0 ? rateHz : 6) * speed
  return (Math.atan((omega * smoothMs) / 1000) / omega) * 1000 * speed
}
export function glintResonance(pulse: number, gain: number): number {
  const raw = clamp(pulse, -1.5, 1.5)
  const swing = clamp((1.4142 * raw) / Math.sqrt(1 + raw * raw), -1, 1)
  return Math.min(1, clamp(gain) * 4) * swing
}

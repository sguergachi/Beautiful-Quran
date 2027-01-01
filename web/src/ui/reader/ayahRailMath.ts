/**
 * Pure geometry for the web ayah selector rail — Android's `AyahSelectorRail`.
 * Bars grow flush from the sheet edge at every width, with numbers hanging
 * inward. Focus falls off with distance from the selected ayah.
 */

/** Collapsed stack size: grows with surah length, sqrt-mapped like Android. */
export function symbolicAyahBarCount(ayahCount: number): number {
  return Math.min(18, Math.max(4, Math.round(Math.ceil(Math.sqrt(ayahCount)))))
}

/** Collapsed dash height (px) — matches Android 1.5.dp and paint constants. */
export const COLLAPSED_BAR_H_PX = 1.5

/**
 * Vertical span (px) of the collapsed dash stack.
 * Spacing is 72/count clamped 4–8 — same as Android / the paint path.
 */
export function collapsedStackSpanPx(ayahCount: number): number {
  const count = symbolicAyahBarCount(ayahCount)
  const spacing = Math.min(8, Math.max(4, 72 / count))
  return (count - 1) * (COLLAPSED_BAR_H_PX + spacing) + COLLAPSED_BAR_H_PX
}

/**
 * Collapsed hit-target height (px): the visual stack plus a 12px pad above and
 * below, with a 48px floor for touch. Keeps the hit zone on the vertical
 * center of the edge — not the full screen height.
 */
export function collapsedRailHitHeightPx(ayahCount: number, padPx = 24): number {
  return Math.max(48, collapsedStackSpanPx(ayahCount) + padPx)
}

/** Collapsed hit-target width (px): a 44px touch target from the sheet edge. */
export const COLLAPSED_RAIL_HIT_WIDTH_PX = 44

/**
 * Width (px) of the open wheel's clean-paper wash, reach of its marks, and
 * its tap lane. The expanded hit target must cover this same span so tapping a
 * verse number or mark beyond the rail's narrow box selects instead of closing.
 */
export const RAIL_WHEEL_WIDTH_PX = 170

/** Soft overscroll past either end of the dial. */
export function rubberBandDialPosition(value: number, min: number, max: number): number {
  if (value >= min && value <= max) return value
  if (value < min) return min - (min - value) * 0.32
  return max + (value - max) * 0.32
}

/**
 * Map a Y coordinate inside the rail to an ayah index.
 * `topFrac` / `bottomFrac` are the unused insets at each end (0–1 of height).
 */
export function ayahFromTrackY(
  y: number,
  height: number,
  ayahCount: number,
  topFrac = 0.08,
  bottomFrac = 0.12,
): number {
  if (ayahCount <= 1) return 1
  const span = 1 - topFrac - bottomFrac
  const t = (y / Math.max(1, height) - topFrac) / span
  const clamped = Math.min(1, Math.max(0, t))
  return Math.min(ayahCount, Math.max(1, Math.round(clamped * (ayahCount - 1)) + 1))
}

/** Continuous dial position (fractional ayah) from a Y in the rail. */
export function dialFromTrackY(
  y: number,
  height: number,
  ayahCount: number,
  topFrac = 0.08,
  bottomFrac = 0.12,
): number {
  if (ayahCount <= 1) return 1
  const span = 1 - topFrac - bottomFrac
  const t = (y / Math.max(1, height) - topFrac) / span
  const clamped = Math.min(1, Math.max(0, t))
  return 1 + clamped * (ayahCount - 1)
}

/**
 * Pressing the collapsed dash stack must keep the reading ayah.
 *
 * The stack is vertically centered on the edge, so a press Y mapped through
 * [dialFromTrackY] is the rail midline — always near the middle verse of a
 * long surah. Opening pins [readingPos] to the finger; movement then scrubs.
 */
export function dialOnCollapsedActivate(readingPos: number, ayahCount: number): number {
  if (ayahCount <= 1) return 1
  return Math.min(ayahCount, Math.max(1, readingPos))
}

/** Y of a dial position inside the rail track (inverse of dialFromTrackY). */
export function trackYFromDial(
  dial: number,
  height: number,
  ayahCount: number,
  topFrac = 0.08,
  bottomFrac = 0.12,
): number {
  if (ayahCount <= 1) return height * (topFrac + (1 - topFrac - bottomFrac) / 2)
  const span = 1 - topFrac - bottomFrac
  const t = (dial - 1) / (ayahCount - 1)
  return height * (topFrac + Math.min(1, Math.max(0, t)) * span)
}

/**
 * Ayah delta from a pointer move — Android `AyahSelectorRail` wheel scrub.
 * Negative dy (finger/mouse up) advances the dial; one tickSpacingPx = 1 ayah,
 * matching the magnified tick spacing so the label under focus is what commits.
 */
export function dialDeltaFromPointerDy(dy: number, tickSpacingPx: number): number {
  return -dy / Math.max(1, tickSpacingPx)
}

/**
 * Ayah delta from one wheel event. A mouse notch (large or line-mode delta) is
 * one verse; a trackpad's small pixel deltas travel like a drag.
 */
export function dialDeltaFromWheel(deltaY: number, deltaMode: number, tickSpacingPx: number): number {
  const ticks = deltaMode === 0 ? deltaY / Math.max(1, tickSpacingPx) : deltaY
  return Math.min(1, Math.max(-1, ticks))
}

/**
 * Dial value for the tick drawn under [y], given the wheel's current dial and
 * its track anchor. Used for a no-drag click/tap onto a visible tick label.
 */
export function dialFromTickY(
  y: number,
  currentDial: number,
  anchorY: number,
  tickSpacingPx: number,
): number {
  return currentDial + (y - anchorY) / Math.max(1, tickSpacingPx)
}

/** 1 at the focal ayah, 0 at `focusRadius` ticks away. */
export function tickFocus(offset: number, focusRadius: number): number {
  const r = Math.max(1, focusRadius)
  return Math.min(1, Math.max(0, 1 - Math.abs(offset) / r))
}

/** Horizontal bar length — quadratic falloff so the focal tick dominates. */
export function tickLength(
  focus: number,
  major: boolean,
  minLen: number,
  maxLen: number,
  majorBonus: number,
): number {
  const f = Math.min(1, Math.max(0, focus))
  return minLen + (maxLen - minLen) * f * f + (major ? majorBonus : 0)
}

export function isMajorAyah(ayah: number, ayahCount: number): boolean {
  return ayah === 1 || ayah === ayahCount || ayah % 5 === 0
}

/** How many ticks to draw on each side of the focus for a given rail height. */
export function focusRadiusForHeight(height: number, tickSpacing: number): number {
  return Math.max(8, Math.ceil(height / tickSpacing / 2) + 2)
}

const IDEAL_MAX_BAR_LEN = 44
const IDEAL_MAJOR_BONUS = 6
const MIN_BAR_LEN = 8
const LABEL_GAP = 6
const EDGE_PAD = 2

export type RailExpandedLayout = {
  /** Outer screen-edge X: 0 for left, railWidth for right. */
  originX: number
  maxBarLen: number
  majorBonus: number
  /** Gap between the inner bar end and the ayah number. */
  labelGap: number
}

/**
 * Horizontal layout for expanded rail ticks + labels (Android): bars grow from
 * the screen edge, numbers hang inward. Shortens bars only when the rail cannot
 * fit peak + label.
 */
export function railExpandedLayout(
  railWidth: number,
  side: 'left' | 'right',
  labelWidth: number,
): RailExpandedLayout {
  const width = Math.max(1, railWidth)
  const labelBudget = LABEL_GAP + Math.max(0, labelWidth) + EDGE_PAD
  const idealPeak = IDEAL_MAX_BAR_LEN + IDEAL_MAJOR_BONUS
  const peakLen = Math.min(idealPeak, Math.max(MIN_BAR_LEN, width - labelBudget))

  let maxBarLen = IDEAL_MAX_BAR_LEN
  let majorBonus = IDEAL_MAJOR_BONUS
  if (peakLen < idealPeak) {
    const scale = peakLen / idealPeak
    maxBarLen = Math.max(MIN_BAR_LEN, IDEAL_MAX_BAR_LEN * scale)
    majorBonus = Math.max(0, peakLen - maxBarLen)
  }

  return { originX: side === 'left' ? 0 : width, maxBarLen, majorBonus, labelGap: LABEL_GAP }
}

/** Left edge + width of an expanded tick bar; the outer cap hides past the edge. */
export function railTickBarRect(
  layout: RailExpandedLayout,
  side: 'left' | 'right',
  length: number,
  thickness: number,
): { x: number; width: number } {
  const full = length + thickness
  if (side === 'left') return { x: layout.originX - thickness, width: full }
  return { x: layout.originX - length, width: full }
}

/**
 * X anchor for an ayah label. Pair with `textAlign: left` on the left rail
 * and `textAlign: right` on the right rail.
 */
export function railTickLabelX(
  layout: RailExpandedLayout,
  side: 'left' | 'right',
  length: number,
): number {
  return side === 'left'
    ? layout.originX + length + layout.labelGap
    : layout.originX - length - layout.labelGap
}

/**
 * Collapsed stack bar rect: the outer rounded cap sits past the edge and bars
 * slip off-screen as the wheel blooms out of the stack (Android).
 */
export function railCollapsedBarRect(
  railWidth: number,
  side: 'left' | 'right',
  barW: number,
  barH: number,
  exit: number,
): { x: number; width: number } {
  const t = Math.min(1, Math.max(0, exit))
  const fullW = barW + barH
  const slip = (1 - t) * 4
  if (side === 'left') return { x: -barH - slip, width: fullW }
  return { x: railWidth - barW + slip, width: fullW }
}

/**
 * Android anchor for the open wheel's focal tick: it rides the rail like a
 * scrollbar thumb between 72px margins, and a short surah (whose ticks span
 * less than the rail) travels only its own ladder, centred.
 */
export function railAnchorY(
  dial: number,
  height: number,
  ayahCount: number,
  tickSpacingPx: number,
  marginPx = 72,
): number {
  const maxTravel = Math.max(0, height - 2 * marginPx)
  const travel = Math.min(maxTravel, Math.max(0, ayahCount - 1) * tickSpacingPx)
  const margin = (height - travel) / 2
  const fraction = ayahCount > 1 ? Math.min(1, Math.max(0, (dial - 1) / (ayahCount - 1))) : 0.5
  return margin + fraction * travel
}


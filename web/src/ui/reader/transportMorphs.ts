/**
 * Transport mark geometry — port of Android `TransportMorphs.kt` (#996).
 * One shape on a 24-unit grid whose points move; a loop always lands on
 * the picture it left from.
 */

/** A skip arrowhead: [base x, tip x, half height] on the 24 grid. */
export interface SkipHead {
  base: number
  tip: number
  half: number
  scale: number
}

const PITCH = 9

/**
 * The two arrowheads as a belt, [phase] places along: one leaves through
 * the front edge, one takes its place, a new one grows in behind. Whole
 * phases are all the same picture.
 */
export function skipShapes(phase: number): SkipHead[] {
  const f = phase - Math.floor(phase)
  const head = (base: number, scale: number): SkipHead => ({
    base,
    tip: base + 8.4 * scale,
    half: 6 * scale,
    scale,
  })
  // Gone before the others land, so no speck waits at the edge.
  const leaving = Math.max(0, 1 - f / 0.8)
  return [head(4, f), head(4 + PITCH * f, 1), head(4 + PITCH * (1 + f), leaving)]
    .filter((h) => h.tip - h.base > 0.05)
}

/** The repeat loop: 14 by 10 from (5, 7), corners rounded by 2. */
export const REPEAT_LEFT = 5
export const REPEAT_ABOVE = 7
export const REPEAT_WIDE = 14
export const REPEAT_HIGH = 10
export const REPEAT_BEND = 2
const ARC = (REPEAT_BEND * Math.PI) / 2
/** Once round the loop. */
export const REPEAT_LAP =
  2 * (REPEAT_WIDE + REPEAT_HIGH - 4 * REPEAT_BEND) + 4 * ARC

/** The point [along] the loop, clockwise from the top edge's left end. */
export function repeatTrack(along: number): { x: number; y: number } {
  let s = ((along % REPEAT_LAP) + REPEAT_LAP) % REPEAT_LAP
  const right = REPEAT_LEFT + REPEAT_WIDE
  const foot = REPEAT_ABOVE + REPEAT_HIGH
  const across = REPEAT_WIDE - 2 * REPEAT_BEND
  const down = REPEAT_HIGH - 2 * REPEAT_BEND
  const quarter = Math.PI / 2
  const bend = (cx: number, cy: number, from: number) => {
    const a = from + s / REPEAT_BEND
    return { x: cx + REPEAT_BEND * Math.cos(a), y: cy + REPEAT_BEND * Math.sin(a) }
  }
  if (s < across) return { x: REPEAT_LEFT + REPEAT_BEND + s, y: REPEAT_ABOVE }
  s -= across
  if (s < ARC) return bend(right - REPEAT_BEND, REPEAT_ABOVE + REPEAT_BEND, -quarter)
  s -= ARC
  if (s < down) return { x: right, y: REPEAT_ABOVE + REPEAT_BEND + s }
  s -= down
  if (s < ARC) return bend(right - REPEAT_BEND, foot - REPEAT_BEND, 0)
  s -= ARC
  if (s < across) return { x: right - REPEAT_BEND - s, y: foot }
  s -= across
  if (s < ARC) return bend(REPEAT_LEFT + REPEAT_BEND, foot - REPEAT_BEND, quarter)
  s -= ARC
  if (s < down) return { x: REPEAT_LEFT, y: foot - REPEAT_BEND - s }
  s -= down
  return bend(REPEAT_LEFT + REPEAT_BEND, REPEAT_ABOVE + REPEAT_BEND, 2 * quarter)
}

/**
 * Which character of [old] each character of [new] is carried over from,
 * or -1 for a new one: the longest run they share in order, so in
 * 1.25× → 1.5× only the 2 leaves and the 5 slides up to the point.
 */
export function carriedFrom(oldStr: string, newStr: string): number[] {
  const best: number[][] = Array.from({ length: oldStr.length + 1 }, () =>
    new Array<number>(newStr.length + 1).fill(0),
  )
  for (let i = oldStr.length - 1; i >= 0; i--) {
    for (let j = newStr.length - 1; j >= 0; j--) {
      best[i]![j] = oldStr[i] === newStr[j]
        ? 1 + best[i + 1]![j + 1]!
        : Math.max(best[i + 1]![j]!, best[i]![j + 1]!)
    }
  }
  const from = new Array<number>(newStr.length).fill(-1)
  let i = 0
  let j = 0
  while (i < oldStr.length && j < newStr.length) {
    if (oldStr[i] === newStr[j]) {
      from[j++] = i++
    } else if (best[i + 1]![j]! >= best[i]![j + 1]!) {
      i++
    } else {
      j++
    }
  }
  return from
}

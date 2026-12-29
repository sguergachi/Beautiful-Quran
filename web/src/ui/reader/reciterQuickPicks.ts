import type { Reciter } from '../../data/models'

/** How long a freshly chosen voice's nuqta shows before the picker folds. */
export const PICKER_SETTLE_MS = 260

/** The furthest the panel can be pulled down; the band stiffens toward it. */
export const PULL_MAX_PX = 220
/** Released past this, a pull closes the picker. */
export const PULL_CLOSE_PX = 72
/** Downward flick speed (px/s) that closes from any pull. */
export const PULL_FLING_PX = 1100
/** Share of finger travel the panel follows when first pulled down. */
export const PULL_FRICTION = 0.55

/**
 * The bar's picker list: favourites by name, and within a name
 * murattal first, as the Reciters page lists them. The playing voice is
 * always offered, so the picker never hides the reciter you are hearing.
 */
export function reciterQuickPicks(catalog: Reciter[], favoriteIds: readonly number[], selectedId: number): Reciter[] {
  return catalog
    .filter((reciter) => reciter.id === selectedId || favoriteIds.includes(reciter.id))
    .sort((a, b) => a.name.localeCompare(b.name)
      || Number(a.style !== 'Murattal') - Number(b.style !== 'Murattal')
      || a.id - b.id)
}

/**
 * The panel's next pull-down offset. Pulling down is a rubber band: the
 * further it has gone, the less each pixel of finger travel moves it. Pushing
 * back up returns it one to one, never above rest.
 */
export function pullStep(offset: number, delta: number): number {
  if (delta <= 0) return Math.max(0, offset + delta)
  return Math.min(PULL_MAX_PX, offset + delta * PULL_FRICTION * Math.max(0, 1 - offset / PULL_MAX_PX))
}

/** On release: past the line, or any pull flicked down, closes; less springs back. */
export function pullCloses(offset: number, velocity: number): boolean {
  return offset >= PULL_CLOSE_PX || (offset > 0 && velocity >= PULL_FLING_PX)
}

import type { InkWord } from './inkStage'

/** Words past the voice in its own verse whose ink is built before it gets there. */
export const WARM_AHEAD = 4
/** Words of the next verse warmed while this one is still being recited. */
export const NEXT_VERSE_WARM = 12

/**
 * The order words are warmed in: the next [WARM_AHEAD] words of the active
 * verse (carrying into the next verse when the verse ends first), then the
 * opening of the next verse so the hand-off never meets cold ink.
 */
export function warmWords(
  inks: ReadonlyMap<string, InkWord>,
  surah: number,
  ayah: number,
  position: number,
): InkWord[] {
  const near = Array.from({ length: WARM_AHEAD }, (_, i) =>
    inks.get(`${surah}:${ayah}:${position + 1 + i}`)).filter((it): it is InkWord => it != null)
  const preload: InkWord[] = []
  for (let i = 1; i <= NEXT_VERSE_WARM; i++) {
    const it = inks.get(`${surah}:${ayah + 1}:${i}`)
    if (!it) break
    preload.push(it)
    if (near.length < WARM_AHEAD) near.push(it)
  }
  return [...near, ...preload.filter((it) => !near.includes(it))]
}

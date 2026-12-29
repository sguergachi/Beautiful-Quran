import { searchHitTextRanges } from './SearchHitFlash'

/**
 * The search hit on a settled Mushaf leaf (Android `MushafPager`, flashAyah /
 * flashWordPositions `takeIf { settled }`): the found words breathe orange on
 * the scroll reader's SearchHitFlash clock while the rest of the page recedes.
 */
export interface MushafSearchHit {
  /** Word positions that breathe; every other word on the leaf recedes. */
  positions: ReadonlySet<number>
  /** What was typed, when only the translation answered it: an English leaf lights those words. */
  text?: string
}

export interface MushafSearchFlash extends MushafSearchHit {
  surahId: number
  ayah: number
  /** The page recedes behind the hit until the breaths are over. */
  focusActive: boolean
}

/**
 * The words a pending search flash lights in its verse. A translation-only
 * hit (no word of its own) lights the whole verse, which is where the
 * English matched on a page that carries only Arabic.
 */
export function mushafFlashPositions(
  pending: { wordPosition: number; wordPositions: readonly number[] },
  versePositions: readonly number[],
): number[] {
  const present = new Set(versePositions)
  const asked = pending.wordPositions.length > 0
    ? pending.wordPositions
    : pending.wordPosition > 0 ? [pending.wordPosition] : []
  const found = asked.filter((position) => present.has(position))
  return found.length > 0 ? found : [...versePositions]
}

/** The hit as both books read it: the Arabic lights words, the English the words that answered. */
export function mushafSearchHit(
  pending: { wordPosition: number; wordPositions: readonly number[]; text?: string },
  versePositions: readonly number[],
): MushafSearchHit {
  const byWord = pending.wordPosition > 0 || pending.wordPositions.length > 0
  return {
    positions: new Set(mushafFlashPositions(pending, versePositions)),
    text: byWord ? undefined : pending.text,
  }
}

/**
 * The printed words of one English leaf's [fragment] of a verse that breathe, by index. Typed
 * words the verse's English does not show at all ([verseText], the whole of it) light all of it;
 * ones it shows on another leaf light nothing here. An Arabic word that English has no word
 * for lights the one before it, on the leaf the word is counted to ([positionsHere]).
 */
export function englishFlashWords(
  hit: MushafSearchHit,
  fragment: { text: string; wordRanges: ArrayLike<number> },
  verseText: string,
  positionAt: (index: number) => number,
  positionsHere: ArrayLike<number>,
): number[] {
  const all = Array.from({ length: fragment.wordRanges.length / 2 }, (_, index) => index)
  if (hit.text == null) {
    const said = all.map(positionAt)
    const lit = new Set(Array.from(positionsHere).filter((position) => hit.positions.has(position) && !said.includes(position))
      .map((position) => said.filter((at) => at < position).pop() ?? said[0]))
    return all.filter((index) => hit.positions.has(said[index]!) || lit.has(said[index]))
  }
  if (searchHitTextRanges(verseText, hit.text).length === 0) return all
  const ranges = searchHitTextRanges(fragment.text, hit.text)
  return all.filter((index) =>
    ranges.some(([from, to]) => from < fragment.wordRanges[2 * index + 1]! && to > fragment.wordRanges[2 * index]!))
}

/** Whether [token] breathes, recedes, or stands as it is. */
export function mushafFlashRole(
  flash: MushafSearchFlash | null,
  surahId: number,
  ayah: number,
  position: number,
): 'hit' | 'recessed' | null {
  if (!flash) return null
  if (flash.surahId === surahId && flash.ayah === ayah && flash.positions.has(position)) return 'hit'
  return flash.focusActive ? 'recessed' : null
}

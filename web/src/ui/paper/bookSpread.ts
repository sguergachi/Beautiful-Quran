import { useSyncExternalStore } from 'react'
import type { PagePresentation } from '../../data/settings'
import { BOOKMARKS_LAYER, COVER_LAYER, READER_LAYER, SETTINGS_LAYER, type StackLayer } from './stack'

/**
 * Experimental: tablets and desktop can lay the paper stack open as a book, where
 * every sheet has one place: Chapters is the left page (Bookmarks is laid over it), and
 * the right page is whatever was opened from it — the title page, the
 * chapter being read. Loose sheets always lie over the left page.
 * Phones and narrow windows keep the one-sheet-at-a-time deck.
 */
// Includes the 744px iPad mini in portrait; short phone landscapes stay a deck.
export const BOOK_SPREAD_QUERY = '(min-width: 720px) and (min-height: 600px)'

function subscribe(onChange: () => void): () => void {
  const query = window.matchMedia(BOOK_SPREAD_QUERY)
  query.addEventListener('change', onChange)
  return () => query.removeEventListener('change', onChange)
}

export function bookSpreadEnabled(wide: boolean, presentation: PagePresentation): boolean {
  return wide && presentation === 'spread'
}

export function useBookSpread(presentation: PagePresentation = 'single'): boolean {
  return useSyncExternalStore(
    subscribe,
    () => bookSpreadEnabled(window.matchMedia(BOOK_SPREAD_QUERY).matches, presentation),
    () => false,
  )
}

/**
 * The layer each page believes the stack is on. In a spread the two pages
 * can both be exposed. Settings keeps the opening spread mounted beneath
 * its left-hand sheet; covered paper gives up keyboard ownership.
 */
export function spreadLayers(
  spread: boolean,
  stack: StackLayer,
  hasReader: boolean,
  leaves = false,
  underlay: StackLayer = stack,
): { home: StackLayer; reader: StackLayer } {
  if (!spread) return { home: stack, reader: stack }
  // Mushaf layout fills both pages with facing leaves, so Chapters keeps
  // its real layer there: laid over the verso at layer 0, gone above it.
  // Otherwise nothing above Chapters' own layer covers the left page.
  const home = !leaves && underlay > COVER_LAYER ? COVER_LAYER : underlay
  if (!hasReader) return { home, reader: stack }
  return {
    home,
    // Settings owns the keys even though the right page remains in sight.
    reader: stack === SETTINGS_LAYER ? SETTINGS_LAYER : READER_LAYER,
  }
}

/** Facing Mushaf leaves give way to the return page while Chapters shows. */
export function readerVisible(
  spread: boolean,
  stack: StackLayer,
  hasReader: boolean,
  leaves = false,
): boolean {
  return hasReader && (stack === READER_LAYER || (spread && !leaves && stack < READER_LAYER))
}

export function leavesReader(
  spread: boolean,
  from: StackLayer,
  to: StackLayer,
  hasReader: boolean,
  leaves = false,
): boolean {
  return readerVisible(spread, from, hasReader, leaves) && !readerVisible(spread, to, hasReader, leaves)
}

/**
 * Chapters is the first page, so the sweep that turns a leaf back (a finger
 * moving left) closes the book from it. Bookmarks owns the other direction.
 */
export function closesBook(layer: StackLayer, dx: number): boolean {
  return layer === COVER_LAYER && dx < 0
}

/** Pages in the book, for the thickness of its two piles. */
const BOOK_PAGES = 604

/**
 * The share of the book's leaves lying on the right-hand pile, 0 to 1, with
 * the book open at [page].
 *
 * Pages run right to left, so each leaf read is turned over onto the right:
 * at page 1 the whole block is on the left, at the last page on the right.
 * The piles are how far into the book the reader is, and nothing else moves
 * them. Chapters stands at the start, opposite page 1, so going to it turns
 * every leaf read back onto the left, and choosing a chapter from it turns
 * exactly the leaves that come before that chapter. Before a chapter is
 * chosen the book is at its start. (Chapters used to lie at the far end,
 * under the whole left pile, and Settings under the whole right one: going
 * to either turned the pages still to be read, and choosing the first
 * chapter turned the whole block.)
 */
export function bookRightShare(page: number | null, places = BOOK_PAGES): number {
  if (page == null) return 0
  return Math.min(1, Math.max(0, (page - 1) / (places - 1)))
}

/** The spread the book is open at while Chapters is showing: its first. */
export const CHAPTERS_PLACE = 1

/** One leaf turns in this long (its motion is pageTurnMotion). */
export const LEAF_TURN_MS = 760

/** A pile is heavier than a leaf: the whole block takes half as long again. */
export function turnMs(share: number): number {
  return Math.round(LEAF_TURN_MS * (1 + 0.5 * Math.min(1, Math.max(0, share))))
}

/** The share of the block on the right with the facing leaves open where they are ([bookRightShare]). */
const bookShare = (() => {
  let share: number | null = null
  const listeners = new Set<() => void>()
  return {
    set(next: number | null) {
      if (share === next) return
      share = next
      for (const listener of listeners) listener()
    },
    use: (): number | null =>
      useSyncExternalStore(
        (onChange) => {
          listeners.add(onChange)
          return () => listeners.delete(onChange)
        },
        () => share,
        () => null,
      ),
  }
})()
export const setBookShare = bookShare.set
export const useBookShare = bookShare.use

/**
 * The leaves in the air during a turn, as the share of the block that lay
 * on the right before it and will after it. They lie on neither pile.
 */
export interface BookAir {
  from: number
  to: number
  /**
   * Chapters lies still under the turn. A mushaf's pile lands as Chapters or lifts with it;
   * a book bound on the left opens and closes over it.
   */
  overChapters?: boolean
}

const bookAir = (() => {
  let air: BookAir | null = null
  const listeners = new Set<() => void>()
  return {
    set(next: BookAir | null) {
      if (air === next || (air && next && air.from === next.from && air.to === next.to && air.overChapters === next.overChapters)) return
      air = next
      for (const listener of listeners) listener()
    },
    use: (): BookAir | null =>
      useSyncExternalStore(
        (onChange) => {
          listeners.add(onChange)
          return () => listeners.delete(onChange)
        },
        () => air,
        () => null,
      ),
  }
})()
export const setBookAir = bookAir.set
export const useBookAir = bookAir.use

/**
 * The two piles, as shares of the block, with [right] of it turned onto the
 * right. A pile holds only leaves that lie on it: the leaves of a turn leave
 * theirs as they lift and join the other as they land, and in between they
 * are in the air. So nothing is added to a pile that was not turned onto it.
 */
export function bookPiles(right: number, air: BookAir | null): { right: number; left: number } {
  if (!air) return { right, left: 1 - right }
  return { right: Math.min(air.from, air.to), left: 1 - Math.max(air.from, air.to) }
}

/**
 * Where the book lies open, kept outside the reader.
 *
 * A reader is built anew for every chapter, and one built with no memory of
 * the book took it to be open already at its own page: choosing a chapter
 * turned nothing, and the piles jumped to their new thickness. The book is
 * one object and it is somewhere before the reader arrives: this is that
 * place. A reader just built starts on it and turns the leaves between it
 * and its own page.
 */
export interface BookRest {
  /** The sheet the book rested on. */
  layer: StackLayer
  /** The right-hand leaf of the spread last settled on, counted from the book's start; null before the leaves are open. */
  place: number | null
}

let rest: BookRest | null = null

export function bookRest(): BookRest | null {
  return rest
}

export function restBook(change: Partial<BookRest>) {
  rest = { layer: COVER_LAYER, place: null, ...rest, ...change }
}

/** For tests: the book is nowhere again. */
export function forgetBookRest() {
  rest = null
}

/** A swipe belongs to the sheet on which its pointer went down. */
export function bookmarkSwipeDestination(layer: StackLayer, dx: number, hasBookmarks: boolean): StackLayer | null {
  if (layer === COVER_LAYER && dx > 0 && hasBookmarks) return BOOKMARKS_LAYER
  if (layer === BOOKMARKS_LAYER && dx < 0) return COVER_LAYER
  return null
}

/** A DOM node `BookSpread` owns and the reader draws into through a portal. */
function createSlot() {
  let node: HTMLElement | null = null
  const listeners = new Set<() => void>()
  const set = (el: HTMLElement | null) => {
    if (node === el) return
    node = el
    for (const listener of listeners) listener()
  }
  const use = (): HTMLElement | null =>
    useSyncExternalStore(
      (onChange) => {
        listeners.add(onChange)
        return () => listeners.delete(onChange)
      },
      () => node,
      () => null,
    )
  return { set, use }
}

/** The facing (left) leaf, under the verso sheets. */
const versoLeaf = createSlot()
export const setVersoLeafSlot = versoLeaf.set
export const useVersoLeafSlot = versoLeaf.use

/** A loose sheet laid over one page of the spread (the root viewer). */
const looseSheet = createSlot()
export const setLooseSheetSlot = looseSheet.set
export const useLooseSheetSlot = looseSheet.use

/** The leaf in the air during a page turn: across both pages, over the sheets. */
const turningLeaf = createSlot()
export const setTurningLeafSlot = turningLeaf.set
export const useTurningLeafSlot = turningLeaf.use

/**
 * Paints the rewind before a repeat ([RepeatRewind]) over the words of the
 * playing verse. The player's poll paints one frame at a time; a word also
 * repaints itself when its own wash changes what lies beneath.
 */
import { highlightTimeline } from '../playback/highlightTimeline'
import type { RewindCovers } from '../shared/RepeatRewind'

export interface RewindWord {
  position: number
  /** Lay the rewind over this word, or take it off (null). */
  paint(covers: RewindCovers | null): void
}

const words = new Map<string, Set<RewindWord>>()
let painted = new Set<RewindWord>()

/** Registers [word] of [verse] (`surah:ayah`); returns what takes it away again. */
export function registerRewindWord(verse: string, word: RewindWord): () => void {
  const set = words.get(verse) ?? new Set()
  words.set(verse, set.add(word))
  return () => {
    set.delete(word)
    painted.delete(word)
    if (set.size === 0 && words.get(verse) === set) words.delete(verse)
  }
}

/** The rewind's hold on [verse] at the last painted frame. */
export function rewindCoversOn(verse: string): RewindCovers | null {
  return highlightTimeline.rewindVerse === verse ? highlightTimeline.rewindCovers : null
}

/** The verse of a word's motion key (`surah:ayah:position`). */
export const verseOf = (key: string): string => key.slice(0, key.lastIndexOf(':'))

/**
 * What a rewind asks of the wash of [verse]'s word said from [startMs]: to be
 * done by [heldMs] media ms, as the voice falls before the jump; or, said
 * again after one, to wait until the edge is home at [holdUntilMs].
 */
export function rewindTiming(verse: string, position: number, startMs: number): { heldMs?: number; holdUntilMs?: number } {
  const rewind = highlightTimeline.rewindVerse === verse ? highlightTimeline.rewind : null
  if (!rewind) return {}
  return {
    heldMs: rewind.heldWashMs(position, startMs) ?? undefined,
    holdUntilMs: rewind.openingHoldMs(position, startMs) ?? undefined,
  }
}

export function paintRewind(): void {
  const covers = highlightTimeline.rewindCovers
  if (!covers && painted.size === 0) return
  const now = new Set<RewindWord>()
  if (covers) for (const word of words.get(highlightTimeline.rewindVerse) ?? []) {
    if (word.position < covers.to || word.position > covers.from) continue
    word.paint(covers)
    now.add(word)
  }
  for (const word of painted) if (!now.has(word)) word.paint(null)
  painted = now
}

highlightTimeline.onRewind = paintRewind

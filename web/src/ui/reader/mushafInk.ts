import type { ActiveWord } from '../../data/models'
import type { MushafToken } from '../../domain/mushafPage'
import * as InkEngine from './InkEngine'
import { InkState, type InkWord } from './InkEngine'

/**
 * What the voice is doing, for the leaf's ink. The same projection the
 * scroll reader feeds its verses (ReaderScreen: inkAyah / leadAyah).
 */
export interface MushafInk {
  /** The chapter on the player is this one, and it is playing or joining. */
  reciting: boolean
  /** Owns the karaoke wash: the active word's verse, else the playing item. */
  inkAyah: number | null
  /** The fade-lead verse: softens under paper before the item hands off. */
  leadAyah: number | null
  activeWord: ActiveWord | null
  /**
   * The voiced verse has already had a word. With no active word it is then
   * in its audio tail, read through, not still waiting for its first word.
   * Android `playingAyahHasWord`.
   */
  inkAyahRead: boolean
  speed: number
}

export const MUSHAF_INK_IDLE: MushafInk = {
  reciting: false,
  inkAyah: null,
  leadAyah: null,
  activeWord: null,
  inkAyahRead: false,
  speed: 1,
}

export interface MushafReadHistory { ayah: number | null; activation: number; read: boolean }

/** A new seek/repeat must hear its own word before a null word can mean a tail. */
export function mushafReadHistory(
  previous: MushafReadHistory, ayah: number | null, activation: number, hasWord: boolean,
): MushafReadHistory {
  const read = hasWord || (previous.ayah === ayah && previous.activation === activation && previous.read)
  return previous.ayah === ayah && previous.activation === activation && previous.read === read
    ? previous : { ayah, activation, read }
}

const PLAIN: InkWord = { state: InkState.Plain, repeat: false }
const UPCOMING: InkWord = { state: InkState.Upcoming, repeat: false }
/** A word in hand on a page that is only a picture: inked, with no wash. */
export const MUSHAF_STILL_INK: InkWord = { state: InkState.Recited, repeat: false }

/**
 * One word's ink on a leaf that carries the voice. Port of Android
 * `mushafInkPackKind`: the voiced verse runs the karaoke wash, later verses
 * wait under Upcoming paper, and earlier verses on the page keep their ink.
 * A leaf browsed to away from the voice is [live] = false and stays plain.
 *
 * The clip of a verse runs on a little after its last word. The voice has
 * no word then, exactly as before the first one, but the verse is read:
 * it keeps its ink through the tail instead of dropping back under paper
 * for a moment before the next verse takes over.
 */
export function mushafTokenInk(
  token: Pick<MushafToken, 'surahId' | 'ayah' | 'position'>,
  surahId: number,
  ink: MushafInk,
  live: boolean,
): InkWord {
  if (!live || !ink.reciting) return PLAIN
  if (token.surahId !== surahId) return token.surahId > surahId ? UPCOMING : PLAIN
  if (token.ayah === ink.inkAyah || token.ayah === ink.leadAyah) {
    const word = token.ayah === ink.inkAyah && ink.activeWord?.ayah === token.ayah ? ink.activeWord : null
    if (!word && token.ayah === ink.inkAyah && ink.inkAyahRead) return MUSHAF_STILL_INK
    return InkEngine.word(token.position, word, true, false)
  }
  const frontier = Math.max(ink.inkAyah ?? 0, ink.leadAyah ?? 0)
  return token.ayah > frontier ? UPCOMING : PLAIN
}

/**
 * A whole verse's ink on the English leaf, which prints no Arabic word for
 * the karaoke to land on: the voiced verse (and the lead, a moment before the
 * hand-off) is `active`, verses still to come wait `upcoming`, and verses
 * already read keep their ink. A leaf away from the voice stays plain.
 */
export function mushafVerseInk(
  verse: { surahId: number; ayah: number },
  surahId: number,
  ink: MushafInk,
  live: boolean,
): 'active' | 'upcoming' | 'plain' {
  if (!live || !ink.reciting) return 'plain'
  if (verse.surahId !== surahId) return verse.surahId > surahId ? 'upcoming' : 'plain'
  if (verse.ayah === ink.inkAyah || verse.ayah === ink.leadAyah) return 'active'
  return verse.ayah > Math.max(ink.inkAyah ?? 0, ink.leadAyah ?? 0) ? 'upcoming' : 'plain'
}

/**
 * Whether a verse's number still waits under paper on a leaf that carries
 * the voice. Android `rememberAyahMarkAlpha`: the mark belongs to the verse,
 * not to its last word, so it lights as the voice takes the verse up (and
 * with the lead, a moment before the hand-off) and stays lit after. Taking
 * its ink from the verse's last word held it dim until that word was
 * reached, with the rest of the verse already being read.
 */
export function mushafMarkWaits(
  token: Pick<MushafToken, 'surahId' | 'ayah'>,
  surahId: number,
  ink: MushafInk,
  live: boolean,
): boolean {
  if (!live || !ink.reciting) return false
  if (token.surahId !== surahId) return token.surahId > surahId
  return token.ayah > Math.max(ink.inkAyah ?? 0, ink.leadAyah ?? 0)
}

import type { PlayerState } from '../playback/player'
import type { ReaderOpenIntent } from '../ui/reader/readerOpening'

/**
 * Whether a reader opened on the chapter already loaded goes with the voice
 * (Android `ReaderInteraction.initialState`).
 *
 * A verse asked for while its chapter is recited is shown without touching the
 * recitation: follow starts off, as if the reader had scrolled there, and the
 * return pill leads back. With follow left on, the page ran to the voice and
 * the verse was never seen. In a paused chapter the caller also parks the
 * voice on that verse. [followsVoice] marks an open that asks for the
 * recitation itself: its verse may already be one behind.
 */
export function opensWithVoice({ player, surahId, ayah, intent, followsVoice }: {
  player: Pick<PlayerState, 'nowPlaying'>
  surahId: number
  ayah: number
  intent: ReaderOpenIntent
  followsVoice: boolean
}): boolean {
  const voice = player.nowPlaying
  if (followsVoice || voice?.surahId !== surahId) return true
  // A plain chapter open names no verse, and a restored one was not asked for.
  if (intent === 'restored' || (intent === 'chapter' && ayah <= 1)) return true
  return ayah === Math.max(1, voice.ayah)
}

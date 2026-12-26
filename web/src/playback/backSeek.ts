/**
 * Back's restart window — Android `ReaderViewModel.START_SEEK_GRACE_MS`
 * (1.3 s since 2026-12-25) measured from where the verse's voice began,
 * not from the clip's start: a verse entered past its quiet opening
 * (its first word starts well into the clip) has only been *heard*
 * since that word, so Back soon after it still reaches the verse before.
 */
export const START_SEEK_GRACE_MS = 1_300

/** How long [ayah] has been heard: playhead minus its first word's start. */
export function sinceVoiceMs(positionMs: number, voiceStartMs: number): number {
  return Math.max(0, Math.trunc(positionMs) - Math.max(0, Math.trunc(voiceStartMs)))
}

/** Back restarts the verse once it has been heard this long; sooner it goes back one. */
export function backRestartsVerse(positionMs: number, voiceStartMs: number): boolean {
  return sinceVoiceMs(positionMs, voiceStartMs) > START_SEEK_GRACE_MS
}

import { InkState } from '../../ui/reader/InkEngine'

/**
 * Where a word's ink stands this frame, in plain numbers (Android `InkMotion`).
 * The hooks that time the ink write it as they paint; the GPU's ink reads it.
 */
export interface WordClock {
  state: InkState
  repeat: boolean
  /** The first wash: its edge, its place among the letters, and its softness. */
  wash: number
  letters: number
  feather: number
  /** The same, laid on the word from the end of the one before it. */
  joined: number
  joinedLetters: number
  joinedFeather: number
  /** The first letter's own ink, while the voice holds it there. */
  held: number
  /** How far off the word is, -1..0, as the word before it is said. */
  ahead: number
  /** The repeat's orange coat, and how much of it has yet to dry. */
  coat: number
  coatLetters: number
  coatFeather: number
  orange: number
  /** The glimmer's strength, whether it is a repeat's, the voice's light in it (1 at rest),
   * and how hot his climb has made it (0 at rest). */
  glint: number
  glintRepeat: boolean
  level: number
  heat: number
  /** The GPU draws the word: what the page would paint of it is hidden. */
  drawn: boolean
  /** The search hit's breath over the word, 0..1. */
  flash: number
  /** Asks the GPU to draw the word again. */
  wake: () => void
}

export const newWordClock = (): WordClock => ({
  state: InkState.Plain, repeat: false,
  wash: 1, letters: 1, feather: 1,
  joined: 0, joinedLetters: 0, joinedFeather: 1, held: 0, ahead: -1,
  coat: 0, coatLetters: 0, coatFeather: 1, orange: 0,
  glint: 0, glintRepeat: false, level: 1, heat: 0,
  drawn: false, flash: 0, wake: () => {},
})

/** The word the voice was coming to is waiting again. */
export function forgetLead(clock: WordClock): void {
  clock.joined = clock.joinedLetters = clock.held = 0
  clock.ahead = -1
}

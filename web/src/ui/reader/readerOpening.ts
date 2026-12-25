/** 'restored': a plain open that returned to the chapter's remembered verse. */
export type ReaderOpenIntent = 'chapter' | 'reading' | 'restored'

/** Only an ordinary chapter opening rests on the title above verse one. */
export function readerOpensOnTitle(ayah: number, intent: ReaderOpenIntent): boolean {
  return ayah <= 1 && intent === 'chapter'
}

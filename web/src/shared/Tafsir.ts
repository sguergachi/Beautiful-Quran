/** `Tafsir.kt`: a commentary row as text to set, and how much of it is unfolded. From Kotlin/JS. */
import * as shared from '@bq/shared'

export interface TafsirBlock {
  kind: 'heading' | 'paragraph' | 'arabic'
  text: string
}

export interface TafsirPassage {
  surahId: number
  fromAyah: number
  /** The verse the passage is set under. */
  toAyah: number
  /** Both are read from the stored text when first asked for. */
  excerpt: () => string
  blocks: () => TafsirBlock[]
}

export function tafsirPassage(row: {
  verseKey: string
  verseId: number
  startVerseId: number
  endVerseId: number
  html: string
}): TafsirPassage | null {
  return shared.tafsirPassageOf(row.verseKey, row.verseId, row.startVerseId, row.endVerseId, row.html) as TafsirPassage | null
}

/** Index of the open passage the floating Fold closes, or -1. */
export function tafsirIndexToFold(spans: { top: number; bottom: number }[], page: { top: number; bottom: number }): number {
  return shared.tafsirIndexToFold(spans.map((span) => span.top), spans.map((span) => span.bottom), page.top, page.bottom)
}

export function tafsirBlocksShown(blocks: TafsirBlock[], unfolds: number): number {
  return shared.tafsirBlocksOnPage(blocks, unfolds)
}

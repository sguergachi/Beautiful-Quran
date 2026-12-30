/** `Tafsir.kt`: a commentary row as text to set. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { TafsirEdition } from '../data/settings'

export type { TafsirEdition }

export interface TafsirBlock {
  kind: 'heading' | 'paragraph' | 'arabic'
  text: string
}

export interface TafsirSource {
  edition: TafsirEdition
  resourceId: number
  scholar: string
  work: string
  about: string
}

/** In the order they are offered. */
export const TAFSIR_SOURCES = shared.tafsirSources() as TafsirSource[]
export const tafsirSource = (edition: TafsirEdition): TafsirSource =>
  TAFSIR_SOURCES.find((source) => source.edition === edition) ?? TAFSIR_SOURCES[0]

export interface TafsirPassage {
  scholar: string
  surahId: number
  fromAyah: number
  /** The verse the passage is set under. */
  toAyah: number
  /** Both are read from the stored text when first asked for. */
  excerpt: () => string
  blocks: () => TafsirBlock[]
}

export function tafsirPassage(edition: TafsirEdition, row: {
  verseKey: string
  verseId: number
  startVerseId: number
  endVerseId: number
  html: string
}): TafsirPassage | null {
  return shared.tafsirPassageOf(edition, row.verseKey, row.verseId, row.startVerseId, row.endVerseId, row.html) as TafsirPassage | null
}

/** `tafsirExplaining`: the passage explaining [ayah]; null for the few verses none covers. */
export function tafsirExplaining(passages: ReadonlyMap<number, TafsirPassage>, ayah: number): TafsirPassage | null {
  const covering = [...passages.values()].filter((passage) => passage.fromAyah <= ayah && ayah <= passage.toAyah)
  return passages.get(ayah) ?? covering.sort((a, b) => a.toAyah - b.toAyah)[0] ?? null
}

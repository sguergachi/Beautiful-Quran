/** The scholars' commentaries, read as far as they have arrived — Android `TafsirRepository`. */
import { QF_CONTENT_BASE_URL } from './runtimeMushaf'
import { IndexedTextStore, QfTextCache, type TextStore } from './qfText'
import { TAFSIR_SOURCES, tafsirPassage, tafsirSource, type TafsirEdition, type TafsirPassage } from '../shared/Tafsir'

export class TafsirCache extends QfTextCache {
  constructor(readonly edition: TafsirEdition, baseUrl: string, store: TextStore, fetchImpl?: typeof fetch, now?: () => number) {
    super(`tafsirs/${tafsirSource(edition).resourceId}`, baseUrl, store, fetchImpl, now)
  }

  /** The chapter's passages by the last verse each explains, the one it is set under. */
  passages(surahId: number): Map<number, TafsirPassage> {
    const found = new Map<number, TafsirPassage>()
    for (const row of this.rows(surahId)) {
      const passage = tafsirPassage(this.edition, row)
      if (passage) found.set(passage.toAyah, passage)
    }
    return found
  }
}

const caches = new Map(TAFSIR_SOURCES.map(({ edition, resourceId }) => [edition, new TafsirCache(
  edition, QF_CONTENT_BASE_URL,
  new IndexedTextStore(`beautiful-quran-qf-tafsir-${edition === 'ibn_kathir' ? '' : `${resourceId}-`}v1`),
)]))

export const tafsirOf = (edition: TafsirEdition): TafsirCache => caches.get(edition)!

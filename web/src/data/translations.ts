/** The English translations beside the bundled Saheeh International — Android `TranslationRepository`. */
import { QF_CONTENT_BASE_URL } from './runtimeMushaf'
import { IndexedTextStore, QfTextCache } from './qfText'
import { typesetEnglish } from '../shared/EnglishTypography'
import { TRANSLATION_SOURCES, translationText, type TranslationEdition } from '../shared/Translation'

export class TranslationCache extends QfTextCache {
  /**
   * The chapter's verses by number, typeset; empty until all of it is here, so two
   * translators are never mixed on a page. Only Saheeh's text dropped its closing quotes, so none
   * is restored here: every mark is the translator's.
   */
  verses(surahId: number): Map<number, string> {
    if (!this.downloaded) return new Map()
    return new Map(this.rows(surahId).map((row) =>
      [Number(row.verseKey.split(':')[1]), typesetEnglish(translationText(row.html), true)]))
  }
}

const caches = new Map(TRANSLATION_SOURCES.slice(1).map(({ edition, resourceId }) => [edition, new TranslationCache(
  `translations/${resourceId}`, QF_CONTENT_BASE_URL,
  new IndexedTextStore(`beautiful-quran-qf-translation-${resourceId}-v1`),
)]))

/** Undefined for the bundled one. */
export const translationOf = (edition: TranslationEdition): TranslationCache | undefined => caches.get(edition)

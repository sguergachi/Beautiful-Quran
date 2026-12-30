/** `Translation.kt`: the English translations of the verses. From Kotlin/JS. */
import * as shared from '@bq/shared'
import type { TranslationEdition } from '../data/settings'

export type { TranslationEdition }

export interface TranslationSource {
  edition: TranslationEdition
  resourceId: number
  name: string
  about: string
}

/** In the order they are offered; the first comes with the app. */
export const TRANSLATION_SOURCES = shared.translationSources() as TranslationSource[]
export const translationSource = (edition: TranslationEdition): TranslationSource =>
  TRANSLATION_SOURCES.find((source) => source.edition === edition) ?? TRANSLATION_SOURCES[0]
/** A translation row's text without its footnote numbers and markup. */
export const translationText = (html: string): string => shared.translationPlainText(html)

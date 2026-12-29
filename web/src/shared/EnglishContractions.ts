/** `EnglishContractions.kt`: "doesn't" and "does not" find each other. From Kotlin/JS. */
import * as shared from '@bq/shared'

/** Where [text] says what [query] says, contracted or spelt out, in its own glyphs and brackets. */
export function contractionRanges(text: string, query: string): { start: number; end: number }[] {
  const flat = shared.englishContractionRanges(text, query)
  return Array.from({ length: flat.length / 2 }, (_, i) => ({ start: flat[2 * i]!, end: flat[2 * i + 1]! }))
}

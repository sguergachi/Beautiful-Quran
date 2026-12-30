/** Quran-wide word search: the app's own `WordSearch.kt`, run from Kotlin/JS. */
import * as shared from '@bq/shared'

export const WORD_SEARCH_MAX_HITS: number = shared.SEARCH_MAX_HITS.get()
export const WORD_SEARCH_PREVIEW_LIMIT: number = shared.SEARCH_PREVIEW_LIMIT.get()

/** Text surfaces currently visible in the reader. Hidden translations must not affect search. */
export interface WordSearchSources {
  arabic: boolean
  wordGloss: boolean
  transliteration: boolean
  verseTranslation: boolean
}

export const ALL_WORD_SEARCH_SOURCES: WordSearchSources = {
  arabic: true,
  wordGloss: true,
  transliteration: true,
  verseTranslation: true,
}

export type WordSearchDisplaySource =
  | 'arabic'
  | 'word_gloss'
  | 'transliteration'
  | 'verse_translation'

export interface WordSearchHit {
  surahId: number
  ayahNumber: number
  /** 0 when no single word stands behind the match. */
  position: number
  arabic: string
  translation: string
  transliteration: string
  ayahText: string
  ayahTranslation: string
  surahNameTransliteration: string
  surahNameArabic: string
  /** Ontology concept that surfaced an ayah-level semantic result. */
  matchLabel: string | null
  /** Every visible Quran-vocabulary term that helped this result rank. */
  matchTerms: string[]
  /** Every timed word behind the visible highlighted terms in this ayah. */
  targetPositions: number[]
  /** Non-null only when last-resort spelling correction actually ran. */
  correctedQuery: string | null
  matchReason: string
  displayText: string
  displaySource: WordSearchDisplaySource
}

export interface SurahWordSearchSection {
  surahId: number
  surahNameTransliteration: string
  surahNameArabic: string
  hits: WordSearchHit[]
  totalCount: number
  expanded: boolean
  hiddenCount: number
}

/** One word of the Quran, as the index takes it in. */
export interface WordSearchRow {
  surahId: number
  ayahNumber: number
  position: number
  arabic: string
  translation: string
  transliteration: string
  root: string
  ayahText: string
  ayahTranslation: string
  surahNameTransliteration: string
  surahNameArabic: string
}

export interface SearchConcept {
  name: string
  primaryTerms: string[]
  secondaryTerms: string[]
  category: string
  domain: string
  ayahKeys: number[]
}

export interface RelatedSearchTerm {
  text: string
  distance: number
}

/** The whole Quran, held on the Kotlin side. Add words in Quran order. */
export class WordSearchIndex {
  readonly core = new shared.JsSearchIndex()

  static of(rows: Iterable<WordSearchRow>): WordSearchIndex {
    const index = new WordSearchIndex()
    for (const row of rows) index.add(row)
    return index
  }

  get size(): number {
    return this.core.size
  }

  add(row: WordSearchRow): void {
    this.core.add(
      row.surahId, row.ayahNumber, row.position, row.arabic, row.translation, row.transliteration,
      row.root, row.ayahText, row.ayahTranslation, row.surahNameTransliteration, row.surahNameArabic,
    )
  }
}

/** Ontology concepts and thesaurus, held on the Kotlin side. */
export class WordSearchLexicon {
  readonly core = new shared.JsSearchLexicon()

  constructor(
    concepts: Iterable<SearchConcept> = [],
    thesaurus: Iterable<[string, RelatedSearchTerm[]]> = [],
  ) {
    for (const c of concepts) {
      this.core.addConcept(c.name, c.primaryTerms, c.secondaryTerms, c.category, c.domain, c.ayahKeys)
    }
    for (const [term, related] of thesaurus) {
      this.core.addRelated(term, related.map((r) => r.text), related.map((r) => r.distance))
    }
  }
}

const NO_LEXICON = new WordSearchLexicon()

export function matchWordSearch(
  index: WordSearchIndex,
  query: string,
  maxHits = WORD_SEARCH_MAX_HITS,
  lexicon: WordSearchLexicon = NO_LEXICON,
  sources: WordSearchSources = ALL_WORD_SEARCH_SOURCES,
): WordSearchHit[] {
  return index.core.search(query, maxHits, lexicon.core, sources)
}

/** How long a search holds the page before giving typing and painting a turn. */
export const WORD_SEARCH_SLICE_MS = 12

/**
 * [matchWordSearch] a slice at a time, so typing stays responsive. Callers pass
 * [isCancelled] to drop stale queries (Android `collectLatest`); a dropped
 * search finds nothing.
 */
export function matchWordSearchAsync(
  index: WordSearchIndex,
  query: string,
  maxHits = WORD_SEARCH_MAX_HITS,
  isCancelled: () => boolean = () => false,
  lexicon: WordSearchLexicon = NO_LEXICON,
  sources: WordSearchSources = ALL_WORD_SEARCH_SOURCES,
  sliceMs = WORD_SEARCH_SLICE_MS,
): Promise<WordSearchHit[]> {
  return new Promise((resolve, reject) => {
    index.core.searchInSlices(
      query, maxHits, lexicon.core, sources, sliceMs, yieldToEventLoop, isCancelled,
      (hits, error) => (error ? reject(error) : resolve(hits ?? [])),
    )
  })
}

function yieldToEventLoop(resume: () => void): void {
  const channel = new MessageChannel()
  channel.port1.onmessage = () => {
    channel.port1.close()
    channel.port2.close()
    resume()
  }
  channel.port2.postMessage(undefined)
}

/** Word search runs for typed queries that are not `surah:ayah` jumps. */
export function shouldRunWordSearch(query: string): boolean {
  return shared.searchShouldRun(query)
}

/** Arabic as typed and as printed, reduced to the same bare letters. */
export function normalizeArabicForSearch(text: string): string {
  return shared.searchNormalizeArabic(text)
}

/** Corrected vocabulary term shown only when spelling fallback won. */
export function spellingCorrection(hits: Iterable<WordSearchHit>): string | null {
  for (const hit of hits) if (hit.correctedQuery) return hit.correctedQuery
  return null
}

export function sectionWordSearchHits(
  hits: WordSearchHit[],
  expandedSurahIds: Set<number>,
  previewLimit = WORD_SEARCH_PREVIEW_LIMIT,
): SurahWordSearchSection[] {
  const sections: (Omit<SurahWordSearchSection, 'hits'> & { hits: number[] })[] =
    shared.searchSections(hits.map((hit) => hit.surahId), [...expandedSurahIds], previewLimit)
  return sections.map((section) => {
    const own = section.hits.map((i) => hits[i]!)
    return {
      ...section,
      surahNameTransliteration: own[0]!.surahNameTransliteration,
      surahNameArabic: own[0]!.surahNameArabic,
      hits: own,
    }
  })
}

export interface AyahTextSpan {
  text: string
  highlighted: boolean
}

/** Every ranked result has visible gold: precise terms, or the whole ayah-level context. */
export function searchHitHighlightSpans(
  hit: Pick<WordSearchHit, 'displayText' | 'translation' | 'matchLabel' | 'matchTerms' | 'matchReason'>,
  query: string,
): AyahTextSpan[] {
  return shared.searchHitSpans(
    hit.displayText, query, hit.translation, hit.matchLabel, hit.matchTerms, hit.matchReason,
  )
}

/** Chapters [query] names, best first; a valid `surah:ayah` also gives the ayah to open at. */
export function filterSurahs<T extends {
  id: number
  nameArabic: string
  nameTransliteration: string
  nameTranslation: string
  ayahCount: number
}>(surahs: T[], query: string): { surahs: T[]; ayahTarget: number | null } {
  const found = shared.searchFilterSurahs(surahs, query) as { surahIds: number[]; ayahTarget: number | null }
  const byId = new Map(surahs.map((surah) => [surah.id, surah]))
  return { surahs: found.surahIds.map((id) => byId.get(id)!), ayahTarget: found.ayahTarget ?? null }
}

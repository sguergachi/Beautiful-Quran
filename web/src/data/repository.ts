import { lyricizeEnglishGlosses, quoteContinuesInto, typesetEnglish, typesetEnglishName } from '../shared/EnglishTypography'
import { riwayaLatin } from '../shared/RiwayaLatin'
import { openDatabase, queryAll, queryOne, type LoadProgress } from './database'
import { pickLemmaGloss, type GlossVote } from './lemmaGloss'
import { readingEnglish } from './readingEnglish'
import { translationOf } from './translations'
import type { TranslationEdition } from './settings'
import { runtimeMushafCache } from './runtimeMushaf'
import type {
  Ayah,
  Reciter,
  Riwaya,
  RootOccurrence,
  RootLemmaSummary,
  RootSummary,
  Segment,
  Surah,
  SurahContent,
  Word,
  WordMorphology,
} from './models'
import { audioSourceHost } from './models'
import {
  matchWordSearch,
  matchWordSearchAsync,
  shouldRunWordSearch,
  WORD_SEARCH_MAX_HITS,
  WordSearchIndex,
  WordSearchLexicon,
  type WordSearchHit,
  type WordSearchSources,
} from '../shared/WordSearch'
import { assetUrl } from '../assetUrl'
import {
  dropStaleVerseClips,
  installVerseClipFetch,
  verseClipFingerprint,
  verseClipHeadMs,
  type VerseClip,
  type VerseClipRef,
} from '../playback/verseClips'

let surahsCache: Surah[] | null = null
let recitersCache: Reciter[] | null = null
let wordSearchIndex: WordSearchIndex | null = null
let wordSearchIndexPromise: Promise<WordSearchIndex> | null = null
let searchLexicon: WordSearchLexicon | null = null
let searchLexiconPromise: Promise<WordSearchLexicon> | null = null
/** Per-surah content in each reading — reopening a chapter must not re-scan sql.js. */
let renderedIn: TranslationEdition = 'saheeh'
const surahContentCaches: Record<Riwaya, Map<number, SurahContent>> = { hafs: new Map(), duri: new Map() }
/** The reading the book is written in: the chosen reciter's. */
let writtenRiwaya: Riwaya = 'hafs'

export function riwaya(): Riwaya {
  return writtenRiwaya
}

/** Writes the book in [reciterId]'s reading, words and face together; true when that changed it. */
export function writeForReciter(reciterId: number): boolean {
  const next = reciters().find((reciter) => reciter.id === reciterId)?.riwaya ?? 'hafs'
  if (next === writtenRiwaya) return false
  writtenRiwaya = next
  document.documentElement.dataset.riwaya = next
  return true
}
/** Per-reciter+surah timing segments (raw); PreparedTimings are built lazily. */
const timingsCache = new Map<string, Map<number, Segment[]>>()
/** Surah → ayah → segments; `joins` lists the verses he runs into the next, as "surah:ayah" or
 * "surah:ayah:met:end": the sound the two meet on, in ms of the first one's file (Android VerseJoins.Join). */
type TimingCorpus = Record<string, Record<string, number[][]>> & { joins?: string[] }
const timingCorpora = new Map<number, TimingCorpus>()
/** [metMs]: from the first moment of the sound the two verses meet on to the end of the first one's file. */
export interface VerseJoin { metMs: [number, number] | null }
const verseJoins = new Map<number, Map<string, VerseJoin>>()
const timingCorpusLoads = new Map<number, Promise<void>>()

export async function ensureReady(
  onProgress?: (p: LoadProgress) => void,
): Promise<void> {
  await openDatabase(undefined, onProgress)
  installVerseClipFetch(verseClip)
  rangeSourcedSlugs = new Map(reciters().filter((r) => r.rangeSourced).map((r) => [r.id, r.slug]))
  // Before playback or a download can read a stale cut (or write a fresh one only to lose it).
  await dropStaleVerseClips(verseClipFingerprints())
}

/** Range-sourced reciters by id, known once [ensureReady] has opened the database. */
let rangeSourcedSlugs = new Map<number, string>()

export function surahs(): Surah[] {
  if (surahsCache) return surahsCache
  surahsCache = queryAll(
    'SELECT id, name_arabic, name_transliteration, name_translation, revelation_place, ayah_count FROM surahs ORDER BY id',
    [],
    (r) => ({
      id: Number(r.id),
      nameArabic: String(r.name_arabic),
      nameTransliteration: typesetEnglishName(String(r.name_transliteration)),
      nameTranslation: String(r.name_translation),
      revelationPlace: String(r.revelation_place),
      ayahCount: Number(r.ayah_count),
    }),
  )
  return surahsCache
}

export function reciters(): Reciter[] {
  if (recitersCache) return recitersCache
  recitersCache = queryAll(
    `SELECT id, slug, name, style, has_timings, riwaya,
            (SELECT source_url FROM audio_clips WHERE reciter_id = reciters.id LIMIT 1) AS clip_source
     FROM reciters ORDER BY id`,
    [],
    (r) => ({
      id: Number(r.id),
      slug: String(r.slug),
      name: String(r.name),
      style: String(r.style),
      hasTimings: Number(r.has_timings) === 1,
      rangeSourced: r.clip_source != null,
      sourceHost: r.clip_source != null ? audioSourceHost(String(r.clip_source)) : 'everyayah.com',
      riwaya: String(r.riwaya) as Riwaya,
    }),
  )
  return recitersCache
}

let verseClipsCache: Map<string, VerseClip> | null = null

/** Where a range-sourced reciter's verse lives in its surah recording, if it is one. */
export function verseClip(ref: VerseClipRef): VerseClip | undefined {
  return verseClips().get(`${ref.slug}/${ref.surah}:${ref.ayah}`)
}

/** One fingerprint per range-sourced reciter slug over all its verse ranges. */
function verseClipFingerprints(): Map<string, string> {
  const bySlug = new Map<string, [string, VerseClip][]>()
  for (const [key, clip] of verseClips()) {
    const slug = key.slice(0, key.indexOf('/'))
    let rows = bySlug.get(slug)
    if (!rows) bySlug.set(slug, (rows = []))
    rows.push([key, clip])
  }
  return new Map([...bySlug].map(([slug, rows]) => [slug, verseClipFingerprint(rows)]))
}

function verseClips(): Map<string, VerseClip> {
  if (!verseClipsCache) {
    verseClipsCache = new Map()
    for (const [key, clip] of queryAll(
      `SELECT r.slug, c.surah_id, c.ayah_number, c.source_url, c.source_bytes,
              c.start_byte, c.end_byte, c.lead_bytes, c.trim_samples
       FROM audio_clips c JOIN reciters r ON r.id = c.reciter_id`,
      [],
      (r): [string, VerseClip] => [
        `${String(r.slug)}/${Number(r.surah_id)}:${Number(r.ayah_number)}`,
        {
          sourceUrl: String(r.source_url),
          sourceBytes: Number(r.source_bytes),
          startByte: Number(r.start_byte),
          endByte: Number(r.end_byte),
          leadBytes: Number(r.lead_bytes),
          trimSamples: Number(r.trim_samples),
        },
      ],
    )) {
      verseClipsCache.set(key, clip)
    }
  }
  return verseClipsCache
}

export function surahContent(surahId: number): SurahContent {
  const surahContentCache = surahContentCaches[writtenRiwaya]
  const cached = surahContentCache.get(surahId)
  if (cached) return cached

  const surah = surahs().find((s) => s.id === surahId)
  if (!surah) throw new Error(`Unknown surah ${surahId}`)

  const wordsByAyah = new Map<number, Word[]>()
  const ownEnglish = readingEnglish.words(writtenRiwaya)
  queryAll(
    `SELECT w.ayah_number, w.position, w.arabic AS hafs, COALESCE(r.arabic, w.arabic) AS arabic
     FROM words w
     LEFT JOIN riwaya_words r ON r.riwaya = ? AND r.surah_id = w.surah_id
       AND r.ayah_number = w.ayah_number AND r.position = w.position
     WHERE w.surah_id = ? ORDER BY w.ayah_number, w.position`,
    [writtenRiwaya, surahId],
    (r) => {
      const ayah = Number(r.ayah_number)
      const position = Number(r.position)
      const runtime = runtimeMushafCache?.word(surahId, ayah, position)
      const list = wordsByAyah.get(ayah) ?? []
      const hafsTranslation = typesetEnglishName(runtime?.translation_en ?? '')
      const own = runtime && ownEnglish.get(`${surahId}:${ayah}:${position}`)
      list.push({
        position,
        arabic: String(r.arabic),
        ...(r.arabic === r.hafs ? null : { hafs: String(r.hafs) }),
        ...(own ? { translation: typesetEnglishName(own), hafsTranslation } : { translation: hafsTranslation }),
        transliteration: riwayaLatin(String(r.hafs), String(r.arabic), runtime?.transliteration ?? '', position === 1),
      })
      wordsByAyah.set(ayah, list)
      return null
    },
  )

  const ayahs: Ayah[] = queryAll(
    'SELECT ayah_number, text_uthmani, translation_en FROM ayahs WHERE surah_id = ? ORDER BY ayah_number',
    [surahId],
    (r) => {
      const n = Number(r.ayah_number)
      return {
        surahId,
        number: n,
        text: writtenRiwaya === 'hafs' ? String(r.text_uthmani)
          : (wordsByAyah.get(n) ?? []).map((word) => word.arabic).filter(Boolean).join(' '),
        translation: String(r.translation_en),
        page: runtimeMushafCache?.word(surahId, n, 1)?.ayah_page ?? 0,
        words: wordsByAyah.get(n) ?? [],
      }
    },
  )
  // Typeset for display; a quotation that runs on into the next verse stays open.
  ayahs.forEach((ayah, i) => {
    ayah.translation = typesetEnglish(ayah.translation, quoteContinuesInto(ayahs[i + 1]?.translation))
  })

  const verses = translationOf(renderedIn)?.verses(surahId)
  if (verses?.size) ayahs.forEach((ayah) => { ayah.rendering = verses.get(ayah.number) })
  const content: SurahContent = { surah, ayahs, ...(verses?.size ? { renderedBy: renderedIn } : null) }
  surahContentCache.set(surahId, content)
  return content
}

/** The words' own English as one line, for the English Mushaf: Hafs's for every voice (Android `forEachGlossVerse`). */
export function glossLine(words: readonly Word[]): string {
  return lyricizeEnglishGlosses(words.map((word) => word.hafsTranslation ?? word.translation), words.map((word) => word.hafs ?? word.arabic))
    .filter((word) => word.trim() !== '').join(' ')
}

/** The dictionary heads of a verse's words, '' where the morphology has none. */
export function wordLemmas(surahId: number, ayah: number, count: number): string[] {
  const lemmas = Array.from({ length: count }, () => '')
  queryAll('SELECT position, lemma FROM word_morphology WHERE surah_id = ? AND ayah_number = ?', [surahId, ayah], (r) => {
    const at = Number(r.position) - 1
    if (at >= 0 && at < count) lemmas[at] = String(r.lemma)
    return null
  })
  return lemmas
}

/** Materialize every chapter a little at a time during startup idle periods. */
export async function preloadAllSurahContent(preferredSurahId?: number): Promise<void> {
  const allSurahs = surahs()

  const ids = allSurahs.map((s) => s.id)
  if (preferredSurahId != null && ids.includes(preferredSurahId)) {
    ids.splice(ids.indexOf(preferredSurahId), 1)
    ids.unshift(preferredSurahId)
  }

  for (const id of ids) {
    if (surahContentCaches[writtenRiwaya].has(id)) continue
    await new Promise<void>((resolve) => {
      const run = () => {
        surahContent(id)
        resolve()
      }
      const ric = (
        globalThis as unknown as {
          requestIdleCallback?: (cb: () => void, opts?: { timeout: number }) => number
        }
      ).requestIdleCallback
      if (typeof ric === 'function') ric(run, { timeout: 1_500 })
      else setTimeout(run, 0)
    })
  }
}

export function parseSegments(raw: string): Segment[] {
  try {
    return mapSegments(JSON.parse(raw) as number[][])
  } catch {
    return []
  }
}

function mapSegments(rows: number[][]): Segment[] {
  return rows
    .filter((row) => row.length >= 3)
    .map((row) => ({
      position: Number(row[0]),
      startMs: Number(row[1]),
      endMs: Number(row[2]),
    }))
    .sort((a, b) => a.startMs - b.startMs)
}

/** Fetch one reciter's corpus only when the reader needs highlighting. */
export function ensureTimings(reciterId: number): Promise<void> {
  if (timingCorpora.has(reciterId)) return Promise.resolve()
  const pending = timingCorpusLoads.get(reciterId)
  if (pending) return pending

  const load = fetch(assetUrl(`timings/${reciterId}.json`))
    .then((response) => {
      if (!response.ok) throw new Error(`Timing corpus ${reciterId}: HTTP ${response.status}`)
      return response.json() as Promise<TimingCorpus>
    })
    .then((corpus) => {
      if (!corpus || typeof corpus !== 'object' || Array.isArray(corpus)) {
        throw new Error(`Timing corpus ${reciterId} is invalid`)
      }
      timingCorpora.set(reciterId, corpus)
      verseJoins.set(reciterId, new Map((corpus.joins ?? []).map((join) => {
        const [surah, ayah, met, end] = join.split(':')
        return [`${surah}:${ayah}`, { metMs: end ? [Number(met), Number(end)] : null }]
      })))
      for (const key of timingsCache.keys()) {
        if (key.startsWith(`${reciterId}:`)) timingsCache.delete(key)
      }
    })
    .catch((error) => {
      timingCorpusLoads.delete(reciterId)
      throw error
    })
  timingCorpusLoads.set(reciterId, load)
  return load
}

/** How [reciterId] carries the end of this verse into the next, or null where he stops (Android VerseJoins). */
export function verseJoin(reciterId: number, surahId: number, ayah: number): VerseJoin | null {
  return verseJoins.get(reciterId)?.get(`${surahId}:${ayah}`) ?? null
}

export function timings(reciterId: number, surahId: number): Map<number, Segment[]> {
  const key = `${reciterId}:${surahId}`
  const cached = timingsCache.get(key)
  if (cached) return cached

  const map = new Map<number, Segment[]>()
  const rows = timingCorpora.get(reciterId)?.[String(surahId)] ?? {}
  const slug = rangeSourcedSlugs.get(reciterId)
  for (const [ayah, segments] of Object.entries(rows)) {
    const mapped = mapSegments(segments)
    // The browser hears a range-sourced verse after its silenced head (verseClips.ts).
    const clip = slug ? verseClip({ slug, surah: surahId, ayah: Number(ayah) }) : undefined
    const headMs = clip ? verseClipHeadMs(clip) : 0
    map.set(Number(ayah), headMs === 0 ? mapped
      : mapped.map((s) => ({ ...s, startMs: s.startMs + headMs, endMs: s.endMs + headMs })))
  }
  timingsCache.set(key, map)
  return map
}

export function wordMorphology(
  surahId: number,
  ayah: number,
  position: number,
): WordMorphology | null {
  return queryOne(
    `SELECT surah_id, ayah_number, position, root, lemma, pos, features
     FROM word_morphology
     WHERE surah_id = ? AND ayah_number = ? AND position = ?`,
    [surahId, ayah, position],
    (r) => ({
      surahId: Number(r.surah_id),
      ayahNumber: Number(r.ayah_number),
      position: Number(r.position),
      root: String(r.root),
      lemma: String(r.lemma),
      pos: String(r.pos),
      features: String(r.features),
    }),
  )
}

/** Code-unit string order — what SQLite's default collation gives us. */
function compareRaw(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0
}

export function rootSummary(root: string): RootSummary | null {
  const countRow = queryOne(
    'SELECT occurrence_count FROM roots WHERE root = ?',
    [root],
    (r) => Number(r.occurrence_count),
  )
  if (countRow == null) return null

  const occurrences: RootOccurrence[] = queryAll(
    `SELECT o.surah_id, o.ayah_number, o.position,
            w.arabic, w.translation_en, s.name_transliteration
     FROM root_occurrences o
     JOIN words w ON w.surah_id = o.surah_id AND w.ayah_number = o.ayah_number AND w.position = o.position
     JOIN surahs s ON s.id = o.surah_id
     WHERE o.root = ?
     ORDER BY o.surah_id, o.ayah_number, o.position`,
    [root],
    (r) => ({
      surahId: Number(r.surah_id),
      ayahNumber: Number(r.ayah_number),
      position: Number(r.position),
      arabic: String(r.arabic),
      translation: typesetEnglishName(runtimeMushafCache?.word(
        Number(r.surah_id), Number(r.ayah_number), Number(r.position),
      )?.translation_en ?? String(r.translation_en)),
      surahNameTransliteration: typesetEnglishName(String(r.name_transliteration)),
    }),
  )

  // Every rendering of every form under this root: the counts add up to the
  // form's frequency, and they elect its English gloss. Rows come back
  // ungrouped so each word's gloss can be overlaid from the runtime cache;
  // pickLemmaGloss pools the single votes by normalized key, which is what
  // the former GROUP BY translation_en did in SQL.
  const renderings = queryAll(
    `SELECT m.lemma, m.pos, m.surah_id, m.ayah_number, m.position
     FROM word_morphology m
     JOIN words w ON w.surah_id = m.surah_id AND w.ayah_number = m.ayah_number AND w.position = m.position
     WHERE m.root = ? AND m.lemma <> ''`,
    [root],
    (r) => ({
      lemma: String(r.lemma),
      pos: String(r.pos),
      vote: {
        translation: runtimeMushafCache?.word(
          Number(r.surah_id), Number(r.ayah_number), Number(r.position),
        )?.translation_en ?? '',
        count: 1,
      },
    }),
  )
  const forms = new Map<string, { lemma: string; pos: string; votes: GlossVote[] }>()
  for (const rendering of renderings) {
    const key = `${rendering.lemma}\u0000${rendering.pos}`
    const form = forms.get(key)
    if (form) form.votes.push(rendering.vote)
    else forms.set(key, { lemma: rendering.lemma, pos: rendering.pos, votes: [rendering.vote] })
  }
  const lemmas: RootLemmaSummary[] = [...forms.values()]
    .map((form) => ({
      lemma: form.lemma,
      pos: form.pos,
      occurrenceCount: form.votes.reduce((total, vote) => total + vote.count, 0),
      gloss: pickLemmaGloss(form.votes),
    }))
    // Code-unit order, matching SQLite's BINARY collation and Android.
    .sort(
      (a, b) =>
        b.occurrenceCount - a.occurrenceCount ||
        compareRaw(a.lemma, b.lemma) ||
        compareRaw(a.pos, b.pos),
    )

  return { root, occurrenceCount: countRow, occurrences, lemmas }
}

/**
 * Build the Quran-wide word-search index without a words⋈ayahs JOIN.
 *
 * Ayah text/translation and surah names are loaded once and shared by
 * reference across every word in that ayah — much cheaper than sql.js
 * duplicating those strings on ~77k joined rows (Android builds on IO;
 * web must stay responsive on the main thread).
 */
function buildWordSearchIndex(): WordSearchIndex {
  const ayahMeta = new Map<string, { text: string; translation: string }>()
  queryAll(
    'SELECT surah_id, ayah_number, text_uthmani, translation_en FROM ayahs',
    [],
    (r) => {
      ayahMeta.set(`${Number(r.surah_id)}:${Number(r.ayah_number)}`, {
        text: String(r.text_uthmani),
        // Shown alone in a result, so an open quotation is closed.
        translation: typesetEnglish(String(r.translation_en)),
      })
      return null
    },
  )

  const surahNames = new Map<number, { en: string; ar: string }>()
  for (const s of surahs()) {
    surahNames.set(s.id, { en: s.nameTransliteration, ar: s.nameArabic })
  }

  const index = new WordSearchIndex()
  queryAll(
    `SELECT w.surah_id, w.ayah_number, w.position, w.arabic, w.translation_en,
            w.transliteration, COALESCE(m.root, '') AS root
     FROM words w
     LEFT JOIN word_morphology m
       ON m.surah_id = w.surah_id AND m.ayah_number = w.ayah_number AND m.position = w.position
     ORDER BY w.surah_id, w.ayah_number, w.position`,
    [],
    (r) => {
      const surahId = Number(r.surah_id)
      const ayahNumber = Number(r.ayah_number)
      const position = Number(r.position)
      const arabic = String(r.arabic)
      const runtime = runtimeMushafCache?.word(surahId, ayahNumber, position)
      const translation = runtime?.translation_en ?? String(r.translation_en)
      const transliteration = runtime?.transliteration ?? String(r.transliteration)
      const meta = ayahMeta.get(`${surahId}:${ayahNumber}`)
      const names = surahNames.get(surahId)
      index.add({
        surahId,
        ayahNumber,
        position,
        arabic,
        translation,
        transliteration,
        root: String(r.root),
        // Shared string refs — one ayah text object for every word in it.
        ayahText: meta?.text ?? '',
        ayahTranslation: meta?.translation ?? '',
        surahNameTransliteration: names?.en ?? '',
        surahNameArabic: names?.ar ?? '',
      })
      return null
    },
  )
  return index
}

interface SearchConceptAsset {
  version: number
  sourceCommit: string
  thesaurusSha256: string
  concepts: {
    n: string
    p: string[]
    s: string[]
    c: string
    d: string
    a: number[]
  }[]
  thesaurus: Record<string, [string, number][]>
}

/** Load the attributed concept and thesaurus index only when search first needs it. */
export function warmSearchConcepts(): Promise<WordSearchLexicon> {
  if (searchLexicon) return Promise.resolve(searchLexicon)
  if (searchLexiconPromise) return searchLexiconPromise
  searchLexiconPromise = fetch(assetUrl('search_concepts.json'))
    .then((response) => {
      if (!response.ok) throw new Error(`Concept search asset: HTTP ${response.status}`)
      return response.json() as Promise<SearchConceptAsset>
    })
    .then((asset) => {
      if (
        asset.version !== 2 ||
        asset.sourceCommit !== 'cb3852b127bfdda6668c5eec9e5c1d9cdcde3810' ||
        asset.thesaurusSha256 !==
          '38b16326159f51853626b7d24a44c453fa88ab33f06fce5ec8fc5996d1c2be93'
      ) {
        throw new Error(`Unsupported concept search asset ${asset.version}/${asset.sourceCommit}`)
      }
      searchLexicon = new WordSearchLexicon(
        asset.concepts.map((concept) => ({
          name: concept.n,
          primaryTerms: concept.p,
          secondaryTerms: concept.s,
          category: concept.c,
          domain: concept.d,
          ayahKeys: concept.a,
        })),
        Object.entries(asset.thesaurus).map(([query, related]) => [
          query,
          related.map(([text, distance]) => ({ text, distance })),
        ]),
      )
      return searchLexicon
    })
    .catch(() => {
      searchLexiconPromise = null
      return new WordSearchLexicon()
    })
  return searchLexiconPromise
}

function wordSearchIndexRows(): WordSearchIndex {
  if (wordSearchIndex) return wordSearchIndex
  wordSearchIndex = buildWordSearchIndex()
  return wordSearchIndex
}

/** The verses are read in [edition] from here on, as far as it is downloaded now. */
export function renderIn(edition: TranslationEdition): void {
  renderedIn = edition
  Object.values(surahContentCaches).forEach((cache) => cache.clear())
}

/** [changed]'s own English arrived or was withdrawn; the search index and the English Mushaf do not use it. */
export function invalidateReading(changed: Riwaya): void {
  surahContentCaches[changed].clear()
}

/** Drop views that embed runtime word content after an atomic cache update. */
export function invalidateRuntimeMushafViews(): void {
  Object.values(surahContentCaches).forEach((cache) => cache.clear())
  wordSearchIndex = null
  wordSearchIndexPromise = null
}

/**
 * Build the word-search index on demand after the user starts a word query.
 * It is intentionally not warmed at boot: chapter taps take priority over a
 * full-Quran scan. Safe to call repeatedly; concurrent callers share a build
 * promise.
 */
export function warmWordSearchIndex(): Promise<WordSearchIndex> {
  if (wordSearchIndex) return Promise.resolve(wordSearchIndex)
  if (wordSearchIndexPromise) return wordSearchIndexPromise
  wordSearchIndexPromise = new Promise((resolve) => {
    // Let the loading ink paint, then honor the active query immediately.
    setTimeout(() => {
      try {
        resolve(wordSearchIndexRows())
      } catch {
        wordSearchIndexPromise = null
        resolve(new WordSearchIndex())
      }
    }, 0)
  })
  return wordSearchIndexPromise
}

/**
 * Quran-wide word search for the cover sheet. Blank / too-short /
 * `surah:ayah` queries yield an empty list (caller should gate with
 * `shouldRunWordSearch`).
 */
export function searchWords(
  query: string,
  sources?: WordSearchSources,
): WordSearchHit[] {
  if (!shouldRunWordSearch(query)) return []
  return matchWordSearch(
    wordSearchIndexRows(),
    query,
    WORD_SEARCH_MAX_HITS,
    searchLexicon ?? undefined,
    sources,
  )
}

/**
 * Async cover-sheet search — yields during the scan and honours cancellation
 * so rapid typing does not stack main-thread work (Android `collectLatest`).
 */
export async function searchWordsAsync(
  query: string,
  isCancelled: () => boolean = () => false,
  sources?: WordSearchSources,
): Promise<WordSearchHit[]> {
  if (!shouldRunWordSearch(query)) return []
  const [index, lexicon] = await Promise.all([warmWordSearchIndex(), warmSearchConcepts()])
  if (isCancelled()) return []
  return matchWordSearchAsync(
    index,
    query,
    WORD_SEARCH_MAX_HITS,
    isCancelled,
    lexicon,
    sources,
  )
}

export const QuranRepository = {
  ensureReady,
  surahs,
  reciters,
  riwaya,
  writeForReciter,
  surahContent,
  glossLine,
  wordLemmas,
  preloadAllSurahContent,
  ensureTimings,
  timings,
  verseJoin,
  parseSegments,
  wordMorphology,
  rootSummary,
  searchWords,
  searchWordsAsync,
  renderIn,
  invalidateReading,
  invalidateRuntimeMushafViews,
  warmWordSearchIndex,
  warmSearchConcepts,
}

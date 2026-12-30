/**
 * The scholars' commentaries — Android `TafsirRepository`. While the whole of one is on its way,
 * the pages around the verse being read are fetched by themselves and held in memory: only the
 * synced copy may be kept.
 */
import { QF_CONTENT_BASE_URL, array, fetchContent, object, string } from './runtimeMushaf'
import { IndexedTextStore, QfTextCache, type TextStore } from './qfText'
import {
  TAFSIR_PAGE_VERSES,
  TAFSIR_SOURCES,
  tafsirPassage,
  tafsirSource,
  tafsirStream,
  type TafsirEdition,
  type TafsirPassage,
  type TafsirStream,
} from '../shared/Tafsir'

const MIN_PASSAGES = 1_000

export interface TafsirPlace {
  surahId: number
  ayahCount: number
  ayah: number
}

export class TafsirCache extends QfTextCache {
  /** The verse being read; null while this one is not asked for. */
  private place: TafsirPlace | null = null
  private stream: TafsirStream | null = null
  private reading = false
  /** Whether this browser's own copy has been looked for. */
  private known = false

  constructor(
    readonly edition: TafsirEdition,
    baseUrl: string,
    store: TextStore,
    fetchImpl?: typeof fetch,
    now?: () => number,
    minimumPassages = MIN_PASSAGES,
  ) {
    super(`tafsirs:${tafsirSource(edition).resourceId}`, baseUrl, store, fetchImpl, now, minimumPassages)
  }

  /** The chapter's passages by the last verse each explains, the one it is set under. */
  passages(surahId: number): Map<number, TafsirPassage> {
    const found = new Map<number, TafsirPassage>()
    if (!this.downloaded) {
      if (this.stream?.surahId === surahId) for (const passage of this.stream.passages()) found.set(passage.toAyah, passage)
      return found
    }
    for (const row of this.rows(surahId)) {
      const passage = tafsirPassage(this.edition, row)
      if (passage) found.set(passage.toAyah, passage)
    }
    return found
  }

  /** The reader has come to [place], and reads this one there. */
  async near(place: TafsirPlace | null): Promise<void> {
    this.place = place
    if (this.reading) return
    this.reading = true
    try {
      await this.readAround()
    } catch (error) {
      // The whole work's own sync keeps trying; the next verse or connection tries here.
      console.warn(`[${this.resource}] page failed`, error)
    } finally {
      this.reading = false
    }
  }

  override refreshIfNeeded(wanted: boolean): Promise<void> {
    this.known = true
    const whole = super.refreshIfNeeded(wanted)
    void this.near(this.place)
    return whole
  }

  override async clear(): Promise<void> {
    this.place = null
    this.stream = null
    await super.clear()
  }

  /** Reads page by page until the place, which may move meanwhile, has what it needs. */
  private async readAround(): Promise<void> {
    while (this.known && this.place && !this.downloaded) {
      const { surahId, ayahCount, ayah } = this.place
      if (this.stream?.surahId !== surahId) this.stream = tafsirStream(this.edition, surahId, ayahCount)
      const stream = this.stream
      const page = stream?.next(ayah)
      if (!stream || page == null) return
      const path = `/api/v4/tafsirs/${tafsirSource(this.edition).resourceId}/by_chapter/${surahId}?page=${page}&per_page=${TAFSIR_PAGE_VERSES}`
      const rows = array(object(await fetchContent(this.baseUrl, path, this.fetchImpl)).tafsirs).map(object)
        .map((row) => [string(row.verse_key, 'verse_key').split(':').map(Number), String(row.text ?? '')] as const)
      if (rows.some(([[surah]]) => surah !== surahId)) throw new Error('Unexpected tafsir row')
      if (this.stream !== stream || this.downloaded) continue
      stream.add(page, rows.map(([[, verse]]) => verse), rows.map(([, text]) => text))
      this.notify()
    }
  }
}

const caches = new Map(TAFSIR_SOURCES.map(({ edition, resourceId }) => [edition, new TafsirCache(
  edition, QF_CONTENT_BASE_URL,
  new IndexedTextStore(`beautiful-quran-qf-tafsir-${edition === 'ibn_kathir' ? '' : `${resourceId}-`}v1`),
)]))

export const tafsirOf = (edition: TafsirEdition): TafsirCache => caches.get(edition)!

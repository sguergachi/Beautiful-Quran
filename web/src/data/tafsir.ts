/**
 * The scholars' commentaries, kept in this browser through QF Content Sync — Android
 * `TafsirRepository`. Each has its own checkpoint and database, so neither another nor the
 * reader's words can hold it up or empty it.
 */
import {
  AccessRevoked,
  MAX_CATCH_UP_PAGES,
  QF_CONTENT_BASE_URL,
  RETRY_DELAYS_MS,
  ResyncRequired,
  array,
  fetchContent,
  integer,
  object,
  refreshDue,
  relativePath,
  string,
} from './runtimeMushaf'
import { TAFSIR_SOURCES, tafsirPassage, tafsirSource, type TafsirEdition, type TafsirPassage } from '../shared/Tafsir'

const MIN_PASSAGES = 1_000

/** A row that has text; the source also lists the verses a neighbour's text covers. */
interface TafsirRow {
  id: number
  verseKey: string
  verseId: number
  startVerseId: number
  endVerseId: number
  html: string
}

export interface StoredTafsir {
  id: 1
  token: string
  updatedAtMs: number
  rows: TafsirRow[]
}

export interface TafsirStore {
  get(): Promise<StoredTafsir | null>
  put(value: StoredTafsir): Promise<void>
  clear(): Promise<void>
}

class IndexedTafsirStore implements TafsirStore {
  constructor(private readonly name: string) {}
  get() {
    return this.run<StoredTafsir | null>('readonly', (store) => store.get(1)).then((value) => value ?? null)
  }
  async put(value: StoredTafsir) {
    await this.run('readwrite', (store) => store.put(value))
  }
  async clear() {
    await this.run('readwrite', (store) => store.clear())
  }

  private async run<T>(mode: IDBTransactionMode, action: (store: IDBObjectStore) => IDBRequest): Promise<T> {
    const db = await new Promise<IDBDatabase>((resolve, reject) => {
      const request = indexedDB.open(this.name, 1)
      request.onupgradeneeded = () => request.result.createObjectStore('resources', { keyPath: 'id' })
      request.onsuccess = () => resolve(request.result)
      request.onerror = () => reject(request.error)
    })
    try {
      return await new Promise<T>((resolve, reject) => {
        const transaction = db.transaction('resources', mode)
        const request = action(transaction.objectStore('resources'))
        transaction.oncomplete = () => resolve(request.result as T)
        transaction.onerror = () => reject(transaction.error)
        transaction.onabort = () => reject(transaction.error)
      })
    } finally {
      db.close()
    }
  }
}

export class TafsirCache {
  private state: StoredTafsir | null = null
  private inFlight: Promise<void> | null = null
  private opened = false
  private retry: { timer: number | null; attempt: number } = { timer: null, attempt: 0 }
  /** Moves when access is withdrawn, so a sync already running cannot save what was cleared. */
  private generation = 0
  private readonly listeners = new Set<() => void>()

  private readonly resource: string

  constructor(
    readonly edition: TafsirEdition,
    private readonly baseUrl: string,
    private readonly store: TafsirStore,
    private readonly fetchImpl: typeof fetch = (input, init) => fetch(input, init),
    private readonly now: () => number = Date.now,
    private readonly minimumPassages = MIN_PASSAGES,
  ) {
    this.resource = `tafsirs:${tafsirSource(edition).resourceId}`
  }

  get downloaded() {
    return this.state != null
  }

  /** Called when the stored commentary changes. */
  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  /** [wanted]: chosen and switched on. Nothing is downloaded before that. */
  async restore(wanted: boolean): Promise<void> {
    this.state = await this.store.get().catch(() => null)
    if (this.state) this.notify()
    await this.refreshIfNeeded(wanted)
  }

  /**
   * Launch, connectivity and switch hook: syncs a copy that is missing or six days old.
   * One already here keeps up to date while switched off, as its licence asks.
   */
  refreshIfNeeded(wanted: boolean): Promise<void> {
    if (!this.state && !wanted && !this.opened) return Promise.resolve()
    this.retry.attempt = 0
    return this.refresh()
  }

  /** Opened on the tafsir page, which asks for it as plainly as choosing it does. */
  open(): Promise<void> {
    this.opened = true
    return this.refreshIfNeeded(true)
  }

  /** The chapter's passages by the last verse each explains, the one it is set under. */
  passages(surahId: number): Map<number, TafsirPassage> {
    const found = new Map<number, TafsirPassage>()
    for (const row of this.state?.rows ?? []) {
      if (!row.verseKey.startsWith(`${surahId}:`)) continue
      const passage = tafsirPassage(this.edition, row)
      if (passage) found.set(passage.toAyah, passage)
    }
    return found
  }

  async clear(): Promise<void> {
    this.generation += 1
    this.state = null
    this.notify()
    await this.store.clear().catch(() => undefined)
  }

  private refresh(): Promise<void> {
    if (this.inFlight) return this.inFlight
    if (this.state && !refreshDue(this.state.updatedAtMs, this.now())) return Promise.resolve()
    if (this.retry.timer != null) window.clearTimeout(this.retry.timer)
    this.retry.timer = null
    this.inFlight = this.sync().catch(async (error: unknown) => {
      console.warn('[tafsir] refresh failed', error)
      if (error instanceof AccessRevoked) {
        await this.clear()
      } else if (typeof window !== 'undefined' && this.retry.attempt < RETRY_DELAYS_MS.length) {
        this.retry.timer = window.setTimeout(() => void this.refresh(), RETRY_DELAYS_MS[this.retry.attempt++])
      }
    }).finally(() => {
      this.inFlight = null
    })
    return this.inFlight
  }

  private async sync(): Promise<void> {
    const generation = this.generation
    let next: StoredTafsir
    try {
      next = await this.exchange(this.state)
    } catch (error) {
      if (!(error instanceof ResyncRequired) || !this.state) throw error
      next = await this.exchange(null)
    }
    if (next.rows.length < this.minimumPassages) throw new Error('QF tafsir is incomplete')
    if (generation !== this.generation) return
    await this.store.put(next)
    if (generation !== this.generation) return void await this.store.clear()
    this.state = next
    this.notify()
  }

  private async exchange(previous: StoredTafsir | null): Promise<StoredTafsir> {
    let rows = new Map((previous?.rows ?? []).map((row) => [row.id, row]))
    const checkpoint = previous ? `sync_token=${encodeURIComponent(previous.token)}` : 'bootstrap=true'
    let path = `/api/v4/resources/sync?${checkpoint}&resources=${encodeURIComponent(this.resource)}`
    for (let page = 0; page < 100; page += 1) {
      if (page >= MAX_CATCH_UP_PAGES && previous) throw new ResyncRequired()
      const sync = object(object(await this.get(path)).sync)
      for (const mutation of array(sync.mutations).map(object)) {
        this.requireOwn(mutation)
        const type = String(mutation.type)
        if (type === 'RESOURCE_CREATE' || type === 'RESOURCE_INVALIDATE') {
          const snapshot = object(await this.get(relativePath(mutation.snapshot_url)))
          this.requireOwn(snapshot)
          if (snapshot.schema_version !== 1) throw new Error('Unsupported QF snapshot schema')
          rows = new Map()
          for (const record of array(snapshot.records)) put(rows, object(record))
        } else if (type === 'RESOURCE_DELETE') rows.clear()
        else if (type === 'ROW_CREATE' || type === 'ROW_UPDATE') put(rows, object(mutation.data))
        else if (type === 'ROW_DELETE') rows.delete(Number(mutation.record_key))
        else if (type !== 'RESOURCE_UPDATE') throw new Error('Unsupported Content Sync mutation')
      }
      if (sync.next_page_url == null) {
        const token = string(sync.next_sync_token, 'next_sync_token')
        if (!token) throw new Error('Content Sync response has no final checkpoint')
        return { id: 1, token, updatedAtMs: this.now(), rows: [...rows.values()] }
      }
      path = relativePath(sync.next_page_url)
    }
    throw new Error('Content Sync exceeded page limit')
  }

  private get(path: string): Promise<unknown> {
    return fetchContent(this.baseUrl, path, this.fetchImpl)
  }

  private requireOwn(value: Record<string, unknown>) {
    if (`${value.resource_group}:${value.resource_id}` !== this.resource) throw new Error('Unexpected QF resource')
  }

  private notify() {
    for (const listener of this.listeners) listener()
  }
}

function put(rows: Map<number, TafsirRow>, record: Record<string, unknown>) {
  const id = integer(record.id, 'id')
  if (typeof record.text !== 'string' || !record.text.trim()) {
    rows.delete(id)
    return
  }
  rows.set(id, {
    id,
    verseKey: string(record.verse_key, 'verse_key'),
    verseId: integer(record.verse_id, 'verse_id'),
    startVerseId: integer(record.start_verse_id, 'start_verse_id'),
    endVerseId: integer(record.end_verse_id, 'end_verse_id'),
    html: record.text,
  })
}

const caches = TAFSIR_SOURCES.map(({ edition, resourceId }) => new TafsirCache(
  edition, QF_CONTENT_BASE_URL,
  new IndexedTafsirStore(`beautiful-quran-qf-tafsir-${edition === 'ibn_kathir' ? '' : `${resourceId}-`}v1`),
))

interface Choice { tafsirEnabled: boolean; tafsirEdition: TafsirEdition }
const wanted = (cache: TafsirCache, choice: Choice) => choice.tafsirEnabled && choice.tafsirEdition === cache.edition

/** Every scholar's, of which the reader's [Choice] is the one to download. */
export const tafsirs = {
  of: (edition: TafsirEdition) => caches.find((cache) => cache.edition === edition) ?? caches[0],
  subscribe: (listener: () => void) => { for (const cache of caches) cache.subscribe(listener) },
  restore: (choice: Choice) => { for (const cache of caches) void cache.restore(wanted(cache, choice)) },
  refreshIfNeeded: (choice: Choice) => { for (const cache of caches) void cache.refreshIfNeeded(wanted(cache, choice)) },
  clear: () => { for (const cache of caches) void cache.clear() },
}

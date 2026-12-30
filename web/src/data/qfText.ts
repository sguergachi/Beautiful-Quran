/**
 * One whole work a reader can download, a tafsir or a translation, kept in this browser — Android
 * `QfTextRepository`. Our Worker cuts it into parts named by their content (worker/src/texts.mjs).
 * They are downloaded from the verse in hand outward, each is saved as it lands, and none is asked
 * for twice: a download cut short goes on from there, and a later copy brings only what changed.
 */
import {
  AccessRevoked,
  ServerFailure,
  array,
  fetchContent,
  integer,
  object,
  refreshDue,
  string,
} from './runtimeMushaf'
import { textPartsNearest } from '../shared/TextParts'

/** The last again and again, for as long as the work is wanted. */
const RETRY_DELAYS_MS = [2_000, 5_000, 15_000, 60_000, 5 * 60_000]

/** A row that has text; the source also lists the verses a neighbour's text covers. */
export interface TextRow {
  verseKey: string
  verseId: number
  startVerseId: number
  endVerseId: number
  html: string
}

/** The whole copy last completed: the parts it is made of, in order. */
export interface TextCopy {
  id: 'copy'
  updatedAtMs: number
  parts: string[]
}

/** Named by its content, so it never changes. */
export interface TextPart {
  id: string
  rows: TextRow[]
}

export interface TextStore {
  all(): Promise<(TextCopy | TextPart)[]>
  write(record: TextCopy | TextPart | null, drop?: IDBValidKey[]): Promise<void>
  clear(): Promise<void>
}

export interface TextPlace {
  surahId: number
  /** 1..6236 through the whole book. */
  verseId: number
}

export class IndexedTextStore implements TextStore {
  constructor(private readonly name: string) {}
  all() {
    return this.run<(TextCopy | TextPart)[]>('readonly', (store) => store.getAll())
  }
  async write(record: TextCopy | TextPart | null, drop: IDBValidKey[] = []) {
    await this.run<unknown>('readwrite', (store) => {
      for (const id of drop) store.delete(id)
      if (record) store.put(record)
    })
  }
  async clear() {
    await this.run<unknown>('readwrite', (store) => store.clear())
  }

  private async run<T>(mode: IDBTransactionMode, action: (store: IDBObjectStore) => IDBRequest | void): Promise<T> {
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
        transaction.oncomplete = () => resolve(request?.result as T)
        transaction.onerror = () => reject(transaction.error)
        transaction.onabort = () => reject(transaction.error)
      })
    } finally {
      db.close()
    }
  }
}

export class QfTextCache {
  private copy: TextCopy | null = null
  /** Every part here, those of a newer copy still on its way included. */
  private readonly parts = new Map<string, TextRow[]>()
  private place: TextPlace | null = null
  private wanted = false
  private withdrawn = false
  private inFlight: Promise<void> | null = null
  /** `attempt`: failed tries since anything last arrived. */
  private retry: { timer: number | null; attempt: number } = { timer: null, attempt: 0 }
  /** Moves when the copy is purged, so a download already running cannot bring it back. */
  private generation = 0
  private readonly listeners = new Set<() => void>()
  private readonly watchers = new Set<() => void>()
  private here = 0

  constructor(
    /** Its group, and Quran Foundation's number for it: `tafsirs/169`. */
    private readonly resource: string,
    private readonly baseUrl: string,
    private readonly store: TextStore,
    private readonly fetchImpl: typeof fetch = (input, init) => fetch(input, init),
    private readonly now: () => number = Date.now,
  ) {}

  /** Whether the whole of it is here. */
  get downloaded() {
    return this.copy != null
  }

  /** Android `TextStatus`: how the first download stands. */
  get status(): 'absent' | 'downloading' | 'waiting' | 'kept' | 'withdrawn' {
    if (this.copy) return 'kept'
    if (!this.inFlight && this.retry.timer == null) return this.withdrawn ? 'withdrawn' : 'absent'
    // A single slip is made good before anyone need hear of it.
    return this.retry.attempt > 1 ? 'waiting' : 'downloading'
  }

  /** Called when the stored text where the reader is, or the [status], changes. */
  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  /** How much of a first download is here, 0 to 1. A whole copy stays 1 while it is brought up to date. */
  readonly share = (): number => this.copy ? 1 : this.here

  /** Called as each part lands, too: for what draws the [share], not the text. */
  readonly watch = (listener: () => void): () => void => {
    this.watchers.add(listener)
    return () => this.watchers.delete(listener)
  }

  /** The reader has come to [place]: what is still to come starts from there. */
  near(place: TextPlace | null) {
    this.place = place
  }

  /** [wanted]: the reader has asked for it. Nothing is downloaded before that. */
  async restore(wanted: boolean): Promise<void> {
    const generation = this.generation
    const saved: (TextCopy | TextPart)[] = await this.store.all().catch(() => [])
    if (generation === this.generation) {
      const parts = saved.filter((record): record is TextPart => 'rows' in record && typeof record.id === 'string')
      for (const part of parts) this.parts.set(part.id, part.rows)
      this.copy = saved.find((record): record is TextCopy => record.id === 'copy' && 'parts' in record) ?? null
      // Before parts, one record held a whole Content Sync copy, which cannot be told apart into them.
      const old = saved.map(({ id }) => id as IDBValidKey).filter((id) => typeof id !== 'string')
      if (old.length) await this.store.write(null, old).catch(() => undefined)
      if (saved.length) this.notify()
    }
    await this.refreshIfNeeded(wanted)
  }

  /**
   * Launch, connectivity, switch and opening hook: brings in a copy that is missing or six days old.
   * One already here keeps up to date while not in use, as its licence asks.
   */
  refreshIfNeeded(wanted: boolean): Promise<void> {
    this.wanted = wanted
    this.retry.attempt = 0
    return this.refresh()
  }

  /** The rows here that are filed under the chapter's verses. */
  protected rows(surahId: number): TextRow[] {
    // A newer copy is read once all of it is here; a first one as it comes.
    return (this.copy?.parts ?? [...this.parts.keys()]).flatMap((hash) => this.parts.get(hash) ?? [])
      .filter((row) => row.verseKey.startsWith(`${surahId}:`))
      .sort((a, b) => a.verseId - b.verseId)
  }

  /** The reader's own delete, or Quran Foundation's withdrawal. */
  async clear(withdrawn = false): Promise<void> {
    this.generation += 1
    this.copy = null
    this.wanted = false
    this.withdrawn = withdrawn
    this.parts.clear()
    this.here = 0
    if (this.retry.timer != null) window.clearTimeout(this.retry.timer)
    this.retry.timer = null
    this.notify()
    await this.store.clear().catch(() => undefined)
  }

  private refresh(): Promise<void> {
    if (this.inFlight) return this.inFlight
    if (this.copy ? !refreshDue(this.copy.updatedAtMs, this.now()) : !this.wanted) return Promise.resolve()
    if (this.retry.timer != null) window.clearTimeout(this.retry.timer)
    this.retry.timer = null
    this.withdrawn = false
    this.inFlight = this.download().catch(async (error: unknown) => {
      console.warn(`[${this.resource}] refresh failed`, error)
      if (error instanceof AccessRevoked) {
        await this.clear(true)
      } else if (typeof window !== 'undefined' && (this.copy || this.wanted)) {
        this.retry.timer = window.setTimeout(() => void this.refresh(), RETRY_DELAYS_MS[Math.min(this.retry.attempt++, RETRY_DELAYS_MS.length - 1)])
      }
    }).finally(() => {
      this.inFlight = null
      if (!this.copy) this.notify()
    })
    if (!this.copy) this.notify()
    return this.inFlight
  }

  private async download(): Promise<void> {
    const generation = this.generation
    for (let attempt = 0; attempt < 3; attempt += 1) {
      const list = array(object(await this.get('')).parts).map(object)
        .map((part) => ({ hash: string(part.hash, 'hash'), first: integer(part.first, 'first') }))
      if (list[0]?.first !== 1) throw new Error(`${this.resource} has no beginning`)
      const hashes = list.map(({ hash }) => hash)
      this.requireCurrent(generation)
      if (!this.copy) await this.write(generation, null, this.outside(hashes))
      try {
        await this.fetchParts(list, generation)
      } catch (error) {
        // The work moved on under us: read the list again. The parts here still count.
        if (error instanceof ServerFailure && error.status === 404) continue
        throw error
      }
      const copy: TextCopy = { id: 'copy', updatedAtMs: this.now(), parts: hashes }
      await this.write(generation, copy, this.outside(hashes))
      this.copy = copy
      this.notify()
      return
    }
    throw new Error(`${this.resource} kept changing`)
  }

  /** Saves each part not yet here, always those nearest the reader, who may move meanwhile. */
  private async fetchParts(list: { hash: string; first: number }[], generation: number): Promise<void> {
    const firsts = list.map(({ first }) => first)
    const count = () => {
      this.here = list.filter(({ hash }) => this.parts.has(hash)).length / list.length
      for (const watcher of this.watchers) watcher()
    }
    count()
    // The first alone, so nothing slows what is being waited for.
    for (let together = 1; ; together = 3) {
      const next = textPartsNearest(firsts, this.place?.verseId ?? 1).map((index) => list[index].hash)
        .filter((hash) => !this.parts.has(hash)).slice(0, together)
      if (!next.length) return
      // Stopped by the reader; the parts here wait for them to ask again.
      if (!this.copy && !this.wanted) throw new Error(`${this.resource} is no longer wanted`)
      // One that fails must not take the others' work with it.
      const results = await Promise.allSettled(next.map(async (hash) => {
        const rows = array(object(await this.get(`/${hash}`)).records).map((record) => textRow(object(record)))
        await this.write(generation, { id: hash, rows })
        this.parts.set(hash, rows)
        this.retry.attempt = 0
        count()
        if (!this.copy && rows.some((row) => row.verseKey.startsWith(`${this.place?.surahId}:`))) this.notify()
      }))
      const failed = results.find((result) => result.status === 'rejected')
      if (failed) throw failed.reason
    }
  }

  private outside(hashes: string[]): string[] {
    return [...this.parts.keys()].filter((hash) => !hashes.includes(hash))
  }

  private async write(generation: number, record: TextCopy | TextPart | null, drop: string[] = []): Promise<void> {
    this.requireCurrent(generation)
    await this.store.write(record, drop)
    if (generation !== this.generation) await this.store.clear()
    this.requireCurrent(generation)
    for (const hash of drop) this.parts.delete(hash)
  }

  private requireCurrent(generation: number) {
    if (generation !== this.generation) throw new Error('purged during its download')
  }

  private get(part: string): Promise<unknown> {
    return fetchContent(`${this.baseUrl}/api/texts/${this.resource}${part}`, this.fetchImpl,
      // A connection gone silent is let go of soon; the first to ask for the list may wait while the Worker makes its copy.
      part ? 45_000 : 60_000)
  }

  private notify() {
    for (const listener of [...this.watchers, ...this.listeners]) listener()
  }
}

function textRow(record: Record<string, unknown>): TextRow {
  return {
    verseKey: string(record.verse_key, 'verse_key'),
    verseId: integer(record.verse_id, 'verse_id'),
    // A translation's rows are one verse each and name no span.
    startVerseId: integer(record.start_verse_id ?? record.verse_id, 'start_verse_id'),
    endVerseId: integer(record.end_verse_id ?? record.verse_id, 'end_verse_id'),
    html: string(record.text, 'text'),
  }
}

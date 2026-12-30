import type { Riwaya } from './models'
import { QF_CONTENT_BASE_URL, QF_MAX_CACHE_AGE_MS, QF_REVALIDATE_AFTER_MS, runtimeMushafCache } from './runtimeMushaf'

/** worker/src/duriEnglish.mjs */
const PARTS = [1, 2, 3, 4]
const RETRY_AFTER_MS = 60_000

type Row = [surah: number, ayah: number, position: number, english: string]
interface Saved {
  updatedAtMs: number
  rows: Row[]
}
interface Reading extends Saved {
  words: Map<string, string>
}

const NONE: ReadonlyMap<string, string> = new Map()

/**
 * The English of the words a reading recites otherwise than Hafs (1:4 "King", not
 * "Master"), asked for when that reading is first opened. Held to the rules of the
 * Mushaf's words: kept seven days, renewed from the sixth, deleted when access is
 * withdrawn. Without it the reader shows the usual English (Android `ReadingEnglishCache`).
 */
export class ReadingEnglish {
  private readonly kept = new Map<Riwaya, Reading | null>()
  private readonly askedAtMs = new Map<Riwaya, number>()
  private readonly fetching = new Set<Riwaya>()
  private readonly listeners = new Set<(riwaya: Riwaya) => void>()
  private generation = 0

  constructor(
    private readonly baseUrl: string,
    private readonly store: Pick<Storage, 'getItem' | 'setItem' | 'removeItem'> | undefined = globalThis.localStorage,
    private readonly fetchImpl: typeof fetch = (input, init) => fetch(input, init),
    private readonly now: () => number = Date.now,
  ) {}

  subscribe(listener: (riwaya: Riwaya) => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  /** [riwaya]'s own English by `surah:ayah:position`; empty for Hafs and until it has arrived. */
  words(riwaya: Riwaya): ReadonlyMap<string, string> {
    if (riwaya === 'hafs') return NONE
    if (!this.kept.has(riwaya)) this.kept.set(riwaya, this.restore(riwaya))
    const found = this.kept.get(riwaya)
    if (this.due(riwaya)) void this.refresh(riwaya, RETRY_AFTER_MS)
    if (!found) return NONE
    const age = this.now() - found.updatedAtMs
    if (age >= 0 && age <= QF_MAX_CACHE_AGE_MS) return found.words
    this.discard(riwaya)
    return NONE
  }

  /** The network is back: asks again for what is still missing or due. */
  retry(): void {
    for (const riwaya of this.kept.keys()) if (this.due(riwaya)) void this.refresh(riwaya, 0)
  }

  /** Access was withdrawn: nothing is kept, and a download under way is dropped. */
  clear(): void {
    this.generation += 1
    this.discard('duri')
  }

  private due(riwaya: Riwaya): boolean {
    const age = this.now() - (this.kept.get(riwaya)?.updatedAtMs ?? -Infinity)
    return age < 0 || age > QF_REVALIDATE_AFTER_MS
  }

  private discard(riwaya: Riwaya): void {
    try { this.store?.removeItem(key(riwaya)) } catch { /* storage is blocked: nothing was kept */ }
    if (!this.kept.get(riwaya)) return
    this.kept.set(riwaya, null)
    this.notify(riwaya)
  }

  private async refresh(riwaya: Riwaya, waitMs: number): Promise<void> {
    if (this.fetching.has(riwaya) || this.now() - (this.askedAtMs.get(riwaya) ?? -Infinity) < waitMs) return
    this.askedAtMs.set(riwaya, this.now())
    this.fetching.add(riwaya)
    const generation = this.generation
    try {
      const rows = (await Promise.all(PARTS.map((part) => this.part(riwaya, part)))).flat()
      if (generation !== this.generation) return
      const saved = { updatedAtMs: this.now(), rows }
      this.kept.set(riwaya, { ...saved, words: byWord(rows) })
      try { this.store?.setItem(key(riwaya), JSON.stringify(saved)) } catch { /* kept for this visit only */ }
      this.notify(riwaya)
    } catch (error) {
      if (error instanceof Refused) this.discard(riwaya)
      // Offline, or the service is down: the next chapter opened asks again.
    } finally {
      this.fetching.delete(riwaya)
    }
  }

  private async part(riwaya: Riwaya, part: number): Promise<Row[]> {
    const response = await this.fetchImpl(`${this.baseUrl}/api/readings/${riwaya}/${part}`, {
      headers: { accept: 'application/json' },
      signal: AbortSignal.timeout(60_000),
    })
    if (response.status === 403) throw new Refused()
    if (!response.ok) throw new Error(`Readings returned ${response.status}`)
    return (await response.json() as { words: Row[] }).words
  }

  private restore(riwaya: Riwaya): Reading | null {
    try {
      const saved = JSON.parse(this.store?.getItem(key(riwaya)) ?? 'null') as Saved | null
      return saved && { ...saved, words: byWord(saved.rows) }
    } catch {
      return null
    }
  }

  private notify(riwaya: Riwaya): void {
    for (const listener of this.listeners) listener(riwaya)
  }
}

class Refused extends Error {}

const key = (riwaya: Riwaya) => `bq-qf-reading-${riwaya}`

function byWord(rows: Row[]): Map<string, string> {
  return new Map(rows.map(([surah, ayah, position, english]) => {
    if (typeof english !== 'string' || !english.trim()) throw new Error('Empty English for a word')
    return [`${surah}:${ayah}:${position}`, english]
  }))
}

export const readingEnglish = new ReadingEnglish(QF_CONTENT_BASE_URL)
runtimeMushafCache.subscribe(() => {
  if (runtimeMushafCache.status().lastError === 'revoked') readingEnglish.clear()
})

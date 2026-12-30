/**
 * The tafsirs and translations a reader can download. Quran Foundation gives each only whole, so
 * one object per work keeps its Content Sync copy here cut into small parts, as their terms allow
 * ("Serving devices from your backend"). A device asks which parts there are, takes the ones it
 * lacks in the order it needs them, and keeps each. A part is named by its content, so one that
 * did not change is never sent again. See docs/QF_CONTENT_SYNC.md.
 */
import { qfRejectedAccess } from './timings.mjs'

/** By `group:id`, the fewest rows with text the whole work has. */
export const TEXTS = new Map([
  ...[168, 169, 817].map((id) => [`tafsirs:${id}`, 1_500]),
  ...[19, 22, 84, 85, 95, 203].map((id) => [`translations:${id}`, 6_236]),
])
/** Their terms ask for a sync every seven days; corrections should not wait that long. */
const REFRESH_MS = 24 * 60 * 60 * 1_000
/** About 50 KB on the wire: a moment on a slow connection. */
const PART_CHARS = 150_000
const MAX_CATCH_UP_PAGES = 10

export class TextStore {
  constructor(storage) {
    this.storage = storage
    this.sql = storage.sql
    this.sql.exec('CREATE TABLE IF NOT EXISTS copy (id INTEGER PRIMARY KEY, value TEXT NOT NULL)')
    this.sql.exec('CREATE TABLE IF NOT EXISTS parts (hash TEXT PRIMARY KEY, body TEXT NOT NULL)')
  }
  copy() {
    const row = this.sql.exec('SELECT value FROM copy').toArray()[0]
    return row ? JSON.parse(row.value) : null
  }
  part(hash) { return this.sql.exec('SELECT body FROM parts WHERE hash = ?', hash).toArray()[0]?.body ?? null }
  /** `bodies` null when only the checkpoint moved. */
  save(copy, bodies) {
    this.storage.transactionSync(() => {
      this.sql.exec('INSERT INTO copy VALUES (1, ?) ON CONFLICT(id) DO UPDATE SET value=excluded.value', JSON.stringify(copy))
      if (!bodies) return
      const held = new Set(this.sql.exec('SELECT hash FROM parts').toArray().map(({ hash }) => hash))
      for (const hash of held) if (!bodies.has(hash)) this.sql.exec('DELETE FROM parts WHERE hash = ?', hash)
      for (const [hash, body] of bodies) if (!held.has(hash)) this.sql.exec('INSERT INTO parts VALUES (?, ?)', hash, body)
    })
  }
  clear() {
    this.storage.transactionSync(() => {
      this.sql.exec('DELETE FROM copy')
      this.sql.exec('DELETE FROM parts')
    })
  }
}

export class TextController {
  constructor(name, store, env, qfResponse, now = Date.now) {
    if (!TEXTS.has(name)) throw new Error(`Unknown text ${name}`)
    this.name = name
    this.store = store
    this.env = env
    this.qfResponse = qfResponse
    this.now = now
    this.refreshing = null
    /** Moves when the copy is cleared, so a sync already running cannot bring it back. */
    this.generation = 0
  }

  /** The parts in order, or the text of the one named `hash`. */
  async response(hash, cors = {}) {
    try {
      if (hash) {
        const body = this.store.part(hash)
        // The work moved on: the device asks for the parts again.
        return body ? new Response(body, { headers: headers(cors) }) : failure(404, 'text_part_gone', cors)
      }
      await this.maintain()
      const { parts, withdrawn } = this.store.copy()
      return withdrawn ? failure(403, 'qf_access_revoked', cors) : Response.json({ parts }, { headers: headers(cors) })
    } catch (error) {
      return error.code === 'qf_access_revoked' ? failure(403, error.code, cors) : failure(503, 'qf_content_unavailable', cors)
    }
  }

  /** Syncs a copy that is missing or a day old. An outage leaves the one here readable. */
  async maintain() {
    const copy = this.store.copy()
    if (copy && this.now() - copy.syncedAtMs < REFRESH_MS) return
    try {
      await (this.refreshing ??= this.sync().finally(() => { this.refreshing = null }))
    } catch (error) {
      if (!copy || error.code === 'qf_access_revoked') throw error
      console.warn({ event: 'qf_text_sync_failed', text: this.name, message: error.message })
    }
  }

  clear() {
    this.generation += 1
    this.store.clear()
  }

  async sync() {
    const generation = this.generation
    const previous = this.store.copy()
    const next = (previous && await this.changes(previous)) || await this.changes(null)
    if (!next) throw new Error('Quran Foundation refused a fresh sync')
    let copy = { ...previous, token: next.token, withdrawn: next.withdrawn, syncedAtMs: this.now() }
    let bodies = null
    if (next.withdrawn) {
      copy = { ...copy, parts: [] }
      bodies = new Map()
    } else if (next.changed) {
      const cut = await this.cut()
      copy = { ...copy, parts: cut.parts }
      bodies = cut.bodies
    }
    if (generation !== this.generation) throw new Error('Cleared during its sync')
    this.store.save(copy, bodies)
  }

  /** What happened since `previous`, or a first sync; null when only a first sync can tell. */
  async changes(previous) {
    const start = previous ? `sync_token=${encodeURIComponent(previous.token)}` : 'bootstrap=true'
    let path = `/api/v4/resources/sync?${start}&resources=${encodeURIComponent(this.name)}`
    let changed = false
    let withdrawn = previous?.withdrawn ?? false
    for (let page = 0; page < MAX_CATCH_UP_PAGES; page += 1) {
      const response = await this.upstream(path)
      if (previous && [400, 404, 410].includes(response.status)) return null
      if (!response.ok) throw new Error(`Content Sync returned ${response.status}`)
      const { sync } = await response.json()
      for (const mutation of sync.mutations) {
        this.requireOwn(mutation)
        if (mutation.type === 'RESOURCE_UPDATE') continue
        withdrawn = mutation.type === 'RESOURCE_DELETE'
        changed = true
      }
      if (sync.next_page_url == null) {
        if (typeof sync.next_sync_token !== 'string' || !sync.next_sync_token) throw new Error('Content Sync ended without a checkpoint')
        if (!previous && !changed) throw new Error('Content Sync does not offer it')
        return { token: sync.next_sync_token, changed, withdrawn }
      }
      if (!/^\/api\/v4\/resources\/sync\?/.test(sync.next_page_url)) throw new Error('Unexpected Content Sync page')
      path = sync.next_page_url
    }
    return null
  }

  /** The whole work as parts of whole rows, in the order of the verses they stand at. */
  async cut() {
    const response = await this.upstream(`/api/v4/resources/snapshots/${this.name.replace(':', '/')}`)
    if (!response.ok || !response.body) throw new Error(`Snapshot returned ${response.status}`)
    const rows = []
    for await (const record of snapshotRecords(response.body, (head) => this.requireOwn(head))) {
      if (typeof record.text !== 'string' || !record.text.trim()) continue
      const verse = Number(record.verse_id)
      if (!Number.isInteger(verse) || verse < 1 || verse > 6_236) throw new Error('Snapshot row has no verse')
      rows.push({
        id: record.id, verse_id: verse, verse_key: record.verse_key,
        // A translation's rows are one verse each and name no span.
        start_verse_id: Number(record.start_verse_id ?? verse), end_verse_id: Number(record.end_verse_id ?? verse),
        text: record.text,
      })
    }
    if (rows.length < TEXTS.get(this.name)) throw new Error('Snapshot is incomplete')
    rows.sort((a, b) => a.verse_id - b.verse_id || Number(a.id) - Number(b.id))
    const parts = []
    const bodies = new Map()
    for (let from = 0; from < rows.length;) {
      let to = from
      let size = 0
      while (to < rows.length && (size < PART_CHARS || rows[to].verse_id === rows[to - 1].verse_id)) size += rows[to++].text.length
      const body = JSON.stringify({ records: rows.slice(from, to) })
      const hash = await digest(body)
      parts.push({ hash, first: parts.length ? rows[from].verse_id : 1 })
      bodies.set(hash, body)
      from = to
    }
    return { parts, bodies }
  }

  async upstream(path) {
    try {
      const response = await this.qfResponse(this.env, path)
      if (!await qfRejectedAccess(response)) return response
    } catch (error) {
      if (error.code !== 'qf_access_revoked') throw error
    }
    this.clear()
    throw Object.assign(new Error('Quran Foundation refused access'), { code: 'qf_access_revoked' })
  }

  requireOwn({ resource_group: group, resource_id: id }) {
    if (`${group}:${id}` !== this.name) throw new Error('Unexpected Quran Foundation resource')
  }
}

/** A snapshot's records one at a time: some are 19 MB, too much to hold parsed beside its text. */
export async function* snapshotRecords(body, checkHead) {
  const decoder = new TextDecoder()
  let text = ''
  let at = 0
  let start = -1
  let depth = 0
  let quoted = false
  let headed = false
  for await (const chunk of body) {
    text += decoder.decode(chunk, { stream: true })
    if (!headed) {
      const open = /"records"\s*:\s*\[/.exec(text)
      if (!open) continue
      const head = JSON.parse(`${text.slice(0, open.index + open[0].length)}]}`)
      if (head.schema_version !== 1) throw new Error('Unsupported snapshot schema')
      checkHead(head)
      headed = true
      at = open.index + open[0].length
    }
    for (; at < text.length; at += 1) {
      const code = text.charCodeAt(at)
      if (quoted) {
        if (code === 92) at += 1 // A backslash: whatever follows is not a closing quote.
        else if (code === 34) quoted = false
      } else if (code === 34) quoted = true
      else if (code === 123 || code === 91) { if (depth++ === 0) start = at }
      else if (code === 125 || code === 93) {
        if (depth === 0) return
        if (--depth === 0) {
          yield JSON.parse(text.slice(start, at + 1))
          start = -1
        }
      }
    }
    // `at` may stand one past the end, on a character still to come.
    const done = start < 0 ? Math.min(at, text.length) : start
    text = text.slice(done)
    at -= done
    if (start >= 0) start = 0
  }
  throw new Error('Snapshot ended early')
}

async function digest(body) {
  const bytes = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(body)))
  return [...bytes.subarray(0, 16)].map((byte) => byte.toString(16).padStart(2, '0')).join('')
}

/** `/api/texts/tafsirs/169`, or one part of it by name. */
export function createTextService(timings) {
  const stub = (env, name) => env.QF_TEXTS.getByName(name)
  return {
    async fetch(request, env, cors) {
      const [, group, id, hash] = /^\/api\/texts\/([a-z]+)\/(\d+)(?:\/([0-9a-f]{32}))?$/.exec(new URL(request.url).pathname) || []
      const name = `${group}:${id}`
      if (!TEXTS.has(name)) return null
      if (!env.QF_TEXTS) return failure(503, 'qf_content_unavailable', cors)
      // Access withdrawn for the words is withdrawn for everything.
      if (await timings.revoked(env)) {
        await stub(env, name).clear()
        return failure(403, 'qf_access_revoked', cors)
      }
      return stub(env, name).response(hash, cors)
    },
    /** One after another: several whole works at once would not fit in memory. */
    async scheduled(env) {
      if (!env.QF_TEXTS || await timings.revoked(env)) return
      for (const name of TEXTS.keys()) {
        await stub(env, name).maintain().catch((error) =>
          console.warn({ event: 'qf_text_sync_failed', text: name, message: error.message }))
      }
    },
  }
}

function headers(cors) { return { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', ...cors } }
function failure(status, code, cors) { return Response.json({ error: { code } }, { status, headers: headers(cors) }) }

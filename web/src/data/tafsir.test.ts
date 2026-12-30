import { afterEach, describe, expect, it, vi } from 'vitest'
import type { TextCopy, TextPart, TextStore } from './qfText'
import { TafsirCache } from './tafsir'

const DAY = 24 * 60 * 60 * 1_000
const row = (verse_id: number, verse_key: string, end: number, text: string) =>
  ({ id: verse_id, verse_id, verse_key, start_verse_id: verse_id, end_verse_id: end, text })
type Served = { hash: string; first: number; records: unknown[] }

const WORK: Served[] = [
  { hash: 'a', first: 1, records: [row(1, '1:1', 1, '<p>Opening</p>')] },
  { hash: 'b', first: 8, records: [row(8, '2:1', 9, '<p>Cow</p>')] },
  { hash: 'c', first: 294, records: [row(294, '3:1', 294, '<p>Imran</p>')] },
  { hash: 'd', first: 6205, records: [row(6205, '108:1', 6207, '<h2>Kawthar</h2><p>A river.</p>')] },
]

function setup(records = new Map<IDBValidKey, TextCopy | TextPart>()) {
  let now = 100 * DAY
  const store: TextStore = {
    all: async () => [...records.values()],
    write: async (record, drop = []) => {
      for (const id of drop) records.delete(id)
      if (record) records.set(record.id, record)
    },
    clear: async () => records.clear(),
  }
  const asked: string[] = []
  const server = { parts: WORK, answer: async (_: string): Promise<Response | void> => undefined }
  const cache = new TafsirCache('ibn_kathir', 'https://content.example', store, (async (url: string) => {
    const name = url.replace('https://content.example/api/texts/tafsirs/169', '').slice(1) || 'list'
    asked.push(name)
    const answer = await server.answer(name)
    if (answer) return answer
    if (name === 'list') return Response.json({ parts: server.parts.map(({ hash, first }) => ({ hash, first })) })
    const part = server.parts.find(({ hash }) => hash === name)
    return part ? Response.json({ records: part.records }) : Response.json({ error: { code: 'text_part_gone' } }, { status: 404 })
  }) as unknown as typeof fetch, () => now)
  return { cache, asked, server, records, later: (ms: number) => { now += ms } }
}

const down = () => new Response('{}', { status: 503 })
const quiet = () => vi.spyOn(console, 'warn').mockImplementation(() => undefined)

describe('TafsirCache', () => {
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals() })

  it('sets a group\'s passage under its last verse', async () => {
    const { cache } = setup()
    await cache.restore(true)
    const passages = cache.passages(108)
    expect([...passages.keys()]).toEqual([3])
    expect(passages.get(3)).toMatchObject({ fromAyah: 1, toAyah: 3 })
    expect(passages.get(3)?.excerpt()).toBe('Kawthar. A river.')
    expect(passages.get(3)?.blocks().map((block) => block.kind)).toEqual(['heading', 'paragraph'])
    expect(cache.passages(10).size).toBe(0)
  })

  it('downloads from the verse in hand outward, and is read as it arrives', async () => {
    const { cache, asked, server } = setup()
    let rest!: () => void
    const held = new Promise<void>((resolve) => { rest = resolve })
    server.answer = async (name) => { if (name !== 'list' && name !== 'c') await held }
    cache.near({ surahId: 3, verseId: 300 })
    let told = 0
    cache.subscribe(() => { told += cache.passages(3).size })
    const done = cache.restore(true)
    await vi.waitFor(() => expect(asked).toEqual(['list', 'c', 'd', 'b', 'a']))
    expect(told).toBe(1)
    expect(cache.passages(3).size).toBe(1)
    expect(cache.passages(2).size).toBe(0)
    expect(cache.status).toBe('downloading')
    rest()
    await done
    expect(cache.status).toBe('kept')
    expect(cache.passages(2).size).toBe(1)
  })

  it('goes on after an interruption without asking for anything twice', async () => {
    quiet()
    const first = setup()
    first.server.answer = async (name) => name === 'c' ? down() : undefined
    await first.cache.restore(true)
    expect(first.cache.downloaded).toBe(false)
    expect(first.asked).toEqual(['list', 'a', 'b', 'c', 'd'])

    const { cache, asked } = setup(first.records)
    await cache.restore(true)
    expect(asked).toEqual(['list', 'c'])
    expect(cache.downloaded).toBe(true)
    expect(cache.passages(108).size).toBe(1)
  })

  it('keeps trying for as long as it is wanted, and says so only after a second failure', async () => {
    quiet()
    vi.useFakeTimers()
    vi.stubGlobal('window', globalThis)
    try {
      const { cache, server } = setup()
      server.answer = async () => down()
      await cache.restore(true)
      expect(cache.status).toBe('downloading')
      await vi.advanceTimersByTimeAsync(2_000)
      expect(cache.status).toBe('waiting')
      await vi.advanceTimersByTimeAsync(60 * 60_000)
      expect(cache.status).toBe('waiting')
      server.answer = async () => undefined
      await vi.advanceTimersByTimeAsync(5 * 60_000)
      expect(cache.status).toBe('kept')
    } finally {
      vi.useRealTimers()
    }
  })

  it('tries again at once when the reader opens a chapter, and not at every verse scrolled past', async () => {
    quiet()
    vi.stubGlobal('window', globalThis)
    const { cache, asked, server } = setup()
    server.answer = async () => down()
    await cache.restore(true)
    await vi.waitFor(() => expect(cache.status).toBe('waiting'), 4_000)
    server.answer = async () => undefined
    const before = asked.length
    for (let verseId = 294; verseId < 320; verseId += 1) cache.near({ surahId: 3, verseId })
    expect(asked.length).toBe(before)
    void cache.refreshIfNeeded(true)
    await vi.waitFor(() => expect(cache.status).toBe('kept'), 500)
  })

  it('brings only what changed after six days, and shows it once all of it is here', async () => {
    quiet()
    const { cache, asked, server, records, later } = setup()
    await cache.restore(true)
    asked.length = 0
    await cache.refreshIfNeeded(true)
    expect(asked).toEqual([])

    later(6 * DAY + 1)
    server.parts = [{ hash: 'a2', first: 1, records: [row(1, '1:1', 1, '<p>Changed</p>')] }, WORK[1], WORK[2],
      { hash: 'd2', first: 6205, records: [] }]
    server.answer = async (name) => name === 'd2' ? down() : undefined
    await cache.refreshIfNeeded(false)
    expect(cache.passages(1).get(1)?.excerpt()).toBe('Opening.')
    server.answer = async () => undefined
    await cache.refreshIfNeeded(false)
    expect(asked).toEqual(['list', 'a2', 'd2', 'list', 'd2'])
    expect(cache.passages(1).get(1)?.excerpt()).toBe('Changed.')
    expect(cache.passages(108).size).toBe(0)
    expect([...records.keys()].sort()).toEqual(['a2', 'b', 'c', 'copy', 'd2'])
  })

  it('reads the list again when the work moves on during its download', async () => {
    const { cache, asked, server } = setup()
    server.answer = async (name) => {
      if (name === 'a') server.parts = [...WORK.slice(0, 3), { hash: 'd2', first: 6205, records: WORK[3].records }]
    }
    await cache.restore(true)
    expect(asked).toEqual(['list', 'a', 'b', 'c', 'd', 'list', 'd2'])
    expect(cache.passages(108).size).toBe(1)
  })

  it('downloads nothing until it is switched on', async () => {
    const { cache, asked } = setup()
    await cache.restore(false)
    await cache.refreshIfNeeded(false)
    expect(asked).toEqual([])
    await cache.refreshIfNeeded(true)
    expect(cache.passages(108).size).toBe(1)
  })

  it('stops when it is no longer wanted, and goes on from there when asked again', async () => {
    quiet()
    const { cache, asked, server } = setup()
    server.answer = async (name) => { if (name === 'a') void cache.refreshIfNeeded(false) }
    await cache.restore(true)
    expect(asked).toEqual(['list', 'a'])
    expect(cache.status).toBe('absent')
    await cache.refreshIfNeeded(true)
    expect(asked).toEqual(['list', 'a', 'list', 'b', 'c', 'd'])
    expect(cache.status).toBe('kept')
  })

  it('lets go of a copy from before parts', async () => {
    const { cache, records } = setup(new Map([[1, { id: 1, token: 'x', updatedAtMs: 0, rows: [] } as never]]))
    await cache.restore(false)
    expect(records.size).toBe(0)
    expect(cache.downloaded).toBe(false)
  })

  it('keeps an old copy readable while offline', async () => {
    quiet()
    const { cache, server, later } = setup()
    await cache.restore(true)
    later(30 * DAY)
    server.answer = async () => down()
    await cache.refreshIfNeeded(true)
    expect(cache.passages(108).size).toBe(1)
  })

  it('is not brought back by a download running when it was deleted', async () => {
    quiet()
    const { cache, server, records } = setup()
    server.answer = async (name) => { if (name === 'c') await cache.clear() }
    await cache.restore(true)
    expect(records.size).toBe(0)
    expect(cache.passages(1).size).toBe(0)
    expect(cache.status).toBe('absent')
  })

  it('clears everything when access is withdrawn', async () => {
    quiet()
    const { cache, server, later, records } = setup()
    await cache.restore(true)
    later(7 * DAY)
    server.answer = async () => Response.json({ error: { code: 'qf_access_revoked' } }, { status: 403 })
    await cache.refreshIfNeeded(true)
    expect(cache.passages(108).size).toBe(0)
    expect(records.size).toBe(0)
    expect(cache.status).toBe('withdrawn')
    // Offered again, it can be asked for again.
    server.answer = async () => undefined
    await cache.refreshIfNeeded(true)
    expect(cache.status).toBe('kept')
  })
})

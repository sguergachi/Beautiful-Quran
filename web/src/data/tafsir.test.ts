import { describe, expect, it, vi } from 'vitest'
import type { StoredText, TextStore } from './qfText'
import { TafsirCache } from './tafsir'

const DAY = 24 * 60 * 60 * 1_000
const SNAPSHOT = '/api/v4/resources/snapshots/tafsirs/169'
const resource = { resource_group: 'tafsirs', resource_id: 169 }
const row = (id: number, verse_key: string, end: number, text: string) =>
  ({ id, verse_id: id, verse_key, start_verse_id: id, end_verse_id: end, text })
const page = (mutations: unknown[], next_sync_token = 'token') =>
  ({ sync: { mutations, has_more: false, next_page_url: null, next_sync_token } })

function setup(saved: StoredText | null = null) {
  let stored = saved
  let now = 100 * DAY
  const store: TextStore = {
    get: async () => stored,
    put: async (value) => { stored = value },
    clear: async () => { stored = null },
  }
  const paths: string[] = []
  const answers: Record<string, () => Response> = {
    sync: () => Response.json(page([{ type: 'RESOURCE_CREATE', ...resource, snapshot_url: SNAPSHOT }])),
    snapshot: () => Response.json({ schema_version: 1, ...resource, records: [
      row(6205, '108:1', 6207, '<h2>Kawthar</h2><p>A river.</p>'), row(6206, '108:2', 6206, ''), row(6207, '108:3', 6207, ''),
      row(1, '1:1', 1, '<p>Opening</p>'),
    ] }),
  }
  const cache = new TafsirCache('ibn_kathir', 'https://content.example', store, (async (url: string) => {
    paths.push(url)
    return answers[url.includes('/snapshots/') ? 'snapshot' : 'sync']!()
  }) as unknown as typeof fetch, () => now, 1)
  return { cache, paths, answers, stored: () => stored, later: (ms: number) => { now += ms } }
}

describe('TafsirCache', () => {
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

  it('opens from the saved copy without a request, then syncs from its checkpoint', async () => {
    const first = setup()
    await first.cache.restore(true)
    const { cache, paths, answers, later } = setup(first.stored())
    await cache.restore(true)
    expect(paths).toEqual([])
    expect(cache.passages(108).size).toBe(1)

    later(6 * DAY + 1)
    answers.sync = () => Response.json(page([
      { type: 'ROW_UPDATE', ...resource, record_type: 'tafsir', record_key: '1', data: row(1, '1:1', 1, '<p>Changed.</p>') },
      { type: 'ROW_DELETE', ...resource, record_type: 'tafsir', record_key: '6205' },
    ], 'second'))
    await cache.refreshIfNeeded(true)
    expect(paths).toHaveLength(1)
    expect(paths[0]).toContain('sync_token=token')
    expect(cache.passages(1).get(1)?.excerpt()).toBe('Changed.')
    expect(cache.passages(108).size).toBe(0)
  })

  it('downloads nothing until it is switched on, then keeps its copy current', async () => {
    const { cache, paths, later } = setup()
    await cache.restore(false)
    await cache.refreshIfNeeded(false)
    expect(paths).toEqual([])
    await cache.refreshIfNeeded(true)
    expect(cache.passages(108).size).toBe(1)
    const calls = paths.length
    later(6 * DAY + 1)
    await cache.refreshIfNeeded(false)
    expect(paths.length).toBeGreaterThan(calls)
  })

  it('keeps an old copy readable while offline', async () => {
    const { cache, answers, later } = setup()
    await cache.restore(true)
    later(30 * DAY)
    answers.sync = () => new Response('{}', { status: 503 })
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    await cache.refreshIfNeeded(true)
    expect(cache.passages(108).size).toBe(1)
  })

  it('starts over when its checkpoint is refused', async () => {
    const { cache, paths, answers, later } = setup()
    await cache.restore(true)
    later(7 * DAY)
    const fresh = answers.sync!
    answers.sync = () => {
      answers.sync = fresh
      return new Response('{}', { status: 410 })
    }
    await cache.refreshIfNeeded(true)
    expect(paths.at(-2)).toContain('bootstrap=true')
    expect(cache.passages(108).size).toBe(1)
  })

  it('clears everything when access is withdrawn', async () => {
    const { cache, answers, later, stored } = setup()
    await cache.restore(true)
    later(7 * DAY)
    answers.sync = () => Response.json({ error: { code: 'qf_access_revoked' } }, { status: 403 })
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    await cache.refreshIfNeeded(true)
    expect(cache.passages(108).size).toBe(0)
    expect(stored()).toBeNull()
  })
})

describe('a tafsir still on its way', () => {
  it('is read around the verse in hand, then gives way to the whole', async () => {
    const paths: string[] = []
    let whole!: () => void
    const held = new Promise<void>((resolve) => { whole = resolve })
    const cache = new TafsirCache('ibn_kathir', 'https://content.example', {
      get: async () => null, put: async () => undefined, clear: async () => undefined,
    }, (async (url: string) => {
      const at = /by_chapter\/(\d+)\?page=(\d+)/.exec(url)
      if (at) {
        paths.push(url.slice(url.indexOf('/tafsirs')))
        const first = (Number(at[2]) - 1) * 10 + 1
        return Response.json({ tafsirs: Array.from({ length: 10 }, (_, i) => first + i).map((ayah) =>
          ({ verse_key: `${at[1]}:${ayah}`, text: ayah % 3 === 1 ? `<p>On ${ayah}</p>` : '' })) })
      }
      if (url.includes('/snapshots/')) {
        return Response.json({ schema_version: 1, ...resource, records: [row(26, '2:19', 26, '<p>All of it</p>')] })
      }
      await held
      return Response.json(page([{ type: 'RESOURCE_CREATE', ...resource, snapshot_url: SNAPSHOT }]))
    }) as unknown as typeof fetch, () => 0, 1)
    const place = { surahId: 2, ayahCount: 286, ayah: 23 }

    await cache.near(place)
    expect(paths).toEqual([])
    const synced = cache.restore(true)
    await vi.waitFor(() => expect(paths).toHaveLength(3))
    expect(paths.map((path) => /page=(\d+)/.exec(path)![1])).toEqual(['3', '4', '2'])
    expect(cache.passages(2).get(24)).toMatchObject({ fromAyah: 22, toAyah: 24 })
    expect(cache.passages(3).size).toBe(0)
    expect(cache.status).toBe('downloading')

    whole()
    await synced
    expect(cache.passages(2).get(19)?.excerpt()).toBe('All of it.')
    expect(cache.passages(2).size).toBe(1)
    await cache.near({ ...place, ayah: 200 })
    expect(paths).toHaveLength(3)
  })
})

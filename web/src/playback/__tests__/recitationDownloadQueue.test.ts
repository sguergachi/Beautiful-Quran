import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Reciter, Surah } from '../../data/models'
import { AUDIO_KEEP_CACHE } from '../audioPrefetch'

const reciter = { id: 1, slug: 'Alafasy_128kbps', name: '', style: '', hasTimings: true } as Reciter
const surah = { id: 1, ayahCount: 1 } as Surah
const later = () => new Promise((resolve) => setTimeout(resolve, 5))

describe('a chapter stopped while a verse is arriving', () => {
  const stores = new Map<string, Map<string, Response>>()
  let answer: ((response: Response) => void)[] = []

  beforeEach(() => {
    vi.resetModules()
    stores.clear()
    answer = []
    vi.stubGlobal('localStorage', { getItem: () => null, setItem() {} })
    vi.stubGlobal('navigator', {})
    vi.stubGlobal('caches', {
      open: async (name: string) => {
        const store = stores.get(name) ?? stores.set(name, new Map()).get(name)!
        const key = (r: string | { url: string }) => (typeof r === 'string' ? r : r.url)
        return {
          match: async (r: string | { url: string }) => store.get(key(r))?.clone(),
          put: async (r: string, response: Response) => void store.set(r, response),
          delete: async (r: string | { url: string }) => store.delete(key(r)),
          keys: async () => [...store.keys()].map((url) => ({ url })),
        }
      },
      delete: async (name: string) => stores.delete(name),
    })
    vi.stubGlobal('fetch', vi.fn((_url: string, init: RequestInit) => new Promise((resolve, reject) => {
      answer.push(resolve)
      init.signal?.addEventListener('abort', () => reject(new Error('aborted')))
    })))
  })
  afterEach(() => vi.unstubAllGlobals())

  const kept = () => stores.get(AUDIO_KEEP_CACHE)?.size ?? 0
  const mp3 = () => new Response('mp3', { headers: { 'Content-Type': 'audio/mpeg' } })

  it('leaves nothing behind when it is deleted', async () => {
    const { recitationDownloads } = await import('../recitationDownloads')
    recitationDownloads.downloadChapter(reciter, surah)
    await vi.waitFor(() => expect(answer).toHaveLength(1))
    await recitationDownloads.clearChapter(reciter, surah)
    answer[0]!(mp3())
    await later()
    expect(kept()).toBe(0)
    expect(recitationDownloads.getProgress().active).toBeNull()
  })

  it('carries on when Resume follows Pause at once', async () => {
    const { recitationDownloads } = await import('../recitationDownloads')
    recitationDownloads.downloadChapter(reciter, surah)
    await vi.waitFor(() => expect(answer).toHaveLength(1))
    recitationDownloads.pauseChapter(1, 1)
    recitationDownloads.resumeChapter(reciter, surah)
    await vi.waitFor(() => expect(answer).toHaveLength(2))
    answer[1]!(mp3())
    await vi.waitFor(() => expect(kept()).toBe(1))
  })

  it('does not keep a sign-in page as a verse', async () => {
    const { recitationDownloads } = await import('../recitationDownloads')
    recitationDownloads.downloadChapter(reciter, surah)
    await vi.waitFor(() => expect(answer).toHaveLength(1))
    answer[0]!(new Response('<html>', { headers: { 'Content-Type': 'text/html' } }))
    await vi.waitFor(() => expect(recitationDownloads.getProgress().error).toBeTruthy())
    expect(kept()).toBe(0)
  })
})

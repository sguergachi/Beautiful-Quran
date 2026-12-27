import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const KEY = 'beautiful-quran-chapter-places'
let store: Map<string, string>
let full: boolean

/** A fresh module, as after a reload: only what was written survives. */
const load = async () => {
  vi.resetModules()
  return import('./chapterPlaces')
}

beforeEach(() => {
  vi.useFakeTimers()
  store = new Map()
  full = false
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => store.get(key) ?? null,
    setItem: (key: string, value: string) => {
      if (full) throw new Error('QuotaExceededError')
      store.set(key, value)
    },
  })
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('chapter places', () => {
  it('reads at once and writes once the page rests', async () => {
    const places = await load()
    places.rememberChapterPlace(18, 39)
    places.rememberChapterPlace(18, 40)
    expect(places.chapterPlace(18)).toBe(40)
    expect(store.size).toBe(0)
    vi.advanceTimersByTime(400)
    expect((await load()).chapterPlace(18)).toBe(40)
  })
  it('keeps the chapters another tab wrote', async () => {
    const places = await load()
    store.set(KEY, '{"2":255}')
    places.rememberChapterPlace(18, 40)
    places.flushChapterPlaces()
    expect(JSON.parse(store.get(KEY)!)).toEqual({ 2: 255, 18: 40 })
  })
  it('ignores what is not a verse of the book', async () => {
    const places = await load()
    for (const [surah, ayah] of [[0, 4], [115, 4], [18, 0], [18, 1.5], [18, NaN]]) {
      places.rememberChapterPlace(surah!, ayah!)
    }
    places.flushChapterPlaces()
    expect(store.size).toBe(0)
  })
  it('survives corrupt storage', async () => {
    const places = await load()
    for (const bad of ['{', 'null', '[3]', '"x"', '{"18":"40"}', '{"18":-2}']) {
      store.set(KEY, bad)
      expect(places.chapterPlace(18)).toBeNull()
    }
    places.rememberChapterPlace(18, 40)
    places.flushChapterPlaces()
    expect(places.chapterPlace(18)).toBe(40)
  })
  it('holds the place for the visit when storage is full', async () => {
    const places = await load()
    full = true
    places.rememberChapterPlace(18, 40)
    places.flushChapterPlaces()
    expect(places.chapterPlace(18)).toBe(40)
  })
})

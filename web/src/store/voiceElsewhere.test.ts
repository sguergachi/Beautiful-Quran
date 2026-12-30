import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import type { PlayerState } from '../playback/player'

/** The voice recites chapter 2 while the page is on chapter 3. */
let publish!: (state: PlayerState) => void
let app: typeof import('./appStore').appStore
const loaded: number[] = []
const content = (id: number) => ({ surah: { id, ayahCount: 10 }, ayahs: [] }) as never
const voice = { nowPlaying: { surahId: 2, ayah: 4, reciterId: 1 }, isPlaying: true, isBuffering: false,
  positionMs: 0, durationMs: 100, speed: 1, repeatMode: 'off', repeatRange: null, error: null } as PlayerState

beforeAll(async () => {
  vi.stubGlobal('window', { addEventListener: vi.fn(), setTimeout: vi.fn(() => 1), clearTimeout: vi.fn() })
  vi.doMock('../data/runtimeMushaf', () => ({ QF_CONTENT_BASE_URL: 'https://content.example', runtimeMushafCache: { subscribe: vi.fn(), subscribeDiagnostics: vi.fn() } }))
  vi.doMock('../data/readingEnglish', () => ({ readingEnglish: { subscribe: vi.fn() } }))
  vi.doMock('../data/repository', () => ({ QuranRepository: {
    surahContent: content, timings: () => new Map(), verseJoin: () => null,
  } }))
  vi.doMock('../playback/player', () => ({ player: {
    subscribe: (listener: typeof publish) => { publish = listener },
    getState: () => voice,
    loadSurah: (next: { surah: { id: number } }) => loaded.push(next.surah.id),
    playLoadedFromAyah: vi.fn(async () => {}),
    pause: vi.fn(),
  } }))
  app = (await import('./appStore')).appStore
})

afterAll(() => { vi.unstubAllGlobals(); vi.resetModules() })

beforeEach(() => {
  loaded.length = 0
  app.state = { ...app.state,
    surahs: Array.from({ length: 114 }, (_, i) => ({ id: i + 1 })) as never,
    reciters: [{ id: 1, slug: 'a', name: 'a', style: '', hasTimings: false }],
    settings: { ...app.state.settings, reciterId: 1, autoplayNextChapter: true },
    content: content(3), player: voice, openAyah: 1 }
})

describe('a voice on another chapter', () => {
  it('plays on to the next chapter and leaves the page where it is', () => {
    publish({ ...voice, isPlaying: false, finishedSurahId: 2 })
    expect(loaded).toEqual([3])
    expect(app.state.content?.surah.id).toBe(3)
  })

  it('loads nothing when playing on is off', () => {
    app.state = { ...app.state, settings: { ...app.state.settings, autoplayNextChapter: false } }
    publish({ ...voice, isPlaying: false, finishedSurahId: 1 })
    expect(loaded).toEqual([])
  })
})

import { afterAll, beforeAll, beforeEach, expect, it, vi } from 'vitest'

/** Chapters are prepared before the downloaded translations have been read back from the device. */
let moved!: () => void
let app: typeof import('./appStore').appStore
let downloaded = false
const renderIn = vi.fn()
const refreshIfNeeded = vi.fn()

beforeAll(async () => {
  vi.stubGlobal('window', { addEventListener: vi.fn(), setTimeout: vi.fn(() => 1), clearTimeout: vi.fn() })
  vi.stubGlobal('localStorage', { getItem: () => null, setItem: vi.fn() })
  vi.doMock('../data/runtimeMushaf', () => ({ runtimeMushafCache: { subscribe: vi.fn(), subscribeDiagnostics: vi.fn() } }))
  vi.doMock('../data/texts', () => ({ texts: {
    subscribe: (listener: () => void) => { moved = listener }, refreshIfNeeded, near: vi.fn(),
  } }))
  vi.doMock('../data/translations', () => ({ translationOf: () => ({ get downloaded() { return downloaded } }) }))
  vi.doMock('../data/readingEnglish', () => ({ readingEnglish: { subscribe: vi.fn() } }))
  vi.doMock('../data/repository', () => ({ QuranRepository: { renderIn } }))
  vi.doMock('../playback/player', () => ({ player: { subscribe: vi.fn(), getState: () => ({}) } }))
  app = (await import('./appStore')).appStore
  app.state = { ...app.state, ready: true, content: null, settings: { ...app.state.settings, translationEdition: 'pickthall' } }
})

beforeEach(() => vi.clearAllMocks())
afterAll(() => { vi.unstubAllGlobals(); vi.resetModules() })

it('every chapter is read again when the chosen translation comes or goes, though none is open', () => {
  moved()
  expect(renderIn).not.toHaveBeenCalled()
  downloaded = true
  moved()
  expect(renderIn).toHaveBeenCalledWith('pickthall')
  expect(app.state.renderRevision).toBe(1)
  moved()
  expect(renderIn).toHaveBeenCalledTimes(1)
  downloaded = false
  moved()
  expect(app.state.renderRevision).toBe(2)
})

it('switching tafsir off tells the downloads', () => {
  app.updateSettings({ tafsirEnabled: false })
  expect(refreshIfNeeded).toHaveBeenCalledWith(expect.objectContaining({ tafsirEnabled: false }))
})

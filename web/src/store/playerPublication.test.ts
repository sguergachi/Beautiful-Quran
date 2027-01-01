import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { PreparedTimings } from '../shared/HighlightEngine'
import type { Segment } from '../data/models'
import type { PlayerState } from '../playback/player'
import { InkState, word as inkWord } from '../ui/reader/InkEngine'
import { streamWaitEngages } from '../ui/reader/ReaderHighlightState'

let publishPlayer!: (state: PlayerState) => void
let app: typeof import('./appStore').appStore
const corpora = new Map<string, Map<number, Segment[]>>()
const joined = new Map<string, { metMs: [number, number] | null }>()
const playback: PlayerState = {
  nowPlaying: { surahId: 2, ayah: 1, reciterId: 1 },
  isPlaying: true, isBuffering: false, positionMs: 45, durationMs: 100, repeatRange: null, speed: 1, repeatMode: 'off', error: null,
}
const firstPass: Segment[] = [
  { position: 1, startMs: 10, endMs: 20 },
  { position: 2, startMs: 20, endMs: 80 },
]

type TimingState = {
  timingSegments: Map<number, Segment[]>
  prepared: Map<number, PreparedTimings>
  forcedHighlight: { ayah: number; seekMs: number } | null
  longAyahMidpointConsumed: number
}
function timingState() { return app as unknown as TimingState }

beforeAll(async () => {
  vi.stubGlobal('window', { addEventListener: vi.fn(), setTimeout: vi.fn(() => 1), clearTimeout: vi.fn() })
  vi.doMock('../data/runtimeMushaf', () => ({ runtimeMushafCache: {
    subscribe: vi.fn(), subscribeDiagnostics: vi.fn(),
  } }))
  vi.doMock('../data/texts', () => ({ texts: { subscribe: vi.fn() } }))
  vi.doMock('../data/translations', () => ({ translationOf: vi.fn() }))
  vi.doMock('../data/readingEnglish', () => ({ readingEnglish: { subscribe: vi.fn() } }))
  vi.doMock('../data/repository', () => ({ QuranRepository: {
    timings: (id: number, surah: number) => corpora.get(`${id}:${surah}`) ?? new Map(),
    verseJoin: (id: number, surah: number, ayah: number) => joined.get(`${id}:${surah}:${ayah}`) ?? null,
  } }))
  vi.doMock('../playback/player', () => ({ player: {
    getState: () => playback,
    subscribe: (listener: typeof publishPlayer) => { publishPlayer = listener },
    pause: vi.fn(),
    // The real seek publishes its landing in the same tick.
    seekToWord: vi.fn(async (ayah: number, positionMs: number) => {
      const from = app.state.player
      publishPlayer({ ...from, nowPlaying: { ...from.nowPlaying!, ayah }, positionMs, isBuffering: true,
        clockRevision: (from.clockRevision ?? 0) + 1, inkGeneration: (from.inkGeneration ?? 0) + 1 })
    }),
    seekToWordAndPlay: vi.fn(async (ayah: number, positionMs: number) => {
      const from = app.state.player
      publishPlayer({ ...from, nowPlaying: { ...from.nowPlaying!, ayah }, positionMs,
        isPlaying: true, isBuffering: false, advances: false,
        clockRevision: (from.clockRevision ?? 0) + 1, inkGeneration: (from.inkGeneration ?? 0) + 1 })
    }),
  } }))
  app = (await import('./appStore')).appStore
})

afterAll(() => {
  for (const name of ['../data/runtimeMushaf', '../data/texts', '../data/translations', '../data/readingEnglish', '../data/repository', '../playback/player']) {
    vi.doUnmock(name)
  }
  vi.unstubAllGlobals()
  vi.resetModules()
})

beforeEach(() => {
  corpora.clear()
  joined.clear()
  corpora.set('1:1', new Map([[1, firstPass]]))
  corpora.set('1:2', new Map([[1, firstPass]]))
  app.state = {
    ...app.state,
    reciters: [{ id: 1, slug: 'Alafasy_128kbps', name: 'Alafasy', style: 'Murattal', hasTimings: true }],
    settings: { ...app.state.settings, reciterId: 1 },
    content: {
      surah: { id: 2, nameArabic: '', nameTransliteration: '', nameTranslation: '', revelationPlace: '', ayahCount: 1 },
      ayahs: [],
    },
    player: playback as typeof app.state.player,
    activeWord: null,
    rootViewer: null,
    tafsirPage: null,
  }
  timingState().timingSegments = new Map([[1, firstPass]])
  timingState().prepared = new Map([[1, PreparedTimings.prepare(firstPass)]])
  timingState().forcedHighlight = null
})

describe('player publication', () => {
  it('publishes edited repeat bounds and speed without publishing position ticks', () => {
    const initial: PlayerState = {
      ...playback, isPlaying: false, speed: 1, repeatMode: 'range',
      repeatRange: { first: 1, last: 3 }, error: null,
    }
    publishPlayer(initial)
    const emitted = vi.fn()
    const unsubscribe = app.subscribe(emitted)
    try {
      publishPlayer({ ...initial, positionMs: 46 })
      expect(emitted).not.toHaveBeenCalled()
      publishPlayer({ ...initial, repeatRange: { first: 2, last: 2 } })
      expect(emitted).toHaveBeenCalledTimes(1)
      expect(app.getSnapshot().player.repeatRange).toEqual({ first: 2, last: 2 })
      publishPlayer({ ...app.getSnapshot().player, repeatRange: { first: 2, last: 2 }, positionMs: 47 })
      expect(emitted).toHaveBeenCalledTimes(1)
      publishPlayer({ ...app.getSnapshot().player, speed: 1.25 })
      expect(emitted).toHaveBeenCalledTimes(2)
    } finally { unsubscribe() }
  })
})

describe('midpoint fast forward', () => {
  const long: Segment[] = Array.from({ length: 40 }, (_, i) => ({ position: i + 1, startMs: i * 1_000, endMs: (i + 1) * 1_000 }))
  const at = (state: Partial<PlayerState>) => publishPlayer({ ...app.state.player, ...state,
    clockRevision: (app.state.player.clockRevision ?? 0) + 1 })

  it('inks every skipped word in the seek own tick, with no stream cover', () => {
    timingState().timingSegments = new Map([[1, long]])
    timingState().prepared = new Map()
    app.state = { ...app.state, content: { ...app.state.content!, surah: { ...app.state.content!.surah, ayahCount: 2 } } }
    at({ ...playback, positionMs: 1_500, durationMs: 40_000 })
    expect(app.state.activeWord?.wordPosition).toBe(2)
    const before = app.state.activeWord!.activation

    void app.fastForward()

    // Nothing awaited: the landing word and its prefix are one publication.
    const active = app.state.activeWord!
    expect([active.wordPosition, active.startMs]).toEqual([21, 20_000])
    expect(active.activation).not.toBe(before)
    for (let position = 1; position <= 20; position++) {
      expect(inkWord(position, active, true, false)).toEqual({ state: InkState.Recited, repeat: false })
    }
    expect(inkWord(21, active, true, false).state).toBe(InkState.Active)
    expect(inkWord(22, active, true, false).state).toBe(InkState.Upcoming)
    expect(streamWaitEngages(app.state.player.isBuffering, app.state.wordTapAwaitingVoice)).toBe(false)
  })

  it('returns to the ordinary stream wait once the landing word is heard', async () => {
    timingState().timingSegments = new Map([[1, long]])
    timingState().prepared = new Map()
    timingState().longAyahMidpointConsumed = 0
    at({ ...playback, positionMs: 1_500, durationMs: 40_000 })
    await app.fastForward()
    expect(app.state.wordTapAwaitingVoice).toBe(true)
    at({ isBuffering: false, positionMs: 20_050 })
    expect(app.state.wordTapAwaitingVoice).toBe(false)
  })
})

describe('a word tap while playing', () => {
  const at = (state: Partial<PlayerState>) => publishPlayer({ ...app.state.player, ...state,
    clockRevision: (app.state.player.clockRevision ?? 0) + 1 })

  it('never lets the seek state before buffering engage the stream-wait cover', async () => {
    app.state = {
      ...app.state,
      settings: { ...app.state.settings, lastSurah: 2, lastAyah: 1 },
      player: { ...playback, inkGeneration: 1, advances: true } as typeof app.state.player,
    }
    await app.playFromWord(1, 2)
    expect(app.state.wordTapAwaitingVoice).toBe(true)
    // The seek's generation is published while the browser is still seeking,
    // before its buffering event arrives: transport has not advanced yet.
    at({ isPlaying: true, isBuffering: false, advances: false })
    expect(app.state.wordTapAwaitingVoice).toBe(true)
    expect(streamWaitEngages(app.state.player.isBuffering, app.state.wordTapAwaitingVoice)).toBe(false)
    at({ isBuffering: true, advances: false })
    expect(app.state.wordTapAwaitingVoice).toBe(true)
    expect(streamWaitEngages(app.state.player.isBuffering, app.state.wordTapAwaitingVoice)).toBe(false)
    at({ isPlaying: true, isBuffering: false, advances: true, positionMs: 50 })
    expect(app.state.wordTapAwaitingVoice).toBe(false)
  })
})

describe('a verse the reciter joins to the next', () => {
  const words = (...arabic: string[]) => arabic.map((text, i) => ({ position: i + 1, arabic: text, transliteration: '', translation: '' }))
  let revision = 1_000
  const closing = (state: Partial<PlayerState> = {}) => {
    // Later than anything the tests above published: an older revision is ignored.
    publishPlayer({ ...playback, positionMs: 1_000, durationMs: 3_000, ...state, clockRevision: ++revision, inkGeneration: 1_000 })
    return app.state.activeWord
  }

  it('runs its closing word into the next, unless a repeat turns back there', () => {
    timingState().timingSegments = new Map([[1, [{ position: 1, startMs: 0, endMs: 500 }, { position: 2, startMs: 500, endMs: 3_000 }]]])
    timingState().prepared = new Map()
    app.state = { ...app.state, content: { surah: { ...app.state.content!.surah, ayahCount: 2 }, ayahs: [
      { surahId: 2, number: 1, page: 1, text: '', translation: '', words: words('لَّدُنكَ', 'وَلِيّٗا') },
      { surahId: 2, number: 2, page: 1, text: '', translation: '', words: words('يَرِثُنِي') },
    ] } }
    expect(closing()?.wordPosition).toBe(2)
    expect(closing()?.runsOnInto).toBeUndefined()
    joined.set('1:2:1', { metMs: null })
    expect(closing()?.runsOnInto).toEqual({ ayah: 2, arabic: 'يَرِثُنِي' })
    expect(closing({ repeatMode: 'ayah' })?.runsOnInto).toBeUndefined()
    expect(closing({ repeatMode: 'range', repeatRange: { first: 1, last: 1 } })?.runsOnInto).toBeUndefined()
    expect(closing({ repeatMode: 'range', repeatRange: { first: 1, last: 2 } })?.runsOnInto?.ayah).toBe(2)
    // 2:2's yāʾ is said for the last 0.8 s of this file: the word is over where it begins.
    joined.set('1:2:1', { metMs: [2_200, 3_000] })
    const said = closing()
    expect(said?.runsOnInto?.meetingMs?.[0]).toBe(2_200)
    expect(said?.runsOnInto?.meetingMs?.[1]).toBeGreaterThanOrEqual(3_000)
    expect([said?.durationMs, said?.spokenMs, said?.finished]).toEqual([1_700, 1_700, undefined])
    const held = closing({ positionMs: 2_500 })
    expect([held?.wordPosition, held?.finished, held?.runsOnInto?.ayah]).toEqual([2, true, 2])
  })
})

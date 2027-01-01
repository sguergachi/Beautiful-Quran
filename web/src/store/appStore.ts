/**
 * App store — paper stack, playback, bookmarks, root viewer.
 *
 * Paper stack: -1=Bookmarks, 0=Chapters, 1=Reader, 2=Settings.
 * When no surah is open, Settings occupies layer 1.
 *
 * Prefer [useAppSelector] in screens that do not need word-tick ink state so
 * Home / Bookmarks / Settings do not re-render on every karaoke boundary.
 */
import { useCallback, useRef, useSyncExternalStore } from 'react'
import type { ActiveWord, Reciter, RunsOnInto, Surah, SurahContent, Segment, Word } from '../data/models'
import { dictionaryEntry, type DictionaryEntry } from '../data/dictionary'
import { lexiconEntry, type LexiconEntry } from '../data/lexicon'
import { QuranRepository } from '../data/repository'
import {
  annotationKey,
  loadAnnotations,
  saveAnnotations,
  withAnnotation,
  type AnnotationMap,
} from '../data/annotations'
import { readingEnglish } from '../data/readingEnglish'
import { runtimeMushafCache } from '../data/runtimeMushaf'
import { texts } from '../data/texts'
import type { TranslationEdition } from '../shared/Translation'
import { translationOf } from '../data/translations'
import {
  loadBookmarks,
  loadSettings,
  normalizeSettings,
  pausesBetweenVerses,
  pinnedChoice,
  reciterChoice,
  saveBookmarks,
  saveSettings,
  toggleBookmark,
  type Bookmark,
  type Settings,
} from '../data/settings'
import { PreparedTimings } from '../shared/HighlightEngine'
import {
  BASMALAH_PLAYLIST_AYAH,
  SURAH_FATIHA,
  surahOpensWithBasmalahPreface,
} from '../shared/Basmalah'
import { sampleHighlight, highlightFrame, suspendHighlight, type HighlightFrame, type HighlightSyncState } from '../shared/HighlightSync'
import { highlightTimeline } from '../playback/highlightTimeline'
import { tarjiSignal } from '../playback/tarjiSignal'
import type { VerseLoudness } from '../shared/VerseLoudness'
import { verseBeatMs, verseLight, type VoiceTrack } from '../shared/VerseVoice'
import { rewindPlan, type Rewind } from '../shared/RepeatRewind'
import { runsOn } from '../shared/VerseJoins'
import { stopBoundaries, type AudibleSilence } from '../shared/WaslByVoice'
import { heardMs as heardAt } from '../shared/OutputLatency'
import { clockSample } from '../playback/clockSample'
import {
  fastForwardAction,
  midpointMs,
  nextConsumedAyah,
} from '../shared/FastForwardPolicy'
import { getTuning, MIN_MEETING_MS, readerLead } from '../ui/reader/InkEngine'
import { connection } from '../shared/tajweedPacing'
import { player, type PlayerState } from '../playback/player'
import { backRestartsVerse } from '../playback/backSeek'
import { hasPlaybackSession, nextPlaybackSession } from './playbackSession'
import {
  readerHighlightKey,
  readerHighlightState,
  WordTapVoiceWait,
} from '../ui/reader/ReaderHighlightState'
import {
  BOOKMARKS_LAYER,
  COVER_LAYER,
  READER_LAYER,
  SETTINGS_LAYER,
  hasReaderOpen,
  settingsLayerFor,
  underlyingLayer,
  sheetAtLayer,
  type StackLayer,
} from '../ui/paper/stack'
import { wordClipBounds } from '../ui/root/wordClipBounds'
import {
  composeShareText,
  inQuranOrder,
  onLeaveReaderSheet,
  onMarkTap,
  onVerseTap,
  toggleGatheredAyah,
  type AyahRef,
  type ShareVerse,
} from '../share/gather'
import { renderShareCard } from '../share/shareImage'
import type { ReaderOpenIntent } from '../ui/reader/readerOpening'
import { BOOK_SPREAD_QUERY, bookSpreadEnabled, leavesReader, readerVisible } from '../ui/paper/bookSpread'
import { opensWithVoice } from './opensWithVoice'

export type Sheet = 'bookmarks' | 'home' | 'reader' | 'settings'

/** The verse whose tafsir is open, and where on the sheet its ink spreads from (0–1). */
export interface TafsirPageState {
  chapter: SurahContent
  ayah: number
  origin: { x: number; y: number }
}

/** Whether a reference page, the word viewer's or the tafsir's, lies over the reader. */
export const referencePageOpen = (state: Pick<AppState, 'rootViewer' | 'tafsirPage'>) =>
  state.rootViewer != null || state.tafsirPage != null

export interface RootViewerState {
  surahId: number
  ayah: number
  position: number
  arabic: string
  translation: string
  transliteration: string
  root: string
  lemma: string
  pos: string
  features: string
  occurrenceCount: number
  lemmas: {
    lemma: string
    pos: string
    occurrenceCount: number
    gloss: string
  }[]
  occurrences: {
    surahId: number
    ayahNumber: number
    position: number
    arabic: string
    translation: string
    surahNameTransliteration: string
  }[]
  /** Lane's article for this root; null while loading or when he has none. */
  lexicon: LexiconEntry | null
  /** English Wiktionary senses for this lemma; null while loading or on miss. */
  dictionary: DictionaryEntry | null
  /** True while the header speaker is auditioning this word. */
  isPlayingWord: boolean
  /**
   * Which page of a desktop spread the word stands on. The viewer is laid
   * over the other one, so the word stays in sight.
   */
  origin: 'recto' | 'verso'
}

const WORD_CLIP_POLL_MS = 16
const WORD_CLIP_READY_TIMEOUT_MS = 4_000
const WORD_CLIP_SEEK_SLACK_MS = 40
/** How far ahead of the voice a rewind found late must start. */
const LATE_REWIND_MARGIN_MS = 400

/** Longest a word tap may hold the stream-wait cover off (Android parity). */
const WORD_TAP_VOICE_WAIT_MAX_MS = 30_000
/** How long an open reader has to take the next chapter before it simply loads. */
const HAND_OFF_WAIT_MS = 1_000

export interface AppState {
  ready: boolean
  error: string | null
  loadLabel: string
  /** 0..1 while the DB bytes stream in; null for indeterminate phases. */
  loadProgress: number | null
  /** Paper-stack position: -1 Bookmarks · 0 Chapters · 1 Reader · 2 Settings. */
  stackLayer: StackLayer
  /** Paper beneath Settings; closing the sheet returns here. */
  settingsOrigin: StackLayer
  /** Derived top sheet name (for labels / legacy checks). */
  sheet: Sheet
  surahs: Surah[]
  reciters: Reciter[]
  settings: Settings
  bookmarks: Bookmark[]
  /** Reader-written verse notes by `annotationKey` (Android `AnnotationRepository`). */
  annotations: AnnotationMap
  /** Moves when the stored commentary changes. */
  textsRevision: number
  /** Moves when the verses read in another translation. */
  renderRevision: number
  content: SurahContent | null
  player: PlayerState
  /** A verse is loaded *for listening* (not just parked by a chapter open):
   * drives the cover's transport (see [nextPlaybackSession]). */
  playbackSession: boolean
  activeWord: ActiveWord | null
  /**
   * True from a word tap or midpoint skip until its sought word is heard: that
   * seek's own download wait never puts the page under the stream-wait cover
   * (Android `ReaderViewModel.wordTapAwaitingVoice`).
   */
  wordTapAwaitingVoice: boolean
  /** Playback generation, available even before the first word of a restart. */
  inkActivation: number
  activeAyah: number | null
  scrollAyah: number | null
  /** The next verse, uncovering near the end of a pause between verses. */
  openingAyah: number | null
  activeBasmalah: boolean
  hasTimings: boolean
  rootViewer: RootViewerState | null
  /** True while the ink-bleed exit hole is animating; data stays until it ends. */
  rootViewerClosing: boolean
  tafsirPage: TafsirPageState | null
  /** As [rootViewerClosing]. */
  tafsirPageClosing: boolean
  followEnabled: boolean
  /**
   * Session-only verse the reader should settle on when a chapter opens.
   * Not Continue Listening — that only tracks verses actually recited
   * ([settings.lastSurah] / [settings.lastAyah]).
   */
  openAyah: number
  readingPlace: AyahRef | null
  /** Bumps for each explicit reader open, including a bookmark in the current surah. */
  readerOpenRevision: number
  readerOpenIntent: ReaderOpenIntent
  /**
   * Pending home word-search flash — set by [openSurah] with a word position,
   * consumed by the reader after focus settles.
   */
  /** The chapter a finished recitation hands on to, for the open scroll reader to turn to. */
  chapterHandOff: number | null
  pendingSearchFlash: {
    ayah: number
    wordPosition: number
    wordPositions: number[]
    text?: string
  } | null
  /** Gather mode — ordered verses to send. Survives a chapter turn. */
  gathering: boolean
  gatherSelection: { surahId: number; ayah: number }[]
  shareError: string | null
  /** Which export is being prepared (Android ShareUiState.preparingText/Image). */
  sharePreparing: 'text' | 'image' | null
}

type Listener = () => void

function deriveSheet(stackLayer: StackLayer, hasReader: boolean): Sheet {
  return sheetAtLayer(stackLayer, hasReader)
}

/**
 * Surah timings plus, for preface surahs, Al-Fatihah 1:1 segments under
 * [BASMALAH_PLAYLIST_AYAH] so the lead-in clip and the calligraphy wash share
 * the same word clock. Android `ReaderViewModel.timingsWithBasmalahLeadIn`.
 */
function withBasmalahLeadIn(
  map: Map<number, Segment[]>,
  reciterId: number,
  surahId: number,
): Map<number, Segment[]> {
  if (!surahOpensWithBasmalahPreface(surahId)) return map
  const basmalah = QuranRepository.timings(reciterId, SURAH_FATIHA).get(1)
  if (!basmalah) return map
  // The repository caches its maps, so copy before adding the sentinel.
  return new Map(map).set(BASMALAH_PLAYLIST_AYAH, basmalah)
}

class AppStore {
  private listeners = new Set<Listener>()
  private prepared = new Map<number, PreparedTimings>()
  /** Raw timing segments for the open surah — PreparedTimings built on demand. */
  private timingSegments = new Map<number, Segment[]>()
  private lastActiveKey = ''
  private lastEmitKey = ''
  private highlightSync: HighlightSyncState | null = null
  private timingRevision = 0
  private observedPlayerInk = 0
  private readonly emptyTimings = PreparedTimings.prepare([])
  /** Bumps on genuine seeks so replaying the same Active word restarts ink. */
  private inkActivation = 0
  /**
   * Provisional UI seek target, consumed once that ayah is observed.
   * V2 waits for the player's authoritative revision before resetting time;
   * this mark only prevents an extra UI activation at acknowledgment.
   */
  private forcedHighlight: { ayah: number; seekMs: number } | null = null
  /** Bumps when a newer openSurah supersedes an in-flight peel→load. */
  private openToken = 0
  /** Bumps when a chapter or reciter supersedes an in-flight timing fetch. */
  private timingLoadToken = 0
  /**
   * Reading session captured when the root viewer opened. Normal close restores
   * the chapter queue; autoplay only when [wasPlaying]. Concordance jumps
   * discard it. The isolated word speaker may move the playhead — this
   * snapshot is the source of truth for restore (Android
   * [ReaderPlaybackSnapshot] parity).
   */
  private rootViewerSnapshot: {
    ayah: number
    positionMs: number
    wasPlaying: boolean
  } | null = null
  /** Cancels an in-flight word-clip poll / ready wait. */
  private wordClipToken = 0
  private wordClipTimer: ReturnType<typeof setTimeout> | null = null
  /**
   * Long-ayah midpoint skip already issued for this ayah (0 = none).
   * Decided by intent, not positionMs, because seeks are async — a second FF
   * before position catches up must not re-seek midpoint (#560).
   */
  private longAyahMidpointConsumed = 0
  /** Chapter holding the listening session; see [nextPlaybackSession]. */
  private playbackSessionSurah: number | null = null

  state: AppState = {
    ready: false,
    error: null,
    loadLabel: 'Opening the book…',
    loadProgress: null,
    stackLayer: COVER_LAYER,
    settingsOrigin: COVER_LAYER,
    sheet: 'home',
    surahs: [],
    reciters: [],
    settings: loadSettings(),
    bookmarks: loadBookmarks(),
    annotations: loadAnnotations(),
    textsRevision: 0,
    renderRevision: 0,
    content: null,
    player: player.getState(),
    playbackSession: false,
    activeWord: null,
    wordTapAwaitingVoice: false,
    inkActivation: 0,
    activeAyah: null,
    scrollAyah: null,
    openingAyah: null,
    activeBasmalah: false,
    hasTimings: false,
    rootViewer: null,
    rootViewerClosing: false,
    tafsirPage: null,
    tafsirPageClosing: false,
    followEnabled: true,
    openAyah: 1,
    readingPlace: null,
    readerOpenRevision: 0,
    readerOpenIntent: 'chapter',
    pendingSearchFlash: null,
    chapterHandOff: null,
    gathering: false,
    gatherSelection: [],
    shareError: null,
    sharePreparing: null,
  }

  constructor() {
    runtimeMushafCache?.subscribe(() => {
      QuranRepository.invalidateRuntimeMushafViews()
      if (runtimeMushafCache.status().lastError === 'revoked') texts.clear()
      const current = this.state.content
      if (current) this.set({ content: QuranRepository.surahContent(current.surah.id) })
    })
    readingEnglish.subscribe((riwaya) => {
      QuranRepository.invalidateReading(riwaya)
      const current = this.state.content
      if (current && riwaya === QuranRepository.riwaya()) this.set({ content: QuranRepository.surahContent(current.surah.id) })
    })
    runtimeMushafCache?.subscribeDiagnostics(() => {
      if (this.state.ready) return
      const status = runtimeMushafCache.status()
      if (status.phase === 'refreshing') {
        const progress = runtimeMushafCache.downloadProgress()
        const loadLabel = runtimeMushafCache.haveRequestsSettled() && status.apiCalls > 0
          ? `Saving Quran pages… ${status.apiCalls} requests complete`
          : progress != null && progress.completed === progress.total
            ? 'Checking Quran pages…'
            : progress
              ? `Downloading Quran pages… ${progress.completed} of ${progress.total} requests`
          : status.apiCalls > 0
            ? `Downloading Quran pages… ${status.apiCalls} API requests`
            : 'Preparing Quran pages…'
        this.set({
          loadLabel,
          loadProgress: runtimeMushafCache.haveRequestsSettled() ? 1 : progress?.fraction ?? null,
        })
      }
    })
    texts.subscribe(() => {
      this.set({ textsRevision: this.state.textsRevision + 1 })
      // The chosen translation arrived, or was deleted.
      if (this.state.ready && this.renderedBy !== this.chosenRendering()) this.renderAgain()
    })
    // Frozen out of sight, the clock is told nothing: hold it until the next sample.
    if (typeof document !== 'undefined') document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'hidden' && this.highlightSync) {
        this.highlightSync = suspendHighlight(this.highlightSync, performance.now() * 1e6)
        if (highlightTimeline.state) highlightTimeline.state = this.highlightSync
      }
    })
    window.addEventListener('online', () => {
      void runtimeMushafCache?.refreshIfNeeded()
      texts.refreshIfNeeded(this.state.settings)
      readingEnglish.retry()
      this.retryTimings()
    })
    player.subscribe((ps) => {
      const prev = this.state.player
      this.playbackSessionSurah = nextPlaybackSession(this.playbackSessionSurah, prev, ps)
      this.state = { ...this.state, player: ps, playbackSession: hasPlaybackSession(this.playbackSessionSurah, ps) }
      this.recomputeActive(ps)
      // A word tap's wait ends the first time its landed seek is audible.
      if (this.wordTapWait?.heard(
        ps.inkGeneration ?? 0, ps.isPlaying, ps.isBuffering, ps.advances !== false,
      )) {
        this.endWordTapWait()
      }

      // Continue Listening tracks verses actually recited, not open/scroll.
      // Quiet chapter open parks a new nowPlaying while pause is async — never
      // treat a surah identity change while already "playing" as a listen.
      const np = ps.nowPlaying
      if (ps.isPlaying && np != null && np.ayah >= 1) {
        const surahChanged = prev.nowPlaying?.surahId !== np.surahId
        const ayahChanged = prev.nowPlaying?.ayah !== np.ayah
        const startedPlaying = !prev.isPlaying
        if (startedPlaying) this.retryTimings()
        if (startedPlaying || (!surahChanged && ayahChanged)) {
          // The page's own verse stands while the reader is away from the voice.
          this.rememberListened(np.surahId, np.ayah, this.state.followEnabled)
        }
      }

      const finished = ps.finishedSurahId ?? null
      if (finished != null && finished !== (prev.finishedSurahId ?? null)) this.playOn(finished)

      // Emit only on UI-visible changes — not every 33 ms position tick.
      // Chrome recess is derived in ReaderScreen from debounced recitingActive
      // (not raw isPlaying) so ayah joins do not flash the faded chrome.
      const emitKey = [
        ps.isPlaying,
        ps.isBuffering,
        ps.nowPlaying?.surahId,
        ps.nowPlaying?.ayah,
        ps.repeatMode,
        ps.repeatRange?.first,
        ps.repeatRange?.last,
        ps.speed,
        ps.error ?? '',
        this.lastActiveKey,
      ].join('|')
      if (emitKey !== this.lastEmitKey) {
        this.lastEmitKey = emitKey
        this.emit()
        return
      }
      // Still emit if nowPlaying identity changed without key catch
      if (
        prev.nowPlaying?.surahId !== ps.nowPlaying?.surahId ||
        prev.nowPlaying?.ayah !== ps.nowPlaying?.ayah ||
        prev.isPlaying !== ps.isPlaying ||
        prev.isBuffering !== ps.isBuffering ||
        prev.repeatMode !== ps.repeatMode ||
        prev.error !== ps.error
      ) {
        this.emit()
      }
    })
  }

  subscribe = (fn: Listener) => {
    this.listeners.add(fn)
    return () => this.listeners.delete(fn)
  }

  getSnapshot = () => this.state

  private emit() {
    for (const fn of this.listeners) fn()
  }

  private set(partial: Partial<AppState>) {
    this.state = { ...this.state, ...partial }
    this.emit()
  }

  private hasReader(): boolean {
    // Match App.tsx — retain the sheet check for transient reader ownership.
    return hasReaderOpen(this.state.content, this.state.sheet)
  }

  /** Animate / snap the paper stack to a layer. */
  setStackLayer(layer: number, settingsOrigin?: StackLayer) {
    const max = settingsLayerFor(this.hasReader())
    const min = this.state.bookmarks.length > 0 ? BOOKMARKS_LAYER : COVER_LAYER
    const stackLayer = Math.max(min, Math.min(max, Math.round(layer))) as StackLayer
    const sheet = deriveSheet(stackLayer, this.hasReader())
    // Popping Settings reveals its original paper, including an open word sheet.
    if (this.state.sheet !== 'settings' && (sheet === 'home' || sheet === 'bookmarks')) {
      this.closeReferencePage(false)
    }
    const leave = onLeaveReaderSheet(this.state.gathering && leavesReader(
      bookSpreadEnabled(window.matchMedia(BOOK_SPREAD_QUERY).matches, this.state.settings.pagePresentation),
      this.state.stackLayer, stackLayer, this.hasReader(),
      this.state.settings.readingLayout === 'mushaf',
    ))
    this.set({
      stackLayer,
      sheet,
      ...(sheet === 'settings' && this.state.sheet !== 'settings'
        ? { settingsOrigin: settingsOrigin ?? this.state.stackLayer } : {}),
      ...(leave.type === 'exit' ? { gathering: false, gatherSelection: [], shareError: null } : {}),
    })
  }

  /** Peel one sheet back (Settings → Reader → Chapters). */
  goBack() {
    // Settings lies above any word sheet already on the opening page.
    if (this.state.sheet === 'settings') {
      this.setStackLayer(underlyingLayer(this.state.stackLayer, this.hasReader(), this.state.settingsOrigin))
      return
    }
    // Match Android: only consume back while the bleed is open (not mid-exit).
    if (this.state.rootViewer && !this.state.rootViewerClosing) {
      this.closeRootViewer()
      return
    }
    if (this.state.tafsirPage && !this.state.tafsirPageClosing) {
      this.closeTafsir()
      return
    }
    if (this.state.gathering && readerVisible(
      bookSpreadEnabled(window.matchMedia(BOOK_SPREAD_QUERY).matches, this.state.settings.pagePresentation), this.state.stackLayer, this.hasReader(),
      this.state.settings.readingLayout === 'mushaf',
    )) {
      this.exitGather()
      return
    }
    if (this.state.stackLayer === BOOKMARKS_LAYER) {
      this.setStackLayer(COVER_LAYER)
    } else if (this.state.stackLayer > COVER_LAYER) {
      // Chapters is the bottom of Back (Android MainActivity BackHandler):
      // Bookmarks is reached by its own gesture, never by going back.
      this.setStackLayer(this.state.stackLayer - 1)
    }
  }

  /** Jump to a specific sheet by clicking its peek. */
  revealLayer(layer: StackLayer) {
    this.setStackLayer(layer)
  }

  async init() {
    try {
      await QuranRepository.ensureReady((p) => {
        if (p.phase === 'wasm') {
          this.set({ loadLabel: 'Preparing the reader…', loadProgress: null })
          return
        }
        if (p.phase === 'asm') {
          this.set({
            loadLabel: 'Preparing the reader (compatibility)…',
            loadProgress: null,
          })
          return
        }
        if (p.total > 0) {
          const pct = Math.min(99, Math.round((p.loaded / p.total) * 100))
          this.set({
            loadLabel: `Loading the book… ${pct}%`,
            loadProgress: Math.min(0.99, p.loaded / p.total),
          })
        } else {
          this.set({ loadLabel: 'Loading the book…', loadProgress: null })
        }
      })
      // Authenticated QF resources align onto the bundled canonical word rows.
      this.set({ loadLabel: 'Preparing Quran pages…', loadProgress: null })
      await runtimeMushafCache.restore()
      const surahs = QuranRepository.surahs()
      const reciters = QuranRepository.reciters()
      QuranRepository.writeForReciter(this.state.settings.reciterId)
      QuranRepository.renderIn(this.state.settings.translationEdition)
      this.set({
        ready: true,
        surahs,
        reciters,
        error: null,
        loadLabel: '',
        loadProgress: 1,
      })
      texts.restore(this.state.settings)
      // Before the transport is chosen: a pause between verses keeps it off Gapless-5.
      void player.setVerseGap(this.state.settings.verseGapSeconds)
      player.setSkipRepeatedBasmalah(this.state.settings.skipRepeatedBasmalah)
      player.setPlaysOn(this.state.settings.autoplayNextChapter)
      player.setSpeed(this.state.settings.playbackSpeed)
      if (this.state.settings.gapless5Playback) {
        // Prefetch the Gapless-5 chunk at boot so the first Play can construct
        // AudioContext synchronously under the click (Firefox autoplay policy).
        void player.setGapless5Enabled(true)
      }
      // sql.js is main-thread only: warm one chapter per idle slice instead of
      // freezing the opening ceremony with a single whole-Quran object scan.
      void QuranRepository.preloadAllSurahContent(this.state.settings.lastSurah)
      // Only install the offline worker after a successful boot so a failed
      // first paint cannot pin a poisoned shell in the Cache API.
      void import('../swRegistration').then((m) => m.registerServiceWorker(this.state.settings.reciterId))
    } catch (e) {
      // The raw cause (sql.js / wasm / fetch detail) is for the console only.
      console.warn('[boot] Quran data failed to load', e)
      this.set({
        ready: false,
        loadProgress: null,
        error: "Couldn't open the Quran · check your connection",
      })
    }
  }

  setSheet(sheet: Sheet) {
    if (sheet === 'bookmarks') this.setStackLayer(BOOKMARKS_LAYER)
    else if (sheet === 'home') this.setStackLayer(COVER_LAYER)
    else if (sheet === 'reader') this.setStackLayer(READER_LAYER)
    else this.setStackLayer(settingsLayerFor(this.hasReader()))
  }

  /** Hold ﴿N﴾ to enter gather with that verse (pauses); once inside, taps toggle. */
  onMarkTap(surahId: number, ayah: number) {
    if (surahId < 1 || ayah < 1) return
    const action = onMarkTap(this.state.gathering, { surahId, ayah })
    if (action.type === 'enter') this.enterGather(action.ref)
    else if (action.type === 'toggle') this.toggleGather(action.ref)
  }

  /** A verse body toggles only while already gathering. */
  onVerseTap(surahId: number, ayah: number) {
    if (!this.state.gathering || surahId < 1 || ayah < 1) return
    const action = onVerseTap(true, { surahId, ayah })
    if (action.type === 'toggle') this.toggleGather(action.ref)
  }

  exitGather() {
    this.set({ gathering: false, gatherSelection: [], shareError: null })
  }

  /** More panel's Share verses (Android #996): gather with nothing chosen yet. */
  beginGather() {
    if (this.state.gathering) return
    player.pause()
    this.set({ gathering: true, gatherSelection: [], shareError: null })
  }

  private enterGather(ref: AyahRef) {
    player.pause()
    this.set({
      gathering: true,
      gatherSelection: [ref],
      shareError: null,
    })
  }

  private toggleGather(ref: AyahRef) {
    this.set({
      gatherSelection: toggleGatheredAyah(this.state.gatherSelection, ref),
      shareError: null,
    })
  }

  private shareVerses(): ShareVerse[] {
    return inQuranOrder(this.state.gatherSelection).map((ref) => {
      const content = QuranRepository.surahContent(ref.surahId)
      const ayah = content.ayahs.find((item) => item.number === ref.ayah)
      return {
        arabic: ayah?.text ?? '',
        translation: ayah?.rendering ?? ayah?.translation ?? '',
        surahNameTransliteration: content.surah.nameTransliteration,
        surahId: ref.surahId,
        ayah: ref.ayah,
      }
    })
  }

  /** Image: the paper card, via the system share sheet or a downloaded PNG. */
  async shareGatheredImage(): Promise<void> {
    if (!this.state.gathering || this.state.gatherSelection.length === 0 || this.state.sharePreparing) return
    this.set({ sharePreparing: 'image', shareError: null })
    try {
      const blob = await renderShareCard(this.shareVerses())
      const file = new File([blob], 'beautiful-quran.png', { type: 'image/png' })
      if (navigator.canShare?.({ files: [file] })) {
        await navigator.share({ files: [file] })
      } else {
        const url = URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = 'beautiful-quran.png'
        document.body.appendChild(link)
        link.click()
        link.remove()
        window.setTimeout(() => URL.revokeObjectURL(url), 1000)
      }
      // Sent: the gather is done (Android ShareHost exits after the chooser).
      this.set({ sharePreparing: null })
      this.exitGather()
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        this.set({ sharePreparing: null })
        return
      }
      console.warn('[share] image share failed', error)
      this.set({ sharePreparing: null, shareError: "Couldn't create the image. Please try again." })
    }
  }

  /** Quote: the system share sheet, or the clipboard when share is unavailable. */
  async shareGatheredText(): Promise<void> {
    if (!this.state.gathering || this.state.gatherSelection.length === 0 || this.state.sharePreparing) return
    const text = composeShareText(this.shareVerses())
    if (!text) {
      this.set({ shareError: "Couldn't load those verses. Please try again." })
      return
    }
    this.set({ sharePreparing: 'text', shareError: null })
    try {
      if (navigator.share) {
        await navigator.share({ text })
      } else {
        await navigator.clipboard.writeText(text)
      }
      this.set({ sharePreparing: null })
      this.exitGather()
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        this.set({ sharePreparing: null })
        return
      }
      console.warn('[share] text share failed', error)
      this.set({ sharePreparing: null, shareError: "Couldn't prepare the share. Please try again." })
    }
  }

  /** The downloaded translation every chapter prepared so far is in, open or not. */
  private renderedBy: TranslationEdition | undefined

  private chosenRendering(): TranslationEdition | undefined {
    const chosen = this.state.settings.translationEdition
    return translationOf(chosen)?.downloaded ? chosen : undefined
  }

  /** Reads every chapter again in the chosen translation, the open one at once. */
  private renderAgain() {
    QuranRepository.renderIn(this.state.settings.translationEdition)
    this.renderedBy = this.chosenRendering()
    const current = this.state.content
    this.set({
      renderRevision: this.state.renderRevision + 1,
      ...(current ? { content: QuranRepository.surahContent(current.surah.id) } : null),
    })
  }

  updateSettings(patch: Partial<Settings>) {
    const settings = normalizeSettings({ ...this.state.settings, ...patch })
    // Leaving developer mode changes the layout without naming it.
    const layoutChanged = settings.readingLayout !== this.state.settings.readingLayout
    saveSettings(settings)
    // The words change with the voice, in one commit.
    const content = patch.reciterId != null && QuranRepository.writeForReciter(patch.reciterId) && this.state.content
    this.set({ settings, ...(content ? { content: QuranRepository.surahContent(content.surah.id) } : null) })
    if (patch.tafsirEnabled != null || patch.tafsirEdition || patch.translationEdition || patch.keptTexts) {
      texts.refreshIfNeeded(settings)
      this.readTextsNear()
    }
    if (patch.translationEdition) this.renderAgain()
    if (patch.playbackSpeed != null) player.setSpeed(patch.playbackSpeed)
    if (patch.verseGapSeconds != null) void player.setVerseGap(settings.verseGapSeconds)
    if (patch.skipRepeatedBasmalah != null) player.setSkipRepeatedBasmalah(settings.skipRepeatedBasmalah)
    if (patch.autoplayNextChapter != null) player.setPlaysOn(settings.autoplayNextChapter)
    if (patch.gapless5Playback != null) {
      void player.setGapless5Enabled(settings.gapless5Playback)
    }
    if (patch.reciterId != null && this.state.content) {
      const reciter = this.state.reciters.find((r) => r.id === patch.reciterId)
      if (reciter) void this.reloadTimingsAndReciter(reciter)
    }
    if (layoutChanged && this.state.content && this.state.readingPlace) {
      if (settings.readingLayout === 'mushaf' && this.state.gathering) {
        this.exitGather()
      }
      const { surahId, ayah } = this.state.readingPlace
      const layer = this.state.stackLayer
      const origin = this.state.settingsOrigin
      // The same place in the other layout: no verse was asked for, so a
      // paused recitation is not moved to it.
      this.openReading(surahId, ayah, this.state.followEnabled || !this.state.player.isPlaying)
      this.setStackLayer(layer, origin)
    }
  }

  /** Choose the voice; choosing one also keeps it among the favourites. */
  selectReciter(id: number) {
    this.updateSettings(reciterChoice(this.state.settings, id))
  }

  /** Pin a chapter to the top of Chapters, or return it to its place. */
  togglePinnedSurah(id: number) {
    this.updateSettings(pinnedChoice(this.state.settings, id))
  }

  private async reloadTimingsAndReciter(reciter: Reciter) {
    const content = this.state.content
    if (!content) return
    const token = ++this.timingLoadToken
    const surahId = content.surah.id
    const np = this.state.player.nowPlaying
    const loaded = np?.surahId === surahId
    const ayah = loaded ? np.ayah : this.state.openAyah
    const playing = loaded && this.state.player.isPlaying
    ++this.timingRevision
    this.timingSegments = new Map()
    this.prepared = new Map()
    // The new voice takes over where the old one was, in the whole chapter:
    // a repeat range set before it must still find its first verse.
    if (np != null && !loaded && this.state.player.isPlaying) {
      // The voice is in another chapter: it goes on there in the new reciter,
      // and this page's queue waits for a Play here.
      this.reciteElsewhere(np.surahId, Math.max(1, np.ayah), reciter)
    } else {
      // The page's queue is loaded now; one still waiting holds the old voice.
      this.loadOpenAudio = null
      player.loadSurah(content, reciter, 1, { warm: playing, quiet: true })
      if (playing) void player.playLoadedFromAyah(Math.max(1, ayah))
      else if (ayah > 1) void player.seekToAyah(ayah)
    }
    this.set({ hasTimings: false })
    await this.loadTimings(reciter, surahId, Math.max(1, ayah), token)
  }

  /** Recite a chapter the page is not on; the page's own waits for a Play here. */
  private reciteElsewhere(surahId: number, ayah: number, reciter: Reciter) {
    player.loadSurah(QuranRepository.surahContent(surahId), reciter, 1, { warm: true, quiet: true })
    void player.playLoadedFromAyah(ayah)
    const content = this.state.content
    this.loadOpenAudio = content == null || content.surah.id === surahId ? null : () => {
      this.loadOpenAudio = null
      player.loadSurah(content, reciter, this.state.openAyah, { warm: false, quiet: true })
    }
  }

  /** Word timings for the open chapter; [token] drops an answer nobody waits for. */
  private async loadTimings(reciter: Reciter, surahId: number, ayah: number, token: number) {
    if (token !== this.timingLoadToken) return
    try {
      await QuranRepository.ensureTimings(reciter.id)
    } catch {
      // The chapter recites without its ink until [retryTimings] succeeds.
      return
    }
    if (token !== this.timingLoadToken) return
    const map = withBasmalahLeadIn(
      QuranRepository.timings(reciter.id, surahId),
      reciter.id,
      surahId,
    )
    ++this.timingRevision
    this.timingSegments = map
    this.ensurePrepared(ayah)
    this.ensurePrepared(ayah + 1)
    this.recomputeActive(this.state.player)
    this.set({ hasTimings: reciter.hasTimings && map.size > 0 })
  }

  /** Timings that failed to load are asked for again on Play and on reconnect. */
  private retryTimings() {
    const surahId = this.state.content?.surah.id
    const reciter = this.state.reciters.find((r) => r.id === this.state.settings.reciterId)
    if (surahId == null || !reciter?.hasTimings || this.state.hasTimings) return
    void this.loadTimings(reciter, surahId, this.state.openAyah, this.timingLoadToken)
  }

  /** Build PreparedTimings for [ayah] on first use (open must not prep the whole surah). */
  private ensurePrepared(ayah: number): PreparedTimings | null {
    if (ayah < 1) return null
    const existing = this.prepared.get(ayah)
    if (existing) return existing
    const segs = this.timingSegments.get(ayah)
    if (!segs || segs.length === 0) return null
    const prepared = PreparedTimings.prepare(segs)
    this.prepared.set(ayah, prepared)
    return prepared
  }

  /**
   * Decode one chapter into the repository cache before navigation commits.
   * Home calls this on hover, focus, and pointer-down so the subsequent click
   * only swaps already-materialized data into the paper stack.
   */
  prepareSurah(surahId: number) {
    QuranRepository.surahContent(surahId)
  }

  /** [followsVoice]: the open asks for the recitation, not for [ayah] itself
   * (the play bar, Continue); see [opensWithVoice]. */
  openReading(surahId: number, ayah: number, followsVoice = false) {
    this.openSurah(surahId, ayah, undefined, undefined, [], 'reading', followsVoice)
  }

  /** Remember settled paper for this session only (link + return page).
   * Each chapter's own place is persisted by the reader
   * (data/chapterPlaces.ts), Continue Listening by [rememberListened]. */
  rememberReading = (place: AyahRef) => {
    const surah = this.state.surahs.find((item) => item.id === place.surahId)
    if (!surah || !Number.isInteger(place.ayah) || place.ayah < 1 || place.ayah > surah.ayahCount) return
    const previous = this.state.readingPlace
    if (previous?.surahId === place.surahId && previous.ayah === place.ayah) return
    this.set({ readingPlace: place })
    this.readTextsNear()
  }

  /** A chapter or the tafsir page was opened: a download held up tries again at once. */
  private openTextsNear() {
    this.readTextsNear()
    texts.refreshIfNeeded(this.state.settings)
  }

  /** Works still downloading start from the verse in hand: the tafsir page's, or the reader's. */
  private readTextsNear() {
    const { tafsirPage, readingPlace, surahs } = this.state
    const place = tafsirPage ? { surahId: tafsirPage.chapter.surah.id, ayah: tafsirPage.ayah } : readingPlace
    const before = surahs.filter((surah) => surah.id < (place?.surahId ?? 0)).reduce((sum, surah) => sum + surah.ayahCount, 0)
    texts.near(place && { surahId: place.surahId, verseId: before + place.ayah })
  }

  /** Queues the opened chapter's audio; null once that is done. */
  private loadOpenAudio: (() => void) | null = null

  openSurah(
    surahId: number,
    ayah = 1,
    wordPosition?: number,
    searchText?: string,
    wordPositions: number[] = [],
    intent: AppState['readerOpenIntent'] = 'chapter',
    followsVoice = false,
  ) {
    const reciter =
      this.state.reciters.find((r) => r.id === this.state.settings.reciterId) ??
      this.state.reciters[0]
    if (!reciter) return

    // openAyah is session navigation only — Continue Listening stays put until
    // the user actually plays a verse (see [rememberListened]).
    const openAyah = Math.max(1, ayah)
    const readerOpenRevision = this.state.readerOpenRevision + 1
    const readerOpenIntent = wordPosition != null ? 'reading' : intent
    const flashWord = wordPosition != null && wordPosition >= 0 ? wordPosition : null
    const flash = flashWord != null
      ? {
          ayah: openAyah,
          wordPosition: flashWord,
          wordPositions: [...new Set([
            ...wordPositions.filter((position) => position > 0),
            ...(flashWord > 0 ? [flashWord] : []),
          ])],
          text: searchText,
        }
      : null
    // Navigating away from the lexicon never resumes the pre-open session.
    const rootViewerClosing = this.state.rootViewer != null
    if (rootViewerClosing) {
      this.rootViewerSnapshot = null
      this.stopWordAudition(true)
    }

    const tafsirPageClosing = this.state.tafsirPage != null

    // Same chapter already loaded — peel only (no remount). The CSS sheet
    // glide is the whole point of this path.
    if (this.state.content?.surah.id === surahId) {
      const withVoice = opensWithVoice({
        player: this.state.player,
        surahId,
        ayah: openAyah,
        intent: readerOpenIntent,
        followsVoice,
      })
      this.set({
        stackLayer: READER_LAYER,
        sheet: 'reader',
        openAyah,
        readingPlace: { surahId, ayah: openAyah },
        readerOpenRevision,
        readerOpenIntent,
        followEnabled: withVoice,
        rootViewer: this.state.rootViewer,
        rootViewerClosing,
        tafsirPageClosing,
        pendingSearchFlash: flash,
      })
      this.openTextsNear()
      // Paused: Play goes on from the verse asked for (Android's parked jump).
      if (!withVoice && !this.state.player.isPlaying) void this.seekToAyah(openAyah)
      return
    }

    const token = ++this.openToken
    const timingToken = ++this.timingLoadToken

    // Materialize chapter text before changing sheets. Most clicks hit the
    // pointer/focus cache warmed by Home; cold programmatic opens do the same
    // work while the current paper remains visible, never on an empty reader.
    const content = QuranRepository.surahContent(surahId)
    if (token !== this.openToken) return

    // Never let highlight lookups from the previous chapter leak into the new
    // sheet while audio metadata hydrates independently.
    ++this.timingRevision
    this.timingSegments = new Map()
    this.prepared = new Map()
    this.longAyahMidpointConsumed = 0

    // One state commit: the first reader frame already contains Quran text.
    this.set({
      stackLayer: READER_LAYER,
      sheet: 'reader',
      content,
      openAyah,
      readingPlace: { surahId, ayah: openAyah },
      readerOpenRevision,
      readerOpenIntent,
      hasTimings: false,
      activeWord: null,
      activeAyah: null,
      scrollAyah: null,
      openingAyah: null,
      activeBasmalah: false,
      // A verse asked for in the chapter being recited is shown, not chased.
      followEnabled: opensWithVoice({
        player: this.state.player, surahId, ayah: openAyah, intent: readerOpenIntent, followsVoice,
      }),
      rootViewer: this.state.rootViewer,
      rootViewerClosing,
      tafsirPageClosing,
      pendingSearchFlash: flash,
    })
    this.openTextsNear()

    // Audio and timings begin only after the content-bearing reader frame has
    // been handed to the browser. Neither can delay chapter navigation.
    this.loadOpenAudio = () => {
      this.loadOpenAudio = null
      if (token !== this.openToken) return
      // Back on the voice's own chapter, its queue and place are already here.
      const held = this.state.player.nowPlaying
      if (held != null && held.surahId === surahId && held.reciterId === reciter.id) {
        if (!followsVoice && !this.state.player.isPlaying && held.ayah !== openAyah) void this.seekToAyah(openAyah)
        return
      }
      player.loadSurah(content, reciter, ayah, { warm: false, quiet: true })
    }
    // A page in the background is given no frames, and nothing to wait for.
    const afterFrame = document.hidden
      ? (run: () => void) => void setTimeout(run, 0)
      : (run: () => void) => void requestAnimationFrame(run)
    afterFrame(() => {
      const runAudio = () => {
        // A voice reciting another chapter keeps the player (Android): this
        // one is queued only when something here is asked to play.
        const voice = this.state.player.nowPlaying
        if (this.state.player.isPlaying && voice != null && voice.surahId !== surahId) return
        if (token === this.openToken) this.loadOpenAudio?.()
      }
      setTimeout(runAudio, 0)

      // Timings are independent of the initial text render. Parse them in an
      // idle task and refresh the current highlight if Play was tapped first.
      const loadTimings = () => void this.loadTimings(reciter, surahId, ayah, timingToken)
      const ric = (
        globalThis as unknown as {
          requestIdleCallback?: (fn: () => void, opts?: { timeout: number }) => number
        }
      ).requestIdleCallback
      if (typeof ric === 'function') ric(loadTimings, { timeout: 250 })
      else setTimeout(loadTimings, 32)
    })
  }

  /** Clears the one-shot search-hit flash after the reader finishes pulsing. */
  clearSearchFlash() {
    if (this.state.pendingSearchFlash == null) return
    this.set({ pendingSearchFlash: null })
  }

  /**
   * Session open/jump anchor — Android reader focus without Continue update.
   * Rail jumps call this so Play starts here; Continue Listening only updates
   * when audio actually plays ([rememberListened]).
   */
  onAyahBecameActive(ayah: number) {
    if (!this.state.content || ayah < 1) return
    const clamped = Math.min(
      this.state.content.surah.ayahCount,
      Math.max(1, ayah),
    )
    if (this.state.openAyah === clamped) return
    this.set({ openAyah: clamped })
  }

  /**
   * Persist Continue Listening for a verse the user actually heard.
   * [surahId] may come from the player when content is briefly out of sync.
   */
  private rememberListened(surahId: number, ayah: number, anchorsPage = true) {
    if (surahId < 1 || surahId > 114 || ayah < 1) return
    const count = this.state.content?.surah.id === surahId
      ? this.state.content.surah.ayahCount
      : null
    const clamped = count != null ? Math.min(count, ayah) : ayah
    if (
      this.state.settings.lastSurah === surahId &&
      this.state.settings.lastAyah === clamped
    ) {
      return
    }
    const settings = {
      ...this.state.settings,
      lastSurah: surahId,
      lastAyah: clamped,
    }
    saveSettings(settings)
    this.set(anchorsPage ? { settings, openAyah: clamped } : { settings })
  }

  /**
   * Play / pause — Android reader `onPlayPause` parity when [opts] is passed.
   *
   * Without opts (home float): toggle the loaded clip, or start from lastAyah.
   * With opts from the reader: start at the selected / jumped ayah instead of
   * resuming the chapter-opening clip left by `openSurah` / `loadSurah`.
   */
  async playPause(opts?: {
    selectedAyah?: number
    pendingJump?: boolean
    /** When true, enable lyric follow in the same emit as play (no double render). */
    enableFollow?: boolean
  }) {
    if (!this.state.content) return
    const ps = this.state.player
    const content = this.state.content
    const np = ps.nowPlaying
    const thisSurahLoaded = np?.surahId === content.surah.id
    const selected =
      opts?.selectedAyah != null && opts.selectedAyah > 0
        ? opts.selectedAyah
        : this.state.settings.lastAyah || 1

    if (opts?.enableFollow && !ps.isPlaying) {
      // Batch before the player emit so React sees follow + isPlaying together.
      this.state = { ...this.state, followEnabled: true }
    }

    if (thisSurahLoaded) {
      if (ps.isPlaying) {
        await player.toggle()
        return
      }
      // Paused but loaded: a pending rail jump must start there — not resume
      // the chapter-opening clip parked by loadSurah.
      if (opts?.pendingJump) {
        this.noteInkRestart(selected, 0)
        await player.playLoadedFromAyah(selected)
        this.rememberListened(content.surah.id, selected)
        return
      }
      await player.toggle()
      return
    }

    await this.playAyah(selected)
  }

  /** Seek within the loaded playlist without forcing play (rail jump while loaded). */
  async seekToAyah(ayah: number) {
    this.noteInkRestart(ayah, 0)
    await player.seekToAyah(ayah)
  }

  /** Watches the tapped word's performance until it is heard (Android `WordTapVoiceWait`). */
  private wordTapWait: WordTapVoiceWait | null = null
  private wordTapTimer: number | null = null

  private beginWordTapWait() {
    this.endWordTapWait()
    this.wordTapWait = new WordTapVoiceWait((this.state.player.inkGeneration ?? 0) + 1)
    this.set({ wordTapAwaitingVoice: true })
    // Bounded: a seek that never plays cannot hold the cover off forever.
    this.wordTapTimer = window.setTimeout(() => this.endWordTapWait(), WORD_TAP_VOICE_WAIT_MAX_MS)
  }

  private endWordTapWait() {
    if (this.wordTapTimer != null) window.clearTimeout(this.wordTapTimer)
    this.wordTapTimer = null
    this.wordTapWait = null
    if (this.state.wordTapAwaitingVoice) this.set({ wordTapAwaitingVoice: false })
  }

  async playAyah(ayah: number, includeBasmalah = ayah === 1) {
    // Not a word tap: an ordinary download wait covers the page again.
    this.endWordTapWait()
    this.loadOpenAudio?.()
    this.noteInkRestart(ayah, 0)
    await player.playFrom(ayah, includeBasmalah && ayah === 1)
    const surahId = this.state.content?.surah.id
    if (surahId != null) this.rememberListened(surahId, ayah)
    this.set({ followEnabled: true })
  }

  /**
   * Start recitation on the tapped word — Android `playFromWord`.
   * Uses the word's timing `startMs` when available; otherwise falls back to
   * the ayah start (no basmalah preface).
   */
  async playFromWord(ayah: number, wordPosition: number) {
    this.loadOpenAudio?.()
    this.beginWordTapWait()
    const startMs = this.segmentStartMs(ayah, wordPosition)
    if (startMs != null) {
      this.noteInkRestart(ayah, startMs)
      await player.seekToWordAndPlay(ayah, startMs)
    } else {
      this.noteInkRestart(ayah, 0)
      await player.playFrom(ayah, false)
    }
    const surahId = this.state.content?.surah.id
    if (surahId != null) this.rememberListened(surahId, ayah)
    this.set({ followEnabled: true })
  }

  /**
   * Open [surahId] and recite from [ayah] — from word [position] when given —
   * once its audio and timings are in. Android `load(startPlaybackAtAyah,
   * startPlaybackAtWord, keepContent = true)`: a Mushaf word, mark or Play on
   * another chapter's leaf loads that chapter and plays, rather than only
   * opening it.
   */
  async openSurahAndPlay(surahId: number, ayah: number, position?: number) {
    this.openSurah(surahId, ayah, undefined, undefined, [], 'reading')
    await this.playOpened(surahId, ayah, position)
  }

  /**
   * Settings → Play on to the next chapter: [finished] has played out, so the
   * next in the book starts with its basmalah. A scroll reader open on the
   * finished chapter turns to it in its own time ([chapterHandOff]); anywhere
   * else it loads at once and the paper on screen stays where it is.
   */
  private playOn(finished: number) {
    const next = finished + 1
    if (!this.state.settings.autoplayNextChapter || next > this.state.surahs.length) return
    if (this.state.content?.surah.id !== finished) {
      // Reading elsewhere (Android `playOnElsewhere`): the voice goes on, the page stays.
      const reciter = this.state.reciters.find((r) => r.id === this.state.settings.reciterId)
      if (reciter) this.reciteElsewhere(next, 1, reciter)
      return
    }
    const readerWatching = this.state.stackLayer === READER_LAYER && !document.hidden &&
      !referencePageOpen(this.state) && this.state.settings.readingLayout === 'scroll'
    if (!readerWatching) {
      this.playOnNow(next)
      return
    }
    this.set({ chapterHandOff: next })
    // A reader that cannot take it must not leave the recitation waiting.
    window.setTimeout(() => {
      if (this.takeChapterHandOff(next)) this.playOnNow(next)
    }, HAND_OFF_WAIT_MS)
  }

  /** Claims the hand-off to [next]; false when it has been claimed or dropped. */
  takeChapterHandOff(next: number): boolean {
    if (this.state.chapterHandOff !== next) return false
    this.set({ chapterHandOff: null })
    // The reader started something else in the meantime.
    return this.state.player.finishedSurahId === next - 1
  }

  private playOnNow(next: number) {
    const { stackLayer, settingsOrigin } = this.state
    void this.openSurahAndPlay(next, 1)
    if (stackLayer !== READER_LAYER) this.setStackLayer(stackLayer, settingsOrigin)
  }

  /** Recites the chapter just opened, once its audio and timings are in. */
  async playOpened(surahId: number, ayah: number, position?: number) {
    if (this.state.content?.surah.id !== surahId) return
    const token = this.openToken
    const reciter = this.state.reciters.find((r) => r.id === this.state.settings.reciterId)
    // Timings load in an idle task after the first reader frame; a reciter
    // without them only needs the audio queued.
    const deadline = performance.now() + (reciter?.hasTimings ? 4_000 : 400)
    while (token === this.openToken && !this.state.hasTimings && performance.now() < deadline) {
      await new Promise((resolve) => setTimeout(resolve, 40))
    }
    if (token !== this.openToken || this.state.content?.surah.id !== surahId) return
    this.loadOpenAudio?.()
    if (position != null && position > 1) await this.playFromWord(ayah, position)
    else await this.playAyah(ayah)
  }

  /**
   * Word timings of the basmalah lead-in clip (Al-Fatihah 1:1) for the open
   * chapter's reciter, so the calligraphy wash can ride the same word clock the
   * clip does — Android `ReaderViewModel.timingsWithBasmalahLeadIn` parity.
   */
  basmalahSegments(): Segment[] | null {
    return this.timingSegments.get(BASMALAH_PLAYLIST_AYAH) ?? null
  }

  /** First timing segment start for [ayah]/[wordPosition], if timings are loaded. */
  segmentStartMs(ayah: number, wordPosition: number): number | null {
    const prepared = this.ensurePrepared(ayah)
    const segment = prepared?.segments.find((s) => s.position === wordPosition)
    return segment != null ? segment.startMs : null
  }

  /** Play/Pause for a voice in another chapter than the page's. */
  async toggleVoice() {
    await player.toggle()
  }

  /** Repeat for a voice elsewhere (Android `nextRepeatMode`): off, verse, chapter; a range ends. */
  cycleRepeat() {
    const mode = this.state.player.repeatMode
    player.setRepeatMode(mode === 'off' ? 'ayah' : mode === 'ayah' ? 'surah' : 'off', null)
  }

  async next() {
    await player.next()
  }

  async prev() {
    const np = this.state.player.nowPlaying
    const voiceStartMs =
      np &&
      np.ayah !== BASMALAH_PLAYLIST_AYAH &&
      this.state.content?.surah.id === np.surahId
        ? (this.ensurePrepared(np.ayah)?.segments[0]?.startMs ?? 0)
        : 0
    await player.prev(voiceStartMs)
  }

  /** Reader transport — Android [ReaderViewModel.fastForward] parity. */
  async fastForward() {
    const content = this.state.content
    if (!content) return
    const np = this.state.player.nowPlaying
    if (!np || np.surahId !== content.surah.id) return

    if (np.ayah === BASMALAH_PLAYLIST_AYAH) {
      this.longAyahMidpointConsumed = 0
      await this.seekToAyah(1)
      return
    }

    const action = fastForwardAction({
      ayah: np.ayah,
      positionMs: this.state.player.positionMs,
      ayahCount: content.surah.ayahCount,
      midpointMs: this.midpointForLongAyah(np.ayah),
      midpointConsumedForAyah: this.longAyahMidpointConsumed,
    })
    this.longAyahMidpointConsumed = nextConsumedAyah(action)
    if (action.kind === 'midpoint') {
      // A word seek like a tap: its download wait must not cover the prefix it inks.
      if (this.state.player.isPlaying) this.beginWordTapWait()
      this.noteInkRestart(action.ayah, action.positionMs)
      await player.seekToWord(action.ayah, action.positionMs)
    } else if (action.kind === 'ayah') {
      await this.seekToAyah(action.ayah)
    }
  }

  /** Reader transport — Android [ReaderViewModel.fastBackward] parity. */
  async fastBackward() {
    const content = this.state.content
    if (!content) return
    const np = this.state.player.nowPlaying
    if (!np || np.surahId !== content.surah.id) return

    // A repeat that has just turned over: Back is the verse it turned from.
    const wrappedFrom = player.consumeRepeatBackAyah()
    if (wrappedFrom != null) {
      await this.seekToAyah(wrappedFrom)
      return
    }

    if (np.ayah === BASMALAH_PLAYLIST_AYAH) {
      this.noteInkRestart(BASMALAH_PLAYLIST_AYAH, 0)
      player.seekToBasmalah()
      return
    }

    // Android #995: the window runs from where the voice began (the first
    // word's start), so a verse entered past its quiet opening is not
    // restarted by a Back pressed just after it starts.
    const voiceStartMs = this.ensurePrepared(np.ayah)?.segments[0]?.startMs ?? 0
    if (backRestartsVerse(this.state.player.positionMs, voiceStartMs)) {
      await this.seekToAyah(np.ayah)
      return
    }

    if (np.ayah > 1) {
      await this.seekToAyah(np.ayah - 1)
    } else if (np.ayah === 1) {
      this.noteInkRestart(1, 0)
      await player.playLoadedFromAyah(1)
    }
  }

  private midpointForLongAyah(ayah: number): number | null {
    const prepared = this.ensurePrepared(ayah)
    return prepared ? midpointMs(prepared.segments) : null
  }

  /** Dismiss the cover float and end the playback session. */
  dismissFloatingPlayback() {
    player.stop()
  }

  clearPlaybackError() {
    player.clearError()
  }

  async applyRepeat(mode: PlayerState['repeatMode'], range: PlayerState['repeatRange']) {
    await player.applyRepeat(mode, range)
  }

  setRepeat(mode: PlayerState['repeatMode'], range: PlayerState['repeatRange'] = null) {
    player.setRepeatMode(mode, range)
  }

  /** Returns true when the verse is *now* bookmarked. */
  toggleBookmark(ayah: number): boolean {
    if (!this.state.content) return false
    return this.toggleBookmarkAt(this.state.content.surah.id, ayah)
  }

  /** Toggle any saved verse, including rows in the global bookmark index. */
  toggleBookmarkAt(surahId: number, ayah: number): boolean {
    const bookmarks = toggleBookmark(
      this.state.bookmarks,
      surahId,
      ayah,
    )
    saveBookmarks(bookmarks)
    const removingLast = bookmarks.length === 0 && this.state.stackLayer === BOOKMARKS_LAYER
    this.set({
      bookmarks,
      ...(removingLast
        ? { stackLayer: COVER_LAYER as StackLayer, sheet: 'home' as Sheet }
        : {}),
    })
    return bookmarks.some((b) => b.surahId === surahId && b.ayah === ayah)
  }

  /**
   * Writes (or, when blank, deletes) the reader's note on one verse. Notes
   * survive un-bookmarking and the Settings toggle; only an explicit clear
   * removes them (docs/ANNOTATIONS.md).
   */
  setAnnotation(surahId: number, ayah: number, text: string) {
    const key = annotationKey(surahId, ayah)
    if ((this.state.annotations[key] ?? '') === (text.trim() ? text : '')) return
    const annotations = withAnnotation(this.state.annotations, surahId, ayah, text)
    saveAnnotations(annotations)
    this.set({ annotations })
  }

  isBookmarked(ayah: number): boolean {
    if (!this.state.content) return false
    return this.state.bookmarks.some(
      (b) => b.surahId === this.state.content!.surah.id && b.ayah === ayah,
    )
  }

  setFollowEnabled(followEnabled: boolean) {
    // Back with the voice, the page's own verse is the voice's again.
    const voice = this.state.player.nowPlaying
    const returned = followEnabled && !this.state.followEnabled && this.state.player.isPlaying &&
      voice != null && voice.surahId === this.state.content?.surah.id
    this.set(returned ? { followEnabled, openAyah: Math.max(1, voice.ayah) } : { followEnabled })
  }

  /**
   * Begin the exit hole-punch; content stays until [finishCloseRootViewer].
   * When [resumeReading] is true (default), restores chapter playback if the
   * viewer paused it — Android [closeRootViewer] parity. Concordance jumps
   * pass false so the old location is not resumed.
   */
  closeRootViewer(resumeReading = true) {
    if (!this.state.rootViewer || this.state.rootViewerClosing) return
    this.stopWordAudition(true)
    const snapshot = this.rootViewerSnapshot
    this.rootViewerSnapshot = null
    this.set({ rootViewerClosing: true })
    if (resumeReading && snapshot) void this.resumeAfterRootViewer(snapshot)
  }

  /** Drop root-viewer state after the bleed-out animation completes. */
  finishCloseRootViewer() {
    if (!this.state.rootViewer) return
    this.stopWordAudition(true)
    this.rootViewerSnapshot = null
    this.set({ rootViewer: null, rootViewerClosing: false })
  }

  /** Opens the tafsir on [ayah], or turns the open page to it. */
  openTafsir(ayah: number, origin: TafsirPageState['origin']) {
    const chapter = this.state.content
    if (!chapter) return
    // The two share one place over the reader.
    this.finishCloseRootViewer()
    const open = this.state.tafsirPageClosing ? null : this.state.tafsirPage
    this.set({ tafsirPage: { chapter, ayah, origin: open?.origin ?? origin }, tafsirPageClosing: false })
    this.openTextsNear()
  }

  stepTafsir(ayah: number) {
    const page = this.state.tafsirPage
    if (!page || this.state.tafsirPageClosing) return
    this.set({ tafsirPage: { ...page, ayah } })
    this.readTextsNear()
  }

  closeTafsir() {
    if (this.state.tafsirPage && !this.state.tafsirPageClosing) this.set({ tafsirPageClosing: true })
  }

  finishCloseTafsir() {
    if (this.state.tafsirPage) this.set({ tafsirPage: null, tafsirPageClosing: false })
  }

  /** Closes whichever reference page is open; [resumeReading] as for [closeRootViewer]. */
  closeReferencePage(resumeReading = true) {
    this.closeRootViewer(resumeReading)
    this.closeTafsir()
  }

  openRootViewer(surahId: number, ayah: number, word: Word, origin: 'recto' | 'verso' = 'recto') {
    // A touch hold can fire both the hold timer and the browser's own context
    // menu: the second must not re-capture the voice it has just paused.
    const open = this.state.rootViewer
    if (open && !this.state.rootViewerClosing && open.surahId === surahId && open.ayah === ayah &&
      open.position === word.position) return
    this.stopWordAudition(true)
    this.finishCloseTafsir()
    // Android pauseForRootViewer: capture when this chapter is on the player
    // (playing or paused) so exit can restore a full queue after word audition.
    const ps = this.state.player
    const np = ps.nowPlaying
    const readerSurahId = this.state.content?.surah.id
    if (np != null && readerSurahId != null && np.surahId === readerSurahId) {
      this.rootViewerSnapshot = {
        ayah: np.ayah,
        positionMs: player.positionMs,
        wasPlaying: ps.isPlaying,
      }
      if (ps.isPlaying) player.pause()
    } else {
      this.rootViewerSnapshot = null
    }

    const morph = QuranRepository.wordMorphology(surahId, ayah, word.position)
    if (!morph) {
      this.set({
        rootViewerClosing: false,
        rootViewer: {
          surahId,
          ayah,
          position: word.position,
          arabic: word.arabic,
          translation: word.translation,
          transliteration: word.transliteration,
          root: '',
          lemma: '',
          pos: '',
          features: '',
          occurrenceCount: 0,
          lemmas: [],
          occurrences: [],
          lexicon: null,
          dictionary: null,
          isPlayingWord: false,
          origin,
        },
      })
      return
    }
    const summary = morph.root ? QuranRepository.rootSummary(morph.root) : null
    this.set({
      rootViewerClosing: false,
      rootViewer: {
        surahId,
        ayah,
        position: word.position,
        arabic: word.arabic,
        translation: word.translation,
        transliteration: word.transliteration,
        root: morph.root,
        lemma: morph.lemma,
        pos: morph.pos,
        features: morph.features,
        occurrenceCount: summary?.occurrenceCount ?? 0,
        lemmas: summary?.lemmas ?? [],
        occurrences: summary?.occurrences ?? [],
        lexicon: null,
        dictionary: null,
        isPlayingWord: false,
        origin,
      },
    })
    // Lane lives in its own ~20 MB asset, fetched on the first root a reader
    // opens. The analysis above must never wait on it, and a reader who has
    // moved on by the time it lands must not have the screen change under them.
    if (morph.root) {
      void lexiconEntry(morph.root).then((entry) => {
        if (entry && this.state.rootViewer?.root === entry.root) {
          this.set({ rootViewer: { ...this.state.rootViewer, lexicon: entry } })
        }
      })
    }
    // Wiktionary is lemma-keyed — load even when QAC has no root.
    if (morph.lemma) {
      void dictionaryEntry(morph.lemma).then((entry) => {
        if (entry && this.state.rootViewer?.lemma === entry.lemma) {
          this.set({ rootViewer: { ...this.state.rootViewer, dictionary: entry } })
        }
      })
    }
  }

  /**
   * Plays **only** the open root-viewer word with the current reciter —
   * from its timing mark to its end, then pauses. Without a usable
   * segment the speaker is a no-op (never starts the rest of the ayah).
   * Android [RootViewerViewModel.playCurrentWord] parity.
   */
  async playRootViewerWord() {
    const rv = this.state.rootViewer
    if (!rv || this.state.rootViewerClosing) return
    // Prefer the in-memory map; fall back to the repo if idle load hasn't landed.
    let segments = this.timingSegments.get(rv.ayah)
    if (!segments || segments.length === 0) {
      const reciterId =
        this.state.reciters.find((r) => r.id === this.state.settings.reciterId)?.id ??
        this.state.reciters[0]?.id
      if (reciterId != null) {
        try {
          await QuranRepository.ensureTimings(reciterId)
        } catch {
          return
        }
        if (this.state.rootViewer !== rv || this.state.rootViewerClosing) return
        segments = QuranRepository.timings(reciterId, rv.surahId).get(rv.ayah)
      }
    }
    const clip = wordClipBounds(segments ?? [], rv.position)
    if (!clip) return

    this.stopWordAudition(true)
    this.set({ rootViewer: { ...rv, isPlayingWord: true } })
    const token = ++this.wordClipToken
    // With the voice on another chapter, this word's has yet to be queued.
    if (this.state.player.nowPlaying?.surahId !== rv.surahId) this.loadOpenAudio?.()
    // Word audition is not chapter listening — no basmalah, no follow toggle.
    await player.seekToWordAndPlay(rv.ayah, clip.startMs)
    if (token !== this.wordClipToken) return

    const readyDeadline = performance.now() + WORD_CLIP_READY_TIMEOUT_MS
    const poll = () => {
      if (token !== this.wordClipToken) return
      const ps = this.state.player
      const np = ps.nowPlaying
      const onTarget = np?.surahId === rv.surahId && np.ayah === rv.ayah
      const engaged = ps.isPlaying || ps.isBuffering
      const pos = player.positionMs

      if (!onTarget) {
        // Playlist moved away — stop the audition flag.
        this.finishWordAudition(token)
        return
      }
      if (engaged && pos >= clip.startMs - WORD_CLIP_SEEK_SLACK_MS) {
        if (pos >= clip.endMs) {
          player.pause()
          this.finishWordAudition(token)
          return
        }
      } else if (performance.now() >= readyDeadline) {
        // Timed out before engaging — don't leave a runaway ayah playing.
        player.pause()
        this.finishWordAudition(token)
        return
      }
      this.wordClipTimer = setTimeout(poll, WORD_CLIP_POLL_MS)
    }
    this.wordClipTimer = setTimeout(poll, WORD_CLIP_POLL_MS)
  }

  /** Restore the chapter playhead displaced by the root viewer's word clip. */
  private async resumeAfterRootViewer(snapshot: {
    ayah: number
    positionMs: number
    wasPlaying: boolean
  }) {
    if (snapshot.wasPlaying) {
      await player.seekToWordAndPlay(snapshot.ayah, snapshot.positionMs)
    } else {
      await player.seekToWord(snapshot.ayah, snapshot.positionMs)
    }
  }

  private stopWordAudition(pauseIfPlaying: boolean) {
    this.wordClipToken++
    if (this.wordClipTimer != null) {
      clearTimeout(this.wordClipTimer)
      this.wordClipTimer = null
    }
    const rv = this.state.rootViewer
    if (!rv?.isPlayingWord) return
    if (pauseIfPlaying) player.pause()
    this.set({ rootViewer: { ...rv, isPlayingWord: false } })
  }

  private finishWordAudition(token: number) {
    if (token !== this.wordClipToken) return
    if (this.wordClipTimer != null) {
      clearTimeout(this.wordClipTimer)
      this.wordClipTimer = null
    }
    const rv = this.state.rootViewer
    if (rv?.isPlayingWord) {
      this.set({ rootViewer: { ...rv, isPlayingWord: false } })
    }
  }

  /**
   * Keep the existing provisional UI activation. The pure V2 clock resets
   * only when the player reports the authoritative seek revision.
   */
  private noteInkRestart(ayah: number, seekMs: number) {
    this.inkActivation++
    this.forcedHighlight = { ayah, seekMs }
  }

  private pausesFor: { loudness: VerseLoudness; prepared: PreparedTimings | null; pauses: AudibleSilence[] } | null = null

  /** The playing verse's audible pauses, worked out once per analysed verse and timing table. */
  private versePauses(ayah: number, prepared: PreparedTimings | null): AudibleSilence[] {
    const loudness = tarjiSignal.loudness
    if (!loudness) return []
    if (this.pausesFor?.loudness !== loudness || this.pausesFor.prepared !== prepared) {
      const words = this.state.content?.ayahs.find((a) => a.number === ayah)?.words ?? []
      this.pausesFor = { loudness, prepared, pauses: loudness.pauses(stopBoundaries(words, prepared?.segments ?? [])) }
    }
    return this.pausesFor.pauses
  }

  private lightFor: { track: VoiceTrack | undefined; prepared: PreparedTimings | null } | null = null

  /** Gives the words their light ([highlightTimeline]), once per analysed verse and timing table. */
  private hearVoice(ayah: number, reciterId: number, prepared: PreparedTimings | null) {
    const { track } = tarjiSignal
    if (this.lightFor && this.lightFor.track === track && this.lightFor.prepared === prepared) return
    this.lightFor = { track, prepared }
    highlightTimeline.light = track && prepared ? verseLight(track, prepared.segments, reciterId) : null
    const words = this.state.content?.ayahs.find((a) => a.number === ayah)?.words ?? []
    let beat: number | null | undefined
    highlightTimeline.beatMs = () => beat === undefined ? beat = prepared && verseBeatMs(words, prepared.segments) : beat
  }

  private rewindFor: { key: readonly unknown[]; rewind: Rewind } | null = null
  /** When the playing verse's audio was still being read: a rewind found late never lands under a word being said. */
  private unheard: { generation: number; ayah: number; fromMs: number } | null = null

  /** The playing verse's rewinds before its repeats, worked out once its audio has been read. */
  private verseRewind(ayah: number, prepared: PreparedTimings | null, frame: HighlightFrame, leadMs: number): Rewind | null {
    const t = getTuning()
    if (!t.rewindPulse || !prepared) return null
    const loudness = tarjiSignal.loudness
    if (this.unheard?.generation !== frame.inkGeneration || this.unheard.ayah !== ayah)
      this.unheard = { generation: frame.inkGeneration, ayah, fromMs: 0 }
    if (!loudness) {
      if (frame.phase !== 'WaitingForVoice')
        this.unheard.fromMs = Math.max(frame.inkMs + LATE_REWIND_MARGIN_MS, frame.active?.holdEndMs ?? 0)
      return null
    }
    const { settings, content } = this.state
    const verse = content?.ayahs.find((a) => a.number === ayah)
    if (!verse) return null
    // English Scroll prints the glosses in Arabic order: the edge crosses their letters.
    const printsGloss = settings.readingMode === 'english_only' && settings.readingLayout === 'scroll'
    const from = this.unheard.fromMs
    const key = [loudness, prepared, verse, printsGloss, leadMs, from, t.rewindMinWords, t.rewindLandMs, t.rewindEaseIn]
    const known = this.rewindFor
    if (known && key.every((part, i) => part === known.key[i])) return known.rewind
    const heard = <T extends AudibleSilence>(spans: T[]) => spans.filter((span) => span.startMs >= from)
    const rewind = rewindPlan(
      prepared,
      printsGloss ? verse.words.map((w) => ({ position: w.position, arabic: w.translation })) : verse.words,
      heard(this.versePauses(ayah, prepared)),
      heard(loudness.quietBeforeJumps(prepared)),
      { minWords: t.rewindMinWords, landMs: t.rewindLandMs, easeIn: t.rewindEaseIn, leadMs },
    )
    this.rewindFor = { key, rewind }
    return rewind
  }

  /** The next verse's first word, if the reciter joins this verse to it and nothing breaks the join
   * (Android `VerseJoins.runsOn`): a pause between verses, a repeat turning back here, the chapter's end. */
  private runsOnInto(reciterId: number, ayah: number, ps: PlayerState, closingLeadMs: number): RunsOnInto | null {
    const content = this.state.content
    const join = content && QuranRepository.verseJoin(reciterId, content.surah.id, ayah)
    if (!content || !join || !getTuning().waslByVoice || !runsOn({
      joined: true, ayah, ayahCount: content.surah.ayahCount,
      pausesBetweenVerses: pausesBetweenVerses(this.state.settings),
      repeatsVerse: ps.repeatMode === 'ayah',
      repeatRangeLast: ps.repeatMode === 'range' ? ps.repeatRange?.last ?? null : null,
    })) return null
    const arabic = content.ayahs.find((a) => a.number === ayah + 1)?.words[0]?.arabic
    if (!arabic) return null
    // Only a sound tajweed holds between the two is the next word's letter. Ink leads the voice to the file's end.
    const from = content.ayahs.find((a) => a.number === ayah)?.words.at(-1)?.arabic
    const end = (join.metMs?.[1] ?? 0) + closingLeadMs
    const held = join.metMs && from && end - join.metMs[0] >= MIN_MEETING_MS &&
      getTuning().tajweedPacing && getTuning().holdConnect && connection(from, arabic)
    return { ayah: ayah + 1, arabic, ...(held ? { meetingMs: [join.metMs![0], end] as [number, number] } : null) }
  }

  private recomputeActive(ps: PlayerState) {
    const np = ps.nowPlaying
    if (!np || np.surahId !== this.state.content?.surah.id) {
      highlightTimeline.state = null
      highlightTimeline.light = null
      this.lightFor = null
      highlightTimeline.setRewind(null, null)
      if (this.highlightSync && !this.highlightSync.suspended)
        this.highlightSync = suspendHighlight(this.highlightSync, performance.now() * 1e6)
      if (this.state.activeWord || this.state.activeAyah || this.state.scrollAyah || this.state.activeBasmalah) {
        this.state = {
          ...this.state,
          activeWord: null,
          activeAyah: null,
          scrollAyah: null,
          openingAyah: null,
          activeBasmalah: false,
        }
        this.lastActiveKey = ''
      }
      return
    }

    const forced = this.forcedHighlight
    let forcedMs: number | null = null
    if (forced != null && forced.ayah === np.ayah) {
      forcedMs = forced.seekMs
      this.forcedHighlight = null
    }
    const prepared = this.ensurePrepared(np.ayah)
    const firstWordStartMs = prepared?.segments[0]?.startMs ?? 0
    const lagMs = ps.outputLagMs ?? 0
    const heardMs = heardAt(ps.positionMs, lagMs * ps.speed)
    const playerInk = ps.inkGeneration ?? 0
    if (playerInk !== this.observedPlayerInk) {
      this.observedPlayerInk = playerInk
      if (forcedMs == null) this.inkActivation++
    }
    const atNanos = performance.now() * 1e6
    const { settings } = this.state
    const english = settings.readingMode === 'english_only'
    const leadMs = readerLead(np.reciterId, english).wordLeadMs
    this.highlightSync = sampleHighlight(this.highlightSync, clockSample(ps, playerInk)!, { revision: this.timingRevision, timings: prepared ?? this.emptyTimings, voiceStartMs: firstWordStartMs },
    { outputLagWallMs: lagMs, wordLeadMs: leadMs, openingFadeMs: getTuning().openingFadeMs })
    const { closingLeadMs } = readerLead(np.reciterId, english, this.highlightSync.closingLeadMs)
    highlightTimeline.state = this.highlightSync
    highlightTimeline.pauses = this.versePauses(np.ayah, prepared)
    highlightTimeline.timings = prepared
    this.hearVoice(np.ayah, np.reciterId, prepared)
    const frame = highlightFrame(this.highlightSync, atNanos)
    const highlightPositionMs = frame.inkMs
    highlightTimeline.setRewind(this.verseRewind(np.ayah, prepared, frame, leadMs), frame)
    if (this.state.inkActivation !== this.inkActivation) {
      this.state = { ...this.state, inkActivation: this.inkActivation }
    }
    const next = readerHighlightState(
      {
        ayah: np.ayah,
        positionMs: heardMs,
        highlightPositionMs,
        durationMs: ps.durationMs,
        isPlaying: ps.isPlaying,
        ayahCount: this.state.content?.surah.ayahCount ?? 0,
        repeatRange: ps.repeatRange,
        pausesAtVerseEnd: pausesBetweenVerses(this.state.settings),
        pauseFollows: pausesBetweenVerses(this.state.settings) && player.verseGapApplies(),
        runsOnInto: this.runsOnInto(np.reciterId, np.ayah, ps, closingLeadMs),
        closingLeadMs,
        openingAyah: ps.openingAyah,
        activation: this.inkActivation,
      },
      prepared ?? undefined,
    )
    const key = readerHighlightKey(next)
    if (key === this.lastActiveKey) return
    this.lastActiveKey = key
    this.state = {
      ...this.state,
      ...next,
    }
  }
}

export const appStore = new AppStore()

export function useAppState(): AppState {
  return useSyncExternalStore(appStore.subscribe, appStore.getSnapshot, appStore.getSnapshot)
}

/** Shallow-compare plain object/array snapshots from [useAppSelector]. */
export function shallowEqual<T>(a: T, b: T): boolean {
  if (Object.is(a, b)) return true
  if (typeof a !== 'object' || a == null || typeof b !== 'object' || b == null) {
    return false
  }
  if (Array.isArray(a) && Array.isArray(b)) {
    if (a.length !== b.length) return false
    for (let i = 0; i < a.length; i++) {
      if (!Object.is(a[i], b[i])) return false
    }
    return true
  }
  const aKeys = Object.keys(a as object)
  const bKeys = Object.keys(b as object)
  if (aKeys.length !== bKeys.length) return false
  for (const key of aKeys) {
    if (
      !Object.is(
        (a as Record<string, unknown>)[key],
        (b as Record<string, unknown>)[key],
      )
    ) {
      return false
    }
  }
  return true
}

/**
 * Subscribe to a derived slice of app state. Re-renders only when the selected
 * value changes under [isEqual] (default Object.is; use [shallowEqual] for
 * small object snapshots).
 */
export function useAppSelector<T>(
  selector: (state: AppState) => T,
  isEqual: (a: T, b: T) => boolean = Object.is,
): T {
  const selectorRef = useRef(selector)
  selectorRef.current = selector
  const equalRef = useRef(isEqual)
  equalRef.current = isEqual
  const selectedRef = useRef<T | undefined>(undefined)
  const hasValueRef = useRef(false)

  const subscribe = useCallback((onStoreChange: () => void) => {
    return appStore.subscribe(() => {
      const next = selectorRef.current(appStore.getSnapshot())
      if (hasValueRef.current && equalRef.current(selectedRef.current as T, next)) {
        return
      }
      selectedRef.current = next
      hasValueRef.current = true
      onStoreChange()
    })
  }, [])

  const getSnapshot = useCallback(() => {
    const next = selectorRef.current(appStore.getSnapshot())
    if (hasValueRef.current && equalRef.current(selectedRef.current as T, next)) {
      return selectedRef.current as T
    }
    selectedRef.current = next
    hasValueRef.current = true
    return next
  }, [])

  return useSyncExternalStore(subscribe, getSnapshot, getSnapshot)
}

export { COVER_LAYER, READER_LAYER, SETTINGS_LAYER, settingsLayerFor }

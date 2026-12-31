import type { ChapterTransition } from './ReaderChapterHost'
import { RepeatSheet } from './RepeatSheet'
import type { RepeatChoice } from './repeatPolicy'
import { foldEnglish } from '../../shared/EnglishTypography'
import { memo, useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from 'react'
import { AyahBlock } from '../../render/AyahBlock'
import { BasmalahCalligraphy } from '../../render/BasmalahCalligraphy'
import { getTuning, prefaceState } from './InkEngine'
import { TRANSLITERATION_COLOR_ALPHA } from './WordHighlight'
import {
  playbackFocusTarget,
  shouldHomeOntoPlaybackTarget,
  pointUp,
  startsFullAyahRepeat,
} from './focus/FocusEngine'
import { ReturnToAyahButton } from './ReturnToAyahButton'
import { surahOpensWithBasmalahPreface } from '../../shared/Basmalah'
import {
  appStore,
  referencePageOpen,
  useAppState,
  COVER_LAYER,
  READER_LAYER,
} from '../../store/appStore'
import type { StackLayer } from '../paper/stack'
import { useBookSpread } from '../paper/bookSpread'
import type { AyahRef } from '../../share/gather'
import { PlaybackPin } from '../paper/PlaybackPin'
import { PaperInput } from '../kit/PaperInput'
import {
  IconChevronDown,
  IconChevronUp,
  IconClose,
  IconSearch,
} from '../icons/PlaybackIcons'
import { PlayPauseGlyph } from './PlayPauseGlyph'
import { ReaderMore } from './ReaderMore'
import { RepeatGlyph, SkipGlyph, SpeedGlyph } from './TransportGlyphs'
import { AyahSelectorRail, type AyahSelectorRailHandle } from './AyahSelectorRail'
import { railMarks } from './ayahRailMarks'
import { AyahRailTip } from './AyahRailTip'
import { BookmarkTip } from './BookmarkTip'
import {
  dismissEducation,
  shouldShowAyahRailTip,
  shouldShowBookmarkTip,
} from '../../data/education'
import { OrnateSurahTitle } from './OrnateSurahTitle'
import { useMushafGrid } from './useMushafGrid'
import { NextChapterFooter } from './NextChapterFooter'
import { PreviousChapterPullChrome } from './PreviousChapterPullChrome'
import { useChapterPull } from './useChapterPull'
import { PageBreak } from './PageBreak'
import { QuranRepository } from '../../data/repository'
import { MushafReader } from './MushafReader'
import { MushafPageDial, MushafTransportEnds } from './MushafPageDial'
import { mushafLeaf, playMushafLeaf } from './mushafLeafState'
import { MUSHAF_INK_IDLE, mushafReadHistory, type MushafInk, type MushafReadHistory } from './mushafInk'
import { ayahKey } from '../../share/gather'
import { buildReaderItems, sliceReaderItems } from './readerItems'
import { PAGE_TOP, ReaderFocusController, type PagePlace } from './focus/ReaderFocusController'
import { selectedPlaybackAyah } from './selectedPlaybackAyah'
import { shouldPauseFollowOnDrag } from './followGesture'
import { isRecitingSession } from './recitingActive'
import { StreamWaitRelease, readerAyahInkPolicyActive, readerInkAyah, streamWaitEngages } from './ReaderHighlightState'
import {
  AYAH_SPACER_EST_PX,
  useProgressiveAyahWindow,
} from './useProgressiveAyahWindow'
import { RootViewer } from '../root/RootViewer'
import { SearchHitFlash, searchHitFlashTotalMs } from './SearchHitFlash'
import { fieldWeaveBackground, GeneratedRosette, useFieldCellWidth } from '../theme/GeneratedOrnament'
import { chapterOrnamentSeed, generateChapterOrnament } from '../theme/ornamentGenerator'
import { resolveTheme } from '../App'
import type { Word } from '../../data/models'
import { readerOpensOnTitle } from './readerOpening'
import { scrollReadingAyah } from './readingPlace'
import { isKeyboardControl, readerKeyboardAction, readerOwnsKeyboard } from './keyboardNavigation'
import { MarkHoldOverlay } from '../../render/MarkHoldOverlay'
import { WordMotionProvider } from '../../render/WordMotionContext'
import { GATHER_BAR_EXIT_MS, ShareRibbon } from './ShareRibbon'
import { useLinger } from '../motion/useLinger'
import { watchReaderPinch } from './readerFontScale'
import { paperSelectHaptic } from '../kit/paperHaptics'
import { PLACE_RIBBON_PAUSE_HOLD_MS, pausedReadingPlaceRibbonAyah } from './readingPlaceRibbon'
import { annotationFor } from '../../data/annotations'
import { tafsirOf } from '../../data/tafsir'
import type { TafsirPassage } from '../../shared/Tafsir'
import { TafsirPage } from './TafsirPage'
import { HoldVerse } from './HoldVerse'
import { BackToPlacePill, ReturnPill } from './ReturnPill'
import { ReciterButton, ReciterPanel } from './ReciterPicker'
import { WAY_BACK_MS } from './chapterPlace'
import { rememberChapterPlace } from '../../data/chapterPlaces'
import { useBackToPlaceVisible } from '../root/backToPlaceStore'
import './readerChrome.css'
import { useBackClose } from '../backStack'

/** Touch / phone: the empty bookmark tip is always drawn, as on Android. */
const IDLE_TIP_QUERY = '(hover: none), (pointer: coarse), (max-width: 719px)'

function useMediaQuery(query: string): boolean {
  const [matches, setMatches] = useState(() =>
    typeof window !== 'undefined' && window.matchMedia(query).matches,
  )
  useEffect(() => {
    const mq = window.matchMedia(query)
    const update = () => setMatches(mq.matches)
    update()
    mq.addEventListener('change', update)
    return () => mq.removeEventListener('change', update)
  }, [query])
  return matches
}

/** Android Icons.AutoMirrored.Rounded.ArrowBack. */
function IconArrowBack() {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M19 11H7.83l4.88-4.88a1 1 0 0 0-1.42-1.41l-6.59 6.59a1 1 0 0 0 0 1.41l6.59 6.59a1 1 0 0 0 1.41-1.41L7.83 13H19a1 1 0 0 0 0-2z" />
    </svg>
  )
}

/** The sheet has turned in (styles.css `.sheet`, 460ms) before the way back is offered. */
const SHEET_SETTLE_MS = 460

const NO_SEARCH_FLASH_WORDS: number[] = []

/** Usable in-surah query — mirrors Android `SurahSearchState.activeQuery`. */
function activeSearchQuery(active: boolean, query: string): string | null {
  const trimmed = query.trim()
  return active && trimmed.length >= 2 ? trimmed : null
}

/**
 * A data-URI SVG background can't resolve `var(--ink)` (it isn't part of
 * the live cascade), so the whisper-faint field weave needs a literal
 * color resolved from the reader's own theme instead — same `--ink` values
 * as styles.css, with the chapter field softened by 25% on both platforms (Paper's then lifted
 * a tenth, as on Android). `--emboss-light` is white at low alpha in every theme.
 */
function chapterWeaveInk(themeMode: string): string {
  return resolveTheme(themeMode) === 'light' ? 'rgba(28, 27, 24, 0.033)' : 'rgba(232, 226, 213, 0.03)'
}

/**
 * The surah header's own ornament: a distinct rosette and backing field per
 * chapter, with chapter number assigning its structure and verse count
 * varying its safe proportions. Both are static — part
 * of the page's fixed typography, not a ceremony — and themed off the
 * reader's own gold/emboss/ink custom properties rather than the entrance
 * cover's fixed leather gold, since this sits on the page background.
 */
const SurahHeaderOrnament = memo(function SurahHeaderOrnament({
  chapterNumber,
  ayahCount,
  themeMode,
}: {
  chapterNumber: number
  ayahCount: number
  themeMode: string
}) {
  const ornament = useMemo(
    () => generateChapterOrnament(chapterOrnamentSeed(chapterNumber, ayahCount)),
    [chapterNumber, ayahCount],
  )
  const fieldSize = useFieldCellWidth(ornament.field.cellWidthDp)
  const weave = useMemo(
    () => fieldWeaveBackground(ornament.field, chapterWeaveInk(themeMode), 'rgba(255, 255, 255, 0.0375)', fieldSize.cellWidth),
    [ornament.field, themeMode, fieldSize.cellWidth],
  )
  return (
    <>
      <div className="surah-header-weave" ref={fieldSize.ref} style={weave} aria-hidden="true" />
      <GeneratedRosette
        spec={ornament.rosette}
        className="rosette"
        built
        animated={false}
        ruleWidth={4.6}
        hairWidth={4.6}
        brightGold="var(--gold-bright)"
        deepGold="var(--gold-deep)"
        embossDark="var(--emboss-dark)"
        embossLight="var(--emboss-light)"
      />
    </>
  )
})

export function ReaderScreen({
  stackLayer,
  playbackPinned = false,
  chapterTransition,
  onAdvanceChapter,
}: {
  stackLayer: StackLayer
  /** Phone scroll stack: draw the chapter bar above the sheets. */
  playbackPinned?: boolean
  chapterTransition: ChapterTransition | null
  onAdvanceChapter: (nextId: number, scroll: HTMLElement, pinTitle: boolean) => Promise<void>
}) {
  const state = useAppState()
  const [repeatOpen, setRepeatOpen] = useState(false)
  const [skipBackTick, setSkipBackTick] = useState(0)
  const [skipFwdTick, setSkipFwdTick] = useState(0)
  const retainedRepeat = useRef<RepeatChoice | null>(null)
  const inkTuning = getTuning()
  const content = state.content
  const mushaf = state.settings.readingLayout === 'mushaf'
  const [leafPlace, setLeafPlace] = useState<AyahRef | null>(null)
  const [searchTarget, setSearchTarget] = useState<AyahRef | null>(null)
  const readerSurah = mushaf && leafPlace
    ? state.surahs.find((surah) => surah.id === leafPlace.surahId) ?? content?.surah
    : content?.surah
  // The one way back at the page's foot: to the start, after a plain open
  // returned to where the chapter was left, or down again, after the bar's
  // chapter name went to the top (docs/DESIGN.md, "Chapter place").
  const [wayBack, setWayBack] = useState<'start' | PagePlace | null>(null)
  const onReadingPlace = useCallback((place: AyahRef) => {
    const now = appStore.getSnapshot()
    // While reciting, follow turns the leaves and every heard verse is
    // already remembered exactly.
    if (!now.player.isPlaying) rememberChapterPlace(place.surahId, place.ayah)
    // A leaf turned by hand: the reader has gone on from the opening.
    if (place.surahId !== now.content?.surah.id || place.ayah !== now.openAyah) setWayBack(null)
    setLeafPlace((previous) => previous?.surahId === place.surahId && previous.ayah === place.ayah ? previous : place)
    appStore.rememberReading(place)
  }, [])
  const scrollRef = useRef<HTMLDivElement>(null)
  const headerRef = useRef<HTMLElement>(null)
  const focusRef = useRef<ReaderFocusController | null>(null)
  if (focusRef.current == null) {
    focusRef.current = new ReaderFocusController()
  }
  // Lazily created once — definite after the null check above.
  const focus = focusRef.current
  const initialAyah = Math.max(1, state.openAyah || 1)
  const [focusedAyah, setFocusedAyah] = useState(initialAyah)
  const readingScrolled = useRef(false)
  useEffect(() => { readingScrolled.current = false }, [state.readerOpenRevision])
  /**
   * Continuous readout for the rail marker (Android `focusedPosition`).
   *
   * Kept in a ref rather than React state because it changes every scroll
   * frame; routing it through React would re-render the whole reader (and
   * walk every mounted ayah's memo comparator) 60×/s during scroll. The
   * rail reads it live via [AyahSelectorRailHandle.schedulePaint] and
   * redraws its canvas on the next animation frame — no React reconciliation
   * for the continuous position. Discrete ayah boundaries still go through
   * [setFocusedAyah] so the focused prop on the matching ayah block flips.
   */
  const focusedPositionRef = useRef(initialAyah)
  const railHandleRef = useRef<AyahSelectorRailHandle | null>(null)
  const bumpRail = useCallback(() => {
    railHandleRef.current?.schedulePaint()
  }, [])
  const [showReturn, setShowReturn] = useState(false)
  const [returnPointUp, setReturnPointUp] = useState(false)
  const [searchActive, setSearchActive] = useState(false)
  const searchInputRef = useRef<HTMLInputElement>(null)
  const [searchQuery, setSearchQuery] = useState('')
  const [searchIndex, setSearchIndex] = useState(0)
  /** Android `showTopTitle` — header scrolled fully off the page. */
  const [showTopTitle, setShowTopTitle] = useState(false)
  const pinnedTopNavTitle = chapterTransition?.title ?? null
  const chapterAdvancing = chapterTransition != null
  const followWasEnabled = useRef(true)
  /** The verse follow last homed onto; only a new one homes again. */
  const lastHomedTarget = useRef<number | null>(null)
  /** A tapped word's verse, until the seek lands there. */
  const pendingWordTap = useRef<number | null>(null)
  /** While a rail/search jump is in flight, pin focus UI to the commit target. */
  const pendingJumpAyah = useRef<number | null>(null)
  const [mountRequest, setMountRequest] = useState<{
    surahId: number
    ayah: number
  } | null>(null)
  const requestedMountAyah =
    mountRequest != null && mountRequest.surahId === content?.surah.id
      ? mountRequest.ayah
      : null

  /** Ensure progressive rendering has a real block before focus measures it. */
  const focusAyah = useCallback(
    (
      ayah: number,
      options: { animate?: boolean; preRoll?: boolean } = {},
    ) => {
      const surahId = content?.surah.id
      if (surahId != null && ayah > 0) {
        setMountRequest({ surahId, ayah })
      }
      return focus.focus(ayah, options)
    },
    [content?.surah.id, focus],
  )

  // Stable callbacks so memo(AyahBlock) can skip inactive verses on word ticks.
  const onKeepWordInView = useCallback((wordEl: HTMLElement) => {
    focus.keepWordInView(wordEl)
  }, [])
  const onPlayWord = useCallback((ayah: number, pos: number) => {
    // The tapped word is already under the finger: the page stays where it is,
    // and nothing homes onto the verse still playing until the seek lands.
    const now = appStore.getSnapshot()
    lastHomedTarget.current = ayah
    followWasEnabled.current = true
    pendingWordTap.current = now.scrollAyah != null && now.scrollAyah !== ayah ? ayah : null
    // Follow is back on at the tap, as on Android, not when the seek lands.
    appStore.setFollowEnabled(true)
    void appStore.playFromWord(ayah, pos)
  }, [])
  /** Tap a verse off its words: play from that ayah with follow on. */
  const onAyahTap = useCallback((ayah: number) => {
    // A held ribbon that just opened a note goes inert under the lifting
    // finger, so that lift lands on the verse: it must not also play.
    if (editingAtPointerDown.current || editingNoteRef.current != null || appStore.getSnapshot().gathering) return
    followWasEnabled.current = false
    setShowReturn(false)
    void appStore.playAyah(ayah)
  }, [])
  const sheetRef = useRef<HTMLDivElement>(null)
  const mushafGrid = useMushafGrid(sheetRef, mushaf)
  const inkReadRef = useRef<MushafReadHistory>({ ayah: null, activation: 0, read: false })
  const spread = useBookSpread(state.settings.pagePresentation)
  // One leaf (no facing pages): Android's book window — no top bar, the dial
  // under the leaf, Chapters and Settings at the ends of the transport.
  const mushafLeafChrome = mushaf && !spread
  // Facing leaves with Chapters lying over the left one: touching the page
  // still being read, anywhere on it, puts Chapters away, and that touch
  // does nothing else. The page's own controls keep their meaning.
  const putAwayRef = useRef(false)
  const [sheetSize, setSheetSize] = useState({ width: 0, height: 0, bodyHeight: 0 })
  const [settledOpenRevision, setSettledOpenRevision] = useState<number | null>(null)
  const initialFocusSettled = !mushaf && settledOpenRevision === state.readerOpenRevision
  const [ayahRailTipOpen, setAyahRailTipOpen] = useState(false)
  const [ayahRailTipCenterY, setAyahRailTipCenterY] = useState(Number.NaN)
  const [bookmarkTipOpen, setBookmarkTipOpen] = useState(false)
  const [bookmarkTipRendered, setBookmarkTipRendered] = useState(false)
  const [bookmarkTipAyah, setBookmarkTipAyah] = useState(0)
  const [bookmarkTipCenterY, setBookmarkTipCenterY] = useState(Number.NaN)
  const [ayahRailTipRendered, setAyahRailTipRendered] = useState(false)
  const bookmarkTipOpenRef = useRef(false)
  bookmarkTipOpenRef.current = bookmarkTipOpen
  const ayahRailTipOpenRef = useRef(false)
  ayahRailTipOpenRef.current = ayahRailTipOpen

  const dismissBookmarkTip = useCallback(() => {
    dismissEducation('bookmark_note')
    setBookmarkTipOpen(false)
  }, [])

  // —— Verse notes (docs/ANNOTATIONS.md): the draft carries its own verse,
  // so a late focus loss can never write onto whichever verse is open.
  const [editingNote, setEditingNote] = useState<{ surahId: number; ayah: number; text: string } | null>(null)
  const editingNoteRef = useRef(editingNote)
  editingNoteRef.current = editingNote
  /** Set at pointer-down: the tap that ends an edit does not also play. */
  const editingAtPointerDown = useRef(false)
  const commitOpenAnnotation = useCallback(() => {
    const open = editingNoteRef.current
    if (!open) return
    editingNoteRef.current = null
    appStore.setAnnotation(open.surahId, open.ayah, open.text)
    setEditingNote(null)
  }, [])
  const onEditAnnotation = useCallback((ayah: number) => {
    const snapshot = appStore.getSnapshot()
    if (!snapshot.settings.annotationsEnabled || snapshot.gathering) return
    paperSelectHaptic()
    if (bookmarkTipOpenRef.current) {
      dismissEducation('bookmark_note')
      setBookmarkTipOpen(false)
    }
    commitOpenAnnotation()
    const surahId = surahIdRef.current
    const next = { surahId, ayah, text: annotationFor(snapshot.annotations, surahId, ayah) ?? '' }
    editingNoteRef.current = next
    setEditingNote(next)
  }, [commitOpenAnnotation])
  const onAnnotationChange = useCallback((text: string) => {
    setEditingNote((open) => (open ? { ...open, text } : open))
  }, [])
  const onAnnotationEditDone = useCallback((ayah: number) => {
    if (editingNoteRef.current?.ayah === ayah) commitOpenAnnotation()
  }, [commitOpenAnnotation])
  const onAnnotationDelete = useCallback((ayah: number) => {
    const open = editingNoteRef.current
    if (open?.ayah !== ayah) return
    editingNoteRef.current = { ...open, text: '' }
    commitOpenAnnotation()
  }, [commitOpenAnnotation])
  const dismissAyahRailTip = useCallback(() => {
    dismissEducation('ayah_rail')
    setAyahRailTipOpen(false)
  }, [])

  const onToggleBookmark = useCallback(
    (n: number) => {
      const nowBookmarked = appStore.toggleBookmark(n)
      if (bookmarkTipOpenRef.current) dismissBookmarkTip()
      const settings = appStore.getSnapshot().settings
      if (
        shouldShowBookmarkTip({
          educationGuidesEnabled: settings.educationGuidesEnabled,
          developerMode: settings.developerMode,
          annotationsEnabled: settings.annotationsEnabled,
          nowBookmarked,
        })
      ) {
        if (ayahRailTipOpenRef.current) {
          dismissEducation('ayah_rail')
          setAyahRailTipOpen(false)
        }
        setBookmarkTipCenterY(Number.NaN)
        setBookmarkTipAyah(n)
        void focusAyah(n, { animate: true, preRoll: true }).finally(() => {
          setBookmarkTipOpen(true)
        })
      }
      return nowBookmarked
    },
    [focusAyah],
  )
  const surahIdRef = useRef(content?.surah.id ?? 0)
  surahIdRef.current = content?.surah.id ?? 0
  const onHoldWord = useCallback(
    (a: number, word: Word) => {
      paperSelectHaptic()
      appStore.openRootViewer(surahIdRef.current, a, word)
    },
    [],
  )

  // The chapter's commentary by the verse it is set under; empty while switched off.
  const tafsir = useMemo(
    () => state.settings.tafsirEnabled && content
      ? tafsirOf(state.settings.tafsirEdition).passages(content.surah.id) : new Map<number, TafsirPassage>(),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the revision stands for the cache's contents
    [state.settings.tafsirEnabled, state.settings.tafsirEdition, content?.surah.id, state.textsRevision],
  )

  const onOpenTafsir = useCallback((ayah: number, at: { x: number; y: number }) => {
    const box = document.getElementById(`ayah-${ayah}`)?.closest('.sheet')?.getBoundingClientRect()
    if (!box) return
    appStore.openTafsir(ayah, { x: (at.x - box.left) / box.width, y: (at.y - box.top) / box.height })
  }, [])

  const bookmarkedAyahs = useMemo(() => {
    const id = content?.surah.id
    if (id == null) return new Set<number>()
    const set = new Set<number>()
    for (const b of state.bookmarks) {
      if (b.surahId === id) set.add(b.ayah)
    }
    return set
  }, [state.bookmarks, content?.surah.id])

  const side = state.settings.ayahSelectorSide
  // Keep depth/active correct for the parked empty reader at app start.
  const depth = Math.max(0, stackLayer - READER_LAYER)
  const isTop = stackLayer === READER_LAYER
  const referenceOpen = referencePageOpen(state)
  const ownsReaderKeyboard = readerOwnsKeyboard(
    isTop && !(spread && mushaf && state.stackLayer <= COVER_LAYER),
    referenceOpen,
  )
  const readingAyah = scrollReadingAyah(searchTarget?.ayah ?? state.openAyah, focusedAyah, readingScrolled.current,
    state.player.isPlaying && state.player.nowPlaying?.surahId === content?.surah.id)
  useEffect(() => {
    if (!isTop || mushaf || !initialFocusSettled || !content) return
    appStore.rememberReading({ surahId: content.surah.id, ayah: readingAyah })
    rememberChapterPlace(content.surah.id, readingAyah)
  }, [isTop, mushaf, initialFocusSettled, content?.surah.id, readingAyah])
  useEffect(() => setSearchTarget(null), [state.readerOpenRevision, state.player.isPlaying ? state.activeAyah : null])
  const peeking = stackLayer > READER_LAYER
  const active = isTop || peeking
  // Instant recess — hold across ayah-join buffering, release on user pause
  // in the same tick (no 350 ms debounce lag on the transport).
  const recitingActive = isRecitingSession({
    sameSurah: state.player.nowPlaying?.surahId === content?.surah.id,
    isPlaying: state.player.isPlaying,
    isBuffering: state.player.isBuffering,
  })
  const receded = recitingActive
  // A verse heard is also where its chapter was left.
  const heardAyah = recitingActive && state.player.isPlaying ? state.player.nowPlaying?.ayah : null
  useEffect(() => {
    if (content && heardAyah != null) rememberChapterPlace(content.surah.id, heardAyah)
  }, [content?.surah.id, heardAyah])

  useEffect(() => {
    setWayBack(null)
    if (state.readerOpenIntent !== 'restored') return
    const settled = window.setTimeout(() => setWayBack('start'), SHEET_SETTLE_MS)
    return () => window.clearTimeout(settled)
  }, [state.readerOpenRevision])
  useEffect(() => {
    if (wayBack == null) return
    const gone = window.setTimeout(() => setWayBack(null), WAY_BACK_MS)
    return () => window.clearTimeout(gone)
  }, [wayBack])
  // Recitation takes the page: the voice decides where the reader is now.
  useEffect(() => { if (recitingActive) setWayBack(null) }, [recitingActive])
  const recessingAyahs = recitingActive || state.wordTapAwaitingVoice
  // Waiting on the stream download: while the spinner holds, the whole page
  // — the recited tail and the opening basmalah included — waits under
  // Upcoming paper (same rule as Android). The wait is the buffering itself,
  // with no spoken-word gate: the moment it begins the page fades as one
  // synchronized action; see StreamWaitRelease for when it wakes.
  // A word tap is not that wait: until its sought word is heard the page
  // keeps the ordinary recitation look.
  const [streamWait, setStreamWait] = useState(false)
  const [streamWaitRelease] = useState(() => new StreamWaitRelease())
  useEffect(() => {
    if (streamWaitEngages(state.player.isBuffering, state.wordTapAwaitingVoice)) {
      streamWaitRelease.engaged(performance.now())
      setStreamWait(true)
      return
    }
    if (state.wordTapAwaitingVoice) {
      streamWaitRelease.dropped()
      setStreamWait(false)
      return
    }
    const settle = window.setTimeout(
      () => setStreamWait(false),
      streamWaitRelease.holdMs(performance.now()),
    )
    return () => window.clearTimeout(settle)
  }, [state.player.isBuffering, state.wordTapAwaitingVoice, streamWaitRelease])
  // This sheet is keyed by chapter, so the ref starts false at every opening.
  const recitedSinceOpen = useRef(false)

  // —— Green reading-place ribbon (Android parkedPlace). Snapshot the
  // shared Continue target for this visit; a deliberate pause moves it.
  const [parkedPlace, setParkedPlace] = useState<AyahRef | null>(() => {
    const saved = appStore.getSnapshot().settings
    return saved.lastSurah > 0 && saved.lastAyah > 0 ? { surahId: saved.lastSurah, ayah: saved.lastAyah } : null
  })
  const [placeUnfurl, setPlaceUnfurl] = useState<{ ayah: number; token: number }>({ ayah: 0, token: 0 })
  const renderedSurahId = content?.surah.id ?? 0
  const playingHere = state.player.nowPlaying?.surahId === renderedSurahId && state.player.isPlaying
  const [playedHere, setPlayedHere] = useState(playingHere)
  const pausedPlaceAyah = pausedReadingPlaceRibbonAyah({
    renderedSurahId,
    mediaSurahId: state.player.nowPlaying?.surahId,
    mediaAyah: state.player.nowPlaying?.ayah,
    isPlaying: state.player.isPlaying,
    isBuffering: state.player.isBuffering,
    playedHere,
  })
  useEffect(() => {
    if (playingHere) {
      setPlayedHere(true)
      return
    }
    if (pausedPlaceAyah == null) return
    const timer = window.setTimeout(() => {
      setParkedPlace({ surahId: renderedSurahId, ayah: pausedPlaceAyah })
      setPlaceUnfurl((previous) => ({ ayah: pausedPlaceAyah, token: previous.token + 1 }))
      setPlayedHere(false)
    }, PLACE_RIBBON_PAUSE_HOLD_MS)
    return () => window.clearTimeout(timer)
  }, [playingHere, pausedPlaceAyah, renderedSurahId])
  const parkedPlaceAyah = parkedPlace?.surahId === renderedSurahId ? parkedPlace.ayah : null
  const consumePlaceUnfurl = useCallback((token: number) => {
    setPlaceUnfurl((current) => (current.token === token ? { ayah: 0, token } : current))
  }, [])

  const idleTipAlways = useMediaQuery(IDLE_TIP_QUERY)
  const backToPlaceVisible = useBackToPlaceVisible()

  // Whatever else holds the page's foot. Back to start waits it out; Scroll
  // back goes, since the reader has gone somewhere else.
  const [railExpanded, setRailExpanded] = useState(false)
  const gatherBarShown = useLinger(state.gathering, GATHER_BAR_EXIT_MS)
  const footTaken = backToPlaceVisible || railExpanded || editingNote != null || state.gathering
  const dropScrollBack = useCallback(() => setWayBack((way) => (way === 'start' ? way : null)), [])
  useEffect(() => { if (footTaken || mushaf) dropScrollBack() }, [footTaken, mushaf, dropScrollBack])

  // —— The favourite voices the bar's reciter name raises.
  const [pickerRaised, setPickerOpen] = useState(false)
  const closePicker = useCallback(() => setPickerOpen(false), [])
  const reciterButtonRef = useRef<HTMLButtonElement>(null)
  const pickerBlocked = state.player.error != null || (mushaf && recitingActive)
  const pickerOpen = pickerRaised && !pickerBlocked
  useEffect(closePicker, [stackLayer, mushaf, state.gathering, pickerBlocked, closePicker])

  // Keep the screen awake while reciting (Android FLAG_KEEP_SCREEN_ON).
  useEffect(() => {
    if (!recitingActive || typeof navigator === 'undefined' || !('wakeLock' in navigator)) return
    let lock: WakeLockSentinel | null = null
    let cancelled = false
    const acquire = async () => {
      try {
        const next = await navigator.wakeLock.request('screen')
        if (cancelled) void next.release().catch(() => undefined)
        else lock = next
      } catch {
        /* denied / hidden tab */
      }
    }
    void acquire()
    const onVisible = () => {
      if (document.visibilityState === 'visible' && (lock == null || lock.released)) void acquire()
    }
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      cancelled = true
      document.removeEventListener('visibilitychange', onVisible)
      void lock?.release().catch(() => undefined)
    }
  }, [recitingActive])

  // A note left open commits when the reader leaves the sheet or chapter.
  useEffect(() => {
    if (!isTop) commitOpenAnnotation()
  }, [isTop, commitOpenAnnotation])
  useEffect(() => () => commitOpenAnnotation(), [commitOpenAnnotation])
  // Switched off in Settings: annotations are simply not part of the page.
  useEffect(() => {
    if (!state.settings.annotationsEnabled) {
      editingNoteRef.current = null
      setEditingNote(null)
    } else if (state.gathering) {
      // Gathering takes the page's taps: a note still being written commits.
      commitOpenAnnotation()
    }
  }, [state.settings.annotationsEnabled, state.gathering, commitOpenAnnotation])

  // Virtualization center: follow the reciting ayah, else the open/focus verse.
  // Window only expands during scroll (never unmounts under the viewport).
  const mountCenter =
    state.activeAyah != null && state.activeAyah > 0
      ? state.activeAyah
      : focusedAyah || state.openAyah || 1
  const mountRange = useProgressiveAyahWindow(
    content?.surah.ayahCount ?? 0,
    mountCenter,
    content?.surah.id,
    requestedMountAyah,
  )
  const nextSurah = useMemo(() => {
    const id = content?.surah.id
    if (id == null || id >= 114) return null
    return state.surahs.find((s) => s.id === id + 1) ?? null
  }, [content?.surah.id, state.surahs])

  const advanceToNextChapter = useCallback((nextId: number) => {
    const scroll = scrollRef.current
    if (scroll) void onAdvanceChapter(nextId, scroll, showTopTitle)
  }, [onAdvanceChapter, showTopTitle])
  const previousSurah = useMemo(() => {
    const id = content?.surah.id
    if (id == null || id <= 1) return null
    return state.surahs.find((s) => s.id === id - 1) ?? null
  }, [content?.surah.id, state.surahs])
  // Pull past either end of the chapter to open its neighbour (Android).
  const openPreviousByPull = useChapterPull({
    scrollRef,
    enabled: !mushaf && isTop && content != null,
    surahId: content?.surah.id ?? 0,
    nextSurahId: nextSurah?.id ?? null,
    previousSurahId: previousSurah?.id ?? null,
    advancing: chapterAdvancing,
    onAdvanceNext: advanceToNextChapter,
  })

  const activeQuery = activeSearchQuery(searchActive, searchQuery)
  // Keep the input snappy — match/highlight work trails by a frame or two.
  const deferredQuery = useDeferredValue(activeQuery)
  const searchContent = useMemo(() => {
    if (!searchActive || !readerSurah || readerSurah.id === content?.surah.id) return content
    return QuranRepository.surahContent(readerSurah.id)
  }, [searchActive, readerSurah?.id, content])
  const searchableAyahs = useMemo(() => {
    if (!searchContent) return [] as { number: number; translationLower: string; glossLowers: string[] }[]
    return searchContent.ayahs.map((a) => ({
      number: a.number,
      translationLower: foldEnglish(a.rendering ? `${a.translation}\n${a.rendering}` : a.translation).toLowerCase(),
      glossLowers: a.words.map((w) => foldEnglish(w.translation).toLowerCase()),
    }))
  }, [searchContent])
  const searchMatches = useMemo(() => {
    if (!deferredQuery) return [] as number[]
    const q = deferredQuery.toLowerCase()
    const matches: number[] = []
    for (const a of searchableAyahs) {
      if (
        a.translationLower.includes(q) ||
        a.glossLowers.some((g) => g.includes(q))
      ) {
        matches.push(a.number)
      }
    }
    return matches
  }, [searchableAyahs, deferredQuery])
  const matchAyahSet = useMemo(() => new Set(searchMatches), [searchMatches])
  const matchIndex = Math.min(
    Math.max(0, searchIndex),
    Math.max(0, searchMatches.length - 1),
  )

  // Reset search / collapsed title when the surah changes.
  useEffect(() => {
    setSearchActive(false)
    setSearchQuery('')
    setSearchIndex(0)
    setShowTopTitle(false)
  }, [content?.surah.id])

  // Unread-style chrome: once the opening header leaves the scrollport,
  // the surah name reappears centred in the top bar (Android OrnateSurahTitle).
  useEffect(() => {
    const root = scrollRef.current
    const header = headerRef.current
    if (!root || !header || !content || !isTop) return
    const io = new IntersectionObserver(
      (entries) => {
        const entry = entries[0]
        if (!entry) return
        setShowTopTitle(!entry.isIntersecting)
      },
      { root, threshold: 0 },
    )
    io.observe(header)
    return () => io.disconnect()
  }, [content?.surah.id, isTop])

  // New query → first match.
  useEffect(() => {
    setSearchIndex(0)
  }, [activeQuery])

  // Jump the reading line to the current search hit.
  // Debounce while the query is changing so each keystroke does not start a
  // Motion glide; prev/next (matchIndex only) jumps immediately.
  const prevSearchQueryRef = useRef(deferredQuery)
  useEffect(() => {
    if (!isTop || !content || deferredQuery == null) return
    const target = searchMatches[matchIndex]
    if (target == null) return
    const queryChanged = prevSearchQueryRef.current !== deferredQuery
    prevSearchQueryRef.current = deferredQuery
    const delay = queryChanged ? 140 : 0
    const handle = window.setTimeout(() => {
      if (mushaf) {
        setSearchTarget({ surahId: searchContent!.surah.id, ayah: target })
        return
      }
      readingScrolled.current = false
      setSearchTarget({ surahId: content.surah.id, ayah: target })
      pendingJumpAyah.current = target
      setFocusedAyah(target)
      focusedPositionRef.current = target
      bumpRail()
      void focusAyah(target, { animate: true, preRoll: true }).finally(() => {
        setFocusedAyah(target)
        focusedPositionRef.current = target
        bumpRail()
        pendingJumpAyah.current = null
      })
    }, delay)
    return () => window.clearTimeout(handle)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [deferredQuery, matchIndex, searchMatches, isTop, searchContent?.surah.id, mushaf])

  useEffect(() => {
    const el = scrollRef.current
    const count = content?.surah.ayahCount ?? 1
    focus.bind(el, count, 0)
  }, [content?.surah.id, content?.surah.ayahCount, isTop])

  // Settle every explicit reader open — one frame after mount so the peel
  // keeps its first paint. The revision distinguishes bookmark/search opens
  // from playback and rail updates to openAyah.
  // Continuous next-chapter advance owns scroll/transform — only pin focus.
  useEffect(() => {
    if (!content || !isTop || mushaf || initialFocusSettled) return
    if (chapterAdvancing) {
      setFocusedAyah(Math.max(1, state.openAyah || 1))
      setShowTopTitle(false)
      setSettledOpenRevision(state.readerOpenRevision)
      return
    }
    const ayah = state.readingPlace?.surahId === content.surah.id
      ? state.readingPlace.ayah : state.openAyah || 1
    let cancelled = false
    const raf = requestAnimationFrame(() => {
      if (cancelled) return
      // A chapter opened at its first verse opens on its title, as Android's
      // list does at scroll 0. Putting ayah 1 on the reading line pushed the
      // rosette and name off a phone-height sheet. Landings inside a chapter
      // (bookmark, search, Continue) still take the reading line.
      if (readerOpensOnTitle(ayah, state.readerOpenIntent)) {
        const el = scrollRef.current
        if (el) el.scrollTop = 0
        setFocusedAyah(1)
        setSettledOpenRevision(state.readerOpenRevision)
        return
      }
      void focusAyah(ayah, { animate: false, preRoll: false }).then(() => {
        if (cancelled) return
        setFocusedAyah(focus.focusedAyah())
        setSettledOpenRevision(state.readerOpenRevision)
      })
    })
    return () => {
      cancelled = true
      cancelAnimationFrame(raf)
    }
    // Explicit opens only — not playback updates to the session anchor.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [content?.surah.id, state.readerOpenRevision, isTop, mushaf, initialFocusSettled])

  // Measure the reader sheet for tip placement.
  useEffect(() => {
    const el = sheetRef.current
    if (!el) return
    const measure = () => {
      const rect = el.getBoundingClientRect()
      const bar = document.querySelector<HTMLElement>('#playback-pin .player-bar') ?? el.querySelector<HTMLElement>('.player-bar')
      const bodyHeight = Math.min(rect.height, (bar?.getBoundingClientRect().top ?? rect.bottom) - rect.top)
      setSheetSize({ width: rect.width, height: rect.height, bodyHeight })
    }
    measure()
    const ro = new ResizeObserver(measure)
    ro.observe(el)
    const bar = document.querySelector<HTMLElement>('.player-bar')
    if (bar) ro.observe(bar)
    return () => ro.disconnect()
  }, [content?.surah.id, isTop, mushaf, spread, playbackPinned])

  // A reader can disable lessons from Reading help.
  useEffect(() => {
    if (
      !state.settings.educationGuidesEnabled || !state.settings.developerMode
    ) {
      setBookmarkTipOpen(false)
      setAyahRailTipOpen(false)
    }
  }, [state.settings.educationGuidesEnabled, state.settings.developerMode])

  // Offer the rail lesson only as a chapter settles. Replaying hints over
  // an already-open reader waits for the next chapter opening —
  // do not key this effect on the guides toggle itself.
  useEffect(() => {
    if (
      !isTop ||
      referenceOpen ||
      !initialFocusSettled ||
      !Number.isFinite(ayahRailTipCenterY) ||
      chapterAdvancing ||
      recitingActive
    ) {
      return
    }
    const timer = window.setTimeout(() => {
      const settings = appStore.getSnapshot().settings
      if (
        shouldShowAyahRailTip({
          educationGuidesEnabled: settings.educationGuidesEnabled,
          developerMode: settings.developerMode,
        }) &&
        !bookmarkTipOpenRef.current
      ) {
        setAyahRailTipOpen(true)
      }
    }, 320)
    return () => window.clearTimeout(timer)
  }, [
    content?.surah.id,
    isTop,
    referenceOpen,
    initialFocusSettled,
    ayahRailTipCenterY,
    chapterAdvancing,
    recitingActive,
  ])

  // Measure the live ribbon while the bookmark lesson is open.
  useEffect(() => {
    if (!bookmarkTipOpen || bookmarkTipAyah <= 0) return
    const sheet = sheetRef.current
    if (!sheet) return
    const measure = () => {
      const ribbon = sheet.querySelector(
        `#ayah-${bookmarkTipAyah} .verse-ribbon`,
      )
      if (!(ribbon instanceof HTMLElement)) return
      const sheetRect = sheet.getBoundingClientRect()
      const ribbonRect = ribbon.getBoundingClientRect()
      setBookmarkTipCenterY(
        ribbonRect.top + ribbonRect.height / 2 - sheetRect.top,
      )
    }
    measure()
    const raf = requestAnimationFrame(measure)
    return () => cancelAnimationFrame(raf)
  }, [bookmarkTipOpen, bookmarkTipAyah, focusedAyah])

  // Page drag dismisses open lessons (Android listDragged parity).
  useEffect(() => {
    const el = scrollRef.current
    if (!el || (!bookmarkTipOpen && !ayahRailTipOpen)) return
    let lastTop = el.scrollTop
    const onScroll = () => {
      if (Math.abs(el.scrollTop - lastTop) < 2) return
      lastTop = el.scrollTop
      if (bookmarkTipOpenRef.current) dismissBookmarkTip()
      if (ayahRailTipOpenRef.current) dismissAyahRailTip()
    }
    el.addEventListener('scroll', onScroll, { passive: true })
    return () => el.removeEventListener('scroll', onScroll)
  }, [
    bookmarkTipOpen,
    ayahRailTipOpen,
    dismissBookmarkTip,
    dismissAyahRailTip,
  ])

  // Escape dismisses an open guide before other reader shortcuts.
  useEffect(() => {
    if (!isTop || (!bookmarkTipOpen && !ayahRailTipOpen)) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      e.preventDefault()
      e.stopPropagation()
      if (bookmarkTipOpenRef.current) dismissBookmarkTip()
      else if (ayahRailTipOpenRef.current) dismissAyahRailTip()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [
    isTop,
    bookmarkTipOpen,
    ayahRailTipOpen,
    dismissBookmarkTip,
    dismissAyahRailTip,
  ])

  // Progressive mount expands — refresh focus geometry without re-homing.
  useEffect(() => {
    if (!content || !isTop || mountRange.complete) return
    focus.invalidateLayout()
  }, [mountRange.lo, mountRange.hi, content?.surah.id, isTop])

  // Home word-search hit: repeated full-word orange breaths on the
  // matched word once the verse is on screen (Android SearchHitFlash).
  const pendingFlash = state.pendingSearchFlash
  const [flashTarget, setFlashTarget] = useState<{
    ayah: number
    wordPosition: number
    wordPositions: number[]
    focusActive: boolean
    text?: string
  } | null>(null)
  useEffect(() => {
    if (!content || !isTop || !initialFocusSettled || pendingFlash == null) {
      setFlashTarget(null)
      return
    }
    const ayah = pendingFlash.ayah
    const word = pendingFlash.wordPosition
    const ayahRow = content.ayahs.find((a) => a.number === ayah)
    const wordPositions = pendingFlash.wordPositions.filter((position) =>
      ayahRow?.words.some((candidate) => candidate.position === position),
    )
    if (!ayahRow || (word > 0 && !ayahRow.words.some((w) => w.position === word)) ||
      (word === 0 && !pendingFlash.text)) {
      appStore.clearSearchFlash()
      return
    }
    let cancelled = false
    let clearTimer = 0
    let fadeTimer = 0
    const startTimer = window.setTimeout(() => {
      if (cancelled) return
      setFlashTarget({
        ayah,
        wordPosition: word,
        wordPositions,
        focusActive: true,
        text: pendingFlash.text,
      })
      clearTimer = window.setTimeout(() => {
        if (cancelled) return
        setFlashTarget((target) => target ? { ...target, focusActive: false } : null)
        fadeTimer = window.setTimeout(() => {
          if (cancelled) return
          setFlashTarget(null)
          appStore.clearSearchFlash()
        }, SearchHitFlash.FOCUS_FADE_MS)
      }, searchHitFlashTotalMs())
    }, SearchHitFlash.START_DELAY_MS)
    return () => {
      cancelled = true
      window.clearTimeout(startTimer)
      window.clearTimeout(clearTimer)
      window.clearTimeout(fadeTimer)
    }
  }, [
    content?.surah.id,
    isTop,
    initialFocusSettled,
    pendingFlash?.ayah,
    pendingFlash?.wordPosition,
    pendingFlash?.wordPositions,
    pendingFlash?.text,
  ])

  // Follow pauses only on a vertical hand drag or the wheel. Touch events, not
  // pointer events: the browser cancels a finger's pointer the moment it starts
  // panning, often inside the slop. Bound once a chapter, so a verse changing
  // under the finger does not forget the drag.
  const pauseFollowRef = useRef<() => void>(() => {})
  useEffect(() => {
    const el = scrollRef.current
    if (!el || !content || !isTop) return
    let start: { x: number; y: number } | null = null
    const begin = (x: number, y: number) => {
      focus.stopGlide()
      start = { x, y }
    }
    const move = (x: number, y: number) => {
      if (!start || !shouldPauseFollowOnDrag(x - start.x, y - start.y)) return
      start = null
      pauseFollowRef.current()
    }
    const end = () => { start = null }
    const onTouchStart = (e: TouchEvent) => {
      // Two fingers pinch the text; they do not drag the page.
      if (e.touches.length > 1) end()
      else begin(e.touches[0]!.clientX, e.touches[0]!.clientY)
    }
    const onTouchMove = (e: TouchEvent) => {
      if (e.touches.length === 1) move(e.touches[0]!.clientX, e.touches[0]!.clientY)
    }
    const onPointerDown = (e: PointerEvent) => {
      if (e.pointerType !== 'touch' && e.button === 0) begin(e.clientX, e.clientY)
    }
    const onPointerMove = (e: PointerEvent) => {
      if (e.pointerType !== 'touch') move(e.clientX, e.clientY)
    }
    const onPointerUp = (e: PointerEvent) => {
      if (e.pointerType !== 'touch') end()
    }
    const onWheel = () => pauseFollowRef.current()
    const passive = { passive: true }
    el.addEventListener('touchstart', onTouchStart, passive)
    el.addEventListener('touchmove', onTouchMove, passive)
    el.addEventListener('touchend', end)
    el.addEventListener('touchcancel', end)
    el.addEventListener('pointerdown', onPointerDown)
    el.addEventListener('pointermove', onPointerMove)
    el.addEventListener('pointerup', onPointerUp)
    el.addEventListener('pointercancel', onPointerUp)
    el.addEventListener('wheel', onWheel, passive)
    return () => {
      el.removeEventListener('touchstart', onTouchStart)
      el.removeEventListener('touchmove', onTouchMove)
      el.removeEventListener('touchend', end)
      el.removeEventListener('touchcancel', end)
      el.removeEventListener('pointerdown', onPointerDown)
      el.removeEventListener('pointermove', onPointerMove)
      el.removeEventListener('pointerup', onPointerUp)
      el.removeEventListener('pointercancel', onPointerUp)
      el.removeEventListener('wheel', onWheel)
    }
  }, [content?.surah.id, isTop, focus])

  // Scroll readout + return-to-verse placement.
  // Follow pauses only on user vertical drag / wheel — never on FocusEngine
  // or keepWordInView scrollTop writes (Android pointerInput parity).
  useEffect(() => {
    const el = scrollRef.current
    if (!el || !content || !isTop) return
    const focusTarget = playbackFocusTarget(state.scrollAyah, state.activeBasmalah)

    const update = () => {
      // Skip heavy DOM readout while Motion is writing scrollTop — per-frame
      // React updates were the main mobile lag source during verse glides.
      if (focus.isAnimating()) return

      if (pendingJumpAyah.current != null) {
        const pinned = pendingJumpAyah.current
        setFocusedAyah((prev) => (prev === pinned ? prev : pinned))
        if (focusedPositionRef.current !== pinned) {
          focusedPositionRef.current = pinned
          bumpRail()
        }
        if (focusTarget != null && !state.followEnabled) {
          const placement = focus.placementOf(focusTarget)
          setShowReturn(true)
          setReturnPointUp(pointUp(placement))
        } else {
          setShowReturn(false)
        }
        return
      }
      const nextPos = focus.readoutPosition()
      const next = Math.min(
        content.surah.ayahCount,
        Math.max(1, Math.floor(nextPos)),
      )
      // Continuous scroll readout: write the ref + nudge the rail canvas to
      // repaint — never React state, otherwise the whole reader reconciles
      // 60×/s during scroll (every mounted ayah's memo comparator runs).
      if (focusedPositionRef.current !== nextPos) {
        focusedPositionRef.current = nextPos
        bumpRail()
      }
      setFocusedAyah((prev) => (prev === next ? prev : next))

      if (focusTarget != null && !state.followEnabled) {
        const placement = focus.placementOf(focusTarget)
        setShowReturn(true)
        setReturnPointUp(pointUp(placement))
      } else {
        setShowReturn(false)
      }
    }

    // Coalesce scroll → one readout per animation frame (mobile scroll storms).
    let raf = 0
    const onScroll = () => {
      if (raf) return
      raf = requestAnimationFrame(() => {
        raf = 0
        update()
      })
    }

    pauseFollowRef.current = () => {
      setWayBack(null)
      readingScrolled.current = true
      focus.cancel()
      if (state.followEnabled) appStore.setFollowEnabled(false)
      followWasEnabled.current = false
      update()
    }

    el.addEventListener('scroll', onScroll, { passive: true })
    update()
    return () => {
      if (raf) cancelAnimationFrame(raf)
      el.removeEventListener('scroll', onScroll)
    }
  }, [content?.surah.id, state.activeAyah, state.scrollAyah, state.activeBasmalah, state.followEnabled, isTop])

  // Pinch the page to step the text size (Android readerFontScalePinch).
  useEffect(() => {
    const el = scrollRef.current
    if (!el || !isTop || mushaf) return
    return watchReaderPinch(
      el,
      () => appStore.getSnapshot().settings.fontScale,
      (fontScale) => {
        appStore.updateSettings({ fontScale })
        paperSelectHaptic()
      },
    )
  }, [content?.surah.id, isTop, mushaf])

  // The bar's name arrives in step with the header leaving (Android headerExit).
  useEffect(() => {
    const el = scrollRef.current
    const header = headerRef.current
    if (!el || !header || !isTop || mushaf) return
    let raf = 0
    const paint = () => {
      raf = 0
      const title = sheetRef.current?.querySelector<HTMLElement>('.reader-top-title[data-follows]')
      if (!title) return
      const rosette = header.querySelector<HTMLElement>('.rosette')
      const name = header.querySelector<HTMLElement>('.ar-title')
      const start = header.offsetTop + (rosette?.offsetTop ?? 0)
      const end = header.offsetTop + (name ? name.offsetTop + name.offsetHeight : header.offsetHeight) + 40
      const exit = Math.min(1, Math.max(0, (el.scrollTop - start) / Math.max(1, end - start)))
      // FastOutSlowIn, as Android.
      const t = exit <= 0 ? 0 : exit >= 1 ? 1 : 1 - Math.pow(1 - exit, 2.2)
      title.style.setProperty('--title-t', t.toFixed(3))
    }
    const onScroll = () => {
      if (!raf) raf = requestAnimationFrame(paint)
    }
    paint()
    el.addEventListener('scroll', onScroll, { passive: true })
    return () => {
      if (raf) cancelAnimationFrame(raf)
      el.removeEventListener('scroll', onScroll)
    }
  }, [content?.surah.id, isTop, mushaf, showTopTitle])

  // Lyric-style auto-scroll: keep the active target on its adaptive anchor
  // (verse, or chapter-top basmalah header while the lead-in plays).
  // Also re-homes when the media item advances — fade-lead may have already
  // bumped activeAyah, so nowPlaying.ayah is the boundary that must not miss.
  // Defer the glide one frame so play/pause paint (icon + CSS recess) lands
  // first and the Motion scroll does not contend for the same frame budget.
  useEffect(() => {
    if (!isTop || !content) return
    const target = playbackFocusTarget(state.scrollAyah, state.activeBasmalah)
    if (target == null || !state.followEnabled) {
      if (!state.followEnabled) {
        followWasEnabled.current = false
        lastHomedTarget.current = null
        pendingWordTap.current = null
      }
      return
    }
    // Opening a chapter primes its first clip, silent. That is not yet a
    // recitation to follow: the sheet rests on its title until the voice
    // starts, then the opening verse takes the reading line.
    if (recitingActive) recitedSinceOpen.current = true
    if (!recitedSinceOpen.current && target <= 1) return
    if (pendingWordTap.current != null) {
      if (target !== pendingWordTap.current) return
      pendingWordTap.current = null
    }
    const justEnabled = !followWasEnabled.current
    if (!shouldHomeOntoPlaybackTarget(target, justEnabled, lastHomedTarget.current)) return
    let cancelled = false
    const raf = requestAnimationFrame(() => {
      if (cancelled) return
      followWasEnabled.current = true
      lastHomedTarget.current = target
      // Play or Return inside a long verse: its word is where to go. Homing
      // first would glide back to line one and then down again.
      if (justEnabled && focus.exceedsViewport(state.scrollAyah)) {
        setShowReturn(false)
        return
      }
      void focusAyah(target, { animate: true, preRoll: justEnabled }).then(() => {
        if (cancelled) return
        setShowReturn(false)
        setFocusedAyah(focus.focusedAyah())
      })
    })
    return () => {
      cancelled = true
      cancelAnimationFrame(raf)
    }
  }, [
    state.scrollAyah,
    state.activeBasmalah,
    state.followEnabled,
    state.player.nowPlaying?.ayah,
    isTop,
    recitingActive,
    content?.surah.id,
  ])

  // A full-ayah repeat backtracks inside the same audio item, so neither the
  // active ayah nor media key changes. Treat word one as a fresh focus event.
  const wasAtFullAyahRepeatStart = useRef(false)
  useEffect(() => {
    const word = state.activeWord
    const atRepeatStart =
      word != null &&
      startsFullAyahRepeat(word.wordPosition, word.isRepeat, word.repeatStart)
    if (
      atRepeatStart &&
      !wasAtFullAyahRepeatStart.current &&
      state.followEnabled &&
      isTop
    ) {
      void focusAyah(word.ayah, { animate: true, preRoll: false })
    }
    wasAtFullAyahRepeatStart.current = atRepeatStart
  }, [state.activeWord, state.followEnabled, isTop, focusAyah])

  // While reciting, the rail tracks the active ayah (not the scroll readout,
  // which [update] skips during programmatic glides). Sync the ref whenever
  // the active ayah changes so the rail's next paint lands on the new verse.
  useEffect(() => {
    if (recitingActive && state.activeAyah != null) {
      focusedPositionRef.current = state.activeAyah
      bumpRail()
    }
  }, [state.activeAyah, recitingActive, bumpRail])

  // Display reflow (font / mode / gloss) — re-home the pinned verse.
  const layoutReady = useRef(false)
  useEffect(() => {
    if (!isTop || !content) return
    if (!layoutReady.current) {
      layoutReady.current = true
      return
    }
    focus.invalidateLayout()
    dropScrollBack()
    const focusTarget = playbackFocusTarget(state.scrollAyah, state.activeBasmalah)
    const pin =
      state.followEnabled && focusTarget != null
        ? focusTarget
        : focusedAyah
    void focusAyah(pin, { animate: true, preRoll: false })
    // Intentionally keyed on layout-affecting settings only.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    state.settings.readingMode,
    state.settings.showWordGloss,
    state.settings.showTransliteration,
    state.settings.showTranslation,
    state.settings.fontScale,
  ])

  useEffect(() => {
    lastHomedTarget.current = null
    layoutReady.current = false
  }, [content?.surah.id])

  /**
   * Selector / hand jump — Android `requestedJumpAyah` path.
   * Always uses FocusEngine `planJump` (preRoll) so near verses glide the
   * full path and far verses teleport to a doorstep then home-scroll.
   * The rail must not call this while dragging; only on commit.
   *
   * Also parks playback on the jumped ayah (seek while loaded) and updates the
   * session open anchor so Play starts here — not at the chapter opening left
   * by loadSurah. Continue Listening is unchanged until audio actually plays.
   * pendingJump stays set until focus *and* seek settle so an early Play still
   * routes through playLoadedFromAyah (web audio fetch can outlast the glide).
   */
  const jumpToAyah = (ayah: number, wordCursor = false) => {
    if (!content) return
    setWayBack(null)
    readingScrolled.current = false
    setSearchTarget(null)
    const count = content.surah.ayahCount
    const targetAyah = Math.min(count, Math.max(1, Math.round(ayah)))
    const thisSurahLoaded =
      state.player.nowPlaying?.surahId === content.surah.id
    appStore.setFollowEnabled(thisSurahLoaded)
    followWasEnabled.current = thisSurahLoaded
    appStore.onAyahBecameActive(targetAyah)
    pendingJumpAyah.current = targetAyah
    setFocusedAyah(targetAyah)
    focusedPositionRef.current = targetAyah
    bumpRail()
    const seekPromise = thisSurahLoaded
      ? appStore.seekToAyah(targetAyah)
      : Promise.resolve()
    void Promise.all([
      focusAyah(targetAyah, { animate: true, preRoll: true }),
      seekPromise,
    ]).finally(() => {
      // Keep the committed jump target — readout can briefly report the
      // previous ayah while the home-scroll settles on the anchor.
      setFocusedAyah(targetAyah)
      focusedPositionRef.current = targetAyah
      bumpRail()
      // Clear only if no newer jump superseded this one (Android finally guard).
      if (pendingJumpAyah.current === targetAyah) {
        pendingJumpAyah.current = null
        if (wordCursor) scrollRef.current?.querySelector<HTMLElement>(`[data-ayah="${targetAyah}"] [data-reader-word]`)?.focus({ preventScroll: true })
      }
    })
  }

  const glideTo = (place: PagePlace) => {
    // The page moves off the verse it was opened on, as if by hand.
    readingScrolled.current = true
    setMountRequest({ surahId: content!.surah.id, ayah: Math.max(1, place.ayah) })
    void focus.glide(place)
  }
  const goBackToStart = () => {
    setWayBack(null)
    if (!content) return
    // Play now begins where the reader is, not at the verse the open parked.
    appStore.setFollowEnabled(false)
    const { chapterPages } = mushafLeaf.get()
    if (mushaf) mushafLeaf.seek(chapterPages[content.surah.id - 1] ?? 1, content.surah.id)
    else glideTo(PAGE_TOP)
  }

  // The bar is always the playing chapter's (Android `voiceElsewhere`): from
  // any other page it works that voice and leaves the page alone.
  const voiceElsewhere = state.playbackSession && content != null && state.player.nowPlaying != null &&
    state.player.nowPlaying.surahId !== content.surah.id
  const togglePlayback = useCallback(() => {
    if (!content) return
    if (voiceElsewhere) {
      void appStore.toggleVoice()
      return
    }
    // Mushaf: Play recites the leaf in view (Android `mushafPlayTarget`).
    if (mushaf && !state.player.isPlaying && playMushafLeaf()) return
    const thisSurahLoaded = state.player.nowPlaying?.surahId === content.surah.id
    // Only a cold Play on this chapter's own in-flight fetch waits (#289);
    // a tap here while another chapter buffers starts this one (Android).
    if (thisSurahLoaded && state.player.isBuffering && !state.player.isPlaying) return
    const selected = selectedPlaybackAyah({
      ayahCount: content.surah.ayahCount,
      requestedJumpAyah: pendingJumpAyah.current,
      isThisSurahLoaded: thisSurahLoaded,
      followEnabled: state.followEnabled,
      activeAyah: state.activeAyah,
      scrolledAyah: focusedAyah,
    })
    if (!state.player.isPlaying) followWasEnabled.current = false
    void appStore.playPause({
      selectedAyah: selected,
      pendingJump: pendingJumpAyah.current != null,
      enableFollow: !state.player.isPlaying,
    })
  }, [content, focusedAyah, state.activeAyah, state.followEnabled, state.player, mushaf, voiceElsewhere])

  // The reading line is the keyboard cursor. Reuse rail jumps so keys get the
  // same progressive mount, focus glide, playback parking, and follow policy.
  useEffect(() => {
    if (!ownsReaderKeyboard || !content) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (document.querySelector('dialog[open]')) return
      if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey) return
      if (isKeyboardControl(event.target)) return
      if (ayahRailTipOpen || ayahRailTipRendered || bookmarkTipOpen || bookmarkTipRendered) return
      const action = readerKeyboardAction(
        event.key,
        mushaf ? leafPlace?.ayah ?? state.openAyah : pendingJumpAyah.current ?? readingAyah,
        readerSurah?.ayahCount ?? content.surah.ayahCount,
      )
      if (!action) return
      // Holding a navigation key should glide continuously; commands such as
      // Space and B fire once per physical press.
      if (event.repeat && action.type !== 'jump') return
      event.preventDefault()
      if (action.type === 'jump') {
        if (mushaf) setSearchTarget({ surahId: readerSurah?.id ?? content.surah.id, ayah: action.ayah })
        else jumpToAyah(action.ayah, event.target instanceof Element && event.target.matches('[data-reader-word]'))
      }
      else if (action.type === 'playPause') {
        // Gathering is not listening: Space never starts the voice there.
        if (appStore.getSnapshot().gathering) return
        // Words are focusable so Enter can audition one. Space belongs to the
        // reader transport, even if the last Tab/click left a word focused.
        if (event.target instanceof HTMLElement) event.target.blur()
        event.stopPropagation()
        togglePlayback()
      }
      else if (action.type === 'search') {
        if (!recitingActive) setSearchActive(true)
      }
      else if (appStore.getSnapshot().gathering) return
      else if (mushaf && leafPlace) appStore.toggleBookmarkAt(leafPlace.surahId, leafPlace.ayah)
      else onToggleBookmark(readingAyah)
    }
    // Capture before React's word-level key handler can audition the word.
    window.addEventListener('keydown', onKeyDown, true)
    return () => window.removeEventListener('keydown', onKeyDown, true)
  }, [
    content,
    readingAyah,
    ownsReaderKeyboard,
    recitingActive,
    togglePlayback,
    onToggleBookmark,
    mushaf,
    leafPlace,
    readerSurah,
    state.openAyah,
    ayahRailTipOpen,
    ayahRailTipRendered,
    bookmarkTipOpen,
    bookmarkTipRendered,
  ])

  const closeSearch = useCallback(() => {
    setSearchActive(false)
    setSearchQuery('')
    setSearchIndex(0)
  }, [])

  useEffect(() => {
    if (!recitingActive || !searchActive) return
    searchInputRef.current?.blur()
    // Match the header's --chrome-recede-ms before removing its field.
    const timer = window.setTimeout(closeSearch, 520)
    return () => window.clearTimeout(timer)
  }, [recitingActive, searchActive, closeSearch])

  useBackClose(isTop && searchActive, closeSearch)
  useBackClose(isTop && repeatOpen, () => setRepeatOpen(false))
  useBackClose(isTop && pickerOpen, closePicker)
  useBackClose(isTop && state.gathering, () => appStore.exitGather())
  useBackClose(isTop && railExpanded, () => railHandleRef.current?.dismiss())
  useBackClose(isTop && editingNote != null, commitOpenAnnotation)

  const stepSearch = (delta: number) => {
    // A finger's keyboard would stand over the hit (Android hides it).
    if (window.matchMedia('(pointer: coarse)').matches) searchInputRef.current?.blur()
    if (searchMatches.length === 0) return
    setSearchIndex(
      (matchIndex + delta + searchMatches.length) % searchMatches.length,
    )
  }

  const readerItems = useMemo(
    () => (content ? buildReaderItems(content.ayahs) : []),
    [content],
  )
  const visibleItems = useMemo(() => {
    if (!content || mountRange.complete) return readerItems
    return sliceReaderItems(readerItems, mountRange.lo, mountRange.hi)
  }, [content, readerItems, mountRange.lo, mountRange.hi, mountRange.complete])
  const topPad =
    !mountRange.complete && mountRange.lo > 1
      ? (mountRange.lo - 1) * AYAH_SPACER_EST_PX
      : 0
  const bottomPad =
    content && !mountRange.complete && mountRange.hi < content.surah.ayahCount
      ? (content.surah.ayahCount - mountRange.hi) * AYAH_SPACER_EST_PX
      : 0

  const railMarksForSurah = useMemo(() => (content ? railMarks(content.ayahs) : null), [content])

  if (!content) {
    return (
      <div
        className="sheet"
        data-name="reader"
        data-layer={READER_LAYER}
        data-depth={depth}
        data-active={active}
        data-empty={!isTop && !peeking ? 'true' : undefined}
      />
    )
  }

  // Recess is one paper veil per inactive ayah (`.ayah-recess-veil` under
  // `.scroll[data-reciting]`) — not per-word opacity. Inactive ayahs keep
  // dimmed=false so memo(AyahBlock) skips them on play/pause. Karaoke ink
  // still flows through isActiveAyah + activeWord.
  const preface = prefaceState(state.activeBasmalah, false)
  const showBasmalah = surahOpensWithBasmalahPreface(content.surah.id)
  const ayahCount = content.surah.ayahCount
  const pageNumberScript = state.settings.pageNumberScript
  // Rail tracks the recitation only while playing; otherwise the reading line.
  const railAyah =
    recitingActive && state.activeAyah != null ? state.activeAyah : focusedAyah

  // Keep the rail off under-sheets — when Settings (or any sheet above) is
  // open, a peek of the reader must not show the dial hanging beside it.
  const ordinals = new Map(
    state.gatherSelection.map((ref, index) => [ayahKey(ref.surahId, ref.ayah), index + 1]),
  )
  const rail = mushaf ? null : isTop ? (
    <AyahSelectorRail
      ref={railHandleRef}
      ayahCount={ayahCount}
      currentAyah={railAyah}
      currentPositionRef={focusedPositionRef}
      bookmarkedAyahs={bookmarkedAyahs}
      placeAyah={parkedPlaceAyah}
      marks={railMarksForSurah}
      side={side}
      receded={receded || editingNote != null}
      gathering={state.gathering}
      onJump={jumpToAyah}
      onExpandedChange={(expanded) => {
        setRailExpanded(expanded)
        if (expanded && ayahRailTipOpenRef.current) dismissAyahRailTip()
      }}
      onCollapsedCenterY={setAyahRailTipCenterY}
    />
  ) : null

  const bookmarkTipSide = side === 'left' ? 'right' : 'left'
  const ayahRailTipVisible =
    ayahRailTipOpen && Number.isFinite(ayahRailTipCenterY)
  const bookmarkTipVisible =
    bookmarkTipOpen &&
    bookmarkTipAyah > 0 &&
    Number.isFinite(bookmarkTipCenterY)

  const repeatMode = state.player.repeatMode
  const nowPlaying = state.player.nowPlaying
  // Cover keeps this same bar and opens the return pill and Close into it.
  const coverChrome =
    playbackPinned && stackLayer === COVER_LAYER && nowPlaying != null && state.playbackSession
  const transportSurah = nowPlaying
    ? state.surahs.find((s) => s.id === nowPlaying.surahId) ?? null
    : null
  const coverSurah = transportSurah
  const coverChapter = coverSurah?.nameTransliteration ?? ''
  const coverAyahLabel = nowPlaying ? `${nowPlaying.surahId}:${Math.max(1, nowPlaying.ayah)}` : ''
  const openCoverVerse = () => {
    if (!nowPlaying) return
    // Android: the return pill opens the reader AT the playing verse, even
    // when its chapter is already the loaded one (openSurah only re-aims).
    appStore.openReading(nowPlaying.surahId, Math.max(1, nowPlaying.ayah), true)
  }
  // Android `shouldKeepWordInView`: every word while the voice plays, not only
  // in verses taller than the page.
  const keepWordInView =
    state.followEnabled && state.player.isPlaying && state.activeWord != null &&
    // A tapped word is on screen already; the one still lit may not be.
    !state.wordTapAwaitingVoice
  // The ink's focus leads by 500 ms so the next verse is uncovered before the
  // handoff (the page follows [scrollAyah], 100 ms). Karaoke ink
  // stays with the actual word/media owner until the audio item hands off.
  // Fade-lead still prepares the *next* verse (Upcoming + recess lift) so the
  // first word's wash is not buried under the veil at handoff.
  // A pause keeps the verse in hand as the voice left it — the words read,
  // the one lit, the ones to come — while the rest of the page comes back to
  // full ink (Android `policyActive`). Only a chapter that has been heard: the
  // quiet playlist parked at open is not one.
  const heardHere = state.playbackSession && state.player.nowPlaying?.surahId === content.surah.id
  const holdingInk = recessingAyahs || heardHere
  const heldAyah = holdingInk ? readerInkAyah(state.activeWord, state.player.nowPlaying?.ayah) : null
  const heldLead = holdingInk && !state.wordTapAwaitingVoice ? state.activeAyah : null
  // Known gap: the experimental Mushaf releases its ink on pause; Android's keeps it.
  const inkAyah = recessingAyahs ? heldAyah : null
  const leadAyah = recessingAyahs ? heldLead : null
  const mushafInkActiveWord =
    inkAyah != null && state.activeWord?.ayah === inkAyah ? state.activeWord : null
  // Whether the voiced verse has had a word yet: after that, no active word
  // means its tail, not its lead-in. Reset when the voice moves on.
  inkReadRef.current = mushafReadHistory(
    inkReadRef.current, inkAyah, state.inkActivation, mushafInkActiveWord != null,
  )
  const mushafInk: MushafInk = recessingAyahs
    ? {
        reciting: true,
        inkAyah,
        leadAyah,
        activeWord: mushafInkActiveWord,
        inkAyahRead: inkReadRef.current.read,
        speed: state.settings.playbackSpeed,
      }
    : MUSHAF_INK_IDLE
  const reciterName =
    state.reciters.find((r) => r.id === state.settings.reciterId)?.name ?? ''
  const playerNotice = state.player.error
  // Pause / spinner only when *this* chapter is the one playing (Android).
  const thisSurahLoaded = nowPlaying?.surahId === content.surah.id
  const bufferingHere = thisSurahLoaded && state.player.isBuffering && !state.player.isPlaying
  const playingHereNow = (thisSurahLoaded || voiceElsewhere) && state.player.isPlaying
  const elsewherePill = voiceElsewhere && !mushaf && !coverChrome && !state.gathering
  const matchLabel =
    searchMatches.length === 0
      ? activeQuery == null
        ? ''
        : '0/0'
      : `${matchIndex + 1}/${searchMatches.length}`

  return (
    <div
      ref={sheetRef}
      className="sheet"
      data-name="reader"
      data-layer={READER_LAYER}
      data-depth={depth}
      data-active={active}
      onPointerDownCapture={(event) => {
        putAwayRef.current = false
        if (!spread || state.settings.readingLayout !== 'mushaf') return
        if (appStore.getSnapshot().stackLayer !== COVER_LAYER) return
        const target = event.target as Element
        // Portals (the facing leaf, the root sheet) are not this page.
        if (!sheetRef.current?.contains(target) || target.closest('.reader-top, .player-bar')) return
        putAwayRef.current = true
        appStore.revealLayer(READER_LAYER)
      }}
      onClickCapture={(event) => {
        if (!putAwayRef.current) return
        putAwayRef.current = false
        event.stopPropagation()
      }}
      style={
        {
          ['--verse-reveal' as string]: chapterTransition?.toId === content.surah.id ? '0' : '1',
          ['--verse-fade' as string]: chapterTransition?.toId === content.surah.id ? '0' : '1',
          ['--reader-paper' as string]: 'var(--paper)',
          ['--reader-ink' as string]: 'var(--ink)',
        } as import('react').CSSProperties
      }
    >
      {peeking ? (
        <button
          type="button"
          className="sheet-edge-back"
          aria-label="Back to reader"
          onClick={() => appStore.revealLayer(READER_LAYER)}
        />
      ) : null}

      {mushafLeafChrome && !searchActive ? null : (
      <div ref={mushafGrid.topRef} className="reader-top" data-receded={receded || editingNote != null} data-search={searchActive}>
        <button
          type="button"
          className={searchActive ? 'back' : 'back back--arrow'}
          aria-label={searchActive ? 'Close search' : 'Back to chapters'}
          disabled={!searchActive && recitingActive}
          onClick={() => {
            if (searchActive) closeSearch()
            else appStore.revealLayer(COVER_LAYER)
          }}
        >
          {searchActive ? <IconClose /> : <IconArrowBack />}
        </button>

        {!mushaf && !searchActive && (pinnedTopNavTitle || content) ? (
          <div
            className="reader-top-title"
            data-visible={showTopTitle && !chapterAdvancing}
            data-advancing={chapterAdvancing && pinnedTopNavTitle != null ? true : undefined}
            data-follows={pinnedTopNavTitle == null ? true : undefined}
            aria-hidden={!showTopTitle && !pinnedTopNavTitle}
          >
            <button
              type="button"
              className="reader-top-title-button"
              aria-label="Scroll to top"
              tabIndex={showTopTitle && !chapterAdvancing ? 0 : -1}
              onClick={() => {
                if (!showTopTitle || chapterAdvancing) return
                // A second tap mid-glide keeps the place the first one left.
                setWayBack((way) => (way == null || way === 'start' ? focus.pagePlace() : way))
                glideTo(PAGE_TOP)
              }}
            >
            <OrnateSurahTitle
              ayahCount={pinnedTopNavTitle?.ayahCount ?? readerSurah!.ayahCount}
              chapterNumber={
                pinnedTopNavTitle?.id ?? readerSurah!.id
              }
              nameArabic={
                pinnedTopNavTitle?.nameArabic ?? readerSurah!.nameArabic
              }
              nameTransliteration={
                pinnedTopNavTitle?.nameTransliteration ??
                readerSurah!.nameTransliteration
              }
            />
            </button>
          </div>
        ) : null}

        {searchActive ? (
          <div className="reader-search">
            <PaperInput
              id="surah-search"
              inputRef={searchInputRef}
              name="surah-search"
              type="search"
              enterKeyHint="search"
              placeholder="Find an English word…"
              value={searchQuery}
              onValueChange={setSearchQuery}
              aria-label={`Search in ${readerSurah?.nameTransliteration ?? 'surah'}`}
              autoFocus
              className="reader-search-input"
              onKeyDown={(e) => {
                if (e.key === 'Escape') {
                  e.preventDefault()
                  closeSearch()
                } else if (e.key === 'Enter') {
                  e.preventDefault()
                  stepSearch(e.shiftKey ? -1 : 1)
                }
              }}
            />
            <span className="reader-search-count" aria-live="polite">
              {matchLabel}
            </span>
            <button
              type="button"
              className="icon-btn"
              aria-label="Previous match"
              disabled={searchMatches.length === 0}
              onClick={() => stepSearch(-1)}
            >
              <IconChevronUp />
            </button>
            <button
              type="button"
              className="icon-btn"
              aria-label="Next match"
              disabled={searchMatches.length === 0}
              onClick={() => stepSearch(1)}
            >
              <IconChevronDown />
            </button>
          </div>
        ) : (
          <div className="reader-actions">
            <button
              type="button"
              className="icon-btn"
              aria-label="Search in surah"
              aria-keyshortcuts="/"
              disabled={recitingActive}
              onClick={() => setSearchActive(true)}
            >
              <IconSearch />
            </button>
            {content ? (
              <ReaderMore
                surahId={content.surah.id}
                showShare={!mushaf}
                anchor="below"
                disabled={recitingActive}
                forceClosed={!isTop || repeatOpen || pickerOpen || searchActive || state.gathering || recitingActive}
              />
            ) : null}
          </div>
        )}
      </div>
      )}

      {/* Overlay on the sheet edge — never a flex sibling of the verse column. */}
      {rail}

      <div className="reader-body">
        <div className="reader-main">
          {mushaf ? (
            <MushafReader
              ownsKeyboard={ownsReaderKeyboard}
              activeSurahId={content.surah.id}
              activeAyah={recitingActive ? state.activeAyah : null}
              openAyah={state.openAyah}
              openRevision={state.readerOpenRevision}
              english={state.settings.readingMode === 'english_only'}
              pageNumberScript={pageNumberScript}
              glyphWiden={state.settings.mushafGlyphWiden / 100}
              searchTarget={searchTarget}
              onReadingPlace={onReadingPlace}
              ink={mushafInk}
              onHoldWord={(surahId, ayah, position, side) => {
                if (state.gathering) return
                const word = QuranRepository.surahContent(surahId).ayahs
                  .find((item) => item.number === ayah)?.words
                  .find((item) => item.position === position)
                if (word) appStore.openRootViewer(surahId, ayah, word, side)
              }}
              onPlayWord={(surahId, ayah, position) => {
                if (state.gathering) {
                  appStore.onVerseTap(surahId, ayah)
                  return
                }
                if (surahId !== content.surah.id) {
                  // Another chapter's words on this leaf: load it and recite
                  // from the tapped word (Android `onMushafWordClick`).
                  void appStore.openSurahAndPlay(surahId, ayah, position)
                  return
                }
                void appStore.playFromWord(ayah, position)
              }}
            />
          ) : (
          <div className="edge-fade">
            {previousSurah != null ? (
              <PreviousChapterPullChrome surah={previousSurah} onOpen={openPreviousByPull} />
            ) : null}
            <div
              className="scroll"
              ref={scrollRef}
              data-reciting={recessingAyahs || undefined}
              data-stream-wait={streamWait || undefined}
              data-search-flash={flashTarget != null || undefined}
              data-search-focus-active={flashTarget?.focusActive || undefined}
              data-chapter-advancing={chapterAdvancing || undefined}
              data-english={state.settings.readingMode === 'english_only' || undefined}
              onPointerDownCapture={() => {
                editingAtPointerDown.current = editingNoteRef.current != null
              }}
              style={{
                ['--upcoming-alpha' as string]: String(inkTuning.upcomingAlpha),
                ['--upcoming-cover' as string]: String(1 - inkTuning.upcomingAlpha),
                ['--ink-fade-ms' as string]: `${inkTuning.inkFadeMs}ms`,
                ['--ayah-mark-fade-ms' as string]: `${inkTuning.ayahMarkFadeMs}ms`,
                ['--recess-ms' as string]: `${inkTuning.recessMs}ms`,
                ['--translit-alpha' as string]: String(TRANSLITERATION_COLOR_ALPHA),
                ['--search-background-alpha' as string]: String(SearchHitFlash.BACKGROUND_ALPHA),
                ['--search-focus-fade-ms' as string]: `${SearchHitFlash.FOCUS_FADE_MS}ms`,
              }}
            >
              <header className="surah-header" ref={headerRef}>
                <SurahHeaderOrnament
                  chapterNumber={content.surah.id}
                  ayahCount={content.surah.ayahCount}
                  themeMode={state.settings.themeMode}
                />
                <p className="ar-title" lang="ar">سُورَةُ {content.surah.nameArabic}</p>
                <h2>
                  {content.surah.nameTransliteration} · {content.surah.nameTranslation}
                </h2>
                <p className="sub">
                  Chapter {content.surah.id} ·{' '}
                  {content.surah.revelationPlace.charAt(0).toUpperCase() +
                    content.surah.revelationPlace.slice(1)}{' '}
                  · {content.surah.ayahCount} ayahs
                </p>
              </header>
              {showBasmalah ? (
                <div
                  id="ayah-0"
                  className="basmalah-block reader-verse-rise"
                  data-ayah="0"
                  data-ayah-active={state.activeBasmalah || undefined}
                  style={{
                    ['--font-scale' as string]: String(state.settings.fontScale),
                  }}
                >
                  <BasmalahCalligraphy
                    className="basmalah"
                    data-state={preface}
                    active={state.activeBasmalah}
                    dimmed={false}
                    segments={() => appStore.basmalahSegments()}
                    onClick={() => void appStore.playAyah(1)}
                  />
                </div>
              ) : null}

              {topPad > 0 ? (
                <div
                  className="ayah-mount-pad"
                  style={{ height: topPad }}
                  aria-hidden
                />
              ) : null}

              {/* One registry for the chapter: a word the reciter joins to the next verse lends to that verse's first. */}
              <WordMotionProvider>
              {visibleItems.map((item) => {
                if (item.kind === 'pageBreak') {
                  return (
                    <PageBreak
                      key={`page-${item.page}`}
                      page={item.page}
                      script={pageNumberScript}
                    />
                  )
                }
                const ayah = item.ayah
                // The word being said, not the verse the page has already led on to.
                const isWordOwner = state.activeWord?.ayah === ayah.number
                // Karaoke word ownership is ink-only. Active-ayah *policy*
                // (Upcoming prep + recess veil) also includes fade-lead so the
                // next verse is faint before handoff — otherwise the first
                // word's wash runs under the lifting paper veil.
                // dimmed stays false: global recess is CSS on
                // `.scroll[data-reciting]`, so inactive ayahs do not reconcile
                // on play/pause.
                const inkOwner = heldAyah === ayah.number
                const policyActive = readerAyahInkPolicyActive(
                  ayah.number,
                  heldAyah,
                  heldLead,
                  state.wordTapAwaitingVoice,
                  recessingAyahs ? state.openingAyah : null,
                )
                const aw =
                  inkOwner && state.activeWord?.ayah === ayah.number
                    ? state.activeWord
                    : null
                return (
                  <div
                    key={ayah.number}
                    className="reader-verse-rise"
                  >
                    <AyahBlock
                      ayah={ayah}
                      activeWord={aw}
                      isActiveAyah={policyActive}
                      dimmed={false}
                      focused={readingAyah === ayah.number}
                      keepActiveWordInView={keepWordInView && isWordOwner}
                      onKeepWordInView={onKeepWordInView}
                      readingMode={state.settings.readingMode}
                      verseNumberScript={state.settings.verseNumberScript}
                      showWordGloss={state.settings.showWordGloss}
                      showTransliteration={state.settings.showTransliteration}
                      showTranslation={state.settings.showTranslation}
                      bookmarked={bookmarkedAyahs.has(ayah.number)}
                      bookmarkSide={bookmarkTipSide}
                      bookmarkChromeAlpha={1}
                      bookmarkInteractive={!recitingActive && editingNote == null}
                      speed={state.settings.playbackSpeed}
                      fontScale={state.settings.fontScale}
                      placeMarked={ayah.number === parkedPlaceAyah}
                      placeUnfurlSignal={ayah.number === placeUnfurl.ayah ? placeUnfurl.token : 0}
                      onPlaceUnfurlConsumed={consumePlaceUnfurl}
                      idleTipAlways={idleTipAlways}
                      onAyahTap={onAyahTap}
                      annotationText={
                        !state.settings.annotationsEnabled || !bookmarkedAyahs.has(ayah.number)
                          ? null
                          : editingNote?.ayah === ayah.number
                            ? editingNote.text
                            : annotationFor(state.annotations, content.surah.id, ayah.number)
                      }
                      isEditingAnnotation={
                        !state.gathering && state.settings.annotationsEnabled &&
                        bookmarkedAyahs.has(ayah.number) && editingNote?.ayah === ayah.number
                      }
                      annotationsHidden={recitingActive}
                      tafsir={tafsir.get(ayah.number)}
                      onOpenTafsir={onOpenTafsir}
                      recededForAnnotationEdit={editingNote != null && editingNote.ayah !== ayah.number}
                      onAnnotationChange={onAnnotationChange}
                      onAnnotationEditDone={onAnnotationEditDone}
                      onEditAnnotation={
                        state.gathering || !state.settings.annotationsEnabled ? undefined : onEditAnnotation
                      }
                      onAnnotationDelete={onAnnotationDelete}
                      onPlayWord={(ayahNumber, position) => {
                        if (state.gathering) {
                          appStore.onVerseTap(content.surah.id, ayahNumber)
                          return
                        }
                        if (editingAtPointerDown.current || editingNoteRef.current != null) return
                        onPlayWord(ayahNumber, position)
                      }}
                      onToggleBookmark={onToggleBookmark}
                      onHoldWord={(ayahNumber, word) => {
                        if (state.gathering) return
                        onHoldWord(ayahNumber, word)
                      }}
                      gathering={state.gathering}
                      gatherOrdinal={ordinals.get(ayahKey(content.surah.id, ayah.number)) ?? null}
                      onMarkTap={() => appStore.onMarkTap(content.surah.id, ayah.number)}
                      onMarkHold={() => {
                        commitOpenAnnotation()
                        appStore.onMarkTap(content.surah.id, ayah.number)
                      }}
                      onVerseBodyTap={() => appStore.onVerseTap(content.surah.id, ayah.number)}
                      searchQuery={
                        deferredQuery != null && matchAyahSet.has(ayah.number)
                          ? deferredQuery
                          : null
                      }
                      flashWordPosition={
                        flashTarget?.ayah === ayah.number
                          ? flashTarget.wordPosition
                          : null
                      }
                      flashWordPositions={
                        flashTarget?.ayah === ayah.number
                          ? flashTarget.wordPositions
                          : NO_SEARCH_FLASH_WORDS
                      }
                      searchFocusActive={
                        flashTarget?.ayah === ayah.number && flashTarget.focusActive
                      }
                      searchFlashText={
                        flashTarget?.ayah === ayah.number
                          ? flashTarget.text
                          : undefined
                      }
                    />
                  </div>
                )
              })}
              </WordMotionProvider>

              {bottomPad > 0 ? (
                <div
                  className="ayah-mount-pad"
                  style={{ height: bottomPad }}
                  aria-hidden
                />
              ) : null}

              {nextSurah != null && mountRange.hi >= content.surah.ayahCount ? (
                <NextChapterFooter
                  surah={nextSurah}
                  themeMode={state.settings.themeMode}
                  enabled={!chapterAdvancing}
                  onOpen={advanceToNextChapter}
                />
              ) : null}
            </div>
          </div>
          )}

          {backToPlaceVisible && !state.gathering ? <BackToPlacePill /> : null}

          {wayBack == null || footTaken || recitingActive ? null : wayBack === 'start' ? (
            <ReturnPill
              label="Back to start"
              heading="up"
              description="Back to the start of the chapter"
              onClick={goBackToStart}
              onDismiss={() => setWayBack(null)}
            />
          ) : (
            <ReturnPill
              label="Scroll back"
              heading="down"
              description="Scroll back to where you were"
              onClick={() => {
                setWayBack(null)
                glideTo(wayBack)
              }}
            />
          )}

          <HoldVerse
            verse={() => document.getElementById(`ayah-${readingAyah}`)}
            page={content?.surah.id}
            commentary={tafsir}
            reciting={recitingActive}
            enabled={isTop && !mushaf && initialFocusSettled}
          />

          {showReturn &&
          recitingActive &&
          !playerNotice &&
          !backToPlaceVisible &&
          playbackFocusTarget(state.scrollAyah, state.activeBasmalah) != null ? (
            <ReturnToAyahButton
              pointUp={returnPointUp}
              onClick={() => {
                followWasEnabled.current = false
                appStore.setFollowEnabled(true)
                setShowReturn(false)
              }}
            />
          ) : null}

          {gatherBarShown ? (
            <ShareRibbon
              barRef={state.gathering ? mushafGrid.footRef : undefined}
              leaving={!state.gathering}
              selection={state.gatherSelection}
              error={state.shareError}
              preparing={state.sharePreparing}
              onCancel={() => appStore.exitGather()}
              onShareText={() => void appStore.shareGatheredText()}
              onShareImage={() => void appStore.shareGatheredImage()}
            />
          ) : null}
          {gatherBarShown ? null : (
          <PlaybackPin active={playbackPinned}>
          <div ref={mushafGrid.footRef} className={`player-bar${coverChrome ? ' cover-chrome' : ''}`} data-mushaf-leaf={mushafLeafChrome || undefined} inert={ayahRailTipOpen || ayahRailTipRendered || bookmarkTipOpen || bookmarkTipRendered}>
            <ReciterPanel open={pickerOpen} buttonRef={reciterButtonRef} onClose={closePicker} />
            {mushafLeafChrome ? <MushafPageDial /> : null}
            <div className="player-reciter-row">
              {playerNotice ? (
                <div className="player-error">
                  <span className="player-error-text" role="status" aria-live="polite">{playerNotice}</span>
                  <button
                    type="button"
                    className="player-error-dismiss"
                    aria-label="Dismiss playback error"
                    onClick={() => appStore.clearPlaybackError()}
                  >
                    <IconClose />
                  </button>
                </div>
              ) : (
                <ReciterButton
                  name={reciterName}
                  open={pickerOpen}
                  receded={receded}
                  buttonRef={reciterButtonRef}
                  onToggle={() => setPickerOpen((open) => !open)}
                />
              )}
              {!playerNotice && mushaf && nowPlaying && transportSurah && transportSurah.id !== readerSurah?.id ? (
                <span className="player-chapter">{transportSurah.nameTransliteration} · {Math.max(1, nowPlaying.ayah)}</span>
              ) : null}
              {coverChrome ? (
                <button
                  type="button"
                  className="player-close"
                  aria-label="Close playback"
                  onClick={() => appStore.dismissFloatingPlayback()}
                >
                  <IconClose />
                </button>
              ) : null}
            </div>
            {coverChrome || elsewherePill ? (
              <button
                type="button"
                className="player-return"
                aria-label={`Return to ${coverChapter} · ${coverAyahLabel}`}
                onClick={openCoverVerse}
              >
                <span className="player-return-chapter">{coverChapter}</span>
                <span className="player-return-sep" aria-hidden="true">
                  {'  ·  '}
                </span>
                <span className="player-return-ayah">{coverAyahLabel}</span>
                <svg className="player-return-arrow" viewBox="0 0 24 24" aria-hidden="true">
                  <path
                    fill="currentColor"
                    d="M5 13h11.17l-4.88 4.88a1 1 0 0 0 1.41 1.42l6.59-6.59a1 1 0 0 0 0-1.41l-6.58-6.6a1 1 0 0 0-1.41 1.41L16.17 11H5a1 1 0 0 0 0 2z"
                  />
                </svg>
              </button>
            ) : null}
            <div className="player-transport">
              {mushafLeafChrome ? <MushafTransportEnds reciting={recitingActive} surahId={content.surah.id} forceClosed={!isTop || repeatOpen || pickerOpen || searchActive || state.gathering} /> : null}
              <button
                type="button"
                className="ctrl repeat-control"
                data-receded={receded && repeatMode === 'off'}
                data-active={repeatMode !== 'off'}
                aria-pressed={repeatMode !== 'off'}
                aria-label="Repeat"
                aria-expanded={repeatOpen}
                // The sheet sets verses of the page's chapter; a voice elsewhere
                // steps through its modes instead, as from Home.
                onClick={() => voiceElsewhere ? appStore.cycleRepeat() : setRepeatOpen(true)}
              >
                <RepeatGlyph shown={repeatMode === 'off' ? 'off' : repeatMode === 'ayah' || (state.player.repeatRange != null && state.player.repeatRange.first === state.player.repeatRange.last) ? 'one' : 'many'} />
              </button>
              <button
                type="button"
                className="ctrl skip skip-back"
                aria-label="Fast backward"
                disabled={!thisSurahLoaded && !voiceElsewhere}
                onClick={() => { setSkipBackTick((tick) => tick + 1); void (voiceElsewhere ? appStore.prev() : appStore.fastBackward()) }}
              >
                <SkipGlyph forward={false} tick={skipBackTick} />
              </button>
              <button
                type="button"
                className="play"
                aria-label={
                  bufferingHere
                    ? 'Buffering'
                    : playingHereNow
                      ? 'Pause'
                      : 'Play'
                }
                aria-keyshortcuts="Space"
                aria-busy={bufferingHere || undefined}
                onClick={togglePlayback}
              >
                <PlayPauseGlyph playing={playingHereNow || bufferingHere} buffering={bufferingHere} />
              </button>
              <button
                type="button"
                className="ctrl skip skip-fwd"
                aria-label="Fast forward"
                disabled={!thisSurahLoaded && !voiceElsewhere}
                onClick={() => { setSkipFwdTick((tick) => tick + 1); void (voiceElsewhere ? appStore.next() : appStore.fastForward()) }}
              >
                <SkipGlyph forward tick={skipFwdTick} />
              </button>
              <button
                type="button"
                className="ctrl speed"
                data-receded={receded && state.settings.playbackSpeed === 1}
                data-active={state.settings.playbackSpeed !== 1}
                aria-label={`Speed ${state.settings.playbackSpeed}×`}
                onClick={() => {
                  const speeds = [0.75, 1, 1.25, 1.5]
                  const i = speeds.indexOf(state.settings.playbackSpeed)
                  const next = speeds[(i + 1) % speeds.length]!
                  appStore.updateSettings({ playbackSpeed: next })
                }}
              >
                <SpeedGlyph label={`${state.settings.playbackSpeed}×`} speed={state.settings.playbackSpeed} />
              </button>
            </div>
          </div>
          </PlaybackPin>
          )}
        </div>
      </div>

      {/* Guides are full bleed like Android's: while the bar is pinned above
          the deck, they must sit on that same layer or the bar clips them. */}
      <PlaybackPin active={playbackPinned}>
        {ayahRailTipVisible || ayahRailTipRendered ? (
          <AyahRailTip
            visible={ayahRailTipVisible}
            railSide={side}
            targetCenterY={
              Number.isFinite(ayahRailTipCenterY)
                ? ayahRailTipCenterY
                : sheetSize.height / 2
            }
            surfaceWidth={sheetSize.width}
            actionBottom={sheetSize.height - 24}
            onDismiss={dismissAyahRailTip}
            onRenderedChange={setAyahRailTipRendered}
          />
        ) : null}

        {bookmarkTipVisible || bookmarkTipRendered ? (
          <BookmarkTip
            visible={bookmarkTipVisible}
            ribbonSide={bookmarkTipSide}
            targetCenterY={
              Number.isFinite(bookmarkTipCenterY)
                ? bookmarkTipCenterY
                : sheetSize.height / 2
            }
            surfaceWidth={sheetSize.width}
            actionBottom={sheetSize.height - 24}
            onDismiss={dismissBookmarkTip}
            onRenderedChange={(rendered) => {
              setBookmarkTipRendered(rendered)
              if (!rendered && !bookmarkTipOpen) {
                setBookmarkTipAyah(0)
                setBookmarkTipCenterY(Number.NaN)
              }
            }}
          />
        ) : null}
      </PlaybackPin>

      {isTop && !mushaf ? <MarkHoldOverlay /> : null}

      {/* Ink bleed lives on this sheet — not a full-viewport layer over the deck. */}
      <RootViewer />
      <TafsirPage
        fontScale={state.settings.fontScale}
        arabicDigits={state.settings.verseNumberScript === 'arabic'}
        // The reader keeps up beneath, so closing uncovers the verse just read about.
        onStep={(ayah) => {
          appStore.stepTafsir(ayah)
          readingScrolled.current = true
          void focusAyah(ayah, { animate: spread })
        }}
      />
      {repeatOpen && content ? <RepeatSheet
        chapter={content.surah.nameTransliteration}
        ayahCount={content.surah.ayahCount}
        currentAyah={state.player.nowPlaying?.surahId === content.surah.id
          ? Math.max(1, state.player.nowPlaying.ayah) : focusedAyah || state.openAyah || 1}
        mode={repeatMode} range={state.player.repeatRange} retainedChoice={retainedRepeat.current}
        liveAyah={() => {
          const np = appStore.getSnapshot().player.nowPlaying
          return np?.surahId === content.surah.id && np.ayah >= 1 ? np.ayah : null
        }}
        onDismiss={() => setRepeatOpen(false)}
        onApply={(mode, range, choice) => {
          retainedRepeat.current = choice
          setRepeatOpen(false)
          void appStore.applyRepeat(mode, range)
        }} /> : null}
    </div>
  )
}

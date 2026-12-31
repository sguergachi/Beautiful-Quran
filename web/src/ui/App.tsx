import { useCallback, useEffect, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react'
import { appStore, referencePageOpen, shallowEqual, useAppSelector } from '../store/appStore'
import { tarjiSignal } from '../playback/tarjiSignal'
import { glintEnabled } from '../render/inkWash'
import {
  BOOKMARKS_LAYER,
  COVER_LAYER,
  READER_LAYER,
  SETTINGS_LAYER,
  hasReaderOpen,
  showPinnedChapterBar,
  underlyingLayer,
  type StackLayer,
} from './paper/stack'
import { HomeScreen } from './home/HomeScreen'
import { useLinger } from './motion/useLinger'
import { GATHER_BAR_EXIT_MS } from './reader/ShareRibbon'
import { BookmarksScreen } from './bookmarks/BookmarksScreen'
import { ReaderChapterHost } from './reader/ReaderChapterHost'
import { SettingsScreen } from './settings/SettingsScreen'
import { EntranceCover } from './entrance/EntranceCover'
import { THEME_TOKENS } from './theme/tokens'
import { OrnamentsLab } from './lab/OrnamentsLab'
import { bookmarkSwipeDestination, closesBook, spreadLayers, useBookSpread } from './paper/bookSpread'
import { BookSpread } from './paper/BookSpread'
import {
  PAGE_TURN_SCHEDULE,
  playFlip,
  setSoundEffectsEnabled,
  unlockPageTurnSounds,
} from './paper/pageTurnSounds'
import { assetUrl } from '../assetUrl'
import { useSheetFocus } from './paper/sheetFocus'
import { useVerseRoute } from './useVerseRoute'
import { useBackClose } from './backStack'
import { STACK_SWIPE_AXIS_BIAS, stackDragPosition, stackDragRange, stackSwipeDestination } from './paper/stackSwipe'
import { UpdatePill } from './UpdatePill'

/** True while the URL hash routes to the Ornaments Lab (`#lab`). */
function useLabRoute(): boolean {
  const [isLab, setIsLab] = useState(() => location.hash.startsWith('#lab'))
  useEffect(() => {
    const onHash = () => setIsLab(location.hash.startsWith('#lab'))
    window.addEventListener('hashchange', onHash)
    return () => window.removeEventListener('hashchange', onHash)
  }, [])
  return isLab
}

export function resolveTheme(mode: string): keyof typeof THEME_TOKENS {
  if (mode === 'light') return 'light'
  if (mode === 'dark') return 'dark'
  if (mode === 'royal_green') return 'royal_green'
  const dark = window.matchMedia('(prefers-color-scheme: dark)').matches
  return dark ? 'dark' : 'light'
}

function retryBoot() {
  void (async () => {
    try {
      // Offline, the kept copy is all there is: only try it again.
      const online = await fetch(assetUrl('sw.js'), { cache: 'no-store' }).then((res) => res.ok, () => false)
      if (online && 'serviceWorker' in navigator) {
        const regs = await navigator.serviceWorker.getRegistrations()
        await Promise.all(regs.map((r) => r.unregister()))
      }
      if (online && window.caches) {
        // Recitation audio (incl. downloads) cannot break boot; keep it.
        const keys = (await caches.keys()).filter((k) => !k.startsWith('beautiful-quran-audio-'))
        await Promise.all(keys.map((k) => caches.delete(k)))
      }
    } catch {
      /* still reload */
    }
    location.reload()
  })()
}

export function App() {
  // Shell only — ignore karaoke word ticks so the whole paper stack does not
  // reconcile on every active-word boundary.
  const state = useAppSelector(
    (s) => ({
      ready: s.ready,
      error: s.error,
      loadLabel: s.loadLabel,
      loadProgress: s.loadProgress,
      stackLayer: s.stackLayer,
      settingsOrigin: s.settingsOrigin,
      sheet: s.sheet,
      content: s.content,
      surahs: s.surahs,
      readerOpenRevision: s.readerOpenRevision,
      readingPlace: s.readingPlace,
      bookmarks: s.bookmarks,
      settings: s.settings,
      reciting: s.player.isPlaying,
      wordSheetOpen: referencePageOpen(s),
    }),
    shallowEqual,
  )
  // Once per page load — mirrors Android rememberSaveable entranceDone.
  const [entranceDone, setEntranceDone] = useState(false)
  // Chapters is the first page: turning back from it closes the book again.
  const [coverReturns, setCoverReturns] = useState(0)
  const closeBook = useCallback(() => {
    setCoverReturns((count) => count + 1)
    setEntranceDone(false)
  }, [])
  const isLab = useLabRoute()
  useVerseRoute(state.ready, state.readingPlace, state.readerOpenRevision, () => setEntranceDone(true))
  const swipeStart = useRef<{ x: number; y: number; pointerId: number; layer: StackLayer; field: boolean; at: number; axis?: 'x' | 'y'; range?: { start: number; lo: number; hi: number } | null } | null>(null)
  const shellRef = useRef<HTMLDivElement>(null)
  const stack = state.stackLayer
  // The layer the deck last settled from, so Chapters ↔ Settings can skip
  // the reader sheet between them instead of sweeping it across the page.
  const settledStack = useRef(stack)
  const fromStack = useRef(stack)
  if (settledStack.current !== stack) {
    fromStack.current = settledStack.current
    settledStack.current = stack
  }
  const skipReader = (fromStack.current <= COVER_LAYER && stack === SETTINGS_LAYER) ||
    (fromStack.current === SETTINGS_LAYER && stack <= COVER_LAYER)
  const hasReader = hasReaderOpen(state.content, state.sheet)
  // Android Back: Settings and Bookmarks lie over the page and peel off it.
  useBackClose(entranceDone && (stack === SETTINGS_LAYER || stack === BOOKMARKS_LAYER), () => appStore.goBack())
  // The gather bar slides away over the reader's own player; the pinned one
  // would cover it, so it waits until the slide is done.
  const gatherBarOnPage = useLinger(useAppSelector((s) => s.gathering), GATHER_BAR_EXIT_MS)
  const pinnable = useAppSelector((s) =>
    showPinnedChapterBar({
      hasReader: hasReaderOpen(s.content, s.sheet),
      mushaf: s.settings.readingLayout === 'mushaf',
      gathering: s.gathering,
      stackLayer: s.stackLayer,
      coverSession: s.playbackSession,
    }),
  )
  const playbackPinned = pinnable && !gatherBarOnPage
  const spread = useBookSpread(state.settings.pagePresentation)
  // Facing leaves: Mushaf layout in a spread, once a chapter is open.
  const leaves =
    spread && state.content != null && state.settings.readingLayout === 'mushaf'
  const underlay = underlyingLayer(stack, hasReader, state.settingsOrigin)
  const pageLayers = spreadLayers(spread, stack, state.content != null, leaves, underlay)
  const returnPlace = state.readingPlace ?? (state.content
    ? { surahId: state.content.surah.id, ayah: 1 }
    : { surahId: state.settings.lastSurah, ayah: state.settings.lastAyah })
  const returnChapter = state.surahs.find(surah => surah.id === returnPlace.surahId)
  useSheetFocus(state.ready && entranceDone && !isLab, spread, leaves, stack, hasReader, state.readerOpenRevision, state.wordSheetOpen)

  useEffect(() => {
    void appStore.init()
  }, [])

  useEffect(() => {
    const apply = () => {
      const resolved = resolveTheme(state.settings.themeMode)
      if (resolved === 'light') document.documentElement.removeAttribute('data-theme')
      else document.documentElement.setAttribute('data-theme', resolved)
      tarjiSignal.setLit(glintEnabled())

      // Cover owns theme-color while the leather is up.
      if (!entranceDone) return
      const meta = document.querySelector('meta[name="theme-color"]')
      if (meta) {
        meta.setAttribute(
          'content',
          THEME_TOKENS[resolved].paper,
        )
      }
    }
    apply()
    if (state.settings.themeMode !== 'system') return
    const preference = window.matchMedia('(prefers-color-scheme: dark)')
    preference.addEventListener('change', apply)
    return () => preference.removeEventListener('change', apply)
  }, [state.settings.themeMode, entranceDone])

  useEffect(() => {
    window.addEventListener('pointerdown', unlockPageTurnSounds, true)
    window.addEventListener('keydown', unlockPageTurnSounds, true)
    return () => {
      window.removeEventListener('pointerdown', unlockPageTurnSounds, true)
      window.removeEventListener('keydown', unlockPageTurnSounds, true)
    }
  }, [])

  // The Customize switch is live: every paper flip reads this gate at play time.
  useEffect(() => {
    setSoundEffectsEnabled(state.settings.soundEffectsEnabled)
  }, [state.settings.soundEffectsEnabled])

  // A phone's sheets are paper: every turn of the stack sounds the
  // three-part flip (Android PageTurnSounds, fed the stack position). The
  // Mushaf's own leaves turn silently; on facing pages the piles sound.
  const soundedStack = useRef(stack)
  useEffect(() => {
    if (soundedStack.current === stack) return
    soundedStack.current = stack
    if (spread || !entranceDone || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    playFlip(PAGE_TURN_SCHEDULE)
  }, [stack, spread, entranceDone])

  // Escape peels one sheet back through the paper stack (cover handles its own).
  useEffect(() => {
    if (!entranceDone) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape' || e.defaultPrevented || document.querySelector('dialog[open]')) return
      appStore.goBack()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [entranceDone])

  // The Ornaments Lab is a standalone dev tool — it needs no database, so
  // it renders over everything the moment the hash routes to it.
  if (isLab) return <OrnamentsLab />

  // The cover *is* the loading screen — show the shell underneath only once
  // the book is ready so the open reveals chapters, not an empty page.
  const showStack = state.ready

  const beginBookmarkSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (!spread) {
      // A second finger is a pinch, never a page turn.
      if (!event.isPrimary) {
        swipeStart.current = null
        releaseStackDrag()
        return
      }
      // Phone: any sheet turns by a sideways stroke (Android paperStackDrag).
      // Controls that use a horizontal drag themselves claim it first.
      if (event.pointerType === 'mouse' && event.button !== 0) return
      const target = event.target as Element
      if (target.closest('input, textarea, select, [role="slider"], .mushaf-dial, .mushaf, .mushaf-host, [data-claims-swipe]')) return
      swipeStart.current = { x: event.clientX, y: event.clientY, pointerId: event.pointerId, layer: stack, field: false, at: event.timeStamp }
      return
    }
    const sheet = (event.target as Element).closest('.sheet')
    const layer = sheet?.getAttribute('data-name') === 'home' ? pageLayers.home
      : sheet?.getAttribute('data-name') === 'bookmarks' ? stack : null
    if (layer !== COVER_LAYER && layer !== BOOKMARKS_LAYER) return
    if (event.pointerType === 'mouse' && event.button !== 0) return
    // A drag inside a text field selects text; it never closes the book.
    const field = (event.target as Element).closest('input, textarea') != null
    swipeStart.current = { x: event.clientX, y: event.clientY, pointerId: event.pointerId, layer, field, at: event.timeStamp }
  }

  // Phone: the held sheets follow the finger (Android paperStackDrag), one
  // layer either way. The position is written straight to the shell so a
  // stroke never re-renders the paper stack.
  const releaseStackDrag = () => {
    const shell = shellRef.current
    if (!shell || shell.dataset.dragging !== 'true') return false
    delete shell.dataset.dragging
    shell.style.removeProperty('--stack-pos')
    // The stroke ends in a pointerup; the click that follows is not a tap.
    const swallow = (click: MouseEvent) => { click.preventDefault(); click.stopPropagation() }
    window.addEventListener('click', swallow, { capture: true, once: true })
    window.setTimeout(() => window.removeEventListener('click', swallow, { capture: true }), 0)
    return true
  }

  const holdStackSheet = (event: ReactPointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current
    if (spread || !start || start.pointerId !== event.pointerId || start.axis === 'y') return
    const dx = event.clientX - start.x
    const dy = event.clientY - start.y
    const shell = shellRef.current
    if (!shell) return
    if (start.axis == null) {
      if (Math.max(Math.abs(dx), Math.abs(dy)) < 10) return
      if (Math.abs(dx) <= Math.abs(dy) * STACK_SWIPE_AXIS_BIAS || !window.matchMedia('(max-width: 899px)').matches) {
        start.axis = 'y'
        return
      }
      start.axis = 'x'
      start.range = stackDragRange({
        layer: start.layer, hasReader, hasBookmarks: state.bookmarks.length > 0,
        settingsOrigin: state.settingsOrigin, mushafReaderOnTop: state.settings.readingLayout === 'mushaf',
      })
      if (!start.range) return
      shell.dataset.dragging = 'true'
    }
    if (!start.range) return
    shell.style.setProperty('--stack-pos', String(stackDragPosition(start.range, dx, window.innerWidth)))
  }

  const finishBookmarkSwipe = (event: ReactPointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current
    swipeStart.current = null
    if (!start || start.pointerId !== event.pointerId) return
    const dx = event.clientX - start.x
    const dy = event.clientY - start.y
    if (!spread) {
      releaseStackDrag()
      // One sheet per stroke; Chapters never closes the book on a phone.
      const to = stackSwipeDestination({
        layer: start.layer, dx, dy, ms: event.timeStamp - start.at, width: window.innerWidth,
        hasReader, hasBookmarks: state.bookmarks.length > 0,
        mushafReaderOnTop: state.settings.readingLayout === 'mushaf',
      })
      if (to === 'back') appStore.goBack()
      else if (to != null) appStore.revealLayer(to)
      return
    }
    if (Math.abs(dx) < 64 || Math.abs(dx) < Math.abs(dy) * 1.35) return
    if (!start.field && closesBook(start.layer, dx)) {
      closeBook()
      return
    }
    const destination = bookmarkSwipeDestination(start.layer, dx, state.bookmarks.length > 0)
    if (destination != null) appStore.revealLayer(destination)
  }

  return (
    <div
      ref={shellRef}
      className="app-shell"
      data-stack={stack}
      data-underlay={underlay}
      data-has-reader={hasReader}
      data-spread={spread ? 'true' : undefined}
      data-playback-pinned={playbackPinned && !spread ? 'true' : undefined}
      data-skip-reader={skipReader ? 'true' : undefined}
      data-leaves={leaves ? 'true' : undefined}
      data-booting={showStack ? undefined : 'true'}
      onPointerDown={beginBookmarkSwipe}
      onPointerMove={holdStackSheet}
      onPointerUp={finishBookmarkSwipe}
      onPointerCancel={() => { swipeStart.current = null; releaseStackDrag() }}
    >
      {showStack && (
        <>
          {/* Chapter boundaries get fresh focus/rail geometry. Carrying the
              previous chapter's dial state into the first peel frame makes
              the rail visibly jump before the initial focus settles. */}
          <ReaderChapterHost
            chapterId={state.content?.surah.id}
            stackLayer={pageLayers.reader}
            playbackPinned={playbackPinned && !spread}
          />
          {spread ? (
            <BookSpread
              titlePage={state.content == null}
              versoCovered={!leaves || stack !== READER_LAYER || state.wordSheetOpen}
              mushaf={state.settings.readingLayout === 'mushaf'}
              boundLeft={state.settings.readingMode === 'english_only'}
              leaves={leaves}
              stack={stack}
              chapterPage={state.content?.ayahs[0]?.page ?? null}
              chaptersPage={state.settings.readingLayout === 'mushaf' && underlay <= COVER_LAYER}
              returnPageInert={!entranceDone || stack > COVER_LAYER}
              returnPlace={returnChapter ? {
                chapter: returnChapter.nameTransliteration,
                arabic: returnChapter.nameArabic,
                ayah: returnPlace.ayah,
                ayahCount: returnChapter.ayahCount,
                onReturn: () => {
                  if (state.content) appStore.revealLayer(READER_LAYER)
                  else appStore.openReading(returnPlace.surahId, returnPlace.ayah)
                },
              } : null}
            />
          ) : null}
          <BookmarksScreen stackLayer={spread ? underlay : stack} />
          <HomeScreen
            stackLayer={pageLayers.home}
            playbackPinned={playbackPinned && !spread}
            onCloseBook={entranceDone && spread ? closeBook : undefined}
            closeStrip={spread}
          />
          <SettingsScreen stackLayer={stack} hasReader={hasReader} />
          <div id="playback-pin" />
        </>
      )}
      {/* Never over the cover, never during a recitation. */}
      {entranceDone && !state.reciting && <UpdatePill />}
      {!entranceDone && (
        <EntranceCover
          key={coverReturns}
          returning={coverReturns > 0}
          ready={state.ready}
          loadLabel={state.loadLabel}
          loadProgress={state.loadProgress}
          error={state.error}
          onRetry={state.error ? retryBoot : undefined}
          onFinished={() => setEntranceDone(true)}
        />
      )}
    </div>
  )
}

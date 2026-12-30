/**
 * The surface a reference page is read on: the word viewer's and the tafsir's. On a phone it is an
 * ink bleed over the reader sheet; on the desktop spread, a loose sheet slid down from the head of
 * the book onto the left page.
 */
import './rootCollapsedTitle.css'
import { useEffect, useLayoutEffect, useRef, useState, type KeyboardEventHandler, type ReactNode, type RefObject } from 'react'
import { createPortal } from 'react-dom'
import { useBookSpread, useLooseSheetSlot } from '../paper/bookSpread'
import { SHEET_LAY_SCHEDULE, playFlip } from '../paper/pageTurnSounds'
import { appStore, useAppSelector } from '../../store/appStore'

/** Exit hole duration — keep in sync with `.ink-bleed[data-closing]`. */
const BLEED_OUT_MS = 420
/** The loose sheet drawn back off the page — `root-sheet-out` in styles.css. */
const SHEET_OUT_MS = 460

/** The page of the spread the loose sheet lies on; absent for the phone's bleed. */
export type SheetPage = 'recto' | 'verso' | undefined

/** Where the page is laid. Mounted while it is open; gives its child the page of the spread it is on. */
export function ReferenceSheet({ closing, onClosed, children }: {
  closing: boolean
  onClosed: () => void
  children: (page: SheetPage) => ReactNode
}) {
  const presentation = useAppSelector((s) => s.settings.pagePresentation)
  const spread = useBookSpread(presentation)
  const slot = useLooseSheetSlot()
  const sheet = spread && slot != null

  useEffect(() => {
    if (!closing) return
    const timer = window.setTimeout(onClosed, (sheet ? SHEET_OUT_MS : BLEED_OUT_MS) + 80)
    return () => window.clearTimeout(timer)
  }, [closing, sheet, onClosed])

  // Paper on paper, once as the sheet is laid; other contents on a sheet
  // already down change its ink, not the sheet.
  useEffect(() => {
    if (!sheet) return
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    playFlip(SHEET_LAY_SCHEDULE)
  }, [sheet])

  return sheet ? createPortal(children('verso'), slot) : <>{children(undefined)}</>
}

/** The scrolling page itself, which takes the keyboard from what it covers and gives it back. */
export function ReferenceBleed({ label, bleedRef: rootRef, page, closing, onClosed, origin = { x: 0.5, y: 0.35 }, className = '', onKeyDown, children }: {
  label: string
  className?: string
  onKeyDown?: KeyboardEventHandler
  bleedRef: RefObject<HTMLDivElement | null>
  page: SheetPage
  closing: boolean
  onClosed: () => void
  /** Where the ink spreads from, as fractions of the sheet. */
  origin?: { x: number; y: number }
  children: ReactNode
}) {
  const ownsFocus = useRef(false)
  const returnFocus = useRef<Element | null>(null)
  useLayoutEffect(() => {
    const root = rootRef.current
    if (!root) return
    // Strict Mode replays layout effects; preserve the first real origin.
    returnFocus.current ??= document.activeElement
    const previous = returnFocus.current
    const { sheet: originSheet, readerOpenRevision: originRevision } =
      appStore.getSnapshot()
    // App owns desktop page/slot inertness across every stack transition.
    // The phone bleed lives inside the reader, so only its siblings are covered.
    const covered: (Element | null)[] = page
      ? []
      : Array.from(root.parentElement?.children ?? []).filter(
          // The Repeat spread opens above the bleed.
          (node) => node !== root && !(node instanceof HTMLDialogElement) && !node.classList.contains('repeat-spread'),
        )
    if (page !== 'verso')
      covered.push(document.querySelector<HTMLElement>('#playback-pin'))
    const saved = covered
      .filter((node): node is HTMLElement => node instanceof HTMLElement)
      .map((node) => [node, node.inert] as const)
    for (const [node] of saved) node.inert = true
    // A resize lays this sheet afresh under an open Repeat spread: that keeps the keyboard.
    if (!document.activeElement?.closest('.repeat-spread')) root.focus({ preventScroll: true })
    return () => {
      const restore = ownsFocus.current
      for (const [node, inert] of saved) node.inert = inert
      // Wait for App to uncover the originating page in the same commit.
      if (restore && previous instanceof HTMLElement) {
        queueMicrotask(() => {
          const current = appStore.getSnapshot()
          if (
            current.sheet === originSheet &&
            current.readerOpenRevision === originRevision &&
            document.activeElement === document.body &&
            previous.isConnected &&
            !previous.closest('[inert]')
          ) previous.focus({ preventScroll: true })
        })
      }
    }
  }, [page, rootRef])

  return (
    <div
      ref={rootRef}
      tabIndex={-1}
      role="region"
      aria-label={label}
      onFocusCapture={() => { ownsFocus.current = true }}
      onBlurCapture={event => {
        // Removal/inertness can blur to no element before layout cleanup.
        // A real move to another control relinquishes focus ownership.
        if (
          event.relatedTarget instanceof Node &&
          !event.currentTarget.contains(event.relatedTarget)
        ) ownsFocus.current = false
      }}
      className={`ink-bleed ${page ? 'root-sheet' : ''} ${className}`}
      onKeyDown={onKeyDown}
      data-page={page}
      data-closing={closing ? 'true' : undefined}
      style={{ ['--ox' as string]: `${origin.x * 100}%`, ['--oy' as string]: `${origin.y * 100}%` }}
      onAnimationEnd={(event) => {
        const out = page ? 'root-sheet-out' : 'bleed-out'
        if (event.target === event.currentTarget && closing && event.animationName === out) onClosed()
      }}
    >
      {children}
    </div>
  )
}

/** Android showTopTitle: once the opening scrolls under the bar, its short form stands in the bar. */
export function useCollapsedTitle(rootRef: RefObject<HTMLElement | null>, openingRef: RefObject<HTMLElement | null>) {
  const [showTopTitle, setShowTopTitle] = useState(false)
  useEffect(() => {
    const root = rootRef.current
    const opening = openingRef.current
    if (!root || !opening || typeof IntersectionObserver === 'undefined') return
    const chrome = root.querySelector<HTMLElement>('.ink-bleed-chrome')
    const io = new IntersectionObserver(
      ([entry]) => {
        const above = entry.boundingClientRect.bottom <= (entry.rootBounds?.top ?? 0) + 1
        setShowTopTitle(!entry.isIntersecting && above)
      },
      { root, rootMargin: `-${chrome?.offsetHeight ?? 60}px 0px 0px 0px`, threshold: 0 },
    )
    io.observe(opening)
    return () => io.disconnect()
  }, [rootRef, openingRef])
  const scrollToTop = () => {
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    rootRef.current?.scrollTo({ top: 0, behavior: reduce ? 'auto' : 'smooth' })
  }
  return { showTopTitle, scrollToTop }
}

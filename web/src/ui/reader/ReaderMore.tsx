/**
 * The reader's More mark and panel — Android `ReaderHeaderPanel` (#996):
 * Pin chapter, Share verses (Scroll only), hairline, then Customize and
 * Playback, which open in place, and All settings. Paper the width of the page
 * that slides out from behind its bar; while it is up the dots are Close.
 * It folds when the chrome is taken (search, gather, the voice), on a tap
 * outside (which does nothing else), on Back, or on Escape.
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { appStore, useAppSelector } from '../../store/appStore'
import { brushCircleParams } from '../kit/brushMark'
import { SHIPPED_CHECK_PARAMS } from '../kit/brushCheck'
import { ForwardChevron } from '../kit/DisclosureChevron'
import { BackChevron } from '../kit/BackChevron'
import { useBackClose } from '../backStack'
import { IconClose, IconMoreVert, IconPin, IconPlay, IconShare, IconTune } from '../icons/PlaybackIcons'
import { openSettingsPage } from '../settings/openSettingsPage'
import { CustomizeScreen } from '../settings/CustomizeScreen'
import { PlaybackScreen } from '../settings/PlaybackScreen'
import { useLinger } from '../motion/useLinger'
import '../settings/settings.css'
import { swallowTap } from './swallowTap'

type Page = 'more' | 'customize' | 'playback'
const TITLE: Record<Page, string> = { more: 'More', customize: 'Customize', playback: 'Playback' }
/** The slide back behind the bar, as readerChrome.css draws it. */
const FOLD_MS = 280

export function ReaderMore({
  surahId,
  showShare,
  anchor,
  disabled,
  forceClosed,
  buttonClassName,
  className,
  receded,
}: {
  surahId: number
  /** Share verses starts gather; the Mushaf cannot gather (Android). */
  showShare: boolean
  anchor: 'below' | 'above'
  disabled?: boolean
  /** Search, gather or the voice has taken the chrome: fold. */
  forceClosed?: boolean
  buttonClassName?: string
  className?: string
  /** Faded and untouchable while reciting, as the Mushaf's ends are. */
  receded?: boolean
}) {
  const [open, setOpen] = useState(false)
  const [page, setPage] = useState<Page>('more')
  const ref = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const settings = useAppSelector((s) => s.settings)
  const pinned = settings.pinnedSurahIds.includes(surahId)
  const rendered = useLinger(open, FOLD_MS)
  const close = useCallback(() => setOpen(false), [])
  useBackClose(open, close)

  useEffect(() => {
    if (forceClosed) setOpen(false)
  }, [forceClosed])

  useEffect(() => {
    if (!open) return
    const onDown = (event: PointerEvent) => {
      const target = event.target as Element
      // A choice's own list may be drawn outside the panel.
      if (ref.current?.contains(target)) return
      setOpen(false)
      swallowTap(event)
    }
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        event.stopPropagation()
        setOpen(false)
        triggerRef.current?.focus()
        return
      }
      if (
        event.key !== 'ArrowDown' &&
        event.key !== 'ArrowUp' &&
        event.key !== 'Home' &&
        event.key !== 'End'
      ) {
        return
      }
      const items = [...(ref.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? [])]
      if (items.length === 0) return
      event.preventDefault()
      event.stopPropagation()
      const current = items.indexOf(document.activeElement as HTMLButtonElement)
      let next = 0
      if (event.key === 'ArrowDown') next = current < 0 ? 0 : (current + 1) % items.length
      else if (event.key === 'ArrowUp') next = current < 0 ? items.length - 1 : (current - 1 + items.length) % items.length
      else if (event.key === 'End') next = items.length - 1
      items[next]?.focus()
    }
    window.addEventListener('pointerdown', onDown, true)
    window.addEventListener('keydown', onKey, true)
    return () => {
      window.removeEventListener('pointerdown', onDown, true)
      window.removeEventListener('keydown', onKey, true)
    }
  }, [open])

  const row = (label: string, icon: React.ReactNode, act: () => void, opens = false) => (
    <button type="button" role="menuitem" className="reader-more-row" onClick={act}>
      {icon}
      <span>{label}</span>
      {opens ? <ForwardChevron className="reader-more-opens" /> : null}
    </button>
  )
  const leave = (act: () => void) => () => {
    setOpen(false)
    act()
  }

  return (
    <div className={['reader-more', className].filter(Boolean).join(' ')} data-anchor={anchor} data-receded={receded || undefined} ref={ref}>
      <button
        ref={triggerRef}
        type="button"
        className={buttonClassName ?? 'settings-button icon-btn'}
        aria-label={open ? 'Close' : 'More'}
        aria-haspopup="menu"
        aria-expanded={open}
        disabled={disabled || receded}
        onClick={() => {
          setPage('more')
          setOpen((value) => !value)
        }}
      >
        {open ? <IconClose /> : <IconMoreVert />}
      </button>
      {rendered ? (
        <div className="reader-more-window">
          <div className="reader-more-panel" data-open={open} data-page={page} inert={!open}>
            {page === 'more' ? (
              <p className="reader-more-title">{TITLE.more}</p>
            ) : (
              <button type="button" className="reader-more-title" aria-label={`Back from ${TITLE[page]}`} onClick={() => setPage('more')}>
                <BackChevron />
                {TITLE[page]}
              </button>
            )}
            <div className="reader-more-page" key={page}>
              {page === 'more' ? (
                <div role="menu" aria-label="More">
                  {row(pinned ? 'Unpin chapter' : 'Pin chapter', <IconPin />, leave(() => appStore.togglePinnedSurah(surahId)))}
                  {showShare ? row('Share verses', <IconShare />, leave(() => appStore.beginGather())) : null}
                  <div className="reader-more-rule" aria-hidden="true" />
                  {row('Customize', <span className="reader-more-aa" aria-hidden="true">Aa</span>, () => setPage('customize'), true)}
                  {row('Playback', <IconPlay />, () => setPage('playback'), true)}
                  {row('All settings', <IconTune />, leave(() => openSettingsPage('main')), true)}
                </div>
              ) : page === 'customize' ? (
                <CustomizeScreen
                  compact
                  settings={settings}
                  brushParams={brushCircleParams(settings.brushCircleStyle)}
                  paintToken={0}
                  checkParams={SHIPPED_CHECK_PARAMS}
                  checkPaintToken={0}
                  onLayout={(change) => {
                    setOpen(false)
                    window.setTimeout(change, FOLD_MS)
                  }}
                />
              ) : (
                <PlaybackScreen
                  compact
                  settings={settings}
                  brushParams={brushCircleParams(settings.brushCircleStyle)}
                  paintToken={0}
                />
              )}
            </div>
          </div>
        </div>
      ) : null}
    </div>
  )
}

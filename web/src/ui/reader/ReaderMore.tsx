/**
 * The reader's More mark and panel — Android `ReaderHeaderPanel` (#996):
 * Pin chapter, Share verses (Scroll only), hairline, Customize, Playback,
 * All settings. One line per row, an icon on every row. The Scroll header
 * drops it below; the Mushaf transport raises the same panel from itself.
 * It folds when the chrome is taken (search, gather, the voice), on an
 * outside tap, or on Escape.
 */
import { useEffect, useRef, useState } from 'react'
import { appStore, useAppSelector } from '../../store/appStore'
import { IconMoreVert, IconPin, IconPlay, IconShare, IconTune } from '../icons/PlaybackIcons'
import { openSettingsPage } from '../settings/openSettingsPage'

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
  const ref = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const pinned = useAppSelector((s) => s.settings.pinnedSurahIds.includes(surahId))

  useEffect(() => {
    if (forceClosed) setOpen(false)
  }, [forceClosed])

  useEffect(() => {
    if (!open) return
    const onDown = (event: PointerEvent) => {
      if (!ref.current?.contains(event.target as Node)) setOpen(false)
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

  return (
    <div className={['reader-more', className].filter(Boolean).join(' ')} data-anchor={anchor} data-receded={receded || undefined} ref={ref}>
      <button
        ref={triggerRef}
        type="button"
        className={buttonClassName ?? 'settings-button icon-btn'}
        aria-label="More"
        aria-haspopup="menu"
        aria-expanded={open}
        disabled={disabled || receded}
        onClick={() => setOpen((value) => !value)}
      >
        <IconMoreVert />
      </button>
      {open ? (
        <div className="reader-more-panel" role="menu" aria-label="More">
          <button
            type="button"
            role="menuitem"
            className="reader-more-row"
            onClick={() => {
              appStore.togglePinnedSurah(surahId)
              setOpen(false)
            }}
          >
            <IconPin />
            <span>{pinned ? 'Unpin chapter' : 'Pin chapter'}</span>
          </button>
          {showShare ? (
            <button
              type="button"
              role="menuitem"
              className="reader-more-row"
              onClick={() => {
                setOpen(false)
                appStore.beginGather()
              }}
            >
              <IconShare />
              <span>Share verses</span>
            </button>
          ) : null}
          <div className="reader-more-rule" aria-hidden="true" />
          <button
            type="button"
            role="menuitem"
            className="reader-more-row"
            onClick={() => {
              setOpen(false)
              openSettingsPage('customize')
            }}
          >
            <span className="reader-more-aa" aria-hidden="true">Aa</span>
            <span>Customize</span>
          </button>
          <button
            type="button"
            role="menuitem"
            className="reader-more-row"
            onClick={() => {
              setOpen(false)
              openSettingsPage('playback')
            }}
          >
            <IconPlay />
            <span>Playback</span>
          </button>
          <button
            type="button"
            role="menuitem"
            className="reader-more-row"
            onClick={() => {
              setOpen(false)
              openSettingsPage('main')
            }}
          >
            <IconTune />
            <span>All settings</span>
          </button>
        </div>
      ) : null}
    </div>
  )
}

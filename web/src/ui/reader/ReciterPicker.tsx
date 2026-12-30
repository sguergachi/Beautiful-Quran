import { memo, useEffect, useRef, useState, type RefObject } from 'react'
import { exceedsWordHoldSlop } from '../../render/useWordInteraction'
import { appStore, shallowEqual, useAppSelector } from '../../store/appStore'
import { ForwardChevron } from '../kit/DisclosureChevron'
import { PaperChoiceList } from '../kit/PaperChoiceList'
import { paperSelectHaptic } from '../kit/paperHaptics'
import { reciterVoiceLine } from '../../data/models'
import { openReciters } from '../settings/openReciters'
import { PICKER_SETTLE_MS, PULL_CLOSE_PX, pullCloses, pullStep, reciterQuickPicks } from './reciterQuickPicks'
import './reciterPicker.css'

const PANEL_ID = 'reciter-panel'

/**
 * The bar's reciter name (Android `ReciterToggleRow`): it raises the
 * favourites, and while they are up it reads Close over an arrow turned down.
 * The button keeps the name's width; a window over the two labels closes to
 * the shorter one and the arrow rides its edge, so nothing re-centres.
 */
export function ReciterButton({ name, open, receded, buttonRef, onToggle }: {
  name: string
  open: boolean
  receded: boolean
  buttonRef: RefObject<HTMLButtonElement | null>
  onToggle: () => void
}) {
  return (
    <button
      ref={buttonRef}
      type="button"
      className="reciter-btn reciter-toggle"
      // An open picker's Close never recedes with the chrome.
      data-receded={receded && !open}
      aria-expanded={open}
      aria-controls={PANEL_ID}
      aria-label={open ? 'Close' : `Reciter ${name}. Choose reciter`}
      onClick={(event) => {
        const [label, close] = event.currentTarget.querySelectorAll<HTMLElement>('.reciter-labels > span')
        const tuck = Math.max(0, (label!.offsetWidth - close!.offsetWidth) / 2)
        event.currentTarget.style.setProperty('--tuck', `${tuck}px`)
        onToggle()
      }}
    >
      <span className="reciter-labels">
        <span className="reciter-label">{name}</span>
        <span className="reciter-close">Close</span>
      </span>
    </button>
  )
}

/**
 * The favourite voices, raised over the page from behind the player bar
 * (Android `ReciterPickerRise`): solid paper that slides, never fades, at
 * most half the screen with its bar. See docs/DESIGN.md (player bar).
 */
export const ReciterPanel = memo(function ReciterPanel({ open, buttonRef, onClose }: {
  open: boolean
  buttonRef: RefObject<HTMLButtonElement | null>
  /** Must be stable: the panel listens to the page while it is up. */
  onClose: () => void
}) {
  const { reciters, favorites, selectedId } = useAppSelector((s) => ({
    reciters: s.reciters, favorites: s.settings.favoriteReciterIds, selectedId: s.settings.reciterId,
  }), shallowEqual)
  // The rows as the picker opened: a choice that drops the playing,
  // non-favourite voice must not pull its row out from under the finger.
  const [shown, setShown] = useState({ open, rows: reciters })
  if (shown.open !== open) {
    setShown({ open, rows: open ? reciterQuickPicks(reciters, favorites, selectedId) : shown.rows })
  }
  const panelRef = useRef<HTMLDivElement>(null)
  const listRef = useRef<HTMLDivElement>(null)
  const settle = useRef(0)

  useEffect(() => {
    const panel = panelRef.current
    const list = listRef.current
    if (!open || !panel || !list) return
    panel.style.removeProperty('--pull')
    delete panel.dataset.pulled
    const chosen = panel.querySelector<HTMLElement>('[role="radio"][aria-checked="true"]')
    const row = chosen?.closest<HTMLElement>('.paper-choice-row')
    list.scrollTop = row ? row.offsetTop + row.offsetHeight * 2 - list.clientHeight : 0
    chosen?.focus({ preventScroll: true })
    const release = pullToClose(panel, list, onClose)
    const outside = (event: Event) => !(event.target instanceof Element && event.target.closest('.player-bar'))
    const onDown = (event: PointerEvent) => {
      if (!outside(event)) return
      onClose()
      swallowTap(event)
    }
    const onWheel = (event: Event) => { if (outside(event)) onClose() }
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      event.preventDefault()
      event.stopPropagation()
      onClose()
    }
    window.addEventListener('pointerdown', onDown, true)
    window.addEventListener('wheel', onWheel, { capture: true, passive: true })
    window.addEventListener('keydown', onKey, true)
    return () => {
      window.clearTimeout(settle.current)
      release()
      window.removeEventListener('pointerdown', onDown, true)
      window.removeEventListener('wheel', onWheel, true)
      window.removeEventListener('keydown', onKey, true)
      if (panel.contains(document.activeElement)) buttonRef.current?.focus({ preventScroll: true })
    }
  }, [open, onClose, buttonRef])

  return (
    <div className="reciter-rise">
      <div
        ref={panelRef}
        id={PANEL_ID}
        className="reciter-panel"
        role="group"
        aria-label="Favourite reciters"
        data-open={open || undefined}
        data-claims-swipe
        onClick={(event) => {
          // A tap on a voice folds the panel once its nuqta has moved. Arrow
          // keys walk the voices (no pointer, detail 0), so they leave it up.
          if (event.detail === 0 || !(event.target as Element).closest('.paper-choice-select')) return
          window.clearTimeout(settle.current)
          settle.current = window.setTimeout(onClose, PICKER_SETTLE_MS)
        }}
      >
        <h2 className="reciter-panel-title">Reciter</h2>
        <div ref={listRef} className="reciter-panel-list reciter-choices">
          <PaperChoiceList
            aria-label="Reciter"
            value={String(selectedId)}
            options={shown.rows.map((reciter) => ({
              value: String(reciter.id),
              label: reciter.name,
              description: reciterVoiceLine(reciter),
            }))}
            onChange={(id) => appStore.selectReciter(Number(id))}
          />
          <button
            type="button"
            className="reciter-panel-all"
            onClick={() => {
              onClose()
              openReciters()
            }}
          >
            Show all {reciters.length} reciters
            <ForwardChevron />
          </button>
        </div>
      </div>
    </div>
  )
})

/** Dragged down from the list's top, the panel follows on a rubber band:
 * past the line or flicked it closes, less springs back (Android `ReciterPickerPull`). */
function pullToClose(panel: HTMLElement, list: HTMLElement, onClose: () => void): () => void {
  let pull = 0
  let velocity = 0
  let last = { y: 0, at: 0 }
  const onStart = (event: TouchEvent) => {
    velocity = 0
    last = { y: event.touches[0]!.clientY, at: event.timeStamp }
  }
  const onMove = (event: TouchEvent) => {
    const y = event.touches[0]!.clientY
    const delta = y - last.y
    velocity = (delta * 1000) / Math.max(1, event.timeStamp - last.at)
    last = { y, at: event.timeStamp }
    if (!event.cancelable || (pull === 0 && (delta <= 0 || list.scrollTop > 0))) return
    event.preventDefault()
    const next = pullStep(pull, delta)
    // One tick the moment the pull would close it, so the release is a choice.
    if (pull < PULL_CLOSE_PX && next >= PULL_CLOSE_PX) paperSelectHaptic()
    pull = next
    panel.dataset.pulled = 'held'
    panel.style.setProperty('--pull', `${pull}px`)
  }
  const onEnd = () => {
    if (pull === 0) return
    const closes = pullCloses(pull, velocity)
    pull = 0
    panel.dataset.pulled = 'released'
    if (closes) onClose()
    else panel.style.setProperty('--pull', '0px')
  }
  panel.addEventListener('touchstart', onStart, { passive: true })
  panel.addEventListener('touchmove', onMove, { passive: false })
  panel.addEventListener('touchend', onEnd)
  panel.addEventListener('touchcancel', onEnd)
  return () => {
    panel.removeEventListener('touchstart', onStart)
    panel.removeEventListener('touchmove', onMove)
    panel.removeEventListener('touchend', onEnd)
    panel.removeEventListener('touchcancel', onEnd)
  }
}

/** The touch that folded the picker still drags the page, but as a tap or a
 * hold it does nothing more: a word under it neither plays nor opens. */
function swallowTap(down: PointerEvent) {
  const target = down.target as Element
  const done = new AbortController()
  const options = { capture: true, signal: done.signal }
  const letGo = () => target.dispatchEvent(
    new PointerEvent('pointercancel', { bubbles: true, pointerId: down.pointerId }),
  )
  const hold = window.setTimeout(letGo, 300)
  const dragged = () => {
    window.clearTimeout(hold)
    done.abort()
  }
  window.addEventListener('pointermove', (event) => {
    if (exceedsWordHoldSlop({ x: down.clientX, y: down.clientY }, { x: event.clientX, y: event.clientY })) dragged()
  }, options)
  window.addEventListener('pointercancel', (event) => { if (event.isTrusted) dragged() }, options)
  window.addEventListener('pointerup', (event) => {
    window.clearTimeout(hold)
    event.stopPropagation()
    letGo()
  }, options)
  window.addEventListener('click', (event) => {
    if (event.detail > 0) {
      event.preventDefault()
      event.stopPropagation()
    }
    done.abort()
  }, options)
  // No click came (the row moved): the next touch is its own.
  window.setTimeout(() => window.addEventListener('pointerdown', dragged, options), 0)
}

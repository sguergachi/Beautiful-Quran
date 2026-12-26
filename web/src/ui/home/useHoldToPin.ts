import { useEffect, useRef, useState, type KeyboardEvent, type MouseEvent, type PointerEvent } from 'react'
import { exceedsWordHoldSlop } from '../../render/useWordInteraction'
import { HOLD_FILL_MS, HOLD_START_MS, HOLD_TAP_MAX_MS, holdOutcome } from './pinnedChapters'
import { holdHaptic } from './holdHaptics'

/**
 * Hold-to-pin for whatever names a chapter: its row, the Continue pill
 * (Android `holdToPin`). Held, a `.pin-fill` under `[data-holding]` soaks
 * evenly until full, and full is the confirmation. Lifting early or moving
 * drains it and changes nothing. Keyboard and right click cannot hold, so the
 * context-menu key, Shift+F10, Shift+Enter or a right click toggle the pin
 * outright. A plain click is [onTap]. Not [holdable], it is only that click.
 */
export function useHoldToPin({ pinned, holdable = true, onTap, onToggle }: {
  /** Pinned already: the hold unpins. */
  pinned: boolean
  holdable?: boolean
  onTap: () => void
  onToggle: () => void
}) {
  const [holding, setHolding] = useState(false)
  const fullTimer = useRef<number | null>(null)
  const tickTimer = useRef<number | null>(null)
  const start = useRef<{ x: number; y: number; at: number } | null>(null)
  // A press that was a hold (full, let go early, or dragged off) is not a
  // click. Stamped, so a click that never comes cannot swallow a later one.
  const swallowClickAt = useRef(Number.NEGATIVE_INFINITY)
  // Full, but the finger is still down: its release, however late, is no click.
  const confirmed = useRef(false)
  const swallowNextClick = () => {
    swallowClickAt.current = performance.now()
  }

  const endHold = () => {
    if (fullTimer.current != null) window.clearTimeout(fullTimer.current)
    if (tickTimer.current != null) window.clearTimeout(tickTimer.current)
    fullTimer.current = null
    tickTimer.current = null
    start.current = null
    setHolding(false)
  }
  useEffect(() => () => {
    if (fullTimer.current != null) window.clearTimeout(fullTimer.current)
    if (tickTimer.current != null) window.clearTimeout(tickTimer.current)
  }, [])

  const onPointerDown = (event: PointerEvent) => {
    // One hold at a time: a second finger never starts a second timer.
    endHold()
    confirmed.current = false
    if (!holdable || !event.isPrimary) return
    // A secondary button, or a Mac's Ctrl+click, is the context menu.
    if (event.pointerType === 'mouse' && (event.button !== 0 || event.ctrlKey)) return
    start.current = { x: event.clientX, y: event.clientY, at: event.timeStamp }
    setHolding(true)
    // The hold has taken: a soft tick as the fill begins (Android CLOCK_TICK).
    tickTimer.current = window.setTimeout(() => {
      tickTimer.current = null
      holdHaptic('engaged')
    }, HOLD_START_MS)
    fullTimer.current = window.setTimeout(() => {
      fullTimer.current = null
      confirmed.current = true
      swallowNextClick()
      start.current = null
      setHolding(false)
      // Full is the confirmation: a firm tick (Android CONFIRM).
      holdHaptic('confirmed')
      onToggle()
    }, HOLD_START_MS + HOLD_FILL_MS)
  }

  /** A hold that drains is not a click: past the tap's time, swallow it. */
  const drain = (event: PointerEvent) => {
    if (confirmed.current
      || (start.current != null && holdOutcome(event.timeStamp - start.current.at) === 'cancel')) {
      swallowNextClick()
    }
    confirmed.current = false
    endHold()
  }

  const onPointerMove = (event: PointerEvent) => {
    if (start.current == null) return
    if (exceedsWordHoldSlop(start.current, { x: event.clientX, y: event.clientY })) {
      // Dragged off the hold: nothing happens, not even the open.
      swallowNextClick()
      endHold()
    }
  }

  const onContextMenu = (event: MouseEvent) => {
    event.preventDefault()
    // Touch and pen raise this for their own long-press, sometimes after the
    // hold has already pinned and the row has moved; the hold owns those.
    const pointerType = (event.nativeEvent as globalThis.PointerEvent).pointerType
    if (pointerType === 'touch' || pointerType === 'pen' || start.current != null) return
    if (holdable) onToggle()
  }

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key !== 'Enter' || !event.shiftKey) return
    // Prevent repeats too, or a held Shift+Enter re-activates and opens.
    event.preventDefault()
    if (event.repeat || !holdable) return
    onToggle()
  }

  const onClick = () => {
    if (performance.now() - swallowClickAt.current < HOLD_TAP_MAX_MS * 3) {
      swallowClickAt.current = Number.NEGATIVE_INFINITY
      return
    }
    onTap()
  }

  return {
    holding,
    /** Spread on the button that is held. */
    holdProps: {
      'aria-keyshortcuts': holdable ? 'Shift+Enter' : undefined,
      'aria-description': holdable
        ? (pinned ? 'Hold, or Shift+Enter, to unpin' : 'Hold, or Shift+Enter, to pin') : undefined,
      onPointerDown,
      onPointerMove,
      onPointerUp: drain,
      onPointerCancel: drain,
      onPointerLeave: drain,
      onContextMenu,
      onKeyDown,
      onClick,
    },
  }
}

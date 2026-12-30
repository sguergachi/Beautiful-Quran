/**
 * The system Back button on a phone closes what was raised last — a panel, the
 * word viewer, search, a sheet of the stack — as Android's Back does, instead
 * of leaving the page. Each raised thing holds one history entry of its own.
 */
import { useEffect, useRef } from 'react'

type Entry = { id: number; close: () => void }

let open: Entry[] = []
let lastId = 0
/** `history.back()` calls of our own that have not yet come back as popstate. */
let unwinding = 0
let consumed = false

const markerOf = (state: unknown): number =>
  typeof state === 'object' && state != null && 'overlay' in state ? Number(state.overlay) : 0

/** True once for a popstate that only closed something: the route must not move. */
export function takeOverlayPop(): boolean {
  const was = consumed
  consumed = false
  return was
}

function onPop(event: PopStateEvent) {
  // A newly followed `#surah:ayah` sends popstate too, with no state: not Back.
  if (event.state == null) return
  const at = markerOf(event.state)
  if (unwinding > 0) {
    unwinding--
    consumed = true
  } else {
    const above = open.filter((entry) => entry.id > at)
    if (above.length > 0) {
      consumed = true
      open = open.filter((entry) => entry.id <= at)
      for (const entry of above.reverse()) entry.close()
    }
  }
  // An entry left behind by something closed while another stood over it
  // would take the next Back for nothing: step over it now.
  if (at > 0 && !open.some((entry) => entry.id === at)) {
    consumed = true
    unwinding++
    history.back()
  }
}

// Registered at load, so it hears a popstate before the route does.
if (typeof window !== 'undefined') window.addEventListener('popstate', onPop)

export function useBackClose(raised: boolean, close: () => void) {
  const latest = useRef(close)
  latest.current = close
  useEffect(() => {
    if (!raised) return
    const entry = { id: ++lastId, close: () => latest.current() }
    open.push(entry)
    history.pushState({ visited: true, overlay: entry.id }, '')
    return () => {
      // Closed by Back: the entry is already gone.
      if (!open.includes(entry)) return
      open = open.filter((other) => other !== entry)
      // Later, so a navigation made by the same tap has already been written.
      window.setTimeout(() => {
        if (markerOf(history.state) !== entry.id) return
        unwinding++
        history.back()
      }, 0)
    }
  }, [raised])
}

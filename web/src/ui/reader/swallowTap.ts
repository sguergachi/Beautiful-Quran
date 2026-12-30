import { exceedsWordHoldSlop } from '../../render/useWordInteraction'

/** The touch that folded a raised panel still drags the page, but as a tap or a
 * hold it does nothing more: a word under it neither plays nor opens. */
export function swallowTap(down: PointerEvent) {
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

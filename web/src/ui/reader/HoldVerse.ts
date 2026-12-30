import { Component } from 'react'

const HOLD_MS = 500

/**
 * Keeps the verse being read where it stands while commentary opens or closes in the verses
 * around it (Android `holdFocusedAyah`): pushed off its line, Play would start from another.
 * A class for `getSnapshotBeforeUpdate`, the one place its old position can still be read.
 */
export class HoldVerse extends Component<{
  verse: () => HTMLElement | null
  /** The chapter: another one is a new page, with nothing to hold. */
  page: number | undefined
  /** The commentary; a new value is a change of it. */
  commentary: unknown
  /** Recitation clears the commentary, and then follows the voice by itself. */
  reciting: boolean
  enabled: boolean
}> {
  private frame = 0

  getSnapshotBeforeUpdate(before: HoldVerse['props']): (() => void) | null {
    const { page, commentary, reciting, enabled, verse } = this.props
    if (page !== before.page || !enabled || !before.enabled || reciting) return null
    if (commentary === before.commentary && !before.reciting) return null
    const element = verse()
    const scroll = element?.closest<HTMLElement>('.scroll')
    return element && scroll ? holdInPlace(element, scroll, (frame) => { this.frame = frame }) : null
  }

  componentDidUpdate(_props: unknown, _state: unknown, hold: (() => void) | null) {
    if (!hold) return
    cancelAnimationFrame(this.frame)
    hold()
  }

  componentWillUnmount() {
    cancelAnimationFrame(this.frame)
  }

  render() {
    return null
  }
}

function holdInPlace(verse: HTMLElement, scroll: HTMLElement, scheduled: (frame: number) => void) {
  const top = () => verse.getBoundingClientRect().top - scroll.getBoundingClientRect().top
  const held = top()
  let scrolled = scroll.scrollTop
  return () => {
    const until = performance.now() + HOLD_MS
    // The browser's own anchoring holds the first verse in sight, not this one.
    scroll.style.overflowAnchor = 'none'
    const step = () => {
      // Anyone else's scroll, a hand's or a glide's, ends the hold.
      if (!verse.isConnected || Math.abs(scroll.scrollTop - scrolled) > 1 || performance.now() > until) {
        scroll.style.overflowAnchor = ''
        return
      }
      const moved = top() - held
      if (Math.abs(moved) >= 0.5) scroll.scrollTop += moved
      scrolled = scroll.scrollTop
      scheduled(requestAnimationFrame(step))
    }
    step()
  }
}

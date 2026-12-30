/** The unfolded passages on the page and how to fold each, for the pill that floats over them. */
type Open = ReadonlyMap<HTMLElement, () => void>

let open: Open = new Map()
const listeners = new Set<() => void>()

function set(next: Open) {
  open = next
  for (const listener of listeners) listener()
}

export const openTafsirs = {
  get: (): Open => open,
  subscribe(listener: () => void) {
    listeners.add(listener)
    return () => { listeners.delete(listener) }
  },
  /** Returns how to take it away again. */
  add(passage: HTMLElement, fold: () => void) {
    set(new Map(open).set(passage, fold))
    return () => {
      const next = new Map(open)
      next.delete(passage)
      set(next)
    }
  },
}

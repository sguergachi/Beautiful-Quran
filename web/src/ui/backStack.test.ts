import { afterEach, describe, expect, it, vi } from 'vitest'

/** A browser history of overlay markers; `back` answers with a popstate, later. */
function browser() {
  const states: unknown[] = [{ visited: true }]
  let at = 0
  let pop: (event: { state: unknown }) => void = () => {}
  const queue: number[] = []
  vi.stubGlobal('window', {
    addEventListener: (_: string, fn: typeof pop) => { pop = fn },
    setTimeout: (fn: () => void) => fn(),
  })
  vi.stubGlobal('history', {
    get state() { return states[at] },
    pushState(state: unknown) { states.splice(++at, states.length, state) },
    back() { queue.push(1) },
  })
  const settle = () => {
    while (queue.length) { queue.pop(); pop({ state: states[--at] }) }
  }
  return { userBack: () => { history.back(); settle() }, settle, depth: () => at }
}

// The hook's effect, run by hand: raising returns how to close it from the page.
vi.mock('react', () => ({
  useRef: <T,>(value: T) => ({ current: value }),
  useEffect: (effect: () => (() => void) | void) => { lower = effect() as () => void },
}))
let lower: () => void

describe('system Back over raised things', () => {
  afterEach(() => { vi.unstubAllGlobals(); vi.resetModules() })

  it('takes one press for one thing when a panel gave way to another', async () => {
    const page = browser()
    const { useBackClose } = await import('./backStack')
    const closed: string[] = []
    useBackClose(true, () => closed.push('more'))
    const lowerMore = lower
    // More closes and Settings rises in the same commit: More's entry is buried.
    useBackClose(true, () => closed.push('settings'))
    lowerMore()
    page.settle()
    expect(page.depth()).toBe(2)

    page.userBack()
    expect(closed).toEqual(['settings'])
    expect(page.depth()).toBe(0)
  })
})

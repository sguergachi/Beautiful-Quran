import { expect, it } from 'vitest'
import { ReaderFocusController } from '../ReaderFocusController'

/** Verses stacked in a scroll, as far as the controller looks at them. */
function page(heights: number[]) {
  const scroll = {
    scrollTop: 0,
    clientHeight: 800,
    get scrollHeight() { return heights.reduce((sum, height) => sum + height, 0) },
    getBoundingClientRect: () => ({ top: 0 }),
    querySelector: () => null,
    querySelectorAll: () => blocks,
  }
  const blocks = heights.map((_, i) => ({
    id: `ayah-${i + 1}`,
    dataset: { ayah: `${i + 1}` },
    isConnected: true,
    classList: { contains: () => false },
    getAttribute: () => `${i + 1}`,
    getBoundingClientRect: () => ({
      top: heights.slice(0, i).reduce((sum, height) => sum + height, 0) - scroll.scrollTop,
      height: heights[i],
    }),
  }))
  return scroll
}

it('finds the verse being read after tafsir folds away in the verses above it', () => {
  const heights = Array.from({ length: 20 }, () => 400)
  const scroll = page(heights)
  const focus = new ReaderFocusController()
  focus.bind(scroll as unknown as HTMLElement, heights.length)
  scroll.scrollTop = 9 * 400
  const reading = focus.focusedAyah()

  heights.fill(300)
  scroll.scrollTop = 9 * 300
  expect(focus.focusedAyah()).toBe(reading)
})

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { WordMotionRegistry } from '../WordMotionContext'
import { applyPaperCover, cachedPaperCoverMask } from '../inkWash'
import { heldLetterProgress, HELD_LETTER_FEATHER } from '../../ui/reader/InkEngine'
import { inkWashAlpha } from '../../ui/theme/Fade'
import { mediaMeetingProgress, type MediaWashWindow } from '../../playback/highlightTimeline'
import { washClock } from '../../shared/HighlightWash'
import type { HighlightFrame } from '../../shared/HighlightSync'

/** As-Sawaigh holds 19:6's yāʾ for the last second of 19:5's file. */
describe('a next verse’s first letter, held at the end of this one', () => {
  let frames: FrameRequestCallback[] = []
  beforeEach(() => {
    frames = []
    vi.stubGlobal('requestAnimationFrame', (f: FrameRequestCallback) => frames.push(f))
    vi.stubGlobal('cancelAnimationFrame', (id: number) => { frames[id - 1] = () => {} })
  })
  afterEach(() => vi.unstubAllGlobals())
  const next = () => frames.at(-1)!(0)

  it('is inked on its own clock, stands, and is taken back only if the voice leaves', () => {
    const registry = new WordMotionRegistry()
    const painted: number[][] = []
    registry.targets.set('19:6:1', { paint: (...p) => painted.push(p) })
    let at: number | null = 0
    registry.meet('19:6:1', () => at, { wash: 0.23, letter: 0.33, opening: 0.1 }, 1.8)
    expect(painted).toEqual([])
    at = 0.5
    next()
    expect(painted.at(-1)).toEqual([0.115, 1.8, 0.115, 0.165])
    at = 1
    next()
    const count = frames.length
    expect(painted.at(-1)).toEqual([0.23, 1.8, 0.23, 0.33])
    expect([registry.prefixes.get('19:6:1'), registry.held.get('19:6:1')]).toEqual([0.23, 0.33])
    expect(frames.length).toBe(count)

    registry.meet('19:6:1', () => at, { wash: 0.23, letter: 0.33, opening: 0.1 }, 1.8)
    at = null
    registry.meet('19:7:1', () => at, { wash: 0.23, letter: 0.33, opening: 0.1 }, 1.8)
    expect(registry.held.has('19:7:1')).toBe(false)
  })

  it('a seek takes the letter back', () => {
    const registry = new WordMotionRegistry()
    const painted: number[][] = []
    registry.targets.set('19:6:1', { paint: (...p) => painted.push(p) })
    registry.enter(1)
    registry.meet('19:6:1', () => 0.5, { wash: 0.23, letter: 0.33, opening: 0.1 }, 1.8)
    registry.enter(2)
    expect(painted.at(-1)).toEqual([0, 1, 0, 0])
    const count = painted.length
    next()
    expect(painted.length).toBe(count)
  })

  it('is followed into the next file and nowhere else', () => {
    const window = { item: { surah: 19, ayah: 5, reciter: 20 }, inkGeneration: 3,
      clock: washClock({ startMs: 17_109, durationMs: 1_000 }) } as MediaWashWindow
    const frame = (ayah: number, inkMs: number, inkGeneration = 3) =>
      ({ item: { surah: 19, ayah, reciter: 20 }, inkMs, inkGeneration }) as HighlightFrame
    expect(mediaMeetingProgress(window, frame(5, 16_500))).toBe(0)
    expect(mediaMeetingProgress(window, frame(5, 17_609))).toBeCloseTo(0.5)
    expect(mediaMeetingProgress(window, frame(6, 0))).toBe(1)
    expect(mediaMeetingProgress(window, frame(4, 100))).toBeNull()
    expect(mediaMeetingProgress(window, frame(5, 17_609, 4))).toBeNull()
  })

  it('is wholly inked while the letters after it wait', () => {
    const alpha = (at: number) => inkWashAlpha(1 - at, heldLetterProgress(0.2), 0, true, HELD_LETTER_FEATHER)
    expect(alpha(0.1)).toBeGreaterThan(0.99)
    expect(alpha(0.19)).toBeGreaterThan(0.95)
    expect(alpha(0.45)).toBeLessThan(0.01)
  })

  it('is cut out of the paper cover, and the cut goes with the cover', () => {
    const style = new Map<string, string>()
    const el = { classList: { add() {}, remove() {}, contains: () => true }, style: {
      setProperty: (k: string, v: string) => style.set(k, v), removeProperty: (k: string) => style.delete(k),
      getPropertyValue: (k: string) => style.get(k) ?? '',
      get maskImage() { return style.get('mask-image') ?? '' },
    } } as unknown as HTMLElement
    const cover = cachedPaperCoverMask(0.23, 0.3, true, 1.8)
    applyPaperCover(el, cover, 0.33)
    expect(style.get('mask-image')).toBe(`${cover}, ${cachedPaperCoverMask(0.33, 0, true, HELD_LETTER_FEATHER)}`)
    expect(style.get('mask-composite')).toBe('intersect')
    applyPaperCover(el, 'none')
    expect([...style.keys()]).toEqual([])
  })
})

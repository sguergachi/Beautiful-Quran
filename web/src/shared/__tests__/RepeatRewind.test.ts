import { describe, expect, it } from 'vitest'
import { highlightTimeline } from '../../playback/highlightTimeline'
import { paintRewind, registerRewindWord, rewindTiming } from '../../render/rewindWash'
import { PreparedTimings } from '../HighlightEngine'
import { rewindPlan, type RewindCovers } from '../RepeatRewind'

/** Four words, a breath, then back to the second: Android `RepeatRewindTest`'s shape, through the JS surface. */
const prepared = PreparedTimings.prepare([
  { position: 1, startMs: 0, endMs: 1000 },
  { position: 2, startMs: 1000, endMs: 2000 },
  { position: 3, startMs: 2000, endMs: 3000 },
  { position: 4, startMs: 3000, endMs: 5000 },
  { position: 2, startMs: 5000, endMs: 6000 },
  { position: 3, startMs: 6000, endMs: 7000 },
  { position: 4, startMs: 7000, endMs: 8000 },
])
const words = [1, 2, 3, 4].map((position) => ({ position, arabic: 'كتاب' }))
const settings = { minWords: 1, landMs: 0, easeIn: 0.35, leadMs: 0 }
const plan = () => rewindPlan(prepared, words, [{ startMs: 4000, endMs: 5000 }], [], settings)

describe('rewind before a repeat', () => {
  it('runs back over the repeated words inside the breath', () => {
    const rewind = plan()
    expect(rewind.count).toBe(1)
    const [start, land, from, to] = rewind.windows()[0]!
    expect([from, to]).toEqual([4, 2])
    expect(start).toBeGreaterThanOrEqual(4000)
    expect(land).toBeLessThanOrEqual(5000)
    const middle = rewind.coversAt(3, (start! + land!) / 2, null)!
    expect(middle.running).toBe(true)
    // Read backwards: the last word goes first, the target last, the word before it never.
    expect(middle.at(4)).toBeLessThanOrEqual(middle.at(3))
    expect(middle.at(3)).toBeLessThanOrEqual(middle.at(2))
    expect(middle.at(1)).toBe(1)
    expect(rewind.coversAt(3, 3500, null)).toBeNull()
    expect(rewind.coversAt(null, 4500, null)).toBeNull()
  })

  it('plans nothing where no quiet was heard', () => {
    expect(rewindPlan(prepared, words, [], [], settings).count).toBe(0)
  })

  it('finishes the held word before it and holds the target word after it', () => {
    const rewind = plan()
    const [start, land] = rewind.windows()[0]!
    expect(rewind.heldWashMs(4, 3000)).toBe(start! - 3000)
    expect(rewind.heldWashMs(4, 7000)).toBeNull()
    expect(rewind.openingHoldMs(2, 5000)).toBe(Math.max(land!, 5000))
  })

  it('paints only the words it crosses, and takes itself off again', () => {
    const rewind = plan()
    const seen: Record<string, (RewindCovers | null)[]> = { a: [], b: [], other: [] }
    const off = [
      registerRewindWord('2:17', { position: 3, paint: (c) => seen.a!.push(c) }),
      registerRewindWord('2:17', { position: 1, paint: (c) => seen.b!.push(c) }),
      registerRewindWord('2:18', { position: 3, paint: (c) => seen.other!.push(c) }),
    ]
    highlightTimeline.rewind = rewind
    highlightTimeline.rewindVerse = '2:17'
    highlightTimeline.rewindCovers = rewind.coversAt(3, 4500, null) ?? null
    paintRewind()
    expect(seen.a).toHaveLength(1)
    expect(rewindTiming('2:17', 2, 5000).holdUntilMs).toBeDefined()
    expect(rewindTiming('2:18', 2, 5000)).toEqual({})
    highlightTimeline.setRewind(null, null)
    expect(seen.a!.at(-1)).toBeNull()
    expect(seen.b).toEqual([])
    expect(seen.other).toEqual([])
    paintRewind()
    expect(seen.a).toHaveLength(2)
    off.forEach((f) => f())
  })
})

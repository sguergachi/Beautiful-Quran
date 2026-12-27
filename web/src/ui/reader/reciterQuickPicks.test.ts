import { describe, expect, it } from 'vitest'
import type { Reciter } from '../../data/models'
import { PULL_FRICTION, PULL_MAX_PX, pullCloses, pullStep, reciterQuickPicks } from './reciterQuickPicks'

const catalog = Array.from({ length: 10 }, (_, i) => ({ id: i + 1 }) as Reciter)
const ids = (favorites: number[], selected: number) =>
  reciterQuickPicks(catalog, favorites, selected).map((reciter) => reciter.id)

describe('reciter quick picks', () => {
  it('favourites keep catalog order', () => {
    expect(ids([7, 2, 5], 2)).toEqual([2, 5, 7])
  })
  it('the playing voice is offered even when not a favourite', () => {
    expect(ids([3], 9)).toEqual([3, 9])
    expect(ids([], 4)).toEqual([4])
  })
})

describe('pull to close', () => {
  it('is a rubber band that stiffens toward its limit', () => {
    const first = pullStep(0, 50)
    expect(first).toBeCloseTo(50 * PULL_FRICTION)
    expect(pullStep(110, 50) - 110).toBeLessThan(first)
    expect(pullStep(PULL_MAX_PX - 1, 100_000)).toBe(PULL_MAX_PX)
    expect(pullStep(PULL_MAX_PX, 50)).toBe(PULL_MAX_PX)
  })
  it('pushing back up returns one to one and stops at rest', () => {
    expect(pullStep(50, -20)).toBe(30)
    expect(pullStep(10, -80)).toBe(0)
  })
  it('past the line or a flick closes, otherwise it springs back', () => {
    expect(pullCloses(80, 0)).toBe(true)
    expect(pullCloses(12, 1500)).toBe(true)
    expect(pullCloses(40, 200)).toBe(false)
    // A fast flick in the list that never pulled the panel is just a scroll.
    expect(pullCloses(0, 5000)).toBe(false)
  })
})

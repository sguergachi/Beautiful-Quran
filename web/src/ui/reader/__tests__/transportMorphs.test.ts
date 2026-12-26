import { describe, expect, it } from 'vitest'
import { carriedFrom, REPEAT_LAP, repeatTrack, skipShapes } from '../transportMorphs'

describe('skipShapes (Android TransportMorphs)', () => {
  it('whole phases are the resting two heads', () => {
    expect(skipShapes(0)).toEqual([
      { base: 4, tip: 12.4, half: 6, scale: 1 },
      { base: 13, tip: 21.4, half: 6, scale: 1 },
    ])
    expect(skipShapes(3)).toEqual(skipShapes(0))
  })

  it('mid-phase the front head has left and a new one grows in behind', () => {
    const heads = skipShapes(0.5)
    expect(heads).toHaveLength(3)
    expect(heads[0]!.scale).toBeCloseTo(0.5)
    expect(heads[1]!.base).toBeCloseTo(8.5)
    expect(heads[2]!.scale).toBeCloseTo(0.375)
  })
})

describe('repeatTrack', () => {
  it('starts at the top edge and comes home after one lap', () => {
    expect(repeatTrack(0)).toEqual({ x: 7, y: 7 })
    const home = repeatTrack(REPEAT_LAP)
    expect(home.x).toBeCloseTo(7)
    expect(home.y).toBeCloseTo(7)
  })

  it('reaches the right edge halfway down its side', () => {
    const across = 10
    const arc = Math.PI
    const p = repeatTrack(across + arc + 3)
    expect(p.x).toBeCloseTo(19)
    expect(p.y).toBeCloseTo(12)
  })
})

describe('carriedFrom', () => {
  it('carries shared figures in order (Android example)', () => {
    // 1.25× → 1.5×: the 2 leaves, the 5 slides up to the point.
    expect(carriedFrom('1.25×', '1.5×')).toEqual([0, 1, 3, 4])
  })

  it('marks new figures -1', () => {
    expect(carriedFrom('1×', '1.25×')).toEqual([0, -1, -1, -1, 1])
  })
})

import { describe, expect, it } from 'vitest'
import { highlightAdvanceMs } from '../ReciterSync'

describe('ReciterSync', () => {
  it('runs Hani Ar-Rifai highlight 100 ms ahead', () => {
    expect(highlightAdvanceMs(7)).toBe(100)
  })

  it('runs Yasser highlight 200 ms ahead', () => {
    expect(highlightAdvanceMs(9)).toBe(200)
  })

  it('runs Tawfeek highlight 100 ms ahead', () => {
    expect(highlightAdvanceMs(20)).toBe(100)
  })

  it('runs the six own-alignment reciters 100 ms ahead', () => {
    for (const id of [21, 22, 23, 24, 25, 26]) expect(highlightAdvanceMs(id)).toBe(100)
  })

  it('leaves other reciters on their source clock', () => {
    expect(highlightAdvanceMs(1)).toBe(0)
    expect(highlightAdvanceMs(19)).toBe(0)
    expect(highlightAdvanceMs(27)).toBe(0)
  })
})

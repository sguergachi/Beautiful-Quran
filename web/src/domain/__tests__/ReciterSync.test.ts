import { describe, expect, it } from 'vitest'
import { highlightAdvanceMs } from '../../shared/ReciterSync'

describe('ReciterSync', () => {
  it('runs Hani Ar-Rifai highlight 150 ms ahead', () => {
    expect(highlightAdvanceMs(7)).toBe(150)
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

  it('runs the voices re-timed by the phoneme aligner 50 ms ahead', () => {
    for (const id of [1, 2, 3, 4, 5, 6, 14, 16, 17, 18, 19]) expect(highlightAdvanceMs(id)).toBe(50)
  })

  it('leaves other reciters on their source clock', () => {
    expect(highlightAdvanceMs(8)).toBe(0)
    expect(highlightAdvanceMs(27)).toBe(0)
  })
})

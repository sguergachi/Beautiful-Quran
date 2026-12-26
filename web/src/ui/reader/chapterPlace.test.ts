import { describe, expect, it } from 'vitest'
import { chapterOpen } from './chapterPlace'

const TOP = { ayah: null, restored: false }
const open = ({ explicit = null, remembered = null, lastSurah = 0, lastAyah = 1 }: {
  explicit?: number | null
  remembered?: number | null
  lastSurah?: number
  lastAyah?: number
} = {}) => chapterOpen({
  surahId: 18, ayahCount: 110, explicitAyah: explicit, rememberedAyah: remembered, lastSurah, lastAyah,
})

describe('chapter place', () => {
  it('an asked-for verse always wins and offers no way back', () => {
    expect(open({ explicit: 7, remembered: 40 })).toEqual({ ayah: 7, restored: false })
    expect(open({ explicit: 1, remembered: 40 })).toEqual({ ayah: 1, restored: false })
  })
  it('a plain open returns to the remembered verse', () => {
    expect(open({ remembered: 40 })).toEqual({ ayah: 40, restored: true })
  })
  it('the remembered verse beats the last-heard place of the same chapter', () => {
    expect(open({ remembered: 40, lastSurah: 18, lastAyah: 12 })).toEqual({ ayah: 40, restored: true })
    expect(open({ remembered: 1, lastSurah: 18, lastAyah: 12 })).toEqual(TOP)
  })
  it('the last-heard place stands in when the chapter has no memory yet', () => {
    expect(open({ lastSurah: 18, lastAyah: 12 })).toEqual({ ayah: 12, restored: true })
    expect(open({ lastSurah: 2, lastAyah: 12 })).toEqual(TOP)
  })
  it('verse one or nothing remembered opens at the top', () => {
    expect(open()).toEqual(TOP)
    expect(open({ remembered: 1 })).toEqual(TOP)
    expect(open({ explicit: 0 })).toEqual(TOP)
  })
  it('a stale verse past the end opens at the top and offers nothing', () => {
    expect(open({ remembered: 200 })).toEqual(TOP)
  })
})

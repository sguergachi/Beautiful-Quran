import { describe, expect, it } from 'vitest'
import {
  formatAyahNumberMark,
  formatReaderDigits,
  mushafHeadFigures,
  pageFolioLayout,
  toArabicIndic,
} from '../digits'

describe('toArabicIndic', () => {
  it('maps Western digits to Arabic-Indic', () => {
    expect(toArabicIndic(1)).toBe('١')
    expect(toArabicIndic(10)).toBe('١٠')
    expect(toArabicIndic(286)).toBe('٢٨٦')
  })
})

describe('formatReaderDigits', () => {
  it('uses Arabic-Indic when requested', () => {
    expect(formatReaderDigits(7, true)).toBe('٧')
  })

  it('uses Western digits for English-only', () => {
    expect(formatReaderDigits(7, false)).toBe('7')
    expect(formatReaderDigits(114, false)).toBe('114')
  })
})

describe('formatAyahNumberMark', () => {
  it('names the chapter when asked', () => {
    const read = (mark: string) => mark.replace(/[\u2060\u2066\u2069]/g, '')
    expect(read(formatAyahNumberMark(92, false, true, 2))).toBe('﴾2:92﴿')
    expect(read(formatAyahNumberMark(92, true, true, 2))).toBe('﴾٢:٩٢﴿')
  })

  const wj = '\u2060'

  it('uses RTL bracket order with Arabic-Indic digits', () => {
    expect(formatAyahNumberMark(12, true)).toBe(`﴿${wj}١${wj}٢${wj}﴾`)
  })

  it('keeps the LTR pair around Arabic-Indic digits in an English line', () => {
    expect(formatAyahNumberMark(1, true, true)).toBe(['\u2066', '﴾', '١', '﴿', '\u2069'].join(wj))
  })

  it('emits the opposite code points so LTR mirroring paints cups toward the digits', () => {
    const lri = '\u2066'
    const pdi = '\u2069'
    expect(formatAyahNumberMark(12, false)).toBe(
      `${lri}${wj}﴾${wj}1${wj}2${wj}﴿${wj}${pdi}`,
    )
  })

  it('LTR-isolates English marks so an RTL line cannot flip the brackets', () => {
    const mark = formatAyahNumberMark(1, false)
    expect(mark.startsWith('\u2066')).toBe(true)
    expect(mark.endsWith('\u2069')).toBe(true)
  })

  it('glues mark characters so they cannot wrap mid-unit', () => {
    const mark = formatAyahNumberMark(3, false)
    expect(mark.includes('﴾3')).toBe(false)
    expect(mark.includes('3﴿')).toBe(false)
  })
})

describe('mushafHeadFigures', () => {
  it('flanks a centred chapter with Western left and Arabic-Indic right', () => {
    expect(mushafHeadFigures(12, 'both', 'Al-Baqarah')).toEqual({
      left: '12',
      leftLang: null,
      center: 'Al-Baqarah',
      right: '١٢',
    })
  })

  it('puts a single script figure at the left and the chapter at the right', () => {
    expect(mushafHeadFigures(12, 'english', 'Al-Baqarah')).toEqual({
      left: '12',
      leftLang: null,
      center: 'Al-Baqarah',
      right: null,
    })
    expect(mushafHeadFigures(12, 'arabic', 'Al-Baqarah')).toEqual({
      left: '١٢',
      leftLang: 'ar',
      center: 'Al-Baqarah',
      right: null,
    })
  })
})

describe('pageFolioLayout', () => {
  it('places both scripts at opposite ends', () => {
    expect(pageFolioLayout(12, 'both')).toEqual({
      leading: '12',
      trailing: '١٢',
      centered: false,
    })
  })

  it('centres a single script', () => {
    expect(pageFolioLayout(12, 'english')).toEqual({
      leading: '12',
      trailing: null,
      centered: true,
    })
    expect(pageFolioLayout(12, 'arabic')).toEqual({
      leading: '١٢',
      trailing: null,
      centered: true,
    })
  })
})

import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { contractionRanges } from '../EnglishContractions'
import { matchWordSearch, searchHitHighlightSpans, WordSearchIndex } from '../WordSearch'

const PROSE = { arabic: false, wordGloss: false, transliteration: false, verseTranslation: true }

/** What a search for [query] turns up in one verse reading [text]. */
const hitIn = (text: string, query: string) => matchWordSearch(WordSearchIndex.of([{
  surahId: 1, ayahNumber: 1, position: 1, arabic: 'أ', translation: '', transliteration: '', root: '',
  ayahText: 'أ', ayahTranslation: text, surahNameTransliteration: '', surahNameArabic: '',
}]), query, 1, undefined, PROSE)[0]

const gold = (text: string, query: string) =>
  searchHitHighlightSpans(hitIn(text, query)!, query).filter((s) => s.highlighted).map((s) => s.text)

const cases = readFileSync(new URL('../../../../tools/testdata/search_contractions.tsv', import.meta.url), 'utf8')
  .trim().split('\n').map((line) => line.split('\t') as [string, string])

describe('contraction search', () => {
  it.each(cases)('%s matches %s in both directions and apostrophe styles', (contracted, expanded) => {
    for (const [source, query] of [[contracted, expanded], [expanded, contracted]] as const) {
      for (const mark of ["'", '’']) {
        const visible = source.replaceAll("'", mark)
        const typed = query.replaceAll("'", mark)
        expect(gold(`Before ${visible} after`, typed).join('')).toBe(visible)
        expect(gold(`Before ${visible} love after`, `${typed} lov`).join('')).toBe(`${visible} love`)
      }
    }
  })

  it('highlights bracketed and repeated expanded phrases', () => {
    const text = 'Allah (does) not love corruption and does [not] love wrongdoing'
    expect(gold(text, 'doesn’t love')).toEqual(['(does) not love', 'does [not] love'])
    expect(contractionRanges(text, 'doesn’t love').map(({ start, end }) => text.slice(start, end)))
      .toEqual(['(does) not love', 'does [not] love'])
  })

  it.each([
    ['(does) not love', "doesn't"], ["doesn't love", 'does not'],
  ])('keeps final prefixes through %s matching %s', (text, query) => {
    for (const prefix of ['l', 'lo', 'lov']) {
      expect(gold(text, `${query} ${prefix}`).join('')).toBe(text)
      expect(hitIn(text, `"${query} ${prefix}"`)).toBeUndefined()
    }
  })

  it.each([
    ["doesn't love", 'does not love'], ["he's merciful", 'he is merciful'], ["'tis good", 'it is good'],
  ])('handles surrounding single quotes on %s', (source, query) => {
    for (const [open, close] of [["'", "'"], ['‘', '’']]) {
      expect(gold(`He said ${open}${source}${close}`, query).join('')).toBe(source)
    }
  })

  it.each([
    ["Allah's mercy", 'Allah is mercy'], ['his mercy', "he's mercy"],
    ['does love', "doesn't love"],
    ['does nothing', "doesn't"], ['can nothing', "can't"],
    ['he island', "he's"], ['would nothing have', "wouldn't've"],
    ['undoes not love', "doesn't love"], ['he has mercy', 'he is mercy'],
    ['does not love', '"doesn\'t love"'], ["doesn't love", '"does not love"'],
  ])('keeps %s distinct from %s', (text, query) => {
    expect(hitIn(text, query)).toBeUndefined()
  })
})

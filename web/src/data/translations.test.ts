import { describe, expect, it } from 'vitest'
import type { Settings } from './settings'
import type { TextCopy, TextPart } from './qfText'
import { keepText, textsSummary, translationChoice, translationsKept, wantsText, withoutText } from './texts'
import { TranslationCache } from './translations'
import { TRANSLATION_SOURCES } from '../shared/Translation'

const DEFAULTS: Pick<Settings, 'showTranslation' | 'translationEdition' | 'tafsirEnabled' | 'tafsirEdition' | 'keptTexts'> = {
  showTranslation: false, translationEdition: 'saheeh', tafsirEnabled: false, tafsirEdition: 'ibn_kathir', keptTexts: [],
}

function setup() {
  const records = new Map<IDBValidKey, TextCopy | TextPart>()
  let requests = 0
  const cache = new TranslationCache('translations/85', 'https://content.example', {
    all: async () => [...records.values()],
    write: async (record) => { if (record) records.set(record.id, record) },
    clear: async () => records.clear(),
  }, (async (url: string) => {
    requests += 1
    const part = {
      a: { verse_id: 6222, verse_key: '112:1', text: 'Say, \'He is God<sup foot_note="1">1</sup> the One,' },
      b: { verse_id: 6223, verse_key: '112:2', text: 'God the eternal.\'' },
    }[url.split('/85/')[1]]
    return Response.json(part ? { records: [part] } : { parts: [{ hash: 'a', first: 1 }, { hash: 'b', first: 6223 }] })
  }) as unknown as typeof fetch, () => 0)
  return { cache, records, requests: () => requests }
}

describe('TranslationCache', () => {
  it('gives each verse its text, typeset and without footnote numbers', async () => {
    const { cache } = setup()
    await cache.restore(true)
    expect([...cache.verses(112).keys()]).toEqual([1, 2])
    expect(cache.verses(112).get(1)).toBe('Say, ‘He is God the One,')
    expect(cache.verses(112).get(2)).toBe('God the eternal.’')
    expect(cache.verses(1).size).toBe(0)
  })

  it('tells how the download stands, and downloads again after being deleted', async () => {
    const { cache, records, requests } = setup()
    const seen: string[] = []
    // Two translators are never mixed on a page: nothing shows before all of it is here.
    cache.subscribe(() => { seen.push(`${cache.status} ${cache.verses(112).size}`) })
    cache.near({ surahId: 112, verseId: 6222 })
    await cache.restore(false)
    expect(cache.status).toBe('absent')
    await cache.refreshIfNeeded(true)
    expect(seen).toEqual(['downloading 0', 'downloading 0', 'downloading 0', 'kept 2'])
    await cache.clear()
    expect(cache.status).toBe('absent')
    expect(records.size).toBe(0)
    const before = requests()
    await cache.refreshIfNeeded(true)
    expect(requests()).toBeGreaterThan(before)
    expect(cache.verses(112).size).toBe(2)
  })
})

describe('what the reader has asked for', () => {
  it('is nothing at first beyond the bundled translation', () => {
    expect(TRANSLATION_SOURCES.map(({ resourceId }) => resourceId).filter((id) => wantsText(DEFAULTS, id))).toEqual([20])
    expect(translationsKept(DEFAULTS).map(({ edition }) => edition)).toEqual(['saheeh'])
  })

  it('summarises only what is currently shown', () => {
    expect(textsSummary(DEFAULTS)).toBe('Off')
    expect(textsSummary({ ...DEFAULTS, tafsirEnabled: true })).toBe('Ibn Kathir')
    expect(
      textsSummary({ ...DEFAULTS, showTranslation: true, translationEdition: 'pickthall', tafsirEnabled: true }),
    ).toBe('Pickthall · Ibn Kathir')
  })

  it('keeps a chosen translation by when another is chosen after it', () => {
    const chosen = { ...DEFAULTS, ...translationChoice(DEFAULTS, 'abdel_haleem') }
    expect(chosen.showTranslation).toBe(true)
    const next = { ...chosen, ...translationChoice(chosen, 'pickthall') }
    expect(wantsText(next, 85)).toBe(true)
    expect(translationsKept(next).map(({ edition }) => edition)).toEqual(['saheeh', 'abdel_haleem', 'pickthall'])
    expect(textsSummary(next)).toContain('Pickthall')
  })

  it('falls back when the one in use is deleted', () => {
    const chosen = { ...DEFAULTS, tafsirEnabled: true, ...translationChoice(DEFAULTS, 'abdel_haleem') }
    const deleted = { ...chosen, ...withoutText(chosen, 85) }
    expect(deleted.translationEdition).toBe('saheeh')
    expect(deleted.tafsirEnabled).toBe(true)
    expect(wantsText(deleted, 85)).toBe(false)
    expect(withoutText(chosen, 169).tafsirEnabled).toBe(false)
    expect(wantsText({ ...deleted, ...keepText(deleted, 85) }, 85)).toBe(true)
  })
})

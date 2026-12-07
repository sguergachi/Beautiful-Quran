import { describe, expect, it } from 'vitest'
import {
  arabicQueryTerms,
  arabicWordRelevance,
  ayahHighlightSpans,
  conceptRelevance,
  englishTranslationHighlightSpans,
  searchHitHighlightSpans,
  glossAlignmentRelevance,
  filterSurahs,
  isWordSearchQuery,
  matchWordSearch,
  matchWordSearchAsync,
  normalizeArabicForSearch,
  parseAyahReference,
  parseSearchQuery,
  sameAyahGlossLine,
  searchTextRelevance,
  sectionWordSearchHits,
  shouldRunWordSearch,
  spellingCorrection,
  windowAroundMatch,
  type WordSearchIndexEntry,
  type WordSearchHit,
} from '../WordSearch'

function entry(
  surahId: number,
  ayah: number,
  position: number,
  arabic: string,
  translation: string,
  transliteration = '',
  ayahText = arabic,
): WordSearchIndexEntry {
  const norm = normalizeArabicForSearch(arabic)
  return {
    surahId,
    ayahNumber: ayah,
    position,
    arabic,
    arabicNorm: norm,
    translation,
    translationLower: translation.toLowerCase(),
    transliteration,
    transliterationLower: transliteration.toLowerCase(),
    root: '',
    ayahText,
    ayahTranslation: '',
    surahNameTransliteration: `Surah${surahId}`,
    surahNameArabic: `س${surahId}`,
  }
}

const index = [
  entry(1, 1, 1, 'بِسۡمِ', 'In the name', "bis'mi", 'بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ'),
  entry(1, 1, 3, 'ٱلرَّحۡمَٰنِ', 'the Most Gracious', 'al-rahmani', 'بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ'),
  entry(1, 1, 4, 'ٱلرَّحِيمِ', 'the Most Merciful', 'al-rahimi', 'بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ'),
  entry(2, 163, 2, 'ٱلرَّحۡمَٰنُ', 'the Most Gracious', 'al-rahmanu'),
  entry(55, 1, 1, 'ٱلرَّحۡمَٰنُ', 'The Most Merciful', 'al-rahman'),
]

describe('bracketed search phrase highlighting', () => {
  it('ranks contraction phrases across glosses and grounds the reader words in either direction', () => {
    const entries = [entry(2, 205, 1, 'أ', 'Allah'), entry(2, 205, 2, 'ب', '(does) not'),
      entry(2, 205, 3, 'ج', 'love'), entry(2, 205, 4, 'د', 'corruption')]
    const sources = { arabic: false, wordGloss: true, transliteration: false, verseTranslation: false }
    for (const query of ['does not love', "doesn't love", 'DOESN’T LOVE', "doesn't l", "doesn't lo", "doesn't lov"]) {
      const hits = matchWordSearch(entries, query, 400, [], new Map(), sources)
      expect(hits).toHaveLength(1)
      expect(hits[0]!.targetPositions).toEqual([2, 3])
      expect(hits[0]!.matchReason).toBe('Text match')
      expect(englishTranslationHighlightSpans(hits[0]!.displayText!, query, '')
        .filter((s) => s.highlighted).map((s) => s.text)).toEqual(['(does) not love'])
    }
    expect(matchWordSearch(entries, "doesn't", 400, [], new Map(), sources)[0]!.targetPositions).toEqual([2])
    const contracted = entries.map((row) => ({ ...row, ayahTranslation: "Allah doesn't love corruption" }))
    expect(matchWordSearch(contracted, 'does not love', 400, [], new Map(),
      { ...sources, wordGloss: false, verseTranslation: true })[0]!.targetPositions).toEqual([2, 3])
    expect(matchWordSearch(contracted, 'does not lov', 400, [], new Map(),
      { ...sources, wordGloss: false, verseTranslation: true })[0]!.targetPositions).toEqual([2, 3])
  })

  it.each([
    '(does) not love', '[does] not love', 'does [not] love', 'does not (love)',
    '(does not love)', '[does] (not) [love]', 'does  not\nlove',
  ])('preserves and highlights %s', (phrase) => {
    for (const query of ['does not love', '"does not love"']) {
      const text = `And Allah ${phrase} corruption.`
      const spans = englishTranslationHighlightSpans(text, query, '')
      expect(spans.filter((s) => s.highlighted).map((s) => s.text).join('')).toBe(phrase)
      expect(spans.map((s) => s.text).join('')).toBe(text)
    }
  })

  it('keeps order, boundaries, typed prefixes, and repeated occurrences', () => {
    for (const text of ['undoes not love']) {
      expect(englishTranslationHighlightSpans(text, 'does not love', '').some((s) => s.highlighted)).toBe(false)
    }
    const text = '(does) not lovely'
    expect(englishTranslationHighlightSpans(text, 'does not love', '')
      .filter((s) => s.highlighted).map((s) => s.text)).toEqual([text])
    expect(englishTranslationHighlightSpans(text, '"does not love"', '')
      .some((s) => s.highlighted)).toBe(false)
    const repeated = '(does) not love and does [not] love and does not love'
    expect(englishTranslationHighlightSpans(repeated, 'does not love', '')
      .filter((s) => s.highlighted).map((s) => s.text))
      .toEqual(['(does) not love', 'does [not] love', 'does not love'])
  })

  it('anchors a long snippet at the bracketed phrase', () => {
    const lead = Array.from({ length: 40 }, (_, i) => `w${i + 1}`).join(' ')
    const spans = englishTranslationHighlightSpans(`${lead} (does) not love corruption`, 'does not love', '')
    expect(spans.filter((s) => s.highlighted).map((s) => s.text)).toEqual(['(does) not love'])
    expect(spans.map((s) => s.text).join('')).toMatch(/^…/)
  })

  it('highlights reordered terms precisely with contractions and brackets', () => {
    const entries = [entry(2, 205, 1, 'أ', 'love'), entry(2, 205, 2, 'ب', '(does)'), entry(2, 205, 3, 'ج', 'not')]
    for (const query of ['does not love', "doesn't love"]) {
      const hit = matchWordSearch(entries, query)[0]!
      const spans = searchHitHighlightSpans(hit, query)
      expect(spans.filter((s) => s.highlighted).map((s) => s.text)).toEqual(['love', 'does', 'not'])
      expect(spans.map((s) => s.text).join('')).toBe(hit.displayText)
    }
    const separated = englishTranslationHighlightSpans('does [ever] not love', 'does not love', '')
    expect(separated.filter((s) => s.highlighted).map((s) => s.text)).toEqual(['does', 'not', 'love'])
    expect(englishTranslationHighlightSpans('does [ever] not love', '"does not love"', '')
      .some((s) => s.highlighted)).toBe(false)
  })
})

describe('normalizeArabicForSearch', () => {
  it('strips tashkeel and unifies alef', () => {
    expect(normalizeArabicForSearch('ٱلرَّحۡمَٰنِ')).toBe('الرحمن')
    expect(normalizeArabicForSearch('ٱللَّهِ')).toBe('الله')
    expect(normalizeArabicForSearch('بِسۡمِ')).toBe('بسم')
  })
})

describe('matchWordSearch', () => {
  it('matches English gloss case-insensitively', () => {
    const hits = matchWordSearch(index, 'merciful')
    expect(hits.map((h) => [h.surahId, h.position])).toEqual([
      [1, 4],
      [55, 1],
    ])
    expect(hits.every((hit) => hit.matchReason === 'Text match')).toBe(true)
  })

  it('uses only reader-visible text sources', () => {
    const verse = [{
      ...entry(
        19,
        45,
        1,
        'قَرِينًا',
        'a companion',
        'qareenan',
        'فَتَكُونَ لِلشَّيْطَانِ وَلِيًّا',
      ),
      ayahTranslation: 'so you would be to Satan a companion [in Hellfire]',
    }]
    const glossOnly = {
      arabic: false,
      wordGloss: true,
      transliteration: false,
      verseTranslation: false,
    }
    const arabicOnly = {
      arabic: true,
      wordGloss: false,
      transliteration: false,
      verseTranslation: false,
    }

    expect(matchWordSearch(verse, '"Hellfire"', 400, [], new Map(), glossOnly)).toEqual([])
    expect(matchWordSearch(verse, 'companion', 400, [], new Map(), glossOnly)[0]).toMatchObject({
      displayText: 'a companion',
      displaySource: 'word_gloss',
    })
    expect(matchWordSearch(verse, 'companion', 400, [], new Map(), arabicOnly)).toEqual([])
    expect(matchWordSearch(verse, 'قرينا', 400, [], new Map(), arabicOnly)[0]).toMatchObject({
      displayText: 'فَتَكُونَ لِلشَّيْطَانِ وَلِيًّا',
      displaySource: 'arabic',
    })
  })

  it('matches Arabic without diacritics', () => {
    const hits = matchWordSearch(index, 'الرحمن')
    expect(hits.some((h) => h.surahId === 1 && h.position === 3)).toBe(true)
    expect(hits.some((h) => h.surahId === 2 && h.position === 2)).toBe(true)
    expect(hits.some((h) => h.surahId === 55 && h.position === 1)).toBe(true)
  })

  it('reaches concepts and related terms from an Arabic query through its gloss', () => {
    const entries = [
      entry(2, 29, 1, 'رَحْمَةٍ', 'mercy', '', 'رَحْمَةٍ لِلْعَالَمِينَ'),
      entry(39, 53, 1, 'مَغْفِرَةٌ', 'forgiveness', '', 'مَغْفِرَةٌ وَأَجْرٌ'),
      entry(9, 26, 1, 'سَكِينَةً', 'tranquility', '', 'سَكِينَةً فِي قُلُوبِهِمْ'),
      entry(2, 208, 1, 'سِلْمٍ', 'peace', '', 'ادْخُلُوا فِي السِّلْمِ'),
    ]
    const concept = {
      name: 'Divine Mercy',
      primaryTerms: ['mercy of Allah', 'divine compassion'],
      secondaryTerms: ['clemency', 'forgiveness'],
      category: 'Divine Attributes and Signs',
      domain: 'Aqeedah',
      ayahKeys: [39_053],
    }
    const sources = { arabic: false, wordGloss: true, transliteration: false, verseTranslation: false }
    const hits = matchWordSearch(entries, 'رحمة', 400, [concept], new Map(), sources)
    expect(hits.find((h) => h.surahId === 2)).toMatchObject({
      matchReason: 'Text match', displaySource: 'arabic',
    })
    expect(hits.find((h) => h.surahId === 39)).toMatchObject({
      matchReason: 'Concept · Divine Mercy', displaySource: 'arabic',
      displayText: 'مَغْفِرَةٌ وَأَجْرٌ', targetPositions: [1],
    })
    const related = matchWordSearch(
      entries, 'سكينة', 400, [],
      new Map([['tranquility', [{ text: 'peace', distance: 2 }]]]),
    )
    expect(related.find((h) => h.surahId === 2 && h.ayahNumber === 208)).toMatchObject({
      matchReason: 'Related · peace', displaySource: 'arabic', targetPositions: [1],
    })
  })

  it('bridges through verse translations when gloss is absent', () => {
    const entries = [
      { ...entry(2, 29, 1, 'رَحْمَةٍ', '', '', 'رَحْمَةٍ لِلْعَالَمِينَ'), ayahTranslation: 'a mercy for the worlds and mercy to all' },
      { ...entry(3, 107, 1, 'رَحْمَةٍ', '', '', 'رَحْمَةٍ لِلْعَالَمِينَ'), ayahTranslation: 'We sent you only as mercy for the worlds' },
      entry(39, 53, 1, 'مَغْفِرَةٌ', 'forgiveness', '', 'مَغْفِرَةٌ وَأَجْرٌ'),
    ]
    const concept = {
      name: 'Divine Mercy',
      primaryTerms: ['mercy of Allah', 'divine compassion'],
      secondaryTerms: ['clemency', 'forgiveness'],
      category: 'Divine Attributes and Signs',
      domain: 'Aqeedah',
      ayahKeys: [39_053],
    }
    const hits = matchWordSearch(entries, 'رحمة', 400, [concept])
    expect(hits.find((h) => h.surahId === 39)?.matchReason).toBe('Concept · Divine Mercy')
  })

  it('reaches Arabic concepts through the async ranker too', async () => {
    const entries = [
      entry(2, 29, 1, 'رَحْمَةٍ', 'mercy', '', 'رَحْمَةٍ لِلْعَالَمِينَ'),
      entry(39, 53, 1, 'مَغْفِرَةٌ', 'forgiveness', '', 'مَغْفِرَةٌ وَأَجْرٌ'),
    ]
    const concept = {
      name: 'Divine Mercy',
      primaryTerms: ['mercy of Allah'],
      secondaryTerms: ['forgiveness'],
      category: 'Divine Attributes and Signs',
      domain: 'Aqeedah',
      ayahKeys: [39_053],
    }
    const hits = await matchWordSearchAsync(entries, 'رحمة', 400, () => false, [concept])
    expect(hits.find((h) => h.surahId === 39)?.matchReason).toBe('Concept · Divine Mercy')
  })

  it('seeds same-root words from Arabic and keeps quoted Arabic literal', () => {
    const entries = [
      { ...entry(1, 1, 4, 'ٱلرَّحِيمِ', 'the Most Merciful'), root: 'رحم' },
      { ...entry(2, 29, 1, 'رَحْمَةٍ', 'mercy'), root: 'رحم' },
      { ...entry(39, 53, 1, 'مَغْفِرَةٌ', 'forgiveness'), root: 'غفر' },
    ]
    const concept = {
      name: 'Divine Mercy',
      primaryTerms: ['merciful', 'mercy of Allah'],
      secondaryTerms: ['forgiveness'],
      category: 'Divine Attributes and Signs',
      domain: 'Aqeedah',
      ayahKeys: [39_053],
    }
    const hits = matchWordSearch(entries, 'رحيم', 400, [concept])
    expect(hits.find((h) => h.surahId === 2)?.matchReason).toBe('Same Arabic root')
    expect(hits.some((h) => h.surahId === 39 && h.matchReason === 'Concept · Divine Mercy')).toBe(true)
    const quoted = matchWordSearch(entries, '"رحيم"', 400, [concept])
    expect(quoted.map((h) => h.surahId)).toEqual([1])
    expect(quoted.every((h) => h.matchReason === 'Text match')).toBe(true)
  })

  it('needs the typed Arabic word to begin the word or follow a known proclitic', () => {
    // Never inside another word: رب is not in ضرب, له is not in الله.
    expect(arabicWordRelevance('ضرب', 'رب', false)).toBe(0)
    expect(arabicWordRelevance('اقترب', 'رب', false)).toBe(0)
    expect(arabicWordRelevance('الله', 'له', false)).toBe(0)
    expect(arabicWordRelevance('رحيم', 'رحيم', false)).toBe(3_200)
    expect(arabicWordRelevance('الرحيم', 'رحيم', false)).toBe(3_000)
    expect(arabicWordRelevance('وللرحيم', 'رحيم', false)).toBe(3_000)
    expect(arabicWordRelevance('رحيما', 'رحيم', false)).toBe(2_800)
    expect(arabicWordRelevance('برحمته', 'رحمت', false)).toBe(2_700)
    // Quoted: the whole word, bare or behind a proclitic, nothing longer.
    expect(arabicWordRelevance('الرحيم', 'رحيم', true)).toBe(3_000)
    expect(arabicWordRelevance('رحيما', 'رحيم', true)).toBe(0)
    expect(arabicQueryTerms('فِي سَبِيلِ ٱللَّهِ')).toEqual(['سبيل', 'الله'])
    expect(arabicQueryTerms('في')).toEqual(['في'])
  })

  it('never matches quoted Arabic inside longer words', () => {
    const entries = [
      { ...entry(1, 1, 3, 'ٱلرَّحۡمَٰنِ', 'the Most Gracious'), root: 'رحم' },
      { ...entry(2, 29, 1, 'رَحْمَةٍ', 'mercy'), root: 'رحم' },
      { ...entry(7, 156, 1, 'رَحِمَ', 'had mercy'), root: 'رحم' },
    ]
    expect(matchWordSearch(entries, '"رحم"').map((h) => h.surahId)).toEqual([7])
    expect(new Set(
      matchWordSearch(entries, 'رحم').filter((h) => h.matchReason === 'Text match').map((h) => h.surahId),
    )).toEqual(new Set([1, 2, 7]))
  })

  it('ranks literal Arabic forms above the concepts they seed', () => {
    const entries = [
      entry(1, 1, 4, 'ٱلرَّحِيمِ', 'the Most Merciful'),
      entry(39, 53, 1, 'ٱلْغَفُورُ', 'merciful forgiving'),
    ]
    const concept = {
      name: 'Merciful',
      primaryTerms: ['merciful'],
      secondaryTerms: [],
      category: 'Divine Attributes and Signs',
      domain: 'Aqeedah',
      ayahKeys: [39_053],
    }
    const hits = matchWordSearch(entries, 'رحيم', 400, [concept])
    expect(hits.map((h) => h.surahId)).toEqual([1, 39])
    expect(hits[1]!.matchReason).toBe('Concept · Merciful')
  })

  it('never seeds concepts from phrase particles or gloss pronouns', () => {
    const entries = [
      entry(4, 57, 1, 'فِيهَا', 'therein'),
      entry(2, 154, 1, 'فِي', 'in', '', 'فِي سَبِيلِ ٱللَّهِ'),
      entry(2, 154, 2, 'سَبِيلِ', '(the) way', '', 'فِي سَبِيلِ ٱللَّهِ'),
      entry(2, 154, 3, 'ٱللَّهِ', '(of) Allah', '', 'فِي سَبِيلِ ٱللَّهِ'),
      entry(6, 153, 1, 'صِرَٰطِي', 'My path'),
      entry(18, 1, 1, 'رَبِّهِۦ', 'his Lord'),
      entry(12, 111, 1, 'قَصَصِهِمۡ', 'their stories'),
    ]
    const concept = (name: string, term: string, key: number) => ({
      name, primaryTerms: [term], secondaryTerms: [], category: '', domain: '', ayahKeys: [key],
    })
    const concepts = [
      concept('Gardens', 'therein', 4_057),
      concept('Straight Path', 'way', 6_153),
      concept('History', 'history', 12_111),
    ]
    const phrase = matchWordSearch(entries, 'في سبيل الله', 400, concepts).map((h) => h.matchReason)
    expect(phrase).toContain('Concept · Straight Path')
    expect(phrase).not.toContain('Concept · Gardens')
    // "his Lord" seeds "lord", never "his" (which would reach "history").
    const lord = matchWordSearch(entries, 'ربه', 400, concepts).map((h) => h.matchReason)
    expect(lord).not.toContain('Concept · History')
  })

  it('never seeds one matched verse\'s other subjects', () => {
    const entries = [
      {
        ...entry(16, 68, 1, 'ٱلنَّحۡلِ', ''),
        ayahTranslation: 'the bee in the mountains',
      },
      entry(7, 54, 1, 'جِبَالٗا', ''),
    ]
    const concept = {
      name: 'Mountains', primaryTerms: ['mountains'], secondaryTerms: [], category: '', domain: '',
      ayahKeys: [7_054],
    }
    expect(matchWordSearch(entries, 'النحل', 400, [concept]).map((h) => h.surahId)).toEqual([16])
  })

  it('matches an Arabic phrase mid-ayah', () => {
    const hit = matchWordSearch(index, 'الرحمن الرحيم')[0]!
    expect([hit.surahId, hit.ayahNumber]).toEqual([1, 1])
    expect(hit.matchReason).toBe('Text match')
  })

  it('golds the Arabic surface word in the snippet', () => {
    const hit = matchWordSearch(index, 'الرحمن').find((h) => h.surahId === 1)!
    expect(hit.displaySource).toBe('arabic')
    expect(
      searchHitHighlightSpans(hit, 'الرحمن')
        .filter((s) => s.highlighted)
        .map((s) => normalizeArabicForSearch(s.text)),
    ).toEqual(['الرحمن'])
  })

  it('falls back to fuzzy matches for one edit and a transposition', () => {
    const corrected = matchWordSearch(index, 'mercifl')
    expect(corrected.map((h) => [h.surahId, h.position])).toEqual([
      [1, 4],
      [55, 1],
    ])
    expect(corrected.every((hit) => hit.matchReason === 'Spelling match')).toBe(true)
    expect(corrected.every((hit) => hit.matchTerms?.[0] === 'merciful')).toBe(true)
    expect(spellingCorrection(corrected)).toBe('merciful')
    expect(spellingCorrection(matchWordSearch(index, 'merciful'))).toBeNull()
    expect(matchWordSearch(index, 'mercifull')).toHaveLength(2)
    expect(matchWordSearch(index, 'mercfiul').map((h) => [h.surahId, h.position])).toEqual([
      [1, 4],
      [55, 1],
    ])
    expect(matchWordSearch(index, 'الرحمان').some((h) => h.surahId === 1)).toBe(true)
  })

  it('ranks semantic vocabulary and suppresses spelling neighbors', async () => {
    const semanticIndex = [
      { ...entry(7, 154, 2, 'سَكَتَ', '(was) calmed'), ayahTranslation: 'the anger subsided' },
      { ...entry(7, 44, 1, 'وَنَادَىٰ', 'will call out'), ayahTranslation: 'they will call out' },
      { ...entry(9, 26, 1, 'سَكِينَتَهُ', 'His tranquility'), ayahTranslation: 'His tranquility' },
    ]
    const thesaurus = new Map([
      ['calm', [{ text: 'tranquility', distance: 2 }]],
    ])
    const hits = matchWordSearch(semanticIndex, 'calm', 400, [], thesaurus)
    expect(hits.map((hit) => [hit.surahId, hit.ayahNumber])).toEqual([
      [7, 154],
      [9, 26],
    ])
    expect(hits[1]!.matchTerms).toEqual(['tranquility'])
    expect(hits[1]!.matchReason).toBe('Related · tranquility')
    expect(hits.some((hit) => hit.ayahNumber === 44)).toBe(false)
    expect(await matchWordSearchAsync(semanticIndex, 'calm', 400, () => false, [], thesaurus))
      .toEqual(hits)
  })

  it('uses quotes for literal-only search', () => {
    expect(matchWordSearch(index, '"mercifull"')).toEqual([])
    expect(matchWordSearch(index, '"merciful"')).toHaveLength(2)
    expect(matchWordSearch(index, '“merciful”')).toHaveLength(2)
    expect(matchWordSearch(index, '"mercy"')).toEqual([])
    expect(isWordSearchQuery('""')).toBe(false)
  })

  it('matches typed text only at word edges and colors the complete word', () => {
    expect(searchTextRelevance('the', { text: 'he', exactOnly: false })).toBe(0)
    expect(searchTextRelevance('Hellfire', { text: 'hell', exactOnly: false })).toBeGreaterThan(0)
    expect(
      englishTranslationHighlightSpans('in Hellfire forever', 'hell', '')
        .filter((span) => span.highlighted)
        .map((span) => span.text),
    ).toEqual(['Hellfire'])
  })

  it('searches an exact quoted phrase across the ayah translation', () => {
    const phrase = {
      ...entry(1, 1, 1, 'بِسْمِ', 'In the name'),
      ayahTranslation: 'In the name of Allah, the Entirely Merciful.',
    }
    expect(matchWordSearch([phrase], '"name of Allah"')[0]!.position).toBe(1)
  })

  it('retrieves and labels concept vocabulary below literal matches', () => {
    const concept = {
      name: 'Divine Mercy',
      primaryTerms: ['mercy of Allah', 'divine compassion'],
      secondaryTerms: ['clemency', 'forgiveness'],
      category: 'Divine Attributes and Signs',
      domain: 'Aqeedah',
      ayahKeys: [1_001, 55_001],
    }
    const hits = matchWordSearch(index, 'clemency', 400, [concept])
    expect(hits.map((hit) => [hit.surahId, hit.ayahNumber])).toEqual([
      [1, 1],
      [55, 1],
    ])
    expect(hits.every((hit) => hit.position === 0 && hit.matchLabel === 'Divine Mercy')).toBe(true)
    expect(hits.every((hit) => hit.matchReason === 'Concept · Divine Mercy')).toBe(true)
    expect(spellingCorrection(hits)).toBeNull()
    const corrected = matchWordSearch(index, 'clemncy', 400, [concept])
    expect(corrected.every((hit) => hit.matchTerms?.[0] === 'clemency')).toBe(true)
    expect(spellingCorrection(corrected)).toBe('clemency')
    const corruption = {
      ...concept,
      name: 'Prohibition of Corruption on Earth',
      primaryTerms: ['do not corrupt the earth'],
      secondaryTerms: [],
    }
    expect(spellingCorrection(matchWordSearch(index, 'corrupy', 400, [corruption]))).toBe('corrupt')
    expect(matchWordSearch(index, '"clemency"', 400, [concept])).toEqual([])
    expect(
      conceptRelevance(concept, parseSearchQuery('show me verses about clemency')),
    ).toBeGreaterThan(0)

    const lexical = [...index, entry(60, 1, 1, 'رَحْمَة', 'clemency')]
    expect(matchWordSearch(lexical, 'clemency', 400, [concept])[0]!.surahId).toBe(60)
  })

  it('retrieves multi-word concept vocabulary without another text scan', () => {
    const concept = {
      name: 'Wealth Management',
      primaryTerms: ['wealth management'],
      secondaryTerms: ['saving money'],
      category: 'Economic Transactions',
      domain: "Mu'amalat",
      ayahKeys: [1_001],
    }
    const [hit] = matchWordSearch(index, 'saving money', 400, [concept])
    expect(hit?.matchReason).toBe('Concept · Wealth Management')
    expect(hit?.position).toBe(0)
    expect(spellingCorrection(hit ? [hit] : [])).toBeNull()
    expect(matchWordSearch(index, '"saving money"', 400, [concept])).toEqual([])
  })

  it('expands a matched Arabic root to related word forms', () => {
    const rooted = [
      { ...entry(2, 37, 1, 'فَتَابَ', 'so He turned'), root: 'توب' },
      { ...entry(9, 104, 2, 'ٱلتَّوَّٰبُ', 'the Oft-Returning'), root: 'توب' },
    ]
    const hits = matchWordSearch(rooted, 'turned')
    expect(hits.map((hit) => hit.surahId)).toEqual([2, 9])
    expect(hits.map((hit) => hit.matchReason)).toEqual(['Text match', 'Same Arabic root'])
    expect(hits[1]!.matchTerms).toEqual(['the Oft-Returning'])
  })

  it('ranks visible corrected-concept evidence ahead of broad associations', () => {
    const evidenceIndex = [
      {
        ...entry(2, 9, 1, 'يُخَادِعُونَ', 'They deceive'),
        ayahTranslation: 'They deceive themselves',
      },
      {
        ...entry(2, 11, 1, 'تُفْسِدُوا', 'cause corruption'),
        ayahTranslation: 'Do not cause corruption on earth',
      },
    ]
    const broad = {
      name: 'Diseases of the Heart',
      primaryTerms: ['corrupt heart'],
      secondaryTerms: [],
      category: 'Heart and Soul',
      domain: 'Tazkiyah',
      ayahKeys: [2_009],
    }
    const direct = {
      name: 'Prohibition of Corruption on Earth',
      primaryTerms: ['do not corrupt the earth'],
      secondaryTerms: [],
      category: 'Stewardship',
      domain: 'Ethics',
      ayahKeys: [2_011],
    }

    const hits = matchWordSearch(evidenceIndex, 'corrupy', 400, [broad, direct])

    expect(hits.map((hit) => hit.ayahNumber)).toEqual([11, 9])
    expect(hits[0]!.matchLabel).toBe('Prohibition of Corruption on Earth')
    expect(spellingCorrection(hits)).toBe('corrupt')
  })

  it('targets the word behind a concept result visible highlight', () => {
    const ayahTranslation = 'those in whose hearts is deviation'
    const hearts = [
      { ...entry(3, 7, 16, 'فِي', 'in'), ayahTranslation },
      { ...entry(3, 7, 17, 'قُلُوبِهِمْ', 'their hearts'), ayahTranslation },
      { ...entry(3, 7, 18, 'زَيْغٌ', 'is deviation'), ayahTranslation },
    ]
    const concept = {
      name: 'Diseases of the Heart',
      primaryTerms: ['corrupt heart'],
      secondaryTerms: [],
      category: 'Heart and Soul',
      domain: 'Tazkiyah',
      ayahKeys: [3_007],
    }

    const [hit] = matchWordSearch(hearts, 'corrupt', 400, [concept])

    expect(hit?.position).toBe(17)
    expect(hit?.translation).toBe('their hearts')
    expect(
      englishTranslationHighlightSpans(
        hit!.ayahTranslation,
        'corrupt',
        hit!.translation,
        hit!.matchLabel ?? '',
        hit!.matchTerms,
      ).some((span) => span.highlighted && span.text.toLowerCase() === 'hearts'),
    ).toBe(true)
  })

  it('targets Fire from concept vocabulary but never the substring in firewood', () => {
    const verses = [
      entry(32, 20, 1, 'عَذَابَ', 'the punishment'),
      entry(32, 20, 2, 'ٱلنَّارِ', 'the Fire'),
      entry(90, 20, 1, 'عَلَيْهِمْ', 'Over them'),
      entry(90, 20, 2, 'نَارٌ', 'Fire'),
      entry(111, 4, 1, 'حَمَّالَةَ', 'the carrier'),
      entry(111, 4, 2, 'ٱلْحَطَبِ', 'of firewood'),
    ]
    const concepts = [
      {
        name: 'Punishments of Hell',
        primaryTerms: ['hell punishment'],
        secondaryTerms: ['fire punishment'],
        category: 'Afterlife',
        domain: 'Aqeedah',
        ayahKeys: [32_020],
      },
      {
        name: 'Description of Hellfire',
        primaryTerms: ['hellfire', 'blazing fire'],
        secondaryTerms: ['fire of hell'],
        category: 'Afterlife',
        domain: 'Aqeedah',
        ayahKeys: [90_020],
      },
      {
        name: 'People of the Fire',
        primaryTerms: ['people of hell'],
        secondaryTerms: ['dwellers of fire'],
        category: 'Afterlife',
        domain: 'Aqeedah',
        ayahKeys: [111_004],
      },
    ]
    const glossOnly = {
      arabic: false,
      wordGloss: true,
      transliteration: false,
      verseTranslation: false,
    }

    const hits = matchWordSearch(verses, 'hell', 400, concepts, new Map(), glossOnly)
    const punishmentAndFire = hits.find((hit) => hit.surahId === 32)!
    const fire = hits.find((hit) => hit.surahId === 90)!
    const firewood = hits.find((hit) => hit.surahId === 111)!

    expect(punishmentAndFire.targetPositions).toEqual([1, 2])
    expect(fire.position).toBe(2)
    expect(fire.targetPositions).toEqual([2])
    expect(fire.translation).toBe('Fire')
    expect(firewood.position).toBe(0)
    expect(firewood.targetPositions).toEqual([])
    expect(spellingCorrection(hits)).toBeNull()
    expect(
      englishTranslationHighlightSpans(
        'The Fire will burn the carrier of firewood',
        'hell',
        '',
        fire.matchLabel ?? '',
        fire.matchTerms,
      ).filter((span) => span.highlighted).map((span) => span.text),
    ).toEqual(['Fire'])
    expect(
      englishTranslationHighlightSpans(
        firewood.displayText!,
        'hell',
        '',
        firewood.matchLabel ?? '',
        firewood.matchTerms,
      ).some((span) => span.highlighted),
    ).toBe(false)
    expect(searchHitHighlightSpans(firewood, 'hell'))
      .toEqual([{ text: firewood.displayText, highlighted: true }])
    expect(searchHitHighlightSpans({ ...firewood, displayText: '' }, 'hell'))
      .toEqual([{ text: firewood.matchReason, highlighted: true }])
  })

  it('keeps a rooted phrase on one visible animation target', () => {
    const rooted = [
      { ...entry(3, 17, 1, 'ٱلصَّـٰبِرِينَ', 'The patient'), root: 'صبر' },
      { ...entry(3, 17, 2, 'وَٱلصَّـٰدِقِينَ', 'and the truthful'), root: 'صدق' },
      { ...entry(3, 17, 3, 'وَٱلۡقَٰنِتِينَ', 'and the obedient'), root: 'قنت' },
      { ...entry(19, 65, 7, 'وَٱصۡطَبِرۡ', 'and be constant'), root: 'صبر' },
    ]

    const hit = matchWordSearch(rooted, 'constsnt').find(({ surahId }) => surahId === 3)!
    const highlighted = englishTranslationHighlightSpans(
      hit.displayText!,
      'constsnt',
      hit.translation,
      hit.matchLabel ?? '',
      hit.matchTerms,
    ).filter(({ highlighted }) => highlighted).map(({ text }) => text)

    expect(hit.targetPositions).toEqual([1])
    expect(highlighted).toEqual(['The patient'])
  })

  it('targets a nearby visible gloss for a translation-only auxiliary', () => {
    const cases: Array<[WordSearchIndexEntry[], number]> = [
      [[
        { ...entry(2, 17, 16, 'فِي', '(so) not'), ayahTranslation: 'they could not see' },
        { ...entry(2, 17, 17, 'يُبْصِرُونَ', '(do) they see'), ayahTranslation: 'they could not see' },
      ], 17],
      [[
        { ...entry(2, 20, 16, 'ٱللَّهُ', 'Allah'), ayahTranslation: 'He could have taken away their hearing' },
        { ...entry(2, 20, 17, 'لَذَهَبَ', 'He would certainly have taken away'), ayahTranslation: 'He could have taken away their hearing' },
      ], 17],
      [[
        { ...entry(2, 71, 23, 'كَادُواْ', 'they were near'), ayahTranslation: 'they could hardly do it' },
        { ...entry(2, 71, 24, 'يَفۡعَلُونَ', '(to) doing (it)'), ayahTranslation: 'they could hardly do it' },
      ], 24],
      [[
        { ...entry(3, 80, 1, 'وَلَا', 'And not'), ayahTranslation: 'Nor could he order you' },
        { ...entry(3, 80, 2, 'يَأۡمُرَكُمۡ', 'he will order you'), ayahTranslation: 'Nor could he order you' },
      ], 2],
    ]

    for (const [auxiliary, expectedPosition] of cases) {
      expect(matchWordSearch(auxiliary, 'could')[0]?.position).toBe(expectedPosition)
    }
  })

  it('never falls through a translator addition into indeed', () => {
    const ayahTranslation =
      'O my father, indeed I fear a punishment, so you would be a companion [in Hellfire]'
    const ayah = [
      { ...entry(19, 45, 1, 'يَـٰٓأَبَتِ', 'O my father'), ayahTranslation },
      { ...entry(19, 45, 2, 'إِنِّيٓ', 'Indeed, I'), ayahTranslation },
      { ...entry(19, 45, 3, 'أَخَافُ', '[I] fear'), ayahTranslation },
      { ...entry(19, 45, 4, 'وَلِيّٗا', 'a friend'), ayahTranslation },
    ]

    const [hit] = matchWordSearch(ayah, 'hell')

    expect(hit?.position).toBe(0)
    expect(hit?.translation).toBe('')
  })

  it('aligns glosses by bounded words and inflections, never substrings', () => {
    expect(glossAlignmentRelevance('Indeed, I', 'in')).toBe(0)
    expect(glossAlignmentRelevance('their hearts', 'heart')).toBeGreaterThan(0)
    expect(glossAlignmentRelevance('(do) they see', 'see')).toBeGreaterThan(0)
    expect(glossAlignmentRelevance('(to) doing (it)', 'do')).toBeGreaterThan(0)
  })

  it('keeps exact matches ahead of fuzzy neighbors', () => {
    const neighbors = [entry(1, 1, 1, 'قَالَ', 'lone'), entry(2, 1, 1, 'حُبّ', 'love')]
    expect(matchWordSearch(neighbors, 'love', 1).map((h) => h.translation)).toEqual(['love'])
  })

  it('rejects short queries', () => {
    expect(matchWordSearch(index, 'a')).toEqual([])
    expect(isWordSearchQuery('a')).toBe(false)
    expect(isWordSearchQuery('ab')).toBe(true)
  })

  it('async match equals sync and stops early when cancelled mid-scan', async () => {
    const sync = matchWordSearch(index, 'merciful')
    expect(await matchWordSearchAsync(index, 'merciful')).toEqual(sync)

    const big: WordSearchIndexEntry[] = []
    for (let i = 0; i < 9_000; i++) {
      big.push(entry(1, 1, i + 1, 'و', 'and', 'wa'))
    }
    // Plant a late hit after the first yield boundary (CHUNK = 4000).
    big[5_000] = entry(2, 1, 1, 'ر', 'merciful', 'rahim')
    let yielded = false
    const hits = await matchWordSearchAsync(big, 'merciful', 400, () => {
      if (!yielded) {
        yielded = true
        return false
      }
      return true
    })
    // Cancelled at the second yield — never reaches the planted hit.
    expect(hits.some((h) => h.translation === 'merciful')).toBe(false)
    expect(await matchWordSearchAsync(index, 'mercifl')).toEqual(
      matchWordSearch(index, 'mercifl'),
    )
  })
})

describe('sectionWordSearchHits', () => {
  it('truncates until expanded', () => {
    const hits: WordSearchHit[] = Array.from({ length: 5 }, (_, i) => ({
      surahId: 2,
      ayahNumber: i + 1,
      position: 1,
      arabic: 'و',
      translation: 'and',
      transliteration: 'wa',
      ayahText: 'و',
      ayahTranslation: '',
      surahNameTransliteration: 'Al-Baqarah',
      surahNameArabic: 'البقرة',
    }))
    const collapsed = sectionWordSearchHits(hits, new Set(), 3)
    expect(collapsed).toHaveLength(1)
    expect(collapsed[0]!.hits).toHaveLength(3)
    expect(collapsed[0]!.totalCount).toBe(5)
    expect(collapsed[0]!.hiddenCount).toBe(2)

    const expanded = sectionWordSearchHits(hits, new Set([2]), 3)
    expect(expanded[0]!.hits).toHaveLength(5)
    expect(expanded[0]!.hiddenCount).toBe(0)
  })
})

describe('ayahHighlightSpans', () => {
  it('marks the word at position', () => {
    const text = 'بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ'
    const spans = ayahHighlightSpans(text, 3, 'ٱلرَّحۡمَٰنِ')
    expect(spans.filter((s) => s.highlighted).map((s) => s.text)).toEqual([
      'ٱلرَّحۡمَٰنِ',
    ])
    expect(spans.map((s) => s.text).join('')).toBe(text)
  })
})

describe('englishTranslationHighlightSpans', () => {
  it('prefers the typed query in the ayah translation', () => {
    const ayah =
      'In the name of Allah, the Entirely Merciful, the Especially Merciful.'
    const spans = englishTranslationHighlightSpans(
      ayah,
      'Merciful',
      'the Most Merciful',
    )
    expect(spans.filter((s) => s.highlighted).map((s) => s.text)).toEqual([
      'Merciful',
      'Merciful',
    ])
    expect(spans.map((s) => s.text).join('')).toBe(ayah)
  })

  it('falls back to a gloss token when the query is Arabic', () => {
    const ayah = 'And He is the Oft-Returning, the Merciful.'
    const spans = englishTranslationHighlightSpans(
      ayah,
      'التواب',
      '(is) the Oft-returning (to mercy)',
    )
    expect(
      spans.some(
        (s) => s.highlighted && s.text.toLowerCase() === 'oft-returning',
      ),
    ).toBe(true)
  })

  it('chooses the word that won typo fallback instead of a function word', () => {
    const spans = englishTranslationHighlightSpans(
      'And the companions of Paradise will call out',
      'calp',
      'And they will call out',
    )
    expect(spans.filter((span) => span.highlighted).map((span) => span.text)).toEqual([
      'call',
    ])
    expect(
      englishTranslationHighlightSpans(
        'their inscription was guidance',
        'calp',
        '(was) calmed',
      ).some((span) => span.highlighted),
    ).toBe(false)
    expect(
      englishTranslationHighlightSpans('They will answer', 'calp', 'will').some(
        (span) => span.highlighted,
      ),
    ).toBe(false)
  })

  it('uses every visible related concept word for semantic results', () => {
    const spans = englishTranslationHighlightSpans(
      'Peace and reconciliation brought tranquility and stillness.',
      'calm',
      '',
      'Peace and Reconciliation',
      ['tranquility', 'stillness'],
    )
    expect(spans.filter((span) => span.highlighted).map((span) => span.text)).toEqual([
      'Peace',
      'reconciliation',
      'tranquility',
      'stillness',
    ])
    expect(spans.some((span) => !span.highlighted && span.text.includes('and'))).toBe(true)
  })

  it('windows the snippet around a mid-ayah match', () => {
    const lead = Array.from({ length: 40 }, (_, i) => `w${i + 1}`).join(' ')
    const ayah = `${lead} resting place more words after that keep going`
    const spans = englishTranslationHighlightSpans(ayah, 'rest', 'a resting place')
    const text = spans.map((s) => s.text).join('')
    expect(text.toLowerCase()).toContain('resting')
    expect(
      spans.some((s) => s.highlighted && s.text.toLowerCase().startsWith('rest')),
    ).toBe(true)
    expect(text.includes('w1 ')).toBe(false)
  })
})

describe('matchWordSearch gloss-line fallback', () => {
  it('uses same-ayah glosses when SI translation lacks the query', () => {
    const si = '[He] who made for you the earth a bed [spread out]'
    const entries = [
      entry(2, 22, 4, 'ٱلۡأَرۡضَ', 'the earth', '', 'ٱلۡأَرۡضَ'),
      entry(2, 22, 5, 'فِرَٰشٗا', 'a resting place', '', 'فِرَٰشٗا'),
      entry(2, 22, 6, 'وَٱلسَّمَآءَ', 'and the sky', '', 'وَٱلسَّمَآءَ'),
    ].map((e) => ({ ...e, ayahTranslation: si }))
    const hits = matchWordSearch(entries, 'rest')
    expect(hits).toHaveLength(1)
    expect(hits[0]!.displayText!.toLowerCase()).toContain('resting')
    expect(hits[0]!.displayText).toContain('the earth')
    expect(hits[0]!.displayText).toContain('and the sky')
    const spans = englishTranslationHighlightSpans(
      hits[0]!.displayText!,
      'rest',
      hits[0]!.translation,
    )
    expect(
      spans.some((s) => s.highlighted && s.text.toLowerCase().startsWith('rest')),
    ).toBe(true)
  })

  it('coalesces adjacent shared phrase copies in the preview', () => {
    const entries = [
      entry(25, 70, 1, 'إِلَّا', 'Except'),
      entry(25, 70, 6, 'وَعَمِلَ', 'righteous deeds'),
      entry(25, 70, 7, 'صَٰلِحٗا', 'righteous deeds'),
      entry(25, 70, 9, 'يُبَدِّلُ', 'Allah will replace'),
      entry(25, 70, 10, 'ٱللَّهُ', 'Allah will replace'),
      entry(25, 70, 11, 'سَيِّـَٔاتِهِمۡ', 'their evil deeds'),
      entry(25, 70, 12, 'سَلَـٰمٰا', 'Peace'),
      entry(25, 70, 13, 'سَلَـٰمٰا', 'Peace'),
    ]
    expect(sameAyahGlossLine(entries, 2)).toBe(
      'Except righteous deeds Allah will replace their evil deeds Peace Peace',
    )
  })
})

describe('windowAroundMatch', () => {
  it('keeps neighbors and adds ellipsis', () => {
    const text = 'one two three four five six seven eight nine ten eleven twelve'
    expect(windowAroundMatch(text, 'seven', 2, 2)).toBe(
      '…five six seven eight nine…',
    )
  })
})

describe('shouldRunWordSearch / parseAyahReference', () => {
  it('skips ayah references', () => {
    expect(shouldRunWordSearch('2:255')).toBe(false)
    expect(parseAyahReference('2:255')).toEqual({ surah: 2, ayah: 255 })
    expect(shouldRunWordSearch('mercy')).toBe(true)
  })
})

describe('filterSurahs', () => {
  const surahs = [
    {
      id: 1,
      nameArabic: 'الفاتحة',
      nameTransliteration: 'Al-Fatihah',
      nameTranslation: 'The Opener',
      ayahCount: 7,
    },
    {
      id: 2,
      nameArabic: 'البقرة',
      nameTransliteration: 'Al-Baqarah',
      nameTranslation: 'The Cow',
      ayahCount: 286,
    },
  ]

  it('matches names and references', () => {
    expect(filterSurahs(surahs, 'baqara').surahs.map((s) => s.id)).toEqual([2])
    expect(filterSurahs(surahs, 'baqrah').surahs.map((s) => s.id)).toEqual([2])
    expect(filterSurahs(surahs, 'opner').surahs.map((s) => s.id)).toEqual([1])
    expect(filterSurahs(surahs, '"baqrah"').surahs).toEqual([])
    expect(filterSurahs(surahs, '2:255')).toEqual({
      surahs: [surahs[1]],
      ayahTarget: 255,
    })
  })
})

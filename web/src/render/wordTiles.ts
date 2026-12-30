import type { Word } from '../data/models'

/** One tile of the word-by-word row: a written word, and the slots it covers. */
export interface WordTile {
  slots: Word[]
  word: Word
}

/**
 * Each slot's tile, or null where the word before covers it. A word that covers
 * two slots (ad-Duri's 40:26 وَأَن for أَوۡ أَن) carries the English of both
 * (Android `wordTiles`).
 */
export function wordTiles(words: Word[]): Array<WordTile | null> {
  return words.map((word, index) => {
    if (index > 0 && !word.arabic) return null
    let end = index + 1
    while (end < words.length && !words[end]!.arabic) end++
    const slots = words.slice(index, end)
    if (slots.length === 1) return { slots, word }
    const joined = (line: 'translation' | 'transliteration') => slots.map((slot) => slot[line]).filter(Boolean).join(' ')
    return { slots, word: { ...word, translation: joined('translation'), transliteration: joined('transliteration') } }
  })
}

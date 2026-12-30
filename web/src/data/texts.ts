/** Every downloadable translation and tafsir at once, and what the reader has asked for — Android `Translation.kt`. */
import type { Settings } from './settings'
import type { QfTextCache } from './qfText'
import { tafsirOf, type TafsirPlace } from './tafsir'
import { translationOf } from './translations'
import { TAFSIR_SOURCES, tafsirSource, type TafsirEdition } from '../shared/Tafsir'
import { TRANSLATION_SOURCES, translationSource, type TranslationEdition } from '../shared/Translation'

type Choice = Pick<Settings, 'translationEdition' | 'tafsirEnabled' | 'tafsirEdition' | 'keptTexts'>

/** Whether the reader has asked for the work Quran Foundation numbers [id]: nothing else is downloaded. */
export const wantsText = (choice: Choice, id: number): boolean =>
  choice.keptTexts.includes(id) || translationSource(choice.translationEdition).resourceId === id ||
  (choice.tafsirEnabled && tafsirSource(choice.tafsirEdition).resourceId === id)

const kept = (choice: Choice, id: number) => ({ keptTexts: [...new Set([...choice.keptTexts, id])] })

/** Reads the verses in [edition], and keeps it by when another is chosen after it. */
export const translationChoice = (choice: Choice, edition: TranslationEdition): Partial<Settings> => ({
  showTranslation: true,
  translationEdition: edition,
  ...(edition === 'saheeh' ? null : kept(choice, translationSource(edition).resourceId)),
})

/** Puts [edition] under the verses, and keeps it by when another is chosen after it. */
export const tafsirChoice = (choice: Choice, edition: TafsirEdition): Partial<Settings> => ({
  tafsirEnabled: true,
  tafsirEdition: edition,
  ...kept(choice, tafsirSource(edition).resourceId),
})

export const keepText = (choice: Choice, id: number): Partial<Settings> => kept(choice, id)

/** Once that work is deleted: a chosen translation gives way to the app's own, a tafsir in use is put away. */
export const withoutText = (choice: Choice, id: number): Partial<Settings> => ({
  keptTexts: choice.keptTexts.filter((kept) => kept !== id),
  translationEdition: translationSource(choice.translationEdition).resourceId === id ? 'saheeh' : choice.translationEdition,
  tafsirEnabled: choice.tafsirEnabled && tafsirSource(choice.tafsirEdition).resourceId !== id,
})

/** The translations at hand: the app's own and those the reader has asked for. */
export const translationsKept = (choice: Choice) =>
  TRANSLATION_SOURCES.filter(({ edition, resourceId }) => edition === 'saheeh' || wantsText(choice, resourceId))

/** Settings' one line on what is read beside the verses. */
export const textsSummary = (choice: Choice): string =>
  translationSource(choice.translationEdition).name + (choice.tafsirEnabled ? ` · ${tafsirSource(choice.tafsirEdition).scholar}` : '')

const all: [number, QfTextCache][] = [
  ...TAFSIR_SOURCES.map(({ edition, resourceId }): [number, QfTextCache] => [resourceId, tafsirOf(edition)]),
  ...TRANSLATION_SOURCES.slice(1).map(({ edition, resourceId }): [number, QfTextCache] => [resourceId, translationOf(edition)!]),
]

export const texts = {
  subscribe: (listener: () => void) => { for (const [, cache] of all) cache.subscribe(listener) },
  restore: (choice: Choice) => { for (const [id, cache] of all) void cache.restore(wantsText(choice, id)) },
  refreshIfNeeded: (choice: Choice) => { for (const [id, cache] of all) void cache.refreshIfNeeded(wantsText(choice, id)) },
  /** The reader has come to [place]: the tafsirs still on their way read around it. */
  near: (choice: Choice, place: TafsirPlace | null) => {
    for (const { edition, resourceId } of TAFSIR_SOURCES) void tafsirOf(edition).near(wantsText(choice, resourceId) ? place : null)
  },
  clear: () => { for (const [, cache] of all) void cache.clear() },
}

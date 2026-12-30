/** What Customize offers and what follows from it. The rules both apps share are `CustomizePolicy.kt`, from Kotlin/JS. */
import * as shared from '@bq/shared'
import type { ReadingLayout, ReadingMode, Settings } from './settings'
import type { WordSearchSources } from '../shared/WordSearch'

/** A printed leaf is one book in one language, never bilingual. */
export const MUSHAF_VIEW_MODES = shared.SETTINGS_MUSHAF_VIEW_MODES.get() as ReadingMode[]

/** Navigation preferences cannot change a kept leaf's ink or paper. */
export function readingAppearanceKey(settings: Settings): string {
  return JSON.stringify({ ...settings, lastSurah: 0, lastAyah: 0 })
}

/** Bilingual has no printed leaf, so entering mushaf from it lands on Arabic. */
export function applyReadingLayout(
  settings: Settings,
  layout: ReadingLayout,
): Partial<Settings> {
  const readingMode = shared.customizeModeForLayout(settings.readingMode, layout) as ReadingMode
  return readingMode === settings.readingMode ? { readingLayout: layout } : { readingLayout: layout, readingMode }
}

export function applyReadingMode(
  mode: ReadingMode,
  settings?: Pick<Settings, 'showWordGloss' | 'showTranslation'>,
): Partial<Settings> {
  if (
    mode === 'arabic_english' &&
    settings &&
    !settings.showWordGloss &&
    !settings.showTranslation
  ) {
    return { readingMode: mode, showWordGloss: true }
  }
  return { readingMode: mode }
}

/** Turning word-by-word off in Both returns View to Arabic only. */
export function applyWordGloss(
  settings: Pick<Settings, 'readingMode'>,
  showWordGloss: boolean,
): Partial<Settings> {
  if (!showWordGloss && settings.readingMode === 'arabic_english') {
    return { showWordGloss: false, readingMode: 'arabic_only' }
  }
  return { showWordGloss }
}

/** Turning ayah translation off with word-by-word already off returns View to Arabic only. */
export function applyAyahTranslation(
  settings: Pick<Settings, 'readingMode' | 'showWordGloss'>,
  showTranslation: boolean,
): Partial<Settings> {
  if (!showTranslation && !settings.showWordGloss && settings.readingMode === 'arabic_english') {
    return { showTranslation: false, readingMode: 'arabic_only' }
  }
  return { showTranslation }
}

/** Printed mushaf has no annotation margin, no ayah rail and no size dial. */
export function showsScrollChrome(layout: ReadingLayout): boolean {
  return shared.customizeShowsScrollChrome(layout)
}

/** The faded leaf only shows a sample ḥāshiya on a scroll page with notes on. */
export function showsPreviewAnnotation(layout: ReadingLayout, annotationsEnabled: boolean): boolean {
  return shared.customizeShowsPreviewAnnotation(layout, annotationsEnabled)
}

/**
 * Verse-mark script is offered wherever Western digits are a real option:
 * every scroll view, and the English leaf. The Arabic leaf's marks are drawn
 * by the page face and cannot be restyled.
 */
export function showsVerseNumberChrome(layout: ReadingLayout, mode: ReadingMode): boolean {
  return shared.customizeShowsVerseNumberChrome(layout, mode)
}

/** Only the English leaf asks which English to set (Android CustomizeScreen). */
export function showsEnglishLeafChrome(layout: ReadingLayout, mode: ReadingMode): boolean {
  return layout === 'mushaf' && mode === 'english_only'
}

/** Word gloss lives under Arabic tiles — only the bilingual scroll view. */
export function showsWordGlossChrome(mode: ReadingMode): boolean {
  return shared.customizeShowsWordGlossChrome('scroll', mode)
}

/**
 * Whether each Arabic word stands in its own tile, over its meaning (and its
 * transliteration, when that is on). With word-by-word off the verse is one
 * flowing line, exactly as in the Arabic view (Android `wordTiles`).
 */
export function showsWordTiles(mode: ReadingMode, showWordGloss: boolean): boolean {
  return showsWordGlossChrome(mode) && showWordGloss
}

/** Search uses the selected layout's English: the timed word gloss on the
 * Scroll, the flowing verse translation on the Mushaf leaf. */
export function wordSearchSources(layout: ReadingLayout = 'scroll'): WordSearchSources {
  return shared.customizeSearchSources(layout)
}

/** The choices in one line, for the row that leads to them. */
export function customizeSummary(settings: Settings): string {
  return shared.customizeSummaryLine(
    settings.readingLayout, settings.readingMode, settings.verseNumberScript, settings.themeMode,
  )
}

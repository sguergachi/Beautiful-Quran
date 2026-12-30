import * as shared from '@bq/shared'
import { TAFSIR_SOURCES } from '../shared/Tafsir'
import { TRANSLATION_SOURCES } from '../shared/Translation'
import type { BrushCircleStyle } from '../ui/kit/brushMark'
import { BRUSH_CIRCLE_STYLE_IDS } from '../ui/kit/brushMark'

/** Whose English the verse translation is; `shared/Translation.ts` says what each is. The first is bundled. */
export type TranslationEdition = 'saheeh' | 'abdel_haleem' | 'hilali_khan' | 'maududi' | 'pickthall' | 'taqi_usmani' | 'yusuf_ali'

/** Whose commentary is read; `shared/Tafsir.ts` says what each is. */
export type TafsirEdition = 'ibn_kathir' | 'mufti_shafi' | 'wahiduddin_khan'
export type ThemeMode = 'system' | 'light' | 'dark' | 'royal_green'
export type ReadingMode = 'arabic_english' | 'english_only' | 'arabic_only'
/** Android `ReadingLayout`. A printed leaf, or the scrolling chapter. */
export type ReadingLayout = 'scroll' | 'mushaf'
/** 'spread' is the experimental two-page book. It was 'facing' while it was the default, which every
 * reader has saved, so only the new value counts as having chosen it. */
export type PagePresentation = 'single' | 'spread'
export type VerseNumberScript = 'arabic' | 'english'
export type PageNumberScript = 'both' | 'arabic' | 'english'
export type AyahSelectorSide = 'left' | 'right'
/** Android `EnglishLeafText`: what the English Mushaf leaf prints. */
export type EnglishLeafText = 'translation' | 'gloss'

/** Percent. The print elongates letters to fill a line; this is the web's stand-in. */
export type MushafGlyphWiden = 0 | 4 | 6 | 8
export const MUSHAF_GLYPH_WIDENS: MushafGlyphWiden[] = [0, 4, 6, 8]

/** The pause that lasts as long as the verse's translation takes to read. */
export const VERSE_GAP_AUTO: number = shared.SETTINGS_VERSE_GAP_AUTO.get()
/** Seconds of silence after each verse (Settings → Playback). Android parity. */
export const VERSE_GAP_CHOICES = [0, 1, 2, 3, 5, VERSE_GAP_AUTO]
export const MAX_VERSE_GAP_SECONDS: number = shared.SETTINGS_MAX_VERSE_GAP_SECONDS.get()
export const VERSE_NUMBER_SCRIPTS = shared.SETTINGS_VERSE_NUMBER_SCRIPTS.get() as VerseNumberScript[]
export const PAGE_NUMBER_SCRIPTS = shared.SETTINGS_PAGE_NUMBER_SCRIPTS.get() as PageNumberScript[]
export const READING_MODES = shared.SETTINGS_READING_MODES.get() as ReadingMode[]
export type { BrushCircleStyle }

/** Match Android SettingsScreen: 0.8f..1.6f with 8 intervals (9 snap points). */
export const FONT_SCALE_MIN = 0.8
export const FONT_SCALE_MAX = 1.6
export const FONT_SCALE_STEPS = 8
export const FONT_SCALE_STEP = (FONT_SCALE_MAX - FONT_SCALE_MIN) / FONT_SCALE_STEPS

/** Whether any pause is chosen, the automatic one included. */
export function pausesBetweenVerses(settings: Pick<Settings, 'verseGapSeconds'>): boolean {
  return settings.verseGapSeconds !== 0
}

/** Snap [scale] to the nearest stop, then move [deltaStops] (±1 for the A glyphs). */
export function nudgeFontScale(scale: number, deltaStops: number): number {
  const current = Math.round((scale - FONT_SCALE_MIN) / FONT_SCALE_STEP)
  const next = Math.min(FONT_SCALE_STEPS, Math.max(0, current + deltaStops))
  return FONT_SCALE_MIN + next * FONT_SCALE_STEP
}

export interface Settings {
  reciterId: number
  /** Voices kept on Settings; Android starts with its original seven. */
  favoriteReciterIds: number[]
  /** Chapters held at the top of Chapters, on the green band (Android parity). */
  pinnedSurahIds: number[]
  fontScale: number
  readingMode: ReadingMode
  readingLayout: ReadingLayout
  /** Facing pages on larger screens, or one enlarged page. */
  pagePresentation: PagePresentation
  verseNumberScript: VerseNumberScript
  pageNumberScript: PageNumberScript
  showWordGloss: boolean
  showTransliteration: boolean
  showTranslation: boolean
  /** What [showTranslation] and the tafsir page show; the English Mushaf stays Saheeh International. */
  translationEdition: TranslationEdition
  /** Android `englishLeafText`: the English Mushaf leaf's text source. */
  englishLeafText: EnglishLeafText
  /**
   * Android `annotationsEnabled`: verse notes and their entry gesture.
   * Off hides them; stored writing is never deleted.
   */
  annotationsEnabled: boolean
  /** Android `tafsirEnabled`: [tafsirEdition] under the verses it explains. */
  tafsirEnabled: boolean
  tafsirEdition: TafsirEdition
  /** Quran Foundation ids of the translations and tafsirs asked for besides the ones in use. */
  keptTexts: number[]
  /** Paper page-turn and cover-open sound effects, on until the reader turns them off. */
  soundEffectsEnabled: boolean
  themeMode: ThemeMode
  ayahSelectorSide: AyahSelectorSide
  /** Continue Listening — last verse actually recited (not mere open/scroll).
   * Reading never moves it; where each chapter was left is kept apart, in
   * data/chapterPlaces.ts. */
  lastSurah: number
  lastAyah: number
  playbackSpeed: number
  /** Silence after each verse before the next begins, in seconds. 0 is none. */
  verseGapSeconds: number
  /** When a chapter's recitation plays out, the next one in the book starts. */
  autoplayNextChapter: boolean
  /** Repeating a whole chapter opens with the basmalah only the first time round. */
  skipRepeatedBasmalah: boolean
  /** Reveals developer tools (e.g. the Ornaments Lab). Off by default. */
  developerMode: boolean
  /**
   * Android `educationGuidesEnabled`: developer-only gate for the contextual
   * feature lessons, off until their visual language is approved for readers.
   * Enabling rearms every lesson.
   */
  educationGuidesEnabled: boolean
  /**
   * Use Gapless-5 (HTML5 + Web Audio) for verse joins. On by default; the
   * developer toggle can fall back to dual-`<audio>` handoff for A/B.
   */
  gapless5Playback: boolean
  /**
   * Mushaf: the most a loose line's letters may be widened, in percent,
   * before space is added between its words. 0 turns widening off.
   */
  mushafGlyphWiden: MushafGlyphWiden
  /** Developer-only: ink-brush circle style around selected enums. */
  brushCircleStyle: BrushCircleStyle
}

/** Settings only the web has, and what a new reader gets for them. */
const WEB_DEFAULTS = {
  pagePresentation: 'single',
  playbackSpeed: 1,
  gapless5Playback: true,
  mushafGlyphWiden: 6,
} as const satisfies Partial<Settings>

/** The rest start as they do on Android: `Settings.kt`, from Kotlin/JS. */
const DEFAULTS: Settings = {
  ...(shared.settingsDefaults() as Omit<Settings, keyof typeof WEB_DEFAULTS>),
  ...WEB_DEFAULTS,
}

function clampBrushStyle(value: unknown): BrushCircleStyle {
  return typeof value === 'string' &&
    (BRUSH_CIRCLE_STYLE_IDS as string[]).includes(value)
    ? (value as BrushCircleStyle)
    : DEFAULTS.brushCircleStyle
}

const KEY = 'beautiful-quran-settings'

/** The web's retired default; not one of Android's stops. */
const RETIRED_DEFAULT_FONT_SCALE = 0.95

function clampFontScale(value: unknown): number {
  const raw = typeof value === 'number' && Number.isFinite(value) ? value : DEFAULTS.fontScale
  // Every reader was saved at the old 0.95 default whether or not they touched
  // the dial; it is not a stop, so it lands on Android's 1.0 default.
  const n = Math.abs(raw - RETIRED_DEFAULT_FONT_SCALE) < 1e-6 ? DEFAULTS.fontScale : raw
  return Math.min(FONT_SCALE_MAX, Math.max(FONT_SCALE_MIN, n))
}

/** Whole seconds 0..[MAX_VERSE_GAP_SECONDS], or [VERSE_GAP_AUTO]; anything else is no gap. */
function clampVerseGap(value: unknown): number {
  if (typeof value !== 'number' || !Number.isFinite(value)) return DEFAULTS.verseGapSeconds
  if (value === VERSE_GAP_AUTO) return VERSE_GAP_AUTO
  return Math.min(MAX_VERSE_GAP_SECONDS, Math.max(0, Math.round(value)))
}

/** A stored id list, unique positive integers only; a broken list falls back. */
function cleanIds(value: unknown, fallback: number[]): number[] {
  return Array.isArray(value)
    ? [...new Set(value.filter((id) => Number.isInteger(id) && id > 0))]
    : [...fallback]
}

/**
 * Choose a voice. On the web it is starred too: there is no star to tap here
 * (Android's Reciters page has one, and there choosing is not starring).
 */
export function reciterChoice(
  settings: Pick<Settings, 'favoriteReciterIds'>,
  reciterId: number,
): Pick<Settings, 'reciterId' | 'favoriteReciterIds'> {
  return { reciterId, favoriteReciterIds: [...new Set([...settings.favoriteReciterIds, reciterId])] }
}

/** Pin a chapter at the foot of the band, or unpin it. */
export function pinnedChoice(
  settings: Pick<Settings, 'pinnedSurahIds'>,
  surahId: number,
): Pick<Settings, 'pinnedSurahIds'> {
  return { pinnedSurahIds: shared.settingsTogglePinned(settings.pinnedSurahIds, surahId) }
}

export function normalizeSettings(partial: Partial<Settings> = {}): Settings {
  // Drop the retired single reading place: each chapter keeps its own now
  // (data/chapterPlaces.ts), so a stored lastRead* must not survive a load.
  const clean = { ...partial } as Record<string, unknown>
  delete clean.lastReadSurah
  delete clean.lastReadAyah
  // Retired developer A/B (Android removed `colorSystem` too).
  delete clean.colorSystem
  // Android retired its Chapters bookmark experiment (homeBookmarkStyle):
  // the top-bound ribbon is the one entry, so the stored choice goes too.
  delete clean.homeBookmarkStyle
  const developerMode = Boolean(partial.developerMode ?? DEFAULTS.developerMode)
  return {
    ...DEFAULTS,
    ...(clean as Partial<Settings>),
    favoriteReciterIds: cleanIds(partial.favoriteReciterIds, DEFAULTS.favoriteReciterIds),
    pinnedSurahIds: cleanIds(partial.pinnedSurahIds, DEFAULTS.pinnedSurahIds),
    fontScale: clampFontScale(partial.fontScale ?? DEFAULTS.fontScale),
    verseGapSeconds: clampVerseGap(partial.verseGapSeconds),
    autoplayNextChapter: partial.autoplayNextChapter === true,
    skipRepeatedBasmalah: partial.skipRepeatedBasmalah !== false,
    pagePresentation: partial.pagePresentation === 'spread' ? 'spread' : 'single',
    developerMode,
    englishLeafText: partial.englishLeafText === 'gloss' ? 'gloss' : 'translation',
    annotationsEnabled: Boolean(partial.annotationsEnabled ?? DEFAULTS.annotationsEnabled),
    tafsirEnabled: partial.tafsirEnabled === true,
    tafsirEdition: TAFSIR_SOURCES.find((source) => source.edition === partial.tafsirEdition)?.edition ?? DEFAULTS.tafsirEdition,
    translationEdition: TRANSLATION_SOURCES.find((source) => source.edition === partial.translationEdition)?.edition ?? DEFAULTS.translationEdition,
    keptTexts: cleanIds(partial.keptTexts, DEFAULTS.keptTexts),
    soundEffectsEnabled: partial.soundEffectsEnabled !== false,
    // A developer toggle. The web used to default it on and saved that for
    // every reader, so a stored `true` only counts while developer mode is on.
    educationGuidesEnabled:
      developerMode &&
      Boolean(partial.educationGuidesEnabled ?? DEFAULTS.educationGuidesEnabled),
    gapless5Playback: Boolean(
      partial.gapless5Playback ?? DEFAULTS.gapless5Playback,
    ),
    mushafGlyphWiden: MUSHAF_GLYPH_WIDENS.includes(partial.mushafGlyphWiden as MushafGlyphWiden)
      ? (partial.mushafGlyphWiden as MushafGlyphWiden)
      : DEFAULTS.mushafGlyphWiden,
    brushCircleStyle: clampBrushStyle(
      partial.brushCircleStyle ?? DEFAULTS.brushCircleStyle,
    ),
    readingMode: READING_MODES.includes(partial.readingMode as ReadingMode)
      ? (partial.readingMode as ReadingMode)
      : DEFAULTS.readingMode,
    // The web's mushaf is experimental and off: only developer mode opens it.
    readingLayout: developerMode && partial.readingLayout === 'mushaf' ? 'mushaf' : 'scroll',
    verseNumberScript: VERSE_NUMBER_SCRIPTS.includes(
      partial.verseNumberScript as VerseNumberScript,
    )
      ? (partial.verseNumberScript as VerseNumberScript)
      : DEFAULTS.verseNumberScript,
    pageNumberScript: PAGE_NUMBER_SCRIPTS.includes(
      partial.pageNumberScript as PageNumberScript,
    )
      ? (partial.pageNumberScript as PageNumberScript)
      : DEFAULTS.pageNumberScript,
  }
}

export function loadSettings(): Settings {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return normalizeSettings()
    return normalizeSettings(JSON.parse(raw) as Partial<Settings>)
  } catch {
    return normalizeSettings()
  }
}

export function saveSettings(settings: Settings): void {
  localStorage.setItem(KEY, JSON.stringify(normalizeSettings(settings)))
}

export interface Bookmark {
  surahId: number
  ayah: number
}

const BOOKMARK_KEY = 'beautiful-quran-bookmarks'

export function loadBookmarks(): Bookmark[] {
  try {
    const raw = localStorage.getItem(BOOKMARK_KEY)
    if (!raw) return []
    return JSON.parse(raw) as Bookmark[]
  } catch {
    return []
  }
}

export function saveBookmarks(bookmarks: Bookmark[]): void {
  localStorage.setItem(BOOKMARK_KEY, JSON.stringify(bookmarks))
}

export function toggleBookmark(bookmarks: Bookmark[], surahId: number, ayah: number): Bookmark[] {
  const exists = bookmarks.some((b) => b.surahId === surahId && b.ayah === ayah)
  if (exists) return bookmarks.filter((b) => !(b.surahId === surahId && b.ayah === ayah))
  return [...bookmarks, { surahId, ayah }]
}

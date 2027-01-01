package com.beautifulquran.data

import com.beautifulquran.data.model.TranslationEdition

enum class ThemeMode { SYSTEM, LIGHT, DARK, ROYAL_GREEN }

/**
 * The app's English type. Readers get [JUNICODE]; [CLASSIC] stays as the
 * developer comparison. Persisted by [code], not ordinal: code 0 was Timeless,
 * since removed, and must keep reading as the shipped face. See
 * `ui/theme/Type.kt`.
 */
enum class BookTypeface(val label: String, val code: Int) {
    CLASSIC("EB Garamond (previous)", 1),
    JUNICODE("Junicode, set as Garamond", 2),
}

/**
 * The persisted [BookTypeface]: [storedCode] when present, else the pre-enum
 * Timeless switch ([legacyTimeless], whose "on" meant the shipped face). Any
 * other code — Timeless's 0, or one from a later version — is the shipped face.
 */
fun bookTypefaceFor(storedCode: Int?, legacyTimeless: Boolean?): BookTypeface = when {
    storedCode != null -> BookTypeface.entries.firstOrNull { it.code == storedCode } ?: BookTypeface.JUNICODE
    legacyTimeless == false -> BookTypeface.CLASSIC
    else -> BookTypeface.JUNICODE
}

/**
 * The Scroll's Arabic face. Readers get [HAFS]; the others are developer
 * comparisons. Persisted by [code]; an unknown code reads as [HAFS]. Mushaf
 * leaves keep their own page faces whatever is chosen here. See
 * `ui/theme/Type.kt`.
 */
enum class ScrollArabicFace(val label: String, val code: Int) {
    HAFS("KFGQPC Hafs", 0),
    SCHEHERAZADE("Scheherazade New", 2),
    ;

    companion object {
        fun forCode(code: Int): ScrollArabicFace = entries.firstOrNull { it.code == code } ?: HAFS
    }
}

/** What flows on the sheet: Arabic with English under each word, English only, or Arabic only. */
enum class ReadingMode { ARABIC_ENGLISH, ENGLISH_ONLY, ARABIC_ONLY }

/**
 * Continuous scroll, or a printed leaf. A leaf may be set in the page's own
 * hand or in English (`domain/EnglishLeaf.kt`) — never bilingual, which is a
 * scroll idea. See `MUSHAF_VIEW_MODES`.
 */
enum class ReadingLayout { SCROLL, MUSHAF }

/** Whose commentary is read; `domain/Tafsir.kt` says what each is. */
enum class TafsirEdition { IBN_KATHIR, MUFTI_SHAFI, WAHIDUDDIN_KHAN }

/** Digit form of the trailing ﴿N﴾ / ﴾N﴿ verse mark. */
enum class VerseNumberScript { ARABIC, ENGLISH }

/**
 * Which English the leaf is set from.
 *
 * [TRANSLATION] is the published verse translation, which reads as a book but
 * uses `EnglishWordAlignment` to recover spoken ownership, including reordered
 * words. Unmatched meanings remain approximate. [GLOSS] is the word-by-word
 * crib the scrolling reader sets, stitched into a line with shared phrases
 * coalesced. The ownership map follows whichever source the reader chooses.
 *
 * A reading preference rather than a right answer, so it is the reader's.
 */
enum class EnglishLeafText { TRANSLATION, GLOSS }

/** Folio figures on a mushaf page break: one script, or both. */
enum class PageNumberScript { BOTH, ARABIC, ENGLISH }

/** Which screen edge the ayah selector rail lives on. */
enum class AyahSelectorSide { LEFT, RIGHT }

/** The original catalog stays on the main Settings leaf after upgrading. */
val DEFAULT_FAVORITE_RECITER_IDS = (1..7).toSet()

/** One-shot, dismissible lessons that teach a gesture in its own UI context. */
enum class EducationMoment(val preferenceKey: String) {
    BOOKMARK_NOTE("educationBookmarkNoteV1"),
    AYAH_RAIL("educationAyahRailV1"),
    PIN_CHAPTER("educationPinChapterV2"),
}

/**
 * Ink-brush circle variants for settings selectors. [BASELINE] is the shipped
 * mark; the rest are developer-only A/B options (see Settings → Developer).
 * Keep labels/params in lockstep with web `BrushCircleStyle` in brushMark.ts.
 */
enum class BrushCircleStyle {
    BASELINE,
    HAIRLINE,
    HEAVY,
    TIGHT,
    LOOSE,
    SHARP_NIB,
    SOFT_NIB,
    LONG_OVERSHOOT,
    CLOSED_RING,
    LIVELY,
    DRY_BRUSH,
}

/** The longest pause between verses Playback offers. */
const val MAX_VERSE_GAP_SECONDS = 5

/** The pause between verses that lasts as long as the translation takes to read. */
const val VERSE_GAP_AUTO = -1

data class Settings(
    val reciterId: Int = 1,
    val favoriteReciterIds: Set<Int> = DEFAULT_FAVORITE_RECITER_IDS,
    /** Chapters pinned atop Chapters, on the green band, in the order they were pinned. */
    val pinnedSurahIds: List<Int> = emptyList(),
    /** When a chapter ends, carry on to the next one down the Chapters page. */
    val autoplayNextChapter: Boolean = false,
    /** Silence after each verse before the next begins, in seconds; 0 is none,
     * [VERSE_GAP_AUTO] paces it by the translation. */
    val verseGapSeconds: Int = 0,
    /** Repeating a whole chapter opens with the basmalah only the first time round. */
    val skipRepeatedBasmalah: Boolean = true,
    val fontScale: Float = 1f,
    val readingMode: ReadingMode = ReadingMode.ARABIC_ENGLISH,
    val readingLayout: ReadingLayout = ReadingLayout.SCROLL,
    val verseNumberScript: VerseNumberScript = VerseNumberScript.ARABIC,
    val pageNumberScript: PageNumberScript = PageNumberScript.BOTH,
    /** Developer-selected chapter illumination, shared by both Mushaf hands. */
    val mushafBannerStyle: MushafBannerStyle = MushafBannerStyle.CARTOUCHE,
    /** Which English the mushaf's English leaf is set from. */
    val englishLeafText: EnglishLeafText = EnglishLeafText.TRANSLATION,
    val showWordGloss: Boolean = true,
    val showTransliteration: Boolean = false,
    val showTranslation: Boolean = false,
    /** What [showTranslation] and the tafsir page show. The English Mushaf is paged and aligned to SAHEEH alone. */
    val translationEdition: TranslationEdition = TranslationEdition.SAHEEH,
    /** Verse annotations — the reader's own ḥawāshī. Off hides every one and its entry
     * gesture; stored writing is never deleted. See docs/ANNOTATIONS.md. */
    val annotationsEnabled: Boolean = true,
    /** [tafsirEdition] under the verses it explains, on a scroll page. */
    val tafsirEnabled: Boolean = false,
    val tafsirEdition: TafsirEdition = TafsirEdition.IBN_KATHIR,
    /** Quran Foundation ids of the translations and tafsirs asked for besides the ones in use. */
    val keptTexts: Set<Int> = emptySet(),
    /** Page-turn and cover-open sound effects; on for every reader until turned off. */
    val soundEffectsEnabled: Boolean = true,
    /** Developer switch: top refresh-rate vote (true) or a normal-rate vote (false) while the Scroll reader follows the voice. */
    val highFrameRateInk: Boolean = true,
    /** Developer switch: slew small audio-clock corrections out of the ink clock instead of snapping to them. */
    val smoothInkClock: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val ayahSelectorSide: AyahSelectorSide = AyahSelectorSide.LEFT,
    /** Last verse recited — shared by Continue Listening and the green ribbon. */
    val lastSurah: Int = 0,
    val lastAyah: Int = 1,
    /** Unlocks the Timings Lab and the word-hold chooser. Toggled by
     *  repeatedly tapping the Settings logo; persisted so the reader can
     *  honour it. See docs/ROOT_VIEWER.md and docs/TIMINGS_LAB.md. */
    val developerModeEnabled: Boolean = false,
    /** Developer experiment: replace the reciter line with bottom quick settings. */
    val quickSettingsEnabled: Boolean = false,
    /** Opt-in to the separate AI-reviewed English prose artifact. */
    val aiEnglishAlignmentEnabled: Boolean = false,
    /** Developer A/B of the English type; readers always get [BookTypeface.JUNICODE]. */
    val bookTypeface: BookTypeface = BookTypeface.JUNICODE,
    /** Developer A/B of the Scroll's Arabic; readers always get [ScrollArabicFace.HAFS]. */
    val scrollArabicFace: ScrollArabicFace = ScrollArabicFace.HAFS,
    /** Developer-only gate for contextual feature lessons. Off until their
     * visual language is approved for readers. Enabling rearms every lesson. */
    val educationGuidesEnabled: Boolean = false,
    /** Developer-only: draw the frame-rate readout over every screen. */
    val fpsOverlayEnabled: Boolean = false,
    /** Developer-only: which ink-brush circle to paint around selected enums. */
    val brushCircleStyle: BrushCircleStyle = BrushCircleStyle.BASELINE,
) {
    /** Whether any pause is chosen, the automatic one included. */
    val pausesBetweenVerses: Boolean get() = verseGapSeconds != 0

    /** Disabling developer mode also disables this experiment, retaining its preference. */
    val useAiEnglishAlignment: Boolean
        get() = developerModeEnabled && aiEnglishAlignmentEnabled

    /** The quick-settings experiment only counts while developer mode is on. */
    val useQuickSettings: Boolean
        get() = developerModeEnabled && quickSettingsEnabled

    /** The typeface actually set: the A/B choice only counts in developer mode. */
    val activeBookTypeface: BookTypeface
        get() = if (developerModeEnabled) bookTypeface else BookTypeface.JUNICODE

    /** The Scroll's Arabic actually set: the A/B choice only counts in developer mode. */
    val activeScrollArabicFace: ScrollArabicFace
        get() = if (developerModeEnabled) scrollArabicFace else ScrollArabicFace.HAFS
}

/**
 * Choose [reciterId] as the voice. Choosing is not starring: only the star
 * changes the favourites, and the player's picker offers the playing voice
 * whether or not it is one.
 */
fun Settings.withReciter(reciterId: Int): Settings = copy(reciterId = reciterId)

/**
 * The Mushaf leaf is experimental: outside developer mode the Scroll is the
 * only layout. Persisted settings pass through here on read and update, so
 * turning developer mode off returns the app to the Scroll.
 */
fun Settings.withDeveloperOnlyMushaf(): Settings =
    if (developerModeEnabled) this else copy(readingLayout = ReadingLayout.SCROLL)

/** Pins a chapter at the foot of the band, or unpins it. */
fun Settings.togglePinned(surahId: Int): Settings = copy(
    pinnedSurahIds =
        if (surahId in pinnedSurahIds) pinnedSurahIds - surahId else pinnedSurahIds + surahId,
)

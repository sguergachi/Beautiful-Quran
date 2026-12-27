package com.beautifulquran.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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
internal fun bookTypefaceFor(storedCode: Int?, legacyTimeless: Boolean?): BookTypeface = when {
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
internal val DEFAULT_FAVORITE_RECITER_IDS = (1..7).toSet()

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
    /** Verse annotations — the reader's own ḥawāshī today, and any scholar's
     * gloss the app ships later. Off hides every annotation and its entry
     * gesture; stored writing is never deleted. See docs/ANNOTATIONS.md. */
    val annotationsEnabled: Boolean = true,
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

    /** The typeface actually set: the A/B choice only counts in developer mode. */
    val activeBookTypeface: BookTypeface
        get() = if (developerModeEnabled) bookTypeface else BookTypeface.JUNICODE

    /** The Scroll's Arabic actually set: the A/B choice only counts in developer mode. */
    val activeScrollArabicFace: ScrollArabicFace
        get() = if (developerModeEnabled) scrollArabicFace else ScrollArabicFace.HAFS
}

/** Maps a persisted ordinal back to an enum entry, falling back to [default]
 * when it no longer maps (e.g. after an entry was removed in an update). */
internal fun <E : Enum<E>> enumForOrdinal(entries: List<E>, ordinal: Int, default: E): E =
    entries.getOrNull(ordinal) ?: default

/** Reads an enum stored by ordinal, tolerating stale ordinals. */
private inline fun <reified E : Enum<E>> SharedPreferences.enum(key: String, default: E): E =
    enumForOrdinal(enumValues<E>().toList(), getInt(key, default.ordinal), default)

/** Missing means a pre-favorites install; an explicitly empty set stays empty. */
internal fun decodeFavoriteReciterIds(stored: Set<String>?): Set<Int> =
    stored?.mapNotNull(String::toIntOrNull)?.toSet() ?: DEFAULT_FAVORITE_RECITER_IDS

/**
 * What the remembered leaf figures describe.
 *
 * A well and a measure are only meaningful against the grid that produced them,
 * and the grid moves: a foot band, a running head, a fore-edge. A figure kept
 * from a build whose leaf was a different shape is worse than no figure at all —
 * it paginates the whole book against a leaf that no longer exists, and the
 * symptom is a leaf that stops a few words short of its own last line. **Bump
 * this whenever anything in `MushafGrid`, `MushafLeafBands`, the leaf's
 * fore-edge, or its reserved footer geometry changes**, and the next launch
 * measures instead of remembering.
 *
 * This is load-bearing. The app's root paginates the whole English book from
 * these figures before the reader exists, so a stamp that outlives the geometry
 * it describes hands every leaf more lines than it has and the book comes out
 * with its last lines short — the one fault this whole layout exists to remove.
 * The leaf corrects it the moment it lays out and measures something else, but
 * the reader sees the correction as pages rearranging under them.
 */
private const val LEAF_METRICS_VERSION = 7

/**
 * Choose [reciterId] as the voice. A chosen voice is always a favourite, so
 * Settings' short list never hides the reciter that is actually playing.
 */
fun Settings.withReciter(reciterId: Int): Settings =
    copy(reciterId = reciterId, favoriteReciterIds = favoriteReciterIds + reciterId)

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings

    private fun read() = Settings(
        reciterId = prefs.getInt("reciterId", 1),
        favoriteReciterIds = decodeFavoriteReciterIds(
            prefs.getStringSet("favoriteReciterIds", null),
        ),
        pinnedSurahIds = readPinnedSurahIds(
            prefs.getString("pinnedSurahOrder", null),
            prefs.getStringSet("pinnedSurahIds", null),
        ),
        autoplayNextChapter = prefs.getBoolean("autoplayNextChapter", false),
        verseGapSeconds = prefs.getInt("verseGapSeconds", 0).coerceIn(VERSE_GAP_AUTO, MAX_VERSE_GAP_SECONDS),
        skipRepeatedBasmalah = prefs.getBoolean("skipRepeatedBasmalah", true),
        fontScale = prefs.getFloat("fontScale", 1f),
        readingMode = prefs.enum("readingMode", ReadingMode.ARABIC_ENGLISH),
        readingLayout = prefs.enum("readingLayout", ReadingLayout.SCROLL),
        verseNumberScript = prefs.enum("verseNumberScript", VerseNumberScript.ARABIC),
        pageNumberScript = prefs.enum("pageNumberScript", PageNumberScript.BOTH),
        mushafBannerStyle = prefs.enum("mushafBannerStyle", MushafBannerStyle.CARTOUCHE),
        englishLeafText = prefs.enum("englishLeafText", EnglishLeafText.TRANSLATION),
        showWordGloss = prefs.getBoolean("showWordGloss", true),
        showTransliteration = prefs.getBoolean("showTransliteration", false),
        showTranslation = prefs.getBoolean("showTranslation", false),
        annotationsEnabled = prefs.getBoolean("annotationsEnabled", true),
        soundEffectsEnabled = prefs.getBoolean("soundEffectsEnabled", true),
        highFrameRateInk = prefs.getBoolean("highFrameRateInk", true),
        smoothInkClock = prefs.getBoolean("smoothInkClock", true),
        themeMode = prefs.enum("themeMode", ThemeMode.SYSTEM),
        ayahSelectorSide = prefs.enum("ayahSelectorSide", AyahSelectorSide.LEFT),
        lastSurah = prefs.getInt("lastSurah", 0),
        lastAyah = prefs.getInt("lastAyah", 1),
        developerModeEnabled = prefs.getBoolean("developerModeEnabled", false),
        aiEnglishAlignmentEnabled = prefs.getBoolean("aiEnglishAlignmentEnabled", false),
        bookTypeface = bookTypefaceFor(
            storedCode = if (prefs.contains("bookTypeface")) prefs.getInt("bookTypeface", 0) else null,
            legacyTimeless = if (prefs.contains("timelessTypographyEnabled")) {
                prefs.getBoolean("timelessTypographyEnabled", true)
            } else {
                null
            },
        ),
        scrollArabicFace = ScrollArabicFace.forCode(prefs.getInt("scrollArabicFace", ScrollArabicFace.HAFS.code)),
        educationGuidesEnabled = prefs.getBoolean("educationGuidesEnabled", false),
        fpsOverlayEnabled = prefs.getBoolean("fpsOverlayEnabled", false),
        brushCircleStyle = prefs.enum("brushCircleStyle", BrushCircleStyle.BASELINE),
    )

    /**
     * Shared Continue Listening / green-ribbon target, written on every audio
     * ayah advance. [update] rewrites every settings key per call, which is
     * needless write amplification for two frequently changing integers.
     */
    /**
     * The English leaf's well and measure, as last laid out, with the window
     * they were laid out in.
     *
     * The book is paginated by measuring a leaf ([EnglishLeafRuler]), and a leaf
     * has no size until it has been composed — so the first time the reader ever
     * opens, the book has to open on the character estimate and repaginate a
     * frame later. Only the first time. Remembering the figures means every
     * launch after it can measure the whole book before anything is opened, and
     * the reader never sees the estimate at all.
     *
     * Kept beside the settings rather than in them: they are a fact about the
     * screen, not a preference, and they change on nobody's decision. The window
     * is stored with them because a leaf on a folded phone is not the leaf on an
     * unfolded one, and a remembered figure that no longer describes the screen
     * is worse than none.
     */
    fun rememberLeafMetrics(wellPx: Float, measurePx: Float, windowWidthPx: Int, windowHeightPx: Int) {
        if (wellPx <= 0f || measurePx <= 0f) return
        prefs.edit {
            putFloat("leafWellPx", wellPx)
            putFloat("leafMeasurePx", measurePx)
            putInt("leafWindowW", windowWidthPx)
            putInt("leafWindowH", windowHeightPx)
            putInt("leafMetricsVersion", LEAF_METRICS_VERSION)
        }
    }

    /** The remembered well and measure, if they still describe this window. */
    fun leafMetrics(windowWidthPx: Int, windowHeightPx: Int): FloatArray? {
        if (prefs.getInt("leafMetricsVersion", 0) != LEAF_METRICS_VERSION) return null
        if (prefs.getInt("leafWindowW", 0) != windowWidthPx) return null
        if (prefs.getInt("leafWindowH", 0) != windowHeightPx) return null
        val well = prefs.getFloat("leafWellPx", 0f)
        val measure = prefs.getFloat("leafMeasurePx", 0f)
        return if (well > 0f && measure > 0f) floatArrayOf(well, measure) else null
    }

    /**
     * Where the chapter list was left, as its first item and its offset.
     *
     * Kept beside the settings because it is a place, not a preference: the
     * list is the app's home, and coming back to it — after a crash restart as
     * much as a cold launch — should not mean scrolling a hundred chapters
     * again to find your place.
     */
    fun rememberChapterListAnchor(index: Int, offset: Int) {
        if (prefs.getInt("chapterListIndex", -1) == index &&
            prefs.getInt("chapterListOffset", -1) == offset
        ) {
            return
        }
        prefs.edit {
            putInt("chapterListIndex", index)
            putInt("chapterListOffset", offset)
        }
    }

    /** The remembered first item and offset, if the list has been scrolled. */
    fun chapterListAnchor(): Pair<Int, Int>? {
        val index = prefs.getInt("chapterListIndex", 0)
        val offset = prefs.getInt("chapterListOffset", 0)
        return if (index > 0) index to offset else null
    }

    fun updateListeningPosition(surah: Int, ayah: Int) {
        // A verse heard is also where its chapter was left.
        updateChapterPlace(surah, ayah)
        val current = _settings.value
        if (current.lastSurah == surah && current.lastAyah == ayah) return
        _settings.value = current.copy(lastSurah = surah, lastAyah = ayah)
        prefs.edit {
            putInt("lastSurah", surah)
            putInt("lastAyah", ayah)
        }
    }

    /**
     * The verse [surahId] was last on — scrolled to, turned to, or heard — or
     * null when the chapter has never been read. One key per chapter, so a
     * write touches only its own chapter. See ui/reader/ChapterPlace.kt.
     */
    fun chapterPlace(surahId: Int): Int? =
        chapterPlaceDrafts[surahId]
            ?: prefs.getInt(chapterPlaceKey(surahId), 0).takeIf { it >= 1 }

    /** Remembers [ayah] as the verse [surahId] was left on. */
    fun updateChapterPlace(surahId: Int, ayah: Int) {
        if (surahId !in 1..114 || ayah < 1) return
        chapterPlaceDrafts.remove(surahId)
        val key = chapterPlaceKey(surahId)
        if (prefs.getInt(key, 0) == ayah) return
        prefs.edit { putInt(key, ayah) }
    }

    /**
     * Holds [ayah] as [surahId]'s place in memory only, while a scroll is
     * still settling and the write waits. A reopen in that gap reads the
     * draft instead of the verse before it; [updateChapterPlace] replaces it.
     */
    fun draftChapterPlace(surahId: Int, ayah: Int) {
        if (surahId !in 1..114 || ayah < 1) return
        chapterPlaceDrafts[surahId] = ayah
    }

    private val chapterPlaceDrafts = java.util.concurrent.ConcurrentHashMap<Int, Int>()

    private fun chapterPlaceKey(surahId: Int) = "chapterPlace_$surahId"

    /** Persists a live reader resize without rewriting every unrelated setting. */
    fun updateFontScale(fontScale: Float) {
        val current = _settings.value
        if (current.fontScale == fontScale) return
        _settings.value = current.copy(fontScale = fontScale)
        prefs.edit { putFloat("fontScale", fontScale) }
    }

    /** Whether the reader has explicitly put this contextual lesson away. */
    fun isEducationDismissed(moment: EducationMoment): Boolean =
        prefs.getBoolean(moment.preferenceKey, false)

    /** Persists dismissal without rewriting the user-facing settings state. */
    fun dismissEducation(moment: EducationMoment) {
        prefs.edit { putBoolean(moment.preferenceKey, true) }
    }

    /** Developer tool: lets every contextual lesson run on its next eligible gesture. */
    fun rearmEducation() {
        prefs.edit { EducationMoment.entries.forEach { remove(it.preferenceKey) } }
    }

    fun update(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit {
            putInt("reciterId", next.reciterId)
            putStringSet(
                "favoriteReciterIds",
                next.favoriteReciterIds.map(Int::toString).toSet(),
            )
            putString("pinnedSurahOrder", next.pinnedSurahIds.joinToString(","))
            putBoolean("autoplayNextChapter", next.autoplayNextChapter)
            putInt("verseGapSeconds", next.verseGapSeconds)
            putBoolean("skipRepeatedBasmalah", next.skipRepeatedBasmalah)
            putFloat("fontScale", next.fontScale)
            putInt("readingMode", next.readingMode.ordinal)
            putInt("readingLayout", next.readingLayout.ordinal)
            putInt("verseNumberScript", next.verseNumberScript.ordinal)
            putInt("pageNumberScript", next.pageNumberScript.ordinal)
            putInt("mushafBannerStyle", next.mushafBannerStyle.ordinal)
            putInt("englishLeafText", next.englishLeafText.ordinal)
            putBoolean("showWordGloss", next.showWordGloss)
            putBoolean("showTransliteration", next.showTransliteration)
            putBoolean("showTranslation", next.showTranslation)
            putBoolean("annotationsEnabled", next.annotationsEnabled)
            putBoolean("soundEffectsEnabled", next.soundEffectsEnabled)
            putBoolean("highFrameRateInk", next.highFrameRateInk)
            putBoolean("smoothInkClock", next.smoothInkClock)
            putInt("themeMode", next.themeMode.ordinal)
            putInt("ayahSelectorSide", next.ayahSelectorSide.ordinal)
            putInt("lastSurah", next.lastSurah)
            putInt("lastAyah", next.lastAyah)
            putBoolean("developerModeEnabled", next.developerModeEnabled)
            putBoolean("aiEnglishAlignmentEnabled", next.aiEnglishAlignmentEnabled)
            putInt("bookTypeface", next.bookTypeface.code)
            remove("timelessTypographyEnabled")
            putInt("scrollArabicFace", next.scrollArabicFace.code)
            putBoolean("educationGuidesEnabled", next.educationGuidesEnabled)
            putBoolean("fpsOverlayEnabled", next.fpsOverlayEnabled)
            remove("inkLabEnabled")
            // Developer experiments that have been taken out: clear what
            // they left behind rather than carry it forever.
            remove("homeBookmarkStyleV2")
            remove("homeBookmarkStyle")
            remove("colorSystem")
            remove("hideEnglishParentheticals")
            putInt("brushCircleStyle", next.brushCircleStyle.ordinal)
            remove("shareUxVariant")
        }
    }
}

/** Pins a chapter at the foot of the band, or unpins it. */
fun Settings.togglePinned(surahId: Int): Settings = copy(
    pinnedSurahIds =
        if (surahId in pinnedSurahIds) pinnedSurahIds - surahId else pinnedSurahIds + surahId,
)

/**
 * Pins in the order they were made. Installs from before pins had an order
 * stored an unordered set; those come back in book order, as the band showed.
 */
internal fun readPinnedSurahIds(ordered: String?, legacy: Set<String>?): List<Int> =
    if (ordered != null) {
        ordered.split(',').mapNotNull(String::toIntOrNull).distinct()
    } else {
        legacy.orEmpty().mapNotNull(String::toIntOrNull).sorted()
    }

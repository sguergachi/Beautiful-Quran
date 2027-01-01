package com.beautifulquran.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.beautifulquran.data.model.TranslationEdition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Maps a persisted ordinal back to an enum entry, falling back to [default]
 * when it no longer maps (e.g. after an entry was removed in an update). */
internal fun <E : Enum<E>> enumForOrdinal(entries: List<E>, ordinal: Int, default: E): E =
    entries.getOrNull(ordinal) ?: default

/** Reads an enum stored by ordinal, tolerating stale ordinals. */
private inline fun <reified E : Enum<E>> SharedPreferences.enum(key: String, default: E): E =
    enumForOrdinal(enumValues<E>().toList(), getInt(key, default.ordinal), default)

/** The retired bilingual view lands on Arabic; its dependent aids retire with it. */
internal fun Settings.withoutBilingualReading(): Settings =
    if (readingMode != ReadingMode.ARABIC_ENGLISH) this else copy(
        readingMode = ReadingMode.ARABIC_ONLY,
        showWordGloss = false,
        showTransliteration = false,
    )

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
        readingMode = prefs.enum("readingMode", ReadingMode.ARABIC_ONLY),
        readingLayout = prefs.enum("readingLayout", ReadingLayout.SCROLL),
        verseNumberScript = prefs.enum("verseNumberScript", VerseNumberScript.ARABIC),
        pageNumberScript = prefs.enum("pageNumberScript", PageNumberScript.BOTH),
        mushafBannerStyle = prefs.enum("mushafBannerStyle", MushafBannerStyle.CARTOUCHE),
        englishLeafText = prefs.enum("englishLeafText", EnglishLeafText.TRANSLATION),
        showWordGloss = prefs.getBoolean("showWordGloss", true),
        showTransliteration = prefs.getBoolean("showTransliteration", false),
        showTranslation = prefs.getBoolean("showTranslation", false),
        annotationsEnabled = prefs.getBoolean("annotationsEnabled", true),
        tafsirEnabled = prefs.getBoolean("tafsirEnabled", false),
        tafsirEdition = prefs.enum("tafsirEdition", TafsirEdition.IBN_KATHIR),
        translationEdition = prefs.enum("translationEdition", TranslationEdition.SAHEEH),
        keptTexts = prefs.getStringSet("keptTexts", null)?.mapNotNull(String::toIntOrNull)?.toSet().orEmpty(),
        soundEffectsEnabled = prefs.getBoolean("soundEffectsEnabled", true),
        highFrameRateInk = prefs.getBoolean("highFrameRateInk", true),
        smoothInkClock = prefs.getBoolean("smoothInkClock", true),
        themeMode = prefs.enum("themeMode", ThemeMode.SYSTEM),
        ayahSelectorSide = prefs.enum("ayahSelectorSide", AyahSelectorSide.LEFT),
        lastSurah = prefs.getInt("lastSurah", 0),
        lastAyah = prefs.getInt("lastAyah", 1),
        developerModeEnabled = prefs.getBoolean("developerModeEnabled", false),
        quickSettingsEnabled = prefs.getBoolean("quickSettingsEnabled", false),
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
    ).withDeveloperOnlyMushaf().withoutBilingualReading()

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
        val next = transform(_settings.value).withDeveloperOnlyMushaf().withoutBilingualReading()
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
            putBoolean("tafsirEnabled", next.tafsirEnabled)
            putInt("tafsirEdition", next.tafsirEdition.ordinal)
            putInt("translationEdition", next.translationEdition.ordinal)
            putStringSet("keptTexts", next.keptTexts.map(Int::toString).toSet())
            putBoolean("soundEffectsEnabled", next.soundEffectsEnabled)
            putBoolean("highFrameRateInk", next.highFrameRateInk)
            putBoolean("smoothInkClock", next.smoothInkClock)
            putInt("themeMode", next.themeMode.ordinal)
            putInt("ayahSelectorSide", next.ayahSelectorSide.ordinal)
            putInt("lastSurah", next.lastSurah)
            putInt("lastAyah", next.lastAyah)
            putBoolean("developerModeEnabled", next.developerModeEnabled)
            putBoolean("quickSettingsEnabled", next.quickSettingsEnabled)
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

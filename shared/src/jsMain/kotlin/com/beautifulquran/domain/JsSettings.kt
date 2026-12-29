@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.MAX_VERSE_GAP_SECONDS
import com.beautifulquran.data.PageNumberScript
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.Settings
import com.beautifulquran.data.VERSE_GAP_AUTO
import com.beautifulquran.data.VerseNumberScript
import com.beautifulquran.data.togglePinned
import com.beautifulquran.data.withReciter

/** Enums cross as their lowercase names, which is how the web stores them. */
private fun name(value: Enum<*>): String = value.name.lowercase()

private fun names(values: List<Enum<*>>): Array<String> = values.map(::name).toTypedArray()

private inline fun <reified T : Enum<T>> named(value: String): T = enumValueOf(value.uppercase())

@JsExport
val SETTINGS_MAX_VERSE_GAP_SECONDS: Int = MAX_VERSE_GAP_SECONDS

@JsExport
val SETTINGS_VERSE_GAP_AUTO: Int = VERSE_GAP_AUTO

@JsExport
val SETTINGS_READING_MODES: Array<String> = names(ReadingMode.entries)

@JsExport
val SETTINGS_VERSE_NUMBER_SCRIPTS: Array<String> = names(VerseNumberScript.entries)

@JsExport
val SETTINGS_PAGE_NUMBER_SCRIPTS: Array<String> = names(PageNumberScript.entries)

@JsExport
val SETTINGS_MUSHAF_VIEW_MODES: Array<String> = names(MUSHAF_VIEW_MODES)

/** What a new reader gets, for every setting the two apps share, under the web's names. */
@JsExport
fun settingsDefaults(): dynamic {
    val s = Settings()
    val o = newObject()
    o.reciterId = s.reciterId
    o.favoriteReciterIds = s.favoriteReciterIds.toTypedArray()
    o.pinnedSurahIds = s.pinnedSurahIds.toTypedArray()
    o.autoplayNextChapter = s.autoplayNextChapter
    o.verseGapSeconds = s.verseGapSeconds
    o.skipRepeatedBasmalah = s.skipRepeatedBasmalah
    o.fontScale = s.fontScale.toDouble()
    o.readingMode = name(s.readingMode)
    o.readingLayout = name(s.readingLayout)
    o.verseNumberScript = name(s.verseNumberScript)
    o.pageNumberScript = name(s.pageNumberScript)
    o.englishLeafText = name(s.englishLeafText)
    o.showWordGloss = s.showWordGloss
    o.showTransliteration = s.showTransliteration
    o.showTranslation = s.showTranslation
    o.annotationsEnabled = s.annotationsEnabled
    o.soundEffectsEnabled = s.soundEffectsEnabled
    o.themeMode = name(s.themeMode)
    o.ayahSelectorSide = name(s.ayahSelectorSide)
    o.lastSurah = s.lastSurah
    o.lastAyah = s.lastAyah
    o.developerMode = s.developerModeEnabled
    o.educationGuidesEnabled = s.educationGuidesEnabled
    o.brushCircleStyle = name(s.brushCircleStyle)
    return o
}

/** The favourites once [reciterId] is chosen. */
@JsExport
fun settingsFavoritesWith(favoriteReciterIds: Array<Int>, reciterId: Int): Array<Int> =
    Settings(favoriteReciterIds = favoriteReciterIds.toSet()).withReciter(reciterId).favoriteReciterIds.toTypedArray()

/** The band once [surahId] is pinned to its foot, or taken off it. */
@JsExport
fun settingsTogglePinned(pinnedSurahIds: Array<Int>, surahId: Int): Array<Int> =
    Settings(pinnedSurahIds = pinnedSurahIds.asList()).togglePinned(surahId).pinnedSurahIds.toTypedArray()

/** The View a reader set to [mode] lands on in [layout]. */
@JsExport
fun customizeModeForLayout(mode: String, layout: String): String =
    name(applyReadingLayout(Settings(readingMode = named(mode)), named<ReadingLayout>(layout)).readingMode)

@JsExport
fun customizeShowsScrollChrome(layout: String): Boolean = showsScrollChrome(named(layout))

@JsExport
fun customizeShowsPreviewAnnotation(layout: String, annotationsEnabled: Boolean): Boolean =
    showsPreviewAnnotation(named(layout), annotationsEnabled)

@JsExport
fun customizeShowsVerseNumberChrome(layout: String, mode: String): Boolean =
    showsVerseNumberChrome(named(layout), named(mode))

@JsExport
fun customizeShowsWordGlossChrome(layout: String, mode: String): Boolean =
    showsWordGlossChrome(named(layout), named(mode))

@JsExport
fun customizeSummaryLine(layout: String, mode: String, script: String, theme: String): String =
    customizeSummary(
        Settings(
            readingLayout = named(layout),
            readingMode = named(mode),
            verseNumberScript = named(script),
            themeMode = named(theme),
        ),
    )

/** The text a search on this layout may match, as a `WordSearchSources`. */
@JsExport
fun customizeSearchSources(layout: String): dynamic {
    val sources = wordSearchSources(Settings(readingLayout = named(layout)))
    val o = newObject()
    o.arabic = sources.arabic
    o.wordGloss = sources.wordGloss
    o.transliteration = sources.transliteration
    o.verseTranslation = sources.verseTranslation
    return o
}

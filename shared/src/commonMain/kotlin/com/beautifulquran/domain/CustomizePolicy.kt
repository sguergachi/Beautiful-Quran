package com.beautifulquran.domain

import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.EnglishLeafText
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.Settings
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.data.VerseNumberScript

/**
 * Views the mushaf leaf can be set in.
 *
 * A printed leaf is one book in one language — the page's own hand, or the
 * English of it (`domain/EnglishLeaf.kt`). Bilingual is a scroll idea: it
 * pairs each verse with its translation under it, which is a list of verses
 * and not a page, and there is nowhere on a leaf to put the second language
 * without ceasing to be a leaf.
 *
 * Until the English leaf existed this list was Arabic alone, and both
 * functions below forced the setting back to it.
 */
val MUSHAF_VIEW_MODES = listOf(ReadingMode.ARABIC_ONLY, ReadingMode.ENGLISH_ONLY)

/**
 * Which English the leaf may be set from.
 *
 * The published translation reads as a book and lines up with the recitation
 * only approximately; the word-by-word gloss reads less well and lines up
 * exactly. Neither is the right answer for every reader, so the reader picks.
 * See `EnglishLeafText`.
 */
val ENGLISH_LEAF_TEXTS = listOf(EnglishLeafText.TRANSLATION, EnglishLeafText.GLOSS)

/** Bilingual has no printed leaf, so entering mushaf from it lands on Arabic. */
fun applyReadingLayout(settings: Settings, layout: ReadingLayout): Settings =
    if (layout == ReadingLayout.MUSHAF && settings.readingMode !in MUSHAF_VIEW_MODES) {
        settings.copy(readingLayout = layout, readingMode = ReadingMode.ARABIC_ONLY)
    } else {
        settings.copy(readingLayout = layout)
    }

/** A leaf may be set in either language, and in nothing else. */
fun applyReadingMode(settings: Settings, mode: ReadingMode): Settings =
    if (settings.readingLayout == ReadingLayout.MUSHAF && mode !in MUSHAF_VIEW_MODES) {
        settings
    } else {
        settings.copy(readingMode = mode)
    }

/** Printed mushaf has no annotation margin and no ayah rail. */
fun showsScrollChrome(layout: ReadingLayout): Boolean =
    layout == ReadingLayout.SCROLL

/** The faded leaf only shows a sample ḥāshiya on a scroll page with notes on. */
fun showsPreviewAnnotation(layout: ReadingLayout, annotationsEnabled: Boolean): Boolean =
    showsScrollChrome(layout) && annotationsEnabled

/** Collapsed ayah rail lives on the scroll leaf — never on a printed page. */
fun showsPreviewAyahRail(layout: ReadingLayout): Boolean =
    showsScrollChrome(layout)

/**
 * The verse-mark script is offered wherever the reader actually sees Western
 * digits as an option: every scroll view, and the English leaf, whose marks
 * are set in the running prose the same way. The Arabic leaf's marks are drawn
 * by the page face itself and cannot be restyled.
 */
fun showsVerseNumberChrome(layout: ReadingLayout, mode: ReadingMode): Boolean =
    showsScrollChrome(layout) || mode == ReadingMode.ENGLISH_ONLY

/** Word gloss lives under Arabic tiles — only the bilingual scroll view. */
fun showsWordGlossChrome(layout: ReadingLayout, mode: ReadingMode): Boolean =
    showsScrollChrome(layout) && mode == ReadingMode.ARABIC_ENGLISH

fun showsPreviewWordGloss(
    layout: ReadingLayout,
    mode: ReadingMode,
    showWordGloss: Boolean,
): Boolean = showsWordGlossChrome(layout, mode) && showWordGloss

/** Past this the preview gives up and lets the foot go: nobody could read it. */
private const val PREVIEW_MIN_HUNDREDTHS = 40

/**
 * The size the preview sets its type at: [asked] when the page [fits] there,
 * otherwise the largest whole hundredth under it that does. Hundredths, not
 * steps counted down from [asked], so turning the size dial up never sets the
 * page smaller.
 */
fun previewFitScale(asked: Float, fits: (Float) -> Boolean): Float {
    if (fits(asked)) return asked
    var low = PREVIEW_MIN_HUNDREDTHS
    var high = (asked * 100f).toInt()
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (fits(mid / 100f)) low = mid else high = mid - 1
    }
    return low / 100f
}

fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.LIGHT -> "Paper"
    ThemeMode.DARK -> "Nightfall"
    ThemeMode.ROYAL_GREEN -> "Royal green"
}

fun readingModeLabel(mode: ReadingMode): String = when (mode) {
    ReadingMode.ENGLISH_ONLY -> "English"
    ReadingMode.ARABIC_ONLY -> "Arabic"
    ReadingMode.ARABIC_ENGLISH -> "Arabic & English"
}

fun customizeSummary(settings: Settings): String {
    val theme = themeLabel(settings.themeMode)
    if (settings.readingLayout == ReadingLayout.MUSHAF) {
        return "Mushaf · ${readingModeLabel(settings.readingMode)} · $theme"
    }
    val view = readingModeLabel(settings.readingMode)
    val verse = if (settings.verseNumberScript == VerseNumberScript.ARABIC) {
        "Arabic verse marks"
    } else {
        "English verse marks"
    }
    return "$view · $verse · $theme"
}

fun usesArabicIndicVerseMarks(script: VerseNumberScript): Boolean =
    script == VerseNumberScript.ARABIC

/** Search uses the selected layout's English: timed gloss Scroll or flowing Mushaf prose. */
fun wordSearchSources(settings: Settings): WordSearchSources = when {
    settings.readingLayout == ReadingLayout.MUSHAF -> WordSearchSources(
        arabic = false,
        wordGloss = false,
        transliteration = false,
        verseTranslation = true,
    )
    else -> WordSearchSources(
        arabic = false,
        wordGloss = true,
        transliteration = false,
        verseTranslation = false,
    )
}

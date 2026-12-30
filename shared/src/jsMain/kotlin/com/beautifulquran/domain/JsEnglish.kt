@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

@JsExport
fun englishFold(text: String): String = EnglishTypography.fold(text)

@JsExport
fun englishPunctuate(glosses: Array<String>): Array<String> =
    EnglishTypography.punctuate(glosses.asList()).toTypedArray()

@JsExport
fun englishLyricize(glosses: Array<String>, arabicWords: Array<String>): Array<String> =
    EnglishTypography.lyricize(glosses.asList(), arabicWords.asList()).toTypedArray()

@JsExport
fun englishGlossOwner(glosses: Array<String>, arabicWords: Array<String>, requestedIndex: Int): Int? =
    EnglishTypography.coalescedGlossOwnerIndex(glosses.asList(), arabicWords.asList(), requestedIndex)

@JsExport
fun englishTypeset(raw: String, quoteContinues: Boolean): String = EnglishTypography.typeset(raw, quoteContinues)

@JsExport
fun englishTypesetName(raw: String): String = EnglishTypography.typesetName(raw)

@JsExport
fun englishQuoteContinuesInto(next: String?): Boolean = EnglishTypography.quoteContinuesInto(next)

/** `[start, end)` pairs, flattened. */
@JsExport
fun englishContractionRanges(text: String, query: String): IntArray =
    EnglishContractions.ranges(text, query).flatMap { listOf(it.first, it.last + 1) }.toIntArray()

@JsExport
fun riwayaLatin(hafs: String, reading: String, latin: String, opensVerse: Boolean): String =
    RiwayaLatin.of(hafs, reading, latin, opensVerse)

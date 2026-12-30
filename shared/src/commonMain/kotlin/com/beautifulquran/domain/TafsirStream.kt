package com.beautifulquran.domain

import com.beautifulquran.data.TafsirEdition

/** Verses asked for at a time. */
const val TAFSIR_PAGE_VERSES = 10

/**
 * Whether the work can be read a few verses at a time while the whole of it is on its way.
 * Tazkirul Quran's pages are not counted in verses, and all of it is no larger than a picture.
 */
val TafsirEdition.streams: Boolean get() = this != TafsirEdition.WAHIDUDDIN_KHAN

/**
 * One chapter of a tafsir as far as it has been read, outward from the verse being looked at.
 * A page is [TAFSIR_PAGE_VERSES] verses, counted from 1. Its rows do not say which verses a
 * passage explains, but each stands at the first of them, and it runs to the next one's.
 */
class TafsirStream(private val edition: TafsirEdition, val surahId: Int, private val ayahCount: Int) {
    private val pages = mutableMapOf<Int, List<Pair<Int, String>>>()
    private val lastPage = pageOf(ayahCount)

    /** The passages known to their last verse, by that verse. */
    var passages: Map<Int, TafsirPassage> = emptyMap()
        private set

    /** The rows of [page] as (verse, text); those without text are covered by one before. */
    fun add(page: Int, rows: List<Pair<Int, String>>) {
        pages[page] = rows.filter { it.second.isNotBlank() }.sortedBy { it.first }
        passages = buildMap {
            pages.keys.forEach { at ->
                pages.getValue(at).forEach { (from, html) ->
                    val to = lastVerseFrom(from) ?: return@forEach
                    tafsirPassage(edition, "$surahId:$from", from, from, to, html)?.let { put(to, it) }
                }
            }
        }
    }

    /**
     * The page to read next for [ayah]: its own, then what its passage still lacks, then the
     * ones either side. Null when it and its surroundings are here.
     */
    fun next(ayah: Int): Int? {
        val own = pageOf(ayah.coerceIn(1, ayahCount))
        if (own !in pages) return own
        var first = own
        while (first > 1 && textsOf(first).none { it <= ayah }) if (--first !in pages) return first
        var last = own
        while (last < lastPage && textsOf(last).none { it > ayah }) if (++last !in pages) return last
        return listOf(own + 1, own - 1).firstOrNull { it in 1..lastPage && it !in pages }
    }

    /** Null while the page that would tell is not here. */
    private fun lastVerseFrom(from: Int): Int? {
        var page = pageOf(from)
        while (page in pages) {
            textsOf(page).firstOrNull { it > from }?.let { return it - 1 }
            if (page++ == lastPage) return ayahCount
        }
        return null
    }

    private fun textsOf(page: Int): List<Int> = pages.getValue(page).map { it.first }

    private fun pageOf(ayah: Int) = (ayah - 1) / TAFSIR_PAGE_VERSES + 1
}

package com.beautifulquran.ui.reader

/**
 * Where a chapter opens and whether the reader offers the way back to its
 * start. Every chapter remembers the verse the reader was last on (scrolled,
 * turned to, or heard); a plain open of that chapter returns there, and the
 * reader shows "Back to start" for a short while. See docs/DESIGN.md
 * ("Chapter place").
 */
internal data class ChapterOpen(
    /** Verse to open on, or null for the top of the chapter. */
    val ayah: Int?,
    /** True when [ayah] came from the chapter's memory, not from the request. */
    val restored: Boolean,
)

/**
 * Where the scroll list stood when the bar's chapter name took the reader to
 * the top, so "Scroll back" can return there.
 */
internal data class ScrollBackPlace(
    val surahId: Int,
    val index: Int,
    val offset: Int,
)

internal object ChapterPlace {
    /** How long the "Back to start" pill waits before it goes on its own. */
    const val BACK_TO_START_MS = 10_000L

    /** How long the "Scroll back" pill waits before it goes on its own. */
    const val SCROLL_BACK_MS = 10_000L

    /**
     * The place "Scroll back" returns to after a tap on the bar's chapter
     * name, or null when the list was already at the top (nothing to go back
     * down to).
     */
    fun scrollBackPlace(surahId: Int, index: Int, offset: Int): ScrollBackPlace? =
        ScrollBackPlace(surahId, index, offset).takeIf { index > 0 || offset > 0 }

    /**
     * Resolves the opening verse for [surahId].
     *
     * An [explicitAyah] (search, dials, the Continue pill, a bookmark) always
     * wins and never offers the way back. Otherwise the chapter's
     * [rememberedAyah] is used, falling back to the last-heard place when it
     * is this chapter (installs from before per-chapter memory existed).
     * Verse 1 is the start already, so it restores nothing.
     */
    fun open(
        surahId: Int,
        explicitAyah: Int?,
        rememberedAyah: Int?,
        lastHeardSurah: Int,
        lastHeardAyah: Int,
    ): ChapterOpen {
        explicitAyah?.takeIf { it >= 1 }?.let { return ChapterOpen(it, restored = false) }
        val remembered = rememberedAyah?.takeIf { it >= 1 }
            ?: lastHeardAyah.takeIf { lastHeardSurah == surahId && it >= 1 }
        return if (remembered != null && remembered > 1) {
            ChapterOpen(remembered, restored = true)
        } else {
            ChapterOpen(null, restored = false)
        }
    }

    /**
     * The verse the "Back to start" offer stands for, or null when there is
     * nothing to go back from: the open was not a restore, the restored verse
     * is the first, or it lies outside the chapter (the reader then opened at
     * the top anyway).
     */
    fun backToStartAyah(restored: Boolean, startAyah: Int?, ayahCount: Int): Int? =
        startAyah?.takeIf { restored && it in 2..ayahCount }

    /**
     * Whether the offer is on screen now. It belongs to the chapter it was
     * made for (continuous scroll can carry the reader into the next), steps
     * aside while recitation owns the page, and never competes with whatever
     * else holds the page's foot ([slotTaken]: return-to-ayah, the concordance
     * Back-to line, the open verse wheel, a note being written, gathering).
     */
    fun backToStartVisible(
        offerSurahId: Int?,
        renderedSurahId: Int,
        recitingActive: Boolean,
        slotTaken: Boolean,
    ): Boolean =
        offerSurahId != null &&
            offerSurahId == renderedSurahId &&
            !recitingActive &&
            !slotTaken

    /**
     * Whether a newly reported reading position should be remembered for its
     * chapter. Nothing is written before the opening settle has placed the
     * page (the list reports verse 1 while it is still at the top), and only
     * real chapter verses are kept.
     */
    fun shouldRemember(surahId: Int, ayah: Int, settled: Boolean): Boolean =
        settled && surahId in 1..114 && ayah >= 1
}

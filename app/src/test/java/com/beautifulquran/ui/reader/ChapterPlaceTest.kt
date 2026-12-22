package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterPlaceTest {

    private fun open(
        explicit: Int? = null,
        remembered: Int? = null,
        lastSurah: Int = 0,
        lastAyah: Int = 1,
        surah: Int = 18,
    ) = ChapterPlace.open(surah, explicit, remembered, lastSurah, lastAyah)

    @Test
    fun `an asked-for verse always wins and offers no way back`() {
        assertEquals(ChapterOpen(7, restored = false), open(explicit = 7, remembered = 40))
        assertEquals(ChapterOpen(1, restored = false), open(explicit = 1, remembered = 40))
    }

    @Test
    fun `a plain open returns to the remembered verse`() {
        assertEquals(ChapterOpen(40, restored = true), open(remembered = 40))
    }

    @Test
    fun `remembered verse beats the last-heard place of the same chapter`() {
        assertEquals(
            ChapterOpen(40, restored = true),
            open(remembered = 40, lastSurah = 18, lastAyah = 12),
        )
    }

    @Test
    fun `last-heard place stands in when the chapter has no memory yet`() {
        assertEquals(ChapterOpen(12, restored = true), open(lastSurah = 18, lastAyah = 12))
        // Another chapter's place is not this one's.
        assertEquals(ChapterOpen(null, restored = false), open(lastSurah = 2, lastAyah = 12))
    }

    @Test
    fun `verse one or nothing remembered opens at the top`() {
        assertEquals(ChapterOpen(null, restored = false), open())
        assertEquals(ChapterOpen(null, restored = false), open(remembered = 1))
        assertEquals(ChapterOpen(null, restored = false), open(explicit = 0))
    }

    @Test
    fun `back to start is offered only for a restored verse inside the chapter`() {
        assertEquals(40, ChapterPlace.backToStartAyah(restored = true, startAyah = 40, ayahCount = 110))
        assertNull(ChapterPlace.backToStartAyah(restored = false, startAyah = 40, ayahCount = 110))
        assertNull(ChapterPlace.backToStartAyah(restored = true, startAyah = 1, ayahCount = 110))
        assertNull(ChapterPlace.backToStartAyah(restored = true, startAyah = null, ayahCount = 110))
        // A stale place past the chapter's end opened at the top anyway.
        assertNull(ChapterPlace.backToStartAyah(restored = true, startAyah = 200, ayahCount = 110))
    }

    @Test
    fun `back to start shows only for its chapter with the page free`() {
        fun visible(
            offer: Int? = 18,
            rendered: Int = 18,
            reciting: Boolean = false,
            slotTaken: Boolean = false,
        ) = ChapterPlace.backToStartVisible(offer, rendered, reciting, slotTaken)

        assertTrue(visible())
        assertFalse("gone", visible(offer = null))
        assertFalse("scrolled on into the next chapter", visible(rendered = 19))
        assertFalse("recitation owns the page", visible(reciting = true))
        assertFalse("another float holds the slot", visible(slotTaken = true))
    }

    @Test
    fun `scroll back remembers the exact place and offers nothing from the top`() {
        assertEquals(ScrollBackPlace(18, 42, 310), ChapterPlace.scrollBackPlace(18, 42, 310))
        assertEquals(ScrollBackPlace(18, 0, 120), ChapterPlace.scrollBackPlace(18, 0, 120))
        assertNull("already at the top", ChapterPlace.scrollBackPlace(18, 0, 0))
    }

    @Test
    fun `nothing is remembered before the page settles or outside the book`() {
        assertTrue(ChapterPlace.shouldRemember(18, 40, settled = true))
        assertFalse(ChapterPlace.shouldRemember(18, 40, settled = false))
        assertFalse(ChapterPlace.shouldRemember(0, 40, settled = true))
        assertFalse(ChapterPlace.shouldRemember(115, 40, settled = true))
        assertFalse(ChapterPlace.shouldRemember(18, 0, settled = true))
    }
}

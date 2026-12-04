package com.beautifulquran.ui.reader

import androidx.compose.ui.graphics.Color
import com.beautifulquran.ui.theme.InkWashFeather
import com.beautifulquran.ui.theme.ShapedWordBloom
import org.junit.Assert.*
import org.junit.Test

class EnglishWordWashCoverTest {
    private fun cover(range: IntRange, progress: Float, recited: Float = 0f) =
        englishWordWashCover(range, progress, Color.White, .22f, .78f, recited)

    @Test
    fun `drying out cannot put a phrase cover back over a completed printed word`() {
        // Equal character progress is not equal pixel distance: WW can be
        // wider than the entire following run of narrow letters.
        val text = "WW iiiiiiiiii"
        val words = englishPaperInkWordRanges(text, listOf(text.indices)).getValue(text.indices)
        val edge = words.first().last + 1f
        val first = englishPaperInkWordProgress(edge, words[0].first, words[0].last + 1)
        val next = englishPaperInkWordProgress(edge, words[1].first, words[1].last + 1)
        for (wet in listOf(1f, .5f, 0f)) {
            assertNull("the base ink stays fully revealed when its material retires", cover(words[0], first))
            assertFalse(englishPaperInkWordVisible(next, wet, departing = false))
            assertEquals(.78f, (cover(words[1], next) as ShapedWordBloom.UpcomingDim).coverAlpha, 0f)
        }
        assertFalse(englishPaperInkWordVisible(first, 0f, departing = false))
    }

    @Test
    fun `one soft printed edge never skips words or follows the owner's wetness ahead`() {
        val text = "Whatever is in the heavens"
        val words = englishPaperInkWordRanges(text, listOf(text.indices)).getValue(text.indices)
        for (tick in 0..text.length * 8) {
            val edge = tick / 8f
            var partial = 0
            words.forEach { range ->
                val progress = englishPaperInkWordProgress(edge, range.first, range.last + 1)
                val bloom = cover(range, progress)
                when {
                    range.last + 1 <= edge -> assertNull(bloom)
                    range.first >= edge -> {
                        assertTrue(bloom is ShapedWordBloom.UpcomingDim)
                        if (range.first > edge) assertFalse(englishPaperInkWordVisible(progress, 1f, false))
                    }
                    else -> {
                        partial++
                        assertTrue(bloom is ShapedWordBloom.InkReveal)
                        assertEquals(range, bloom!!.range)
                        assertEquals(progress, (bloom as ShapedWordBloom.InkReveal).progress, 0f)
                        assertNull("keep the standard soft feather", bloom.feather)
                    }
                }
            }
            assertTrue("only one printed word can carry the forward edge", partial <= 1)
        }
    }

    @Test
    fun `seek recess and deposited departure keep their existing cover and material`() {
        assertEquals(.4f, (cover(0..7, 1f, recited = .4f) as ShapedWordBloom.UpcomingDim).coverAlpha, 0f)
        assertTrue(englishPaperInkWordVisible(1f, 0f, departing = true))
        assertTrue(englishPaperInkWordVisible(.5f, 0f, departing = true))
        assertFalse(englishPaperInkWordVisible(-1f, 1f, departing = true))
        assertEquals(.78f, (cover(12..18, -1f) as ShapedWordBloom.UpcomingDim).coverAlpha, 0f)
    }

    @Test
    fun `short opening words stay laid while the verse is still lifting from recess`() {
        val entry = EnglishWashEntry()
        entry.onFrame(1, 7, .2f)
        for (edge in listOf(8f, 11f, 14f, 25f)) {
            entry.onFrame(1, 7, edge)
            assertEquals(0f, entry.recitedCover(0..7, .7f), 0f)
            assertEquals(0f, entry.recitedCover(9..10, .7f), 0f)
        }
        // A middle-word seek still lifts the prefix already present at entry.
        entry.onFrame(2, 7, 13f)
        assertEquals(.7f, entry.recitedCover(0..7, .7f), 0f)
        assertEquals(.7f, entry.recitedCover(9..10, .7f), 0f)
        assertEquals(0f, entry.recitedCover(12..13, .7f), 0f)
        entry.onFrame(2, 1, .2f)
        assertEquals(0f, entry.recitedCover(0..7, .7f), 0f)
    }

    @Test
    fun `translation letter feather retains unread entry and completed ink without changing card defaults`() {
        for (range in listOf(0..0, 0..1, 0..7, 0..15)) {
            fun translation(progress: Float) = englishWordWashCover(range, progress, Color.White, .22f, .78f, 0f,
                letterFeather = true)
            assertEquals(.78f, (translation(0f) as ShapedWordBloom.UpcomingDim).coverAlpha, 0f)
            assertNull(translation(1f))
            val partial = translation(.5f) as ShapedWordBloom.InkReveal
            // A creep, not a wipe: about three letters wide, or the whole
            // generic feather where the word is shorter than that.
            assertEquals(minOf(ENGLISH_CREEP_LETTERS, InkWashFeather * range.count()),
                partial.feather!! * range.count(), .000001f)
            assertEquals(.5f, partial.progress, 0f)
            assertNull((cover(range, .5f) as ShapedWordBloom.InkReveal).feather)
        }
    }

    @Test
    fun `the translation edge spans several letters but stays narrower than the generic breath`() {
        assertEquals(.5f, englishCreepFeather(6), 0f)
        assertEquals(.25f, englishCreepFeather(12), 0f)
        for (length in 1..40) {
            val feather = englishCreepFeather(length)
            assertTrue("never wider than the generic feather", feather <= InkWashFeather)
            assertTrue("never a one-letter wipe on a word that can have more", length < 3 || feather * length >= 2.99f)
        }
        assertEquals(InkWashFeather, englishCreepFeather(1), 0f)
    }

    @Test
    fun `the glimmer shares the wash cover's word progress and feather`() {
        val text = "Whatever is in the heavens"
        val span = text.indices
        val words = englishPaperInkWordRanges(text, listOf(span)).getValue(span)
        for (steady in listOf(true, false)) {
            for (tick in 0..text.length * 4) {
                val edge = tick / 4f
                val reveals = englishGlowReveals(span, words, edge, steady)
                words.forEach { word ->
                    val progress = englishPaperInkWordProgress(edge, word.first, word.last + 1)
                    val cover = englishWordWashCover(word, progress, Color.White, .22f, .78f, 0f, letterFeather = steady)
                    val glow = reveals.firstOrNull { it.range == word }
                    if (cover is ShapedWordBloom.InkReveal) {
                        assertEquals(cover.progress, glow!!.progress, 0f)
                        assertEquals(cover.feather, glow.feather)
                    }
                    if (progress <= 0f) assertNull("never ahead of the wash edge", glow)
                }
            }
        }
        // No printed words to split: one reveal over the span, as before.
        assertEquals(1, englishGlowReveals(0..9, emptyList(), 5f, true).size)
    }
}

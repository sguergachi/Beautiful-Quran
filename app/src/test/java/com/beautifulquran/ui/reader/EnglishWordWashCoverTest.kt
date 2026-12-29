package com.beautifulquran.ui.reader

import androidx.compose.ui.graphics.Color
import com.beautifulquran.domain.ENGLISH_CREEP_LETTERS
import com.beautifulquran.domain.EnglishGlowReveal
import com.beautifulquran.domain.EnglishTrail
import com.beautifulquran.domain.englishCreepFeather
import com.beautifulquran.domain.englishCreepTrail
import com.beautifulquran.domain.englishGlowReveals
import com.beautifulquran.domain.englishPaperInkWordProgress
import com.beautifulquran.domain.englishRepeatReveals
import com.beautifulquran.domain.englishTrailedWordProgress
import com.beautifulquran.domain.englishWordTrails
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

    /** The printed edge after [letters] letters of [words]: a blank is crossed in no time, as the plan does. */
    private fun edgeAt(words: List<IntRange>, letters: Float): Float {
        var left = letters
        for (word in words) {
            if (left <= word.count()) return word.first + left
            left -= word.count()
        }
        return words.last().last + 1f
    }

    private fun cadence(words: List<IntRange>, trails: Map<Int, EnglishTrail>, from: Float, to: Float): Float {
        // Total letter brightness while a steady reading pace crosses letters [from, to]: the
        // share of the path where the light moves under a quarter of its mean rate (a stall).
        fun brightness(letters: Float): Float = words.sumOf { word ->
            val progress = englishTrailedWordProgress(edgeAt(words, letters), word, trails[word.first]).coerceAtLeast(0f)
            val feather = englishCreepFeather(word.count())
            (0 until word.count()).sumOf { letter ->
                com.beautifulquran.ui.theme.inkSmootherstep(
                    (progress * (1f + feather) - (letter + .5f) / word.count()) / feather,
                ).toDouble()
            }
        }.toFloat()
        val steps = 400
        val rates = (0 until steps).map { i ->
            val a = from + (to - from) * i / steps
            val b = from + (to - from) * (i + 1) / steps
            (brightness(b) - brightness(a)) / (b - a)
        }
        val mean = rates.average().toFloat()
        return rates.count { it < mean * .25f }.toFloat() / steps
    }

    @Test
    fun `a trailed ramp's head is the edge itself and zero trail changes nothing`() {
        val word = 10..14
        for (edge in listOf(9f, 10f, 11.5f, 13f, 15f, 18f)) {
            assertEquals(englishPaperInkWordProgress(edge, word.first, word.last + 1),
                englishTrailedWordProgress(edge, word, null), 0f)
        }
        assertEquals(3f, englishCreepTrail(word.count()), .001f)
        val trail = EnglishTrail(3f, listOf(16..20))
        // The cover's head (progress x ramp span) sits on the edge, so the light starts as the
        // edge reaches a letter and is full a ramp later; nothing shows ahead of it.
        for (edge in listOf(10.5f, 12f, 13.5f)) {
            val progress = englishTrailedWordProgress(edge, word, trail)
            assertEquals(edge - word.first, progress * (word.count() + 3f), .001f)
        }
        assertEquals(-1f, englishTrailedWordProgress(9.9f, word, trail), 0f)
    }

    @Test
    fun `a repeat is drawn per printed word on the creep edge, like the first pass`() {
        val words = listOf(0..4, 6..9, 11..13)
        // Halfway through the gloss 0..13: the first word lit, the second half lit, the third dark.
        val reveals = englishRepeatReveals(0..13, words, .5f, creep = true, repeatFeather = 1.6f)
        assertEquals(listOf(0..4, 6..9), reveals.map { it.range })
        assertEquals(1f, reveals[0].progress, 0f)
        assertEquals(.25f, reveals[1].progress, .0001f)
        assertEquals(englishCreepFeather(4), reveals[1].feather!!, 0f)
        // Paper keeps its one reveal on the repeat feather.
        assertEquals(listOf(EnglishGlowReveal(0..13, .5f, 1.6f)), englishRepeatReveals(0..13, words, .5f, false, 1.6f))
        assertEquals(listOf(EnglishGlowReveal(0..13, .5f, 1.6f)), englishRepeatReveals(0..13, emptyList(), .5f, true, 1.6f))
    }

    @Test
    fun `a joined word split between two owners is glimmered and tinted in both halves`() {
        // "God-fearing" (0..10) with "God-" owned by one gloss (0..3) and "fearing" by the next (4..10).
        val words = listOf(0..10, 12..15)
        // Kept only when wholly inside a span, it fell out of both and drew no light.
        assertEquals(listOf(0..3), englishGlowReveals(0..3, words, 11f, true).map { it.range })
        assertEquals(listOf(4..10, 12..15), englishGlowReveals(4..15, words, 16f, true).map { it.range })
        assertEquals(listOf(0..3), englishRepeatReveals(0..3, words, 1f, creep = true, repeatFeather = 1.6f).map { it.range })
        val second = englishRepeatReveals(4..15, words, .5f, creep = true, repeatFeather = 1.6f)
        assertEquals(listOf(4..10), second.map { it.range })
        assertEquals(6f / 7, second.single().progress, .0001f)
    }

    @Test
    fun `crossing a blank moves no ramp, so word boundaries do not tick`() {
        val word = 10..14
        val trail = EnglishTrail(3f, listOf(16..20))
        val atEnd = englishTrailedWordProgress(15f, word, trail)
        // The plan leaps the blank in one frame; the settling word must not jump with it.
        assertEquals(atEnd, englishTrailedWordProgress(15.9f, word, trail), 0f)
        assertEquals(atEnd, englishTrailedWordProgress(16f, word, trail), 0f)
        assertEquals(6f / 8f, englishTrailedWordProgress(17f, word, trail), .0001f)
        assertEquals(1f, englishTrailedWordProgress(19f, word, trail), 0f)
    }

    @Test
    fun `trails run on into connected speech and stop at a pause or the verse end`() {
        val words = listOf(0..4, 6..8, 10..13, 15..16, 18..22)
        val pauseAfterSecond = { previous: IntRange, _: IntRange -> previous != words[1] }
        val trails = englishWordTrails(words, pauseAfterSecond)
        assertEquals(3f, trails[0]!!.width, .001f)
        assertEquals(listOf(6..8), trails[0]!!.ahead)
        assertNull("a word before a pause is inked when the edge stops", trails[6])
        assertEquals(3f, trails[10]!!.width, .001f)
        // "ab" is shorter than the ramp: the trail reaches on into the word after it.
        assertEquals(listOf(15..16, 18..22), trails[10]!!.ahead)
        assertEquals("the run's last word before the verse end has none", null, trails[18])
        // The next word is shorter than the ramp: the trail may not outrun the run's end.
        val shortRun = englishWordTrails(listOf(0..4, 6..6)) { _, _ -> true }
        assertEquals(1f, shortRun[0]!!.width, .001f)
        assertNull(shortRun[6])
        // Every trail ends inside its own connected run.
        // Every trail stays inside its own connected run: none reaches over the pause.
        words.take(2).forEach { w -> trails[w.first]?.let { t -> assertTrue(words[2] !in t.ahead) } }
    }

    @Test
    fun `the light runs on across a space instead of stalling at each word`() {
        val words = listOf(0..4, 6..8, 10..13, 15..16, 18..22)
        val connected = { _: IntRange, _: IntRange -> true }
        val trails = englishWordTrails(words, connected)
        val butted = cadence(words, emptyMap(), 1f, 16f)
        val trailed = cadence(words, trails, 1f, 16f)
        assertTrue("butted ramps stall at the spaces ($butted)", butted > .10f)
        assertTrue("trailed ramps run on ($trailed)", trailed < .03f)
    }
}

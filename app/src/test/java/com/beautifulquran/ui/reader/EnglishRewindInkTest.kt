package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.EnglishGlowReveal
import com.beautifulquran.domain.EnglishInkSpan
import com.beautifulquran.domain.EnglishRewindShare
import com.beautifulquran.domain.EnglishWordAlignment
import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.domain.RewindCovers
import com.beautifulquran.domain.cap
import com.beautifulquran.domain.englishPresentationPlan
import com.beautifulquran.domain.englishRepeatReveals
import com.beautifulquran.domain.englishRewindRun
import com.beautifulquran.domain.englishRewoundUnderCoat
import com.beautifulquran.domain.englishWordExposure
import com.beautifulquran.domain.over
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishRewindInkTest {
    // "when it lit up what was around him": the Arabic order is 1, 3, 4, 2.
    private val text = "when it lit up what was around him"
    private val words = Regex("\\S+").findAll(text).map { it.range }.toList()
    private fun span(from: String, to: String, position: Int) =
        EnglishInkSpan(text.indexOf(from)..text.indexOf(to) + to.length - 1, position)
    private val spans = listOf(span("when", "it", 1), span("lit", "up", 3), span("what", "was", 4), span("around", "him", 2))

    private fun covers(travel: Float, to: Int = 2, from: Int = 4, running: Boolean = true, shade: Float = 0f) =
        RewindCovers(to, FloatArray(from - to + 1) { shade }, running, travel = travel)

    private fun run(travel: Float, to: Int = 2, from: Int = 4, forward: (IntRange) -> Float = { 1f }) =
        englishRewindRun(covers(travel, to, from), spans, words, 0.6f, forward = forward)

    @Test
    fun `the edge runs back along the printed line over the words said again`() {
        assertEquals(words.drop(2), run(0f).map { it.range })
        assertTrue(run(0f).all { it.ink == 1f })
        assertTrue(run(1f).all { it.ink == 0f })
        // Half way, the end of the line has gone and its start still stands, whatever the Arabic order.
        val half = run(0.5f).map { it.ink }
        assertEquals(half.sortedDescending(), half)
        assertEquals(1f, half.first(), 0f)
        assertEquals(0f, half.last(), 0f)
        assertNull(run(0.5f).over(words[0]))
    }

    @Test
    fun `words between the repeated ones that are not said again keep their ink`() {
        // Arabic 3 to 4 only: "around him" (2) and "when it" (1) stay.
        assertEquals(words.subList(2, 6), run(0.4f, to = 3).map { it.range })
        // Arabic 1 to 2: the two ends of the line, and nothing in the middle.
        assertEquals(words.take(2) + words.takeLast(2), run(0.4f, to = 1, from = 2).map { it.range })
    }

    @Test
    fun `the edge moves smoothly and never stops at a space`() {
        var before = run(0f).sumOf { (it.ink * it.range.count()).toDouble() }
        for (i in 1..100) {
            val now = run(i / 100f).sumOf { (it.ink * it.range.count()).toDouble() }
            assertTrue("stopped or jumped at $i: $before -> $now", before - now in 0.02..0.6)
            before = now
        }
    }

    @Test
    fun `a front still inking turns round where it stands`() {
        // "around" half inked and "him" not begun as the breath starts.
        val around = words[6]
        val forward = { word: IntRange -> if (word == around) 0.5f else if (word == words[7]) -1f else 1f }
        val start = run(0f, forward = forward)
        assertEquals(0.5f, start.over(around)!!.ink, 0f)
        assertNull(start.over(words[7]))
        assertTrue(run(0.1f, forward = forward).over(around)!!.ink < 0.5f)
    }

    @Test
    fun `once home a word shows only under its own orange, on the same edge`() {
        val home = covers(1f, running = false)
        for (creep in listOf(false, true)) {
            val shares = englishRewoundUnderCoat(home, spans, words, creep, coat = { if (it.position == 2) 0.5f else 0f }) { 0.9f }
            assertTrue(shares.filter { it.range.last < words[6].first }.all { it.ink == 0f })
            val orange = englishRepeatReveals(spans[3].range, words, 0.5f, creep, 0.9f)
            for (reveal in orange) {
                val under = shares.single { it.range == reveal.range }
                assertEquals(reveal.progress, under.ink, 0f)
                assertEquals(reveal.feather, under.feather)
            }
        }
        // A word already re-said before a further jump back is read ink again.
        assertTrue(englishRewoundUnderCoat(covers(1f, running = false, shade = RepeatRewind.UNTOUCHED), spans, words, true, { 0f }) { null }.isEmpty())
    }

    @Test
    fun `tints and light go back with the ink they lie on`() {
        val shares = listOf(EnglishRewindShare(words[2], 0.4f, 0.6f), EnglishRewindShare(words[3], 0f, 0.6f))
        val lit = listOf(words[1], words[2], words[3]).map { EnglishGlowReveal(it, 1f, null) }
        assertEquals(listOf(lit[0], EnglishGlowReveal(words[2], 0.4f, 0.6f)), shares.cap(lit))
        assertEquals(lit, emptyList<EnglishRewindShare>().cap(lit))
    }

    @Test
    fun `a word after the silence never reads as running on from the one before it`() {
        // Al-Minshawi's 2:17: "light" ends as the voice falls, "and" comes after the whole repeat.
        val said = listOf(1 to 1200, 2 to 2240, 3 to 3120, 4 to 3760, 5 to 4880, 6 to 6200, 7 to 8880, 8 to 11040, 9 to 11480,
            10 to 12600, 11 to 13200, 12 to 14080, 6 to 17160, 7 to 19960, 8 to 22160, 9 to 22600, 10 to 23640, 11 to 24280,
            12 to 25120, 13 to 26400, 14 to 27800, 15 to 28240, 16 to 29320, 17 to 29960, 18 to 31360)
            .zipWithNext { (word, at), (_, next) -> Segment(word, at.toLong(), next.toLong()) }
        val prose = "Their example is that of one who kindled a fire, but when it illuminated what was around him, " +
            "Allah took away their light and left them in darkness [so] they could not see."
        val glosses = listOf("Their example", "(is) like (the) example", "(of) the one who", "kindled", "a fire", "then when",
            "it illuminated", "what", "(was) around him", "took away", "Allah", "their light", "and left them", "in",
            "darkness[es]", "(so) not", "(do) they see")
        val alignment = EnglishWordAlignment.align(prose, glosses)!!
        val held = RepeatRewind.heldToBreath(said, RepeatRewind.plan(said, listOf(15_500L..17_500L)))
        val tuning = InkEngine.Tuning()
        val plan = englishPresentationPlan(alignment, held, 1200L, emptyList(), null, tuning.englishSmoothMs, tuning.englishLeadMs, tuning.englishEaseMs)
        val light = prose.indexOf("light")..prose.indexOf("light") + 4
        fun at(character: Float) = character / prose.length
        val before = englishWordExposure(plan, at(light.first - 1f), at(light.last + 1f))!!
        // The leaf names "and"'s start by the end of "light", give or take a rounding.
        for (hair in listOf(0f, 1e-4f, 5e-4f)) {
            val and = englishWordExposure(plan, at(light.last + 1f - hair), at(light.last + 5f))!!
            assertTrue("off by $hair: ${before.endMs} -> ${and.startMs}", and.startMs - before.endMs > 5_000)
        }
    }

    @Test
    fun `a front resting at a word through a stop has not begun it`() {
        assertEquals(-1f, englishPaperInkBegun(0f, 3), 0f)
        assertEquals(-1f, englishPaperInkBegun(-1f, 3), 0f)
        assertEquals(0.1f, englishPaperInkBegun(0.1f, 3), 0f)
    }

    @Test
    fun `the scrolling gloss is inked by the time the voice falls`() {
        // Word 3 is timed to 4000 but the voice falls at 3300, in a breath too shallow for the English holds.
        val said = listOf(Segment(1, 0, 1000), Segment(2, 1000, 2000), Segment(3, 2000, 4000), Segment(2, 4000, 5000),
            Segment(3, 5000, 6000), Segment(4, 6000, 7000))
        val plans = RepeatRewind.plan(said, listOf(3300L..3950L))
        val held = RepeatRewind.heldToBreath(said, plans)
        assertEquals(plans.single().startMs, held[2].endMs)
        assertEquals(said.toMutableList().also { it[2] = held[2] }, held)
        fun clock(segments: List<Segment>) = EnglishScrollClock.of(IntArray(4) { 8 }, IntArray(4) { it + 1 }, { it }, segments, 90f) { null }!!
        assertEquals(1f, clock(held).progress(2, plans.single().startMs)!!, 0.02f)
        assertTrue(clock(said).progress(2, plans.single().startMs)!! < 0.8f)
    }

    @Test
    fun `the travel follows the breath and stays home after it`() {
        val said = listOf(Segment(1, 0, 1000), Segment(2, 1000, 4000), Segment(1, 4000, 5000), Segment(2, 5000, 6000))
        val plans = RepeatRewind.plan(said, listOf(3000L..3900L))
        val plan = plans.single()
        assertEquals(0f, RepeatRewind.travel(plans, 1, plan.startMs), 0f)
        assertTrue(RepeatRewind.travel(plans, 1, (plan.startMs + plan.landMs) / 2) in 0.4f..0.8f)
        assertEquals(1f, RepeatRewind.travel(plans, 2, plan.landMs), 0f)
        assertEquals(1f, RepeatRewind.travel(plans, 2, 4800L), 0f)
        assertEquals(0f, RepeatRewind.travel(plans, 0, 500L), 0f)
    }
}

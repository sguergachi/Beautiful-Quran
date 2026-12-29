package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.ENGLISH_CONDUCTOR_IDLE_TARGET
import com.beautifulquran.domain.ENGLISH_CONDUCTOR_INERTIA_MS
import com.beautifulquran.domain.EnglishConductor
import com.beautifulquran.domain.EnglishWashPlan
import com.beautifulquran.domain.englishConduct
import com.beautifulquran.domain.englishConductorStops
import com.beautifulquran.domain.englishPresentedPlans
import com.beautifulquran.domain.englishRepeatSpans
import com.beautifulquran.domain.englishTautString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EnglishConductorTest {
    /** Twelve four-letter words "word word ..." (59 characters). */
    private val text = List(12) { "word" }.joinToString(" ")
    private val words = Regex("\\S+").findAll(text).map { it.range }.toList()

    private val letterCount = words.sumOf { it.count() }

    /** The printed edge (a share of the text) after a share of its letters: blanks take no time, as in a real plan. */
    private fun printed(lettersShare: Float): Float {
        var left = lettersShare.coerceIn(0f, 1f) * letterCount
        for (word in words) {
            if (left <= word.count()) return (word.first + left) / text.length
            left -= word.count()
        }
        return 1f
    }

    /** A printed edge back to its share of letters. */
    private fun letters(edge: Float): Float {
        val at = edge * text.length
        var count = 0f
        for (word in words) {
            if (at <= word.first) break
            count += minOf(at - word.first, word.count().toFloat())
        }
        return count / letterCount
    }

    /** Each word inked in [fillMs] of its [periodMs], then still: the stop-start the leaf showed. */
    private fun steps(periodMs: Long, fillMs: Long, startMs: Long = 0): (Long) -> Float = { at ->
        val t = (at - startMs).coerceAtLeast(0)
        val word = (t / periodMs).toInt()
        if (word >= words.size) 1f else {
            val into = ((t - word * periodMs).toFloat() / fillMs).coerceAtMost(1f)
            printed((word + into) / words.size)
        }
    }

    private fun ramp(durationMs: Long): (Long) -> Float = { at -> printed(at.toFloat() / durationMs) }

    @Test
    fun `the taut string keeps its ends, stays in the tube and never runs backward`() {
        val n = 50
        val lower = FloatArray(n + 1) { maxOf(0f, (it - 10) / 40f) }
        val upper = FloatArray(n + 1) { minOf(1f, it / 30f) }
        val path = englishTautString(lower, upper, 0f, 1f)
        assertEquals(0f, path[0], 0f)
        assertEquals(1f, path[n], 0f)
        for (i in 0..n) assertTrue("in the tube at $i", path[i] >= lower[i] - 1e-5f && path[i] <= upper[i] + 1e-5f)
        for (i in 1..n) assertTrue(path[i] >= path[i - 1] - 1e-6f)
        // A tube wide enough for a straight line gets exactly the straight line.
        val wide = englishTautString(FloatArray(11) { 0f }, FloatArray(11) { 1f }, 0f, 1f)
        for (i in 0..10) assertEquals(i / 10f, wide[i], 1e-5f)
    }

    @Test
    fun `a verse that already flows is left exactly as planned`() {
        val conductor = englishConduct(0, 7_200, longArrayOf(0, 7_200), words, text.length, planEdge = ramp(7_200))
        assertNotNull(conductor)
        assertTrue(conductor!!.phrases.all { it.toleranceMs == 0f })
        for (t in listOf(0L, 1_000L, 3_333L, 7_000L)) assertEquals(t, conductor.presentedMs(t))
    }

    @Test
    fun `a stepping verse is re-timed to flow without moving any word past its tolerance`() {
        val plan = steps(periodMs = 600, fillMs = 300)
        val conductor = englishConduct(0, 7_200, longArrayOf(0, 7_200), words, text.length, planEdge = plan)!!
        val tau = maxOf(conductor.phrases.single().toleranceMs, ENGLISH_CONDUCTOR_INERTIA_MS)
        assertTrue("it needed re-timing", conductor.phrases.single().toleranceMs > 0f)
        assertTrue("and flows within the target", conductor.phrases.single().idle <= ENGLISH_CONDUCTOR_IDLE_TARGET)
        for (t in 0L..7_200L step 20L) {
            assertTrue("no word moves more than its tolerance at $t",
                abs(conductor.presentedMs(t) - t) <= tau + 20)
        }
        // The edge it presents is never still for a visible beat (the 140 ms speed span) of connected reading.
        for (t in 600L..6_460L step 20L) {
            assertTrue("moving at $t", plan(conductor.presentedMs(t + 140)) > plan(conductor.presentedMs(t)))
        }
        assertEquals(0L, conductor.presentedMs(0))
        assertEquals(7_200L, conductor.presentedMs(7_200))
    }

    @Test
    fun `the reciter's tempo is kept exactly wherever the light does not stall`() {
        // Six words read quickly then slowly (a madd), always moving; then six stepping words.
        val stepping = steps(periodMs = 600, fillMs = 300)
        val plan = { at: Long ->
            when {
                at < 1_200 -> printed(.25f * at / 1_200)
                at < 4_000 -> printed(.25f + .25f * (at - 1_200) / 2_800)
                else -> stepping(at - 4_000 + 3_600)
            }
        }
        val conductor = englishConduct(0, 7_600, longArrayOf(0, 7_600), words, text.length, inertiaMs = 0f, planEdge = plan)!!
        assertTrue("the stepping half is re-timed", conductor.phrases.single().toleranceMs > 0f)
        // (The first ramp eases in from rest at the stop, so the opening 300 ms may shift by a frame.)
        for (t in 300L..3_500L step 20L) assertEquals("voice-true at $t", t, conductor.presentedMs(t))
        assertTrue((4_200L..7_400L step 20L).any { conductor.presentedMs(it) != it })
    }

    @Test
    fun `inertia damps a sudden change of pace without leaving the voice`() {
        // Quick for two seconds, then a third of the speed: the plan switches pace in one step.
        val plan = { at: Long -> printed(if (at < 2_000) at * .6f / 2_000 else .6f + .4f * (at - 2_000) / 4_000) }
        // Read in letters: the printed edge leaps each blank, by design.
        fun edges(c: EnglishConductor?) = (0L..6_000L step 20L).map { letters(plan(c?.presentedMs(it) ?: it)) }
        fun jolt(e: List<Float>) = e.windowed(3).maxOf { (a, b, c) -> abs(c - 2 * b + a) }
        val held = englishConduct(0, 6_000, longArrayOf(0, 6_000), words, text.length, planEdge = plan)!!
        val still = englishConduct(0, 6_000, longArrayOf(0, 6_000), words, text.length, inertiaMs = 0f, planEdge = plan)
        assertTrue("the pace changes gradually", jolt(edges(held)) < jolt(edges(still)) * .25f)
        for (t in 0L..6_000L step 20L) {
            assertTrue("within the inertia bound at $t", abs(held.presentedMs(t) - t) <= ENGLISH_CONDUCTOR_INERTIA_MS + 20)
        }
        assertEquals(0L, held.presentedMs(0))
        assertEquals(6_000L, held.presentedMs(6_000))
    }

    @Test
    fun `each phrase gets its own tolerance and a pause stays exactly where it was`() {
        // A flowing first phrase, a real pause, then a stepping second phrase.
        val pauseFrom = 4_000L
        val pauseTo = 5_000L
        val stepping = steps(periodMs = 800, fillMs = 200)
        val half = stepping(4_800) // six words in, at a word's end
        val plan = { at: Long ->
            when {
                at < pauseFrom -> printed(letters(half) * at / pauseFrom)
                at < pauseTo -> half
                else -> stepping(4_800 + (at - pauseTo) * 2)
            }
        }
        val stops = englishConductorStops(0, 10_000, listOf(AudibleSilence(pauseFrom, pauseTo)))
        val conductor = englishConduct(0, 10_000, stops, words, text.length, planEdge = plan)!!
        val first = conductor.phrases.first { it.endMs <= pauseFrom }
        val last = conductor.phrases.first { it.startMs >= pauseTo }
        assertEquals("the flowing phrase is untouched", 0f, first.toleranceMs, 0f)
        assertTrue("the stepping phrase is re-timed", last.toleranceMs > 0f)
        for (t in pauseFrom..pauseTo step 100L) assertEquals(half, plan(conductor.presentedMs(t)), .0001f)
        assertEquals(pauseFrom, conductor.presentedMs(pauseFrom))
        assertEquals(pauseTo, conductor.presentedMs(pauseTo))
    }

    @Test
    fun `repeated stretches are stops`() {
        val segments = listOf(Segment(1, 0, 500), Segment(2, 500, 1000), Segment(2, 1000, 1400),
            Segment(1, 1400, 1800), Segment(3, 1800, 2500))
        assertEquals(listOf(1_000L..1_800L), englishRepeatSpans(segments))
        val stops = englishConductorStops(0, 2_500, emptyList(), englishRepeatSpans(segments))
        assertEquals(listOf(0L, 1_000L, 1_800L, 2_500L), stops.toList())
    }

    @Test
    fun `a plan rebuilt mid-verse keeps its conducted plan until the new one arrives`() {
        fun plan(tag: Int) = EnglishWashPlan(emptyList(), emptyMap(), repeatFallbacks = tag)
        val raw = mapOf(1 to plan(1))
        val conducted = mapOf(1 to plan(2))
        assertEquals(raw, englishPresentedPlans(raw, null))
        assertEquals(conducted, englishPresentedPlans(raw, raw to conducted))
        // A pause pinned mid-verse rebuilds the raw plan: the old conducted one stays drawn,
        // never the raw plan up to ~300 ms off it (the edge stepped back, then forward).
        val rebuilt = mapOf(1 to plan(3), 2 to plan(4))
        assertEquals(mapOf(1 to plan(2), 2 to plan(4)), englishPresentedPlans(rebuilt, raw to conducted))
    }
}

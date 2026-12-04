package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.AudibleSilence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EnglishConductorTest {
    /** Twelve four-letter words "word word ..." (59 characters). */
    private val text = List(12) { "word" }.joinToString(" ")
    private val words = Regex("\\S+").findAll(text).map { it.range }.toList()

    /** Each word inked in [fillMs] of its [periodMs], then still: the stop-start the leaf showed. */
    private fun steps(periodMs: Long, fillMs: Long, startMs: Long = 0): (Long) -> Float = { at ->
        val t = (at - startMs).coerceAtLeast(0)
        val word = (t / periodMs).toInt()
        if (word >= words.size) 1f else {
            val into = ((t - word * periodMs).toFloat() / fillMs).coerceAtMost(1f)
            val range = words[word]
            (range.first + (range.count() + if (word < words.lastIndex) 1 else 0) * into) / text.length
        }
    }

    private fun ramp(durationMs: Long): (Long) -> Float = { at -> (at.toFloat() / durationMs).coerceIn(0f, 1f) }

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
        val conductor = englishConduct(0, 7_200, longArrayOf(0, 7_200), words, text.length, ramp(7_200))
        assertNotNull(conductor)
        assertTrue(conductor!!.phrases.all { it.toleranceMs == 0f })
        for (t in listOf(0L, 1_000L, 3_333L, 7_000L)) assertEquals(t, conductor.presentedMs(t))
    }

    @Test
    fun `a stepping verse is re-timed to flow without moving any word past its tolerance`() {
        val plan = steps(periodMs = 600, fillMs = 300)
        val conductor = englishConduct(0, 7_200, longArrayOf(0, 7_200), words, text.length, plan)!!
        val tau = conductor.phrases.single().toleranceMs
        assertTrue("it needed re-timing ($tau)", tau > 0f)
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
        val split = words[6].first.toFloat() / text.length
        val stepping = steps(periodMs = 600, fillMs = 300)
        val plan = { at: Long ->
            when {
                at < 1_200 -> split * .5f * at / 1_200
                at < 4_000 -> split * (.5f + .5f * (at - 1_200) / 2_800)
                else -> split + (1 - split) * ((stepping(at - 4_000 + 3_600) - stepping(3_600)) /
                    (1 - stepping(3_600))).coerceIn(0f, 1f)
            }
        }
        val conductor = englishConduct(0, 7_600, longArrayOf(0, 7_600), words, text.length, plan)!!
        assertTrue("the stepping half is re-timed", conductor.phrases.single().toleranceMs > 0f)
        for (t in 0L..3_500L step 20L) assertEquals("voice-true at $t", t, conductor.presentedMs(t))
        assertTrue((4_200L..7_400L step 20L).any { conductor.presentedMs(it) != it })
    }

    @Test
    fun `each phrase gets its own tolerance and a pause stays exactly where it was`() {
        // A flowing first phrase, a real pause, then a stepping second phrase.
        val pauseFrom = 4_000L
        val pauseTo = 5_000L
        val half = .5f
        val stepping = steps(periodMs = 800, fillMs = 200)
        val plan = { at: Long ->
            when {
                at < pauseFrom -> half * at / pauseFrom
                at < pauseTo -> half
                else -> half + (1 - half) * stepping((at - pauseTo) * 2)
            }
        }
        val stops = englishConductorStops(0, 10_000, listOf(AudibleSilence(pauseFrom, pauseTo)))
        val conductor = englishConduct(0, 10_000, stops, words, text.length, plan)!!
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
}

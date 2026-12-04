package com.beautifulquran.ui.reader

import com.beautifulquran.domain.AudibleSilence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EnglishFlowEdgeTest {
    /** Words inked in a third of their period, then still: the stop/go the leaf showed. */
    private fun steps(periodMs: Long = 450, fillMs: Long = 150, words: Int = 12): (Long) -> Float = { at ->
        val t = at.coerceAtLeast(0)
        val word = (t / periodMs).toInt().coerceAtMost(words)
        val into = (t - word * periodMs).coerceAtMost(fillMs)
        if (word >= words) words.toFloat() else word + into.toFloat() / fillMs
    }

    private fun speeds(edge: (Long) -> Float, from: Long, to: Long): List<Float> =
        (from until to step 10L).map { (edge(it + 10) - edge(it)) / 10f }

    @Test
    fun `a stop and go step train flows once blurred`() {
        val raw = steps()
        val stops = longArrayOf(0, 12 * 450L)
        val smooth = { at: Long -> englishFlowEdge(at, stops, edgeAt = raw) }
        val window = 900L..4_500L
        val rawSpeeds = speeds(raw, window.first, window.last)
        val smoothSpeeds = speeds(smooth, window.first, window.last)
        val rawIdle = rawSpeeds.count { it < rawSpeeds.average() * .25 } / rawSpeeds.size.toFloat()
        val smoothIdle = smoothSpeeds.count { it < smoothSpeeds.average() * .25 } / smoothSpeeds.size.toFloat()
        assertTrue("the step train stands still most of the time ($rawIdle)", rawIdle > .5f)
        assertEquals("the blurred edge never stands still", 0f, smoothIdle, 0f)
        assertTrue("and its speed stays within a steady band",
            smoothSpeeds.max() / smoothSpeeds.min() < 1.15f)
    }

    @Test
    fun `a word keeps its time rather than being moved by the blur`() {
        val raw = steps()
        val stops = longArrayOf(0, 12 * 450L)
        // Each word's midpoint stays within a few tens of ms of where the plan
        // reached it: a symmetric kernel adds no delay.
        for (word in 2..9) {
            val mid = word + .5f
            fun reach(edge: (Long) -> Float): Long = (0L..6_000L).first { edge(it) >= mid }
            val shift = abs(reach { englishFlowEdge(it, stops, edgeAt = raw) } - reach(raw))
            assertTrue("word $word moved $shift ms", shift <= 120)
        }
    }

    @Test
    fun `the blur is nothing at a stop and the edge is the plan's there`() {
        val plan = steps()
        // The plan itself holds through its pause: time stands still there.
        val raw = { at: Long -> plan(if (at <= 1_800) at else if (at <= 2_700) 1_800 else at - 900) }
        val pause = AudibleSilence(1_800, 2_700)
        val stops = englishFlowStops(0, 12 * 450L + 900, listOf(pause))
        for (at in listOf(0L, 1_800L, 2_700L, 12 * 450L + 900)) {
            assertEquals(raw(at), englishFlowEdge(at, stops, edgeAt = raw), 1e-4f)
        }
        // Inside the pause the edge holds: the kernel cannot reach out of it.
        val held = raw(1_800)
        for (at in 1_810L..2_690L step 50L) {
            assertEquals("moved inside the pause at $at", held, englishFlowEdge(at, stops, edgeAt = raw), 1e-3f)
        }
    }

    @Test
    fun `a short silence is not a stop`() {
        val stops = englishFlowStops(0, 5_000, listOf(AudibleSilence(1_000, 1_100)))
        assertEquals(listOf(0L, 5_000L), stops.toList())
    }

    @Test
    fun `the blurred edge never runs backward`() {
        val plan = steps()
        val raw = { at: Long -> plan(if (at <= 1_800) at else if (at <= 2_700) 1_800 else at - 900) }
        val stops = englishFlowStops(0, 12 * 450L + 900, listOf(AudibleSilence(1_800, 2_700)))
        var last = -1f
        for (at in 0L..6_300L step 5L) {
            val edge = englishFlowEdge(at, stops, edgeAt = raw)
            assertTrue("retreat at $at: $edge < $last", edge >= last - 1e-4f)
            last = edge
        }
    }
}

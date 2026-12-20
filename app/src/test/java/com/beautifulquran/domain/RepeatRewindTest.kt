package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rewind pulse leads the eye back through the silence before a repeat. */
class RepeatRewindTest {
    private fun seg(position: Int, start: Long, end: Long) = Segment(position, start, end)

    /** Words 1–7 forward, then 3–7 again. Word 7 is held 6000–7600; the voice returns at 7600. */
    private val repeat = listOf(
        seg(1, 0, 1000), seg(2, 1000, 2000), seg(3, 2000, 3000), seg(4, 3000, 4000),
        seg(5, 4000, 5000), seg(6, 5000, 6000), seg(7, 6000, 7600),
        seg(3, 7600, 8600), seg(4, 8600, 9600), seg(5, 9600, 10600), seg(6, 10600, 11600),
        seg(7, 11600, 12600), seg(8, 12600, 13600),
    )

    private fun cover(plans: List<RepeatRewind.Plan>, occurrence: Int, ms: Long, position: Int) =
        RepeatRewind.cover(plans, repeat, occurrence, ms, position, depth = 0.5f, pulse = 0.4f)

    @Test
    fun `a far jump back plans one rewind from the furthest word to the target`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6800L..7600L))
        assertEquals(1, plans.size)
        val plan = plans.single()
        assertEquals(7, plan.from)
        assertEquals(3, plan.to)
        assertEquals(6, plan.preIndex)
        assertEquals(7, plan.jumpIndex)
        // The chain ends when it re-says the furthest word.
        assertEquals(11, plan.endIndex)
        assertEquals(6800L, plan.startMs)
    }

    @Test
    fun `a jump of one word is not a rewind`() {
        val near = listOf(seg(1, 0, 1000), seg(2, 1000, 2000), seg(1, 2000, 3000), seg(2, 3000, 4000))
        assertTrue(RepeatRewind.plan(near).isEmpty())
    }

    @Test
    fun `a jump from inside an earlier repeat is not a rewind`() {
        // 1..6, back to 4, then from 5 (below the high water 6) back to 1.
        val nested = listOf(
            seg(1, 0, 100), seg(2, 100, 200), seg(3, 200, 300), seg(4, 300, 400),
            seg(5, 400, 500), seg(6, 500, 600), seg(4, 600, 700), seg(5, 700, 800),
            seg(1, 800, 900),
        )
        val plans = RepeatRewind.plan(nested, settings = RepeatRewind.Settings(minDistance = 2))
        assertEquals(listOf(6), plans.map { it.from })
    }

    @Test
    fun `the words fade newest first on a steady beat and all land before the voice returns`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6800L..7600L)).single()
        val beats = (7 downTo 3).map { plan.startMs + (7 - it) * plan.stepMs }
        // Evenly spaced, newest first.
        beats.zipWithNext().forEach { (a, b) -> assertEquals(plan.stepMs, b - a) }
        // The target finishes fading by the time the voice comes back.
        assertTrue(beats.last() + plan.fadeMs <= plan.jumpMs)
        // At the first word's beat nothing further back has started.
        val atFirstBeat = plan.startMs + plan.fadeMs / 2
        assertTrue(cover(listOf(plan), 6, atFirstBeat, 7) > 0f)
        assertEquals(0f, cover(listOf(plan), 6, atFirstBeat, 4), 0f)
        assertEquals(0f, cover(listOf(plan), 6, atFirstBeat, 3), 0f)
        // Words outside the rewind are never touched.
        assertEquals(0f, cover(listOf(plan), 6, 7550, 2), 0f)
        assertEquals(0f, cover(listOf(plan), 6, 7550, 8), 0f)
        // Landed: every rewound word rests at the depth.
        for (p in 3..7) assertEquals(0.5f, cover(listOf(plan), 6, 7550, p), 1e-4f)
    }

    @Test
    fun `a shorter silence plays the same words at a quicker tempo`() {
        val long = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L)).single()
        val short = RepeatRewind.plan(repeat, quiet = listOf(7200L..7600L)).single()
        assertTrue(short.stepMs < long.stepMs)
        assertTrue(short.startMs + 4 * short.stepMs + short.fadeMs <= short.jumpMs)
    }

    @Test
    fun `a long silence never drags slower than the tempo limit`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6000L..7600L),
            settings = RepeatRewind.Settings(maxStepMs = 200L)).single()
        assertEquals(200L, plan.stepMs)
        assertEquals(6000L, plan.startMs)
        // Landed early: the target rests faded until the voice returns.
        assertTrue(plan.startMs + 4 * plan.stepMs + plan.fadeMs < plan.jumpMs - 90L)
    }

    @Test
    fun `with no pause known a contiguous timing still gets a short rewind in the held word's tail`() {
        val plan = RepeatRewind.plan(repeat).single()
        assertTrue(plan.startMs >= 6000L)
        assertTrue(plan.jumpMs - plan.startMs <= 450L)
    }

    @Test
    fun `each word dips on its beat then settles, smoothly`() {
        assertEquals(0f, RepeatRewind.envelope(0f, 0.4f), 0f)
        assertEquals(1.4f, RepeatRewind.envelope(0.45f, 0.4f), 1e-4f)
        assertEquals(1f, RepeatRewind.envelope(1f, 0.4f), 0f)
        var last = 0f
        for (i in 1..45) {
            val v = RepeatRewind.envelope(i / 100f, 0.4f)
            assertTrue(v >= last)
            last = v
        }
    }

    @Test
    fun `the repeat wash lifts each faded word back as it is re-said`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6800L..7600L))
        // Saying the target: it lifts across its own word; the rest still wait faded.
        assertEquals(0.5f, cover(plans, 7, 7600, 3), 1e-4f)
        assertTrue(cover(plans, 7, 8100, 3) in 0.01f..0.49f)
        assertEquals(0f, cover(plans, 7, 8600, 3), 1e-4f)
        assertEquals(0.5f, cover(plans, 7, 8100, 5), 1e-4f)
        // Further in, the words already re-said are back to full ink.
        assertEquals(0f, cover(plans, 9, 10000, 3), 0f)
        assertEquals(0f, cover(plans, 9, 10000, 4), 0f)
        assertEquals(0.5f, cover(plans, 9, 10000, 7), 1e-4f)
        // Once the chain re-says the furthest word and moves on, nothing is covered.
        assertEquals(0f, cover(plans, 12, 12700, 7), 0f)
    }

    @Test
    fun `nothing is covered before the silence or with no occurrence`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6800L..7600L))
        assertEquals(0f, cover(plans, 6, 6500, 7), 0f)
        assertEquals(0f, cover(plans, 3, 3500, 3), 0f)
        assertEquals(0f, RepeatRewind.cover(plans, repeat, null, 7000, 7, 0.5f, 0.4f), 0f)
    }
}

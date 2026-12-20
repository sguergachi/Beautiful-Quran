package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.RepeatRewind.UNTOUCHED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One soft edge washes back through the silence before a repeat, to the word the voice returns to. */
class RepeatRewindTest {
    private fun seg(position: Int, start: Long, end: Long) = Segment(position, start, end)

    /** Words 1–7 forward, then 3–7 again. Word 7 is held 6000–7600; the voice returns at 7600. */
    private val repeat = listOf(
        seg(1, 0, 1000), seg(2, 1000, 2000), seg(3, 2000, 3000), seg(4, 3000, 4000),
        seg(5, 4000, 5000), seg(6, 5000, 6000), seg(7, 6000, 7600),
        seg(3, 7600, 8600), seg(4, 8600, 9600), seg(5, 9600, 10600), seg(6, 10600, 11600),
        seg(7, 11600, 12600), seg(8, 12600, 13600),
    )

    private fun shade(plans: List<RepeatRewind.Plan>, occurrence: Int?, ms: Long, position: Int) =
        RepeatRewind.shade(plans, repeat, occurrence, ms, position)

    @Test
    fun `a far jump back plans one rewind from the furthest word to the target`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L)).single()
        assertEquals(7, plan.from)
        assertEquals(3, plan.to)
        assertEquals(6, plan.preIndex)
        assertEquals(7, plan.jumpIndex)
        // The chain ends when it re-says the furthest word.
        assertEquals(11, plan.endIndex)
        assertEquals(6400L, plan.startMs)
        assertEquals(7600L, plan.jumpMs)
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
        // Silence before both jumps, so only the high-water rule decides.
        val quiet = listOf(550L..600L, 750L..800L)
        assertEquals(listOf(6), RepeatRewind.plan(nested, quiet).map { it.from })
    }

    @Test
    fun `one edge crosses the words newest first and reaches the target as the voice returns`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L))
        // Before the silence nothing is touched.
        for (p in 3..7) assertEquals(UNTOUCHED, shade(plans, 6, 6400, p), 0f)
        // Partway: the newest word is fully under, the target not yet reached, and
        // exactly one word is mid-edge — the wash is a single continuous edge.
        val mid = (3..7).map { shade(plans, 6, 7000, it) }
        assertEquals(0f, mid[4], 0f)
        assertEquals(1f, mid[0], 0f)
        assertEquals(1, mid.count { it > 0f && it < 1f })
        // The shades never step back: words nearer the target are always inkier.
        assertEquals(mid.sortedDescending(), mid)
        // At the jump the edge has just crossed the target's first letter.
        for (p in 3..7) assertEquals(0f, shade(plans, 6, 7599, p), 0.01f)
        // Words outside the rewind are never touched.
        assertEquals(UNTOUCHED, shade(plans, 6, 7400, 2), 0f)
        assertEquals(UNTOUCHED, shade(plans, 6, 7400, 8), 0f)
    }

    @Test
    fun `the edge moves smoothly - eased out of rest and into the target, never backwards`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L))
        val plan = plans.single()
        var last = -1f
        var biggestStep = 0f
        for (ms in 6400L..7600L step 8) {
            // Total ink covered across all the words, in word units.
            val covered = (3..7).sumOf { (1f - shade(plans, 6, ms, it)).toDouble() }.toFloat()
            assertTrue(covered >= last)
            if (last >= 0f) biggestStep = maxOf(biggestStep, covered - last)
            last = covered
        }
        // No frame jumps more than a small slice of one word.
        assertTrue("step $biggestStep", biggestStep < 0.2f)
        assertEquals(0f, RepeatRewind.ease(0f), 0f)
        assertEquals(1f, RepeatRewind.ease(1f), 0f)
        assertTrue(RepeatRewind.ease(0.05f) < 0.05f)
        assertTrue(RepeatRewind.ease(0.95f) > 0.95f)
        assertEquals(7600L, plan.jumpMs)
    }

    @Test
    fun `long words take longer, so the edge keeps one speed`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L),
            weight = { if (it == 5) 9f else 3f }).single()
        // Words cross in order 7, 6, 5, 4, 3: word 5 takes 9/21 of the run.
        assertEquals(3f / 21f, plan.bounds[0], 1e-5f)
        assertEquals(6f / 21f, plan.bounds[1], 1e-5f)
        assertEquals(15f / 21f, plan.bounds[2], 1e-5f)
        assertEquals(1f, plan.bounds[4], 0f)
    }

    @Test
    fun `it always waits for the silence - a short breath plays quicker, never over the voice`() {
        val short = RepeatRewind.plan(repeat, quiet = listOf(7400L..7600L)).single()
        assertEquals(7400L, short.startMs)
        // Nothing moves while the held word is still being said.
        for (p in 3..7) assertEquals(UNTOUCHED, RepeatRewind.shade(listOf(short), repeat, 6, 7399, p), 0f)
        assertEquals(0f, RepeatRewind.strength(listOf(short), 6, 7399), 0f)
    }

    @Test
    fun `a breath between the voice stopping and the jump does not cut the silence short`() {
        // The voice stops at 6600; an audible in-breath 7000–7250; quiet again until the jump.
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6600L..7000L, 7250L..7600L)).single()
        assertEquals(6600L, plan.startMs)
        // Quiet further back than a breath is the word's own business.
        val apart = RepeatRewind.plan(repeat, quiet = listOf(6100L..6300L, 7250L..7600L)).single()
        assertEquals(7250L, apart.startMs)
    }

    @Test
    fun `the edge holds one steady speed between short eased ends`() {
        // Steady middle: equal time, equal distance, at 1/(1 - 0.15) of the average speed.
        val v = 1f / 0.85f
        assertEquals(v * 0.1f, RepeatRewind.ease(0.5f) - RepeatRewind.ease(0.4f), 1e-5f)
        assertEquals(v * 0.1f, RepeatRewind.ease(0.8f) - RepeatRewind.ease(0.7f), 1e-5f)
        // Continuous at the ends of the ramps.
        assertEquals(RepeatRewind.ease(0.15f - 1e-4f), RepeatRewind.ease(0.15f + 1e-4f), 1e-3f)
        assertEquals(RepeatRewind.ease(0.85f - 1e-4f), RepeatRewind.ease(0.85f + 1e-4f), 1e-3f)
    }

    @Test
    fun `a gap in the timings is a silence even before the audio is read`() {
        val gapped = repeat.toMutableList().also { it[6] = seg(7, 6000, 7000) }
        assertEquals(7000L, RepeatRewind.plan(gapped).single().startMs)
    }

    @Test
    fun `no silence known, no rewind`() {
        // Contiguous timings and no pauses read from the audio yet: nothing to wait for.
        assertTrue(RepeatRewind.plan(repeat).isEmpty())
        // The diagnostics still count the jump it could not rewind.
        assertEquals(1, RepeatRewind.farJumps(repeat))
    }

    @Test
    fun `a long silence is filled all the way to the voice's return`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6100L..7600L)).single()
        assertEquals(6100L, plan.startMs)
        assertEquals(7600L, plan.jumpMs)
    }

    @Test
    fun `the paper deepens in at the start of the run, then holds through the repeat`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L))
        assertEquals(0f, RepeatRewind.strength(plans, 6, 6400), 0f)
        val early = RepeatRewind.strength(plans, 6, 6500)
        assertTrue(early > 0f && early < 0.5f)
        assertEquals(1f, RepeatRewind.strength(plans, 6, 6900), 0f)
        assertEquals(1f, RepeatRewind.strength(plans, 9, 10000), 0f)
        assertEquals(0f, RepeatRewind.strength(plans, 3, 3500), 0f)
    }

    @Test
    fun `each faded word inks back as it is re-said, on the frame clock, with no step`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L))
        // The jump continues from where the run landed: the target fully under.
        assertEquals(0f, shade(plans, 6, 7599, 3), 0.01f)
        assertEquals(0f, shade(plans, 7, 7600, 3), 0f)
        // Saying the target: it inks back across its voiced span, eased; the rest wait faded.
        assertEquals(0.5f, shade(plans, 7, 8100, 3), 1e-4f)
        assertEquals(0f, shade(plans, 7, 8100, 5), 0f)
        // Done by the time the next word starts: the hand-over to UNTOUCHED is seamless.
        assertEquals(1f, shade(plans, 7, 8599, 3), 1e-3f)
        assertEquals(UNTOUCHED, shade(plans, 8, 8600, 3), 0f)
        // Further in, the words already re-said are back to full ink.
        assertEquals(UNTOUCHED, shade(plans, 9, 10000, 4), 0f)
        assertEquals(0.058f, shade(plans, 9, 9800, 5), 0.001f)
        assertEquals(0f, shade(plans, 9, 10000, 7), 0f)
        // Once the chain re-says the furthest word and moves on, nothing is covered.
        assertEquals(UNTOUCHED, shade(plans, 12, 12700, 7), 0f)
        // Never moves backwards while a word is re-said.
        var last = -1f
        for (ms in 7600L..8600L step 10) {
            val v = shade(plans, 7, ms, 3)
            assertTrue(v >= last)
            last = v
        }
    }

    @Test
    fun `nothing is touched outside a rewind or with no occurrence`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L))
        assertEquals(UNTOUCHED, shade(plans, 3, 3500, 3), 0f)
        assertEquals(UNTOUCHED, shade(plans, null, 7000, 7), 0f)
    }
}

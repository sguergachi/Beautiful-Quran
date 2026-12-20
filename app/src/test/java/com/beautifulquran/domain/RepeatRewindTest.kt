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

    /** A floor the 1.2 s fixture pause clears, so these tests read the pause, not the default floor. */
    private val geometry = RepeatRewind.Settings(minWordMs = 200L)

    private fun shade(plans: List<RepeatRewind.Plan>, occurrence: Int?, ms: Long, position: Int) =
        RepeatRewind.shade(plans, repeat, occurrence, ms, position)

    @Test
    fun `a far jump back plans one rewind from the furthest word to the target`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry).single()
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
        assertEquals(listOf(6), RepeatRewind.plan(nested).map { it.from })
    }

    @Test
    fun `one edge crosses the words newest first and reaches the target as the voice returns`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry)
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
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry)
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
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry,
            weight = { if (it == 5) 9f else 3f }).single()
        // Words cross in order 7, 6, 5, 4, 3: word 5 takes 9/21 of the run.
        assertEquals(3f / 21f, plan.bounds[0], 1e-5f)
        assertEquals(6f / 21f, plan.bounds[1], 1e-5f)
        assertEquals(15f / 21f, plan.bounds[2], 1e-5f)
        assertEquals(1f, plan.bounds[4], 0f)
    }

    @Test
    fun `a short breath borrows from the held word so the edge never races`() {
        // Held word 7 runs 6000–7600: five words want 2100 ms, but at most 90% (1440) is borrowed.
        assertEquals(6160L, RepeatRewind.plan(repeat, quiet = listOf(7400L..7600L)).single().startMs)
        // A longer held word gives the full 420 ms a word.
        val long = repeat.toMutableList().also { it[5] = seg(6, 5000, 5100); it[6] = seg(7, 5100, 7600) }
        assertEquals(7600L - 5 * 420L, RepeatRewind.plan(long, quiet = listOf(7400L..7600L)).single().startMs)
    }

    @Test
    fun `a long silence is filled all the way to the voice's return`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6100L..7600L)).single()
        assertEquals(6100L, plan.startMs)
        assertEquals(7600L, plan.jumpMs)
    }

    @Test
    fun `the paper deepens in at the start of the run, then holds through the repeat`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry)
        assertEquals(0f, RepeatRewind.strength(plans, 6, 6400), 0f)
        val early = RepeatRewind.strength(plans, 6, 6500)
        assertTrue(early > 0f && early < 0.5f)
        assertEquals(1f, RepeatRewind.strength(plans, 6, 6900), 0f)
        assertEquals(1f, RepeatRewind.strength(plans, 9, 10000), 0f)
        assertEquals(0f, RepeatRewind.strength(plans, 3, 3500), 0f)
    }

    @Test
    fun `each faded word inks back as it is re-said, on the frame clock, with no step`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry)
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
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = geometry)
        assertEquals(UNTOUCHED, shade(plans, 3, 3500, 3), 0f)
        assertEquals(UNTOUCHED, shade(plans, null, 7000, 7), 0f)
    }
}

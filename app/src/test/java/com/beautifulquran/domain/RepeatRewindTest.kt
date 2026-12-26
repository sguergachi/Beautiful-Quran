package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.RepeatRewind.UNTOUCHED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One soft edge washes back through the silence before a repeat, to the word the voice returns to. */
// Word 3 is re-said 7600–8600; landing 300 ms late, the edge reaches it at 7900.
class RepeatRewindTest {
    private fun seg(position: Int, start: Long, end: Long) = Segment(position, start, end)

    /** Words 1–7 forward, then 3–7 again. Word 7 is held 6000–7600; the voice returns at 7600. */
    private val repeat = listOf(
        seg(1, 0, 1000), seg(2, 1000, 2000), seg(3, 2000, 3000), seg(4, 3000, 4000),
        seg(5, 4000, 5000), seg(6, 5000, 6000), seg(7, 6000, 7600),
        seg(3, 7600, 8600), seg(4, 8600, 9600), seg(5, 9600, 10600), seg(6, 10600, 11600),
        seg(7, 11600, 12600), seg(8, 12600, 13600),
    )

    private val landing = RepeatRewind.Settings(landAfterMs = 300L, landEarlyMs = 0L)

    private fun shade(plans: List<RepeatRewind.Plan>, occurrence: Int?, ms: Long, position: Int) =
        RepeatRewind.shade(plans, occurrence, ms, position)

    @Test
    fun `a far jump back plans one rewind from the furthest word to the target`() {
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = landing).single()
        assertEquals(7, plan.from)
        assertEquals(3, plan.to)
        assertEquals(6, plan.preIndex)
        assertEquals(7, plan.jumpIndex)
        // The chain ends when it re-says the furthest word.
        assertEquals(11, plan.endIndex)
        assertEquals(6400L, plan.startMs)
        assertEquals(7600L, plan.jumpMs)
        // It lands a little after the voice returns.
        assertEquals(7900L, plan.landMs)
    }

    @Test
    fun `the landing waits at most half the target's voiced span`() {
        // Target said 7600–8000 only: it lands by 7800, leaving it time to ink back.
        val short = repeat.toMutableList().also { it[7] = seg(3, 7600, 8000) }
        assertEquals(7800L, RepeatRewind.plan(short, quiet = listOf(6400L..7600L), settings = landing).single().landMs)
        // By default the edge is home 50 ms before the voice is heard.
        val exact = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L)).single()
        assertEquals(7550L, exact.landMs)
    }

    @Test
    fun `the edge runs to where the audio hears the voice come back`() {
        // The timings jump at 7600, but the silence the audio hears runs to 7900.
        val late = RepeatRewind.plan(repeat, quiet = listOf(6400L..7900L)).single()
        assertEquals(6400L, late.startMs)
        assertEquals(7600L, late.jumpMs)
        assertEquals(7850L, late.landMs)
        // Mid-silence at the timed jump the edge is still on its way.
        assertTrue(shade(listOf(late), 7, 7700L, 3) > 0f)
        // The voice comes back at 7400, before the timed jump: it lands just before that.
        assertEquals(7350L, RepeatRewind.plan(repeat, quiet = listOf(6400L..7400L)).single().landMs)
        // Landing time is counted from the voice's return.
        assertEquals(8200L, RepeatRewind.plan(repeat, quiet = listOf(6400L..7900L), settings = landing).single().landMs)
        // A silence that outlasts the word the voice returns to is cut at its end.
        assertEquals(8549L, RepeatRewind.plan(repeat, quiet = listOf(6400L..9000L)).single().landMs)
    }

    @Test
    fun `a silence starting just after the timed jump is the one before it`() {
        // The timed boundary fell on the held word's tail: the voice stops at 7700.
        val plan = RepeatRewind.plan(repeat, quiet = listOf(7700L..8000L)).single()
        assertEquals(7700L, plan.startMs)
        assertEquals(7950L, plan.landMs)
        // Too long after the jump: that quiet belongs to the repeat, not the rewind.
        assertTrue(RepeatRewind.plan(repeat, quiet = listOf(8000L..8300L)).isEmpty())
    }

    @Test
    fun `by default a jump back of one word rewinds too`() {
        val near = listOf(seg(1, 0, 1000), seg(2, 1000, 2000), seg(1, 2000, 3000), seg(2, 3000, 4000))
        val quiet = listOf(1600L..2000L)
        assertEquals(listOf(2 to 1), RepeatRewind.plan(near, quiet).map { it.from to it.to })
        // Asking for two words back leaves it alone.
        assertTrue(RepeatRewind.plan(near, quiet, RepeatRewind.Settings(minDistance = 2)).isEmpty())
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
    fun `landing late, one edge crosses the words newest first and reaches the target after the voice returns`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = landing)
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
        // As the voice returns the edge is still crossing the target; the
        // occurrence turning over does not move it.
        assertEquals(shade(plans, 6, 7600, 3), shade(plans, 7, 7600, 3), 0f)
        assertTrue(shade(plans, 7, 7600, 3) > 0f)
        for (p in 4..7) assertEquals(0f, shade(plans, 7, 7600, p), 0f)
        // It lands on the target's first letter.
        for (p in 3..7) assertEquals(0f, shade(plans, 7, 7899, p), 0.01f)
        // Words outside the rewind are never touched.
        assertEquals(UNTOUCHED, shade(plans, 6, 7400, 2), 0f)
        assertEquals(UNTOUCHED, shade(plans, 6, 7400, 8), 0f)
    }

    @Test
    fun `the edge moves smoothly - eased out of rest and into the target, never backwards`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = landing)
        val plan = plans.single()
        var last = -1f
        var biggestStep = 0f
        for (ms in 6400L..7900L step 8) {
            // Total ink covered across all the words, in word units, across the
            // voice's return.
            val occurrence = if (ms < 7600L) 6 else 7
            val covered = (3..7).sumOf { (1f - shade(plans, occurrence, ms, it)).toDouble() }.toFloat()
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
        for (p in 3..7) assertEquals(UNTOUCHED, RepeatRewind.shade(listOf(short), 6, 7399, p), 0f)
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
    fun `it sets off as the voice falls, gently enough that the eye ends the last word`() {
        val plans = RepeatRewind.plan(repeat, listOf(6400L..7600L))
        assertEquals(6400L, plans.single().startMs)
        assertEquals(UNTOUCHED, shade(plans, 6, 6400, 7), 0f)
        assertTrue(shade(plans, 6, 6450, 7) in 0.95f..0.9999f)
        // Then it draws: a third of the way in time, more than a quarter of the way over the words.
        assertTrue(RepeatRewind.ease(0.35f) > 0.25f)
        // A silence of a blink still leaves the edge most of it.
        assertEquals(7484L, RepeatRewind.plan(repeat, listOf(7400L..7500L)).single().landMs)
    }

    @Test
    fun `the edge draws in like a breath - swelling, then slackening into a moving turn`() {
        for (peak in listOf(0.35f, 0.5f, 0.7f)) {
            val flow = (0 until 200).map { RepeatRewind.ease((it + 1) / 200f, peak) - RepeatRewind.ease(it / 200f, peak) }
            val top = flow.indices.maxByOrNull { flow[it] }!!
            assertEquals(peak, top / 200f, 0.02f)
            // Swells all the way up to the peak and falls all the way after it.
            assertTrue((1..top).all { flow[it] >= flow[it - 1] - 1e-6f })
            assertTrue((top + 1 until 200).all { flow[it] <= flow[it - 1] + 1e-6f })
            // It gathers from rest, never rushes, and is still moving when it turns.
            assertTrue(flow.first() * 200 < 0.05f)
            assertTrue(flow.max() * 200 < 1.6f)
            assertTrue(flow.last() * 200 > 0.5f)
        }
    }

    @Test
    fun `a breath well off the timed mark still carries the rewind`() {
        // The mark falls at 7600 while word 7 is still said; the breath is 8000–9300, word 3 after it.
        val early = repeat.toMutableList().also { it[7] = seg(3, 7600, 10_600) }.take(8)
        val plan = RepeatRewind.plan(early, quiet = listOf(8000L..9300L)).single()
        assertEquals(8000L, plan.startMs)
        assertEquals(9250L, plan.landMs)
        // Until the breath the words keep their coat; once home they are unread.
        assertEquals(UNTOUCHED, shade(listOf(plan), 7, 7800L, 7))
        assertEquals(0f, shade(listOf(plan), 7, 9300L, 3))
        // A pause after the word is said again is no breath before it.
        assertTrue(RepeatRewind.plan(early, quiet = listOf(9400L..10_400L)).isEmpty())
        // The mark can also fall late, the repeat already begun inside the held word.
        val late = RepeatRewind.plan(repeat, quiet = listOf(6700L..7100L)).single()
        assertEquals(6700L, late.startMs)
        assertTrue(late.landMs < 7600L)
        assertEquals(0f, shade(listOf(late), 6, 7300L, 5))
    }

    @Test
    fun `a pause beside a short word is not taken for the silence at the jump`() {
        // Hudhaify 3:114: word 3 re-said in 140 ms with no breath, then a stop.
        val brief = repeat.toMutableList().also { it[7] = seg(3, 7600, 7740) }.take(8)
        assertTrue(RepeatRewind.plan(brief, quiet = listOf(7863L..7990L)).isEmpty())
        // Word 7 held only 300 ms, the pause before it running just into it.
        val clipped = repeat.toMutableList().also { it[5] = seg(6, 5000, 7300); it[6] = seg(7, 7300, 7600) }
        assertTrue(RepeatRewind.plan(clipped, quiet = listOf(7000L..7350L)).isEmpty())
        // Ghamdi 10:22: a quiet that ends at the mark is the one, though it began before the held word.
        assertEquals(1, RepeatRewind.plan(clipped, quiet = listOf(7250L..7590L)).size)
    }

    @Test
    fun `a gap in the timings is a silence even before the audio is read`() {
        val gapped = repeat.toMutableList().also { it[6] = seg(7, 6000, 7000) }
        assertEquals(7000L, RepeatRewind.plan(gapped).single().startMs)
    }

    @Test
    fun `every jump back from the furthest word is searched for its silence`() {
        assertEquals(listOf(RepeatRewind.Jump(6000, 7600, repeat.first { it.startMs == 7600L }.endMs)), RepeatRewind.jumpsBack(repeat))
        // A one-word jump counts too; a jump from inside a repeat does not.
        val nested = listOf(seg(1, 0, 100), seg(2, 100, 200), seg(1, 200, 300), seg(3, 300, 400), seg(2, 400, 500))
        assertEquals(listOf(100L to 200L, 300L to 400L), RepeatRewind.jumpsBack(nested).map { it.heldStartMs to it.jumpMs })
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
        val plan = RepeatRewind.plan(repeat, quiet = listOf(6100L..7600L), settings = landing).single()
        // The voice stopped 100 ms into the held word: its own wash gets 200 first.
        assertEquals(6200L, plan.startMs)
        assertEquals(7600L, plan.jumpMs)
        assertEquals(7900L, plan.landMs)
    }

    @Test
    fun `once the repeat is under way the rewound words wait unread for their fresh coat`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L), settings = landing)
        // Landed: the target is unread; the orange coat (drawn from its own
        // progress) lays the new ink, so the old coat never comes back here.
        assertEquals(0f, shade(plans, 7, 7899, 3), 0.01f)
        for (p in 3..7) assertEquals(0f, shade(plans, 7, 7900, p), 0f)
        for (p in 3..7) assertEquals(0f, shade(plans, 9, 10000, p), 0f)
        // Words outside the run are left alone.
        assertEquals(UNTOUCHED, shade(plans, 9, 10000, 8), 0f)
        // Once the chain re-says the furthest word and moves on, nothing is covered.
        assertEquals(UNTOUCHED, shade(plans, 12, 12700, 7), 0f)
    }

    @Test
    fun `a phrase said three times rewinds before each repeat`() {
        // 1..7, 3..7, 3..7, 8: the second 7 ends one repeat and holds the next rewind.
        val thrice = (1..7).map { seg(it, (it - 1) * 1000L, it * 1000L) } +
            (3..7).mapIndexed { i, p -> seg(p, 7000L + i * 1000, 8000L + i * 1000) } +
            (3..7).mapIndexed { i, p -> seg(p, 12000L + i * 1000, 13000L + i * 1000) } + seg(8, 17000, 18000)
        val plans = RepeatRewind.plan(thrice, quiet = listOf(6500L..7000L, 11500L..12000L))
        assertEquals(listOf(6, 11), plans.map { it.preIndex })
        // Word 3 still wears the first repeat's orange at the second jump.
        assertEquals(listOf(false, true), plans.map { it.targetInOrange })
        // The second 7 still being said: the first repeat's.
        assertEquals(6, RepeatRewind.planAt(plans, 11, 11400L)?.preIndex)
        assertTrue(!RepeatRewind.running(plans, 11, 11400L))
        // In the second silence, after the rest, the edge sets off from full ink and undoes every word.
        assertTrue(RepeatRewind.running(plans, 11, 11500L))
        for (p in 3..7) assertEquals(UNTOUCHED, shade(plans, 11, 11500, p), 0f)
        assertEquals(0f, shade(plans, 11, 11990, 7), 0f)
        // Landed: the words wait unread again, not still running.
        assertEquals(0f, shade(plans, 12, 12000, 5), 0f)
        assertTrue(!RepeatRewind.running(plans, 12, 12000L))
    }

    @Test
    fun `words re-said before a further jump back keep their fresh coat`() {
        // 1..7, back to 3 4 5, then back to 3 again and on to 7.
        val chain = (1..7).map { seg(it, (it - 1) * 1000L, it * 1000L) } +
            listOf(3, 4, 5, 3, 4, 5, 6, 7).mapIndexed { i, p -> seg(p, 7000L + i * 1000, 8000L + i * 1000) }
        val plans = RepeatRewind.plan(chain, quiet = listOf(6500L..7000L))
        // First time through, everything waits for its coat.
        for (p in 3..7) assertEquals(0f, shade(plans, 9, 9500, p), 0f)
        // After the second jump 3, 4 and 5 are read ink; 6 and 7 still wait.
        for (p in 3..5) assertEquals(UNTOUCHED, shade(plans, 10, 10000, p), 0f)
        for (p in 6..7) assertEquals(0f, shade(plans, 10, 10000, p), 0f)
        assertEquals(0f, shade(plans, 13, 13500, 7), 0f)
    }

    @Test
    fun `nothing is touched outside a rewind or with no occurrence`() {
        val plans = RepeatRewind.plan(repeat, quiet = listOf(6400L..7600L))
        assertEquals(UNTOUCHED, shade(plans, 3, 3500, 3), 0f)
        assertEquals(UNTOUCHED, shade(plans, null, 7000, 7), 0f)
    }

    @Test
    fun `the run is laid on the heard voice whatever the ink's lead`() {
        // Al-Afasy's 2:17 (12 back to 10) and 2:23 (10 back to 9), as the audio has them.
        val cases = listOf(
            listOf(seg(11, 11000, 12190), seg(12, 12190, 13720), seg(10, 13720, 14600)) to 13347L..13764L,
            listOf(seg(9, 7000, 8280), seg(10, 8280, 9550), seg(9, 9550, 10500)) to 9194L..9624L,
        )
        for ((segments, quiet) in cases) for (lead in listOf(0L, 100L, 200L)) {
            val plan = RepeatRewind.plan(segments, listOf(quiet), RepeatRewind.Settings(leadMs = lead)).single()
            // Heard time is ink time less the lead: the last word is done as the voice stops...
            assertEquals(quiet.first, plan.startMs - lead)
            // ...the edge is home 50 ms before it is heard again.
            assertEquals(quiet.last - 50L, plan.landMs - lead)
        }
        // A lead longer than half a short silence leaves half of it to run in.
        val short = RepeatRewind.plan(repeat, listOf(7400L..7600L), RepeatRewind.Settings(leadMs = 300L)).single()
        assertEquals(7500L, short.startMs)
        // Nor does the breath run over more than a quarter of the first word.
        assertEquals(7800L, short.landMs)
    }

    @Test
    fun `an edge that sets off after the timed jump leaves the words as they were until then`() {
        val plans = RepeatRewind.plan(repeat, listOf(7550L..8000L), RepeatRewind.Settings(leadMs = 100L))
        assertEquals(7650L, plans.single().startMs)
        assertTrue(RepeatRewind.running(plans, 7, 7620L))
        for (p in 3..7) assertEquals(UNTOUCHED, shade(plans, 7, 7620, p), 0f)
        assertTrue(shade(plans, 7, 7900, 7) < 1f)
        assertEquals(0f, shade(plans, 7, 8100, 3), 0f)
    }
}

package com.beautifulquran.ui.reader

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RibbonClothTest {
    private val frame = 1f / 120f

    private class Run(val seconds: Float, val furthest: Float, val top: Float, val widest: Float, val half: Float)

    /** Plays a move to its end, checking on every frame that nothing jumps. */
    private fun play(cloth: RibbonCloth, travel: Float): Run {
        var t = 0f
        var furthest = 0f
        var top = 0f
        var widest = 0f
        var half = 0f
        var paid = cloth.paidOut(travel)
        val from = paid
        var step = Float.NaN
        var tail = cloth.drift(0f)
        while (cloth.moving && t < 10f) {
            cloth.advance(frame, travel)
            t += frame
            val now = cloth.paidOut(travel)
            val moved = now - paid
            // 9000 dp/s² is the hardest pull there is, plus room for the catch.
            if (!step.isNaN()) assertTrue("speed jumped at $t: $step -> $moved", abs(moved - step) < 2.6f)
            val swung = cloth.drift(0f)
            assertTrue("tail jumped at $t: $tail -> $swung", abs(swung - tail) < 1.2f)
            step = moved
            paid = now
            tail = swung
            furthest = maxOf(furthest, now)
            top = maxOf(top, abs(moved) / frame)
            widest = maxOf(widest, abs(swung))
            if (half == 0f && abs(now - from) > travel / 2f) half = t
        }
        assertFalse("never came to rest", cloth.moving)
        return Run(t, furthest, top, widest, half)
    }

    private fun drop(travel: Float) =
        play(RibbonCloth(down = false).apply { release(down = true, travel = travel) }, travel)

    @Test
    fun longerCloth_fallsFaster_andStillLandsInItsGap() {
        var last = 0f
        for (travel in listOf(30f, 90f, 180f, 400f, 700f, 1500f, 2600f)) {
            val run = drop(travel)
            assertTrue("$travel: ${run.top}", run.top > last)
            last = run.top
            assertTrue("$travel gave ${run.furthest - travel}", run.furthest - travel < 8.5f)
            assertTrue("$travel swung ${run.widest}", run.widest < 2.5f)
            assertTrue("$travel took ${run.seconds}", run.seconds < 5f)
        }
        // Four times the length, well under four times the wait.
        assertTrue(drop(720f).half < drop(180f).half * 2.2f)
    }

    @Test
    fun gathering_endsAtTheTip_withoutPassingIt() {
        for (travel in listOf(30f, 180f, 700f, 2600f)) {
            val cloth = RibbonCloth(down = true).apply { release(down = false, travel = travel) }
            var least = travel
            while (cloth.moving) {
                cloth.advance(frame, travel)
                least = minOf(least, cloth.paidOut(travel))
            }
            assertTrue("$travel: $least", least > -0.5f)
            assertEquals(0f, cloth.paidOut(travel), 0f)
            play(RibbonCloth(down = true).apply { release(down = false, travel = travel) }, travel)
        }
    }

    @Test
    fun aTapMidFall_turnsTheClothRoundWithoutAJump() {
        val cloth = RibbonCloth(down = false).apply { release(down = true, travel = 700f) }
        repeat(50) { cloth.advance(frame, 700f) }
        val before = cloth.paidOut(700f)
        val tail = cloth.drift(0f)
        cloth.release(down = false, travel = 700f)
        assertEquals(before, cloth.paidOut(700f), 0f)
        assertEquals(tail, cloth.drift(0f), 0f)
        play(cloth, 700f)
        assertEquals(0f, cloth.paidOut(700f), 0f)
    }

    @Test
    fun theFoldHoldsStill() {
        val cloth = RibbonCloth(down = false).apply { release(down = true, travel = 700f) }
        repeat(60) {
            cloth.advance(frame, 700f)
            assertEquals(0f, cloth.drift(1f), 0.01f)
        }
    }

    @Test
    fun itFallsStraight_andLeansOnceAtMost() {
        for (travel in listOf(30f, 90f, 180f, 400f, 700f, 1500f, 2600f)) {
            val cloth = RibbonCloth(down = false).apply { release(down = true, travel = travel) }
            var last = 0f
            var turns = 0
            var growing = true
            while (cloth.moving) {
                cloth.advance(frame, travel)
                val now = cloth.drift(0f)
                assertTrue("$travel crossed over: $now", now > -0.1f)
                if (cloth.paidOut(travel) < 60f) assertEquals("wiggled at the start", 0f, now, 0f)
                if (growing && now < last - 0.01f) { growing = false; turns++ }
                if (!growing && now > last + 0.01f) { growing = true; turns++ }
                last = now
            }
            assertTrue("$travel turned $turns times", turns <= 1)
        }
        // A short ribbon simply drops; a long one shows a little of the air.
        assertTrue(drop(90f).widest < 0.2f)
        assertTrue("${drop(700f).widest}", drop(700f).widest in 0.8f..2.2f)
    }

    @Test
    fun atRest_itFollowsItsBlock() {
        val cloth = RibbonCloth(down = true)
        assertEquals(300f, cloth.paidOut(300f), 0f)
        assertEquals(420f, cloth.paidOut(420f), 0f)
        assertEquals(114f, ribbonTravelDp(200f, 24f, 48f), 0f)
        assertEquals(0f, ribbonTravelDp(40f, 24f, 48f), 0f)
    }
}

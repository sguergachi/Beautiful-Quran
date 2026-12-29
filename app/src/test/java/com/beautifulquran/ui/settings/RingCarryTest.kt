package com.beautifulquran.ui.settings

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RingCarryTest {
    private val row = Offset(0f, 66f)
    private val hidden = RingCarry.HiddenDp.toFloat()

    @Test fun `a wheel starts wholly under the portrait and ends in its row`() {
        val start = wheelUnder(0f, row, hidden)
        assertTrue(start.getDistance() + WheelDp / 2f <= PortraitRingDp / 2f)
        assertEquals(row, wheelUnder(1f, row, hidden))
    }

    @Test fun `in its row it is clear of the portrait's soft edge`() {
        val edge = PortraitRingDp / 2f + RingCarry.EdgeSoftDp
        assertTrue(wheelUnder(1f, row, hidden).getDistance() - WheelDp / 2f >= edge)
    }

    @Test fun `at rest each place draws its own ring`() {
        val fold = PaperFold(rows = 1, guess = 10, soft = 10) { 100 }
        val rings = RingCarry(fold, listOf(7))
        assertEquals(1f, rings.head.ink(), 0f)
        assertEquals(1f, rings.foot(7).ink(), 0f)
    }
}

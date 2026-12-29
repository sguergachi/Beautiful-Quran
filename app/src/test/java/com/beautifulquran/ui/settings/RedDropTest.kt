package com.beautifulquran.ui.settings

import com.beautifulquran.ui.theme.ShippedNuqtaParams
import com.beautifulquran.ui.theme.nuqtaFeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class RedDropTest {
    private val clock = (0..100).map { it / 100f }

    @Test
    fun theFrontOnlyEverRunsOutwardAndTheDropOnlyThins() {
        clock.zipWithNext { a, b ->
            assertTrue(redDropFrontDp(b) > redDropFrontDp(a))
            assertTrue(redDropPool(b) < redDropPool(a))
        }
    }

    @Test
    fun aSettledDropLeavesNoStainAndHasPassedTheWholeRing() {
        assertEquals(0f, redDropPool(1f), 0f)
        // The ring's far side, from where the drop landed. Its solid red must be
        // past it, or the last frame would jump.
        val farSide = 28f / 2f + hypot(RedDropDx, RedDropDy)
        assertTrue(RedDropDp * (1f - nuqtaFeather(1f, ShippedNuqtaParams)) >= farSide)
    }
}

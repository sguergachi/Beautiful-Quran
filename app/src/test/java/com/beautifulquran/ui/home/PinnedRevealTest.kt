package com.beautifulquran.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedRevealTest {
    @Test
    fun savedPinsLoadingInAreNotANewPin() {
        assertFalse(pinsGrew(seen = PINS_NOT_LOADED, now = 3))
    }

    @Test
    fun onlyAPinMadeRevealsTheBand() {
        assertTrue(pinsGrew(seen = 0, now = 1))
        assertFalse(pinsGrew(seen = 2, now = 2))
        assertFalse(pinsGrew(seen = 2, now = 1))
    }
}

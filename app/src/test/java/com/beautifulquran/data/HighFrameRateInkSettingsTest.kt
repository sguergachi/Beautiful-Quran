package com.beautifulquran.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 120 Hz ink request is opt-out: every reader starts with it on. */
class HighFrameRateInkSettingsTest {

    @Test
    fun `high frame rate ink defaults on and toggles through copy`() {
        assertTrue(Settings().highFrameRateInk)
        val off = Settings().copy(highFrameRateInk = false)
        assertFalse(off.highFrameRateInk)
        assertTrue(off.copy(highFrameRateInk = true).highFrameRateInk)
    }

    @Test
    fun `smooth ink clock defaults on`() {
        assertTrue(Settings().smoothInkClock)
        assertFalse(Settings().copy(smoothInkClock = false).smoothInkClock)
    }
}

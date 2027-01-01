package com.beautifulquran.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatInkColorTest {
    @Test
    fun neutralDialsLeaveTheThemeColourExactlyAsShipped() {
        val orange = Color(0xFFC25F3B)
        assertEquals(orange, repeatInkColor(orange, saturation = 1f, brightness = 1f))
    }

    @Test
    fun saturationScalesChromaAndBrightnessScalesLightnessWithoutMovingHue() {
        val base = Color(0xFFFF8948)
        val grey = repeatInkColor(base, saturation = 0f, brightness = 1f)
        assertEquals(grey.red, grey.green, 0.002f)
        assertEquals(grey.green, grey.blue, 0.002f)

        fun spread(c: Color) = c.red - c.blue
        val muted = repeatInkColor(base, saturation = 0.5f, brightness = 1f)
        assertTrue("less orange as saturation drops", spread(muted) < spread(base))

        fun light(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        assertTrue(light(repeatInkColor(base, 1f, 1.4f)) > light(base))
        assertTrue(light(repeatInkColor(base, 1f, 0.6f)) < light(base))
        assertEquals(base.alpha, muted.alpha, 0f)
    }
}

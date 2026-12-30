package com.beautifulquran.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.lightink.LightInk
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The verse's own layer must hold its words' whole glow (2:58, cut in a line at the margin). */
class GlowReachTest {
    private fun word(glow: Float, light: LightInkTuning? = null, layer: Float = 1f) = ShapedWordBloom.ColorReveal(
        range = 0 until 3, progress = 1f, color = Color.White, layerAlpha = layer, glowRadius = glow, light = light)

    @Test
    fun aLitWordAsksForAllTheRoomItsLightTakes() {
        assertEquals(com.beautifulquran.ui.theme.lightink.LightInkTextures.COARSE_PAD_DP.dp, listOf(word(5f, LightInkTuning(enabled = true))).glowReach())
        assertEquals(com.beautifulquran.ui.theme.lightink.LightInkTextures.COARSE_PAD_DP.dp, listOf(word(1f, LightInkTuning(enabled = true))).glowReach())
        assertTrue(listOf(word(5f)).glowReach() >= glowLayerBleed(5f))
    }

    @Test
    fun wordsWithNoLightAskForNone() {
        assertEquals(0.dp, listOf(word(0f), word(5f, layer = 0f),
            ShapedWordBloom.UpcomingDim(0 until 3, Color.Black, .5f)).glowReach())
    }
}

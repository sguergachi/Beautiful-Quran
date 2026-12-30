package com.beautifulquran.ui.theme.lightink

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

class LightInkTest {
    private val white = floatArrayOf(1f, 1f, 1f)
    private val none = LightInkTuning(enabled = true, fringe = 0f, spread = 0f, corona = 0f, glass = 0f, film = 0f, front = 0f, definition = 0f)

    private fun weights(t: LightInkTuning) = lightInkWeights(t, 5f, .75f, .45f, .6f, .28f, 4.5f, white)

    /** The light one channel puts [r] dp from a point, from its level weights. */
    private fun profile(weights: FloatArray, channel: Int, r: Float): Float {
        var sum = 0f
        for (i in LightInkLevels.indices) {
            val s = LightInkLevels[i]
            sum += weights[i * 3 + channel] * exp(-r * r / (2 * s * s)) / (2 * PI.toFloat() * s * s)
        }
        return sum
    }

    @Test
    fun withEveryEffectAtZeroTheGlowIsColourlessAndKeepsItsStrength() {
        val w = weights(none)
        for (i in 0 until 6) {
            assertEquals(w[i * 3], w[i * 3 + 1], 0f)
            assertEquals(w[i * 3], w[i * 3 + 2], 0f)
        }
        assertEquals(.75f + .45f + .6f, (0 until 6).map { w[it * 3] }.sum(), 1e-5f)
    }

    @Test
    fun dispersionMovesLightWithoutAddingAny() {
        val w = weights(none.copy(spread = 1f))
        for (c in 0..2) assertEquals(1.8f, (0 until 6).map { w[it * 3 + c] }.sum(), 1e-5f)
        // Cool against the letter, warm at the edge.
        assertTrue(profile(w, 2, 0f) > profile(w, 0, 0f))
        assertTrue(profile(w, 0, 20f) > profile(w, 2, 20f))
    }

    @Test
    fun coronaIsARingThatNeverSubtracts() {
        val plain = weights(none)
        val ringed = weights(none.copy(corona = 1f, spread = 1f))
        val ring = FloatArray(18) { ringed[it] - weights(none.copy(spread = 1f))[it] }
        for (c in 0..2) {
            // Its energy is its strength, whatever its radius.
            assertEquals(.45f, (0 until 6).map { ring[it * 3 + c] }.sum(), 1e-4f)
            for (r in 0..40) assertTrue(profile(ringed, c, r.toFloat()) >= 0f)
        }
        assertTrue(profile(ring, 1, 6f) > profile(ring, 1, 0f))
        assertEquals(18, plain.size)
    }

    @Test
    fun blurWeightInterpolatesBetweenLevelsAndClampsOutside() {
        val w = FloatArray(18)
        addBlurWeight(w, 1, 2.6f, 1f)
        assertEquals(1f, w[3 * 3 + 1], 1e-4f)
        val far = FloatArray(18)
        addBlurWeight(far, 0, 90f, 1f)
        assertEquals(1f, far[5 * 3], 0f)
        val mid = FloatArray(18)
        addBlurWeight(mid, 0, sqrt(2.6f * 6.2f), 1f)
        assertEquals(.5f, mid[3 * 3], 1e-4f)
    }

    @Test
    fun prismEdgeIsWholeAtBothEnds() {
        assertEquals(0f, lightInkFrontShift(1f, 200f, 0f), 1e-4f)
        assertEquals(0f, lightInkFrontShift(1f, 200f, 1f), 1e-3f)
        assertTrue(lightInkFrontShift(1f, 200f, .5f) > 0f)
        // No colour's head ever moves backward as the word is said.
        var last = -1f
        for (i in 0..100) {
            val p = i / 100f
            val head = p * 300f + lightInkFrontShift(1f, 200f, p)
            assertTrue(head > last)
            last = head
        }
    }

    @Test
    fun warmthRunsFromWhiteToTheThemesGoldAndTheGlimmerStaysGold() {
        val gold = Color(0xFFFFF0C7)
        assertEquals("off, the shipped glimmer is untouched", gold, lightInkColor(gold, null))
        assertEquals(Color.White, lightInkColor(gold, LightInkTuning(warmth = 0f)))
        assertEquals(gold.blue, lightInkColor(gold, LightInkTuning(warmth = 1f)).blue, 1e-3f)
        val lit = lightInkColor(gold, LightInkTuning(enabled = true, warmth = .15f))
        val readInk = Color(0xFFF3ECDF)
        assertTrue("no yellower than the read words beside it", lit.red - lit.blue < readInk.red - readInk.blue)
    }

    @Test
    fun aRepeatsDialsMoveLightnessAndStrengthAndItStaysOrange() {
        val theme = Color(0xFFFF8948)
        assertEquals("off, the theme's own", theme, lightInkRepeat(theme, null))
        fun at(light: Float, saturation: Float) =
            lightInkRepeat(theme, LightInkTuning(repeatLight = light, repeatSaturation = saturation))
        fun luminance(c: Color) = 0.2126f * c.red.pow(2.2f) + 0.7152f * c.green.pow(2.2f) + 0.0722f * c.blue.pow(2.2f)
        for (s in 0..4) {
            var last = 0f
            for (i in 0..10) {
                val c = at(i / 10f, s / 4f)
                assertTrue("lighter as it is turned up", luminance(c) > last)
                last = luminance(c)
                // Salmon and peach are where blue catches green up.
                assertTrue("orange, not salmon: $c", c.red > c.green + .12f && c.green > c.blue + .08f)
            }
            assertTrue("a dial that is seen to move", last > luminance(at(0f, s / 4f)) * 1.6f)
        }
        assertTrue(at(.5f, 1f).let { it.red - it.blue } > at(.5f, 0f).let { it.red - it.blue } + .2f)
    }

    @Test
    fun definitionTakesTheGlowThatHugsTheStrokeAndLeavesTheRest() {
        val soft = weights(none)
        val clear = weights(none.copy(definition = 1f))
        assertTrue(profile(clear, 1, 1f) < profile(soft, 1, 1f) * .6f)
        assertEquals(profile(soft, 1, 12f), profile(clear, 1, 12f), profile(soft, 1, 12f) * .02f)
    }

    @Test
    fun aLampGoingOutIsWarmInTheAirAndRejoinsWhiteInTheLetters() {
        for (air in listOf(true, false)) {
            // Whole and gone are the same for every colour, and none ever brightens as it goes.
            assertArrayEquals(floatArrayOf(1f, 1f, 1f), lightInkCooling(1f, 1f, air), 0f)
            assertArrayEquals(floatArrayOf(0f, 0f, 0f), lightInkCooling(1f, 0f, air), 0f)
            var last = lightInkCooling(1f, 0f, air).copyOf()
            for (i in 1..20) {
                val now = lightInkCooling(1f, i / 20f, air).copyOf()
                for (c in 0..2) assertTrue(now[c] >= last[c])
                last = now
            }
            assertArrayEquals(floatArrayOf(.5f, .5f, .5f), lightInkCooling(0f, .5f, air), 1e-6f)
        }
        val (red, green, blue) = lightInkCooling(1f, .5f, air = true).toList()
        assertTrue(red > green && green > blue)
        // In the letters, what is left of the light covers white ink: least of it in green.
        val ink = lightInkCooling(1f, .5f, air = false)
        assertTrue(ink[1] < ink[0] && ink[0] < ink[2])
    }

    @Test
    fun aClimbWhitensTheLightAndLeavesARepeatOrange() {
        val gold = Color(0xFFFFF0C7)
        assertEquals(gold, lightInkHotter(gold, 0f, false))
        assertEquals(gold, lightInkHotter(gold, -.4f, false))
        assertTrue(lightInkHotter(gold, 1f, false).blue > gold.blue)
        val orange = lightInkHotter(Color(0xFFFF8948), 2f, true)
        assertTrue(orange.red > orange.green && orange.green > orange.blue + .2f)
    }

    @Test
    fun theFrontsColoursStayPartedBetweenAWordsEnds() {
        val middle = lightInkFrontShift(1f, 200f, .5f)
        assertEquals(middle, lightInkFrontShift(1f, 200f, .1f), 1e-4f)
        assertEquals(middle, lightInkFrontShift(1f, 200f, .9f), 1e-4f)
    }

    @Test
    fun blurIsAGaussianThatKeepsItsLight() {
        val n = 101
        val src = FloatArray(n * n).also { it[n / 2 * n + n / 2] = 1f }
        val out = LightInkField.blur(src, n, n, 5f)
        assertEquals(1f, out.sum(), 1e-3f)
        for (r in listOf(0, 5, 10)) {
            val exact = exp(-r * r / 50f) / (2 * PI.toFloat() * 25f)
            assertEquals(exact, out[n / 2 * n + n / 2 + r], exact * .12f + 1e-5f)
        }
    }

    @Test
    fun shrinkKeepsLightAndPlace() {
        val src = FloatArray(60 * 60).also { it[30 * 60 + 20] = 1f }
        val out = LightInkField.shrink(src, 60, 60, 6.5f, 13f, 13f, 14, 14)
        assertEquals(1f / (6.5f * 6.5f), out.sum(), 1e-5f)
        var x = 0f
        for (i in out.indices) x += out[i] * (i % 14 + .5f)
        assertEquals((20.5f + 13f) / 6.5f, x / out.sum(), 1e-3f)
    }

    @Test
    fun packIsOpaqueAndPeakScaled() {
        val level = floatArrayOf(0f, .1f, .2f)
        assertEquals(.2f, LightInkField.peak(level), 0f)
        assertArrayEquals(
            intArrayOf(0xFF000000.toInt(), 0xFF808080.toInt(), 0xFFFFFFFF.toInt()),
            LightInkField.pack(level, level, level, .2f, .2f, .2f),
        )
        assertEquals(1f, LightInkField.peak(FloatArray(3)), 0f)
    }

    @Test
    fun shipsOn() {
        assertTrue(LightInkTuning().enabled)
    }

    @Test
    fun `a mark hanging past the word's box is measured, on whichever side it hangs`() {
        val stride = 24
        fun over(vararg ink: Pair<Int, Int>) = LightInkField.overhang(
            ByteArray(stride * 20).also { for ((x, y) in ink) it[y * stride + x] = 90 }, stride, 20, 6f, 10f, 8f)
        assertEquals(0f, over(), 0f)
        assertEquals(0f, over(6 to 6, 15 to 13), 0f)
        assertEquals("left", 4f, over(2 to 8, 10 to 8), 0f)
        assertEquals("right", 3f, over(18 to 8), 0f)
        assertEquals("above", 5f, over(10 to 1), 0f)
        assertEquals("below", 2f, over(10 to 15), 0f)
    }

    @Test
    fun aRepeatGoesBackToCreamThroughGoldNotPeach() {
        val cream = Color(0xFFF8F2E4)
        val orange = lightInkRepeat(Color.Red, LightInkTuning())
        for (layer in listOf(.3f, .5f, .7f)) {
            val left = lightInkCooling(LightInkPass.FLAME_COOLING, layer, air = false)
            val even = lightInkCooling(0f, layer, air = false)
            fun mix(from: Float, to: Float, k: Float) = from * (1f - k) + to * k
            // More green and less blue than an even fade: yellower and never pinker.
            assertTrue(mix(cream.green, orange.green, left[1]) > mix(cream.green, orange.green, even[1]))
            assertTrue(mix(cream.blue, orange.blue, left[2]) < mix(cream.blue, orange.blue, even[2]))
        }
    }

    @Test
    fun aRepeatsGlowHasNoCorona() {
        val lamp = none.copy(corona = 1f)
        assertArrayEquals(weights(none), lightInkWeights(lamp, 5f, .75f, .45f, .6f, .28f, 4.5f, white, corona = 0f), 0f)
    }

    @Test
    fun aLettersOutlineRunsBetweenThePixels() {
        // A slanted bar as a font rasterizer would leave it: coverage only.
        val n = 40
        fun depth(x: Int, y: Int) = 4f - kotlin.math.abs((y - 20f) - 0.4f * (x - 20f)) / sqrt(1.16f)
        val glyph = FloatArray(n * n) { (depth(it % n, it / n) + 0.5f).coerceIn(0f, 1f) }
        val out = LightInkField.outline(glyph, n, n)
        for (y in 10..30) for (x in 12..28) {
            val real = depth(x, y)
            if (real !in -3f..3f) continue
            // Within a tenth of a pixel of the true edge, wherever it crosses the grid.
            assertEquals(real, (out[y * n + x] * 255f - 128f) / 16f, 0.1f)
        }
    }

    @Test
    fun `an outline is read only as far as its edges show`() {
        // The faint end of the letter's outside, past the light's own falloff, needs no exact distance.
        val n = 60
        val glyph = FloatArray(n * n) { (6f - kotlin.math.hypot(it % n - 30f, it / n - 30f)).coerceIn(0f, 1f) }
        val out = LightInkField.outline(glyph, n, n)
        for (i in out.indices) {
            val real = 5.5f - kotlin.math.hypot(i % n - 30f, i / n - 30f)
            val read = (out[i] * 255f - 128f) / 16f
            if (real > -2.5f) assertEquals(real.coerceAtMost(7.9f), read, 0.2f) else assertTrue("$real read as $read", read < -2f)
        }
    }

    @Test
    fun `a rim is the brightest a level gets within so many cells of the edge`() {
        val w = 9; val h = 7
        val level = FloatArray(w * h).also { it[3 * w + 4] = 1f; it[1 * w + 4] = .25f }
        val rims = LightInkField.rims(level, w, h)
        assertEquals(0f, rims[0], 0f)
        assertEquals(.25f, rims[1], 0f)
        assertEquals(1f, rims[3], 0f)
        for (i in 1 until rims.size) assertTrue(rims[i] >= rims[i - 1])
    }

    @Test
    fun aHairlineTooFaintForAnOutlineKeepsItsPlace() {
        val glyph = FloatArray(25) { if (it / 5 == 2) 0.4f else 0f }
        val out = LightInkField.outline(glyph, 5, 5)
        assertEquals(-0.1f, (out[12] * 255f - 128f) / 16f, 1e-3f)
        assertTrue((out[2] * 255f - 128f) / 16f <= -7.9f)
    }
}

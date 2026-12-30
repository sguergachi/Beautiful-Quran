package com.beautifulquran.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import kotlin.math.exp

/*
 * The tarjīʿ pulse is light, and only light: the word's brightness rises a
 * little with the voice and falls back a little less. Nothing changes hue.
 *
 * Why it is built this way (docs/GLIMMER.md has the references):
 *  - The eye is at its most sensitive to flicker at exactly the rates tarjīʿ
 *    lives at; a fraction of a percent of modulation is already visible. A
 *    swing of ten percent is plenty, and anything like "dark to white" is a
 *    strobe.
 *  - What makes a thing look bright is the glow around it, not its own
 *    colour — the glyphs are near white already. So the glow carries more of
 *    the swing than the glyphs do.
 *  - Glare is linear in the light that causes it. The page is composited in
 *    gamma space, where a layer's alpha is not its light: twenty percent more
 *    alpha is about fifty percent more luminance. So every swing here is
 *    stated in linear light and converted ([glintGlowAlpha]) — the first cut
 *    scaled alpha directly and a "ten percent" pulse measured sixty.
 *  - A light at full has nowhere to go but white. The glint rests a breath
 *    under its colour ([GLINT_REST_LIGHT]) so a crest is the same hue, brighter.
 */

/** [base] at [level] times its resting light, scaled in linear light so the hue holds. */
internal fun glintLightColor(base: Color, level: Float, rest: Float = GLINT_REST_LIGHT): Color {
    val scale = glintLetterLight(level, rest)
    if (scale == 1f) return base
    val linear = base.convert(ColorSpaces.LinearSrgb)
    return Color(
        red = linear.red * scale,
        green = linear.green * scale,
        blue = linear.blue * scale,
        alpha = base.alpha,
        colorSpace = ColorSpaces.LinearSrgb,
    ).convert(ColorSpaces.Srgb)
}

/** The widest glow layer's colour: the eye's own scatter warms toward its edge. */
internal fun glintVeilColor(base: Color, warmth: Float): Color =
    lerp(base, GlintVeilWarm, warmth.coerceIn(0f, 1f))

private val GlintVeilWarm = Color(0xFFFFC98A)

/** A tarjīʿ's usual rate. */
internal const val GLINT_NOMINAL_PULSE_HZ = 6f

/**
 * The light's response to the voice: a plain low-pass, the same up as down, so
 * the brightness moves as a smooth swell and never snaps. For the Tarjīʿ Lab's
 * preview, which it trails a little; the reader works its light out ahead.
 */
internal class GlintLight {
    private var glow = 0f
    private var lastFrame: Long? = null

    fun next(light: Float, frameNanos: Long, smoothMs: Float): Float {
        val elapsedMs = lastFrame?.let { (frameNanos - it).coerceAtLeast(0L) / 1_000_000f } ?: 0f
        lastFrame = frameNanos
        val target = light.coerceIn(-1f, 1f)
        glow = if (smoothMs <= 0f) target else target + (glow - target) * exp(-elapsedMs / smoothMs)
        return glow
    }
}

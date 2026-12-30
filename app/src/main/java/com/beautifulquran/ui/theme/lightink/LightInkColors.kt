package com.beautifulquran.ui.theme.lightink

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp

/**
 * RuntimeShader is Android 13+. Older devices keep the plain glimmer. Out here
 * and not in [LightInk], which cannot load off a device: unit tests ask too.
 */
val lightInkSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** The theme's [gold] as this light burns: white, with [LightInkTuning.warmth] of the gold left in it. */
internal fun lightInkColor(gold: Color, tuning: LightInkTuning?): Color =
    if (tuning == null) gold else lerp(Color.White, gold, tuning.warmth.coerceIn(0f, 1f))

/**
 * The repeat's orange as this light burns, in place of the theme's [orange]:
 * lightness and strength on their own dials, even to the eye (Oklab). The hue
 * turns from red toward amber as it lightens, for at one hue a lighter orange
 * is peach (#834) and a paler one salmon.
 */
internal fun lightInkRepeat(orange: Color, tuning: LightInkTuning?): Color {
    if (tuning == null) return orange
    val (light, a, b) = lightInkRepeatOklab(tuning)
    return Color(light, a, b, 1f, ColorSpaces.Oklab)
        .convert(ColorSpaces.Srgb)
}

/**
 * [light] with the voice [climb] above where its hold began (0 and up): past
 * full a lamp can only burn whiter. A repeat turns toward its own flame's gold,
 * for its colour is what says it is a repeat. Only the slow climb may do this;
 * a hue that shook with the tarjīʿ would be a flicker.
 */
internal fun lightInkHotter(light: Color, climb: Float, repeat: Boolean): Color = when {
    climb <= 0f -> light
    repeat -> lerp(light, HotOrange, lightInkHeat(climb, repeat = true))
    else -> lerp(light, Color.White, lightInkHeat(climb, repeat = false))
}

private val HotOrange = Color(LIGHT_INK_HOT_ORANGE)

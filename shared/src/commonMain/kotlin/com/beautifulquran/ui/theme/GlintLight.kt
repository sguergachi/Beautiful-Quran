package com.beautifulquran.ui.theme

import kotlin.math.pow

/*
 * How bright a lit word is, in numbers: Android's GlintColor.kt says why, and
 * both apps colour their light with these.
 */

/** Resting light of the glyphs, as a fraction of the glint colour: the headroom
 * a crest rises into. No channel is ever scaled past the colour itself, so the
 * hue cannot drift toward white. */
const val GLINT_REST_LIGHT = 0.8858f

/** Display gamma: luminance of a layer goes as its alpha to this power. */
private const val GLOW_GAMMA = 2.2f

/** How far the swing may be pushed past shipped: [brightness] above 1 counts half. */
fun glintSwingScale(brightness: Float): Float {
    val b = brightness.coerceIn(0f, 2f)
    return if (b <= 1f) b else 1f + (b - 1f) * 0.5f
}

/** Brightness of the word's light for [glow] (−1..1, the smoothed pulse):
 * 1 at rest, up to 1 + [rise] on a crest, down to 1 − [fall] in a trough.
 * [brightness] is the per-reciter scale of the swing; it never moves rest. */
fun glintLightLevel(glow: Float, brightness: Float, rise: Float, fall: Float): Float {
    val swing = if (glow >= 0f) rise * glow else fall * glow
    return 1f + glintSwingScale(brightness) * swing
}

/** Linear-light scale of the glyphs at [level]; full is the colour itself. */
fun glintLetterLight(level: Float, rest: Float = GLINT_REST_LIGHT): Float =
    (rest.coerceIn(0f, 1f) * level).coerceIn(0f, 1f)

/**
 * Strength of one glow layer at [level]. The glow's light swings [gain] times
 * as far as the glyphs': it is where the eye reads brightness. The layer is
 * drawn in [glintLightColor], which already carries the glyphs' share, so the
 * alpha supplies only the rest — through the display gamma, so the swing is
 * the one stated and not its 2.2th power.
 */
fun glintGlowAlpha(resting: Float, level: Float, gain: Float, rest: Float = GLINT_REST_LIGHT, most: Float = 1f): Float {
    if (rest <= 0f) return 0f
    val letters = glintLetterLight(level, rest) / rest.coerceAtMost(1f)
    if (letters <= 0f) return 0f
    val glow = (1f + gain * (level - 1f)).coerceAtLeast(0f)
    return (resting * (glow / letters).pow(1f / GLOW_GAMMA)).coerceIn(0f, most)
}

/** Bloom and veil blur, as multiples of the halo's. */
const val GLOW_BLOOM_RADIUS = 0.28f
const val GLOW_VEIL_RADIUS = 4.5f

/** A tarjīʿ's usual rate. */
const val GLINT_NOMINAL_PULSE_HZ = 6f

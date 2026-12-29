package com.beautifulquran.ui.theme.lightink

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The optical dials of a glowing word (docs/LIGHT_INK.md), tuned in Ink Lab →
 * Light ink. They shape the glimmer the theme already has: its colour,
 * strength, wash, dry-down and tarjīʿ pulse stay where they are.
 */
@Serializable
data class LightInkTuning(
    /** Off draws the plain glimmer: a tint and three blurs. */
    val enabled: Boolean = true,
    /** How much of the theme's gold the light keeps: 0 is white. A repeat's orange has [repeatLight]. */
    val warmth: Float = 1f,
    /** How light a repeat's orange is: 0 is deep terracotta, 1 a light amber. */
    val repeatLight: Float = 0.5f,
    /** How strong that terracotta is: 1 is all the screen can show, which glares on a dark page; 0 is pale clay. */
    val repeatSaturation: Float = 0.5f,
    /** How plainly a letter stands out of its own glow: 0 lets a held note's glow fill the gaps between strokes. */
    val definition: Float = 0.804f,
    /** Lateral colour: how far red and blue land either side of the letter, in dp. */
    val fringe: Float = 0.1867f,
    /** Dispersion of the glow. 1 scales each colour's spread by its real wavelength. */
    val spread: Float = 1.4167f,
    /** Diffraction corona: the faint ring of light around a bright thing. */
    val corona: Float = 0.0573f,
    val coronaRadius: Float = 4.0094f,
    /** Glass: a lit shoulder on each stroke and a thin caustic on its far side. */
    val glass: Float = 0.2415f,
    /** Thin-film colour inside the stroke, drifting as the word dries. */
    val film: Float = 0.1214f,
    /** How far red leads and blue trails along the wash's soft edge. */
    val front: Float = 0.2159f,
    /** A lamp going out: blue leaves the air first and red last, while the letters rejoin white through gold. */
    val cooling: Float = 0.1966f,
    /** The glow a repeated word keeps while its orange is held, as a share of a lit word's. */
    val ember: Float = 0.1539f,
    /** How far the voice moves the light while the reciter holds a letter: up as it climbs, down a little as it falls ([VoiceLight]). 1 swings as far as a tarjīʿ crest. */
    val held: Float = 0.2642f,
)

/**
 * RuntimeShader is Android 13+. Older devices keep the plain glimmer. Out here
 * and not in [LightInk], which cannot load off a device: unit tests ask too.
 */
val lightInkSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Blur widths (dp, σ) of the six levels the shader reads; the first is the glyph itself. */
internal val LightInkLevels = floatArrayOf(0.2f, 0.45f, 1.1f, 2.6f, 6.2f, 15f)

/** Red, green and blue wavelengths over green's: diffraction spreads light in this proportion. */
internal val LightInkWaves = floatArrayOf(1.113f, 1f, 0.845f)

/** How much of the bloom goes at full [LightInkTuning.definition]. */
private const val BLOOM_CLEARED = 0.7f

/** A blur's σ as a share of its framework radius (Skia's own conversion). */
private const val SIGMA_PER_RADIUS = 0.57735f

/** Inner Gaussian of the corona, as a fraction of the outer: together a ring, dark at its centre. */
private const val RING_INNER = 1f / 1.5f

/** Where that ring is brightest, in outer σ. */
private const val RING_PEAK = 1.139f

/**
 * Adds [strength] of a Gaussian of σ [sigma] dp to one channel's [weights],
 * split between the two levels either side of it by log distance. A blur wider
 * than the last level takes the last.
 */
internal fun addBlurWeight(weights: FloatArray, channel: Int, sigma: Float, strength: Float) {
    val levels = LightInkLevels
    var i = 0
    while (i < levels.size - 2 && sigma > levels[i + 1]) i++
    val t = (kotlin.math.ln(sigma.coerceAtLeast(1e-3f) / levels[i]) /
        kotlin.math.ln(levels[i + 1] / levels[i])).coerceIn(0f, 1f)
    weights[i * 3 + channel] += strength * (1f - t)
    weights[(i + 1) * 3 + channel] += strength * t
}

/**
 * How much of each blur level each colour receives, level-major RGB: the
 * glimmer's bloom, halo and veil plus the corona, every one of them scaled by
 * that colour's wavelength. Red therefore reaches further and thinner than
 * blue, which leaves the light cool against the letters and warm at its edge.
 * Pure; [out] is reused between frames.
 */
internal fun lightInkWeights(
    tuning: LightInkTuning,
    glowRadiusDp: Float,
    bloomAlpha: Float,
    haloAlpha: Float,
    veilAlpha: Float,
    bloomRadius: Float,
    veilRadius: Float,
    /** The veil's colour over the light's, per channel (it is warmed toward its edge). */
    veilTint: FloatArray,
    out: FloatArray = FloatArray(18),
    corona: Float = tuning.corona,
): FloatArray {
    out.fill(0f)
    val halo = glowRadiusDp * SIGMA_PER_RADIUS
    for (c in 0..2) {
        // The bloom hugs the stroke, so it is what blurs it.
        val bloom = bloomAlpha * (1f - BLOOM_CLEARED * tuning.definition.coerceIn(0f, 1f))
        val wave = (1f + (LightInkWaves[c] - 1f) * tuning.spread).coerceAtLeast(0.2f)
        if (halo > 0f) {
            addBlurWeight(out, c, halo * bloomRadius * wave, bloom)
            addBlurWeight(out, c, halo * wave, haloAlpha)
            addBlurWeight(out, c, halo * veilRadius * wave, veilAlpha * veilTint[c])
        }
        if (corona > 0f) {
            // The corona is the same light, so it breathes with the halo.
            val strength = corona * haloAlpha
            val outer = tuning.coronaRadius / RING_PEAK * wave
            addBlurWeight(out, c, outer, strength / (1f - RING_INNER * RING_INNER))
            addBlurWeight(out, c, outer * RING_INNER, -strength * RING_INNER * RING_INNER / (1f - RING_INNER * RING_INNER))
        }
    }
    return out
}

/**
 * How far (px) red leads and blue trails green along a wash edge [edge] px
 * wide at [progress]. Nothing at either end, so an unread word stays dark and
 * a finished one is whole in every colour; full for all the travel between, so
 * the colours do not close up at a word's end and part again at the next.
 */
internal fun lightInkFrontShift(front: Float, edge: Float, progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return front * edge * FRONT_SHARE * (minOf(p, 1f - p) / FRONT_OPENS).coerceAtMost(1f)
}

/** The share of a wash's travel over which its colours part, and join again. */
private const val FRONT_OPENS = 0.08f

/**
 * What is left of each colour once a word's light is at [layer] of full.
 *
 * In the [air] a lamp going out cools: blue is the first to leave and red the
 * last. In the letters the light hands over to read ink, which is white, so
 * the colours come back the way a warming lamp finds them: green first, blue
 * last, orange to gold to white. Whole and gone are the same for every colour.
 */
internal fun lightInkCooling(cooling: Float, layer: Float, air: Boolean, out: FloatArray = FloatArray(3)): FloatArray {
    val l = layer.coerceIn(0f, 1f)
    out[0] = if (air) l.pow(1f / (1f + 0.6f * cooling)) else l
    out[1] = if (air) l else l.pow(1f + 0.35f * cooling)
    out[2] = l.pow(if (air) 1f + cooling else 1f / (1f + 0.45f * cooling))
    return out
}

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
    val light = tuning.repeatLight.coerceIn(0f, 1f)
    val hue = (47f + 10f * light) * PI.toFloat() / 180f
    val chroma = 0.075f + 0.125f * tuning.repeatSaturation.coerceIn(0f, 1f)
    return Color(0.65f + 0.2f * light, chroma * cos(hue), chroma * sin(hue), 1f, ColorSpaces.Oklab)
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
    repeat -> lerp(light, HotOrange, (climb * 0.3f).coerceAtMost(1f))
    else -> lerp(light, Color.White, (climb * 0.35f).coerceAtMost(1f))
}

private val HotOrange = Color(0xFFFFB56F)

/** At full [LightInkTuning.front], the most of the soft edge red may lead by. */
private const val FRONT_SHARE = 0.06f

package com.beautifulquran.ui.reader

import androidx.compose.ui.graphics.Color
import com.beautifulquran.ui.theme.ShapedWordBloom.ColorReveal
import com.beautifulquran.ui.theme.glintLightColor
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import com.beautifulquran.ui.theme.lightink.lightInkColor
import com.beautifulquran.ui.theme.lightink.lightInkHotter
import com.beautifulquran.ui.theme.lightink.lightInkRepeat
import com.beautifulquran.ui.theme.repeatInkColor

/*
 * What a lit word looks like, in one place. Tiles, shaped lines, the English
 * leaf and the Ink Lab's specimen all light a word with these; each view only
 * says how far its wash has come.
 */

/** Light ink where it applies: on a theme that glows (one with a [glintInk]), while it is on. */
internal fun lightInkOn(glintInk: Color?): LightInkTuning? = InkEngine.tuning.activeLightInk.takeIf { glintInk != null }

/**
 * The letters' light at rest. White keeps headroom for the voice; a repeat's
 * terracotta burns full, for dimmed it was darkest just as it was said, and
 * its glow does the rising.
 */
internal fun InkEngine.Tuning.restLight(repeat: Boolean): Float =
    if (repeat && activeLightInk != null) 1f else glintRestLight

/** The repeat wash's colour with the lab's saturation and brightness dials. */
internal fun InkEngine.Tuning.repeatWashColor(base: Color): Color =
    repeatInkColor(base, repeatInkSaturation, repeatInkBrightness)

/** The theme's [base] (its gold, or a repeat's orange) as lit letters, at the voice's [level] and [heat]. */
internal fun InkEngine.Tuning.litColor(base: Color, repeat: Boolean, level: Float = 1f, heat: Float = 0f): Color {
    val light = if (repeat) repeatWashColor(lightInkRepeat(base, activeLightInk))
    else lightInkColor(base, activeLightInk)
    return lightInkHotter(glintLightColor(light, level, restLight(repeat)), heat, repeat)
}

/** The veil's colour: the [lit] letters' own, warmed toward its edge (a whiter light less, terracotta not at all). */
internal fun InkEngine.Tuning.veilColor(lit: Color, repeat: Boolean): Color {
    val warmth = activeLightInk?.let { if (repeat) 0f else it.warmth } ?: 1f
    return com.beautifulquran.ui.theme.glintVeilColor(lit, glintVeilWarmth * warmth)
}

/** This word's glimmer over [range], in the theme's [gold] or, on a repeat, its [orange]. */
internal fun InkMotion.glintReveal(
    range: IntRange, gold: Color, orange: Color, light: LightInkTuning?,
    progress: Float = glintProgress, feather: Float? = glintFeather,
): ColorReveal = litReveal(range, if (glintIsRepeat) orange else gold, glintIsRepeat, light, progress, feather,
    layer = glintLayerAlpha, under = underLight)

/**
 * The opening of a word the voice is already joining to, lit as the word
 * itself will be: the reciter does not stop between the two, so neither does
 * the light. The word's own glimmer goes on from the same edge. Null while
 * nothing joins.
 */
internal fun InkMotion.joinReveal(range: IntRange, gold: Color, light: LightInkTuning): ColorReveal? {
    val prefix = waslPrefix ?: return null
    val opening = prefix.displayProgress()
    if (opening <= 0f) return null
    return litReveal(range, gold, repeat = false, light, opening, prefix.feather, layer = 1f, under = 0f)
}

private fun InkMotion.litReveal(
    range: IntRange, base: Color, repeat: Boolean, light: LightInkTuning?,
    progress: Float, feather: Float?, layer: Float, under: Float,
): ColorReveal {
    val t = InkEngine.tuning
    val lit = glintColor(base, repeat)
    return ColorReveal(
        range = range,
        progress = progress,
        color = lit,
        layerAlpha = layer,
        feather = feather,
        colorAlpha = glintTintColorAlpha(if (repeat) t.repeatInkAlpha else t.glintTintAlpha),
        glowAlpha = glintGlowColorAlpha(t.glintGlowAlpha),
        glowRadius = t.glintGlowRadius,
        bloomAlpha = glintGlowColorAlpha(t.glintBloomAlpha),
        veilAlpha = glintGlowColorAlpha(t.glintVeilAlpha),
        veilColor = t.veilColor(lit, repeat),
        light = light,
        under = under,
        flame = repeat,
    )
}

/**
 * A repeat's orange, kept while the repeat is held. As light it is an ember,
 * glowing at [LightInkTuning.ember] of a lit word; without [light], flat ink.
 */
internal fun InkMotion.emberReveal(
    range: IntRange, orange: Color, light: LightInkTuning?,
    progress: Float = repeatInkProgress, feather: Float? = repeatInkFeather, layer: Float = repeatAlpha,
): ColorReveal {
    val t = InkEngine.tuning
    fun glow(base: Float) = if (light == null) 0f else InkEngine.glintRestAlpha(base) * light.ember
    return ColorReveal(
        range = range,
        progress = progress,
        color = t.repeatWashColor(lightInkRepeat(orange, light)),
        layerAlpha = layer,
        feather = feather,
        colorAlpha = t.repeatInkAlpha,
        glowAlpha = glow(t.glintGlowAlpha),
        glowRadius = if (light == null) 0f else t.glintGlowRadius,
        bloomAlpha = glow(t.glintBloomAlpha),
        veilAlpha = glow(t.glintVeilAlpha),
        veilColor = if (light == null) Color.Unspecified else t.veilColor(glintColor(orange, repeat = true), repeat = true),
        light = light,
        under = underLight,
        flame = true,
    )
}

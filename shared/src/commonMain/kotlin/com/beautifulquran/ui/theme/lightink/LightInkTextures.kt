package com.beautifulquran.ui.theme.lightink

import com.beautifulquran.ui.theme.GLOW_BLOOM_RADIUS
import com.beautifulquran.ui.theme.GLOW_VEIL_RADIUS
import kotlin.math.ceil
import kotlin.math.floor

/**
 * What the light ink shader reads of one word, as opaque ARGB pixels: [fine] at
 * the screen's own pixels, [coarse] at one cell a dp. Android and the web both
 * build theirs here, off the thread that draws.
 */
class LightInkTextures private constructor(
    /** At least [fineWidth] x [fineHeight] pixels; the [Scratch]'s own, good until its next word. */
    val fine: IntArray,
    val fineWidth: Int,
    val fineHeight: Int,
    val coarse: IntArray,
    val shape: LightInkShape,
) {
    /** A builder's own arrays, kept between words: a word's worth is some 1 MB of garbage otherwise. */
    class Scratch(val size: Int) {
        internal val glyph = FloatArray(size)
        internal val near = FloatArray(size)
        internal val body = FloatArray(size)
        internal val temp = FloatArray(size)
        internal val pixels = IntArray(size)
    }

    companion object {
        /** Three σ of the widest level, and the room the glimmer's own layers keep (glowLayerBleed). */
        const val COARSE_PAD_DP = 45f

        /** What the fine blurs need past the ink (three σ of 1.1 dp). */
        const val BLUR_ROOM_DP = 4f

        /** [mask] is the word's coverage, its box [finePad] px in from the top left. Null when it holds no ink. */
        fun build(
            mask: ByteArray, width: Int, height: Int, finePad: Int, density: Float,
            scratch: Scratch = Scratch(width * height),
        ): LightInkTextures? {
            var peak = 0
            for (b in mask) peak = maxOf(peak, b.toInt() and 0xFF)
            if (peak == 0) return null
            // A span may carry a translucent colour; the light wants the shape.
            val size = width * height
            val glyph = scratch.glyph
            for (i in 0 until size) glyph[i] = (mask[i].toInt() and 0xFF) / peak.toFloat()
            val near = LightInkField.blur(glyph, width, height, LightInkLevels[1] * density, scratch.near, scratch.temp)
            val body = LightInkField.blur(glyph, width, height, LightInkLevels[2] * density, scratch.body, scratch.temp)
            // One cell a dp: ample for a blur of 2.6 dp and wider.
            val cell = density
            val pad = ceil(COARSE_PAD_DP * density)
            val offset = pad - finePad
            val w = ceil((width + offset * 2) / cell).toInt()
            val h = ceil((height + offset * 2) / cell).toInt()
            val small = LightInkField.shrink(glyph, width, height, cell, offset, offset, w, h)
            val far = Array(3) { LightInkField.blur(small, w, h, LightInkLevels[it + 3]) }
            val peaks = floatArrayOf(
                1f, LightInkField.peak(near, size), LightInkField.peak(body, size),
                LightInkField.peak(far[0]), LightInkField.peak(far[1]), LightInkField.peak(far[2]),
            )
            return LightInkTextures(
                fine = LightInkField.pack(
                    LightInkField.outline(glyph, width, height), near, body, 1f, peaks[1], peaks[2], size, scratch.pixels),
                fineWidth = width,
                fineHeight = height,
                coarse = LightInkField.pack(far[0], far[1], far[2], peaks[3], peaks[4], peaks[5]),
                shape = LightInkShape(peaks, finePad, pad, cell, w, h, Array(3) { LightInkField.rims(far[it], w, h) }),
            )
        }
    }
}

/** What drawing a built word needs beside its two textures. */
class LightInkShape(
    /** What each level's 255 stands for. */
    val peaks: FloatArray,
    val finePad: Int,
    val coarsePad: Float,
    val cell: Float,
    val coarseWidth: Int,
    val coarseHeight: Int,
    /** How bright each coarse level still is so many cells in from the edge ([LightInkField.rims]). */
    val rims: Array<FloatArray>,
) {
    /**
     * Cells of dark margin on every side when its levels are drawn at
     * [weights] (18, as [lightInkWeights] gives them): all of them together
     * come to too little there to move the page by one step of 255.
     */
    fun margin(weights: FloatArray): Int {
        val most = ((coarsePad - finePad) / cell).toInt()
        var k = 0
        while (k < most) {
            var light = 0f
            for (level in rims.indices) {
                val at = (level + 3) * 3
                light += rims[level].let { it[minOf(k, it.lastIndex)] } * maxOf(weights[at], weights[at + 1], weights[at + 2], 0f)
            }
            if (light > UNSEEN) break
            k++
        }
        return k
    }

    private companion object {
        const val UNSEEN = 0.25f / 255f
    }
}

/**
 * The shader's numbers for one draw of a word, worked out from its light: what
 * each blur gives each colour, what is left of each as it dries, and how much
 * of the word needs drawing. One is kept and laid anew for every draw.
 */
class LightInkPass {
    /** Level-major RGB, already scaled by the levels' peaks. */
    val glow = FloatArray(18)
    val inkLayer = FloatArray(3)
    val airLayer = FloatArray(3)
    var frontShift = 0f
        private set
    /** The part to draw, in px from the coarse texture's top left. */
    var left = 0f
        private set
    var top = 0f
        private set
    var right = 0f
        private set
    var bottom = 0f
        private set

    /**
     * False when nothing would show. [start] is the edge the wash enters by, in
     * px from the coarse texture's left; [head] and [edge] how far it has come
     * and how soft it is. [veilTint] is the veil's colour over the light's.
     */
    fun lay(
        shape: LightInkShape, tuning: LightInkTuning, flame: Boolean, layer: Float,
        glowRadiusDp: Float, bloomAlpha: Float, haloAlpha: Float, veilAlpha: Float, veilTint: FloatArray,
        rtl: Boolean, start: Float, edge: Float, head: Float, progress: Float,
    ): Boolean {
        lightInkWeights(
            tuning, glowRadiusDp, bloomAlpha, haloAlpha, if (flame) 0f else veilAlpha,
            GLOW_BLOOM_RADIUS, GLOW_VEIL_RADIUS, veilTint, glow,
            corona = if (flame) 0f else tuning.corona,
        )
        // Only as much of the word as is lit: up to where the wash has come, and
        // no further out than its light can be seen.
        val margin = shape.margin(glow) * shape.cell
        frontShift = lightInkFrontShift(tuning.front, edge, progress)
        val lit = head + frontShift
        val width = shape.coarseWidth * shape.cell
        left = floor(if (rtl) maxOf(margin, start - lit) else margin)
        right = ceil((width - margin).let { if (rtl) it else minOf(it, start + lit) })
        top = floor(margin)
        bottom = ceil(shape.coarseHeight * shape.cell - margin)
        if (right <= left || bottom <= top) return false
        for (i in glow.indices) glow[i] *= shape.peaks[i / 3]
        val cooling = if (flame) FLAME_COOLING else tuning.cooling
        lightInkCooling(cooling, layer, air = false, inkLayer)
        lightInkCooling(cooling, layer, air = true, airLayer)
        return true
    }

    companion object {
        /** A repeat goes back to white through bright gold; cooled any less it passes through peach. */
        const val FLAME_COOLING = 1f

        /** Wavelengths of film a word loses as it dries: its colours drift by about half a turn. */
        const val FILM_DRY = 0.5f
    }
}

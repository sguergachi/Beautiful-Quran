package com.beautifulquran.ui.theme.paperink

import kotlin.math.roundToInt

/**
 * What the paper ink shader reads of one word, as opaque ARGB pixels: [field]
 * at [SCALE] samples a device pixel, [normals] at one. Built from two drawings
 * of the word, off the thread that draws. Android and the web both build theirs
 * here, so the ink is one ink.
 */
class PaperInkTextures private constructor(
    val field: IntArray,
    val normals: IntArray,
    /** [normals]' size in device pixels; [field] is [SCALE] times it. */
    val width: Int,
    val height: Int,
    val letterDuration: Float,
    /** Device px per px of the 160 px font the shader was tuned at. */
    val unit: Float,
) {
    companion object {
        /** Mask samples per device pixel. */
        const val SCALE = 2

        /** Room round a word's box for Hafs marks and tails, and Latin serifs, as shares of the font size. */
        const val PAD_X = 0.45f
        const val PAD_Y = 0.35f

        /** The width of the shader's own edge, in device px. */
        const val AA = 0.9f

        /**
         * [mask] is the word's coverage at [SCALE], [coverage] at the screen's
         * own pixels ([width] by [height]); [centers] and [baseline] are in
         * mask pixels. Normalizes [coverage] in place. Null when neither holds ink.
         */
        fun build(
            mask: ByteArray, coverage: ByteArray, width: Int, height: Int,
            centers: FloatArray, baseline: Float, rtl: Boolean, fontPx: Float, letterCount: Int,
        ): PaperInkTextures? {
            val maskWidth = width * SCALE
            val maskHeight = height * SCALE
            // A span may carry a translucent colour; the word's own ink is the mask.
            var peak = 0
            for (b in mask) peak = maxOf(peak, b.toInt() and 0xFF)
            if (peak == 0) return null
            val alpha = FloatArray(mask.size) { (mask[it].toInt() and 0xFF) / peak.toFloat() }
            var coveragePeak = 0
            for (b in coverage) coveragePeak = maxOf(coveragePeak, b.toInt() and 0xFF)
            if (coveragePeak in 1..254) {
                for (i in coverage.indices) {
                    coverage[i] = ((coverage[i].toInt() and 0xFF) * 255 / coveragePeak).coerceAtMost(255).toByte()
                }
            }
            val result = PaperInkField.generate(
                alpha, maskWidth, maskHeight, SCALE, centers, baseline, rtl, fontPx, letterCount,
            ) ?: return null
            // Opaque data: premultiplication would corrupt the channels.
            fun pixel(r: Float, g: Float, b: Int): Int =
                (0xFF shl 24) or (r.roundToInt().coerceIn(0, 255) shl 16) or (g.roundToInt().coerceIn(0, 255) shl 8) or b
            val field = IntArray(maskWidth * maskHeight) { i ->
                pixel(result.insideOut[i] * 255f, result.flowing[i] * 255f,
                    (128f + result.distance[i] * 16f).roundToInt().coerceIn(0, 255))
            }
            val normals = IntArray(width * height) { i ->
                val x = i % width
                val y = i / width
                var nx = 0f
                var ny = 0f
                for (dy in 0 until SCALE) for (dx in 0 until SCALE) {
                    val j = (y * SCALE + dy) * maskWidth + x * SCALE + dx
                    nx += result.normalX[j]
                    ny += result.normalY[j]
                }
                nx /= SCALE * SCALE
                ny /= SCALE * SCALE
                pixel(128f + nx * 127f, 128f + ny * 127f, coverage[i].toInt() and 0xFF)
            }
            return PaperInkTextures(field, normals, width, height, result.letterDuration, fontPx / 160f)
        }
    }
}

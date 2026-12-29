package com.beautifulquran.ui.theme.lightink

import com.beautifulquran.ui.theme.paperink.PaperInkOutline
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The pure arithmetic behind [LightInk]'s textures: Gaussian blurs of a glyph
 * mask, by four box passes each, so a level costs the same at any width.
 */
internal object LightInkField {

    /**
     * [src] blurred into [out] by a Gaussian of σ [sigma] px, working in
     * [temp]. Outside the image is dark. The arrays may be longer than it.
     */
    fun blur(
        src: FloatArray, width: Int, height: Int, sigma: Float,
        out: FloatArray = FloatArray(width * height), temp: FloatArray = FloatArray(width * height),
    ): FloatArray {
        src.copyInto(out, 0, 0, width * height)
        if (sigma < 0.3f) return out
        val radius = boxRadius(sigma)
        repeat(BOXES) {
            boxRows(out, temp, width, height, radius)
            boxColumns(temp, out, width, height, radius)
        }
        return out
    }

    private const val BOXES = 4

    /** Fractional radius of [BOXES] equal boxes whose variances sum to σ². */
    private fun boxRadius(sigma: Float): Float =
        // A box of half-width r (r + 0.5 px each way) has variance ((2r + 1)² - 1) / 12 in whole pixels.
        ((sqrt(12f / BOXES * sigma * sigma + 1f) - 1f) / 2f).coerceAtLeast(0f)

    /** Each row through a box of [radius] whole pixels plus a fractional pixel at each end. */
    private fun boxRows(src: FloatArray, dst: FloatArray, width: Int, height: Int, radius: Float) {
        val whole = floor(radius).toInt()
        val part = radius - whole
        val scale = 1f / (2f * radius + 1f)
        for (y in 0 until height) {
            val row = y * width
            var sum = 0f
            for (x in 0..minOf(whole, width - 1)) sum += src[row + x]
            for (x in 0 until width) {
                val next = if (x + whole + 1 < width) src[row + x + whole + 1] else 0f
                val before = if (x - whole - 1 >= 0) src[row + x - whole - 1] else 0f
                dst[row + x] = maxOf((sum + part * (before + next)) * scale, 0f)
                sum += next - if (x - whole >= 0) src[row + x - whole] else 0f
            }
        }
    }

    /** The same down the columns, all of them at once: a column at a time misses the cache at every pixel. */
    private fun boxColumns(src: FloatArray, dst: FloatArray, width: Int, height: Int, radius: Float) {
        val whole = floor(radius).toInt()
        val part = radius - whole
        val scale = 1f / (2f * radius + 1f)
        val sums = FloatArray(width)
        for (i in 0 until minOf(whole + 1, height) * width) sums[i % width] += src[i]
        for (y in 0 until height) {
            val next = (y + whole + 1) * width
            val before = (y - whole - 1) * width
            val last = (y - whole) * width
            for (x in 0 until width) {
                val enters = if (y + whole + 1 < height) src[next + x] else 0f
                val left = if (before >= 0) src[before + x] else 0f
                dst[y * width + x] = maxOf((sums[x] + part * (left + enters)) * scale, 0f)
                sums[x] += enters - if (last >= 0) src[last + x] else 0f
            }
        }
    }

    /**
     * [src] averaged into cells of [cell] source px, on a canvas of [outWidth] x
     * [outHeight] whose origin lies [offsetX], [offsetY] source px before the
     * source's. Coverage is shared between the cells a pixel straddles, so the
     * light does not lean when the grid does not divide the word.
     */
    fun shrink(
        src: FloatArray, width: Int, height: Int, cell: Float,
        offsetX: Float, offsetY: Float, outWidth: Int, outHeight: Int,
    ): FloatArray {
        val out = FloatArray(outWidth * outHeight)
        val area = 1f / (cell * cell)
        for (y in 0 until height) {
            val fy = (y + 0.5f + offsetY) / cell - 0.5f
            val y0 = floor(fy).toInt()
            val ty = fy - y0
            for (x in 0 until width) {
                val v = src[y * width + x]
                if (v <= 0f) continue
                val fx = (x + 0.5f + offsetX) / cell - 0.5f
                val x0 = floor(fx).toInt()
                val tx = fx - x0
                for (dy in 0..1) for (dx in 0..1) {
                    val cx = x0 + dx
                    val cy = y0 + dy
                    if (cx !in 0 until outWidth || cy !in 0 until outHeight) continue
                    out[cy * outWidth + cx] += v * area *
                        (if (dx == 0) 1f - tx else tx) * (if (dy == 0) 1f - ty else ty)
                }
            }
        }
        return out
    }

    /** The brightest of [level]'s first [size] values, or 1 for an empty one: what 255 stands for. */
    fun peak(level: FloatArray, size: Int = level.size): Float {
        var peak = 0f
        for (i in 0 until size) if (level[i] > peak) peak = level[i]
        return if (peak > 0f) peak else 1f
    }

    /**
     * For each number of cells in from the image's edge, the brightest [level]
     * is anywhere that close to it: how much of the image can go undrawn.
     */
    fun rims(level: FloatArray, width: Int, height: Int): FloatArray {
        val rims = FloatArray((minOf(width, height) + 1) / 2)
        for (y in 0 until height) for (x in 0 until width) {
            val from = minOf(minOf(x, width - 1 - x), minOf(y, height - 1 - y))
            rims[from] = maxOf(rims[from], level[y * width + x])
        }
        for (k in 1 until rims.size) rims[k] = maxOf(rims[k], rims[k - 1])
        return rims
    }

    /** The first [size] cells of three levels as opaque RGB data, each scaled to its own [peak]. */
    fun pack(
        r: FloatArray, g: FloatArray, b: FloatArray, pr: Float, pg: Float, pb: Float,
        size: Int = r.size, out: IntArray = IntArray(size),
    ): IntArray {
        // Rounded by hand: roundToInt's care for NaN took most of a word's build.
        fun byte(v: Float, peak: Float) = minOf(maxOf((v / peak * 255f + 0.5f).toInt(), 0), 255)
        for (i in 0 until size) {
            out[i] = (0xFF shl 24) or (byte(r[i], pr) shl 16) or (byte(g[i], pg) shl 8) or byte(b[i], pb)
        }
        return out
    }

    /**
     * How deep each pixel lies inside [glyph]'s outline, negative outside it,
     * as the shader reads it: 128/255 on the outline and 16 steps a pixel.
     * Found on paper ink's contour, between the pixels, so an edge drawn from
     * it runs smooth where one drawn from the pixels would step. A hairline too
     * faint to have a contour keeps the depth its own coverage gives it.
     */
    fun outline(glyph: FloatArray, width: Int, height: Int): FloatArray {
        val mask = glyph.copyOf(width * height)
        val away = FloatArray(mask.size) { if (mask[it] >= 0.5f) FAR else -FAR }
        val depth = PaperInkOutline.distance(mask, width, height, 1, away, within = NEAR)
        for (i in depth.indices) {
            val d = if (mask[i] > 0f) maxOf(depth[i], minOf(mask[i] - 0.5f, 0f)) else depth[i]
            depth[i] = (128f + d * 16f) / 255f
        }
        return depth
    }

    /** Px from the outline: an edge has long fallen off by [NEAR], and past it only the side matters. */
    private const val NEAR = 4f
    private const val FAR = 8f

    /**
     * How far the ink in [mask] reaches past its box, on whichever side it
     * reaches furthest: the box is [boxWidth] by [boxHeight], [pad] in from the
     * mask's top left. 0 when all of it is inside.
     */
    fun overhang(mask: ByteArray, width: Int, height: Int, pad: Float, boxWidth: Float, boxHeight: Float): Float {
        var left = width; var right = -1; var top = height; var bottom = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (mask[y * width + x].toInt() == 0) continue
            left = minOf(left, x); right = maxOf(right, x)
            top = minOf(top, y); bottom = maxOf(bottom, y)
        }
        if (right < 0) return 0f
        return maxOf(maxOf(pad - left, right + 1 - pad - boxWidth), maxOf(pad - top, bottom + 1 - pad - boxHeight), 0f)
    }
}

package com.beautifulquran.ui.theme.lightink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.TextLayoutResult
import com.beautifulquran.ui.theme.GLOW_BLOOM_RADIUS
import com.beautifulquran.ui.theme.GLOW_VEIL_RADIUS
import com.beautifulquran.ui.theme.setManagedColorUniform
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The glow themes' light ink: one shader pass that draws a glimmering word's
 * tint and glow with dispersion, a diffraction corona, glass edges and thin
 * film (docs/LIGHT_INK.md). The counterpart of the Paper theme's PaperInk.
 *
 * A word is rasterized once on the UI thread and blurred on a background one.
 * Until that lands [word] is null and the caller draws the plain glimmer, whose
 * colour, reach and wash are the same, so the change of hands is not seen.
 */
object LightInk {
    val supported: Boolean get() = lightInkSupported

    private var shaderSource: String? = null

    /** Called once from QuranApp. */
    fun install(context: Context) {
        if (!supported || shaderSource != null) return
        shaderSource = context.assets.open("light-ink/ink.agsl").bufferedReader().use { it.readText() }
    }

    private var primed = false

    /**
     * Compiles the shader, and runs the build once on a made-up letter: code the
     * runtime has not compiled yet takes twenty times as long (1.1 s for one word
     * on a fresh install), and every word after the first waits behind it.
     */
    fun prime() {
        if (!supported || primed) return
        primed = true
        worker.execute {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { Program.shader }
            val size = 200
            val ring = ByteArray(size * size) {
                val d = kotlin.math.hypot(it % size - 100f, it / size - 100f)
                ((8f - kotlin.math.abs(d - 60f)).coerceIn(0f, 1f) * 255).toInt().toByte()
            }
            runCatching { build(Capture(ring, size, size, finePad = 26, phaseX = 0f, phaseY = 0f, density = 2.6f)) }
        }
    }

    /** One frame of a word's light. Lengths are px in the host's space. */
    class Frame(
        val tuning: LightInkTuning,
        val color: Color,
        val veilColor: Color,
        /** Strength of the tint laid on the letters themselves. */
        val tint: Float,
        /** The whole light's strength: 1 while lit, falling as the word dries. */
        val layer: Float,
        val glowRadiusDp: Float,
        val bloomAlpha: Float,
        val haloAlpha: Float,
        val veilAlpha: Float,
        val rtl: Boolean,
        /** Host x of the edge the wash enters by, its soft edge's width and how far its head has come. */
        val leading: Float,
        val edge: Float,
        val head: Float,
        val progress: Float,
        /** How far the letters beneath are already read: 0 dark, 1 full ink. */
        val under: Float = 0f,
        /**
         * A repeat's terracotta. It takes the letters whole before it brightens
         * and keeps its glow close, for orange thinned over cream, grey or the
         * green page is mud (docs/LIGHT_INK.md).
         */
        val flame: Boolean = false,
    )

    /** A word's blurred levels, ready to draw. */
    class Word internal constructor(
        internal val fine: Bitmap,
        internal val coarse: Bitmap,
        /** What each level's 255 stands for. */
        internal val peaks: FloatArray,
        internal val finePad: Int,
        /** How far past a whole pixel the word stood when it was drawn. */
        internal val phaseX: Float,
        internal val phaseY: Float,
        internal val coarsePad: Float,
        internal val cell: Float,
        /** How bright each coarse level still is so many cells in from the edge ([LightInkField.rims]). */
        private val rims: Array<FloatArray>,
    ) {
        internal val bytes: Int get() = fine.byteCount + coarse.byteCount
        internal val fineShader = texture(fine)
        internal val coarseShader = texture(coarse)

        /**
         * Cells of dark margin on every side when its levels are drawn at
         * [weights] (18, as [lightInkWeights] gives them): all of them together
         * come to too little there to move the page by one step of 255.
         */
        internal fun margin(weights: FloatArray): Int {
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

            // Nothing past the edge: clamped, a mark touching it would be drawn on as a bar.
            fun texture(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.DECAL, Shader.TileMode.DECAL).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) filterMode = BitmapShader.FILTER_MODE_LINEAR
            }
        }
    }

    private data class Key(val input: TextLayoutInput, val phaseX: Float, val phaseY: Float)

    private val cache = object : LruCache<Key, Word>(CACHE_BYTES) {
        override fun sizeOf(key: Key, value: Word): Int = value.bytes
    }
    private val pending = HashSet<Key>()
    private val empty = HashSet<Key>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            // Under the drawing but over the verse's analysis, which starts at the
            // same moment: as a background thread it lost to it, and a verse's
            // first words were spent before their light was built.
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE)
            task.run()
        }, "LightInk")
    }

    /** Bumped on the main thread as a word lands, so draws read again. */
    private val generation = mutableIntStateOf(0)

    /**
     * The light of the word [layout] holds alone, or null while it is being
     * made (or where it cannot be). Reading it subscribes the caller's draw.
     * The page puts each glyph on whole pixels, so the light is drawn from where
     * the word really stands, [originX] and [originY]: from anywhere else its
     * marks land up to a pixel off the printed ones.
     */
    fun word(layout: TextLayoutResult, originX: Float = 0f, originY: Float = 0f): Word? {
        if (!supported || shaderSource == null) return null
        generation.intValue
        val key = Key(layout.layoutInput, phase(originX), phase(originY))
        cache.get(key)?.let { return it }
        if (key in pending || key in empty) return null
        val capture = capture(layout, key.phaseX, key.phaseY)
        if (capture == null) {
            rememberEmpty(key)
            return null
        }
        pending += key
        worker.execute {
            val word = runCatching { build(capture) }.getOrNull()
            main.post {
                pending -= key
                if (word != null) cache.put(key, word) else rememberEmpty(key)
                generation.intValue++
            }
        }
        return null
    }

    private fun rememberEmpty(key: Key) {
        if (empty.size > EMPTY_LIMIT) empty.clear()
        empty += key
    }

    /**
     * Whether a word ahead of the voice may be asked for now. One at a time: a
     * line warms several, and drawing them all in one frame is a long frame. It
     * subscribes the caller's draw, which comes back as each one lands.
     */
    fun mayWarm(): Boolean {
        generation.intValue
        return supported && pending.isEmpty()
    }

    /** The part of a pixel [origin] is past a whole one, to the nearest eighth so close words share a drawing. */
    private fun phase(origin: Float): Float = (((origin - floor(origin)) * 8f).roundToInt() % 8) / 8f

    private class Capture(
        val mask: ByteArray, val width: Int, val height: Int, val finePad: Int,
        val phaseX: Float, val phaseY: Float, val density: Float,
    )

    private fun capture(layout: TextLayoutResult, phaseX: Float, phaseY: Float): Capture? {
        if (layout.size.width <= 0 || layout.size.height <= 0) return null
        val density = layout.layoutInput.density.density
        val pad = padOf(layout, density)
        // At the screen's own resolution, so its edge pixels are the page's.
        val width = layout.size.width + pad * 2 + 1
        val height = layout.size.height + pad * 2 + 1
        val mask = draw(layout, width, height) { translate(pad + phaseX, pad + phaseY) }
        return Capture(mask, width, height, pad, phaseX, phaseY, density)
    }

    /** [layout]'s coverage on a canvas of [width] by [height], a byte a pixel, standing where [place] puts it. */
    private inline fun draw(layout: TextLayoutResult, width: Int, height: Int, place: Canvas.() -> Unit): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(android.graphics.Canvas(bitmap))
        canvas.place()
        layout.multiParagraph.paint(canvas, color = Color.White)
        val stride = bitmap.rowBytes
        val bytes = ByteArray(stride * height)
        bitmap.copyPixelsToBuffer(ByteBuffer.wrap(bytes))
        bitmap.recycle()
        return if (stride == width) bytes else ByteArray(width * height) { bytes[it / width * stride + it % width] }
    }

    /**
     * Room round [layout]'s box for all it inks and the fine blurs of it: a
     * stop sign over a word's end can hang well past the box. Found on a small
     * drawing of the word.
     */
    private fun padOf(layout: TextLayoutResult, density: Float): Int {
        val most = COARSE_PAD_DP * density
        val width = ceil((layout.size.width + most * 2) / PROBE).toInt()
        val height = ceil((layout.size.height + most * 2) / PROBE).toInt()
        val mask = draw(layout, width, height) {
            scale(1f / PROBE, 1f / PROBE)
            translate(most, most)
        }
        val over = LightInkField.overhang(mask, width, height, most / PROBE,
            layout.size.width / PROBE, layout.size.height / PROBE) * PROBE
        return ceil((over + BLUR_ROOM_DP * density).coerceAtMost(most)).toInt()
    }

    /** The worker's own arrays, kept between words: a word's worth is some 1 MB of garbage otherwise. */
    private class Scratch(val size: Int) {
        val glyph = FloatArray(size)
        val near = FloatArray(size)
        val body = FloatArray(size)
        val temp = FloatArray(size)
        val pixels = IntArray(size)
    }

    private var scratch: Scratch? = null

    private fun build(c: Capture): Word? {
        var peak = 0
        for (b in c.mask) peak = maxOf(peak, b.toInt() and 0xFF)
        if (peak == 0) return null
        // A span may carry a translucent colour; the light wants the shape.
        val size = c.mask.size
        val s = scratch?.takeIf { it.size >= size } ?: Scratch(size).also { scratch = it }
        val glyph = s.glyph
        for (i in 0 until size) glyph[i] = (c.mask[i].toInt() and 0xFF) / peak.toFloat()
        val near = LightInkField.blur(glyph, c.width, c.height, LightInkLevels[1] * c.density, s.near, s.temp)
        val body = LightInkField.blur(glyph, c.width, c.height, LightInkLevels[2] * c.density, s.body, s.temp)
        // One cell a dp: ample for a blur of 2.6 dp and wider.
        val cell = c.density
        val pad = ceil(COARSE_PAD_DP * c.density)
        val w = ceil((c.width + (pad - c.finePad) * 2) / cell).toInt()
        val h = ceil((c.height + (pad - c.finePad) * 2) / cell).toInt()
        val offset = pad - c.finePad
        val small = LightInkField.shrink(glyph, c.width, c.height, cell, offset, offset, w, h)
        val far = Array(3) { LightInkField.blur(small, w, h, LightInkLevels[it + 3]) }
        val peaks = floatArrayOf(
            1f, LightInkField.peak(near, size), LightInkField.peak(body, size),
            LightInkField.peak(far[0]), LightInkField.peak(far[1]), LightInkField.peak(far[2]),
        )
        fun image(pixels: IntArray, width: Int, height: Int) =
            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return Word(
            fine = image(LightInkField.pack(LightInkField.outline(glyph, c.width, c.height), near, body, 1f, peaks[1], peaks[2], size, s.pixels), c.width, c.height),
            coarse = image(LightInkField.pack(far[0], far[1], far[2], peaks[3], peaks[4], peaks[5]), w, h),
            peaks = peaks,
            finePad = c.finePad,
            phaseX = c.phaseX,
            phaseY = c.phaseY,
            coarsePad = pad,
            cell = cell,
            rims = Array(3) { LightInkField.rims(far[it], w, h) },
        )
    }

    private val paint = android.graphics.Paint()
    private val weights = FloatArray(18)
    private val veilTint = FloatArray(3)
    private val left3 = FloatArray(3)

    /** Draw [word], whose layout's origin sits at [originX], [originY], lit as [frame] says. */
    fun DrawScope.drawLightInk(word: Word, originX: Float, originY: Float, frame: Frame) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || frame.layer <= 0f) return
        val shader = Program.shader
        // Its pixels on the page's: what is left of the origin is a whole number.
        val left = (originX - word.phaseX).roundToInt() - word.coarsePad
        val top = (originY - word.phaseY).roundToInt() - word.coarsePad
        val veil = if (frame.veilColor == Color.Unspecified) frame.color else frame.veilColor
        veilTint[0] = ratio(veil.red, frame.color.red)
        veilTint[1] = ratio(veil.green, frame.color.green)
        veilTint[2] = ratio(veil.blue, frame.color.blue)
        val t = frame.tuning
        val flame = frame.flame
        lightInkWeights(
            t, frame.glowRadiusDp, frame.bloomAlpha, frame.haloAlpha, if (flame) 0f else frame.veilAlpha,
            GLOW_BLOOM_RADIUS, GLOW_VEIL_RADIUS, veilTint, weights,
            corona = if (flame) 0f else t.corona,
        )
        // Only as much of the word as is lit: up to where the wash has come, and
        // no further out than its light can be seen.
        val margin = word.margin(weights) * word.cell
        val shift = lightInkFrontShift(t.front, frame.edge, frame.progress)
        val lit = frame.head + shift
        val start = frame.leading - left
        val x0 = floor(if (frame.rtl) maxOf(margin, start - lit) else margin)
        val x1 = ceil((word.coarse.width * word.cell - margin).let { if (frame.rtl) it else minOf(it, start + lit) })
        val y1 = ceil(word.coarse.height * word.cell - margin)
        val y0 = floor(margin)
        if (x1 <= x0 || y1 <= y0) return
        val cooling = if (flame) FLAME_COOLING else t.cooling
        shader.setInputBuffer("fine", word.fineShader)
        shader.setInputBuffer("coarse", word.coarseShader)
        val inset = word.coarsePad - word.finePad
        shader.setFloatUniform("fineOrigin", inset, inset)
        shader.setFloatUniform("coarseScale", 1f / word.cell)
        for (i in 0 until 6) {
            val peak = word.peaks[i]
            shader.setFloatUniform(GLOW[i], weights[i * 3] * peak, weights[i * 3 + 1] * peak, weights[i * 3 + 2] * peak)
        }
        shader.setManagedColorUniform("lightInk", frame.color, alpha = 1f)
        shader.setFloatUniform("dp", density)
        shader.setFloatUniform("tint", if (flame) 1f else frame.tint.coerceIn(0f, 1f))
        shader.setFloatUniform("definition", t.definition.coerceIn(0f, 1f))
        shader.setFloatUniform("flame", if (flame) 1f else 0f)
        lightInkCooling(cooling, frame.layer, air = false, left3)
        shader.setFloatUniform("inkLayer", left3[0], left3[1], left3[2])
        lightInkCooling(cooling, frame.layer, air = true, left3)
        shader.setFloatUniform("airLayer", left3[0], left3[1], left3[2])
        shader.setFloatUniform("under", frame.under.coerceIn(0f, 1f))
        shader.setFloatUniform("leading", start)
        shader.setFloatUniform("direction", if (frame.rtl) -1f else 1f)
        shader.setFloatUniform("head", frame.head)
        shader.setFloatUniform("edge", frame.edge.coerceAtLeast(1f))
        shader.setFloatUniform("frontShift", shift)
        // Not a repeat's: orange has no blue to throw, only one red rim.
        shader.setFloatUniform("fringe", if (flame) 0f else t.fringe)
        shader.setFloatUniform("glass", t.glass)
        shader.setFloatUniform("film", t.film)
        shader.setFloatUniform("filmPhase", (1f - frame.layer) * FILM_DRY)
        paint.shader = shader
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.translate(left, top)
            for (pass in 0..1) {
                // A recorded draw keeps the uniforms it was given, so one shader serves both.
                shader.setFloatUniform("bring", pass.toFloat())
                paint.blendMode = if (pass == 0) BlendMode.MODULATE else BlendMode.PLUS
                native.drawRect(x0, y0, x1, y1, paint)
            }
            native.restore()
        }
    }

    private fun ratio(veil: Float, light: Float): Float = if (light <= 0.01f) 1f else veil / light

    /** The one shader every word is drawn with. Compiled on first touch, which [prime] sees is not the first lit word's frame. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Program {
        val shader = RuntimeShader(shaderSource!!)
    }

    private val GLOW = Array(6) { "glow$it" }
    /** What the fine blurs need past the ink (three σ of 1.1 dp). */
    private const val BLUR_ROOM_DP = 4f
    /** Device pixels to one of the drawing a word's reach is found on. */
    private const val PROBE = 4f
    /** Three σ of the widest level, and the room the glimmer's own layers keep (glowLayerBleed). */
    internal const val COARSE_PAD_DP = 45f
    /** Wavelengths of film a word loses as it dries: its colours drift by about half a turn. */
    private const val FILM_DRY = 0.5f
    /** A repeat goes back to white through bright gold; cooled any less it passes through peach. */
    internal const val FLAME_COOLING = 1f
    private const val EMPTY_LIMIT = 256
    private const val CACHE_BYTES = 16 * 1024 * 1024
}

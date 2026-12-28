package com.beautifulquran.ui.theme.paperink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RuntimeShader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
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
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.ui.theme.setManagedColorUniform
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The Paper theme's word ink, shared by every reader surface (docs/PAPER_INK.md).
 *
 * A surface supplies only a [Source]: one word laid out alone in the surface's
 * own hand, and where that layout sits. Everything else is here, once:
 * - capture: the word's glyphs rasterized on the UI thread (cheap);
 * - generation: [PaperInkField] on a background thread, packed into two shape
 *   textures plus an optional material, cached by layout, phase and material;
 * - drawing: [drawWord] erases the word's printed pixels from the surface's
 *   layer and draws [Frame] through one AGSL shader.
 *
 * A word whose field is not ready keeps the surface's existing wash, so no
 * word is ever left unhighlighted (AGENTS.md invariant 10).
 */
object PaperInk {
    /** Mask samples per device pixel. */
    const val SCALE = 2

    /** RuntimeShader is Android 13+. Older devices keep the paper-cover wash. */
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private var shaderSource: String? = null
    private var assets: android.content.res.AssetManager? = null

    /** Called once from QuranApp. */
    fun install(context: Context) {
        if (!supported || shaderSource != null) return
        assets = context.applicationContext.assets
        shaderSource = context.assets.open("paper-ink/ink.agsl").bufferedReader().use { it.readText() }
    }

    /** One word, laid out alone, and the host position of that layout's origin. */
    class Source(
        val layout: TextLayoutResult,
        /** Host-space position of [layout]'s origin; fractional is fine. */
        val originX: Float,
        val originY: Float,
        val rtl: Boolean,
        /** Letters to pace across when the text has none of its own (QCF glyph codes). */
        val letterCount: Int = 0,
        /**
         * Where on the page this occurrence sits, as a stable identity: picks
         * its patch of the shared paper, so a word printed twice does not
         * bleed in the same shape. Any value is valid; equal values share paper.
         */
        val placement: Int = 0,
    )

    /** The live values one frame of a word needs, all from its InkMotion. */
    data class Frame(
        val progress: Float,
        val wet: Float,
        val repeatPass: Float,
        val repeatTint: Float,
        val retained: Float,
        val dryInk: Color,
        val wetInk: Color,
        val repeatColor: Color,
        val unreadAlpha: Float,
        val pooling: Float,
        val reflection: Float,
        val softness: Float,
        val leadFade: Float,
        val flowing: Boolean,
        /** 0 keeps the deposit; 1 has evaporated back to unread glyph coverage. */
        val evaporation: Float = 0f,
        /** First-pass deposit beneath a new repeat, still on its original dry-down. */
        val underProgress: Float = 1f,
        val underWet: Float = 0f,
        /** A rewind undid the old coat: under the repeat's fresh orange the word is unread (0 keeps it). */
        val underUnread: Float = 0f,
        /** English words start unread; their lead fades in on their own clock. */
        val fadeLeadOnEntry: Boolean = false,
        /** The paper's fibres shape the wet contact line; off draws the plain paper tooth. */
        val fibreFringe: Boolean = true,
    )

    /** A generated word, ready to draw. */
    class Word internal constructor(
        val arrival: Bitmap,
        val normals: Bitmap,
        val erase: Bitmap,
        /** Host offset of the textures' top-left from the layout origin's integer cell. */
        val padX: Int,
        val padY: Int,
        val letterDuration: Float,
        val unit: Float,
    ) {
        val width: Int get() = normals.width
        val height: Int get() = normals.height
        internal val bytes: Int get() = arrival.byteCount + normals.byteCount + erase.byteCount
        internal var shader: Any? = null
        /** Whether [shader] samples the shared paper yet, not its placeholder. */
        internal var paperBound = false
        /** The inks last written to [shader]; Unspecified until the first draw. */
        internal var dryInk = Color.Unspecified
        internal var wetInk = Color.Unspecified
        internal var repeatColor = Color.Unspecified
    }

    /**
     * A layout at its exact sub-pixel phase. Glyphs are positioned on Skia's
     * own sub-pixel grid and the baseline rounded to a pixel, so a capture at
     * a rounded phase can land a glyph a bin or a row off the printed one; the
     * erase then misses that sliver and it shows as a black hairline on an
     * unread word.
     */
    private data class Key(val input: TextLayoutInput, val phaseX: Float, val phaseY: Float)

    private val cache = object : LruCache<Key, Word>(CACHE_BYTES) {
        override fun sizeOf(key: Key, value: Word): Int = value.bytes
    }
    private val pending = HashSet<Key>()
    /** Per layout, its most recent field (any phase): what a moving word keeps drawing. */
    private val lastField = HashMap<TextLayoutInput, Key>()
    private val phases = PaperInkPhaseHistory<TextLayoutInput, Key>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "PaperInkField")
    }

    /** Bumped on the main thread whenever a field lands, so draws re-read. */
    val generation = mutableIntStateOf(0)

    private var captureFrame = 0L
    private var capturesThisFrame = 0

    /**
     * The generated word for [source], or null while it is being made. Reading
     * this subscribes the caller's draw to [generation]. Captures are rationed
     * per frame so warming a verse never stalls one.
     */
    fun word(source: Source): Word? = word(source, key(source), CAPTURES_PER_FRAME)

    /** [word] with at most [rationLimit] captures a frame (warming leaves the rest to live words). */
    private fun word(source: Source, key: Key, rationLimit: Int): Word? {
        if (!supported || shaderSource == null) return null
        generation.intValue
        // Warming a verse is the first sign of ink to come: start the paper
        // now, so the fibres are ready before the voice reaches it.
        paper()
        val frame = android.view.animation.AnimationUtils.currentAnimationTimeMillis()
        val atRest = phases.seen(frame, key.input, key)
        cache.get(key)?.let { return it }
        // A word in motion (a verse scrolling away as it fades) lands on a new
        // sub-pixel phase every frame. Each would miss the exact-phase cache and
        // drop the word to its fallback for that frame — a flicker — and queue a
        // capture for a phase it is only passing through. While it moves it keeps
        // its last field (a sub-pixel off, unseen in motion); once it holds a
        // phase for a frame the exact capture runs, so a word at rest still
        // erases its printed glyph exactly (no hairline).
        if (lastField.size > PHASE_MEMORY) lastField.clear()
        val standIn = lastField[key.input]?.let { cache.get(it) }
        if (standIn != null && !atRest) {
            settleSoon()
            return standIn
        }
        val now = SystemClock.uptimeMillis()
        if (key in pending || isInkless(key, now)) return standIn
        if (now != captureFrame) {
            captureFrame = now
            capturesThisFrame = 0
        }
        if (capturesThisFrame >= rationLimit) return standIn
        capturesThisFrame++
        val capture = capture(source) ?: return standIn
        pending += key
        worker.execute {
            val word = runCatching { generate(capture) }.getOrNull()
            main.post {
                pending -= key
                if (word != null) {
                    cache.put(key, word)
                    lastField[key.input] = key
                    inklessUntil.remove(key)
                } else {
                    // Nothing to ink (a font still loading, or a failed build):
                    // don't re-rasterize every frame, but look again shortly.
                    if (inklessUntil.size >= INKLESS_LIMIT) inklessUntil.clear()
                    inklessUntil[key] = SystemClock.uptimeMillis() + INKLESS_RETRY_MS
                }
                generation.intValue++
            }
        }
        return standIn
    }

    private var settleQueued = false

    /**
     * A word drawn in motion on the last frame before it stops would otherwise
     * keep its stand-in until something else redraws it — paused, nothing may —
     * and its hairline would return. Redraw once shortly after motion, so a word
     * now at rest is seen at the same phase twice and gets its exact capture.
     */
    private fun settleSoon() {
        if (settleQueued) return
        settleQueued = true
        main.postDelayed({
            settleQueued = false
            generation.intValue++
        }, SETTLE_REDRAW_MS)
    }

    private fun phase(origin: Float): Float = origin - floor(origin)

    private fun key(source: Source): Key {
        return Key(source.layout.layoutInput, phase(source.originX), phase(source.originY))
    }

    /** Words whose capture held no ink, and when to try them again. */
    private val inklessUntil = HashMap<Key, Long>()

    private fun isInkless(key: Key, now: Long): Boolean = (inklessUntil[key] ?: 0L) > now

    /**
     * Start [source]'s field ahead of its turn. True once it is ready or on
     * its way; false while this frame's capture ration is spent (try again).
     */
    fun warm(source: Source): Boolean {
        if (!supported || shaderSource == null) return true
        // One capture a frame stays free for the word being recited, whose own
        // draw would otherwise find the ration spent and wash in the fallback.
        val key = key(source)
        if (word(source, key, CAPTURES_PER_FRAME - 1) != null) return true
        return key in pending || isInkless(key, SystemClock.uptimeMillis())
    }

    private var nextPlacement = 0

    /** A fresh [Source.placement] for a word node that has no page position of its own. */
    fun nextPlacement(): Int = ++nextPlacement

    @Volatile private var paper: Bitmap? = null
    private var paperRequested = false
    private var paperShader: android.graphics.BitmapShader? = null

    /**
     * The shared paper tile, or null until it is first read in the background
     * (once per process, when paper ink first warms a word, whether or not the
     * fringe is on). Words drawn meanwhile use the plain paper tooth.
     */
    private fun paper(): android.graphics.BitmapShader? {
        paperShader?.let { return it }
        paper?.let { tile ->
            return android.graphics.BitmapShader(
                tile, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT,
            ).apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR }.also { paperShader = it }
        }
        if (!paperRequested) {
            paperRequested = true
            worker.execute {
                val started = SystemClock.elapsedRealtime()
                val tile = runCatching { paperTile() }.getOrNull()
                val tookMs = SystemClock.elapsedRealtime() - started
                main.post {
                    com.beautifulquran.DevProfiling.mark("paperTile ready=${tile != null} ${tookMs}ms")
                    paper = tile
                    // A failed read may succeed later (memory, a busy disk):
                    // let the next draw ask again.
                    if (tile == null) paperRequested = false
                    generation.intValue++
                }
            }
        }
        return null
    }

    /**
     * The shipped tile (`paper-ink/paper.a8`, PaperInkSubstrate's output, kept
     * identical by its test): a read of half a megabyte instead of building
     * the paper on the phone. Builds it only if the asset is missing.
     */
    private fun paperTile(): Bitmap {
        val size = PaperInkSubstrate.TILE
        val bytes = runCatching {
            assets?.open("paper-ink/paper.a8")?.use { it.readBytes() }
        }.getOrNull()?.takeIf { it.size == size * size } ?: PaperInkSubstrate.tile()
        return Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8).apply {
            copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        }
    }

    private class Capture(
        /** The raw raster at [SCALE]; normalized into alpha on the worker. */
        val mask: ByteArray,
        val width: Int,
        val height: Int,
        val coverage: ByteArray,
        val coverageWidth: Int,
        val coverageHeight: Int,
        val centers: FloatArray,
        val baseline: Float,
        val rtl: Boolean,
        val fontPx: Float,
        val padX: Int,
        val padY: Int,
        val letterCount: Int,
    )

    private fun capture(source: Source): Capture? {
        val layout = source.layout
        val input = layout.layoutInput
        val fontPx = with(input.density) { input.style.fontSize.takeIf { it.isSp }?.toPx() }
            ?: (layout.size.height * 0.75f)
        if (layout.size.width <= 0 || layout.size.height <= 0) return null
        val phaseX = phase(source.originX)
        val phaseY = phase(source.originY)
        // Room for Hafs marks and tails, and Latin serifs, that ink past the box.
        val padX = ceil(fontPx * 0.45f).toInt()
        val padY = ceil(fontPx * 0.35f).toInt()
        val width = layout.size.width + padX * 2 + 1
        val height = layout.size.height + padY * 2 + 1
        fun raster(scale: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(width * scale, height * scale, Bitmap.Config.ALPHA_8)
            val canvas = Canvas(android.graphics.Canvas(bitmap))
            canvas.scale(scale.toFloat(), scale.toFloat())
            canvas.translate(padX + phaseX, padY + phaseY)
            layout.multiParagraph.paint(canvas, color = Color.Black)
            return bitmap
        }
        val coverageBitmap = raster(1)
        val coverage = ByteArray(width * height)
        coverageBitmap.copyPixelsToBuffer(ByteBuffer.wrap(coverage))
        coverageBitmap.recycle()
        val maskBitmap = raster(SCALE)
        val maskBytes = ByteArray(width * height * SCALE * SCALE)
        maskBitmap.copyPixelsToBuffer(ByteBuffer.wrap(maskBytes))
        maskBitmap.recycle()
        // Per-pixel work waits for the worker ([generate]): this runs in a draw.
        val text = input.text.text
        val letters = letterOffsets(text, source.rtl)
        val centers = if (letters.isEmpty()) FloatArray(0) else FloatArray(letters.size) { k ->
            val start = letters[k]
            val end = letters.getOrNull(k + 1) ?: text.length
            val a = layout.getHorizontalPosition(start, usePrimaryDirection = true)
            val b = layout.getHorizontalPosition(end, usePrimaryDirection = true)
            ((a + b) / 2f + padX + phaseX) * SCALE
        }
        return Capture(
            mask = maskBytes,
            width = width * SCALE,
            height = height * SCALE,
            coverage = coverage,
            coverageWidth = width,
            coverageHeight = height,
            centers = centers,
            baseline = (layout.firstBaseline + padY + phaseY) * SCALE,
            rtl = source.rtl,
            fontPx = fontPx,
            padX = padX,
            padY = padY,
            letterCount = if (letters.isEmpty()) source.letterCount else letters.size,
        )
    }

    /** The letters the wash paces across, in text order: TajweedPacing's own for Arabic. */
    internal fun letterOffsets(text: String, rtl: Boolean): IntArray =
        if (rtl) TajweedPacing.letterOffsets(text)
        else text.indices.filter { text[it].isLetterOrDigit() }.toIntArray()

    private fun generate(c: Capture): Word? {
        // A span may carry a translucent colour; the word's own ink is the mask.
        var peak = 0
        for (b in c.mask) peak = maxOf(peak, b.toInt() and 0xFF)
        if (peak == 0) return null
        val alpha = FloatArray(c.mask.size) { (c.mask[it].toInt() and 0xFF) / peak.toFloat() }
        val coverage = c.coverage
        var coveragePeak = 0
        for (b in coverage) coveragePeak = maxOf(coveragePeak, b.toInt() and 0xFF)
        if (coveragePeak in 1..254) {
            for (i in coverage.indices) {
                coverage[i] = ((coverage[i].toInt() and 0xFF) * 255 / coveragePeak).coerceAtMost(255).toByte()
            }
        }
        val result = PaperInkField.generate(
            alpha, c.width, c.height, SCALE, c.centers, c.baseline, c.rtl, c.fontPx, c.letterCount,
        ) ?: return null
        val n = c.width * c.height
        val fieldPixels = IntArray(n) { i ->
            val r = (result.insideOut[i] * 255f).roundToInt().coerceIn(0, 255)
            val g = (result.flowing[i] * 255f).roundToInt().coerceIn(0, 255)
            val b = (128f + result.distance[i] * 16f).roundToInt().coerceIn(0, 255)
            // Opaque data: premultiplication would corrupt the channels.
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val field = Bitmap.createBitmap(fieldPixels, c.width, c.height, Bitmap.Config.ARGB_8888)
        val w = c.coverageWidth
        val h = c.coverageHeight
        val normalPixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            var nx = 0f
            var ny = 0f
            for (dy in 0 until SCALE) for (dx in 0 until SCALE) {
                val j = (y * SCALE + dy) * c.width + x * SCALE + dx
                nx += result.normalX[j]
                ny += result.normalY[j]
            }
            nx /= SCALE * SCALE
            ny /= SCALE * SCALE
            val r = (128f + nx * 127f).roundToInt().coerceIn(0, 255)
            val g = (128f + ny * 127f).roundToInt().coerceIn(0, 255)
            val b = c.coverage[i].toInt() and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val normals = Bitmap.createBitmap(normalPixels, w, h, Bitmap.Config.ARGB_8888)
        val erase = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        erase.copyPixelsFromBuffer(ByteBuffer.wrap(paperInkEraseMask(c.coverage)))
        return Word(field, normals, erase, c.padX, c.padY, result.letterDuration, c.fontPx / 160f)
    }

    private val erasePaint = android.graphics.Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val inkPaint = android.graphics.Paint()

    /**
     * Draw [word] for [source]: erase the printed glyph pixels the host already
     * drew ([erase]), then the ink. The host must be inside an offscreen layer
     * when erasing, so only its own ink is removed.
     */
    fun DrawScope.drawWord(word: Word, source: Source, frame: Frame, erase: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val left = floor(source.originX) - word.padX
        val top = floor(source.originY) - word.padY
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (erase) native.drawBitmap(word.erase, left, top, erasePaint)
            val shader = shaderFor(word)
            shader.setFloatUniform("progress", frame.progress)
            shader.setFloatUniform("wet", frame.wet)
            shader.setFloatUniform("underProgress", frame.underProgress)
            shader.setFloatUniform("underWet", frame.underWet)
            shader.setFloatUniform("underUnread", frame.underUnread)
            shader.setFloatUniform("repeatPass", frame.repeatPass)
            shader.setFloatUniform("repeatTint", frame.repeatTint)
            shader.setFloatUniform("retained", frame.retained)
            shader.setFloatUniform("evaporation", frame.evaporation)
            // Colour-managed, and set only when they change: a colour uniform
            // goes through the framework's colour conversion, and a word's inks
            // rarely move between frames.
            if (word.dryInk != frame.dryInk) {
                shader.setManagedColorUniform("dryInk", frame.dryInk)
                word.dryInk = frame.dryInk
            }
            if (word.wetInk != frame.wetInk) {
                shader.setManagedColorUniform("wetInk", frame.wetInk)
                word.wetInk = frame.wetInk
            }
            if (word.repeatColor != frame.repeatColor) {
                shader.setManagedColorUniform("repeatColor", frame.repeatColor)
                word.repeatColor = frame.repeatColor
            }
            shader.setFloatUniform("unreadAlpha", frame.unreadAlpha)
            shader.setFloatUniform("weight", paperInkPoolingWeight(frame.pooling, word.unit * 160f, density))
            shader.setFloatUniform("reflectionStrength", frame.reflection)
            shader.setFloatUniform("lightSoftness", frame.softness)
            shader.setFloatUniform("lead", frame.leadFade * 2f)
            shader.setFloatUniform("leadEntry", if (frame.fadeLeadOnEntry) 1f else 0f)
            shader.setFloatUniform("spreadMethod", if (frame.flowing) 1f else 0f)
            shader.setFloatUniform("origin", left / word.unit, top / word.unit)
            val paper = if (frame.fibreFringe) paper() else null
            if (paper != null && !word.paperBound) {
                shader.setInputBuffer("substrate", paper)
                word.paperBound = true
            }
            shader.setFloatUniform("fibreFringe", if (paper != null) 1f else 0f)
            val spot = paperInkFibreSpot(source.placement)
            shader.setFloatUniform("fibreOffset", paperInkFibreOffsetX(spot), paperInkFibreOffsetY(spot))
            inkPaint.shader = shader
            native.save()
            native.translate(left, top)
            native.drawRect(0f, 0f, word.width.toFloat(), word.height.toFloat(), inkPaint)
            native.restore()
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun shaderFor(word: Word): RuntimeShader {
        (word.shader as RuntimeShader?)?.let { return it }
        val shader = RuntimeShader(shaderSource!!)
        shader.setInputBuffer("field", android.graphics.BitmapShader(
            word.arrival, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP,
        ).apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR })
        shader.setInputBuffer("normals", android.graphics.BitmapShader(
            word.normals, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP,
        ).apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR })
        // Placeholder until the shared paper is bound in [drawWord]; unread
        // while fibreFringe is 0.
        shader.setInputBuffer("substrate", android.graphics.BitmapShader(
            word.normals, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP,
        ))
        shader.setFloatUniform("fieldScale", SCALE.toFloat())
        shader.setFloatUniform("unit", word.unit)
        shader.setFloatUniform("letterDuration", word.letterDuration)
        shader.setFloatUniform("aa", 0.9f)
        word.shader = shader
        return shader
    }

    private const val CAPTURES_PER_FRAME = 3
    /** Layouts whose last phase and field are remembered; cleared past this. */
    private const val PHASE_MEMORY = 512
    /** A couple of frames: long enough for motion to have stopped, short enough to be unseen. */
    private const val SETTLE_REDRAW_MS = 34L
    private const val INKLESS_LIMIT = 256
    private const val INKLESS_RETRY_MS = 2_000L
    private const val CACHE_BYTES = 32 * 1024 * 1024
}

/**
 * Where in the shared paper tile the occurrence [placement] starts, as a
 * hash; [paperInkFibreOffsetX]/[paperInkFibreOffsetY] read it in reference
 * px. Well spread, so neighbouring placements land on unrelated fibres.
 * Plain ints and floats: it runs for every wet word on every frame.
 */
internal fun paperInkFibreSpot(placement: Int): Int {
    val h = paperInkMix(placement * -0x61c88647)
    return h xor (h ushr 16)
}

internal fun paperInkFibreOffsetX(spot: Int): Float = (spot and 0xFFFF) / 65536f * PaperInkSubstrate.TILE

internal fun paperInkFibreOffsetY(spot: Int): Float = (spot ushr 16) / 65536f * PaperInkSubstrate.TILE

/**
 * Which exact placements of each layout were drawn on the previous frame. A
 * placement drawn again at the same key is at rest; one at a new key is moving
 * (or new). Tracks every placement, so a word printed several times on a page
 * ("the") is not mistaken for one word jumping between them. Pure.
 */
internal class PaperInkPhaseHistory<I, K> {
    private var frame = Long.MIN_VALUE
    private var now = HashMap<I, MutableSet<K>>()
    private var before = HashMap<I, MutableSet<K>>()

    /** Records [key] for [input] on [frame]; true if the previous frame drew it at the same key. */
    fun seen(frame: Long, input: I, key: K): Boolean {
        if (frame != this.frame) {
            // Skipped frames still count as consecutive: only a draw at a new key is motion.
            this.frame = frame
            before = now
            now = HashMap()
        }
        now.getOrPut(input) { HashSet(2) } += key
        return before[input]?.contains(key) == true
    }
}


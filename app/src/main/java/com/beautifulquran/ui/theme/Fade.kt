package com.beautifulquran.ui.theme

import androidx.compose.ui.graphics.ColorFilter
import android.os.Looper
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.beautifulquran.domain.INK_WASH_FEATHER
import com.beautifulquran.ui.theme.lightink.LightInk
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import kotlin.math.ceil
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt


/**
 * Letter reveal for the word being recited: a soft ink wash sweeps across the
 * glyphs (right-to-left for Arabic), so each letter breathes in to full ink
 * in turn. [progress] is 0..1 across the word and is read only at draw time —
 * the sweep animates every frame without a single recomposition or relayout.
 *
 * The wash is painterly rather than mechanical: across the feathered edge the
 * alpha follows a smootherstep curve (zero slope at both ends), so ink blooms
 * in with a soft toe and settles with a soft shoulder — a wash drawn onto
 * paper, not a wipe. The edge itself is wide, about half the word.
 *
 * Letters ahead of the wash rest at [restingAlpha] (the "upcoming" ink);
 * letters behind it are fully inked. The mask uses a small bleed around the
 * measured text box so Arabic glyphs that overhang their bounds are not clipped
 * while the offscreen wash is active. The layer is local to this word's draw
 * scope — it never paints onto neighbouring words.
 */
fun Modifier.letterFadeIn(
    progress: () -> Float,
    rtl: Boolean,
    restingAlpha: Float = 0.35f,
    /** Feather width relative to the word; see [InkWashFeather]. */
    feather: Float = InkWashFeather,
    /** How much of the word the wash may reveal; 1 reveals the whole word. */
    revealFraction: Float = 1f,
    /** Room the offscreen wash layer keeps past the word; see [glowLayerBleed]. */
    bleed: Dp = FadeLayerBleed,
    /** Draw-phase strength of deposited ink; unread ink keeps [restingAlpha]. */
    revealedAlpha: () -> Float = { 1f },
    /** [feather] read in draw instead, for an edge that changes while it moves. */
    liveFeather: (() -> Float)? = null,
): Modifier {
    // Alpha profile across the feathered edge, sampled into gradient stops.
    // The seam-free smootherstep shape lives in [inkSmootherstep].
    val stops = FloatArray(InkProfileStops) { i -> i / (InkProfileStops - 1f) }
    val washColors = stops.map { t ->
        val s = inkSmootherstep(t)
        val a = restingAlpha + (1f - restingAlpha) * (if (rtl) s else 1f - s)
        Color.White.copy(alpha = a)
    }
    // The ramp never changes shape while a word washes — only its head moves.
    // See [WashBrushCache] for why a fresh Brush each frame is expensive.
    var cachedBrush: Brush? = null
    var cachedEdge = Float.NaN
    var cachedReveal = 1f
    return drawWithContent {
        val p = progress().coerceIn(0f, 1f)
        val revealed = revealedAlpha().coerceIn(restingAlpha, 1f)
        if (p >= 1f && revealFraction >= 1f && revealed >= 1f) {
            drawContent()
            return@drawWithContent
        }
        val w = size.width
        if (w <= 0f) {
            drawContent()
            return@drawWithContent
        }
        val bleedPx = bleed.toPx()
        drawIntoCanvas { canvas ->
            canvas.saveLayer(
                Rect(-bleedPx, -bleedPx, size.width + bleedPx, size.height + bleedPx),
                layerPaint(),
            )
        }
        drawContent()
            // The feather is far wider than the word itself, so every letter
            // spends most of the word's dwell time mid-bloom: the reveal is
            // closer to a whole-word breath than a moving edge, with only a
            // gentle directional lead in the reading direction. The wash
            // travels one edge-width past the end so the final letter
            // finishes exactly at p = 1.
            val edge = (w * (liveFeather?.invoke() ?: feather)).coerceAtLeast(1f)
            val head = p * (w * revealFraction.coerceIn(0f, 1f) + edge)
            val brush = cachedBrush?.takeIf { cachedEdge == edge && cachedReveal == revealed }
                ?: Brush.horizontalGradient(
                    colors = oneSpace(if (revealed == 1f) washColors else stops.map { t ->
                        val a = restingAlpha + (revealed - restingAlpha) *
                            (if (rtl) inkSmootherstep(t) else 1f - inkSmootherstep(t))
                        Color.White.copy(alpha = a)
                    }),
                    startX = 0f,
                    endX = edge,
                ).also {
                    cachedBrush = it
                    cachedEdge = edge
                    cachedReveal = revealed
                }
            // Built at the origin, so the canvas moves under it rather than the
            // gradient moving across the canvas. TileMode.Clamp extends the end
            // colours over the rest of the rect exactly as the absolute form did.
            val headX = if (rtl) w - head else head - edge
        translate(left = headX, top = 0f) {
            drawRect(
                brush = brush,
                topLeft = Offset(-bleedPx - headX, -bleedPx),
                size = Size(size.width + bleedPx * 2f, size.height + bleedPx * 2f),
                blendMode = BlendMode.DstIn,
            )
        }
        drawIntoCanvas { canvas -> canvas.restore() }
    }
}

/**
 * The paint handed to `saveLayer` on the ink draw paths, reset on each call.
 * `Canvas.saveLayer` copies the paint's alpha, blend mode and color filter
 * into the recorded layer and keeps no reference, and these draws run on the
 * UI thread, so one instance serves every layer instead of allocating a Paint
 * (and its native peer) per word per frame — the bloom list alone is rebuilt
 * every frame for each unread word of the active verse (127 on 2:282). Off the
 * main thread it falls back to a fresh paint.
 */
internal fun layerPaint(
    alpha: Float = 1f,
    blendMode: BlendMode = BlendMode.SrcOver,
    colorFilter: ColorFilter? = null,
): Paint {
    val paint = if (Looper.myLooper() === Looper.getMainLooper()) SharedLayerPaint else Paint()
    paint.alpha = alpha
    paint.blendMode = blendMode
    paint.colorFilter = colorFilter
    return paint
}

private val SharedLayerPaint = Paint()

/** An uncached measurer for [measureLoneWord], matched to a laid-out paragraph. */
private fun loneWordMeasurer(input: TextLayoutInput): TextMeasurer = TextMeasurer(
    defaultFontFamilyResolver = input.fontFamilyResolver,
    defaultLocaleList = input.defaultLocaleList,
    defaultDensity = input.density,
    defaultLayoutDirection = input.layoutDirection,
    cacheSize = 0,
)

/**
 * Lays out `[start, endExclusive)` of [input]'s text on its own, one line,
 * with the paragraph's style, density and fonts (no first-line indent), so a
 * word can be drawn or traced apart from its line. Callers check the lone
 * word's advance against the line's before trusting it.
 */
private fun TextMeasurer.measureLoneWord(
    input: TextLayoutInput,
    start: Int,
    endExclusive: Int,
): TextLayoutResult = measure(
    text = input.text.subSequence(start, endExclusive),
    style = input.style.copy(textIndent = TextIndent.None),
    overflow = TextOverflow.Visible,
    softWrap = false,
    maxLines = 1,
    layoutDirection = input.layoutDirection,
    density = input.density,
    fontFamilyResolver = input.fontFamilyResolver,
    skipCache = true,
)

/**
 * Draw-phase alpha for word-local text. Unlike a tight graphics layer, this
 * offscreen layer includes enough bleed for Latin serifs and Arabic marks that
 * paint beyond the word's advance, so animated ink never shears an overhang.
 *
 * Kept as a saveLayer, not `graphicsLayer { outsets = LayerOutsets(...) }`
 * ([cachedWhileStill]'s port): a RenderNode's alpha layer quantises alpha by
 * truncation where [layerPaint] rounds, so resting unread ink (0.2661 → 67
 * vs 68 of 255) would shift, and an Offscreen layer would be resampled under
 * the reader's sliding and scaling sheets instead of drawn in device space.
 *
 * A glow drawn inside needs its whole reach as [bleed]; see [glowLayerBleed].
 * Read as it draws: that much room round every waiting word of a verse is
 * fifty layers, each ten times the size of its word, for light none of them has.
 */
fun Modifier.glyphLayerAlpha(bleed: () -> Dp = { FadeLayerBleed }, alpha: () -> Float): Modifier = drawWithContent {
    val value = alpha().coerceIn(0f, 1f)
    if (value >= 1f) {
        drawContent()
        return@drawWithContent
    }
    if (value <= 0f) return@drawWithContent

    val room = bleed().toPx()
    drawIntoCanvas { canvas ->
        canvas.saveLayer(
            Rect(-room, -room, size.width + room, size.height + room),
            layerPaint(alpha = value),
        )
    }
    drawContent()
    drawIntoCanvas { canvas -> canvas.restore() }
}

/**
 * A translucent layer's alpha, composited from a cached offscreen layer.
 * Plain alpha on overlapping content already renders offscreen, but anew
 * every frame the screen redraws (a "alpha caused saveLayer" render pass);
 * the cached layer looks identical, is clipped to the same bounds, and is
 * only re-rendered when its content changes. Opaque layers stay direct.
 */
fun androidx.compose.ui.graphics.GraphicsLayerScope.cachedAlpha(value: Float) {
    alpha = value
    compositingStrategy = if (value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}

/**
 * Keeps content that is not changing in a cached render layer while [still]
 * holds. The renderer replays everything on screen each frame, and an
 * offscreen fade (a [letterFadeIn] at rest, a [glyphLayerAlpha]) inside it
 * costs a whole GPU render pass every time; inside a cached layer it runs
 * only when the content itself changes, and each frame just draws a texture.
 *
 * The layer reaches [bleed] past the content on every side without changing
 * layout ([LayerOutsets]), so glyphs overhanging their box, which the fades'
 * own layers keep, are not clipped by the offscreen buffer. While [still] is
 * false the content draws directly as before; read in the draw phase only, so
 * switching never recomposes.
 *
 * Before Compose 1.12 the layer was widened by wrapping it in two opposing
 * layout modifiers; outsets do the same with one node, no extra measure/place
 * passes, on every word tile that rests faded.
 */
fun Modifier.cachedWhileStill(bleed: Dp = FadeLayerBleed, still: () -> Boolean): Modifier =
    graphicsLayer {
        outsets = LayerOutsets(bleed)
        compositingStrategy = if (still()) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }

/**
 * One word-local bloom inside a larger shaped [Text] (Arabic-only / no-gloss).
 *
 * Constraints that ruled out earlier approaches:
 * - Per-glyph [SpanStyle]s flip Uthmanic Hafs joining (#133).
 * - A separate overlay [Text] of one word re-shapes in isolation (no fade).
 *   [ColorReveal]'s mask is a lone layout too ([WordInkCache]), but built from
 *   the line's own text spans and style and trusted only when its advance
 *   matches the line's; it only lays tint and glow over glyphs the line drew.
 * - [drawText] with a [Color] argument does **not** override existing
 *   [SpanStyle] colours — painting over a transparent active span stays
 *   invisible until the word becomes recited.
 * - Inflated paper/orange rects bleed onto neighbours.
 * - Baking "upcoming" into span colours, or animating upcoming dim from 0,
 *   flashes the whole ayah full-ink when playback lands on it. Upcoming dim
 *   is a full-strength draw-phase cover from the first Upcoming frame.
 *
 * So every bloom operates on the ayah's already-shaped [TextLayoutResult],
 * clipped to [TextLayoutResult.getPathForRange]:
 * - [UpcomingDim]: punches the glyph layer over the word's line box
 *   (padded horizontally, confined to its line) so unread ink reveals
 *   the paper already there — the page, or a gather stain.
 * - [InkReveal]: same punch, coverage `1 − glyphAlpha` along the wash curve.
 * - [ColorReveal]: re-draw shaped glyphs, [BlendMode.SrcIn]-tint orange,
 *   then apply the [letterFadeIn] DstIn wash.
 */
sealed class ShapedWordBloom {
    abstract val range: IntRange

    /** Upcoming words: punch unread glyphs from the first Upcoming frame —
     * never animate the cover up from 0 (that briefly showed the whole
     * unread ayah at full ink). */
    data class UpcomingDim(
        override val range: IntRange,
        val paper: Color,
        val coverAlpha: Float,
        /**
         * Overrides the modifier's `coverPad` for this cover alone.
         *
         * The pad exists so a *word's* mask reaches the glyph overhang its box
         * does not contain, and its neighbours are words that redraw over
         * anything it laps. The ﴿N﴾ mark is the one cover with nothing to
         * redraw after it: it fades on its own clock while the ink either side
         * of it holds still, so the reach pulled 4 dp of a held word's tail
         * down and back up with the number. Zero here keeps the mark's fade to
         * the mark.
         */
        val pad: Dp? = null,
    ) : ShapedWordBloom()

    /** First-pass ink: punch over full-ink glyphs, wash from
     * [restingAlpha] → 1 (same curve as [letterFadeIn]). [feather] overrides
     * the modifier-level feather when set — a tajweed-paced word narrows its
     * edge so letter dwell stays visible. */
    data class InkReveal(
        override val range: IntRange,
        val progress: Float,
        val paper: Color,
        val restingAlpha: Float,
        val feather: Float? = null,
        /** Deposited ink can dissolve in place while its old edge stays fixed. */
        val revealedAlpha: Float = 1f,
    ) : ShapedWordBloom()

    /**
     * Paper ink (docs/PAPER_INK.md): this word is drawn by the shared paper
     * ink pipeline — its printed glyphs erased from the layer, then the ink
     * shader. Until the word's field is generated it draws [fallback], the
     * blooms it would otherwise have had, and a word that started its wash in
     * the fallback finishes it there rather than switching mid-letter.
     * [after] is drawn over the ink (a verse recess dimming a drying word).
     */
    class PaperInk(
        override val range: IntRange,
        val frame: com.beautifulquran.ui.theme.paperink.PaperInk.Frame,
        val fallback: List<ShapedWordBloom>,
        val after: List<ShapedWordBloom> = emptyList(),
    ) : ShapedWordBloom()

    /** Paper ink: generate this word's field ahead of its turn. Draws nothing. */
    class PaperInkWarm(override val range: IntRange) : ShapedWordBloom()

    /** Light ink: build this word's blurs ahead of its turn. Draws nothing. */
    class LightWarm(override val range: IntRange) : ShapedWordBloom()

    /** The Ink Lab's mark under a tarjīʿ candidate: a sparkline of the pulse
     * the word will be given ([drawPulseTrace]). Never drawn outside the lab. */
    class PulseTrace(
        override val range: IntRange,
        val color: Color,
        val line: FloatArray?,
        val played: Float,
    ) : ShapedWordBloom()

    /** Tinted ink (orange repeat, white-gold glint): shaped glyphs tinted to
     * [color], wash from [restingAlpha] → 1, then dissolve via [layerAlpha].
     * [feather] overrides the modifier-level feather when set, same as
     * [InkReveal] — a tinted wash riding a paced sweep must share its edge. */
    data class ColorReveal(
        override val range: IntRange,
        val progress: Float,
        val color: Color,
        val restingAlpha: Float = 0f,
        val layerAlpha: Float = 1f,
        val feather: Float? = null,
        val colorAlpha: Float = 1f,
        /** Subtle blurred glyph-outline halo used by Nightfall's glimmer. */
        val glowAlpha: Float = 0f,
        val glowRadius: Float = 3.5f,
        /** The rest of a light's falloff around the halo: a tight bloom and a
         * wide faint veil ([veilColor], else [color]), at fixed multiples of
         * [glowRadius]. Zero leaves the single halo. */
        val bloomAlpha: Float = 0f,
        val veilAlpha: Float = 0f,
        val veilColor: Color = Color.Unspecified,
        /** How much of the word the directional mask may reveal. */
        val revealFraction: Float = 1f,
        /** The glimmer's optics (docs/LIGHT_INK.md); null, or a word whose
         * light is not built yet, draws the plain tint and glow. */
        val light: LightInkTuning? = null,
        /** How far the letters beneath are already read (0 dark, 1 full ink), for [light]. */
        val under: Float = 0f,
        /** A repeat's terracotta: see [LightInk.Frame.flame]. */
        val flame: Boolean = false,
    ) : ShapedWordBloom() {
        /** Match the ink's wash travel; halo bleed expands only the mask's painted area. */
        internal fun washBounds(line: Rect, coverPad: Float): Rect =
            linePaperCoverBounds(line, coverPad)
    }
}

/**
 * This glimmer as the light ink draws it, its wash crossing [cover] by the
 * same travel the plain glimmer's mask makes.
 */
internal fun ShapedWordBloom.ColorReveal.lightFrame(
    tuning: LightInkTuning, cover: Rect, rtl: Boolean, feather: Float,
): LightInk.Frame {
    val p = progress.coerceIn(0f, 1f)
    val edge = (cover.width * feather).coerceAtLeast(1f)
    return LightInk.Frame(
        tuning = tuning, color = color, veilColor = veilColor,
        tint = colorAlpha, layer = layerAlpha, glowRadiusDp = glowRadius,
        bloomAlpha = bloomAlpha, haloAlpha = glowAlpha, veilAlpha = veilAlpha,
        rtl = rtl, leading = if (rtl) cover.right else cover.left, edge = edge,
        head = p * (cover.width * revealFraction.coerceIn(0f, 1f) + edge), progress = p,
        under = under, flame = flame,
    )
}

/**
 * A word's pulse as a sparkline under it, in ink-wipe direction across
 * [left]..[right]: [line] is the light the word will be given, one value
 * (−1..1) per step of its span in time. It is drawn translucent; the first
 * [played] (0..1) of it turns opaque as the word is recited. [bottom] is the word's box. Until
 * [line] is worked out it is a faint dashed rule; a flat line is a word that may
 * pulse and in this recitation does not.
 */
internal fun DrawScope.drawPulseTrace(
    left: Float,
    right: Float,
    bottom: Float,
    line: FloatArray?,
    played: Float,
    rtl: Boolean,
    color: Color,
) {
    val inset = 2.dp.toPx()
    val width = right - left - inset * 2f
    if (width <= 0f) return
    val swing = 6.dp.toPx()
    val baseline = bottom - swing - 1.dp.toPx()
    if (line == null || line.size < 2) {
        // Not worked out: dashes, so it is never mistaken for a word whose
        // line was worked out and is flat.
        val dash = 3.dp.toPx()
        var at = left + inset
        while (at < right - inset) {
            drawLine(
                color.copy(alpha = color.alpha * 0.35f),
                Offset(at, baseline), Offset(minOf(at + dash, right - inset), baseline), 1.dp.toPx(),
            )
            at += dash * 2f
        }
        return
    }
    fun x(i: Int): Float {
        val along = i / (line.size - 1f) * width
        return if (rtl) right - inset - along else left + inset + along
    }
    val heardTo = (played.coerceIn(0f, 1f) * (line.size - 1)).toInt()
    val stroke = 1.dp.toPx()
    val ahead = color.copy(alpha = color.alpha * 0.45f)
    for (i in 1 until line.size) {
        drawLine(
            color = if (i <= heardTo) color else ahead,
            start = Offset(x(i - 1), baseline - line[i - 1].coerceIn(-1f, 1f) * swing),
            end = Offset(x(i), baseline - line[i].coerceIn(-1f, 1f) * swing),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Whether this bloom lays paper down rather than ink: an unread dim, a fading
 * ﴿N﴾ mark, or the first-pass reveal that is paper pulled back off the glyphs.
 */
internal val ShapedWordBloom.isPaperCover: Boolean
    get() = this is ShapedWordBloom.UpcomingDim || this is ShapedWordBloom.InkReveal

/**
 * Every paper cover in a frame, then every ink layer, each keeping its own
 * order.
 *
 * A cover reaches past its own box by `coverPad` to catch glyph overhang, and
 * that is safe because — as [Modifier.shapedWordBloom] puts it — "any neighbour
 * ink it laps is redrawn by the same text pass". The glint halo is the one
 * layer that is not: it is a one-shot blur emitted for a single word, and
 * nothing redraws it. Let a later cover land on top of it and it is cut square
 * along the line box, so a lit word wears a rectangle.
 *
 * This has to be applied where a frame's blooms are *finally* assembled, not
 * inside one word's or one verse's share of them. Every caller that
 * concatenates per-token or per-verse lists rebuilds the interleaving at its
 * own level, which is exactly how the bug outlived a fix applied one layer
 * down ([buildShapedBlooms] alone).
 *
 * Covers keep their order relative to each other and so do inks, so nothing
 * else about the frame moves.
 */
internal fun List<ShapedWordBloom>.coversFirst(): List<ShapedWordBloom> {
    var seenInk = false
    var interleaved = false
    for (bloom in this) {
        if (bloom.isPaperCover) {
            if (seenInk) { interleaved = true; break }
        } else {
            seenInk = true
        }
    }
    if (!interleaved) return this
    val ordered = ArrayList<ShapedWordBloom>(size)
    filterTo(ordered) { it.isPaperCover }
    filterNotTo(ordered) { it.isPaperCover }
    return ordered
}

/** Unread covers punch the glyph layer ([BlendMode.DstOut]) so the wash
 * reveals whatever is already on the paper. Painting page colour would
 * cut a cream hole in a gather stain. */
internal fun paperCoverBlendMode(punchToBackdrop: Boolean): BlendMode =
    if (punchToBackdrop) BlendMode.DstOut else BlendMode.SrcOver

/**
 * Draw-phase blooms for word(s) inside a shaped ayah [Text]. Layers are read
 * only at draw time so the sweep never recomposes or reshapes the ayah.
 */
fun Modifier.shapedWordBloom(
    blooms: () -> List<ShapedWordBloom>,
    layout: () -> TextLayoutResult?,
    rtl: Boolean,
    /** Feather width relative to the word; see [InkWashFeather]. */
    feather: Float = InkWashFeather,
    /**
     * How far a word's paper mask reaches past its box, for glyph overhang.
     *
     * Right when the words of a line share one [Text] — the mask covers its
     * own word's overhang and any neighbour ink it laps is redrawn by the same
     * text pass. Wrong when each word is its own node, as on the mushaf leaf:
     * there the mask is the last thing drawn over that word's box, so the reach
     * paints paper across the neighbouring word's ink and its ayah mark, and
     * the page looks chewed at every word boundary while it recites. Those
     * callers pass zero.
     */
    coverPad: Dp = PaperCoverPad,
    /**
     * Whether a tinted wash is clipped to its own range's selection path.
     *
     * [TextLayoutResult.getPathForRange] encloses the *selection*, not the
     * letterforms: it stops at the word's advance and its line box. Where a
     * line's words share one [Text] (true), the tint is masked by the word
     * drawn alone instead ([WordInkCache]), which keeps the orange off the word
     * beside it without cutting its own overhang; the selection clip is only
     * the fallback where the word cannot be drawn alone.
     *
     * On the mushaf leaf each word is its own node, and a QCF glyph inks past
     * its advance — a tail sweeping under the word before it, a mark riding
     * high. Clipped there, the tint stopped at that box while the letter kept
     * going, so a repeat coloured the middle of a word and left its overhang
     * black along a straight edge. Those callers pass false: the layer holds
     * only this word, the tint is [BlendMode.SrcIn] against the word's own
     * redrawn glyphs, and so it is masked by the letterform exactly as the
     * first-pass wash is ([Modifier.letterFadeIn]).
     */
    clipTintToRange: Boolean = true,
    /**
     * Whether the text is set `TextAlign.Justify`.
     *
     * It changes where the ink *is*, not merely how it looks: a justified line
     * is stretched to the measure after it is measured, and the selection path
     * this works from never learns of it. See [justifyShift]. Every caller that
     * sets ragged or centred text leaves this false and is unaffected.
     */
    justified: Boolean = false,
    /**
     * The advance of the hyphen the breaker draws, in the same hand as the text.
     *
     * Only a [justified] and hyphenating caller needs it; see [justifyShift].
     */
    hyphenPx: Float = 0f,
    /**
     * How far a paper cover reaches past the start or end of a line it closes;
     * see [lineEndReach]. Only for text whose lines share one layout: on a
     * per-word node every cover "ends a line", and the reach would paper over
     * the neighbouring word, the reason those callers zero [coverPad].
     */
    lineEndPad: Dp = 0.dp,
): Modifier {
    val stops = FloatArray(InkProfileStops) { i -> i / (InkProfileStops - 1f) }
    val lineBoundsCache = LineBoundsCache(justified, hyphenPx)
    val glyphHaloCache = GlyphHaloCache()
    val glyphPathCache = GlyphPathCache()
    val wordInkCache = WordInkCache()
    val raisedMarkTrace = RaisedMarkTraceCache()
    val washBrushCache = WashBrushCache(rtl, stops)
    val paperInk = PaperInkBlooms(rtl, lineBoundsCache, wordInkCache)
    return drawWithContent {
        // The one place a frame is consumed, and so the one place the
        // covers-before-ink order can be guaranteed. Enforcing it in the
        // builders instead left it to be re-broken by every caller that
        // concatenates their output — which is how a cover kept landing on a
        // lit word's halo after the builders had been fixed. See [coversFirst].
        val bloomList = paperInk.resolve(blooms().coversFirst(), layout(), clipTintToRange)
        val punchLayer = bloomList.any { bloom ->
            when (bloom) {
                is ShapedWordBloom.UpcomingDim -> bloom.coverAlpha > 0f
                is ShapedWordBloom.InkReveal -> bloom.progress < 1f || bloom.revealedAlpha < 1f
                is ShapedWordBloom.ColorReveal -> false
                is ShapedWordBloom.PulseTrace -> false
                // Erasing the printed glyphs needs this word's own layer.
                is ShapedWordBloom.PaperInk -> true
                is ShapedWordBloom.PaperInkWarm -> false
                is ShapedWordBloom.LightWarm -> false
            }
        }
        val coverBlend = paperCoverBlendMode(punchLayer)
        if (punchLayer) {
            val extra = maxOf(FadeLayerBleed, coverPad, bloomList.glowReach()).toPx()
            drawIntoCanvas { canvas ->
                canvas.saveLayer(
                    Rect(-extra, -extra, size.width + extra, size.height + extra),
                    layerPaint(),
                )
            }
        }
        try {
            drawContent()
        val textLayout = layout() ?: return@drawWithContent
        val bleed = FadeLayerBleed.toPx()
        bloomList.forEach { bloom ->
            val range = bloom.range
            if (range.isEmpty()) return@forEach
            val length = textLayout.layoutInput.text.length
            if (length == 0) return@forEach
            val start = range.first.coerceIn(0, length)
            val endExclusive = (range.last + 1).coerceIn(start, length)
            if (endExclusive <= start) return@forEach

            // Each bloom kind derives only the geometry it paints with:
            // the paper covers work off line boxes (memoised — they change on
            // relayout, not as the wash advances), and only [ColorReveal] needs
            // the shaped glyph path. Deriving both for every bloom meant a long
            // ayah rebuilt ~2 paths per word on every animation frame.
            when (bloom) {
                is ShapedWordBloom.PaperInk -> paperInk.draw(this, bloom)
                is ShapedWordBloom.PaperInkWarm -> Unit
                is ShapedWordBloom.LightWarm -> {
                    if (!LightInk.mayWarm()) return@forEach
                    if (clipTintToRange) {
                        wordInkCache.inkFor(
                            textLayout, start, endExclusive,
                            lineBoundsCache.boundsFor(textLayout, start, endExclusive),
                        )?.let { LightInk.word(it.layout, it.offset.x, it.offset.y) }
                    } else {
                        LightInk.word(textLayout)
                    }
                }
                is ShapedWordBloom.PulseTrace -> {
                    lineBoundsCache.boundsFor(textLayout, start, endExclusive).forEach { bounds ->
                        drawPulseTrace(
                            bounds.left, bounds.right, bounds.bottom,
                            bloom.line, bloom.played, rtl, bloom.color,
                        )
                    }
                }
                is ShapedWordBloom.UpcomingDim -> {
                    val a = bloom.coverAlpha.coerceIn(0f, 1f)
                    if (a <= 0f) return@forEach
                    val lineBounds = lineBoundsCache.boundsFor(textLayout, start, endExclusive)
                    // The bounds already span the layout's full line height.
                    // Bleed only horizontally: vertical padding lets an
                    // unread line's paper mask climb into the preceding line
                    // and fade a read word's descender (g/j/p/q/y).
                    val pad = (bloom.pad ?: coverPad).toPx()
                    lineBounds.forEach { bounds ->
                        val cover = lineEndReach(
                            textLayout,
                            linePaperCoverBounds(bounds, pad),
                            start,
                            endExclusive,
                            lineEndPad.toPx(),
                        )
                        clipRect(
                            left = cover.left,
                            top = cover.top,
                            right = cover.right,
                            bottom = cover.bottom,
                        ) {
                            drawRect(
                                color = bloom.paper.copy(alpha = a),
                                topLeft = Offset(cover.left, cover.top),
                                size = Size(cover.width, cover.height),
                                blendMode = coverBlend,
                            )
                        }
                    }
                    // Pause ligatures ink past the line paper. Trace that stroke.
                    lineBounds.singleOrNull()?.let { line ->
                        coverRaisedMarks(
                            textLayout = textLayout,
                            start = start,
                            endExclusive = endExclusive,
                            line = line,
                            padPx = pad,
                            coverAlpha = a,
                            blendMode = coverBlend,
                            trace = raisedMarkTrace,
                        )
                    }
                }
                is ShapedWordBloom.InkReveal -> {
                    // Full ink is already on the page; pull paper back along the
                    // wash so glyphs breathe in. Padded clip covers mark/AA
                    // overhangs (same as UpcomingDim).
                    val p = bloom.progress.coerceIn(0f, 1f)
                    if (p >= 1f && bloom.revealedAlpha >= 1f) return@forEach
                    val lineBounds = lineBoundsCache.boundsFor(textLayout, start, endExclusive)
                    val pad = coverPad.toPx()
                    // One wash across the whole range, however many lines it
                    // is set over.
                    //
                    // A word is one line's worth of ink, so for every caller
                    // that draws words this is a single cover and the arithmetic
                    // below collapses to what it always was. A range that *is*
                    // set over several lines — a verse of English prose, which
                    // is one reveal spanning a paragraph — must be washed in
                    // reading order: the wash crosses line one, then line two.
                    // Giving each line the same progress lit the whole block at
                    // once, which is the one thing the ink is not allowed to do.
                    // Summed off the cached line boxes instead of a fresh list
                    // of padded covers: [linePaperCoverBounds] widens each box by
                    // [pad] on both sides and changes nothing else.
                    var total = 0f
                    for (i in lineBounds.indices) {
                        total += lineBounds[i].width + pad * 2f
                    }
                    total = total.coerceAtLeast(1f)
                    val edge = (total * (bloom.feather ?: feather)).coerceAtLeast(1f)
                    val brush = washBrushCache.brushFor(bloom.paper, bloom.restingAlpha, edge, bloom.revealedAlpha)
                    val head = p * (total + edge)
                    var travelled = 0f
                    for (i in lineBounds.indices) {
                        val cover = linePaperCoverBounds(lineBounds[i], pad)
                        // The clip/draw rect already includes [pad] for glyph
                        // overhang, so the wash must use that same geometry.
                        // Otherwise an end glyph such as EB Garamond's “g”
                        // sits outside the calculated width: its bowl reveals
                        // while the right-swept descender remains faint until
                        // progress snaps to 1.
                        val washLeft = cover.left
                        val w = cover.width
                        // Where the head stands within this line, measured from
                        // the line's own leading edge.
                        val local = head - travelled
                        travelled += w
                        val headX = if (rtl) {
                            washLeft + (w - local)
                        } else {
                            washLeft + local - edge
                        }
                        clipRect(
                            left = cover.left,
                            top = cover.top,
                            right = cover.right,
                            bottom = cover.bottom,
                        ) {
                            translate(left = headX, top = 0f) {
                                drawRect(
                                    brush = brush,
                                    topLeft = Offset(washLeft - headX, cover.top),
                                    size = Size(w, cover.height),
                                    blendMode = coverBlend,
                                )
                            }
                        }
                        // Same ligature, while this word is the one being read.
                        if (lineBounds.size == 1) {
                            coverRaisedMarks(
                                textLayout = textLayout,
                                start = start,
                                endExclusive = endExclusive,
                                line = lineBounds[i],
                                padPx = pad,
                                coverAlpha = 1f,
                                blendMode = coverBlend,
                                trace = raisedMarkTrace,
                                washHeadX = headX,
                                washBrush = brush,
                            )
                        }
                    }
                }
                is ShapedWordBloom.ColorReveal -> {
                    if (bloom.layerAlpha <= 0f) return@forEach
                    // Re-draw the same shaped glyphs, tint them orange with
                    // SrcIn (keeps harf shapes), then DstIn-wash like letterFadeIn.
                    // The glyph path is needed here and nowhere else.
                    // Where words share the layout, the word's own ink is the
                    // mask ([WordInkCache]); the selection clip only where that
                    // cannot be had.
                    val ink = if (clipTintToRange) {
                        wordInkCache.inkFor(
                            textLayout,
                            start,
                            endExclusive,
                            lineBoundsCache.boundsFor(textLayout, start, endExclusive),
                        )
                    } else {
                        null
                    }
                    val clipped = clipTintToRange && ink == null
                    val shaped = if (ink == null) {
                        glyphPathCache.shapedFor(textLayout, start, endExclusive)
                    } else {
                        null
                    }
                    val p = bloom.progress.coerceIn(0f, 1f)
                    val bounds = ink?.box ?: shaped!!.bounds
                    if (bounds.isEmpty || bounds.width <= 0f) return@forEach
                    // The optical glimmer draws tint, glow and wash in one pass.
                    // It needs the word laid out alone; one set over two lines
                    // keeps the plain glimmer below.
                    if (bloom.light != null && !clipped) {
                        val origin = ink?.offset ?: Offset.Zero
                        val word = LightInk.word(ink?.layout ?: textLayout, origin.x, origin.y)
                        val line = lineBoundsCache.boundsFor(textLayout, start, endExclusive).singleOrNull()
                        if (word != null && line != null) {
                            val cover = bloom.washBounds(line, coverPad.toPx())
                            with(LightInk) {
                                drawLightInk(
                                    word, origin.x, origin.y,
                                    bloom.lightFrame(bloom.light, cover, rtl, bloom.feather ?: feather),
                                )
                            }
                            return@forEach
                        }
                    }
                    val colorBleed = maxOf(
                        bleed,
                        // A blur's sigma is ~0.58 of its radius: twice the
                        // radius is past three sigma, where it has run out.
                        bloom.glowRadius.dp.toPx() * 2f *
                            (if (bloom.veilAlpha > 0f) GLOW_VEIL_RADIUS else 1f),
                    )
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(
                            Rect(
                                bounds.left - colorBleed,
                                bounds.top - colorBleed,
                                bounds.right + colorBleed,
                                bounds.bottom + colorBleed,
                            ),
                            // Fade the finished tint and halo together. SrcIn
                            // below also reaches the halo inside the range;
                            // fading its source would dry that light twice.
                            layerPaint(alpha = bloom.layerAlpha.coerceIn(0f, 1f)),
                        )
                    }
                    // Glow rides the same DstIn directional wash as the tint —
                    // do not also multiply by smootherstep(p): that whole-word
                    // gate kept the halo invisible until the bloom finished.
                    // Widest first, so each tighter layer lights the one under it.
                    for (layer in 0..2) {
                        val strength = when (layer) {
                            0 -> bloom.veilAlpha
                            1 -> bloom.glowAlpha
                            else -> bloom.bloomAlpha
                        }
                        val glowAlpha = strength.coerceIn(0f, 1f)
                        if (glowAlpha <= 0f) continue
                        val scale = when (layer) {
                            0 -> GLOW_VEIL_RADIUS
                            1 -> 1f
                            else -> GLOW_BLOOM_RADIUS
                        }
                        val halo = glyphHaloCache.haloFor(
                            textLayout = textLayout,
                            start = start,
                            endExclusive = endExclusive,
                            radiusPx = bloom.glowRadius.dp.toPx() * scale,
                            // Same fence as the tint: where the node holds one
                            // word, the selection path is not its silhouette.
                            clipPath = shaped?.path?.takeIf { clipped },
                            overhangPx = bleed,
                            ink = ink,
                            grainLevels = if (layer == 0) GLOW_VEIL_GRAIN else 0f,
                            // The light may spill under the words around this
                            // one and fade out there; see [glowReachPx].
                            reachPx = glowReachPx(bloom.glowRadius.dp.toPx(), scale),
                        ) ?: continue
                        val glowColor = if (layer == 0 && bloom.veilColor != Color.Unspecified) {
                            bloom.veilColor
                        } else {
                            bloom.color
                        }
                        val glowPaint = android.graphics.Paint(
                            android.graphics.Paint.ANTI_ALIAS_FLAG,
                        ).apply {
                            setManagedColor(glowColor.copy(alpha = glowAlpha))
                        }
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawBitmap(
                                halo.bitmap,
                                halo.left,
                                halo.top,
                                glowPaint,
                            )
                        }
                    }
                    val tint = bloom.color.copy(
                        alpha = bloom.colorAlpha.coerceIn(0f, 1f),
                    )
                    if (clipped) {
                        clipPath(shaped!!.path) {
                            drawText(textLayoutResult = textLayout)
                            drawRect(
                                color = tint,
                                topLeft = Offset(bounds.left, bounds.top),
                                size = Size(bounds.width, bounds.height),
                                blendMode = BlendMode.SrcIn,
                            )
                        }
                    } else {
                        // Unclipped, the tint reaches every pixel the word
                        // actually inks: SrcIn writes only where the redrawn
                        // glyphs are, so the letterform is the mask and the
                        // overhang colours with the stroke it belongs to.
                        if (ink != null) {
                            translate(left = ink.offset.x, top = ink.offset.y) {
                                drawText(textLayoutResult = ink.layout)
                            }
                        } else {
                            drawText(textLayoutResult = textLayout)
                        }
                        drawRect(
                            color = tint,
                            topLeft = Offset(
                                bounds.left - colorBleed,
                                bounds.top - colorBleed,
                            ),
                            size = Size(
                                bounds.width + colorBleed * 2f,
                                bounds.height + colorBleed * 2f,
                            ),
                            blendMode = BlendMode.SrcIn,
                        )
                    }
                    if (p < 1f || bloom.revealFraction < 1f) {
                        // One wash across the whole range, however many lines it
                        // is set over — the same reading-order travel InkReveal
                        // uses. A hyphenated word sets its fragments on two
                        // lines, and the union bounds of that span the width of
                        // the whole line: sweeping the union lit the gap between
                        // the fragments and washed both at once. Each line takes
                        // its own share of the head instead.
                        val tintBounds = lineBoundsCache.boundsFor(
                            textLayout,
                            start,
                            endExclusive,
                        )
                        // Halo padding is not part of the word's wash distance:
                        // including it made mid-hold glint trail the revealed ink.
                        // The full bleed still belongs to the mask rect below.
                        val washPad = coverPad.toPx()
                        var total = 0f
                        for (i in tintBounds.indices) {
                            total += tintBounds[i].width + washPad * 2f
                        }
                        total = total.coerceAtLeast(1f)
                        val lineEdge =
                            (total * (bloom.feather ?: feather)).coerceAtLeast(1f)
                        // The white DstIn ramp — paper null. See [WashBrushCache].
                        val brush =
                            washBrushCache.brushFor(null, bloom.restingAlpha, lineEdge)
                        val lineHead = p *
                            (total * bloom.revealFraction.coerceIn(0f, 1f) + lineEdge)
                        var travelled = 0f
                        for (i in tintBounds.indices) {
                            val lineBox = tintBounds[i]
                            val cover = bloom.washBounds(lineBox, washPad)
                            val wLine = cover.width
                            val local = lineHead - travelled
                            travelled += wLine
                            val headX = if (rtl) {
                                cover.right - local
                            } else {
                                cover.left + local - lineEdge
                            }
                            // The mask has to reach every pixel this layer could
                            // have painted, not just the line box. The halo is
                            // blurred out to [colorBleed] past the glyphs, so a
                            // DstIn pass bounded by the box left that fringe
                            // untouched: a word the sweep had not reached yet
                            // still wore its full glow, hanging under the line
                            // with no ink inside it.
                            //
                            // Only the painted area grows. The travel —
                            // [total], [headX], and the brush's own origin under
                            // [translate] — is still measured from [cover], and
                            // the ramp is a horizontal clamped gradient, so
                            // widening the rect cannot move or reshape it.
                            val mask = washMaskRect(
                                cover = cover,
                                bleed = colorBleed,
                                openTop = i == 0,
                                openBottom = i == tintBounds.lastIndex,
                            )
                            fun wash(rect: Rect) {
                                clipRect(
                                    left = rect.left,
                                    top = rect.top,
                                    right = rect.right,
                                    bottom = rect.bottom,
                                ) {
                                    translate(left = headX, top = 0f) {
                                        drawRect(
                                            brush = brush,
                                            topLeft = Offset(rect.left - headX, rect.top),
                                            size = Size(rect.width, rect.height),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                            }
                            wash(mask)
                            // An inner edge stays shut only where the next
                            // line's own mask is there to take over. Past it,
                            // nothing else washes this line's spill, and the
                            // halo of words not yet said lay under them as a
                            // lit strip with a hard top edge.
                            if (i > 0) {
                                val above = bloom.washBounds(tintBounds[i - 1], washPad)
                                washMaskSpill(cover, colorBleed, above, below = false)
                                    .forEach(::wash)
                            }
                            if (i < tintBounds.lastIndex) {
                                val below = bloom.washBounds(tintBounds[i + 1], washPad)
                                washMaskSpill(cover, colorBleed, below, below = true)
                                    .forEach(::wash)
                            }
                        }
                    }
                    drawIntoCanvas { canvas -> canvas.restore() }
                }
            }
        }
        } finally {
            if (punchLayer) {
                drawIntoCanvas { canvas -> canvas.restore() }
            }
        }
    }
}

/**
 * The paper ink's adapter for shaped text: maps a word's range to a
 * [com.beautifulquran.ui.theme.paperink.PaperInk.Source] — the word laid out
 * alone ([WordInkCache]) where words share a line, the node's own layout where
 * each word is its own node — and swaps in a word's fallback blooms until its
 * field is ready.
 */
private class PaperInkBlooms(
    private val rtl: Boolean,
    private val lineBounds: LineBoundsCache,
    private val wordInk: WordInkCache,
) {
    private val latched = HashSet<Long>()
    private val seen = HashSet<Long>()
    private val sources = HashMap<Long, com.beautifulquran.ui.theme.paperink.PaperInk.Source>()
    private val words = HashMap<Long, com.beautifulquran.ui.theme.paperink.PaperInk.Word>()
    private var logCapture: Long? = null
    private var logLayout: TextLayoutResult? = null
    private val logChoices = HashMap<Long, Int>()

    fun resolve(
        blooms: List<ShapedWordBloom>,
        layout: TextLayoutResult?,
        sharedLine: Boolean,
    ): List<ShapedWordBloom> {
        val capture = com.beautifulquran.DevProfiling.captureStart.get()
        if (capture != logCapture || capture != null && layout !== logLayout) {
            logChoices.clear()
            logCapture = capture
            logLayout = if (capture == null) null else layout
        }
        if (blooms.none { it is ShapedWordBloom.PaperInk || it is ShapedWordBloom.PaperInkWarm }) {
            latched.clear()
            return blooms
        }
        sources.clear()
        words.clear()
        seen.clear()
        val out = ArrayList<ShapedWordBloom>(blooms.size + 4)
        for (bloom in blooms) {
            when (bloom) {
                is ShapedWordBloom.PaperInkWarm -> {
                    source(bloom.range, layout, sharedLine)?.let {
                        com.beautifulquran.ui.theme.paperink.PaperInk.word(it)
                    }
                }
                is ShapedWordBloom.PaperInk -> {
                    val key = rangeKey(bloom.range)
                    seen += key
                    val source = source(bloom.range, layout, sharedLine)
                    val word = if (key in latched || source == null) {
                        null
                    } else {
                        com.beautifulquran.ui.theme.paperink.PaperInk.word(source)
                    }
                    if (capture != null) {
                        val choice = if (word != null) 2 else if (key in latched) 1 else 0
                        if (logChoices.put(key, choice) != choice) {
                            val text = layout?.layoutInput?.text?.text.orEmpty()
                            val start = bloom.range.first.coerceIn(0, text.length)
                            val end = (bloom.range.last + 1).coerceIn(start, text.length)
                            com.beautifulquran.DevProfiling.recordEvent(
                                "paper-field rtl=$rtl word=${text.substring(start, end).take(80)} range=${bloom.range} " +
                                    "progress=${bloom.frame.progress} shader=${word != null} " +
                                    "fibre=${bloom.frame.fibreFringe} latched=${key in latched}",
                            )
                        }
                    }
                    if (word != null && source != null) {
                        sources[key] = source
                        words[key] = word
                        out += bloom
                        out += bloom.after
                    } else {
                        // A word already visibly washing in the fallback stays
                        // there, rather than changing hands mid-letter.
                        if (bloom.frame.progress > PAPER_INK_LATCH_PROGRESS || bloom.frame.wet > 0f) {
                            latched += key
                        }
                        out += bloom.fallback
                    }
                }
                else -> out += bloom
            }
        }
        latched.retainAll(seen)
        if (capture != null) logChoices.keys.retainAll(seen)
        return out
    }

    fun draw(scope: DrawScope, bloom: ShapedWordBloom.PaperInk) {
        val key = rangeKey(bloom.range)
        val word = words[key] ?: return
        val source = sources[key] ?: return
        with(com.beautifulquran.ui.theme.paperink.PaperInk) {
            scope.drawWord(word, source, bloom.frame, erase = true)
        }
    }

    private fun source(
        range: IntRange,
        layout: TextLayoutResult?,
        sharedLine: Boolean,
    ): com.beautifulquran.ui.theme.paperink.PaperInk.Source? {
        layout ?: return null
        val length = layout.layoutInput.text.length
        val start = range.first.coerceIn(0, length)
        val endExclusive = (range.last + 1).coerceIn(start, length)
        if (endExclusive <= start) return null
        // The host's text and the word's place in it: deterministic, and
        // distinct for a word that recurs within the paragraph.
        val placement = layout.layoutInput.text.text.hashCode() * 31 + start
        if (!sharedLine) {
            return com.beautifulquran.ui.theme.paperink.PaperInk.Source(layout, 0f, 0f, rtl, placement = placement)
        }
        val ink = wordInk.inkFor(layout, start, endExclusive, lineBounds.boundsFor(layout, start, endExclusive))
            ?: return null
        return com.beautifulquran.ui.theme.paperink.PaperInk.Source(
            ink.layout, ink.offset.x, ink.offset.y, rtl, placement = placement,
        )
    }

    private fun rangeKey(range: IntRange): Long = (range.first.toLong() shl 32) or (range.last.toLong() and 0xFFFFFFFFL)
}

/** Past this much of its wash, a word that began in the fallback finishes there. */
private const val PAPER_INK_LATCH_PROGRESS = 0.12f

/**
 * Per-word line boxes for one [TextLayoutResult], memoised across draw frames.
 *
 * The boxes are pure geometry of (layout, character range): they move only when
 * the ayah re-lays out, never as the wash advances. Without this, a recessed
 * 128-word ayah re-derived every word's boxes on every frame of the active
 * word's sweep — the wash itself is untouched, only the arithmetic behind it.
 * Bounded by the word count of one ayah and dropped whole when the layout
 * changes identity (font scale, width, text).
 */
private class LineBoundsCache(private val justified: Boolean, private val hyphenPx: Float) {
    private var layout: TextLayoutResult? = null
    private val byRange = HashMap<Long, List<Rect>>()

    fun boundsFor(textLayout: TextLayoutResult, start: Int, endExclusive: Int): List<Rect> {
        if (layout !== textLayout) {
            layout = textLayout
            byRange.clear()
        }
        val key = (start.toLong() shl 32) or endExclusive.toLong()
        byRange[key]?.let { return it }
        return computeLineBounds(textLayout, start, endExclusive, justified, hyphenPx)
            .also { byRange[key] = it }
    }
}

/**
 * Shaped glyph outlines for one [TextLayoutResult], memoised across draw frames.
 *
 * [TextLayoutResult.getPathForRange] walks the range's glyph runs and builds a
 * native [Path] on every call, and [ShapedWordBloom.ColorReveal] needs one on
 * every frame of the glint — so the active word rebuilt its outline at the
 * refresh rate for a shape that only moves when the ayah re-lays out. Same
 * lifetime rule as [LineBoundsCache] (dropped whole when the layout changes
 * identity), but LRU-bounded: a path holds native memory, and a search flash
 * can tint every word of a verse at once.
 */
private class GlyphPathCache {
    class Shaped(val path: Path, val bounds: Rect)

    private var layout: TextLayoutResult? = null
    private val byRange = object : LinkedHashMap<Long, Shaped>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Shaped>?): Boolean =
            size > 16
    }

    fun shapedFor(textLayout: TextLayoutResult, start: Int, endExclusive: Int): Shaped {
        if (layout !== textLayout) {
            layout = textLayout
            byRange.clear()
        }
        val key = (start.toLong() shl 32) or endExclusive.toLong()
        byRange[key]?.let { return it }
        val path = textLayout.getPathForRange(start, endExclusive)
        return Shaped(path, path.getBounds()).also { byRange[key] = it }
    }
}

/**
 * One word's ink on its own: the word laid out alone in the line's hand, and
 * where to draw it so it lands exactly on the word the line printed.
 *
 * Where a line's words share one [Text], the tint and the glow cannot be
 * masked by redrawing the whole layout: whatever mask keeps the orange off the
 * neighbours is a box, and a Hafs glyph does not stay in its box. A final و or
 * ن sweeps into the gap after its word; the wasla over the next word's ٱ rides
 * back into the same gap. Clipped at the advance, the tail kept its plain ink
 * along a straight edge; clipped at the gap, the neighbour's wasla took the
 * glimmer. Drawn alone, the word *is* the mask — every stroke it inks and
 * nothing of anyone else's.
 *
 * The word is shaped alone, which is the same shaping: Arabic joins and
 * positions marks within a word, never across the space. Null when that cannot
 * be trusted — a range over two lines, one holding an inline placeholder, or
 * one whose lone advance does not match the line's (a justified space inside
 * it) — and the caller falls back to the selection clip.
 */
private class WordInkCache {
    class WordInk(val layout: TextLayoutResult, val offset: Offset, val box: Rect)

    private var layout: TextLayoutResult? = null
    private var measurer: TextMeasurer? = null
    // Paper ink asks for every word of the paragraph each frame, in order: a
    // cap under the paragraph's word count evicts each entry before its next
    // use and re-shapes every word every frame. Cleared on relayout anyway.
    private val byRange = object : LinkedHashMap<Long, WordInk?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, WordInk?>?): Boolean =
            size > 512
    }

    /** [lineBoxes] are the range's line boxes, shifted for justification. */
    fun inkFor(
        textLayout: TextLayoutResult,
        start: Int,
        endExclusive: Int,
        lineBoxes: List<Rect>,
    ): WordInk? {
        if (layout !== textLayout) {
            layout = textLayout
            measurer = null
            byRange.clear()
        }
        val key = (start.toLong() shl 32) or endExclusive.toLong()
        if (byRange.containsKey(key)) return byRange[key]
        return measure(textLayout, start, endExclusive, lineBoxes).also { byRange[key] = it }
    }

    private fun measure(
        textLayout: TextLayoutResult,
        start: Int,
        endExclusive: Int,
        lineBoxes: List<Rect>,
    ): WordInk? {
        val box = lineBoxes.singleOrNull() ?: return null
        val line = textLayout.getLineForOffset(start)
        if (textLayout.getLineForOffset(endExclusive - 1) != line) return null
        val input = textLayout.layoutInput
        if (input.placeholders.any { it.start < endExclusive && it.end > start }) return null
        val textMeasurer = measurer ?: loneWordMeasurer(input).also { measurer = it }
        val word = textMeasurer.measureLoneWord(input, start, endExclusive)
        val a = word.getHorizontalPosition(0, usePrimaryDirection = true)
        val b = word.getHorizontalPosition(endExclusive - start, usePrimaryDirection = true)
        if (abs(abs(b - a) - box.width) > WordInkAdvanceSlackPx) return null
        return WordInk(
            layout = word,
            offset = Offset(
                x = box.left - minOf(a, b),
                y = textLayout.getLineBaseline(line) - word.firstBaseline,
            ),
            box = box,
        )
    }
}

/** How far a word's lone advance may differ from the line's before it is not trusted. */
private const val WordInkAdvanceSlackPx = 1f

/** Pause ligatures whose ink GPOS seats off the cursor box. U+06E1 stays inside it. */
internal fun isRaisedPauseMark(code: Int): Boolean = when (code) {
    0x06D6, 0x06D7, 0x06D9, 0x06DA -> true
    else -> false
}

internal fun hasRaisedQuranMark(text: CharSequence, start: Int, endExclusive: Int): Boolean {
    val end = endExclusive.coerceAtMost(text.length)
    var index = start.coerceAtLeast(0)
    while (index < end) {
        if (isRaisedPauseMark(text[index].code)) return true
        index++
    }
    return false
}

/**
 * Where the trace bitmap is blitted, and where the lone word is painted in it.
 *
 * [left] and [top] are integer, so the blit is one bitmap pixel per screen
 * pixel. [translateX] and [translateY] place the lone word's origin at the
 * same subpixel phase it has on the shared line: a filtered draw at a
 * fractional position softens a thin ligature, and the tip stays lighter
 * than the letters.
 */
internal class RaisedMarkBlit(
    val left: Float,
    val top: Float,
    val translateX: Float,
    val translateY: Float,
)

internal fun raisedMarkTraceBlit(
    lineLeft: Float,
    lineBaseline: Float,
    wordLeft: Float,
    wordBaseline: Float,
    inset: Float,
): RaisedMarkBlit {
    val screenX = lineLeft - wordLeft
    val screenY = lineBaseline - wordBaseline
    val left = floor(screenX) - inset
    val top = floor(screenY) - inset
    return RaisedMarkBlit(
        left = left,
        top = top,
        translateX = screenX - left,
        translateY = screenY - top,
    )
}

/**
 * Clear every painted pixel the line paper already covers, and make whatever
 * is left opaque.
 *
 * Returns whether any ink was left. That remainder is the overhang: the
 * pause stroke where it leaves the word, not a rectangle around the cursor.
 * The line punch is a solid rect. This stroke is a few pixels wide, so a
 * punch at its own coverage leaves it lighter than the letters beside it.
 * A pixel is addressed by its centre.
 */
internal fun clearCoveredTracePixels(
    pixels: IntArray,
    width: Int,
    originX: Float,
    originY: Float,
    paper: Rect,
): Boolean {
    if (width <= 0) return false
    var keep = false
    for (i in pixels.indices) {
        if (pixels[i] ushr 24 == 0) continue
        val x = i % width
        val y = i / width
        if (paper.contains(Offset(originX + x + 0.5f, originY + y + 0.5f))) {
            pixels[i] = 0
        } else {
            pixels[i] = 0xFFFFFFFF.toInt()
            keep = true
        }
    }
    return keep
}

/**
 * The pause ligature, traced from the word's own paint.
 *
 * GPOS seats the stroke off the cursor, and part of it already sits inside
 * the line paper, so a column from the font box both misses the tip and
 * reprints the body. Draw the word alone — Arabic shaping does not cross
 * the space — into a bitmap tall enough that the paint is not clipped, then
 * [clearCoveredTracePixels]. An empty clip before that paint makes
 * [androidx.compose.ui.text.android.TextLayout.paint] return without
 * drawing, which is why an earlier mask never showed.
 */
private class RaisedMarkTraceCache {
    class Trace(
        val image: ImageBitmap,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    )

    private data class Key(
        val start: Int,
        val endExclusive: Int,
        val padBits: Int,
        val leftBits: Int,
        val topBits: Int,
        val rightBits: Int,
        val bottomBits: Int,
    )

    private var layout: TextLayoutResult? = null
    private var measurer: TextMeasurer? = null
    private val byRange = object : LinkedHashMap<Key, Trace?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Trace?>?): Boolean =
            size > 16
    }

    fun traceFor(
        textLayout: TextLayoutResult,
        start: Int,
        endExclusive: Int,
        line: Rect,
        padPx: Float,
    ): Trace? {
        if (layout !== textLayout) {
            layout = textLayout
            measurer = null
            byRange.clear()
        }
        val key = Key(
            start,
            endExclusive,
            padPx.toBits(),
            line.left.toBits(),
            line.top.toBits(),
            line.right.toBits(),
            line.bottom.toBits(),
        )
        if (byRange.containsKey(key)) return byRange[key]
        return trace(textLayout, start, endExclusive, line, padPx).also { byRange[key] = it }
    }

    private fun trace(
        textLayout: TextLayoutResult,
        start: Int,
        endExclusive: Int,
        line: Rect,
        padPx: Float,
    ): Trace? {
        if (textLayout.getLineForOffset(start) != textLayout.getLineForOffset(endExclusive - 1)) {
            return null
        }
        val input = textLayout.layoutInput
        if (input.placeholders.any { it.start < endExclusive && it.end > start }) return null
        val fontSize = input.style.fontSize
        if (!fontSize.isSp) return null
        val fontPx = with(input.density) { fontSize.toPx() }
        if (fontPx <= 0f) return null
        val textMeasurer = measurer ?: loneWordMeasurer(input).also { measurer = it }
        val word = textMeasurer.measureLoneWord(input, start, endExclusive)
        val wordLength = word.layoutInput.text.length
        if (wordLength <= 0 || word.size.width <= 0 || word.size.height <= 0) return null
        val wordLeft = minOf(
            word.getHorizontalPosition(0, usePrimaryDirection = true),
            word.getHorizontalPosition(wordLength, usePrimaryDirection = true),
        )
        // Paint places the glyph from the cursor. The paper box is the selection.
        val cursorLeft = minOf(
            textLayout.getHorizontalPosition(start, usePrimaryDirection = true),
            textLayout.getHorizontalPosition(endExclusive, usePrimaryDirection = true),
        )
        val inset = ceil(fontPx).coerceAtLeast(1f)
        val blit = raisedMarkTraceBlit(
            lineLeft = cursorLeft,
            lineBaseline = textLayout.getLineBaseline(textLayout.getLineForOffset(start)),
            wordLeft = wordLeft,
            wordBaseline = word.firstBaseline,
            inset = inset,
        )
        val width = ceil(word.size.width + blit.translateX + inset).toInt()
        val height = ceil(word.size.height + blit.translateY + inset).toInt()
        if (width <= 0 || height <= 0 || width > 4096 || height > 4096) return null
        val glyphs = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(android.graphics.Canvas(glyphs))
        canvas.translate(blit.translateX, blit.translateY)
        word.multiParagraph.paint(canvas)
        val pixels = IntArray(width * height)
        glyphs.getPixels(pixels, 0, width, 0, 0, width, height)
        val paper = linePaperCoverBounds(line, padPx)
        val keep = clearCoveredTracePixels(pixels, width, blit.left, blit.top, paper)
        if (!keep) {
            glyphs.recycle()
            return null
        }
        glyphs.setPixels(pixels, 0, width, 0, 0, width, height)
        return Trace(
            image = glyphs.asImageBitmap(),
            left = blit.left,
            top = blit.top,
            width = width.toFloat(),
            height = height.toFloat(),
        )
    }
}

/**
 * Punch the traced pause stroke with the same cover the line already uses.
 *
 * [washBrush] set: the word is being read, and the stroke follows that wash.
 * Otherwise it takes the uniform cover of the faded word.
 */
private fun DrawScope.coverRaisedMarks(
    textLayout: TextLayoutResult,
    start: Int,
    endExclusive: Int,
    line: Rect,
    padPx: Float,
    coverAlpha: Float,
    blendMode: BlendMode,
    trace: RaisedMarkTraceCache,
    washHeadX: Float? = null,
    washBrush: Brush? = null,
) {
    if (washBrush == null && coverAlpha <= 0f) return
    if (!hasRaisedQuranMark(textLayout.layoutInput.text, start, endExclusive)) return
    val mask = trace.traceFor(textLayout, start, endExclusive, line, padPx) ?: return
    if (washBrush != null && washHeadX != null) {
        drawIntoCanvas { canvas ->
            canvas.saveLayer(
                Rect(mask.left, mask.top, mask.left + mask.width, mask.top + mask.height),
                layerPaint(blendMode = BlendMode.DstOut),
            )
        }
        drawImage(
            image = mask.image,
            dstOffset = IntOffset(mask.left.roundToInt(), mask.top.roundToInt()),
            dstSize = IntSize(mask.width.toInt(), mask.height.toInt()),
            filterQuality = FilterQuality.None,
        )
        translate(left = washHeadX, top = 0f) {
            drawRect(
                brush = washBrush,
                topLeft = Offset(mask.left - washHeadX, mask.top),
                size = Size(mask.width, mask.height),
                blendMode = BlendMode.DstIn,
            )
        }
        drawIntoCanvas { canvas -> canvas.restore() }
    } else {
        drawImage(
            image = mask.image,
            dstOffset = IntOffset(mask.left.roundToInt(), mask.top.roundToInt()),
            dstSize = IntSize(mask.width.toInt(), mask.height.toInt()),
            alpha = coverAlpha.coerceIn(0f, 1f),
            blendMode = blendMode,
            filterQuality = FilterQuality.None,
        )
    }
}

/**
 * Directional wash ramps, built once and reused across draw frames.
 *
 * A wash head moves every frame, and expressing that as the gradient's own
 * `startX`/`endX` meant a new [Brush] per line per bloom per frame. That is
 * worse than the object churn suggests: [androidx.compose.ui.graphics.ShaderBrush]
 * caches its native shader *on the brush instance*, so a fresh instance threw
 * the cache away and allocated an `android.graphics.LinearGradient` every time.
 *
 * The ramp itself is stable — the resting alpha is fixed per bloom kind and the
 * feather is locked when a word goes Active — so it is built once spanning
 * `0 → edge` at the origin, and callers [translate] the canvas to put that span
 * where the head stands. `TileMode.Clamp` extends the end colours over the rest
 * of the rect exactly as the absolute form did, so the pixels are unchanged.
 *
 * [paper] is the colour the ramp covers glyphs with ([ShapedWordBloom.InkReveal]);
 * null asks for the white `DstIn` mask ([ShapedWordBloom.ColorReveal]).
 */
private class WashBrushCache(private val rtl: Boolean, private val stops: FloatArray) {
    private data class Key(val paper: Color?, val restingAlphaBits: Int, val edgeBits: Int, val revealedAlphaBits: Int)

    private val byKey = object : LinkedHashMap<Key, Brush>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Brush>?): Boolean =
            size > 8
    }

    fun brushFor(paper: Color?, restingAlpha: Float, edge: Float, revealedAlpha: Float = 1f): Brush {
        val key = Key(paper, restingAlpha.toBits(), edge.toBits(), revealedAlpha.toBits())
        byKey[key]?.let { return it }
        val colors = stops.map { t ->
            val s = inkSmootherstep(t)
            val glyphAlpha = restingAlpha + (revealedAlpha - restingAlpha) * (if (rtl) s else 1f - s)
            if (paper == null) {
                Color.White.copy(alpha = glyphAlpha)
            } else {
                paper.copy(alpha = (1f - glyphAlpha).coerceIn(0f, 1f))
            }
        }
        return Brush.horizontalGradient(colors = oneSpace(colors), startX = 0f, endX = edge)
            .also { byKey[key] = it }
    }
}

/**
 * Small LRU of blurred alpha masks made from the laid-out glyphs themselves.
 *
 * [TextLayoutResult.getPathForRange] is a selection enclosure, not a glyph
 * outline. Blurring it produces the rounded word-sized rectangle this halo is
 * specifically meant to avoid. Render the selected glyphs into an alpha mask
 * once per word/radius instead; every animation frame then draws one tiny
 * cached bitmap with only its colour and lifecycle alpha changing.
 */
/** Bloom and veil blur, as multiples of the halo's. */
internal const val GLOW_BLOOM_RADIUS = 0.28f
internal const val GLOW_VEIL_RADIUS = 4.5f

/**
 * Noise baked into the veil's mask, in mask levels. The veil lifts the page by
 * only a handful of 8-bit steps across forty dp, and on a dark OLED each step
 * is a visible contour; at the veil's strength four mask levels are about one
 * step of the screen's, which is what it takes to dissolve them.
 */
private const val GLOW_VEIL_GRAIN = 4f

/**
 * Adds triangular noise of up to ±[levels] to every lit pixel of an 8-bit alpha
 * mask. Unlit pixels stay unlit, so the mask's reach does not grow, and the
 * noise is the same on every call so a cached mask never shimmers.
 */
internal fun ditherAlphaMask(pixels: ByteArray, levels: Float) {
    if (levels <= 0f) return
    var state = 0x2545F491
    for (i in pixels.indices) {
        val v = pixels[i].toInt() and 0xFF
        if (v == 0) continue
        state = state xor (state shl 13); state = state xor (state ushr 17); state = state xor (state shl 5)
        val a = (state and 0xFFFF) / 65535f
        val b = ((state ushr 16) and 0xFFFF) / 65535f
        // Never more noise than there is light: nothing to clamp at dark, so
        // the grain cannot lift the mask's faint tail.
        pixels[i] = (v + (a - b) * minOf(levels, v.toFloat())).roundToInt().coerceIn(0, 255).toByte()
    }
}

/**
 * How far past the word's own ink a glow layer may reach before
 * [confineAlphaMask] has taken it to nothing.
 *
 * Each layer blurs with radius `haloRadiusPx * layerScale`, and a blur has run
 * out by about twice its radius (past three sigma). The reach is that extent, so
 * the smoothstep taper lands where the blur is already faint and the light fades
 * under the neighbouring words and lines instead of stopping on a box around the
 * word: a fixed few-dp reach cut the wide veil square (docs/GLIMMER.md forbids a
 * box edge). It is never tighter than [haloRadiusPx], what the tight bloom
 * layer was always allowed.
 *
 * The confinement itself stays: it is what ends the veil's ~45 dp tail instead
 * of leaving it to the bitmap's rectangular edge (#842).
 */
internal fun glowReachPx(haloRadiusPx: Float, layerScale: Float): Float =
    maxOf(haloRadiusPx, haloRadiusPx * layerScale * 2f)

/**
 * Fades a glow mask to nothing within [reach] of the word's own ink box
 * ([left]..[right] x [top]..[bottom], mask pixels); see [glowReachPx] for how
 * far that is per layer. Smoothstep, so the glow ends softly and never on a box
 * edge (docs/GLIMMER.md).
 */
internal fun confineAlphaMask(
    pixels: ByteArray,
    rowBytes: Int,
    width: Int,
    height: Int,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    reach: Float,
) {
    if (reach <= 0f) return
    for (y in 0 until height) {
        val dy = maxOf(top - y, y - bottom, 0).toFloat()
        for (x in 0 until width) {
            val i = y * rowBytes + x
            val v = pixels[i].toInt() and 0xFF
            if (v == 0) continue
            val dx = maxOf(left - x, x - right, 0).toFloat()
            val t = (kotlin.math.sqrt(dx * dx + dy * dy) / reach).coerceIn(0f, 1f)
            val keep = 1f - t * t * (3f - 2f * t)
            pixels[i] = (v * keep).roundToInt().toByte()
        }
    }
}

private fun Bitmap.confined(box: android.graphics.Rect, reach: Float): Bitmap = runCatching {
    val out = if (isMutable) this else copy(Bitmap.Config.ALPHA_8, true)
    val bytes = ByteArray(out.rowBytes * out.height)
    val buffer = java.nio.ByteBuffer.wrap(bytes)
    out.copyPixelsToBuffer(buffer)
    confineAlphaMask(bytes, out.rowBytes, out.width, out.height, box.left, box.top, box.right, box.bottom, reach)
    buffer.rewind()
    out.copyPixelsFromBuffer(buffer)
    out
}.getOrDefault(this)

/** Bounds of the pixels the glyphs actually inked, or null if none. */
private fun Bitmap.inkExtent(): android.graphics.Rect? {
    val row = IntArray(width)
    var l = width; var t = height; var r = -1; var b = -1
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
            if ((row[x] ushr 24) == 0) continue
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            b = y
        }
    }
    return if (r < 0) null else android.graphics.Rect(l, t, r, b)
}

private fun Bitmap.grained(levels: Float): Bitmap = runCatching {
    val out = if (isMutable) this else copy(Bitmap.Config.ALPHA_8, true)
    val bytes = ByteArray(out.rowBytes * out.height)
    val buffer = java.nio.ByteBuffer.wrap(bytes)
    out.copyPixelsToBuffer(buffer)
    ditherAlphaMask(bytes, levels)
    buffer.rewind()
    out.copyPixelsFromBuffer(buffer)
    out
}.getOrDefault(this)

private class GlyphHaloCache {
    private data class Key(
        val start: Int,
        val endExclusive: Int,
        val radiusBits: Int,
        val clipped: Boolean,
        val grained: Boolean,
        val reachBits: Int,
    )

    data class Halo(
        val bitmap: Bitmap,
        val left: Float,
        val top: Float,
    )

    private var layout: TextLayoutResult? = null
    // Three glow layers a word, for the word glinting and the few still fading.
    private val byRange = object : LinkedHashMap<Key, Halo>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Halo>?): Boolean =
            size > 24
    }

    /**
     * [clipPath] is the range's selection path where words share one layout: it
     * is the only thing holding this word's light off the word beside it, and
     * the neighbour redraws over anything it laps.
     *
     * Null where the node holds a single word, as on the mushaf leaf. A QCF
     * glyph inks past its advance — a tail sweeping under the word before it, a
     * mark riding high — and the selection stops at that advance, so masking
     * the halo with it cut the tail and the mark out of the light and left a
     * straight edge down the side of the glow. `docs/GLIMMER.md` forbids
     * exactly that box edge, and it is the same reason the tint is unclipped
     * there (see [Modifier.shapedWordBloom]). Unclipped, the mask is the node's
     * own drawing widened by [overhangPx] for the ink that leaves its box.
     */
    fun haloFor(
        textLayout: TextLayoutResult,
        start: Int,
        endExclusive: Int,
        radiusPx: Float,
        clipPath: Path?,
        overhangPx: Float,
        ink: WordInkCache.WordInk? = null,
        grainLevels: Float = 0f,
        /** How far past the word's own ink the light may reach; see [glowReachPx]. */
        reachPx: Float = 0f,
    ): Halo? {
        if (radiusPx <= 0f) return null
        if (layout !== textLayout) {
            layout = textLayout
            byRange.clear()
        }
        val key = Key(
            start, endExclusive, radiusPx.toBits(), clipPath != null || ink != null, grainLevels > 0f,
            reachPx.toBits(),
        )
        byRange[key]?.let { return it }

        val bounds = if (ink != null) {
            Rect(
                ink.box.left - overhangPx,
                ink.box.top - overhangPx,
                ink.box.right + overhangPx,
                ink.box.bottom + overhangPx,
            )
        } else if (clipPath != null) {
            clipPath.getBounds()
        } else {
            Rect(
                -overhangPx,
                -overhangPx,
                textLayout.size.width + overhangPx,
                textLayout.size.height + overhangPx,
            )
        }
        if (bounds.isEmpty || bounds.width <= 0f || bounds.height <= 0f) return null
        val left = floor(bounds.left).toInt()
        val top = floor(bounds.top).toInt()
        val width = (ceil(bounds.right).toInt() - left).coerceAtLeast(1)
        val height = (ceil(bounds.bottom).toInt() - top).coerceAtLeast(1)
        val glyphs = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val glyphCanvas = Canvas(android.graphics.Canvas(glyphs))
        glyphCanvas.translate(-left.toFloat(), -top.toFloat())
        if (ink != null) {
            glyphCanvas.translate(ink.offset.x, ink.offset.y)
            ink.layout.multiParagraph.paint(glyphCanvas)
        } else {
            if (clipPath != null) glyphCanvas.clipPath(clipPath)
            textLayout.multiParagraph.paint(glyphCanvas)
        }

        val offset = IntArray(2)
        val blurred = glyphs.extractAlpha(
            android.graphics.Paint().apply {
                maskFilter = BlurMaskFilter(radiusPx, BlurMaskFilter.Blur.NORMAL)
            },
            offset,
        )
        val inked = if (reachPx > 0f) glyphs.inkExtent() else null
        glyphs.recycle()
        val confined = if (inked != null) {
            inked.offset(-offset[0], -offset[1])
            blurred.confined(inked, reachPx)
        } else {
            blurred
        }
        return Halo(
            bitmap = if (grainLevels > 0f) confined.grained(grainLevels) else confined,
            left = (left + offset[0]).toFloat(),
            top = (top + offset[1]).toFloat(),
        ).also { byRange[key] = it }
    }
}

/**
 * The area one line's directional wash must cover.
 *
 * [cover] is the line box the sweep is measured across; the glow and tint reach
 * [bleed] past it, and anything the wash does not cover keeps full alpha — ink
 * and light the sweep has not arrived at yet. Vertical room is only opened at
 * the ends of the range ([openTop]/[openBottom]): a word set over two lines
 * would otherwise have one line's mask reach into the next and erase a
 * neighbour's light that its own pass had already resolved.
 */
internal fun washMaskRect(
    cover: Rect,
    bleed: Float,
    openTop: Boolean,
    openBottom: Boolean,
): Rect = Rect(
    left = cover.left - bleed,
    top = if (openTop) cover.top - bleed else cover.top,
    right = cover.right + bleed,
    bottom = if (openBottom) cover.bottom + bleed else cover.bottom,
)

/**
 * Where an inner edge of a wrapped word's wash has to open after all.
 *
 * [washMaskRect] keeps a line's mask out of its neighbour's band so the two
 * passes never wash the same light twice. But the neighbour's mask only spans
 * the neighbour's own words: a word whose English runs from the middle of one
 * line to the start of the next has a second line a few letters wide. Under
 * the rest of the first line nothing washed the halo at all, and a word not
 * yet said lit a strip of the leading under its dark letters, cut square along
 * the line box. The English leaf, which sets one Arabic word's English across a
 * line break as a matter of course, showed it on every such word.
 *
 * The spill is this line's band reach past [cover]'s edge toward [neighbour] —
 * below it when [below], above otherwise — less the columns the neighbour's own
 * mask covers there. Zero, one or two strips; never overlapping the neighbour.
 */
internal fun washMaskSpill(
    cover: Rect,
    bleed: Float,
    neighbour: Rect,
    below: Boolean,
): List<Rect> {
    if (bleed <= 0f) return emptyList()
    val top = if (below) cover.bottom else cover.top - bleed
    val bottom = if (below) cover.bottom + bleed else cover.top
    val left = cover.left - bleed
    val right = cover.right + bleed
    val takenLeft = neighbour.left - bleed
    val takenRight = neighbour.right + bleed
    return buildList {
        if (takenLeft > left) add(Rect(left, top, minOf(right, takenLeft), bottom))
        if (takenRight < right) add(Rect(maxOf(left, takenRight), top, right, bottom))
    }.filter { it.width > 0f }
}

/** Word-local horizontal bounds per line, at the layout's full line height. */
private fun computeLineBounds(
    textLayout: TextLayoutResult,
    start: Int,
    endExclusive: Int,
    justified: Boolean,
    hyphenPx: Float,
): List<Rect> = buildList {
    val firstLine = textLayout.getLineForOffset(start)
    val lastLine = textLayout.getLineForOffset((endExclusive - 1).coerceAtLeast(start))
    for (line in firstLine..lastLine) {
        val layoutStart = textLayout.getLineStart(line)
        val layoutEnd = textLayout.getLineEnd(line, visibleEnd = true)
        val lineStart = maxOf(start, layoutStart)
        val lineEnd = minOf(endExclusive, layoutEnd)
        if (lineEnd <= lineStart) continue
        val selectionBounds = lineSelectionBounds(textLayout, line, lineStart, lineEnd)
        if (!selectionBounds.isEmpty && selectionBounds.width > 0f) {
            val shift = if (justified) {
                justifyShift(textLayout, line, layoutStart, layoutEnd, hyphenPx)
            } else {
                null
            }
            // The hyphen the breaker draws belongs to the word it broke, and
            // to whatever is inked over it — but it is not in the text, so no
            // range reaches it. The fragment that ends the line takes it on.
            val hyphen = if (endsHyphenated(textLayout, line, lineEnd)) hyphenPx else 0f
            // Selection paths can stop above a Latin descender at a wrapped
            // range edge. Keep the word-local horizontal bounds, but cover the
            // text layout's full line height so g/j/p/q/y never escape the
            // upcoming-ink mask.
            add(
                Rect(
                    left = selectionBounds.left + (shift?.at(lineStart) ?: 0f),
                    top = textLayout.getLineTop(line),
                    right = selectionBounds.right + (shift?.at(lineEnd) ?: 0f) + hyphen,
                    bottom = textLayout.getLineBottom(line),
                ),
            )
        }
    }
}

/**
 * The part of a range's selection path that is on [line], as a rectangle.
 *
 * A hyphenated line breaks inside a word, so its last offset is also the first
 * offset of the line below — and a selection path taken up to it spills onto
 * that line, where it starts at the margin. `getBounds()` unions the two, and
 * the caller reads back a box the width of the whole measure: a paper cover for
 * the verse *after* a hyphenated break lay over the verse before it as well, so
 * a fragment of prose was dimmed twice and all but vanished. (Justification did
 * not cause that — it only hyphenates more lines, so it showed up at once.)
 *
 * Keeping only what is inside the line's own band is exact for every case: with
 * no spill the intersection is the path itself, and a bidi run's extremes stay
 * wherever the path put them.
 */
private fun lineSelectionBounds(
    textLayout: TextLayoutResult,
    line: Int,
    lineStart: Int,
    lineEnd: Int,
): Rect {
    val path = textLayout.getPathForRange(lineStart, lineEnd)
    // Nothing else can spill, and every word of every Arabic ayah comes through
    // here — so the whole of the arithmetic below is skipped for all of them.
    if (!breaksMidWord(textLayout, line, lineEnd)) return path.getBounds()
    val band = Path().apply {
        addRect(
            Rect(
                left = 0f,
                top = textLayout.getLineTop(line),
                right = textLayout.size.width.toFloat(),
                bottom = textLayout.getLineBottom(line),
            ),
        )
    }
    return Path().apply { op(path, band, PathOperation.Intersect) }.getBounds()
}

/**
 * Whether [line] ends inside a word — where the line below picks it up.
 *
 * A line broken at a space ends before it: `getLineEnd(visibleEnd = true)` takes
 * the space off, so the next line starts later. A line broken inside a word ends
 * exactly where the next one begins, and [offset] is that seam.
 */
private fun breaksMidWord(textLayout: TextLayoutResult, line: Int, offset: Int): Boolean =
    line + 1 < textLayout.lineCount && textLayout.getLineStart(line + 1) == offset

/**
 * Where a justified line's ink actually sits, against where the selection path
 * says it does.
 *
 * A selection path is measured on the run's own advances:
 * `TextLayoutResult.getPathForRange` does not know that the line was stretched
 * to the measure, so on a justified paragraph it stops short of the ink by the
 * whole of that stretch. Left uncorrected the paper masks came up short at the
 * end of every line, and an unread verse showed its last word or two at full
 * ink — a page of English prose with a bright ragged edge down its right side.
 *
 * The correction is exact rather than a fudge, because the stretch is
 * distributed evenly: Android justifies inter-word, dividing the extra width
 * over the line's stretchable spaces. So a character sits right of where the
 * path puts it by one share for every space before it.
 *
 * A hyphenated line is the one place the arithmetic needs telling twice. Its
 * hyphen is drawn, not written: the breaker adds it to the run, so it stands
 * between the last letter and the margin without being in the text at all. Read
 * naively, the paper between them is all taken for stretch, every share comes
 * out a couple of pixels too wide, and the far end of the line drifts far enough
 * that a verse beginning there showed its first letter at full ink. [hyphenPx]
 * is that glyph's advance, measured in the leaf's own hand, and taking it off
 * first leaves the stretch alone. Callers that never hyphenate pass zero.
 */
private class JustifyShift(private val perSpace: Float, private val spacesBefore: (Int) -> Int) {
    fun at(offset: Int): Float = perSpace * spacesBefore(offset)
}

private fun justifyShift(
    textLayout: TextLayoutResult,
    line: Int,
    layoutStart: Int,
    layoutEnd: Int,
    hyphenPx: Float,
): JustifyShift? {
    // A paragraph's last line is set flush left and takes no stretch at all;
    // measuring one would read the whole of its ragged edge as stretch.
    if (line >= textLayout.lineCount - 1) return null
    val text = textLayout.layoutInput.text
    val spaces = countSpaces(text, layoutStart, layoutEnd)
    if (spaces <= 0) return null
    // On this line only: a hyphenated line's own end offset also belongs to the
    // line below, and a path taken to it spills there. Unclipped, the spill made
    // `natural.right` the whole measure, the stretch came out negative, and the
    // one line the correction was skipped on was the one whose last word carried
    // the hyphen. See [lineSelectionBounds].
    val natural = lineSelectionBounds(textLayout, line, layoutStart, layoutEnd)
    if (natural.isEmpty) return null
    val drawn = if (endsHyphenated(textLayout, line, layoutEnd)) hyphenPx else 0f
    val stretch = textLayout.getLineRight(line) - drawn - natural.right
    if (stretch <= 0f) return null
    return JustifyShift(stretch / spaces) { offset ->
        countSpaces(text, layoutStart, offset)
    }
}

/**
 * Whether the breaker split a word at [offset] and drew a hyphen for it.
 *
 * A word that carries its own hyphen (*Ad-Dukhan*) breaks mid-word too and needs
 * no second one, so a text hyphen already there is not counted twice.
 */
private fun endsHyphenated(textLayout: TextLayoutResult, line: Int, offset: Int): Boolean {
    if (!breaksMidWord(textLayout, line, offset)) return false
    val text = textLayout.layoutInput.text
    return offset in 1..text.length && text[offset - 1] != '-'
}

private fun countSpaces(text: CharSequence, start: Int, endExclusive: Int): Int {
    var spaces = 0
    for (index in start until endExclusive.coerceAtMost(text.length)) {
        if (text[index] == ' ') spaces++
    }
    return spaces
}

private const val InkProfileStops = 9
/** Extra room around this word's measured box so Hafs marks/overhangs aren't
 * clipped by the offscreen [letterFadeIn] / [shapedWordBloom] mask. Local to
 * the word's draw scope — does not paint onto neighbours. */
internal val FadeLayerBleed = 14.dp

/**
 * Room a word's [letterFadeIn] layer needs when a glimmer's halo is drawn
 * inside it: the reach [ShapedWordBloom.ColorReveal] gives its own glow layer.
 * At [FadeLayerBleed] the veil was cut off square around the word, a box of
 * light round a lit or drying word on the dark leaf (docs/GLIMMER.md forbids
 * that edge).
 */
internal fun glowLayerBleed(glowRadius: Float): Dp =
    maxOf(FadeLayerBleed, (glowRadius * 2f * GLOW_VEIL_RADIUS).dp)

/**
 * How far past the text these washes' light falls. A layer holding them needs
 * that much room, or a word beside the margin has its glow cut off in a line.
 */
internal fun List<ShapedWordBloom>.glowReach(): Dp {
    var reach = 0.dp
    for (bloom in this) {
        if (bloom !is ShapedWordBloom.ColorReveal || bloom.layerAlpha <= 0f || bloom.glowRadius <= 0f) continue
        reach = maxOf(reach, glowLayerBleed(bloom.glowRadius),
            if (bloom.light != null) LightInk.COARSE_PAD_DP.dp else 0.dp)
    }
    return reach
}

/** Visible but still ink-like halo around Nightfall's active glimmer. */
/** Horizontal pad beyond [TextLayoutResult.getPathForRange] when painting
 * paper covers. Vertical expansion is forbidden because it masks glyphs on
 * adjacent lines. */
/** How far a word's paper mask reaches past its box, for glyph overhang. */
internal val PaperCoverPad = 4.dp

/** Expands a word mask for horizontal glyph overhang without crossing its line. */
/**
 * Widens a cover where its range meets the start or end of its line. A glyph
 * can ink past its advance (EB Garamond's "f" hooks out to the right), and
 * at a line's end nothing else will cover that overhang: an unread "of" left
 * its hook at full strength beside the dimmed word. Nothing on the same line
 * lies beyond those edges, so the reach cannot paper over a neighbour.
 */
internal fun lineEndReach(
    textLayout: TextLayoutResult,
    cover: Rect,
    start: Int,
    endExclusive: Int,
    reach: Float,
): Rect {
    if (reach <= 0f) return cover
    val line = textLayout.getLineForVerticalPosition(cover.center.y)
    val opensLine = start <= textLayout.getLineStart(line)
    val closesLine = endExclusive >= textLayout.getLineEnd(line, visibleEnd = true)
    if (!opensLine && !closesLine) return cover
    val rtl = textLayout.getParagraphDirection(start) == ResolvedTextDirection.Rtl
    val (leftOpen, rightOpen) = if (rtl) closesLine to opensLine else opensLine to closesLine
    return Rect(
        left = if (leftOpen) cover.left - reach else cover.left,
        top = cover.top,
        right = if (rightOpen) cover.right + reach else cover.right,
        bottom = cover.bottom,
    )
}

internal fun linePaperCoverBounds(lineBounds: Rect, horizontalPad: Float): Rect =
    Rect(
        left = lineBounds.left - horizontalPad,
        top = lineBounds.top,
        right = lineBounds.right + horizontalPad,
        bottom = lineBounds.bottom,
    )

// The ink wash feathers over 1.6× the word's own width, so the reveal reads as a
// whole-word breath with a gentle directional lead rather than a hard moving
// edge. The wash head therefore travels the word plus that feather (see below).
internal const val InkWashFeather = INK_WASH_FEATHER

/**
 * smootherstep (6t⁵−15t⁴+10t³): zero first *and* second derivative at both ends,
 * so ink blooms in with a soft toe and settles with a soft shoulder — no seam
 * where the wash meets the resting or the fully inked letters. The easing shape
 * behind the per-letter [letterFadeIn] gradient wash.
 */
internal fun inkSmootherstep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * c * (c * (c * 6f - 15f) + 10f)
}

private const val InkWashSpan = 1f + InkWashFeather

/**
 * The ink-wash alpha for a glyph at reading-direction fraction [pos] (0 at the
 * first-revealed letter, 1 at the last) while the word's wash is at [progress].
 *
 * Same bloom [letterFadeIn] paints as a moving gradient mask, sampled per
 * character. Kept for tests and for any caller that needs the curve as a
 * scalar rather than a draw-phase brush.
 */
fun inkWashAlpha(pos: Float, progress: Float, restingAlpha: Float): Float {
    val t = (InkWashSpan * progress - pos) / InkWashFeather
    return restingAlpha + (1f - restingAlpha) * inkSmootherstep(t)
}

/**
 * Softly dissolves the content at its top and bottom edges, so scrolling
 * feels like ink fading off a single sheet of paper.
 *
 * Pair with scroll `contentPadding` (or leading/trailing spacers) of at
 * least [top] / [bottom] so the first and last ink sit clear of the dissolve
 * at rest; only as the user scrolls does content pass under the soft edge.
 *
 * [topInset] / [bottomInset] paint opaque paper bands outside the soft
 * gradients — used to lift a fade above chrome that sits on the same sheet
 * (status bar on the reader, floating playback on the cover).
 *
 * Implementation note: because every sheet sits on a solid paper color, the
 * fade is drawn as a cheap gradient overlay of that color on top of the
 * content. This costs one rect per edge in the draw phase — no offscreen
 * compositing layer, no alpha mask — which keeps scrolling at the display's
 * native refresh rate even on modest GPUs.
 */
fun Modifier.verticalFadingEdges(
    color: Color,
    top: Dp = 28.dp,
    bottom: Dp = 56.dp,
    topInset: Dp = 0.dp,
    /** Opaque paper band under the bottom fade — lifts the soft edge above a
     *  bottom chrome strip (e.g. the cover sheet's floating playback bar). */
    bottomInset: Dp = 0.dp,
): Modifier = drawWithCache {
    // Scrolling redraws the content under the edges every frame; the bands
    // and their gradients depend only on size, color and insets, so they are
    // built once per size here rather than allocated per scroll frame.
    val topInsetPx = topInset.toPx()
    val topPx = top.toPx()
    val bottomInsetPx = bottomInset.toPx()
    val bottomPx = bottom.toPx()
    val fadeBottom = size.height - bottomInsetPx
    val topBrush = if (topPx > 0f) {
        Brush.verticalGradient(
            colors = oneSpace(listOf(color, color.copy(alpha = 0f))),
            startY = topInsetPx,
            endY = topInsetPx + topPx,
        )
    } else {
        null
    }
    val bottomBrush = if (bottomPx > 0f) {
        Brush.verticalGradient(
            colors = oneSpace(listOf(color.copy(alpha = 0f), color)),
            startY = fadeBottom - bottomPx,
            endY = fadeBottom,
        )
    } else {
        null
    }
    onDrawWithContent {
        drawContent()
        if (topInsetPx > 0f) {
            drawRect(color = color, topLeft = Offset.Zero, size = Size(size.width, topInsetPx))
        }
        if (topBrush != null) {
            drawRect(
                brush = topBrush,
                topLeft = Offset(0f, topInsetPx),
                size = Size(size.width, topPx),
            )
        }
        if (bottomInsetPx > 0f) {
            drawRect(
                color = color,
                topLeft = Offset(0f, size.height - bottomInsetPx),
                size = Size(size.width, bottomInsetPx),
            )
        }
        if (bottomBrush != null) {
            drawRect(
                brush = bottomBrush,
                topLeft = Offset(0f, fadeBottom - bottomPx),
                size = Size(size.width, bottomPx),
            )
        }
    }
}

/**
 * Paper dissolving off the bottom of a sticky band. Size the receiver to the
 * feather height; scrolling content passing under it feathers instead of
 * hitting a hard edge. Cheap gradient overlay — no offscreen layer.
 */
fun Modifier.paperBottomFeather(color: Color): Modifier = drawBehind {
    drawRect(
        brush = Brush.verticalGradient(
            colors = oneSpace(listOf(color, color.copy(alpha = 0f))),
        ),
    )
}

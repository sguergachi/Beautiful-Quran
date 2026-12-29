package com.beautifulquran.ui.reader

import android.provider.Settings
import com.beautifulquran.ui.theme.oneSpace
import com.beautifulquran.ui.theme.fitOneLine
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.beautifulquran.data.AyahSelectorSide
import com.beautifulquran.data.BrushCircleStyle
import com.beautifulquran.data.PageNumberScript
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.VerseNumberScript
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.EnglishTypography
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.ui.reader.focus.FocusEngine
import com.beautifulquran.ui.theme.cachedAlpha
import com.beautifulquran.ui.theme.lightink.LightInk
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import com.beautifulquran.ui.theme.lightink.lightInkColor
import com.beautifulquran.ui.theme.lightink.lightInkRepeat
import com.beautifulquran.ui.theme.paperink.PaperInk
import com.beautifulquran.ui.theme.cachedWhileStill
import com.beautifulquran.ui.theme.layerPaint
import com.beautifulquran.ui.theme.quietSuppliedBrackets
import com.beautifulquran.ui.theme.forCaps
import com.beautifulquran.ui.theme.liningFigures
import com.beautifulquran.ui.theme.BookTextMotion
import com.beautifulquran.ui.theme.ArabicTitleStyle
import com.beautifulquran.ui.theme.drawPulseTrace
import com.beautifulquran.ui.theme.ArabicWordStyle
import com.beautifulquran.ui.theme.GeneratedChapterRosette
import com.beautifulquran.ui.theme.HafsFontFamily
import com.beautifulquran.ui.theme.LocalScrollArabicType
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.ShapedWordBloom
import com.beautifulquran.ui.theme.ScribeFontFamily
import com.beautifulquran.ui.theme.SerifFontFamily
import com.beautifulquran.ui.theme.TranslationFontFamily
import com.beautifulquran.ui.theme.generatedFieldWeave
import com.beautifulquran.ui.theme.gilded
import com.beautifulquran.ui.theme.glyphLayerAlpha
import com.beautifulquran.ui.theme.brushCircleParams
import com.beautifulquran.ui.theme.inkBrushCircleMark
import com.beautifulquran.ui.theme.inkBrushCircleTarget
import com.beautifulquran.ui.theme.inkSpotHighlight
import com.beautifulquran.ui.theme.rememberInkBrushCircle
import com.beautifulquran.ui.theme.letterFadeIn
import com.beautifulquran.ui.theme.ornament.chapterOrnamentSeed
import com.beautifulquran.ui.theme.ornament.generateChapterOrnament
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.shapedWordBloom
import com.beautifulquran.ui.theme.inkSmootherstep
import com.beautifulquran.ui.theme.verticalFadingEdges
import com.beautifulquran.ui.theme.typeScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.coversFirst

internal fun Int.toArabicIndic(): String =
    toString().map { '٠' + (it - '0') }.joinToString("")

/**
 * Ornate ayah brackets. U+FD3E/U+FD3F are Bidi_Mirrored.
 *
 * Arabic stays `﴿N﴾` in the RTL ayah line (cups face the digits).
 * English is isolated LTR so Western digits cannot reorder; because those
 * glyphs mirror in LTR we emit the opposite code points `﴾N﴿`, which paint
 * as `﴿N﴾` — like (1), not )1(. The last inversion used Arabic's `﴿N﴾` in
 * LTR and the preview showed the reversed cups.
 *
 * Characters are glued with WORD JOINER (U+2060) so Compose never line-breaks
 * mid-mark.
 */
/**
 * Mushaf end-of-ayah: U+06DD plus Arabic-Indic digits. Digital Khatt and
 * Uthmani faces draw this as the circled page number, not ﴿N﴾.
 */
internal fun formatMushafAyahMark(number: Int): String {
    val digits = number.toArabicIndic()
    return buildString {
        append('\u06DD')
        digits.forEach { ch ->
            append('\u2060')
            append(ch)
        }
    }
}

internal fun formatAyahNumberMark(
    number: Int,
    useArabicIndicDigits: Boolean,
    /**
     * Which way the *line* runs, which is not the same question as which
     * digits it carries. An Arabic-Indic mark set in an English paragraph —
     * the English mushaf leaf with Arabic verse numbers — still needs the
     * LTR-isolated form, or bidi mirroring turns its cups outward.
     */
    ltr: Boolean = !useArabicIndicDigits,
): String {
    val digits = if (useArabicIndicDigits) number.toArabicIndic() else number.toString()
    val raw = if (ltr) "\u2066﴾$digits﴿\u2069" else "﴿$digits﴾"
    return raw.toCharArray().joinToString("\u2060")
}

/** Appends a mark with Hafs cups and, for Western digits, explicitly book-face ones. */
internal fun AnnotatedString.Builder.appendAyahNumberMark(
    number: Int,
    useArabicIndicDigits: Boolean,
    style: SpanStyle,
    bookFontFamily: FontFamily,
    ltr: Boolean = !useArabicIndicDigits,
) {
    val start = length
    withStyle(style.copy(fontFamily = HafsFontFamily)) {
        append(formatAyahNumberMark(number, useArabicIndicDigits, ltr = ltr))
    }
    if (!useArabicIndicDigits) {
        // Lining: old-style 3 4 5 7 9 hang below the cups' centre.
        val digitStyle = style.copy(fontFamily = bookFontFamily, fontFeatureSettings = liningFigures(null))
        // The isolate and the cup each take a character and a word joiner, so
        // the LTR form opens its digits two units further in than the plain one.
        val digitsAt = if (ltr) 4 else 2
        number.toString().indices.forEach { index ->
            val digitStart = start + digitsAt + index * 2
            addStyle(digitStyle, digitStart, digitStart + 1)
        }
    }
}

/**
 * How far the word's Arabic is inked, for the lines beneath it. A short word's
 * opening is blooming over the previous word's tail (wasl bloom, short-word
 * lead) before its own wash starts, and that wash then starts where the bloom
 * reached. Riding [sweepProgress] alone made the gloss start at that edge —
 * a jump, and a fade over only what remained. Taking the bloom into account
 * lets the English fade over the Arabic's whole fade.
 */
internal fun secondaryInkProgress(sweepProgress: Float, bloomProgress: Float): Float =
    maxOf(sweepProgress, bloomProgress).coerceIn(0f, 1f)

/**
 * The gloss's opacity at [progress], spent evenly in *perceived* ink: the eye
 * reads a fade by ratio, so 27% → 35% looks as big a step as 77% → 100%.
 * A straight blend put most of the visible change in the first moments, while
 * the line was still faint; interpolating the logarithm keeps the opening soft.
 */
internal fun glossFadeAlpha(progress: Float, resting: Float, full: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    if (resting <= 0f || full <= 0f) return resting + (full - resting) * p
    return resting * Math.pow((full / resting).toDouble(), p.toDouble()).toFloat()
}

private fun wordFadeAlpha(progress: Float): Float =
    glossFadeAlpha(progress, InkEngine.State.Upcoming.inkAlpha(), InkEngine.State.Active.inkAlpha())

internal data class RenderedLineText(
    val text: AnnotatedString,
    val wordRanges: List<IntRange>,
    /** Inclusive range of the trailing ﴿N﴾ mark in [text], if present. */
    val markRange: IntRange,
)

/**
 * Ayah-number opacity shared by every reading mode: recessed verses sit at
 * upcoming ink; when the verse is in focus the mark fades up to full.
 */
@Composable
internal fun rememberAyahMarkAlpha(focused: Boolean, leaving: Boolean = false): State<Float> =
    animateFloatAsState(
        targetValue = if (focused) 1f else InkEngine.State.Upcoming.inkAlpha(),
        animationSpec = tween(
            InkEngine.fadeMs(InkEngine.tuning.ayahMarkFadeMs, leaving),
            easing = FastOutSlowInEasing,
        ),
        label = "ayahMarkAlpha",
    )

/**
 * Union of boxes that actually paint. WORD JOINER / LRI / PDI are zero-width
 * and Compose often reports them at the origin — including them made the
 * ﴿N﴾ hit box miss the visible cups (English lyric) or swallow the line.
 */
/** Disc around the painted `﴿N﴾` — finger-sized, not the rest of the line. */
internal const val MarkTapMinRadiusDp = 40f

internal fun visibleGlyphBounds(boxes: List<Rect>): Rect? =
    boxes.filter { it.width > 0.5f && it.height > 0.5f }
        .reduceOrNull { acc, rect -> acc.expandToInclude(rect) }

/**
 * Logical hit for an inline range. Taps just past the last glyph resolve to
 * [textLength], which is exclusive of the range's inclusive last index.
 */
internal fun tapHitsRange(offset: Int, range: IntRange, textLength: Int): Boolean {
    if (range.isEmpty()) return false
    if (offset in range) return true
    return offset == textLength && range.last == textLength - 1
}

/** A wrapped range's bounding rectangle must not steal another range's glyph. */
internal fun inlineRangeIndexAt(
    offset: Int,
    ranges: List<IntRange>,
    textLength: Int,
    geometricHit: () -> Int,
): Int = ranges.indexOfFirst { tapHitsRange(offset, it, textLength) }
    .takeIf { it >= 0 } ?: geometricHit()

/** True when [tap] falls inside the glyph bounds of [range], inflated by [hitSlopPx]. */
internal fun TextLayoutResult.rangeContains(
    tap: Offset,
    range: IntRange,
    hitSlopPx: Float,
): Boolean {
    if (range.isEmpty()) return false
    val textLength = layoutInput.text.length
    if (tapHitsRange(getOffsetForPosition(tap), range, textLength)) return true
    val boxes = range.map { offset -> getBoundingBox(offset) }
    return visibleGlyphBounds(boxes)?.inflate(hitSlopPx)?.contains(tap) == true
}

/**
 * Gather entry is a disc around the painted `﴿N﴾`, not the rest of the line.
 * [getOffsetForPosition] maps empty width on the last line onto the mark, so
 * it must not decide this hit.
 */
internal fun markRadiusHits(tap: Offset, bounds: Rect, minRadiusPx: Float): Boolean {
    val radius = maxOf(bounds.maxDimension / 2f, minRadiusPx)
    val dx = tap.x - bounds.center.x
    val dy = tap.y - bounds.center.y
    return dx * dx + dy * dy <= radius * radius
}

/** Union of the painted glyph boxes in [range] — zero-width format chars and spaces excluded. */
internal fun TextLayoutResult.markGlyphBounds(range: IntRange): Rect? {
    if (range.isEmpty()) return null
    val text = layoutInput.text
    val boxes = ArrayList<Rect>(range.count())
    for (i in range) {
        if (i !in text.indices) continue
        val ch = text[i]
        if (ch.isWhitespace()) continue
        if (Character.getType(ch) == Character.FORMAT.toInt()) continue
        val box = getBoundingBox(i)
        if (box.width > 0.5f && box.height > 0.5f) boxes += box
    }
    return boxes.reduceOrNull { acc, rect -> acc.expandToInclude(rect) }
}

internal fun TextLayoutResult.markContains(
    tap: Offset,
    range: IntRange,
    minRadiusPx: Float,
): Boolean {
    val bounds = markGlyphBounds(range) ?: return false
    return markRadiusHits(tap, bounds, minRadiusPx)
}

/**
 * Makes the `﴿N﴾` inside a shaped verse line holdable ([MarkHoldShamsa.kt]):
 * a press on the mark's finger-sized disc is reported to the reader's
 * [MarkHoldHost], which paints the shamsa over the whole list. Null [onHold]
 * — while gathering, or where the verse has no share — or no host leaves the
 * mark inert. Nothing here draws or recomposes while a finger holds.
 */
@Composable
private fun Modifier.markHoldShamsa(
    onHold: (() -> Unit)?,
    layout: () -> TextLayoutResult?,
    markRange: IntRange,
    rtl: Boolean,
): Modifier {
    val host = LocalMarkHoldHost.current
    if (onHold == null || host == null) return this
    // The same finger-sized disc the tap itself resolves against.
    val hitRadiusPx = with(LocalDensity.current) { MarkTapMinRadiusDp.dp.toPx() }
    return markHoldWatcher(host) { touch, here ->
        val text = layout() ?: return@markHoldWatcher null
        if (!text.markContains(touch, markRange, hitRadiusPx)) return@markHoldWatcher null
        val bounds = text.markGlyphBounds(markRange) ?: return@markHoldWatcher null
        // The cups close the verse, so their last glyph names the line.
        val baseline = text.getLineBaseline(text.getLineForOffset(markRange.last))
        MarkHoldTarget(
            bounds = here.rectToRoot(bounds),
            baseline = here.localToRoot(Offset(0f, baseline)).y,
            finger = here.localToRoot(touch),
            rtl = rtl,
            onHold = onHold,
        )
    }.markHoldAccessibility(onHold)
}

internal fun TextLayoutResult.wordIndexAt(
    tap: Offset,
    ranges: List<IntRange>,
    hitSlopPx: Float,
): Int = inlineRangeIndexAt(getOffsetForPosition(tap), ranges, layoutInput.text.length) {
    ranges.indexOfFirst { rangeContains(tap, it, hitSlopPx) }
}

private fun Rect.expandToInclude(other: Rect): Rect =
    Rect(
        left = minOf(left, other.left),
        top = minOf(top, other.top),
        right = maxOf(right, other.right),
        bottom = maxOf(bottom, other.bottom),
    )

/**
 * Returns the ink alpha as [State] so callers can defer the read to the draw
 * phase (inside a draw modifier): the fade animates every frame without
 * recomposing or re-laying-out a single word.
 *
 * Upcoming (including recessed non-active ayahs during playback) uses a short
 * tween so leaving a verse soft-dims; handoff onto a verse that was already
 * Upcoming does not flash full ink.
 */
@Composable
private fun animatedInkAlpha(
    state: InkEngine.State,
    tappedPrefix: Boolean = false,
    /** Its verse has been recited and is now fading back under the next. */
    leaving: Boolean = false,
): State<Float> =
    animateFloatAsState(
        targetValue = state.inkAlpha(),
        // The active word's base ink is carried by the letter sweep, not this
        // value, so snap it straight to full: that way a word recited faster
        // than the tween (short words at speed) is already at full ink the
        // instant it flips to Recited, instead of dipping to a stale mid-fade
        // value and animating back up (a visible flicker on hand-off).
        animationSpec = if (state == InkEngine.State.Active || tappedPrefix) {
            snap<Float>()
        } else {
            tween(
                InkEngine.fadeMs(InkEngine.tuning.inkFadeMs, leaving),
                easing = FastOutSlowInEasing,
            )
        },
        label = "inkAlpha",
    )

private const val ARABIC_ONLY_HAFS_FONT_MULTIPLIER = 1.0f

// The inline ayah end-marker (﴿N﴾) is set smaller than the Quranic words it
// closes, matching the standalone [AyahNumberMark] used in the other reading
// modes (17sp against the 30sp word body). Without this the marker inherits the
// full word size and reads as oversized in the Arabic-only view. It was 20sp
// until it read as too big beside the words in Scroll.
private const val AYAH_MARK_SP = 17f
private const val AYAH_MARK_SIZE_RATIO = AYAH_MARK_SP / 30f

internal data class RepeatWash(
    val progress: State<Float>,
    val alpha: State<Float>,
    val feather: State<Float?>,
    val letterProgress: State<Float> = progress,
)

internal enum class RepeatWashAction { Hold, Reveal, Release }

internal enum class RepeatWashEntryMode { Reveal, Complete }

internal fun repeatWashAction(
    wasRepeat: Boolean,
    previousActivation: Long,
    repeat: Boolean,
    activation: Long,
): RepeatWashAction = when {
    repeat && (!wasRepeat || activation != 0L && activation != previousActivation) ->
        RepeatWashAction.Reveal
    !repeat && wasRepeat -> RepeatWashAction.Release
    else -> RepeatWashAction.Hold
}

/** Only the word currently being spoken reveals. Earlier members exposed by
 * a seek are history and must already be fully orange, not queued for replay. */
internal fun repeatWashEntryMode(active: Boolean): RepeatWashEntryMode =
    if (active) RepeatWashEntryMode.Reveal else RepeatWashEntryMode.Complete

/** Follow the live word's measured dwell. The soft fallback is only for an
 * entry that has no active-word clock (for example restored UI state). */
internal fun repeatWashDurationMs(activeSweepMs: Int?, fallbackMs: Int): Int =
    activeSweepMs?.coerceAtLeast(1) ?: fallbackMs.coerceAtLeast(1)


/**
 * One-shot search-hit locator: three full-word orange breaths. It is independent
 * of karaoke `ink.repeat`, so a real repeat chain is never cancelled or restarted.
 * [identity] restarts it when search moves directly to another word.
 */
@Composable
internal fun rememberSearchHitWash(identity: Int?): RepeatWash {
    val progress = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }
    val feather = remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(identity) {
        if (identity == null) {
            progress.snapTo(1f)
            alpha.snapTo(0f)
            return@LaunchedEffect
        }
        progress.snapTo(1f)
        alpha.snapTo(0f)
        repeat(SearchHitFlash.BREATHS) { breath ->
            alpha.animateTo(
                1f,
                tween(SearchHitFlash.INHALE_MS, easing = SearchHitFlash.EASING),
            )
            delay(SearchHitFlash.CREST_MS)
            alpha.animateTo(
                0f,
                tween(SearchHitFlash.EXHALE_MS, easing = SearchHitFlash.EASING),
            )
            if (breath < SearchHitFlash.BREATHS - 1) delay(SearchHitFlash.REST_MS)
        }
    }
    return RepeatWash(
        progress = progress.asState(),
        alpha = alpha.asState(),
        feather = feather,
    )
}

/**
 * White-gold glint of freshly laid ink ([InkEngine.glinting] — Nightfall and
 * Royal Green): full strength while the new word's letters sweep in, then a
 * slow dissolve back to plain recited ink over [InkEngine.Tuning.glintFadeMs]
 * once the voice moves on. The glint has no sweep of its own — it rides the
 * word's existing letter sweep — so this is just the dissolve alpha.
 */
@Composable
private fun rememberGlintAlpha(glinting: Boolean): State<Float> {
    val alpha = remember { Animatable(if (glinting) 1f else 0f) }
    LaunchedEffect(glinting) {
        if (glinting) {
            alpha.snapTo(1f)
        } else if (alpha.value > 0f) {
            alpha.animateTo(
                0f,
                tween(InkEngine.tuning.glintFadeMs, easing = InkEngine.releaseEasing),
            )
        }
    }
    return alpha.asState()
}

internal class GlintIdentity(repeat: Boolean) {
    private var glinting = false
    private var currentRepeat = repeat
    var repeat = repeat
        private set
    var replacedByRepeat = false
        private set

    fun update(glinting: Boolean, repeat: Boolean): Boolean {
        if (glinting && !this.glinting) {
            this.repeat = repeat
            replacedByRepeat = false
        } else if (glinting && repeat && !currentRepeat && !this.repeat) {
            replacedByRepeat = true
        }
        this.glinting = glinting
        currentRepeat = repeat
        return this.repeat
    }
}

/** Holds a glimmer's original colour through its formation and dry-down. */
@Composable
private fun rememberGlintIdentity(glinting: Boolean, repeat: Boolean): GlintIdentity =
    remember { GlintIdentity(repeat) }.also { it.update(glinting, repeat) }

internal fun glintCarryAlpha(replacedByRepeat: Boolean, repeatProgress: Float): Float =
    if (replacedByRepeat) 1f - inkSmootherstep(repeatProgress) else 1f

private fun Modifier.repeatInkLayer(
    wash: RepeatWash,
    rtl: Boolean,
    progress: () -> Float = { wash.progress.value },
    feather: () -> Float? = { wash.feather.value },
): Modifier =
    glyphLayerAlpha { wash.alpha.value }
        .letterFadeIn(
            progress = progress,
            rtl = rtl,
            restingAlpha = 0f,
            liveFeather = { feather() ?: InkEngine.tuning.washFeather },
        )

private fun Modifier.searchHitInkLayer(wash: RepeatWash): Modifier =
    glyphLayerAlpha { wash.alpha.value }

/**
 * Progress + optional feather locked for one word's letter sweep. [feather]
 * is non-null only while a tajweed-paced activation (or its residual) is
 * running, so handoff does not widen/narrow the edge mid-wash. [pacing] lets
 * the glint layer know this word carries a hold worth resonating with.
 *
 * [plainProgress] is the same clock with neither the tajweed letter map nor
 * the wasl carry-in applied: linear across the word's karaoke hold. Both are
 * true statements about the word, but only the first is a statement about its
 * *letters* — so a renderer that is not drawing Arabic letters must read the
 * plain one. See [InkMotion.plainSweepProgress].
 */
internal class LetterSweep(
    val progress: State<Float>,
    val feather: State<Float?>,
    val pacing: State<TajweedPacing.Curve?>,
    /** Defaults to [progress]: with no pacing curve and no wasl prefix, the
     * two are the same number. */
    val plainProgress: State<Float> = progress,
    /** Letter position for liquid ink, whose own field supplies its feather. */
    val letterProgress: State<Float> = progress,
    /** The word's own sweep from zero — [progress] without a carried-in
     * reveal start (wasl / short-word lead). The glimmer rides this so it
     * blooms in with the word's clock rather than snapping over carried ink. */
    val ownProgress: State<Float> = progress,
    /** What the gloss under the word rides: its own gentle [InkEngine.glossFade]
     * over the voiced time (lead included), lasting at least
     * [InkEngine.Tuning.glossFadeMinMs] — never the Arabic's steep wash curve. */
    val glossProgress: State<Float> = progress,
)

internal enum class SweepEntryAction { Arm, Keep, Clear }

internal fun sweepEntryAction(
    wasActive: Boolean,
    previousActivation: Long,
    active: Boolean,
    activation: Long,
    hasSweep: Boolean,
): SweepEntryAction = when {
    !active || !hasSweep -> SweepEntryAction.Clear
    !wasActive || activation != previousActivation -> SweepEntryAction.Arm
    else -> SweepEntryAction.Keep
}

/**
 * Policy for the entry mask (tests / docs). Runtime uses MutableState
 * `applied`: SideEffect sets false on every [SweepEntryAction.Arm]; 
 * LaunchedEffect sets true after `snapTo(0)` so the draw-phase wash runs
 * without a parent recompose (`activeWord` only publishes once per word).
 *
 * A composition-only Boolean captured in `derivedStateOf` stayed true for the
 * whole Active span and killed every word after the first. A
 * `remember(active, activation)` flag that only initialized once stayed false
 * on re-Arm and flashed full ink.
 *
 * - [SweepEntryAction.Arm]: always mask to 0 this frame
 * - [SweepEntryAction.Keep] while not yet [applied]: effect has not reset yet
 * - otherwise: live progress
 */
internal fun displayedSweepProgress(
    entryAction: SweepEntryAction,
    applied: Boolean,
    progress: Float,
): Float = when {
    entryAction == SweepEntryAction.Arm -> 0f
    entryAction == SweepEntryAction.Keep && !applied -> 0f
    else -> progress
}

/** @deprecated Use the entryAction overload — kept for intermediate call sites. */
internal fun displayedSweepProgress(entryPending: Boolean, progress: Float): Float =
    if (entryPending) 0f else progress

internal fun continuedSweepProgress(progress: Float, start: Float): Float {
    val clampedStart = start.coerceIn(0f, 1f)
    return clampedStart + progress.coerceIn(0f, 1f) * (1f - clampedStart)
}

/**
 * Where a residual wash should resume when Active ends before its entry
 * effect applied.
 *
 * The idle [Animatable] sits at 1f. An unapplied arm that never ran would
 * otherwise expose that full-ink stale value — so we only rewind to 0 when
 * progress is still at that idle ceiling. A wash that already advanced must
 * never snap back to unread: that is the prior-word ink flash on handoff.
 */
internal fun residualSweepAnchor(applied: Boolean, currentProgress: Float): Float {
    if (applied) return currentProgress
    return if (currentProgress >= 1f - 1e-4f) 0f else currentProgress
}

/** English prose starts a word only after its predecessor's residual wash ends. */
internal fun canStartSequentialSweep(predecessorProgress: Float?): Boolean =
    predecessorProgress == null || predecessorProgress >= 1f

/**
 * Reveal start to feed [continuedSweepProgress] for one word this frame.
 * While Active the caller's wasl handoff edge wins; on Recited residual the
 * latched edge is kept so handoff cannot drop the prefix back to unread.
 */
internal fun effectiveRevealStart(
    active: Boolean,
    finishResidual: Boolean,
    revealStart: Float,
    latchedRevealStart: Float,
): Float = when {
    active -> revealStart.coerceIn(0f, 1f)
    finishResidual -> latchedRevealStart.coerceIn(0f, 1f)
    else -> 0f
}

/**
 * Soft head travel (word-widths) for a completed wasl bloom: one opening
 * glyph plus a modest lead so the letter is clearly entering ink. Used only
 * to place the main-wash progress handoff — the drawn edge is the main
 * feather, not this lead.
 */
internal fun waslHeadTravel(prefixFraction: Float): Float =
    prefixFraction + (prefixFraction + 0.25f).coerceAtMost(0.55f)

/**
 * Main-wash progress already laid down during the prior word's wasl tail.
 * Wasl is the first segment of the ordinary ink wash (same feather, full-word
 * geometry): window time 0→1 maps onto progress 0→this value, so the soft
 * edge breathes at the main wash rate instead of racing a one-glyph wipe.
 */
internal fun waslContinuationStart(prefixFraction: Float, mainFeather: Float): Float =
    (waslHeadTravel(prefixFraction) / (1f + mainFeather)).coerceIn(0f, 1f)

/** Window progress (0→1 over the freed tail) → main-wash progress. */
internal fun waslWashProgress(windowProgress: Float, endProgress: Float): Float =
    windowProgress.coerceIn(0f, 1f) * endProgress.coerceIn(0f, 1f)

/**
 * Wasl bloom on the next word during this word's connected tail.
 * [windowProgress] is 0→1 over the freed tail; [endProgress] is the
 * main-wash progress that maps onto (see [waslWashProgress]). [feather] is
 * the ordinary ink edge so the handoff is a faded continuation, not a wipe.
 */
internal data class WaslPrefix(
    val windowProgress: State<Float>,
    val endProgress: Float,
    val feather: Float,
    /** Liquid ink has its own feather: carry only the opening letter's slot. */
    val letterEndProgress: Float = 0f,
    /**
     * A short-word lead's share of the word's whole gloss fade
     * ([InkEngine.ShortWordLead.share]), or 0 for a wasl bloom. The gloss
     * under a led word runs one [InkEngine.glossFade] across lead and word,
     * so it neither waits for the Arabic's surge nor restarts at handoff.
     */
    val glossShare: Float = 0f,
    /** Where the opening letter's own ink ends when the voice holds it here ([InkEngine.heldLetterProgress]), or 0. */
    val heldEndProgress: Float = 0f,
) {
    /** The held letter's own ink, laid with [InkEngine.HELD_LETTER_FEATHER] over the bloom. */
    fun heldProgress(): Float = waslWashProgress(windowProgress.value, heldEndProgress)

    fun displayProgress(): Float = waslWashProgress(windowProgress.value, endProgress)
    fun letterProgress(): Float = waslWashProgress(windowProgress.value, letterEndProgress)

    /** The gloss during the lead: its own fade up to [glossShare] of it; a wasl bloom's display edge otherwise. */
    fun glossProgress(): Float =
        if (glossShare > 0f) InkEngine.glossFade(windowProgress.value.coerceIn(0f, 1f) * glossShare)
        else displayProgress()

    /**
     * Where the word's own gloss fade picks up once it is active: the lead's
     * share, or, after a wasl bloom, the point on [InkEngine.glossFade] that
     * the bloom's edge already reached — so the gloss keeps moving through the
     * handoff instead of standing at the edge until its own fade catches up.
     */
    fun glossEntry(): Float =
        if (glossShare > 0f) glossShare else InkEngine.glossFadeInverse(displayProgress())
}

internal class ActiveWordEntry(
    var index: Int,
    var activation: Long,
    var outgoingHandoff: Float = 0f,
    /** [InkEngine.ShortWordLead.reach] the next word was led to, or 0. */
    var outgoingLeadReach: Float = 0f,
    /** [InkEngine.ShortWordLead.share] of that lead, or 0: where the next word's gloss fade stands at handoff. */
    var outgoingLeadShare: Float = 0f,
    /** [ActiveWord.playbackActivation]: the media generation, which a seek bumps. */
    var generation: Long = 0L,
    /** Whether the reciter stopped before the next word, as this word drew it (WaslByVoice). */
    var outgoingStopped: Boolean = false,
)

/**
 * Whether the active word took over from the previous one by playing on, so
 * a carry-in (wasl, short-word lead) continues instead of starting clean.
 * Normally both words share [ActiveWord.activation], and a seek bumps it.
 * A word tap pins only the tapped word's activation (WordTapInk.resolve), so
 * the word after it differs while the media generation is the same: that is
 * still a natural handoff. Without this, Hani 3:8 played from رَبَّنَا re-started
 * the led-in لَا from nothing at handoff — on, off, back on.
 */
internal fun carriedFromPrevious(previous: ActiveWordEntry, activeIndex: Int, activation: Long, word: ActiveWord?): Boolean =
    previous.index == activeIndex - 1 && (
        previous.activation == activation ||
            (word?.tapStartPosition != null && previous.generation == word.playbackActivation)
        )

internal data class WaslProgress(
    val value: State<Float>,
    val atHandoff: Float,
)

/**
 * A short next word's lead-in over the borrowed tail of this word
 * ([InkEngine.ShortWordLead]), as a [WaslPrefix] window: 0→1 so that
 * `value × lead.reach` is the short word's own eased sweep at that moment.
 * Read on the voiced window of the active word, like the wasl carry-in.
 */
@Composable
internal fun rememberShortWordLead(
    lead: InkEngine.ShortWordLead?,
    sweepMs: Int?,
    activation: Long,
    activeWord: ActiveWord?,
    playbackSpeed: Float,
    verse: Ayah?,
): State<Float> {
    val timeline = LocalHighlightTimeline.current
    val window = remember(activation, activeWord?.startMs, activeWord?.playbackActivation, activeWord?.reciterId, lead) {
        if (lead == null) null else mediaWashWindow(verse, activeWord, sweepMs, playbackSpeed)
    }
    return remember(window, lead) {
        derivedStateOf {
            val l = lead ?: return@derivedStateOf 0f
            val w = window ?: return@derivedStateOf 0f
            val total = sweepMs?.coerceAtLeast(1) ?: return@derivedStateOf 0f
            val p = timeline.frame()?.takeIf { w.matches(it) }?.let { w.progress(it) } ?: 0f
            val tail = l.borrowMs.toFloat() / total
            val u = ((p - (1f - tail)) / tail.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
            if (l.reach <= 0f) 0f else l.at(u) / l.reach
        }
    }
}

/** Blooms the next opening letter over the connected tail of this word. */
@Composable
internal fun rememberWaslProgress(
    connection: TajweedPacing.Connection?,
    sweepMs: Int?,
    identity: Int?,
    activation: Long,
    activeWord: ActiveWord? = null,
    playbackSpeed: Float = 1f,
    verse: Ayah? = null,
    /** The verse [connection] leads into, when it crosses a verse end: once that verse's file
     * plays, the bloom stands where it got to until its first word takes over. */
    intoVerse: Int? = null,
    /** [activeWord] stands for the held sound the letter is already said in ([ActiveWord.meetingMs]):
     * it blooms from the first, at one pace, and whole if there is time for it. */
    meeting: Boolean = false,
): WaslProgress {
    val timeline = LocalHighlightTimeline.current
    val entryWindow = remember(identity, activation, activeWord?.startMs, activeWord?.fromTap, activeWord?.playbackActivation, activeWord?.reciterId) {
        mediaWashWindow(verse, activeWord, sweepMs, playbackSpeed)
    }
    val provisional = activeWord?.fromTap == true
    val entryConnection = remember(identity, activation, activeWord?.startMs, activeWord?.fromTap, activeWord?.playbackActivation, activeWord?.reciterId) { connection }
    val entryMs = remember(identity, activation, activeWord?.startMs, activeWord?.fromTap, activeWord?.playbackActivation, activeWord?.reciterId) { sweepMs }
    // Capture at Active entry so a mid-word retune cannot jump the edge; the
    // next wasl handoff picks up new lab values.
    val waslPrefixMs = InkEngine.tuning.waslPrefixMs
    val waslHandoff = InkEngine.tuning.waslHandoff
    val entryPrefixStart = remember(identity, activation, activeWord?.startMs, activeWord?.fromTap, activeWord?.playbackActivation, activeWord?.reciterId) {
        if (meeting) 0f else entryMs?.let {
            TajweedPacing.waslPrefixStart(it, waslPrefixMs.toFloat())
        } ?: 1f
    }
    val entryCompletion = remember(identity, activation, activeWord?.startMs, activeWord?.fromTap, activeWord?.playbackActivation, activeWord?.reciterId) {
        if (meeting) (entryMs ?: 0) / InkEngine.MEETING_BLOOM_MS.toFloat() else entryMs?.let {
            TajweedPacing.waslPrefixCompletion(
                sweepMs = it,
                minPrefixMs = waslPrefixMs.toFloat(),
                maxCompletion = waslHandoff,
            )
        } ?: 0f
    }
    val progress = remember(identity, activation, entryWindow, provisional, intoVerse) {
        derivedStateOf {
            entryConnection?.at(
                if (provisional || entryWindow == null) 0f else timeline.frame()?.let {
                    when {
                        entryWindow.matches(it) -> entryWindow.progress(it)
                        intoVerse != null && it.item.surah == entryWindow.surah && it.item.ayah == intoVerse -> 1f
                        else -> 0f
                    }
                } ?: 0f,
                entryPrefixStart, entryCompletion,
            ) ?: 0f
        }
    }
    return remember(progress, entryConnection, entryPrefixStart, entryCompletion) {
        WaslProgress(
            value = progress,
            atHandoff = entryConnection?.at(1f, entryPrefixStart, entryCompletion) ?: 0f,
        )
    }
}

/** Comfortable reading band the active word is kept inside while follow mode
 * scrolls the sheet (see [wordUnitBehavior] / [shapedActiveWordInView]).
 * Shared with [ReaderScreen] so the focus engine's bottom guard matches. */
internal val ActiveWordBottomMargin = 132.dp
private val GlintLayerBleed = 40.dp

/** Measures a target as (top, bottom) in LazyColumn viewport pixels. */
private typealias ViewportBoundsMeasure = () -> Pair<Float, Float>?

/** Keeps the correction in the active word's effect so it cancels with it. */
private typealias OnKeepWordInView = suspend (measure: ViewportBoundsMeasure) -> Unit

/** Routes a live note-field measure through the serialized focus controller. */
private typealias OnKeepAnnotationInView = suspend (
    keyboardOverlapPx: Float,
    keyboardPaddingPx: Float,
    measure: ViewportBoundsMeasure,
) -> Unit

/**
 * Word-level lyric follow for a single shaped paragraph (Hafs / English).
 * On each active-word change, asks [onKeepWordInView] to measure the word's
 * list-viewport bounds and scroll it into the reading band via the focus
 * controller — more reliable than BringIntoView inside a tall LazyColumn item.
 * Per-word units use [wordUnitBehavior] instead.
 */
@Composable
private fun Modifier.shapedActiveWordInView(
    keepInView: Boolean,
    activeIndex: Int,
    renderedText: AnnotatedString,
    wordRanges: List<IntRange>,
    layoutResult: TextLayoutResult?,
    listCoordinates: () -> LayoutCoordinates?,
    onKeepWordInView: OnKeepWordInView?,
): Modifier {
    var textCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(
        keepInView,
        activeIndex,
        renderedText,
        layoutResult,
        wordRanges,
        textCoordinates,
        onKeepWordInView,
    ) {
        if (!keepInView || activeIndex < 0 || onKeepWordInView == null) return@LaunchedEffect
        // Snapshot the index/layout the effect was launched for; measure is
        // re-invoked inside the focus lock after any competing scroll settles.
        val index = activeIndex
        val layout = layoutResult
        onKeepWordInView {
            val textLayout = layout ?: return@onKeepWordInView null
            val textCoords = textCoordinates?.takeIf { it.isAttached } ?: return@onKeepWordInView null
            val listCoords = listCoordinates()?.takeIf { it.isAttached } ?: return@onKeepWordInView null
            val range = wordRanges.getOrNull(index) ?: return@onKeepWordInView null
            if (!com.beautifulquran.ui.reader.focus.FocusEngine.matchesWordLayout(
                    range, renderedText.text, textLayout.layoutInput.text.text,
                )
            ) return@onKeepWordInView null
            val first = textLayout.getBoundingBox(range.first)
            val last = textLayout.getBoundingBox(range.last)
            val top = minOf(first.top, last.top)
            val bottom = maxOf(first.bottom, last.bottom)
            val listTop = listCoords.boundsInWindow().top
            val wordTop = textCoords.localToWindow(Offset(0f, top)).y - listTop
            val wordBottom = textCoords.localToWindow(Offset(0f, bottom)).y - listTop
            wordTop to wordBottom
        }
    }
    return this.onGloballyPositioned { textCoordinates = it }
}

/**
 * The complete motion lifecycle for one word, created once in [AyahBlock].
 *
 * Renderers only adapt these draw-phase values to either layered word text or
 * one shaped ayah; they never own animation clocks, entry masks, gates, or
 * release policy.
 */
/**
 * Whether a word has shown ink above the unread floor. A never-read word sits
 * at the floor in a verse that has an active word; a word that was read, then
 * reset, was lit and dissolves instead. The letter sweep cannot tell them
 * apart: both idle at 1.0 once not active. While the verse has an active word,
 * an Upcoming word is at the floor, so that is when lit clears — the
 * seek that empties the active word for a moment keeps what was lit.
 */
internal class WordLitMemory {
    var lit = false
        private set

    fun update(state: InkEngine.State, verseHasActiveWord: Boolean) {
        when {
            state != InkEngine.State.Upcoming -> lit = true
            verseHasActiveWord -> lit = false
        }
    }
}

/**
 * A read word becoming unread without the paper ink (Nightfall, Royal Green,
 * or Paper with the paper ink off). Paper dissolves that word through its own
 * departure clock; without it the word's cover had no clock but the verse's.
 * On back, the stream wait dims the verse a frame after the word turns
 * unread: the word snapped to the floor, jumped back to full ink as the
 * verse's soft handoff began from zero, then faded — a flash on the inked
 * words. The release decides in composition, so the flip frame stays full.
 */
internal class InkCoverRelease(private var wasRead: Boolean) {
    private var releasing = false

    fun releasing(upcoming: Boolean): Boolean = upcoming && (wasRead || releasing)

    fun commit(upcoming: Boolean, read: Boolean) {
        releasing = releasing(upcoming)
        wasRead = read
    }
}

/** Remaining full-ink share of a releasing word (1 → 0 over [InkEngine.INK_DEPARTURE_MS]); null when not releasing. */
@Composable
internal fun rememberInkCoverRelease(enabled: Boolean, state: InkEngine.State): State<Float>? {
    if (!enabled) return null
    val upcoming = state == InkEngine.State.Upcoming
    val read = state == InkEngine.State.Active || state == InkEngine.State.Recited
    val history = remember { InkCoverRelease(read) }
    val releasing = history.releasing(upcoming)
    SideEffect { history.commit(upcoming, read) }
    val remaining = rememberInkDepartureRemaining(upcoming, label = "inkCoverRelease")
    return remaining.takeIf { releasing }
}

/**
 * The ink-departure clock both covers ride: 1 while a word is read, easing to
 * 0 over [InkEngine.INK_DEPARTURE_MS] once it becomes upcoming again (a seek
 * or repeat sends it back), and snapping straight to 1 when it is read anew.
 */
@Composable
internal fun rememberInkDepartureRemaining(upcoming: Boolean, label: String): State<Float> =
    animateFloatAsState(
        targetValue = if (upcoming) 0f else 1f,
        animationSpec = if (upcoming) {
            tween(InkEngine.INK_DEPARTURE_MS, easing = FastOutSlowInEasing)
        } else {
            snap()
        },
        label = label,
    )

internal class InkMotion(
    val ink: InkEngine.Word,
    /** Visual wash ÷ voiced dwell for the active word ([InkEngine.tempoSweepMs], [InkEngine.shortWordLead]); 1 otherwise. */
    private val voicedStretch: Float = 1f,
    private val lyricInk: State<Float>,
    private val sweep: LetterSweep,
    val repeatWash: RepeatWash,
    private val glintAlpha: State<Float>,
    val glintIsRepeat: Boolean,
    private val glintReplacedByRepeat: Boolean,
    val waslPrefix: WaslPrefix?,
    /** The voice as this word's light: its tarjīʿ and its climb through a held letter. */
    private val voice: VoiceLight = VoiceLight.Still,
    /** Ink Lab, while it marks the words: this one's recorded pulse, and the green to draw it in. */
    val tarjiTrace: InkEngine.TarjiTrace? = null,
    val tarjiTraceColor: Color = Color.Unspecified,
    /** Paper's wet ink: 1 while the voice lays this word, drying over
     * [InkEngine.Tuning.glintFadeMs] — the glimmer's clock, on Paper. */
    private val paperWet: State<Float>? = null,
    /** The first coat keeps drying independently when a repeat wets the word again. */
    private val paperFirstWet: State<Float>? = null,
    /** The word before this one in reading order, for the paper ink's lead fade. */
    private val previous: InkMotion? = null,
    /** English-only waits for its own word clock before depositing any ink. */
    private val anticipateNextWord: Boolean = true,
    /** Last visible deposit dissolving after this word becomes unread again. */
    val paperDeparture: PaperInkDeparture? = null,
    /** Never shown above the unread floor since the verse last had an active word (see [WordLitMemory]). */
    val unlit: Boolean = false,
    /** Without the paper ink: a read word's cover easing back to the floor once it is unread ([rememberInkCoverRelease]). */
    val coverRelease: State<Float>? = null,
    /** Draw-phase rewind wash before a far repeat ([rememberRepeatRewind], [RepeatRewind.shade]). */
    private val rewindShade: () -> Float = { RepeatRewind.UNTOUCHED },
    /** The rewind's edge is still travelling ([RepeatRewind.running]). */
    private val rewindRunning: () -> Boolean = { false },
    /** The voice is back at this word but the edge is not, and it wears an earlier repeat's orange. */
    private val rewindKeepsOrange: () -> Boolean = { false },
) {
    val isActive: Boolean get() = ink.state == InkEngine.State.Active

    /** Paper ink wetness this frame (0 dry). */
    val paperWetness: Float get() = paperWet?.value ?: 0f
    val paperUnderWetness: Float get() = paperFirstWet?.value ?: 0f

    /** A connected opening is already being deposited during its donor's tail. */
    val paperPrefixWetness: Float
        get() = if (waslPrefix?.letterProgress()?.let { it > 0f } == true) {
            previous?.paperWetness ?: 0f
        } else 0f

    /**
     * How far this word is from starting, in word durations (−1..0), while the
     * word before it is being recited: the paper ink fades its first letter in
     * as the previous word finishes. −1 when nothing is approaching.
     */
    val paperAhead: Float
        get() {
            if (!anticipateNextWord) return -1f
            val before = previous ?: return -1f
            if (isActive || ink.state != InkEngine.State.Upcoming || !before.isActive) return -1f
            // On voice time: a short word's stretched wash still has ink to lay
            // when the voice moves on, but the next word starts on schedule.
            return (before.plainSweepProgress * before.voicedStretch - 1f).coerceIn(-1f, 0f)
        }
    val repeat: Boolean get() = ink.repeat

    /** Already continued through wasl revealStart inside [rememberLetterSweep]. */
    val sweepProgress: Float get() = sweep.progress.value

    /** Liquid ink supplies its own feather and reads the unextended letter positions. */
    val paperSweepProgress: Float get() = sweep.letterProgress.value
    val paperRepeatProgress: Float get() = repeatWash.letterProgress.value

    /**
     * The same wash clock, linear across the word's karaoke hold: no tajweed
     * letter map, no wasl carry-in.
     *
     * [sweepProgress] answers "where inside this Arabic word is the voice",
     * and the two Arabic-letter corrections are what make that answer right.
     * A renderer with no Arabic letters under its wash — the English leaf,
     * which crosses a sentence of prose — is asking a different question:
     * "how much of this word's time has gone". Feeding it the letter map
     * parks the English wash wherever the reciter is sustaining a madd, and
     * then races it to catch up, which reads as ink out of time with the
     * voice. The scrolling reader's English mode already drops both
     * corrections at the source (`rememberInkMotions(pacing = null)`); the
     * mushaf cannot, because the same pack draws the Arabic leaf. English
     * follows the reciter's *tempo* instead (`TajweedPacing.Curve.tempo`),
     * which slows on a held letter without parking.
     */
    val plainSweepProgress: Float get() = sweep.plainProgress.value
    val sweepFeather: Float?
        get() = sweep.feather.value
    val lyricAlpha: Float get() = lyricInk.value
    val washFeather: Float
        get() = sweepFeather ?: InkEngine.tuning.washFeather
    val repeatProgress: Float get() = repeatWash.progress.value
    val repeatAlpha: Float
        get() = if (paperDeparture != null && ink.state == InkEngine.State.Upcoming) 0f else repeatWash.alpha.value
    val repeatFeather: Float? get() = repeatWash.feather.value
    val glintProgress: Float
        get() = if (glintIsRepeat) repeatInkProgress else minOf(firstPassLight, rewindShade())
    val glintFeather: Float?
        get() = if (glintIsRepeat) repeatInkFeather
            else if (rewindShade() < firstPassLight) InkEngine.tuning.rewindFeather else sweepFeather

    /**
     * How far the first pass has lit this word. The plain glimmer starts on the
     * word's own clock, or it would snap over letters the join had already
     * inked. Light ink has lit those letters with the join ([joinLight]), so
     * it goes on from the edge the join reached.
     */
    private val firstPassLight: Float
        get() = if (InkEngine.tuning.activeLightInk != null) sweep.progress.value else sweep.ownProgress.value

    /** How far the letters under this word's light are already read; a rewound word is dark again. */
    val underLight: Float get() = if (repeat) 1f - rewoundUnderCoat else 0f

    /**
     * Its wash rearms at the jump, but the coat the edge has yet to undo is the
     * last repeat's: without this the word turned black for that stretch.
     */
    val rewindHoldsOrange: Boolean get() = repeat && rewindKeepsOrange()
    private val coatBeneathRewind: Float get() = if (rewindHoldsOrange) 1f else repeatProgress

    /** The orange as drawn: a rewind passing over the word takes it back along with the ink. */
    val repeatInkProgress: Float
        get() = if (rewindOverInk) minOf(coatBeneathRewind, rewindShade()) else repeatProgress
    val repeatInkFeather: Float?
        get() = if (rewindOverInk && rewindShade() < coatBeneathRewind) InkEngine.tuning.rewindFeather else repeatFeather

    /**
     * Wet-ink layer strength. The tarjīʿ light never thins the layer — it
     * moves the layer's colour and its halo — so the wash edge and the
     * repeat carry are all that gate it.
     */
    val glintLayerAlpha: Float
        get() = glintAlpha.value * glintCarryAlpha(
            replacedByRepeat = glintReplacedByRepeat,
            repeatProgress = repeatProgress,
        )

    /** Brightness of the word's light this frame ([VoiceLight.level]); a dry word reads no voice. */
    private val glintLevel: Float get() = if (showGlintLayer) voice.level else 1f

    /** Live lit colour, read by both paint adapters inside their draw scopes. */
    fun glintColor(base: Color, repeat: Boolean = glintIsRepeat): Color {
        val t = InkEngine.tuning
        val light = if (repeat) lightInkRepeat(base, t.activeLightInk) else lightInkColor(base, t.activeLightInk)
        return com.beautifulquran.ui.theme.lightink.lightInkHotter(
            com.beautifulquran.ui.theme.glintLightColor(light, glintLevel, restLight(repeat)),
            if (showGlintLayer) voice.heat else 0f, repeat)
    }

    /**
     * The letters' light at rest. White keeps headroom for the voice; a repeat's
     * terracotta burns full, for dimmed it was darkest just as it was said, and
     * its glow does the rising.
     */
    private fun restLight(repeat: Boolean): Float =
        if (repeat && InkEngine.tuning.activeLightInk != null) 1f else InkEngine.tuning.glintRestLight

    /** The veil's colour: the same light, warmed toward its edge (a whiter light less, terracotta not at all). */
    fun glintVeilColor(base: Color, repeat: Boolean = glintIsRepeat): Color {
        val t = InkEngine.tuning
        val warmth = t.activeLightInk?.let { if (repeat) 0f else it.warmth } ?: 1f
        return com.beautifulquran.ui.theme.glintVeilColor(glintColor(base, repeat), t.glintVeilWarmth * warmth)
    }

    /** Tint alpha: the wet strength. The light changes its brightness, not its cover. */
    fun glintTintColorAlpha(base: Float): Float = InkEngine.glintRestAlpha(base)

    /** A glow layer's alpha: where the eye reads brightness, so it swings
     * further than the glyphs do. */
    fun glintGlowColorAlpha(base: Float): Float =
        com.beautifulquran.ui.theme.glintGlowAlpha(
            InkEngine.glintRestAlpha(base), glintLevel, InkEngine.tuning.tarjiGlowGain,
            restLight(glintIsRepeat),
            // Light ink saturates as light does, in its shader; a layer's alpha just stops.
            most = if (InkEngine.tuning.activeLightInk != null) Float.MAX_VALUE else 1f)

    /** Whether the orange repeat overlay still has any ink to show. */
    val showRepeatLayer: Boolean get() = repeatAlpha > 0f

    /** Whether the white-gold glint overlay still has any sheen to show. */
    val showGlintLayer: Boolean get() = glintAlpha.value > 0f

    /**
     * Its ink is at rest (no wash, paper ink, orange or glimmer of its own)
     * yet drawn through offscreen fades: unread, or recessed with its verse.
     * A fully inked word at rest uses no offscreen fade and is left out.
     */
    val restsFaded: Boolean
        get() = isQuiet && fadedAtRest

    /** Unread, or recessed below full ink; only meaningful for a [isQuiet] word. */
    internal val fadedAtRest: Boolean
        get() = sweepProgress <= 0f || lyricInk.value < 1f

    /** No wash, paper ink, orange or glimmer of its own: frame to frame, it
     * changes only when its verse's recess fades. */
    val isQuiet: Boolean
        get() = !isActive && (sweepProgress <= 0f || sweepProgress >= 1f) &&
            !showRepeatLayer && !showGlintLayer &&
            // Last: it works out the paper deposit, which the rest need not.
            !paperInkLive

    /** Draw-phase alpha for secondary lines (gloss, transliteration): they
     * fade with the word's sweep but never letter-reveal. Residual short-hold
     * wash after handoff keeps riding the same progress. */
    fun secondaryAlpha(): Float = secondaryInkAlpha()

    /**
     * The rewind lies over all this word shows, any orange included: its edge
     * is still travelling, or the word waits for the voice. Otherwise the word
     * is being re-said and its fresh coat goes over the unread word.
     */
    val rewindOverInk: Boolean get() = !repeat || rewindRunning()

    /**
     * How much of this word, from its start, shows read ink under the rewind
     * (1 when untouched): its old coat until the rewind undoes it, then the
     * repeat's fresh orange coat as it is laid. The rest is unread.
     */
    val rewindInk: Float
        get() {
            val shade = rewindShade()
            return if (rewindOverInk) shade else maxOf(shade, newCoat)
        }

    /** The rewind's edge, or once the fresh coat is being laid, the orange wash's own. */
    val rewindFeather: Float
        get() = if (rewindOverInk) InkEngine.tuning.rewindFeather else repeatFeather ?: washFeather

    /**
     * How much of the old coat beneath this repeat's orange the rewind has
     * undone (1: unread under the fresh coat). The paper ink draws it itself.
     * 0 while the edge travels: that is a cover with a soft edge, and one
     * number for the whole word would dim it evenly.
     */
    val rewoundUnderCoat: Float
        get() = if (rewindOverInk) 0f else 1f - rewindShade()

    /** The orange coat this repeat is laying on the word (0 before it arrives). */
    private val newCoat: Float
        get() = if (repeat && repeatAlpha > 0f) repeatProgress else 0f

    private fun secondaryInkAlpha(): Float {
        if (repeat) return lyricInk.value
        // An upcoming word has no wash of its own (its sweep reads settled), so
        // during a lead or wasl bloom over the previous word's tail only the
        // carry-in moves its gloss.
        val prefix = waslPrefix
        if (ink.state == InkEngine.State.Upcoming && prefix != null && prefix.windowProgress.value > 0f) {
            return wordFadeAlpha(prefix.glossProgress())
        }
        val progress = secondaryInkProgress(sweep.glossProgress.value, waslPrefix?.glossProgress() ?: 0f)
        if (isActive || progress < 1f) return wordFadeAlpha(progress)
        return lyricInk.value
    }
}

/** This word's opening letter, inked while the voice held it at the end of the word before
 * ([WaslPrefix.heldProgress]); null without one. It stands until the word's own wash has passed over it. */
internal fun InkMotion.heldLetterBloom(range: IntRange, ink: Color): ShapedWordBloom.ColorReveal? =
    waslPrefix?.heldProgress()?.takeIf { it > 0f }?.let {
        ShapedWordBloom.ColorReveal(range = range, progress = it, color = ink, feather = InkEngine.HELD_LETTER_FEATHER)
    }

/** Layered-word adapter for the ordinary ink reveal. */
private fun Modifier.layeredBaseInk(motion: InkMotion, rtl: Boolean): Modifier = when {
    motion.repeat -> this
    else -> glyphLayerAlpha {
        // Wash owns ink strength mid-reveal; lyric alpha applies only once
        // settled (upcoming dim, plain, recited).
        if (motion.paperDeparture?.active == true || motion.isActive || motion.sweepProgress < 1f) 1f else motion.lyricAlpha
    }.letterFadeIn(
        progress = { if (motion.paperDeparture?.active == true) motion.paperDepartureProgress else motion.sweepProgress },
        rtl = rtl,
        restingAlpha = InkEngine.State.Upcoming.inkAlpha(),
        feather = motion.washFeather,
        revealedAlpha = { if (motion.paperDeparture?.active == true) motion.paperDepartureAlpha else 1f },
    )
}

/** The Ink Lab's pulse graph under a word (see [ShapedWordBloom.PulseTrace]). */
private fun Modifier.tarjiPulseTrace(trace: InkEngine.TarjiTrace, rtl: Boolean, color: Color): Modifier =
    drawBehind {
        drawPulseTrace(0f, size.width, size.height, trace.line, trace.played, rtl, color)
    }

/** Draw-phase alpha gate for a glyph layer, padded by [GlintLayerBleed] so the
 * halo's blur is not clipped at the layer edge. A saveLayer, not a
 * `graphicsLayer` with outsets: a layer colour filter forces a compositing
 * RenderNode, rendered at its own resolution and resampled under the reader's
 * sliding and scaling sheets, softening the glint (see [glyphLayerAlpha]). */
private fun Modifier.bleedAlphaLayer(alpha: () -> Float, color: () -> Color): Modifier = drawWithContent {
    val a = alpha()
    if (a <= 0f) return@drawWithContent
    val bleed = GlintLayerBleed.toPx()
    drawIntoCanvas { canvas ->
        canvas.saveLayer(
            Rect(-bleed, -bleed, size.width + bleed, size.height + bleed),
            layerPaint(alpha = a, colorFilter = ColorFilter.tint(color())),
        )
    }
    drawContent()
    drawIntoCanvas { canvas -> canvas.restore() }
}

/** Layered-word adapter for the glint tint riding the word's live wash. */
private fun Modifier.layeredGlintInk(motion: InkMotion, rtl: Boolean, color: Color, tintBase: Float): Modifier =
    bleedAlphaLayer(
        alpha = { motion.glintLayerAlpha * motion.glintTintColorAlpha(tintBase) },
        color = { motion.glintColor(color) },
    ).letterFadeIn(
        progress = { motion.glintProgress },
        rtl = rtl,
        restingAlpha = 0f,
        liveFeather = { motion.glintFeather ?: InkEngine.tuning.washFeather },
    )

/** Layered-word adapter for one layer of the glyph glow. */
private fun Modifier.layeredGlintHalo(
    motion: InkMotion,
    rtl: Boolean,
    color: Color,
    strength: () -> Float = { InkEngine.tuning.glintGlowAlpha },
    veil: Boolean = false,
): Modifier =
    // Same directional wash as the tint: the halo forms *during* the bloom on
    // the revealed letters, not as a whole-word fade that only peels fully at
    // progress 1 (that made mid-wash glimmer invisible). Tarjīʿ still gates
    // strength via [glintLayerAlpha].
    bleedAlphaLayer(
        alpha = { motion.glintLayerAlpha * motion.glintGlowColorAlpha(strength()).coerceAtMost(1f) },
        color = { if (veil) motion.glintVeilColor(color) else motion.glintColor(color) },
    ).letterFadeIn(
        progress = { motion.glintProgress },
        rtl = rtl,
        restingAlpha = 0f,
        liveFeather = { motion.glintFeather ?: InkEngine.tuning.washFeather },
    )

/** This frame of a tile's optical light, on the travel [letterFadeIn] gives the plain glimmer. */
private fun InkMotion.lightFrame(
    light: LightInkTuning, color: Color, tintBase: Float, rtl: Boolean, width: Float,
): LightInk.Frame {
    val t = InkEngine.tuning
    return lightFrame(
        light, glintColor(color), glintVeilColor(color), glintTintColorAlpha(tintBase), glintLayerAlpha,
        glintGlowColorAlpha(t.glintBloomAlpha), glintGlowColorAlpha(t.glintGlowAlpha),
        glintGlowColorAlpha(t.glintVeilAlpha), rtl, width, glintProgress, glintFeather, underLight,
        flame = glintIsRepeat,
    )
}

private fun lightFrame(
    light: LightInkTuning, color: Color, veilColor: Color, tint: Float, layer: Float,
    bloom: Float, halo: Float, veil: Float,
    rtl: Boolean, width: Float, progress: Float, feather: Float?, under: Float, flame: Boolean,
): LightInk.Frame {
    val t = InkEngine.tuning
    val edge = width * (feather ?: t.washFeather)
    val p = progress.coerceIn(0f, 1f)
    return LightInk.Frame(
        tuning = light, color = color, veilColor = veilColor,
        tint = tint, layer = layer, glowRadiusDp = t.glintGlowRadius,
        bloomAlpha = bloom, haloAlpha = halo, veilAlpha = veil,
        bloomRadius = InkEngine.GLINT_BLOOM_RADIUS, veilRadius = InkEngine.GLINT_VEIL_RADIUS,
        rtl = rtl, leading = if (rtl) width else 0f, edge = edge,
        head = p * (width + edge), progress = p, under = under, flame = flame,
    )
}

/** The repeat's held orange as light: an ember, glowing at [LightInkTuning.ember] of a lit word. */
private fun InkMotion.emberFrame(light: LightInkTuning, orange: Color, rtl: Boolean, width: Float): LightInk.Frame {
    val t = InkEngine.tuning
    fun glow(base: Float) = InkEngine.glintRestAlpha(base) * light.ember
    return lightFrame(
        light, lightInkRepeat(orange, light), glintVeilColor(orange, repeat = true), t.repeatInkAlpha, repeatAlpha,
        glow(t.glintBloomAlpha), glow(t.glintGlowAlpha), glow(t.glintVeilAlpha),
        rtl, width, repeatInkProgress, repeatInkFeather, underLight, flame = true,
    )
}

/**
 * The opening of a word the voice is already joining to, lit as the word
 * itself will be: the reciter does not stop between the two, so neither does
 * the light. The word's own glimmer goes on from the same edge.
 */
private fun InkMotion.joinFrame(light: LightInkTuning, gold: Color, rtl: Boolean, width: Float): LightInk.Frame? {
    val prefix = waslPrefix ?: return null
    val opening = prefix.displayProgress()
    if (opening <= 0f) return null
    val t = InkEngine.tuning
    return lightFrame(
        light, glintColor(gold, repeat = false), glintVeilColor(gold, repeat = false), glintTintColorAlpha(t.glintTintAlpha), 1f,
        glintGlowColorAlpha(t.glintBloomAlpha), glintGlowColorAlpha(t.glintGlowAlpha),
        glintGlowColorAlpha(t.glintVeilAlpha), rtl, width, opening, prefix.feather, 0f, flame = false,
    )
}

@Composable
internal fun rememberInkMotions(
    words: List<Word>,
    inks: List<InkEngine.Word>,
    activeSweepMs: Int?,
    activeRepeatDwellMs: Int?,
    pacing: TajweedPacing.Curve? = null,
    /** The letters the reciter holds in the active word, for its light; null in English, which has none. */
    said: SaidWord? = null,
    /**
     * The active word's voiced sweep, before [InkEngine.tempoSweepMs] stretched
     * [activeSweepMs] for a short word. Clocks that must meet the voice (Paper's
     * next-word lead-in) read progress against this, not the stretched wash.
     */
    activeVoicedSweepMs: Int? = activeSweepMs,
    /**
     * English Scroll's verse clock ([EnglishScrollPerformance]): every word's
     * first-pass progress comes from it. [activeWord] must be the one the same
     * performance returned, or the clock's progress is gated by the wrong word.
     */
    englishClock: EnglishScrollClock? = null,
    activeRevealStart: Float = 0f,
    waslPrefixes: List<WaslPrefix?>,
    activation: Long = 0L,
    activeWordStartMs: Long = Long.MIN_VALUE,
    activeWord: ActiveWord? = null,
    playbackSpeed: Float = 1f,
    /** The verse these words belong to, for the Ink Lab's pulse lines; null draws none. */
    verse: Ayah? = null,
    /** English prose waits for each predecessor's residual before blooming. */
    sequentialSweeps: Boolean,
    /** The rewind wash before a repeat, in every view ([rememberAyahRewind]). */
    rewind: RepeatRewindInk,
    /** Layered gloss fades word ink with [animatedInkAlpha]; shaped modes dim
     * opaque glyphs with paper covers, so they never run that clock. */
    animateLyricInk: Boolean,
    /** True while a voice is actually laying this ink. False dries the wet-ink
     * glint where the highlight has stopped moving — see [InkEngine.glinting]. */
    wetInk: Boolean = true,
    /** The verse was just recited and is fading back: its ink leaves at [InkEngine.INK_DEPARTURE_MS]. */
    leavingVerse: Boolean = false,
): List<InkMotion> {
    require(words.size == inks.size && inks.size == waslPrefixes.size) {
        "words, inks, and wasl prefixes must align"
    }
    val glintInk = LocalQuranAccents.current.glintInk
    val traceInk = LocalQuranAccents.current.greenInk
    // A word the voice is about to rewind from finishes its wash as the voice
    // stops, so the rewind starts from its far end with nothing still washing in.
    val heldMs = rewind.heldWashMs(verse, activeWord)?.let { held ->
        // No floor: RepeatRewind leaves a cut-short word its time before the edge sets off.
        (held / playbackSpeed).toInt().coerceAtLeast(1)
    }
    fun untilRewind(ms: Int?): Int? = if (heldMs == null) ms else minOf(ms ?: heldMs, heldMs)
    val sweepMs = untilRewind(activeSweepMs)
    val repeatDwellMs = untilRewind(activeRepeatDwellMs)
    // The letters keep their time in a window the rewind cuts short.
    fun TajweedPacing.Curve.untilRewind(cut: Int?, whole: Int?): TajweedPacing.Curve =
        if (cut == null || whole == null || whole <= 0 || cut >= whole) this else cutTo(cut.toFloat() / whole)
    val openingHold = rewind.openingHold(verse, activeWord)
    val motions = ArrayList<InkMotion>(inks.size)
    var predecessor: State<Float>? = null
    inks.forEachIndexed { index, ink ->
        val isActive = ink.state == InkEngine.State.Active
        val tappedPrefix = InkEngine.inTappedPrefix(words[index].position, activeWord)
        val wordActivation = if (isActive) activation else 0L
        // Freeze tajweed for this activation so an Ink Lab toggle mid-word
        // cannot remap the wash (or swap feather) and look like a reset.
        val entryPacing = remember(isActive, wordActivation, activeWordStartMs, activeWord?.fromTap, activeWord?.playbackActivation, activeWord?.reciterId) {
            pacing.takeIf { isActive }
        }
        val sweepPacing = remember(entryPacing, sweepMs, activeSweepMs) {
            entryPacing?.untilRewind(sweepMs, activeSweepMs)
        }
        val repeatPacing = remember(entryPacing, repeatDwellMs, activeRepeatDwellMs) {
            entryPacing?.untilRewind(repeatDwellMs, activeRepeatDwellMs)
        }
        val glinting = glintInk != null && InkEngine.glinting(ink.state, wetInk)
        val glintIdentity = rememberGlintIdentity(glinting, ink.repeat)
        val tarjiTrace = if (InkEngine.tarjiMarkCandidates) verse?.let { InkEngine.tarjiTrace(it.surahId, it.number, words[index].position) } else null
        if (tarjiTrace != null && isActive) FollowPulseTrace(tarjiTrace)
        val litMemory = remember { WordLitMemory() }
        SideEffect { litMemory.update(ink.state, activeWord != null) }
        val sweep = rememberMediaLetterSweep(
            active = isActive && activeWord?.isRepeat != true,
            retain = InkEngine.retainWordSweep(words[index].position, ink.state, activeWord),
            activation = wordActivation,
            // Only the active word opens a window (transition ignores it otherwise):
            // building one reads the verse's pause pin, which no other word needs.
            window = if (isActive) mediaWashWindow(
                verse, activeWord, sweepMs, playbackSpeed, paced = entryPacing != null,
                // No word before it covers a verse's first word's slow, unseen start.
                holdUntilMs = activeWord?.startMs?.takeIf {
                    index == 0 && englishClock == null && activeRevealStart <= 0f
                },
            ) else null,
            provisional = activeWord?.fromTap == true,
            pacing = sweepPacing,
            revealStart = activeRevealStart.takeIf { isActive } ?: 0f,
            letterRevealStart = if (isActive) waslPrefixes[index]?.letterProgress() ?: 0f else 0f,
            // The verse clock is already one ordered motion; waiting on a floored
            // predecessor would hold a short next word back and then snap it.
            predecessor = predecessor.takeIf { sequentialSweeps && englishClock == null },
            verseClock = remember(englishClock, index) {
                englishClock?.let { clock -> { inkMs: Long -> clock.progress(index, inkMs) } }
            },
            glossStart = if (isActive && englishClock == null) waslPrefixes[index]?.glossEntry() ?: 0f else 0f,
            // Not the verse's last word: the next verse's first frame ends its window,
            // and a gloss still settling past the voice would snap to full there.
            glossMinMs = if (isActive && englishClock == null && index != words.lastIndex) {
                (InkEngine.glossMinWordMs(activeSweepMs, waslPrefixes[index]?.glossShare ?: 0f) * playbackSpeed).toLong()
            } else 0L,
        )
        motions += InkMotion(
            ink = ink,
            voicedStretch = if (isActive && sweepMs != null && activeVoicedSweepMs != null &&
                activeVoicedSweepMs > 0) {
                // > 1 for a short word's trailing stretch, < 1 for a word lending
            // its tail to a short next word (InkEngine.shortWordLead).
            (sweepMs.toFloat() / activeVoicedSweepMs).coerceAtLeast(0.05f)
            } else 1f,
            lyricInk = if (animateLyricInk) {
                animatedInkAlpha(ink.state, tappedPrefix, leavingVerse)
            } else {
                rememberUpdatedState(ink.state.inkAlpha())
            },
            sweep = sweep,
            repeatWash = rememberMediaRepeatWash(
                repeat = ink.repeat,
                active = isActive,
                activation = wordActivation,
                window = if (isActive) mediaWashWindow(verse, activeWord, repeatDwellMs, playbackSpeed, paced = entryPacing != null, holdUntilMs = openingHold) else null,
                provisional = activeWord?.fromTap == true,
                pacing = repeatPacing,
                base = sweep.progress,
            ),
            glintAlpha = rememberGlintAlpha(glinting),
            glintIsRepeat = glintIdentity.repeat,
            glintReplacedByRepeat = glintIdentity.replacedByRepeat,
            waslPrefix = waslPrefixes[index],
            voice = rememberVoiceLight(isActive, said.takeIf { isActive && glinting }),
            tarjiTrace = tarjiTrace,
            tarjiTraceColor = traceInk,
            paperWet = rememberGlintAlpha(glintInk == null && InkEngine.glinting(ink.state, wetInk)),
            paperFirstWet = rememberGlintAlpha(glintInk == null && !ink.repeat &&
                InkEngine.glinting(ink.state, wetInk)),
            previous = motions.lastOrNull(),
            anticipateNextWord = !sequentialSweeps,
            paperDeparture = rememberPaperInkDeparture(
                enabled = glintInk == null && InkEngine.tuning.paperInk && PaperInk.supported,
                state = ink.state,
            ),
            unlit = !litMemory.lit,
            coverRelease = rememberInkCoverRelease(
                enabled = !(glintInk == null && InkEngine.tuning.paperInk && PaperInk.supported),
                state = ink.state,
            ),
            rewindShade = words[index].position.let { position ->
                // Unread since a tap back, a poll before the clock hears of it: its own cover is enough.
                val unread = ink.state == InkEngine.State.Upcoming
                { rewind.covers.value?.takeUnless { unread }?.at(position) ?: RepeatRewind.UNTOUCHED }
            },
            rewindRunning = { rewind.covers.value?.running == true },
            rewindKeepsOrange = words[index].position.let { position ->
                { rewind.covers.value?.orangeTarget == position }
            },
        )
        predecessor = sweep.progress
    }
    return motions
}

/**
 * Shared word-unit chrome: keeps the word inside the comfortable reading band
 * while it is active and follow mode is on (via [onKeepWordInView] → focus
 * controller), and makes it tappable (quietly) when [onClick] is provided.
 * Apply before the unit's own padding.
 */
@Composable
private fun Modifier.wordUnitBehavior(
    active: Boolean,
    keepInView: Boolean,
    listCoordinates: () -> LayoutCoordinates?,
    onKeepWordInView: OnKeepWordInView?,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    var wordCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(active, keepInView, wordCoordinates, onKeepWordInView) {
        if (!active || !keepInView || onKeepWordInView == null) return@LaunchedEffect
        onKeepWordInView {
            val wordCoords = wordCoordinates?.takeIf { it.isAttached } ?: return@onKeepWordInView null
            val listCoords = listCoordinates()?.takeIf { it.isAttached } ?: return@onKeepWordInView null
            // boundsInWindow clips to the list and becomes Rect.Zero for a
            // fully hidden word. Focus needs its actual extent to clear the
            // fold in one glide, including when restoring a held word.
            val listTop = listCoords.localToWindow(Offset.Zero).y
            val top = wordCoords.localToWindow(Offset.Zero).y - listTop
            val bottom = wordCoords.localToWindow(Offset(0f, wordCoords.size.height.toFloat())).y - listTop
            top to bottom
        }
    }
    return this
        .onGloballyPositioned { wordCoordinates = it }
        .let { m ->
            when {
                onClick != null && onLongClick != null ->
                    m.quietClickable(onLongClick = onLongClick, onClick = onClick)
                onClick != null -> m.quietClickable(onClick = onClick)
                onLongClick != null -> m.quietClickable(onLongClick = onLongClick, onClick = {})
                else -> m
            }
        }
}

/** Paint-only text twin: the wrapper fills the base word without contributing
 * to its measurement, while [Text] keeps the base word's natural constraints.
 * Forcing the text itself to matchParentSize can reflow Arabic by a pixel and
 * clip its overhanging marks while a wash mask is active. */
@Composable
private fun BoxScope.InkOverlayText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier,
) {
    Box(
        contentAlignment = AbsoluteAlignment.TopLeft,
        modifier = Modifier.matchParentSize(),
    ) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = modifier,
        )
    }
}

/**
 * The rewind wash over one word tile: read ink from the word's start to
 * [InkMotion.rewindInk], then a soft edge into unread. It fades the glyphs
 * themselves; paper laid over the tile missed the marks that lean out of it
 * (the wasla of ٱللَّه kept a black speck). On Paper a rewound word under its
 * fresh coat is drawn unread by the ink itself, and fading it again would leave
 * it fainter than unread.
 */
private fun Modifier.rewindWash(motion: InkMotion, node: PaperInkNode, rtl: Boolean): Modifier = letterFadeIn(
    progress = { node.rewindFade(motion) },
    rtl = rtl,
    restingAlpha = InkEngine.State.Upcoming.inkAlpha(),
    liveFeather = { motion.rewindFeather },
)

/** The two-layer karaoke text every word unit renders: the base ink, plus an
 * orange overlay that sweeps in while the word belongs to a repeat chain and
 * dissolves back out once the chain releases. An optional [searchHitWash]
 * reuses that same overlay ([InkOverlayText] + [repeatInkLayer]) for the home
 * search-hit breath — never a second measured Text that would shift layout. */
@Composable
private fun HighlightLayeredText(
    text: String,
    motion: InkMotion,
    rtl: Boolean,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    searchHitWash: RepeatWash? = null,
    recessedForSearch: Boolean = false,
    searchBackgroundAlpha: () -> Float = { 1f },
    paperNode: PaperInkNode = rememberPaperInkNode(),
) {
    val repeatInk = LocalQuranAccents.current.repeatInk
    val paper = MaterialTheme.colorScheme.background
    val glintInk = LocalQuranAccents.current.glintInk
    val glimmerInk = if (motion.glintIsRepeat) repeatInk else glintInk ?: repeatInk
    // Mount for the whole locator lifecycle; alpha is read only by the draw
    // modifier so breathing does not recompose or remeasure this word.
    val searchHitActive = !motion.showRepeatLayer && searchHitWash != null
    val orangeWash = motion.repeatWash.takeIf { motion.showRepeatLayer }
    val trace = motion.tarjiTrace
    // Paper: the shared ink pipeline draws this word while it is live.
    val paperInk = rememberPaperInkStyle(color)
    // The glow themes' optics draw tint and glow together, over the ink; the
    // plain layers stand aside once this word's light is built.
    val light = InkEngine.tuning.activeLightInk
    val plainGlint = Modifier.drawWithContent {
        if (light == null || paperNode.layout?.let { LightInk.word(it) } == null) drawContent()
    }
    Box(if (trace != null) modifier.tarjiPulseTrace(trace, rtl, motion.tarjiTraceColor) else modifier) {
        // The glow is a light's falloff, glyph-shaped at every width — no
        // radial field: a wide faint veil, the halo, and a tight bloom.
        if (glintInk != null && motion.showGlintLayer) {
            // dp, as the shaped path measures it: one glow in every reading mode.
            val halo = with(LocalDensity.current) { InkEngine.tuning.glintGlowRadius.dp.toPx() }
            if (InkEngine.tuning.glintVeilAlpha > 0f) {
                InkOverlayText(
                    text = text,
                    style = style.copy(
                        shadow = Shadow(color = glimmerInk, blurRadius = halo * InkEngine.GLINT_VEIL_RADIUS),
                    ),
                    color = glimmerInk.copy(alpha = 0.01f),
                    modifier = plainGlint.layeredGlintHalo(
                        motion, rtl, glimmerInk, { InkEngine.tuning.glintVeilAlpha }, veil = true),
                )
            }
            InkOverlayText(
                text = text,
                style = style.copy(
                    shadow = Shadow(
                        color = glimmerInk,
                        blurRadius = halo,
                    ),
                ),
                color = glimmerInk.copy(alpha = 0.01f),
                modifier = plainGlint.layeredGlintHalo(motion, rtl, glimmerInk),
            )
            if (InkEngine.tuning.glintBloomAlpha > 0f) {
                InkOverlayText(
                    text = text,
                    style = style.copy(
                        shadow = Shadow(color = glimmerInk, blurRadius = halo * InkEngine.GLINT_BLOOM_RADIUS),
                    ),
                    color = glimmerInk.copy(alpha = 0.01f),
                    modifier = plainGlint.layeredGlintHalo(
                        motion, rtl, glimmerInk, { InkEngine.tuning.glintBloomAlpha }),
                )
            }
        }
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            onTextLayout = { paperNode.layout = it },
            modifier = with(paperNode) { Modifier.rewindWash(motion, paperNode, rtl).paperInkBase(motion, paperInk, rtl) }
                .layeredBaseInk(motion, rtl),
        )
        motion.waslPrefix?.let { prefix ->
            InkOverlayText(
                text = text,
                style = style,
                color = color,
                modifier = with(paperNode) { Modifier.rewindWash(motion, paperNode, rtl).hiddenWhilePaperInk() }.letterFadeIn(
                    progress = { prefix.displayProgress() },
                    rtl = rtl,
                    restingAlpha = 0f,
                    feather = prefix.feather,
                ),
            )
            if (prefix.heldEndProgress > 0f) InkOverlayText(
                text = text,
                style = style,
                color = color,
                modifier = with(paperNode) { Modifier.hiddenWhilePaperInk() }.letterFadeIn(
                    progress = { prefix.heldProgress() },
                    rtl = rtl,
                    restingAlpha = 0f,
                    feather = InkEngine.HELD_LETTER_FEATHER,
                ),
            )
        }
        if (recessedForSearch) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(
                    color = paper,
                    alpha = 1f - searchBackgroundAlpha(),
                )
            }
        }
        if (searchHitActive) {
            InkOverlayText(
                text = text,
                style = style.copy(
                    shadow = Shadow(
                        color = repeatInk.copy(alpha = SearchHitFlash.EMPHASIS_GLOW_ALPHA),
                        blurRadius = with(LocalDensity.current) {
                            SearchHitFlash.EMPHASIS_GLOW_RADIUS.dp.toPx()
                        },
                    ),
                ),
                color = repeatInk.copy(alpha = 0.01f),
                modifier = Modifier.searchHitInkLayer(searchHitWash),
            )
            InkOverlayText(
                text = text,
                style = style,
                color = repeatInk.copy(alpha = InkEngine.tuning.repeatInkAlpha),
                modifier = Modifier.searchHitInkLayer(searchHitWash),
            )
        }
        if (orangeWash != null) {
            InkOverlayText(
                text = text,
                style = style,
                color = lightInkRepeat(repeatInk, light.takeIf { glintInk != null })
                    .copy(alpha = InkEngine.tuning.repeatInkAlpha),
                modifier = plainGlint.then(with(paperNode) { Modifier.hiddenWhilePaperInk() }).repeatInkLayer(
                    orangeWash, rtl, { motion.repeatInkProgress }, { motion.repeatInkFeather }),
            )
        }
        if (glintInk != null && light != null && (orangeWash != null || motion.waslPrefix != null)) {
            Spacer(Modifier.matchParentSize().drawBehind {
                val word = paperNode.layout?.let { LightInk.word(it) } ?: return@drawBehind
                with(LightInk) {
                    if (orangeWash != null) drawLightInk(word, 0f, 0f, motion.emberFrame(light, repeatInk, rtl, size.width))
                    motion.joinFrame(light, glintInk, rtl, size.width)?.let { drawLightInk(word, 0f, 0f, it) }
                }
            })
        }
        // Base hue stays latched; accepted crests lift either hue toward white.
        if (glintInk != null && motion.showGlintLayer) {
            val tintBase = if (motion.glintIsRepeat) {
                InkEngine.tuning.repeatInkAlpha
            } else {
                InkEngine.tuning.glintTintAlpha
            }
            InkOverlayText(
                text = text,
                style = style,
                color = glimmerInk,
                modifier = plainGlint.layeredGlintInk(motion, rtl, glimmerInk, tintBase),
            )
            if (light != null) {
                Spacer(Modifier.matchParentSize().drawBehind {
                    val layout = paperNode.layout ?: return@drawBehind
                    val word = LightInk.word(layout) ?: return@drawBehind
                    with(LightInk) { drawLightInk(word, 0f, 0f, motion.lightFrame(light, glimmerInk, tintBase, rtl, size.width)) }
                })
            }
        }
    }
}

@Composable
private fun WordUnit(
    word: Word,
    motion: InkMotion,
    fontScale: Float,
    showGloss: Boolean,
    showTransliteration: Boolean,
    searchHit: Boolean,
    keepInView: Boolean,
    listCoordinates: () -> LayoutCoordinates? = { null },
    onKeepWordInView: OnKeepWordInView? = null,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
    searchHitWash: RepeatWash? = null,
    recessedForSearch: Boolean = false,
    searchBackgroundAlpha: () -> Float = { 1f },
    paperNode: PaperInkNode = rememberPaperInkNode(),
    /** The verse's ghost shimmer clock while any of its glosses are still loading. */
    glossGhostPhase: State<Float>? = null,
) {
    val repeatInk = LocalQuranAccents.current.repeatInk
    val searching = searchHitWash != null || recessedForSearch
    val glossGhost = glossGhostPhase != null && showGloss && word.translation.isBlank()
    val transliterationGhost = glossGhostPhase != null && showTransliteration && word.transliteration.isBlank()
    // Each waiting line's top and height in the tile, written at placement.
    val ghostRows = remember { FloatArray(4) }
    val ghostInk = QuranTheme.ink
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .wordUnitBehavior(
                active = motion.isActive,
                keepInView = keepInView,
                listCoordinates = listCoordinates,
                onKeepWordInView = onKeepWordInView,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = WORD_TILE_PAD_H, vertical = WORD_TILE_PAD_V)
            .then(
                if (glossGhostPhase != null && (glossGhost || transliterationGhost)) {
                    Modifier.glossGhosts(
                        rows = ghostRows,
                        gloss = glossGhost,
                        transliteration = transliterationGhost,
                        phase = glossGhostPhase,
                        wash = ghostInk.wash,
                        light = ghostInk.hairline,
                        alpha = {
                            motion.secondaryAlpha() * if (recessedForSearch) searchBackgroundAlpha() else 1f
                        },
                    )
                } else {
                    Modifier
                },
            )
            // A word resting at faded ink (unread, or recessed with its
            // verse) draws through two offscreen fades, the Arabic and the
            // gloss, that would otherwise be re-rendered every frame while
            // anything on the page moves.
            .cachedWhileStill { !searching && motion.restsFaded },
    ) {
        HighlightLayeredText(
            text = word.arabic,
            motion = motion,
            rtl = true,
            // A word the in-surah search marks is inked in the search ink, the
            // orange a chapter-screen search hit flashes in, and so is its gloss;
            // the karaoke layers play over it. Colour only: a bolder gloss
            // widened the tile and shifted the words around it.
            color = if (searchHit) repeatInk else MaterialTheme.colorScheme.onBackground,
            style = LocalScrollArabicType.current.let { face ->
                ArabicWordStyle.copy(
                    fontFamily = face.fontFamily,
                    fontSize = ArabicWordStyle.fontSize * fontScale * face.sizeScale,
                )
            },
            searchHitWash = searchHitWash,
            recessedForSearch = recessedForSearch,
            searchBackgroundAlpha = searchBackgroundAlpha,
            paperNode = paperNode,
        )
        if (showGloss) {
            Box(
                Modifier.onPlaced {
                    ghostRows[0] = it.positionInParent().y
                    ghostRows[1] = it.size.height.toFloat()
                },
            ) {
                var glossLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                Text(
                    text = word.translation,
                    fontSize = typeScale(12.sp) * fontScale,
                    lineHeight = 15.sp * fontScale,
                    color = if (searchHit) {
                        repeatInk
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.glyphLayerAlpha {
                        motion.secondaryAlpha() *
                            if (recessedForSearch) searchBackgroundAlpha() else 1f
                    },
                    onTextLayout = { glossLayout = it },
                )
                if (searchHitWash != null) {
                    // Paint the same shaped layout; a bold Text twin moves its letters.
                    Canvas(Modifier.matchParentSize().searchHitInkLayer(searchHitWash)) {
                        glossLayout?.let { layout ->
                            drawText(
                                textLayoutResult = layout,
                                color = repeatInk.copy(alpha = InkEngine.tuning.repeatInkAlpha),
                                shadow = Shadow(
                                    color = repeatInk.copy(alpha = SearchHitFlash.EMPHASIS_GLOW_ALPHA),
                                    blurRadius = SearchHitFlash.EMPHASIS_GLOW_RADIUS.dp.toPx(),
                                ),
                            )
                        }
                    }
                }
            }
        }
        if (showTransliteration) {
            Text(
                text = word.transliteration,
                fontSize = typeScale(11.sp) * fontScale,
                lineHeight = 14.sp * fontScale,
                color = QuranTheme.ink.quiet,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .onPlaced {
                        ghostRows[2] = it.positionInParent().y
                        ghostRows[3] = it.size.height.toFloat()
                    }
                    .glyphLayerAlpha {
                        motion.secondaryAlpha() *
                            if (recessedForSearch) searchBackgroundAlpha() else 1f
                    },
            )
        }
    }
}

/** One pass of light along a waiting gloss line. */
private const val GLOSS_GHOST_SWEEP_MS = 2_200

/** The ghost line's length, as a share of the word above it. */
private const val GLOSS_GHOST_LENGTH = 0.62f

/** The ghost line's thickness, as a share of the gloss line it stands for (about its x-height). */
private const val GLOSS_GHOST_THICKNESS = 0.3f

/** How much of [QuranInk.hairline] the passing light carries: a shimmer, not a flash. */
private const val GLOSS_GHOST_LIGHT = 0.45f

/**
 * Whether Quran Foundation content sync is running now: the only time a
 * missing gloss is still loading. Offline, failed, withdrawn or simply empty
 * glosses leave a blank line instead of a ghost that shimmers forever.
 */
internal val LocalContentSyncing = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/**
 * The clock for a verse's gloss ghosts: one per verse, so every waiting line
 * in it is lit by the same pass, and none at all once its glosses are in.
 * With system animations off the band rests outside the rule (phase 0), so
 * the ghost stands still.
 */
@Composable
private fun rememberGlossGhostPhase(): State<Float> {
    val context = LocalContext.current
    val animationsOff = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f
    }
    if (animationsOff) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "glossGhost").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(GLOSS_GHOST_SWEEP_MS, easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "glossGhostPhase",
    )
}

/**
 * A gloss or transliteration still loading (they arrive with Quran
 * Foundation's content sync, after the bundled Arabic): a short rounded rule
 * in [QuranInk.wash] where the line will stand, with a soft band of
 * [QuranInk.hairline] light passing through it right to left, the way the verse
 * reads. Drawn only — the empty line already holds its height, so nothing
 * moves when the words arrive. It fades with the verse, as the gloss would.
 */
private fun Modifier.glossGhosts(
    rows: FloatArray,
    gloss: Boolean,
    transliteration: Boolean,
    phase: State<Float>,
    wash: Color,
    light: Color,
    alpha: () -> Float,
): Modifier = drawBehind {
    val a = alpha()
    if (a <= 0f) return@drawBehind
    val length = maxOf(size.width * GLOSS_GHOST_LENGTH, 6.dp.toPx())
    val left = (size.width - length) / 2f
    // The band enters past the right end and leaves past the left.
    val band = length * 0.5f
    val centre = left + length + band - phase.value * (length + 2f * band)
    fun line(top: Float, height: Float) {
        if (height <= 0f) return
        val thickness = height * GLOSS_GHOST_THICKNESS
        val y = top + (height - thickness) / 2f
        val radius = CornerRadius(thickness / 2f)
        val topLeft = Offset(left, y)
        val lineSize = androidx.compose.ui.geometry.Size(length, thickness)
        drawRoundRect(wash, topLeft, lineSize, radius, alpha = a)
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colorStops = oneSpace(
                    0f to Color.Transparent,
                    0.5f to light.copy(alpha = light.alpha * GLOSS_GHOST_LIGHT),
                    1f to Color.Transparent,
                ),
                startX = centre - band,
                endX = centre + band,
            ),
            topLeft = topLeft,
            size = lineSize,
            cornerRadius = radius,
            alpha = a,
        )
    }
    if (gloss) line(rows[0], rows[1])
    if (transliteration) line(rows[2], rows[3])
}

/**
 * Ink colours for the Arabic-only shaped ayah. Base spans stay full ink —
 * upcoming dim, first-pass bloom, and orange repeat are all draw-phase
 * overlays so word/ayah transitions never reshape the run or flash span
 * colours.
 */
internal class WordInkPalette(
    private val fullInk: Color,
    private val paper: Color,
    private val repeatInk: Color,
    /** Paper theme's shared ink pipeline; null keeps the paper-cover wash. */
    val paperInk: PaperInkStyle? = null,
) {
    val fullInkColor: Color get() = fullInk
    val paperColor: Color get() = paper
    val repeatInkColor: Color get() = repeatInk
}

@Composable
internal fun rememberWordInkPalette(): WordInkPalette {
    val fullInk = MaterialTheme.colorScheme.onBackground
    val paper = MaterialTheme.colorScheme.background
    val repeatInk = LocalQuranAccents.current.repeatInk
    val paperInk = rememberPaperInkStyle(fullInk)
    return remember(fullInk, paper, repeatInk, paperInk) {
        WordInkPalette(fullInk = fullInk, paper = paper, repeatInk = repeatInk, paperInk = paperInk)
    }
}

/**
 * Shaped-text paint adapter shared by English-only and Arabic-only.
 *
 * Motion is already resolved by [InkMotion]; this only maps its live values
 * onto ranges in the paragraph's single [TextLayoutResult].
 */
private fun MutableList<ShapedWordBloom>.addShapedInkMotionBlooms(
    motions: List<InkMotion>,
    ranges: List<IntRange>,
    palette: WordInkPalette,
    glintInk: Color?,
    /** Arabic-only wasl pre-ink; English has no connected-letter paint. */
    waslInk: Color? = null,
    /**
     * Whether the base reveal is drawn here, as paper pulled back off the
     * glyphs, or by the caller.
     *
     * The paper form covers a rectangle on the line box, so it can only ever
     * be as precise as that box: ink that leaves it — an Arabic tail, a mark
     * riding high, the circled ayah number — is not covered, and stands at full
     * strength beside letters that are still faint. Where each word is its own
     * node, as on the mushaf leaf, the caller washes the node's own layer
     * instead ([Modifier.letterFadeIn]), which masks the glyph by its own
     * coverage and cannot cut across a letterform.
     */
    baseReveal: Boolean = true,
    /** Paper ink: live words are drawn by the shared pipeline ([ShapedWordBloom.PaperInk]). */
    paperInk: PaperInkStyle? = null,
    /** Per word, the dim cover it would have had; moved into its paper ink bloom. */
    paperCovers: Array<ShapedWordBloom.UpcomingDim?> = emptyArray(),
) {
    // The rewind wash before a far repeat: the forward reveal run backwards,
    // the word back to unread from its edge to its end; then the reveal under
    // the repeat's fresh orange coat. Under the orange.
    // A caller that washes its own layer does this there too (see [baseReveal]).
    fun rewindReveal(motion: InkMotion, range: IntRange): ShapedWordBloom.InkReveal? {
        val ink = motion.rewindInk
        if (ink >= 1f || !baseReveal) return null
        return ShapedWordBloom.InkReveal(
            range = range,
            progress = ink,
            paper = palette.paperColor,
            restingAlpha = InkEngine.State.Upcoming.inkAlpha(),
            feather = motion.rewindFeather,
        )
    }
    // Warm the words just ahead of the voice; a long verse's whole field set
    // would not fit the cache (about 1 MB a word at 2x).
    val firstLive = if (paperInk == null) -1 else motions.indexOfFirst { it.paperInkLive }
    motions.forEachIndexed { index, motion ->
        val range = ranges.getOrNull(index) ?: return@forEachIndexed
        val evaporating = paperInk != null && motion.paperDeparture?.active == true
        // Untouched words already have their UpcomingDim cover. A zero reveal
        // on top squares the faint alpha, then flashes brighter as the word
        // switches to its own reveal or shader. Residuals and evaporation still
        // need their partial edge, and Active at zero needs its initial cover.
        val untouched = motion.ink.state == InkEngine.State.Upcoming && motion.sweepProgress <= 0f
        val reveal = if (baseReveal &&
            (evaporating || !motion.repeat && !untouched && motion.sweepProgress < 1f)
        ) {
            ShapedWordBloom.InkReveal(
                range = range,
                progress = if (evaporating) motion.paperDepartureProgress else motion.sweepProgress,
                paper = palette.paperColor,
                restingAlpha = InkEngine.State.Upcoming.inkAlpha(),
                feather = motion.sweepFeather,
                revealedAlpha = if (evaporating) motion.paperDepartureAlpha else 1f,
            )
        } else {
            null
        }
        val heldLetter = waslInk?.let { motion.heldLetterBloom(range, it) }
        // Wholly washed back by the rewind, a word is the page's own unread
        // letters: ink still wet showed bolder than its neighbours through the cover.
        val washedBack = baseReveal && motion.rewindOverInk && motion.rewindInk <= 0f
        if (paperInk != null && motion.paperInkLive && !washedBack) {
            val frame = motion.paperInkFrame(paperInk)
            val repeatTint = if (frame.repeatTint > 0f) {
                ShapedWordBloom.ColorReveal(
                    range = range,
                    progress = minOf(frame.progress, if (motion.rewindOverInk) motion.rewindInk else 1f),
                    color = palette.repeatInkColor,
                    restingAlpha = 0f,
                    layerAlpha = frame.repeatTint * (1f - frame.evaporation),
                    feather = motion.repeatInkFeather,
                    colorAlpha = InkEngine.tuning.repeatInkAlpha,
                )
            } else {
                null
            }
            val cover = paperCovers.getOrNull(index)
            val rewind = rewindReveal(motion, range)
            add(
                ShapedWordBloom.PaperInk(
                    range = range,
                    frame = frame,
                    fallback = listOfNotNull(cover, reveal, rewind, repeatTint,
                        motion.waslPrefix?.let { wasl ->
                            waslInk?.let { ink -> ShapedWordBloom.ColorReveal(
                                range = range, progress = wasl.displayProgress(),
                                color = ink, feather = wasl.feather,
                            ) }
                        }, heldLetter),
                    // Unread ink is the shader's own; a verse recess still dims recited ink.
                    // A rewound word under its fresh coat is drawn unread by the ink itself.
                    after = listOfNotNull(cover.takeIf { motion.ink.state != InkEngine.State.Upcoming },
                        rewind.takeIf { motion.rewoundUnderCoat <= 0f }),
                ),
            )
        } else if (firstLive >= 0 && index > firstLive && index <= firstLive + PAPER_INK_WARM_AHEAD) {
            add(ShapedWordBloom.PaperInkWarm(range))
        }
        if (paperInk != null && motion.paperInkLive && !washedBack) {
            return@forEachIndexed
        }
        if (reveal != null) add(reveal)
        rewindReveal(motion, range)?.let(::add)
        val wasl = motion.waslPrefix
        val waslProgress = wasl?.displayProgress() ?: 0f
        if (waslInk != null && wasl != null && waslProgress > 0f) {
            add(
                ShapedWordBloom.ColorReveal(
                    range = range,
                    progress = waslProgress,
                    color = waslInk,
                    feather = wasl.feather,
                ),
            )
        }
        if (heldLetter != null) add(heldLetter)
        val light = InkEngine.tuning.activeLightInk.takeIf { glintInk != null }
        if (light != null && glintInk != null && waslInk != null && wasl != null && waslProgress > 0f) {
            // The opening of the word being joined to is lit with it: see [joinFrame].
            add(
                ShapedWordBloom.ColorReveal(
                    range = range,
                    progress = waslProgress,
                    color = motion.glintColor(glintInk, repeat = false),
                    feather = wasl.feather,
                    colorAlpha = motion.glintTintColorAlpha(InkEngine.tuning.glintTintAlpha),
                    glowAlpha = motion.glintGlowColorAlpha(InkEngine.tuning.glintGlowAlpha),
                    glowRadius = InkEngine.tuning.glintGlowRadius,
                    bloomAlpha = motion.glintGlowColorAlpha(InkEngine.tuning.glintBloomAlpha),
                    veilAlpha = motion.glintGlowColorAlpha(InkEngine.tuning.glintVeilAlpha),
                    veilColor = motion.glintVeilColor(glintInk, repeat = false),
                    light = light,
                ),
            )
        }
        if (motion.repeatAlpha > 0f) {
            add(
                ShapedWordBloom.ColorReveal(
                    range = range,
                    progress = motion.repeatInkProgress,
                    color = lightInkRepeat(palette.repeatInkColor, light),
                    restingAlpha = 0f,
                    layerAlpha = motion.repeatAlpha,
                    feather = motion.repeatInkFeather,
                    colorAlpha = InkEngine.tuning.repeatInkAlpha,
                    glowAlpha = emberGlow(light, InkEngine.tuning.glintGlowAlpha),
                    glowRadius = if (light == null) 0f else InkEngine.tuning.glintGlowRadius,
                    bloomAlpha = emberGlow(light, InkEngine.tuning.glintBloomAlpha),
                    veilAlpha = emberGlow(light, InkEngine.tuning.glintVeilAlpha),
                    veilColor = motion.glintVeilColor(palette.repeatInkColor, repeat = true),
                    light = light,
                    under = motion.underLight,
                    flame = true,
                ),
            )
        }
        if (glintInk != null && motion.showGlintLayer) {
            val tintBase = if (motion.glintIsRepeat) {
                InkEngine.tuning.repeatInkAlpha
            } else {
                InkEngine.tuning.glintTintAlpha
            }
            add(
                ShapedWordBloom.ColorReveal(
                    range = range,
                    progress = motion.glintProgress,
                    color = motion.glintColor(if (motion.glintIsRepeat) {
                        palette.repeatInkColor
                    } else {
                        glintInk
                    }),
                    restingAlpha = 0f,
                    layerAlpha = motion.glintLayerAlpha,
                    colorAlpha = motion.glintTintColorAlpha(tintBase),
                    glowAlpha = motion.glintGlowColorAlpha(
                        InkEngine.tuning.glintGlowAlpha,
                    ),
                    glowRadius = InkEngine.tuning.glintGlowRadius,
                    bloomAlpha = motion.glintGlowColorAlpha(InkEngine.tuning.glintBloomAlpha),
                    veilAlpha = motion.glintGlowColorAlpha(InkEngine.tuning.glintVeilAlpha),
                    veilColor = motion.glintVeilColor(if (motion.glintIsRepeat) {
                        palette.repeatInkColor
                    } else {
                        glintInk
                    }),
                    feather = motion.glintFeather,
                    light = light,
                    under = motion.underLight,
                    flame = motion.glintIsRepeat,
                ),
            )
        }
    }
    // A shared line lists every word; the mushaf's one-word nodes warm themselves.
    if (glintInk != null && motions.size > 1 && InkEngine.tuning.activeLightInk != null) {
        val active = motions.indexOfFirst { it.isActive }
        if (active >= 0) {
            for (k in active + 1..minOf(ranges.lastIndex, active + LIGHT_INK_WARM_AHEAD)) {
                add(ShapedWordBloom.LightWarm(ranges[k]))
            }
        }
    }
}

/** A held repeat's glow layer of base strength [base]; none where the orange is flat ink. */
internal fun emberGlow(light: LightInkTuning?, base: Float): Float =
    if (light == null) 0f else InkEngine.glintRestAlpha(base) * light.ember

/** Words ahead of the voice whose light is built in advance. */
internal const val LIGHT_INK_WARM_AHEAD = 4

/** Words ahead of the voice whose paper ink fields are generated in advance. */
private const val PAPER_INK_WARM_AHEAD = 10

/**
 * Word tiles build their paper ink field ahead of the voice, as shaped text
 * does with [ShapedWordBloom.PaperInkWarm]: the next [PAPER_INK_WARM_AHEAD]
 * words after the active one, a few captures a frame. Without it a tile
 * first asks during its own fade-in lead and, on a slow device, washes in the
 * fallback because the field is not ready. Effect only: nothing redraws.
 */
@Composable
private fun WarmPaperInkAhead(motions: List<InkMotion>, nodes: List<PaperInkNode>) {
    val accents = LocalQuranAccents.current
    val active = motions.indexOfFirst { it.isActive }
    if (accents.glintInk != null) {
        val light = InkEngine.tuning.activeLightInk != null
        LaunchedEffect(active, nodes, light) {
            if (!light || active < 0) return@LaunchedEffect
            for (k in active + 1..minOf(nodes.lastIndex, active + LIGHT_INK_WARM_AHEAD)) {
                nodes[k].layout?.let(LightInk::word)
                withFrameNanos { }
            }
        }
        return
    }
    if (!PaperInk.supported || !InkEngine.tuning.paperInk) return
    // The words already warmed, so each step ahead only starts the one entering.
    val warmedThrough = remember(nodes) { intArrayOf(-1) }
    LaunchedEffect(active, nodes) {
        if (active < 0) return@LaunchedEffect
        var contiguous = true
        for (k in maxOf(active + 1, warmedThrough[0] + 1)..minOf(nodes.lastIndex, active + PAPER_INK_WARM_AHEAD)) {
            // Rationed per frame; a tile not laid out yet gets a few frames.
            var ready = nodes[k].warm()
            var frames = 0
            while (!ready && frames++ < PAPER_INK_WARM_FRAMES) {
                withFrameNanos { }
                ready = nodes[k].warm()
            }
            if (ready && contiguous) warmedThrough[0] = k else contiguous = false
        }
    }
}

private const val PAPER_INK_WARM_FRAMES = 30

/**
 * Every word of the verse is quiet and some rest faded: the verse would replay
 * offscreen fades each frame, so it takes a cached layer. One pass: each word's
 * paper deposit is worked out once.
 */
internal fun List<InkMotion>.restsFadedAsVerse(): Boolean {
    var faded = false
    for (motion in this) {
        if (!motion.isQuiet) return false
        if (motion.fadedAtRest) faded = true
    }
    return faded
}

/**
 * The whole bloom list for one shaped frame, shared by the English paragraph
 * and the Hafs ayah: dim covers, the ﴿N﴾ mark cover, per-word ink motion,
 * then the search-hit flash. [recessCover] is the ayah-level paper-cover lift
 * (Hafs); English recesses through word states alone, so it passes a
 * constant 0 and its dim covers reduce to the Upcoming floor.
 */
internal fun buildShapedBlooms(
    motions: List<InkMotion>,
    words: List<Word>,
    rendered: RenderedLineText,
    palette: WordInkPalette,
    glintInk: Color?,
    markAlpha: () -> Float,
    recessCover: () -> Float,
    flashWordPositions: Set<Int>,
    searchHitWash: RepeatWash,
    searchFocusPositions: Set<Int>? = null,
    searchBackgroundAlpha: () -> Float = { SearchHitFlash.BACKGROUND_ALPHA },
    /** Let a verse that was showing full ink follow [recessCover] back down
     * instead of snapping straight to the faint floor. A verse that has only
     * ever waited keeps the floor. */
    softHandoff: Boolean = false,
    /** The verse is leaving the lyric line: keep the floor under unread ink. */
    keepUnreadFloor: Boolean = false,
    /** Arabic-only wasl pre-ink; English has no connected-letter paint. */
    waslInk: Color? = null,
    /** See [addShapedInkMotionBlooms]. */
    baseReveal: Boolean = true,
    /** Paper theme's shared ink pipeline; null keeps the paper-cover wash. */
    paperInk: PaperInkStyle? = palette.paperInk,
    /** English gloss owners can contain several printed words, each with its own field. */
    englishWordRanges: Map<IntRange, List<IntRange>>? = null,
): List<ShapedWordBloom> {
    val paperCovers = arrayOfNulls<ShapedWordBloom.UpcomingDim>(motions.size)
    val recess = recessCover()
    val upcomingCover = 1f - InkEngine.State.Upcoming.inkAlpha()
    val blooms = ArrayList<ShapedWordBloom>(motions.size * 4 + 2)
    // Faint cover while recessed (all words) or Upcoming while active. Same
    // cover strength — ayah handoff does not change unread ink; only the
    // active word starts its bloom.
    motions.forEachIndexed { index, motion ->
        // A word that idles unread reports a full sweep, so its sweep alone
        // never marks it untouched; [InkMotion.unlit] does. Without it the
        // active verse's unread words took the recess cover from full ink
        // when the stream wait dimmed the verse for a seek: the whole verse
        // lit up for a moment and then dissolved.
        val release = motion.coverRelease
        val untouched = motion.ink.state == InkEngine.State.Upcoming && release == null &&
            (motion.sweepProgress <= 0f || motion.unlit) && motion.paperDeparture?.active != true
        val coverAlpha = maxOf(
            // A released word owns its clock; the verse's recess cannot pull it back up.
            release?.let { upcomingCover * (1f - it.value) } ?: shapedWordCoverAlpha(
                state = if (motion.paperDeparture?.active == true) InkEngine.State.Plain else motion.ink.state,
                recess = recess,
                upcomingCover = upcomingCover,
                softHandoff = softHandoff,
                unread = untouched,
                keepUnreadFloor = keepUnreadFloor,
            ),
            if (searchFocusPositions != null && words[index].position !in searchFocusPositions) {
                1f - searchBackgroundAlpha()
            } else {
                0f
            },
        )
        if (coverAlpha <= 0f) return@forEachIndexed
        val range = rendered.wordRanges.getOrNull(index) ?: return@forEachIndexed
        val cover = ShapedWordBloom.UpcomingDim(
            range = range,
            paper = palette.paperColor,
            coverAlpha = coverAlpha,
        )
        if (paperInk != null && motion.paperInkLive) paperCovers[index] = cover else blooms += cover
    }
    // ﴿N﴾ mark: paper cover of (1 − markAlpha) so it fades up to full gold
    // with the shared ayah-mark animation.
    val markCover = maxOf(
        (1f - markAlpha()).coerceIn(0f, 1f),
        if (searchFocusPositions != null) 1f - searchBackgroundAlpha() else 0f,
    )
    if (markCover > 0f && !rendered.markRange.isEmpty()) {
        blooms += ShapedWordBloom.UpcomingDim(
            range = rendered.markRange,
            paper = palette.paperColor,
            coverAlpha = markCover,
            // The mark fades alone, so its cover may not reach. See the field.
            pad = 0.dp,
        )
    }
    motions.forEachIndexed { index, motion ->
        val trace = motion.tarjiTrace ?: return@forEachIndexed
        val range = rendered.wordRanges.getOrNull(index) ?: return@forEachIndexed
        blooms += ShapedWordBloom.PulseTrace(range, motion.tarjiTraceColor, trace.line, trace.played)
    }
    blooms.addShapedInkMotionBlooms(
        motions = motions,
        ranges = rendered.wordRanges,
        palette = palette,
        glintInk = glintInk,
        waslInk = waslInk,
        baseReveal = baseReveal,
        paperInk = paperInk,
        paperCovers = paperCovers,
    )
    // Home search-hit flash: the complete glyph-shaped orange word breathes
    // through opacity without reshaping or moving the base text.
    if (searchHitWash.alpha.value > 0f) {
        words.forEachIndexed { index, word ->
            val range = rendered.wordRanges.getOrNull(index)
            if (word.position !in flashWordPositions || range == null) return@forEachIndexed
            blooms += ShapedWordBloom.ColorReveal(
                range = range,
                progress = 1f,
                color = palette.repeatInkColor,
                restingAlpha = 0f,
                layerAlpha = searchHitWash.alpha.value,
                colorAlpha = InkEngine.tuning.repeatInkAlpha,
                glowAlpha = SearchHitFlash.EMPHASIS_GLOW_ALPHA,
                glowRadius = SearchHitFlash.EMPHASIS_GLOW_RADIUS,
            )
        }
    }
    // Ordered here as well as in [Modifier.shapedWordBloom]. The draw path is
    // the guarantee — it is the only chokepoint every caller passes through —
    // but it sits inside a draw modifier, where no unit test can reach it, and
    // this invariant has already been broken twice. Ordering the frame here too
    // keeps it under test; the second pass is free, since [coversFirst] returns
    // an already-ordered list untouched.
    return (englishWordRanges?.let { englishPaperInkBlooms(blooms, it) } ?: blooms).coversFirst()
}

/**
 * Paper-cover strength for one shaped word while its verse recedes.
 *
 * A verse that was showing full ink — the page at rest, or the verse leaving
 * the voice — follows [recess] back down, so pressing play covers it on the
 * same clock and easing as the chrome. A verse that has only ever waited at
 * the Upcoming floor stays there from its first frame; it must never flash
 * full ink. [keepUnreadFloor] protects ink the outgoing verse never read
 * from *brightening* as its read ink fades.
 */
internal fun shapedWordCoverAlpha(
    state: InkEngine.State,
    recess: Float,
    upcomingCover: Float,
    softHandoff: Boolean,
    /** This word has not begun its wash. */
    unread: Boolean = true,
    /** The verse is leaving the lyric line: keep the floor under unread ink. */
    keepUnreadFloor: Boolean = false,
): Float {
    val fade = when {
        // Active word is revealed by InkReveal, not recess.
        state == InkEngine.State.Active -> 0f
        state == InkEngine.State.Upcoming && softHandoff -> recess
        state == InkEngine.State.Upcoming -> maxOf(recess, upcomingCover)
        recess > 0f -> recess
        else -> 0f
    }
    val floor = if (keepUnreadFloor && unread && state == InkEngine.State.Upcoming) {
        upcomingCover
    } else {
        0f
    }
    return maxOf(fade, floor)
}

/**
 * English-only lyric set as one continuous prose line. Word ranges retain
 * independent karaoke ink and hit targets without turning natural spaces into
 * layout gaps, so the paragraph keeps a single baseline and browser-like wrap.
 */
@Composable
private fun ResponsiveEnglishAyah(
    ayah: Ayah,
    motions: List<InkMotion>,
    recessCover: () -> Float,
    softHandoff: Boolean,
    keepUnreadFloor: Boolean,
    markAlpha: () -> Float,
    fontScale: Float,
    searchMarks: Set<Int>,
    flashWordPositions: Set<Int>,
    searchHitWash: RepeatWash,
    searchFocusPositions: Set<Int>? = null,
    searchBackgroundAlpha: () -> Float = { 1f },
    keepActiveWordInView: Boolean,
    listCoordinates: () -> LayoutCoordinates?,
    onKeepWordInView: OnKeepWordInView?,
    onAyahClick: () -> Unit,
    onWordClick: ((Word) -> Unit)?,
    onWordLongClick: ((Word) -> Unit)?,
    onMarkClick: (() -> Unit)? = null,
    onMarkLongClick: (() -> Unit)? = null,
    useArabicIndicDigits: Boolean = false,
    /** Holding `﴿N﴾` until its shamsa fills; null when the mark cannot be held. */
    onMarkHold: (() -> Unit)? = null,
) {
    val palette = rememberWordInkPalette()
    val translationFontFamily = TranslationFontFamily
    val gold = LocalQuranAccents.current.gold
    /** The chapter-screen search hit's orange, for words the in-surah search marks. */
    val searchInk = LocalQuranAccents.current.repeatInk
    val glintInk = LocalQuranAccents.current.glintInk
    val activeIndex = motions.indexOfFirst { it.isActive }
    val style = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = translationFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = typeScale(22.sp) * fontScale,
        lineHeight = 1.5.em,
        textAlign = TextAlign.Start,
        textDirection = TextDirection.Ltr,
    )
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val hitSlopPx = with(LocalDensity.current) { 8.dp.toPx() }
    val markRadiusPx = with(LocalDensity.current) { MarkTapMinRadiusDp.dp.toPx() }
    val lyricGlosses = remember(ayah) {
        EnglishTypography.lyricize(
            glosses = ayah.words.map { it.translation },
            arabicWords = ayah.words.map { it.arabic },
        )
    }
    // A gloss folded into its neighbour's lyric line is shown by that owner.
    fun visible(positions: Set<Int>): Set<Int> =
        positions.mapNotNullTo(linkedSetOf()) { position ->
            val requestedIndex = ayah.words.indexOfFirst { it.position == position }
            EnglishTypography.coalescedGlossOwnerIndex(
                glosses = ayah.words.map { it.translation },
                arabicWords = ayah.words.map { it.arabic },
                requestedIndex = requestedIndex,
            )?.let { ayah.words[it].position }
        }
    val visibleFlashWordPositions = remember(ayah, flashWordPositions) { visible(flashWordPositions) }
    val visibleSearchMarks = remember(ayah, searchMarks) { visible(searchMarks) }

    val rendered = remember(
        ayah,
        palette.fullInkColor,
        gold,
        searchInk,
        visibleSearchMarks,
        fontScale,
        lyricGlosses,
        useArabicIndicDigits,
        translationFontFamily,
    ) {
        val ranges = ArrayList<IntRange>(ayah.words.size)
        var markRange = 0..-1
        val text = buildAnnotatedString {
            ayah.words.forEachIndexed { index, word ->
                val gloss = lyricGlosses[index]
                if (gloss.isEmpty()) {
                    ranges += IntRange.EMPTY
                    return@forEachIndexed
                }
                if (length > 0) append(" ")
                val start = length
                withStyle(
                    SpanStyle(
                        color = if (word.position in visibleSearchMarks) {
                            searchInk
                        } else {
                            palette.fullInkColor
                        },
                    ),
                ) {
                    append(gloss)
                }
                ranges += start until length
            }
            // Glue space belongs to the mark so a tap on the gap before ﴿N﴾
            // gathers instead of falling through as an ayah miss.
            val markStart = length
            // A narrow no-break space, as the English leaf sets it: a mark that
            // opens a line reads as if it introduced the verse below.
            if (length > 0) append("\u202F")
            // 17/22 keeps the ornament proportional. Sharing the prose
            // baseline avoids a font-metric paint lift on Android.
            appendAyahNumberMark(
                number = ayah.number,
                useArabicIndicDigits = useArabicIndicDigits,
                style = SpanStyle(color = gold, fontSize = 17.sp * fontScale),
                bookFontFamily = translationFontFamily,
                ltr = true,
            )
            markRange = markStart until length
        }
        RenderedLineText(text = text, wordRanges = ranges, markRange = markRange)
    }

    val englishWordRanges = remember(rendered) {
        englishPaperInkWordRanges(rendered.text, rendered.wordRanges)
    }

    Text(
        text = rendered.text,
        style = style,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .shapedActiveWordInView(
                keepInView = keepActiveWordInView,
                activeIndex = activeIndex,
                renderedText = rendered.text,
                wordRanges = rendered.wordRanges,
                layoutResult = layoutResult,
                listCoordinates = listCoordinates,
                onKeepWordInView = onKeepWordInView,
            )
            .shapedWordBloom(
                blooms = {
                    buildShapedBlooms(
                        motions = motions,
                        words = ayah.words,
                        rendered = rendered,
                        palette = palette,
                        glintInk = glintInk,
                        markAlpha = markAlpha,
                        recessCover = recessCover,
                        flashWordPositions = visibleFlashWordPositions,
                        searchHitWash = searchHitWash,
                        searchFocusPositions = searchFocusPositions?.let {
                            visibleFlashWordPositions
                        },
                        searchBackgroundAlpha = searchBackgroundAlpha,
                        softHandoff = softHandoff,
                        keepUnreadFloor = keepUnreadFloor,
                        englishWordRanges = englishWordRanges,
                    )
                },
                layout = { layoutResult },
                rtl = false,
                feather = InkEngine.tuning.washFeather,
            )
            .markHoldShamsa(
                onHold = onMarkHold,
                layout = { layoutResult },
                markRange = rendered.markRange,
                rtl = false,
            )
            .ayahTapTarget(
                ayah = ayah,
                rendered = rendered,
                layoutResult = layoutResult,
                hitSlopPx = hitSlopPx,
                onAyahClick = onAyahClick,
                onWordClick = onWordClick,
                onWordLongClick = onWordLongClick,
                onMarkClick = onMarkClick,
                // A held mark takes the long press, so the finger lifting after
                // the shamsa pops is not also a tap on the now-gathering verse.
                onMarkLongClick = onMarkLongClick ?: onMarkHold?.let { { } },
                markRadiusPx = markRadiusPx,
            ),
        onTextLayout = { layoutResult = it },
    )
}

/**
 * Resolves taps on an annotated ayah line to the word whose glyph bounds
 * (inflated by [hitSlopPx]) contain the tap; taps that miss every word go to
 * [onMiss] (null = ignored). [inertLongPressRange] prevents the trailing ayah
 * mark from borrowing the nearby final word's hold action.
 */
@Composable
internal fun Modifier.wordTapTarget(
    words: List<Word>,
    ranges: List<IntRange>,
    layoutResult: TextLayoutResult?,
    hitSlopPx: Float,
    onWordClick: ((Word) -> Unit)?,
    onWordLongClick: ((Word) -> Unit)? = null,
    onMiss: (() -> Unit)? = null,
    onMarkClick: (() -> Unit)? = null,
    onMarkLongClick: (() -> Unit)? = null,
    inertLongPressRange: IntRange = IntRange.EMPTY,
    markRadiusPx: Float = hitSlopPx,
): Modifier {
    val onWordClickLatest = rememberUpdatedState(onWordClick)
    val onWordLongClickLatest = rememberUpdatedState(onWordLongClick)
    val onMissLatest = rememberUpdatedState(onMiss)
    val onMarkClickLatest = rememberUpdatedState(onMarkClick)
    val onMarkLongClickLatest = rememberUpdatedState(onMarkLongClick)
    return pointerInput(
        ranges,
        words,
        layoutResult,
        inertLongPressRange,
        onWordClick != null,
        onWordLongClick != null,
        onMarkClick != null,
        onMarkLongClick != null,
        markRadiusPx,
    ) {
        detectTapGestures(
            onTap = { tap ->
                val markClick = onMarkClickLatest.value
                if (
                    markClick != null &&
                    layoutResult?.markContains(tap, inertLongPressRange, markRadiusPx) == true
                ) {
                    markClick()
                    return@detectTapGestures
                }
                val wordIndex = layoutResult?.wordIndexAt(tap, ranges, hitSlopPx) ?: -1
                val wordClick = onWordClickLatest.value
                if (wordIndex >= 0 && wordClick != null) {
                    wordClick(words[wordIndex])
                } else {
                    onMissLatest.value?.invoke()
                }
            },
            onLongPress = if (onWordLongClick == null && onMarkLongClick == null) {
                null
            } else {
                { pos ->
                    if (layoutResult?.markContains(pos, inertLongPressRange, markRadiusPx) == true) {
                        onMarkLongClickLatest.value?.invoke()
                    } else {
                        val wordLongClick = onWordLongClickLatest.value
                        if (wordLongClick != null) {
                            val wordIndex = layoutResult?.wordIndexAt(pos, ranges, hitSlopPx) ?: -1
                            if (wordIndex >= 0) wordLongClick(words[wordIndex])
                        }
                    }
                }
            },
        )
    }
}

/** Tap chrome shared by both shaped modes: word-precise when word actions
 * exist, the whole ayah otherwise. The trailing ﴿N﴾ mark can be its own
 * target when [onMarkClick] is set (share entry). */
@Composable
private fun Modifier.ayahTapTarget(
    ayah: Ayah,
    rendered: RenderedLineText,
    layoutResult: TextLayoutResult?,
    hitSlopPx: Float,
    onAyahClick: () -> Unit,
    onWordClick: ((Word) -> Unit)?,
    onWordLongClick: ((Word) -> Unit)?,
    onMarkClick: (() -> Unit)? = null,
    onMarkLongClick: (() -> Unit)? = null,
    markRadiusPx: Float = hitSlopPx,
): Modifier = then(
    if (onWordClick == null && onMarkClick == null && onMarkLongClick == null) {
        Modifier.quietClickable(onClick = onAyahClick)
    } else {
        Modifier.wordTapTarget(
            words = ayah.words,
            ranges = rendered.wordRanges,
            layoutResult = layoutResult,
            hitSlopPx = hitSlopPx,
            onWordClick = onWordClick,
            onWordLongClick = onWordLongClick,
            onMiss = onAyahClick,
            onMarkClick = onMarkClick,
            onMarkLongClick = onMarkLongClick,
            inertLongPressRange = rendered.markRange,
            markRadiusPx = markRadiusPx,
        )
    },
)

@Composable
private fun ResponsiveHafsAyah(
    ayah: Ayah,
    motions: List<InkMotion>,
    /** Draw-phase ayah recess cover owned by [AyahBlock]. */
    recessCover: State<Float>,
    /** True while a lyric verse that showed full ink is fading into repose. */
    softHandoff: Boolean,
    /** The verse is leaving the lyric line: keep the floor under unread ink. */
    keepUnreadFloor: Boolean,
    /** 0..1 opacity for the trailing ﴿N﴾ mark — fades to full when focused. */
    markAlpha: () -> Float,
    fontSize: TextUnit,
    /** Words the in-surah search marks: search-ink full ink ([InSurahSearch]). */
    searchMarks: Set<Int> = emptySet(),
    flashWordPositions: Set<Int> = emptySet(),
    searchHitWash: RepeatWash,
    searchFocusPositions: Set<Int>? = null,
    searchBackgroundAlpha: () -> Float = { 1f },
    useArabicIndicDigits: Boolean = true,
    /** When the verse is taller than the viewport, keep the active word in the
     * reading band so large type does not disappear under the player bar. */
    keepActiveWordInView: Boolean = false,
    listCoordinates: () -> LayoutCoordinates? = { null },
    onKeepWordInView: OnKeepWordInView? = null,
    onAyahClick: () -> Unit,
    onWordClick: ((Word) -> Unit)?,
    onWordLongClick: ((Word) -> Unit)? = null,
    onMarkClick: (() -> Unit)? = null,
    onMarkLongClick: (() -> Unit)? = null,
    /** Holding `﴿N﴾` until its shamsa fills; null when the mark cannot be held. */
    onMarkHold: (() -> Unit)? = null,
) {
    val palette = rememberWordInkPalette()
    val translationFontFamily = TranslationFontFamily
    val ayahMarkInk = LocalQuranAccents.current.gold
    val searchInk = LocalQuranAccents.current.repeatInk
    val glintInk = LocalQuranAccents.current.glintInk
    val activeIndex = motions.indexOfFirst { it.isActive }
    val arabicType = LocalScrollArabicType.current
    val style = ArabicWordStyle.merge(
        TextStyle(
            fontFamily = arabicType.fontFamily,
            // The mark below sizes itself from [fontSize], not this.
            fontSize = fontSize * arabicType.sizeScale,
            lineHeight = 1.95.em,
            // Arabic verse copy owns the sheet's far-right rule; its position
            // must not visually depend on the LTR translation below it.
            textAlign = TextAlign.Right,
        ),
    )
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val hitSlopPx = with(LocalDensity.current) { 8.dp.toPx() }
    val markRadiusPx = with(LocalDensity.current) { MarkTapMinRadiusDp.dp.toPx() }

    // Full-ink spans only — never bake upcoming/active into the annotated
    // string. Dim, bloom, and orange are draw-phase overlays, so word and
    // ayah boundaries do not reshape or flash the run. A word the in-surah
    // search marks takes the search ink — the orange a chapter-screen search
    // hit flashes in — as its full ink, as the English line does, so the
    // karaoke wash and the covers still play over it unchanged.
    val rendered = remember(
        ayah,
        palette.fullInkColor,
        ayahMarkInk,
        searchInk,
        searchMarks,
        fontSize,
        useArabicIndicDigits,
        translationFontFamily,
    ) {
        val ranges = ArrayList<IntRange>(ayah.words.size)
        var markRange = 0..-1
        val text = buildAnnotatedString {
            ayah.words.forEachIndexed { index, word ->
                val start = length
                // One contiguous colour span per word keeps Uthmanic Hafs
                // joining/ligatures intact. Per-glyph spans split shaping runs
                // and caused a visible font flip (#133).
                val ink = if (word.position in searchMarks) searchInk else palette.fullInkColor
                withStyle(SpanStyle(color = ink)) {
                    append(word.arabic)
                }
                ranges += start until length
                // The last word binds to its mark: Hafs' U+00A0 is its own word
                // space, so nothing moves, but the mark can no longer open a
                // line and read as the start of the next verse.
                append(if (index == ayah.words.lastIndex) "\u00A0" else " ")
            }
            val markStart = if (length > 0) length - 1 else 0
            appendAyahNumberMark(
                number = ayah.number,
                useArabicIndicDigits = useArabicIndicDigits,
                style = SpanStyle(
                    color = ayahMarkInk,
                    fontSize = fontSize * AYAH_MARK_SIZE_RATIO,
                ),
                bookFontFamily = translationFontFamily,
            )
            markRange = markStart until length
        }
        RenderedLineText(text = text, wordRanges = ranges, markRange = markRange)
    }
    Text(
        text = rendered.text,
        style = style,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .shapedActiveWordInView(
                keepInView = keepActiveWordInView,
                activeIndex = activeIndex,
                renderedText = rendered.text,
                wordRanges = rendered.wordRanges,
                layoutResult = layoutResult,
                listCoordinates = listCoordinates,
                onKeepWordInView = onKeepWordInView,
            )
            .shapedWordBloom(
                blooms = {
                    buildShapedBlooms(
                        motions = motions,
                        words = ayah.words,
                        rendered = rendered,
                        palette = palette,
                        glintInk = glintInk,
                        markAlpha = markAlpha,
                        recessCover = { recessCover.value },
                        flashWordPositions = flashWordPositions,
                        searchHitWash = searchHitWash,
                        searchFocusPositions = searchFocusPositions,
                        searchBackgroundAlpha = searchBackgroundAlpha,
                        softHandoff = softHandoff,
                        keepUnreadFloor = keepUnreadFloor,
                        waslInk = palette.fullInkColor,
                    )
                },
                layout = { layoutResult },
                rtl = true,
                feather = InkEngine.tuning.washFeather,
            )
            .markHoldShamsa(
                onHold = onMarkHold,
                layout = { layoutResult },
                markRange = rendered.markRange,
                rtl = true,
            )
            .ayahTapTarget(
                ayah = ayah,
                rendered = rendered,
                layoutResult = layoutResult,
                hitSlopPx = hitSlopPx,
                onAyahClick = onAyahClick,
                onWordClick = onWordClick,
                onWordLongClick = onWordLongClick,
                onMarkClick = onMarkClick,
                // A held mark takes the long press, so the finger lifting after
                // the shamsa pops is not also a tap on the now-gathering verse.
                onMarkLongClick = onMarkLongClick ?: onMarkHold?.let { { } },
                markRadiusPx = markRadiusPx,
            ),
        onTextLayout = { layoutResult = it },
    )
}

/**
 * Inks every word of [text] that [query] matches in [mark], the search ink:
 * whole words, as a chapter-screen hit marks them ([SearchHitFlash.textRanges]),
 * so "sata" inks all of "Satan", not its first four letters.
 */
private fun highlightMatches(text: String, query: String?, mark: Color, ink: Color): AnnotatedString =
    buildAnnotatedString {
        append(text)
        quietSuppliedBrackets(text, 0, ink)
        if (query.isNullOrEmpty()) return@buildAnnotatedString
        for (range in SearchHitFlash.textRanges(text, query)) {
            addStyle(SpanStyle(color = mark), range.first, range.last + 1)
        }
    }

/** Quiet typographic ayah marker: ornate brackets leafed in gradient gold. */
@Composable
fun AyahNumberMark(
    number: Int,
    fontScale: Float,
    verticalNudge: Dp = 0.dp,
    useArabicIndicDigits: Boolean = true,
) {
    val accents = LocalQuranAccents.current
    val translationFontFamily = TranslationFontFamily
    val text = remember(number, fontScale, useArabicIndicDigits, accents.gold, translationFontFamily) {
        buildAnnotatedString {
            appendAyahNumberMark(
                number = number,
                useArabicIndicDigits = useArabicIndicDigits,
                style = SpanStyle(color = accents.gold, fontSize = AYAH_MARK_SP.sp * fontScale),
                bookFontFamily = translationFontFamily,
            )
        }
    }
    val mark = @Composable {
        Text(
            text = text,
            color = accents.gold,
            style = TextStyle(
                textDirection = if (useArabicIndicDigits) {
                    TextDirection.Content
                } else {
                    TextDirection.Ltr
                },
            ),
            modifier = Modifier
                .offset(y = verticalNudge)
                .gilded(
                    bright = accents.goldBright.copy(alpha = 0.9f),
                    deep = accents.goldDeep.copy(alpha = 0.9f),
                ),
        )
    }
    if (useArabicIndicDigits) {
        mark()
    } else {
        // LTR paragraph so FD3E/FD3F take their mirrored glyphs (﴾N﴿).
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            mark()
        }
    }
}

/** A word tile's own air: 5 dp either side, 2 dp above and below. */
private val WORD_TILE_PAD_H = 5.dp
private val WORD_TILE_PAD_V = 2.dp

/**
 * Lets a row of word tiles hang their outermost side air into the margin, so
 * the first and last words' *ink* stands on the column's rules — as the
 * Arabic-only line and the translation beneath already do — instead of 5 dp
 * inside them.
 */
private fun Modifier.hangTileAir(): Modifier = layout { measurable, constraints ->
    val hang = WORD_TILE_PAD_H.roundToPx()
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = constraints.minWidth + 2 * hang,
            maxWidth = constraints.maxWidth + 2 * hang,
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - 2 * hang).coerceAtLeast(0)
    layout(width, placeable.height) { placeable.place(-hang, 0) }
}

/**
 * The chapter view's one caps label: NEXT, PREVIOUS and the top bar's chapter
 * line. 9 sp keeps the caps legible at whisper ink; 0.22 em is small-caps
 * tracking — wide enough to open the capitals, not so wide the word falls apart.
 */
internal val CAPS_LABEL_SIZE: TextUnit
    @Composable get() = typeScale(10.sp)
internal val CAPS_TRACKING: TextUnit
    @Composable get() = typeScale(2.2.sp)

@Composable
private fun ArabicAyahNumberUnit(
    number: Int,
    fontScale: Float,
    useArabicIndicDigits: Boolean = true,
    /** Holding the mark until its shamsa fills; null when it cannot be held. */
    onHold: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val host = LocalMarkHoldHost.current
    val holdable = if (host != null) onHold else null
    // The mark's own coordinates and baseline, read when a press lands, so the
    // host can put the shamsa on the cups — not on the unit's padded box.
    val markCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val markBaseline = remember { mutableFloatStateOf(Float.NaN) }
    val arabicLineHeight = with(density) {
        (ArabicWordStyle.fontSize * fontScale * 1.9f).toDp()
    }
    Box(
        modifier = Modifier
            // The word tiles' own 2 dp head, so the mark's line box sits on
            // the Arabic line box beside it and the cups centre on its ink.
            // The old 16 dp padding sat outside the tap target: it grew
            // nothing but the row, and dropped the mark toward the gloss.
            .padding(top = WORD_TILE_PAD_V)
            .requiredHeight(maxOf(arabicLineHeight, 56.dp))
            .then(
                if (onClick != null || onLongClick != null || holdable != null) {
                    // The whole unit is the mark's target, so any press on it is the hold.
                    Modifier
                        .then(
                            if (holdable != null && host != null) {
                                Modifier
                                    .markHoldWatcher(host) { touch, here ->
                                        val mark = markCoords[0]?.takeIf { it.isAttached }
                                            ?: return@markHoldWatcher null
                                        MarkHoldTarget(
                                            bounds = mark.rectToRoot(Rect(Offset.Zero, mark.size.toSize())),
                                            baseline = markBaseline.floatValue.takeUnless { it.isNaN() }
                                                ?.let { mark.localToRoot(Offset(0f, it)).y },
                                            finger = here.localToRoot(touch),
                                            // The gloss row is Arabic: the verse reads right to left.
                                            rtl = true,
                                            onHold = holdable,
                                        )
                                    }
                                    .markHoldAccessibility(holdable)
                            } else {
                                Modifier
                            },
                        )
                        .quietClickable(
                            onClick = onClick ?: {},
                            // A held mark takes the long press, so the release after
                            // the pop is not also a tap on the now-gathering verse —
                            // silently: the hold has its own haptic at the pop.
                            onLongClick = onLongClick ?: holdable?.let { { } },
                            longClickHaptic = onLongClick != null,
                        )
                } else {
                    Modifier
                },
            )
            // Air on both sides lives inside the target: the finger gets it,
            // and the mark keeps close to its verse's last word.
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .onPlaced { markCoords[0] = it }
                // The mark's own baseline, carried up from its Text, so the
                // shamsa sits on the cups and not on the font's padded line box.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val baseline = placeable[FirstBaseline]
                    markBaseline.floatValue =
                        if (baseline == AlignmentLine.Unspecified) Float.NaN else baseline.toFloat()
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
        ) {
            AyahNumberMark(number, fontScale, useArabicIndicDigits = useArabicIndicDigits)
        }
    }
}

/**
 * The reader's marginal note for one verse, in the reader's hand below the
 * translation. When [isEditing], a chromeless [BasicTextField] takes focus so
 * the reader writes in place. Tap away to commit; empty text = no note.
 */
/**
 * Junicode's real italic, with Cormorant restored by the classic profile.
 * Shared by the reader, Customize and the Bookmarks index.
 *
 * [fontScale] mirrors the translation's damped scaling so the note grows with
 * the page instead of staying pinned at one size when the reader sizes type up.
 */
@Composable
internal fun verseAnnotationStyle(
    fontSize: TextUnit = 16.sp,
    lineHeight: TextUnit = 23.sp,
    fontScale: Float = 1f,
): TextStyle {
    val damped = 0.9f + 0.1f * fontScale
    val type = com.beautifulquran.ui.theme.LocalQuranTypePalette.current
    val junicode = type.profile == com.beautifulquran.ui.theme.QuranTypeProfile.JUNICODE
    return MaterialTheme.typography.bodyMedium.copy(
        fontFamily = ScribeFontFamily,
        fontWeight = FontWeight.Medium,
        fontStyle = FontStyle.Italic,
        fontSize = fontSize * damped * if (junicode) com.beautifulquran.ui.theme.JUNICODE_SIZE else 1f,
        lineHeight = lineHeight * damped,
        letterSpacing = 0.15.sp,
        fontFeatureSettings = if (junicode) type.bookFeatures else "'kern' 1, 'liga' 1, 'onum' 1",
    )
}

/** Pale annotation prose remains clearly legible without reading as scripture. */
internal const val VERSE_ANNOTATION_INK_ALPHA = 0.85f

/** The ruby mark itself — always full ink, never halved with the prose. */
private const val ANNOTATION_MARK_ALPHA = 0.92f

/** The rule marking an annotation's left edge, and the wider lane it opens into
 * while editing so a delete mark can stand where the rule was. */
private val ANNOTATION_RULE_WIDTH = 2.dp
private val ANNOTATION_RULE_GAP = 12.dp
private val ANNOTATION_DELETE_LANE = 20.dp

/** Annotations leaving / returning to the page when recitation starts and stops.
 * Matches the verse ink recess so the whole sheet settles as one move. */
private const val ANNOTATION_FADE_MS = 400

/** Rule ⇄ delete-mark crossfade when the editor opens and closes. */
private const val ANNOTATION_EDIT_FADE_MS = 220

/** Paper kept between the line being written and the top of the keyboard.
 * The focus engine includes it in the field's keyboard-safe landing. */
private val ANNOTATION_KEYBOARD_CLEARANCE = 16.dp

/**
 * The reader's marginal note for one verse, set in the scribe's hand below the
 * translation. When [isEditing], a chromeless [BasicTextField] takes focus so
 * the reader writes in place; otherwise the settled note is shown and tapping
 * it reopens the editor. Blank text on commit deletes the note.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VerseAnnotationField(
    text: String,
    isEditing: Boolean,
    fontScale: Float,
    translationRecess: () -> Float,
    onAnnotationChange: ((String) -> Unit)?,
    onEditDone: () -> Unit = {},
    onStartEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    listCoordinates: () -> LayoutCoordinates? = { null },
    onKeepInView: OnKeepAnnotationInView? = null,
) {
    val accents = LocalQuranAccents.current
    val markInk = accents.bookmarkRibbon
    val noteInk = accents.annotationInk
    val noteStyle = verseAnnotationStyle(fontScale = fontScale)
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Own the field's state so the caret opens at the end of any existing
    // note; landing it at 0 forces the reader to arrow through text they
    // already wrote.
    val fieldState = remember(isEditing) {
        TextFieldState(text, initialSelection = TextRange(text.length))
    }
    val latestOnAnnotationChange by rememberUpdatedState(onAnnotationChange)
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }
            .drop(1)
            .collect { latestOnAnnotationChange?.invoke(it) }
    }
    // `onFocusChanged` delivers an initial callback the moment the field
    // attaches, with isFocused = false — *before* the LaunchedEffect below can
    // request focus. Treating that as "the reader tapped away" committed an
    // empty note and closed the editor in the frame it opened, so the field
    // flashed and vanished. Only a loss that follows a real gain ends the edit.
    var everFocused by remember(isEditing) { mutableStateOf(false) }
    LaunchedEffect(isEditing) {
        if (isEditing) focusRequester.requestFocus()
    }

    // Aim at the IME's completed geometry from the first animation frame.
    // Following the current inset started a glide at zero height, then reversed
    // it as the keyboard rose; the target gives the focus engine one landing.
    var fieldCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val view = LocalView.current
    val imeTargetBottom = WindowInsets.imeAnimationTarget.getBottom(density)
    LaunchedEffect(isEditing, imeTargetBottom, fieldSize, fieldCoordinates, onKeepInView) {
        if (!isEditing || imeTargetBottom <= 0 || fieldSize.height == 0 ||
            onKeepInView == null
        ) {
            return@LaunchedEffect
        }
        val clearance = with(density) { ANNOTATION_KEYBOARD_CLEARANCE.toPx() }
        val list = listCoordinates()?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val listTop = list.localToWindow(Offset.Zero).y
        val listBottom = list.localToWindow(Offset(0f, list.size.height.toFloat())).y
        val keyboardOverlap = FocusEngine.keyboardOverlapPx(
            listBottomInWindowPx = listBottom,
            windowHeightPx = view.height.toFloat(),
            keyboardInsetPx = imeTargetBottom.toFloat(),
        )
        onKeepInView(keyboardOverlap, clearance) {
            val field = fieldCoordinates?.takeIf { it.isAttached } ?: return@onKeepInView null
            // boundsInWindow clips off-screen descendants, underestimating how
            // far a note below a long verse must travel. Transform both edges.
            val top = field.localToWindow(Offset.Zero).y - listTop
            val bottom = field.localToWindow(Offset(0f, field.size.height.toFloat())).y - listTop
            top to bottom
        }
    }

    // While writing, the margin rule gives its place up to a delete mark: the
    // one destructive action lives exactly where the annotation's own mark was,
    // so it can never be mistaken for anything on the verse itself.
    val editing by animateFloatAsState(
        targetValue = if (isEditing) 1f else 0f,
        animationSpec = tween(ANNOTATION_EDIT_FADE_MS),
        label = "annotationEditMark",
    )
    val laneWidth by animateDpAsState(
        targetValue = if (isEditing) ANNOTATION_DELETE_LANE else ANNOTATION_RULE_WIDTH,
        animationSpec = tween(ANNOTATION_EDIT_FADE_MS),
        label = "annotationLane",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .onSizeChanged { fieldSize = it }
            .onGloballyPositioned { fieldCoordinates = it }
            .graphicsLayer { if (!isEditing) alpha = translationRecess() },
    ) {
        Box(
            modifier = Modifier
                .width(laneWidth)
                .fillMaxHeight()
                .then(
                    if (isEditing && onDelete != null) {
                        Modifier.quietClickable(
                            role = Role.Button,
                            onClick = onDelete,
                        )
                    } else {
                        Modifier
                    },
                )
                .semantics { if (isEditing) contentDescription = "Delete this annotation" },
        ) {
            // The rule: a stroke down the annotation's left edge, marking the
            // block the way a scribe rules the margin beside a gloss.
            Canvas(Modifier.fillMaxSize()) {
                val ruleAlpha = (1f - editing) * ANNOTATION_MARK_ALPHA
                if (ruleAlpha > 0.01f) {
                    val x = ANNOTATION_RULE_WIDTH.toPx() / 2f
                    drawLine(
                        color = markInk.copy(alpha = ruleAlpha),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = ANNOTATION_RULE_WIDTH.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                // The delete mark follows the last writing line, whose bottom
                // the focus engine keeps parked just above the keyboard.
                if (editing > 0.01f) {
                    val arm = 5.dp.toPx()
                    val cx = size.width / 2f
                    val cy = size.height - noteStyle.lineHeight.toPx() / 2f
                    val stroke = 1.8.dp.toPx()
                    val color = markInk.copy(alpha = editing * ANNOTATION_MARK_ALPHA)
                    drawLine(
                        color,
                        Offset(cx - arm, cy - arm),
                        Offset(cx + arm, cy + arm),
                        stroke,
                        StrokeCap.Round,
                    )
                    drawLine(
                        color,
                        Offset(cx + arm, cy - arm),
                        Offset(cx - arm, cy + arm),
                        stroke,
                        StrokeCap.Round,
                    )
                }
            }
        }
        Spacer(Modifier.width(ANNOTATION_RULE_GAP))
        if (isEditing) {
            BasicTextField(
                state = fieldState,
                textStyle = noteStyle.copy(color = noteInk.copy(alpha = VERSE_ANNOTATION_INK_ALPHA)),
                cursorBrush = SolidColor(markInk),
                // Notes wrap freely, but the keyboard's Done key is the reader's
                // way out — the page itself still offers no Save button.
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { focusManager.clearFocus() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            everFocused = true
                            // Re-assert end caret on focus: the IME can reset
                            // selection when it attaches after requestFocus().
                            if (fieldState.selection != TextRange(fieldState.text.length)) {
                                fieldState.edit { placeCursorAtEnd() }
                            }
                        } else if (everFocused) {
                            // Edits reach the draft asynchronously; hand over the
                            // final text before committing so a Done pressed
                            // right after the last keystroke cannot lose it.
                            onAnnotationChange?.invoke(fieldState.text.toString())
                            onEditDone()
                        }
                    },
                decorator = { field ->
                    Box {
                        if (fieldState.text.isEmpty()) {
                            Text(
                                "Write a note…",
                                style = noteStyle,
                                color = noteInk.copy(alpha = 0.42f),
                            )
                        }
                        field()
                    }
                },
            )
        } else {
            Text(
                text = text,
                style = noteStyle,
                color = noteInk.copy(alpha = VERSE_ANNOTATION_INK_ALPHA),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onStartEdit != null) {
                            Modifier.quietClickable(onClick = onStartEdit)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

/**
 * One ayah on the sheet. In Arabic mode the words flow right-to-left with the
 * English gloss beneath each word; in English mode the gloss itself becomes
 * the lyric line, flowing left-to-right. Either way the letters fade in and
 * out with the recitation — no blocks, no backgrounds.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AyahBlock(
    ayah: Ayah,
    readingMode: ReadingMode,
    activeWord: ActiveWord?,
    playbackSpeed: Float,
    isActiveAyah: Boolean,
    dimmed: Boolean,
    fontScale: Float,
    showGloss: Boolean,
    showTransliteration: Boolean,
    showTranslation: Boolean,
    verseNumberScript: VerseNumberScript = VerseNumberScript.ARABIC,
    /** The reader's active word while it is the closing word of the verse before this one
     * and the reciter joins the two ([ActiveWord.runsOnFrom]); else null. */
    closingWord: ActiveWord? = null,
    searchQuery: String? = null,
    /** Word positions the in-surah search marks in this verse ([InSurahSearch]). */
    searchMarks: Set<Int> = emptySet(),
    /** 1-based word to orange-flash (home search hit); null = no flash. */
    flashWordPosition: Int? = null,
    /** All word positions that flash together for a multi-term result. */
    flashWordPositions: Set<Int> = emptySet(),
    /** True while this search result temporarily recesses the surrounding chapter ink. */
    searchFocusActive: Boolean = false,
    /** Exact canonical-translation term used when [flashWordPosition] is zero. */
    searchFlashText: String? = null,
    keepActiveWordInView: Boolean = false,
    /** LazyColumn layout coords — used to map the active word into viewport
     * space for word-band follow. */
    listCoordinates: () -> LayoutCoordinates? = { null },
    /** Hands a live word-bounds measure to the focus controller. */
    onKeepWordInView: OnKeepWordInView? = null,
    /** Hands the editing note's live bounds to the focus controller. */
    onKeepAnnotationInView: OnKeepAnnotationInView? = null,
    /** Bookmark ribbon lives in this block's outer margin (opposite the
     * ayah selector). Null hides the ribbon entirely. While gathering, only
     * saved ribbons stay, inert; [gatherOrdinal] takes the other margin. */
    bookmarkSide: AyahSelectorSide? = null,
    bookmarked: Boolean = false,
    placeMarked: Boolean = false,
    placeUnfurlSignal: Int = 0,
    onPlaceUnfurlConsumed: (Int) -> Unit = {},
    bookmarkChromeAlpha: () -> Float = { 1f },
    bookmarkInteractive: Boolean = true,
    onToggleBookmark: (() -> Boolean)? = null,
    /** Reports the live ribbon's screen position to a contextual reader overlay. */
    onBookmarkRibbonPositioned: ((LayoutCoordinates) -> Unit)? = null,
    /**
     * 1-based gather ordinal drawn in the outer margin (Western digits).
     * Non-null only while gather mode has this verse selected.
     */
    gatherOrdinal: Int? = null,
    /** When true, the whole verse block toggles selection, not only its ink. */
    gathering: Boolean = false,
    onAyahMarkClick: (() -> Unit)? = null,
    /** Holding `﴿N﴾` until its shamsa fills — the gather entry. Null while
     * gathering (taps own the mode then) or where the verse cannot be shared. */
    onAyahMarkHold: (() -> Unit)? = null,
    onWordClick: ((Word) -> Unit)?,
    onWordLongClick: ((Word) -> Unit)? = null,
    onAyahClick: () -> Unit,
    /** Text to display: the saved note when idle, the in-progress draft while editing. */
    annotationText: String? = null,
    /** True while the reader is composing a note on this specific verse. */
    isEditingAnnotation: Boolean = false,
    /** Called with each keystroke to update the draft in the caller. */
    onAnnotationChange: ((String) -> Unit)? = null,
    /** Called when the editor loses focus — caller should commit and clear edit state. */
    onAnnotationEditDone: (() -> Unit)? = null,
    /** Opens the editor from a saved ribbon hold or a settled note tap. */
    onEditAnnotation: (() -> Unit)? = null,
    /** True while recitation is running: annotations leave the page entirely, the
     * same rule the ribbon and rail marks follow. */
    annotationsHidden: Boolean = false,
    /** True while a voice is actually reciting this reader's chapter. The
     * wet-ink glint dries when it goes false, so a word left paused does not
     * keep the sheen of a word laid a second ago. */
    reciting: Boolean = true,
    /** Clears this verse's annotation from the delete mark in the editor. */
    onAnnotationDelete: (() -> Unit)? = null,
    /** True while *another* verse is being annotated: this one recedes so the
     * page holds only the verse being written on. */
    recededForAnnotationEdit: Boolean = false,
) {
    val searchTargets = remember(flashWordPosition, flashWordPositions) {
        flashWordPositions + listOfNotNull(flashWordPosition?.takeIf { it > 0 })
    }
    val searchTargetAyah = flashWordPosition != null
    fun hits(word: Word) = word.position in searchMarks
    // Non-active ayahs recede while another is being recited. Dim is applied
    // at the word level (Upcoming ink / paper cover) in every mode so ayah
    // handoff does not brighten the verse — block alpha stays at 1 except
    // while writing on a verse. The ayah selector never fades the page; its
    // own edge wash puts clean paper under its labels and leaves the rest of
    // the sheet inked (DESIGN "The rail").
    val blockAlpha = animateFloatAsState(
        // Writing on a verse quiets the rest of the sheet so the page is
        // only the verse being annotated and the hand writing on it.
        targetValue = if (recededForAnnotationEdit) 0.14f else 1f,
        animationSpec = tween(ANNOTATION_FADE_MS),
        label = "ayahAlpha",
    )

    // Remember lyric ownership so only the verse we are leaving fades down.
    // A future verse mounts directly at Upcoming ink and can never flash full.
    var hasOwnedInk by remember(ayah.surahId, ayah.number) {
        mutableStateOf(isActiveAyah || activeWord != null)
    }
    // A verse that has already shown full ink — the page at rest before play —
    // fades back under Upcoming paper with the chrome. One that has only ever
    // waited keeps that floor from its first frame.
    var hasFullInk by remember(ayah.surahId, ayah.number) { mutableStateOf(!dimmed) }
    // Every theme: Nightfall and Royal Green once snapped the outgoing shaped
    // verse to the floor while Paper eased it over [InkEngine.INK_DEPARTURE_MS].
    val softHandoff = dimmed && (hasOwnedInk || hasFullInk)
    // The verse just recited, dimming as the next begins. It fades at the slow
    // pace of ink leaving, not the chrome's: a verse that only ever waited
    // keeps the chrome pace when play starts.
    val leavingVerse = dimmed && hasOwnedInk
    SideEffect {
        if (isActiveAyah || activeWord != null) hasOwnedInk = true
        if (!dimmed) hasFullInk = true
    }

    // English Scroll has one owner for where its ink is and which gloss is
    // active: its verse clock (EnglishScrollPerformance). Everything below
    // reads the active word it returns; Arabic modes keep the voiced word.
    val english = if (readingMode == ReadingMode.ENGLISH_ONLY) rememberEnglishScrollPerformance(ayah, activeWord) else null
    val activeWord = if (english != null) english.activeWord else activeWord
    val englishClock = english?.clock

    RequestTarjiPulseLines(ayah, isActiveAyah)
    // The active word's wash and its carry-ins, shared with the mushaf
    // (rememberAyahInkPack). English Scroll's words lend no short-word lead.
    val wash = rememberAyahWordWash(
        ayah = ayah,
        activeWord = activeWord,
        playbackSpeed = playbackSpeed,
        isActiveAyah = isActiveAyah,
        dimmed = dimmed,
        shortWordLeads = readingMode != ReadingMode.ENGLISH_ONLY,
        // Joined Arabic letters: the English has none to carry over.
        arrival = if (readingMode == ReadingMode.ENGLISH_ONLY) null else rememberVerseArrival(ayah, closingWord, activeWord),
        holdsLetters = readingMode != ReadingMode.ENGLISH_ONLY,
    )

    // One motion owner for every renderer; no text branch creates its own
    // clock or lifecycle state.
    val motions = rememberInkMotions(
        words = ayah.words,
        inks = wash.inks,
        rewind = rememberAyahRewind(ayah, wash, activeWord, english?.glossLetters),
        // English without its verse clock yet (a verse's first frame): the plain
        // eased window, holding at a real pause (EnglishRevealTiming).
        activeSweepMs = when {
            readingMode == ReadingMode.ENGLISH_ONLY && englishClock == null ->
                englishRevealDurationMs(wash.sweepMs, activeWord?.spokenMs, playbackSpeed)
            readingMode == ReadingMode.ENGLISH_ONLY -> wash.sweepMs
            // Arabic ink: short words bloom at the reciter's letter pace,
            // borrowing from the word before when they can.
            else -> InkEngine.visualSweepMs(
                wash.sweepMs,
                ayah.words.getOrNull(wash.activeIndex)?.arabic,
                paced = wash.pacing != null,
                ledIn = wash.incomingLeadReach > 0f,
                lending = wash.outgoingLead,
            )
        },
        activeRepeatDwellMs = if (readingMode == ReadingMode.ENGLISH_ONLY && englishClock == null) {
            englishRevealDurationMs(wash.repeatDwellMs, activeWord?.spokenMs, playbackSpeed)
        } else wash.repeatDwellMs,
        // English has no Arabic letter-pacing paint, but shares every other
        // lifecycle rule and the same low-level shaped bloom primitive.
        pacing = wash.pacing.takeUnless { readingMode == ReadingMode.ENGLISH_ONLY },
        said = wash.said,
        activeVoicedSweepMs = if (readingMode == ReadingMode.ENGLISH_ONLY && englishClock == null) {
            englishRevealDurationMs(wash.sweepMs, activeWord?.spokenMs, playbackSpeed)
        } else wash.sweepMs,
        englishClock = englishClock,
        activeRevealStart = wash.activeRevealStart.takeUnless {
            readingMode == ReadingMode.ENGLISH_ONLY
        } ?: 0f,
        waslPrefixes = if (readingMode == ReadingMode.ENGLISH_ONLY) {
            List(ayah.words.size) { null }
        } else wash.waslPrefixes,
        activation = wash.activation,
        activeWordStartMs = wash.activeWordStartMs,
        verse = ayah,
        sequentialSweeps = readingMode == ReadingMode.ENGLISH_ONLY,
        animateLyricInk =
            readingMode == ReadingMode.ARABIC_ENGLISH && showGloss,
        leavingVerse = leavingVerse,
        wetInk = reciting,
        activeWord = activeWord,
        playbackSpeed = playbackSpeed,
    )
    val searchHitWash = rememberSearchHitWash(
        searchTargets.hashCode().takeIf { searchTargets.isNotEmpty() } ?: flashWordPosition,
    )
    val translationFlashRanges = remember(ayah.translation, searchFlashText, flashWordPosition) {
        if (flashWordPosition == 0) {
            SearchHitFlash.textRanges(ayah.translation, searchFlashText)
        } else {
            emptyList()
        }
    }
    var translationLayout by remember(ayah.surahId, ayah.number) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    val searchInk = LocalQuranAccents.current.repeatInk
    val searchPaper = MaterialTheme.colorScheme.background
    val searchBackgroundAlpha = animateFloatAsState(
        targetValue = if (searchFocusActive) SearchHitFlash.BACKGROUND_ALPHA else 1f,
        animationSpec = tween(SearchHitFlash.FOCUS_FADE_MS, easing = FastOutSlowInEasing),
        label = "searchBackgroundAlpha",
    )
    // Arabic-only uses this ayah-level paper cover. Owning its clock here
    // keeps the shaped renderer paint-only.
    val recessCover = animateFloatAsState(
        // Keep the correct cover warm in every mode so switching into shaped
        // Hafs while recessed cannot start from a full-ink frame.
        targetValue = if (dimmed) {
            1f - InkEngine.State.Upcoming.inkAlpha()
        } else {
            0f
        },
        animationSpec = tween(
            InkEngine.fadeMs(InkEngine.tuning.recessMs, leavingVerse),
            easing = FastOutSlowInEasing,
        ),
        label = "recessCover",
    )

    // Shared across gloss, English, and Arabic-only: mark sits at upcoming
    // ink while recessed, then fades up to full when this verse is in focus.
    val ayahMarkAlpha = rememberAyahMarkAlpha(focused = !dimmed, leaving = leavingVerse)
    // Translation recess matches word ink. Animate a 0..1 multiplier read
    // only in graphicsLayer — never in composition (docs/PERFORMANCE.md).
    val translationRecess = animateFloatAsState(
        targetValue = if (dimmed) InkEngine.State.Upcoming.inkAlpha() else 1f,
        animationSpec = tween(
            InkEngine.fadeMs(InkEngine.tuning.inkFadeMs, leavingVerse),
            easing = FastOutSlowInEasing,
        ),
        label = "translationRecess",
    )

    // The ribbon is part of the verse block itself — same Box, same height —
    // so it never "follows" from a floating overlay. Text keeps the existing
    // horizontal inset; the ribbon sits in the outer margin opposite the
    // ayah selector.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = blockAlpha.value }
            .inkSpotHighlight(
                selected = gatherOrdinal != null,
                seed = ayah.surahId * 1_000 + ayah.number,
                color = LocalQuranAccents.current.gold.copy(alpha = 0.26f),
                fillBox = true,
                durationMillis = 250,
                // InkExpandEasing lands 71% through the soak by 20% of its
                // clock. This surface needs the full requested spread time.
                easing = LinearEasing,
            )
            // The shaped text owns word-precise reading taps. Once gathering,
            // the whole verse block is the target — including its paper around
            // the ink — as the gather contract promises.
            .then(
                if (gathering) Modifier.quietClickable(onClick = onAyahClick) else Modifier,
            )
            .drawWithContent {
                drawContent()
                if (!searchTargetAyah) {
                    drawRect(searchPaper, alpha = 1f - searchBackgroundAlpha.value)
                }
            },
    ) {
        val wordTiles = readingMode == ReadingMode.ARABIC_ENGLISH && showGloss
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    // Extra room on the bookmark ribbon's side so its tip
                    // doesn't crowd the verse text.
                    ScrollGrid.column(
                        top = ScrollGrid.VERSE_PAD,
                        bottom = ScrollGrid.VERSE_PAD,
                    ),
                )
                // A shaped verse whose words all rest, some of them faded,
                // draws its covers and fades through offscreen layers that
                // would be re-rendered every frame. Word tiles cache
                // themselves instead (nesting would only double the memory).
                .cachedWhileStill { !wordTiles && !searchTargetAyah && motions.restsFadedAsVerse() },
        ) {
            val useArabicIndicDigits = verseNumberScript == VerseNumberScript.ARABIC
            if (readingMode == ReadingMode.ENGLISH_ONLY) {
                ResponsiveEnglishAyah(
                    ayah = ayah,
                    motions = motions,
                    // Shaped English has no per-word alpha layer: it uses the
                    // same ayah cover that shaped Hafs uses.
                    recessCover = { recessCover.value },
                    softHandoff = softHandoff,
                    keepUnreadFloor = hasOwnedInk,
                    markAlpha = { ayahMarkAlpha.value },
                    fontScale = fontScale,
                    searchMarks = searchMarks,
                    flashWordPositions = searchTargets,
                    searchHitWash = searchHitWash,
                    searchFocusPositions = searchTargets.takeIf { searchTargetAyah },
                    searchBackgroundAlpha = { searchBackgroundAlpha.value },
                    keepActiveWordInView = keepActiveWordInView,
                    listCoordinates = listCoordinates,
                    onKeepWordInView = onKeepWordInView,
                    onAyahClick = onAyahClick,
                    onWordClick = onWordClick,
                    onWordLongClick = onWordLongClick,
                    onMarkClick = onAyahMarkClick,
                    useArabicIndicDigits = useArabicIndicDigits,
                    onMarkHold = onAyahMarkHold,
                )
            } else if (readingMode == ReadingMode.ARABIC_ENGLISH && showGloss) {
                // Hoisted so this verse can warm the next words' paper ink fields.
                val paperNodes = remember(ayah.surahId, ayah.number, ayah.words.size) {
                    List(ayah.words.size) { index ->
                        PaperInkNode(paperInkPlacement(ayah.surahId, ayah.number, ayah.words[index].position))
                    }
                }
                WarmPaperInkAhead(motions, paperNodes)
                val glossesPending = LocalContentSyncing.current.value && ayah.words.any {
                    it.translation.isBlank() || (showTransliteration && it.transliteration.isBlank())
                }
                val glossGhostPhase = if (glossesPending) rememberGlossGhostPhase() else null
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hangTileAir(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val wordTile: @Composable (Int) -> Unit = { index ->
                            val word = ayah.words[index]
                            val motion = motions[index]
                            val paperNode = paperNodes[index]
                            val flashing = word.position in searchTargets
                            WordUnit(
                                word = word,
                                motion = motion,
                                fontScale = fontScale,
                                showGloss = showGloss,
                                showTransliteration = showTransliteration,
                                searchHit = hits(word),
                                keepInView = keepActiveWordInView && motion.isActive,
                                listCoordinates = listCoordinates,
                                onKeepWordInView = onKeepWordInView,
                                onClick = onWordClick?.let { handler -> { handler(word) } },
                                onLongClick = onWordLongClick?.let { handler -> { handler(word) } },
                                searchHitWash = searchHitWash.takeIf { flashing },
                                recessedForSearch = searchTargetAyah && !flashing,
                                searchBackgroundAlpha = { searchBackgroundAlpha.value },
                                paperNode = paperNode,
                                glossGhostPhase = glossGhostPhase,
                            )
                        }
                        for (index in 0 until ayah.words.lastIndex) wordTile(index)
                        // The last word and the mark are one flow item — the
                        // tile row's no-break space — so the mark can never be
                        // left alone at the head of a row.
                        Row {
                            if (ayah.words.isNotEmpty()) wordTile(ayah.words.lastIndex)
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    cachedAlpha(ayahMarkAlpha.value * if (searchTargetAyah) {
                                        searchBackgroundAlpha.value
                                    } else {
                                        1f
                                    })
                                },
                            ) {
                                ArabicAyahNumberUnit(
                                    ayah.number,
                                    fontScale,
                                    useArabicIndicDigits = useArabicIndicDigits,
                                    onHold = onAyahMarkHold,
                                    onClick = onAyahMarkClick,
                                )
                            }
                        }
                    }
                }
            } else {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ResponsiveHafsAyah(
                        ayah = ayah,
                        motions = motions,
                        // Same faint cover while another ayah is playing, so
                        // landing on this verse does not change unread ink.
                        recessCover = recessCover,
                        softHandoff = softHandoff,
                        keepUnreadFloor = hasOwnedInk,
                        markAlpha = { ayahMarkAlpha.value },
                        fontSize = ArabicWordStyle.fontSize * fontScale * ARABIC_ONLY_HAFS_FONT_MULTIPLIER,
                        searchMarks = searchMarks,
                        flashWordPositions = searchTargets,
                        searchHitWash = searchHitWash,
                        searchFocusPositions = searchTargets.takeIf { searchTargetAyah },
                        searchBackgroundAlpha = { searchBackgroundAlpha.value },
                        useArabicIndicDigits = useArabicIndicDigits,
                        keepActiveWordInView = keepActiveWordInView,
                        listCoordinates = listCoordinates,
                        onKeepWordInView = onKeepWordInView,
                        onAyahClick = onAyahClick,
                        onWordClick = onWordClick?.let { handler -> { word -> handler(word) } },
                        onWordLongClick = onWordLongClick?.let { handler -> { word -> handler(word) } },
                        onMarkClick = onAyahMarkClick,
                        onMarkHold = onAyahMarkHold,
                    )
                }
            }
            if (showTranslation && readingMode == ReadingMode.ARABIC_ENGLISH) {
                Spacer(Modifier.height(ScrollGrid.VOICE_GAP))
                // Block alpha stays 1 while recessed (word-level dim); the
                // translation still needs to recede with the verse.
                Text(
                    text = highlightMatches(
                        text = ayah.translation,
                        query = searchQuery,
                        mark = searchInk,
                        ink = QuranTheme.ink.secondary,
                    ),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = TranslationFontFamily,
                        fontSize = MaterialTheme.typography.bodyLarge.fontSize * (0.9f + 0.1f * fontScale),
                        // 17/26 at every size: leading follows the type.
                        lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * (0.9f + 0.1f * fontScale),
                    ),
                    color = QuranTheme.ink.secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = translationRecess.value * if (
                                searchTargetAyah && flashWordPosition != 0
                            ) {
                                searchBackgroundAlpha.value
                            } else {
                                1f
                            }
                        }
                        .shapedWordBloom(
                            blooms = {
                                if (searchHitWash.alpha.value <= 0f) {
                                    emptyList()
                                } else {
                                    translationFlashRanges.map { range ->
                                        ShapedWordBloom.ColorReveal(
                                            range = range,
                                            progress = 1f,
                                            color = searchInk,
                                            layerAlpha = searchHitWash.alpha.value,
                                            colorAlpha = InkEngine.tuning.repeatInkAlpha,
                                            glowAlpha = SearchHitFlash.EMPHASIS_GLOW_ALPHA,
                                            glowRadius = SearchHitFlash.EMPHASIS_GLOW_RADIUS,
                                        )
                                    }
                                }
                            },
                            layout = { translationLayout },
                            rtl = false,
                        )
                        .quietClickable(onClick = onAyahClick),
                    onTextLayout = { translationLayout = it },
                )
            }
            // Reciting clears annotation off the sheet so only scripture is
            // left under the voice; it grows back when the voice stops.
            // Editing always wins — writing in progress never vanishes because
            // playback happened to start.
            AnimatedVisibility(
                visible = bookmarked &&
                    (isEditingAnnotation || annotationText != null) &&
                    (isEditingAnnotation || !annotationsHidden),
                enter = fadeIn(tween(ANNOTATION_FADE_MS)) +
                    expandVertically(tween(ANNOTATION_FADE_MS)),
                exit = fadeOut(tween(ANNOTATION_FADE_MS)) +
                    shrinkVertically(tween(ANNOTATION_FADE_MS)),
            ) {
                Column {
                    // The note is a different voice, so it earns at least the
                    // air the translation takes from the Arabic above it.
                    Spacer(Modifier.height(ScrollGrid.VOICE_GAP))
                    VerseAnnotationField(
                        text = annotationText ?: "",
                        isEditing = isEditingAnnotation,
                        fontScale = fontScale,
                        translationRecess = { translationRecess.value },
                        onAnnotationChange = onAnnotationChange,
                        onEditDone = { onAnnotationEditDone?.invoke() },
                        // Gathering, the note is part of the verse's tap target.
                        onStartEdit = if (gathering) onAyahClick else onEditAnnotation,
                        onDelete = onAnnotationDelete,
                        listCoordinates = listCoordinates,
                        onKeepInView = onKeepAnnotationInView,
                    )
                }
            }
            // Whitespace is the divider.
            Spacer(
                Modifier.height(
                    if (readingMode == ReadingMode.ENGLISH_ONLY) {
                        ScrollGrid.VERSE_GAP_ENGLISH
                    } else {
                        ScrollGrid.VERSE_GAP
                    },
                ),
            )
        }

        if (gatherOrdinal != null && bookmarkSide != null) {
            // In the margin facing the ribbon, so neither gives way to the other.
            val onLeft = bookmarkSide == AyahSelectorSide.RIGHT
            Box(Modifier.matchParentSize()) {
                GatherOrdinalMark(
                    ordinal = gatherOrdinal,
                    chromeAlpha = bookmarkChromeAlpha,
                    onClick = onAyahMarkClick,
                    modifier = Modifier
                        .align(
                            if (onLeft) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight,
                        )
                        .absolutePadding(
                            left = if (onLeft) GatherOrdinalSoakInset else 0.dp,
                            right = if (onLeft) 0.dp else GatherOrdinalSoakInset,
                            top = GatherOrdinalSoakInset,
                        )
                        .fillMaxHeight(),
                )
            }
        }

        if (bookmarkSide != null && onToggleBookmark != null && (!gathering || bookmarked)) {
            // matchParentSize (not fillMaxHeight): the ayah Box is wrap-content,
            // so fillMaxHeight would measure to 0 and the ribbon would vanish.
            // This sizes to the Column after layout, keeping the ribbon in-block.
            Box(Modifier.matchParentSize()) {
                VerseBookmarkRibbon(
                    bookmarked = bookmarked,
                    placeMarked = placeMarked && !gathering,
                    placeUnfurlSignal = placeUnfurlSignal,
                    onPlaceUnfurlConsumed = onPlaceUnfurlConsumed,
                    reservePlaceLane = true,
                    topInset = ScrollGrid.RIBBON_TIP,
                    side = bookmarkSide,
                    chromeAlpha = bookmarkChromeAlpha,
                    interactive = bookmarkInteractive,
                    onToggle = onToggleBookmark,
                    onLongClick = if (bookmarked) onEditAnnotation else null,
                    modifier = Modifier
                        .align(
                            if (bookmarkSide == AyahSelectorSide.RIGHT) {
                                AbsoluteAlignment.TopRight
                            } else {
                                AbsoluteAlignment.TopLeft
                            },
                        )
                        .fillMaxHeight()
                        .then(
                            if (onBookmarkRibbonPositioned != null) {
                                Modifier.onGloballyPositioned(onBookmarkRibbonPositioned)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

/**
 * Western gather ordinal in the gold soak's top corner, in the 38 dp
 * margin facing the bookmark ribbon. A tight ink-brush circle holds the
 * digit. The slot never enters the Hafs. Ink, not gold.
 */
@Composable
private fun GatherOrdinalMark(
    ordinal: Int,
    chromeAlpha: () -> Float,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val circle = rememberInkBrushCircle(
        selectedKey = ordinal,
        params = brushCircleParams(BrushCircleStyle.BASELINE).copy(
            padXDp = 3f,
            padYDp = 2f,
            bow = 2f,
        ),
    )
    Box(
        modifier = modifier
            .width(GatherOrdinalSlotWidth)
            .graphicsLayer { alpha = chromeAlpha() }
            .then(
                if (onClick != null) {
                    Modifier.quietClickable(onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .inkBrushCircleMark(circle, ordinal),
        ) {
            Text(
                text = ordinal.toString(),
                color = QuranTheme.ink.body,
                style = TextStyle(
                    fontFamily = SerifFontFamily,
                    fontSize = GatherOrdinalSp.sp,
                    lineHeight = GatherOrdinalSp.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = liningFigures(null),
                    textMotion = BookTextMotion,
                    textAlign = TextAlign.Center,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both,
                    ),
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .inkBrushCircleTarget(circle, ordinal)
                    .padding(horizontal = 1.dp)
                    .wrapContentWidth(unbounded = true)
                    .wrapContentHeight(unbounded = true),
            )
        }
    }
}

/**
 * Shared chapter opening — the weave, medallion, and title used by both the
 * real [SurahHeader] and the end-of-chapter invitation so a continuous advance
 * can hand one off as the other without a pattern or type flash.
 *
 * [rosetteScale] is paint-only (graphicsLayer) so invitation polish never
 * thrash layout height during a scroll handoff.
 *
 * Handoff layers are split so a flyer↔header crossfade can keep **one**
 * constant-strength weave and medallion (both double if stacked) while only
 * the titles use complementary alphas that sum to 1.
 */
@Composable
fun ChapterOpening(
    chapterNumber: Int,
    nameArabic: String,
    nameTransliteration: String,
    nameTranslation: String,
    revelationPlace: String,
    ayahCount: Int,
    sheen: State<Float>,
    modifier: Modifier = Modifier,
    /** Tighter bottom when a basmalah block follows (real header only). */
    compactBottom: Boolean = surahOpensWithBasmalahPreface(chapterNumber),
    rosetteScale: Float = 1f,
    rosetteAlpha: Float = 1f,
    /** When false, layout is unchanged but the Hankin field is not painted. */
    showFieldWeave: Boolean = true,
    /**
     * When false, medallion slot is kept (same height) but not painted — used
     * so only one full-strength rosette exists during a handoff crossfade.
     */
    showRosette: Boolean = true,
    /** Opacity of titles only — not the field weave or medallion. */
    contentAlpha: Float = 1f,
) {
    val accents = LocalQuranAccents.current
    val weaveFade = MaterialTheme.colorScheme.background
    // Paper carries its header line work a tenth stronger than the dark sheets.
    val weaveLift = if (weaveFade.luminance() > 0.5f) PAPER_WEAVE_LIFT else 1f
    val ornament = remember(chapterNumber, ayahCount) {
        generateChapterOrnament(chapterOrnamentSeed(chapterNumber, ayahCount))
    }
    val scale = rosetteScale.coerceIn(0.5f, 1.2f)
    val titles = contentAlpha.coerceIn(0f, 1f)
    // Weave + medallion are full-strength when owned; only titles take contentAlpha.
    Box(modifier = modifier.fillMaxWidth()) {
        if (showFieldWeave) {
            Box(
                Modifier
                    .matchParentSize()
                    .generatedFieldWeave(
                        field = ornament.field,
                        ink = QuranTheme.ink.wash.let { it.copy(alpha = it.alpha * 0.675f * weaveLift) },
                        embossLight = accents.embossLight.copy(alpha = 0.03375f * weaveLift),
                    )
                    .verticalFadingEdges(color = weaveFade, top = 40.dp, bottom = 32.dp),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = ScrollGrid.OPENING_HEAD,
                    bottom = if (compactBottom) {
                        ScrollGrid.OPENING_FOOT_BEFORE_BASMALAH
                    } else {
                        ScrollGrid.OPENING_FOOT
                    },
                    start = ScrollGrid.MARGIN,
                    end = ScrollGrid.MARGIN,
                ),
        ) {
            // Always reserve the rosette slot so handoff layout doesn't jump when
            // ownership moves from flyer → settled header.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(ScrollGrid.ROSETTE),
            ) {
                if (showRosette) {
                    GeneratedChapterRosette(
                        spec = ornament.rosette,
                        size = ScrollGrid.ROSETTE,
                        brightGold = accents.goldBright,
                        deepGold = accents.goldDeep,
                        embossDark = accents.embossDark,
                        embossLight = accents.embossLight,
                        sheen = sheen,
                        modifier = Modifier.graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = rosetteAlpha.coerceIn(0f, 1f)
                        },
                    )
                }
            }
            Spacer(Modifier.height(ScrollGrid.ROSETTE_TO_TITLE))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { alpha = titles },
            ) {
                Text(
                    text = "سُورَةُ $nameArabic",
                    style = ArabicTitleStyle,
                    fontSize = 32.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(ScrollGrid.TITLE_TO_SUBTITLE))
                Text(
                    text = "$nameTransliteration · $nameTranslation",
                    style = MaterialTheme.typography.titleMedium,
                    color = QuranTheme.ink.tertiary,
                )
                Spacer(Modifier.height(ScrollGrid.SUBTITLE_TO_META))
                Text(
                    text = "Chapter $chapterNumber · ${revelationPlace.replaceFirstChar { it.uppercase() }} · $ayahCount ayahs",
                    style = MaterialTheme.typography.labelMedium,
                    color = QuranTheme.ink.quiet,
                )
            }
        }
    }
}

/**
 * Surah opening: quiet centered typography over a whisper-faint embossed
 * star-and-cross weave, crowned by a gilded eight-fold rosette whose sheen
 * shifts with the page ([sheen] is read at draw time only). The chapter-opening
 * basmalah (when present) is a separate list item beneath this header so the
 * focus engine can home onto it independently — see [BasmalahBlock].
 */
@Composable
fun SurahHeader(
    chapterNumber: Int,
    nameArabic: String,
    nameTransliteration: String,
    nameTranslation: String,
    revelationPlace: String,
    ayahCount: Int,
    sheen: State<Float>,
) {
    ChapterOpening(
        chapterNumber = chapterNumber,
        nameArabic = nameArabic,
        nameTransliteration = nameTransliteration,
        nameTranslation = nameTranslation,
        revelationPlace = revelationPlace,
        ayahCount = ayahCount,
        sheen = sheen,
    )
}

/**
 * Chapter-opening basmalah as its own LazyColumn item — the focus engine's
 * target while the lead-in clip plays ([BASMALAH_PLAYLIST_AYAH]). Kept separate
 * from [SurahHeader] so placement, lyric-follow, and return-to-verse use the
 * calligraphy's own geometry (same path as any verse), not the taller title block.
 */
@Composable
fun BasmalahBlock(
    active: Boolean,
    dimmed: Boolean,
    fontScale: Float,
    washProgress: StateFlow<Float?>? = null,
    onClick: (() -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ScrollGrid.MARGIN,
                end = ScrollGrid.MARGIN,
                top = ScrollGrid.BASMALAH_HEAD,
                bottom = ScrollGrid.BASMALAH_FOOT,
            ),
    ) {
        BasmalahCalligraphy(
            active = active,
            dimmed = dimmed,
            fontScale = fontScale,
            washProgress = washProgress,
            onClick = onClick,
        )
    }
}

/**
 * The surah name as it reappears in the top bar once the opening header has
 * scrolled off the page: the chapter's own medallion in miniature, the name
 * beneath it and the transliteration whispered under that — the header's
 * vertical centre line, shrunk to a bar. [sheen] keeps the gold lit in step
 * with the header rosette; [ayahCount] seeds the same generated medallion the
 * header draws, so the one that scrolled away is the one that arrives.
 */
@Composable
fun OrnateSurahTitle(
    chapterNumber: Int,
    nameArabic: String,
    nameTransliteration: String,
    ayahCount: Int,
    sheen: State<Float>,
    modifier: Modifier = Modifier,
) {
    val accents = LocalQuranAccents.current
    val ornament = remember(chapterNumber, ayahCount) {
        generateChapterOrnament(chapterOrnamentSeed(chapterNumber, ayahCount))
    }
    // As wide as its ink: the bar centres it on the screen, and moves it off
    // that line only as far as a long name needs to clear the buttons.
    BoxWithConstraints(modifier) {
        val arabicFontSize = if (maxWidth < 150.dp) 17.sp else 18.sp
        val transliterationSpacing = when {
            maxWidth >= 200.dp -> CAPS_TRACKING
            maxWidth >= 150.dp -> 1.2.sp
            else -> 0.8.sp
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GeneratedChapterRosette(
                spec = ornament.rosette,
                size = TOP_BAR_ROSETTE,
                brightGold = accents.goldBright,
                deepGold = accents.goldDeep,
                embossDark = accents.embossDark,
                embossLight = accents.embossLight,
                sheen = sheen,
                stroke = TOP_BAR_ROSETTE_STROKE,
            )
            Text(
                text = "سُورَةُ $nameArabic",
                style = ArabicTitleStyle.copy(
                    lineHeight = arabicFontSize,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.None,
                    ),
                ),
                fontSize = arabicFontSize,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 2.dp)
                    // Hafs' line box leaves air under the descenders; hand it to
                    // the line beneath, so the caps line sits close to the name
                    // and keeps its own paper below, away from the text
                    // scrolling under the bar.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val trim = TOP_BAR_NAME_TRIM.roundToPx()
                        layout(placeable.width, placeable.height - trim) {
                            placeable.place(0, 0)
                        }
                    },
            )
            // Size before forCaps, which sets Junicode's small caps a step up.
            val capsStyle = MaterialTheme.typography.labelSmall.copy(
                fontSize = CAPS_LABEL_SIZE,
                letterSpacing = transliterationSpacing,
            ).forCaps()
            Text(
                text = "$chapterNumber · ${nameTransliteration.uppercase()}",
                style = capsStyle,
                color = QuranTheme.ink.quiet,
                textAlign = TextAlign.Center,
                maxLines = 1,
                // Between the back chevron and the search glass a long name at
                // a large text size is set down, not cut to "AL-FATIH…".
                autoSize = fitOneLine(capsStyle.fontSize),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(bottom = TOP_BAR_NAME_TRIM),
            )
        }
    }
}

/** Paper's chapter-header weave, relative to the dark sheets' strength. */
private const val PAPER_WEAVE_LIFT = 1.1f

/** Air under the name's descenders handed to the paper below the caps line. */
private val TOP_BAR_NAME_TRIM = 5.dp

/** The header medallion's little sibling in the top bar. */
private val TOP_BAR_ROSETTE = 18.dp

/** Hairline for that size: the header's 1 dp strokes fill it in solid. */
private val TOP_BAR_ROSETTE_STROKE = 0.45.dp

/**
 * Subtle page break: [PageNumberScript.BOTH] places Western and Arabic-Indic
 * figures at opposite ends of a thin gold line. A single script centres that
 * figure between equal rules.
 */
/**
 * The folio's Western figures stay lining even when Ink Lab selects old-style
 * figures for prose: each figure must stand level with its partner across the page.
 */
@Composable
private fun folioWesternStyle(): TextStyle = MaterialTheme.typography.labelSmall.copy(
    fontSize = FOLIO_WESTERN_SIZE,
    fontFeatureSettings = "${MaterialTheme.typography.labelSmall.fontFeatureSettings.orEmpty()}, 'onum' 0, 'lnum' 1",
)

/**
 * The folio's Arabic-Indic figures, in Hafs like every other Arabic numeral on
 * the sheet (the verse marks). They used to ask for `FontFamily.Serif`, which
 * has no Arabic, so the system's fallback set them in a third hand.
 */
@Composable
private fun folioArabicStyle(): TextStyle = TextStyle(
    fontFamily = HafsFontFamily,
    fontSize = FOLIO_ARABIC_SIZE,
    lineHeight = FOLIO_ARABIC_SIZE,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/** Folio figures at Garamond's 12 sp, scaled for the face being set. */
private val FOLIO_WESTERN_SIZE: TextUnit
    @Composable get() = typeScale(12.sp)

/**
 * Hafs' Arabic-Indic figures ink shorter than the lining ones: ٣ stands
 * 5.8 dp at 12 sp against 3's 7.6. 14 sp brings it to ~6.8 dp — a pair across
 * the rule, with the Arabic figure keeping its own proportion.
 */
private val FOLIO_ARABIC_SIZE = 14.sp

@Composable
fun PageBreak(
    page: Int,
    script: PageNumberScript = PageNumberScript.BOTH,
    contentPadding: PaddingValues = ScrollGrid.column(
        top = ScrollGrid.FOLIO_HEAD,
        bottom = ScrollGrid.FOLIO_FOOT,
    ),
) {
    val accents = LocalQuranAccents.current
    val folio = pageFolioLayout(page, script)
    val pageNumberColor = accents.gold.copy(alpha = 0.68f)
    val westernStyle = folioWesternStyle()
    val arabicStyle = folioArabicStyle()
    val singleStyle = if (script == PageNumberScript.ARABIC) arabicStyle else westernStyle
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(contentPadding),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ScrollGrid.FOLIO_BAND),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (folio.centered) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    thickness = 1.dp,
                    color = accents.gold.copy(alpha = 0.36f),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = folio.leading,
                style = if (folio.centered) singleStyle else westernStyle,
                color = pageNumberColor,
                modifier = Modifier.wrapContentHeight(unbounded = true),
            )
            Spacer(Modifier.width(8.dp))
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                thickness = if (folio.centered) 1.dp else 0.5.dp,
                color = accents.gold.copy(alpha = if (folio.centered) 0.36f else 0.2f),
            )
            if (folio.trailing != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = folio.trailing,
                    style = arabicStyle,
                    color = pageNumberColor,
                    modifier = Modifier.wrapContentHeight(unbounded = true),
                )
            }
        }
    }
}

/**
 * End-of-chapter invitation built around the same [ChapterOpening] as the real
 * header. Invitation chrome (air, "NEXT", Continue pill) only fades via alpha —
 * heights stay fixed so measuring/sliding the opening never jumps.
 *
 * [headerMorph] 0 = full invitation, 1 = chrome faded (opening ready to fly).
 * [pullProgress] fills the Continue pill during bottom overscroll.
 * [openingAlpha] fades the in-list opening while a flying overlay carries it.
 * [onOpeningPositioned] reports the opening block for the slide animation.
 */
@Composable
fun NextChapterFooter(
    chapterNumber: Int,
    nameArabic: String,
    nameTransliteration: String,
    nameTranslation: String,
    revelationPlace: String,
    ayahCount: Int,
    sheen: State<Float>,
    onOpen: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    pullProgress: Float = 0f,
    headerMorph: Float = 0f,
    openingAlpha: Float = 1f,
    onOpeningPositioned: ((LayoutCoordinates) -> Unit)? = null,
) {
    val accents = LocalQuranAccents.current
    val morph = FastOutSlowInEasing.transform(headerMorph.coerceIn(0f, 1f))
    val invite = (1f - morph).coerceIn(0f, 1f)
    val openA = openingAlpha.coerceIn(0f, 1f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        // Fixed-height invitation chrome — alpha only, no layout thrash.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .height(ScrollGrid.INVITE_HEAD)
                .graphicsLayer { alpha = invite },
        ) {
            Spacer(Modifier.height(ScrollGrid.INVITE_LABEL_TOP))
            Text(
                text = "NEXT",
                style = MaterialTheme.typography.labelSmall
                    .copy(fontSize = CAPS_LABEL_SIZE, letterSpacing = CAPS_TRACKING).forCaps(),
                color = accents.goldInk,
            )
        }

        // Pixel-identical opening to [SurahHeader] — the continuous handoff target.
        ChapterOpening(
            chapterNumber = chapterNumber,
            nameArabic = nameArabic,
            nameTransliteration = nameTransliteration,
            nameTranslation = nameTranslation,
            revelationPlace = revelationPlace,
            ayahCount = ayahCount,
            sheen = sheen,
            compactBottom = surahOpensWithBasmalahPreface(chapterNumber),
            modifier = Modifier
                .graphicsLayer { alpha = openA }
                .then(
                    if (onOpeningPositioned != null) {
                        Modifier.onGloballyPositioned(onOpeningPositioned)
                    } else {
                        Modifier
                    },
                ),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .height(ScrollGrid.INVITE_FOOT)
                .graphicsLayer { alpha = invite },
        ) {
            Spacer(Modifier.height(ScrollGrid.INVITE_PILL_TOP))
            NextChapterOpenPill(
                chapterName = nameTransliteration,
                onClick = onOpen,
                enabled = enabled && invite > 0.45f,
                fillProgress = pullProgress,
            )
        }
    }
}

/**
 * Quiet green stadium control for chapter advance. Soft accent wash at rest;
 * [fillProgress] paints a left-to-right green fill so overscroll can read as a
 * progress bar. Tap still opens immediately.
 *
 * [actionLabel] is the visible verb ("Continue" / "Open"); [chevronDown] flips
 * the chevron for previous-chapter pull.
 */
@Composable
fun NextChapterOpenPill(
    chapterName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fillProgress: Float = 0f,
    actionLabel: String = "Continue",
    chevronDown: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val greenWash = QuranTheme.accents.greenWash
    val label = "Open $chapterName"
    val fill = fillProgress.coerceIn(0f, 1f)
    // Ink flips to the fill's contrasting color once the wash covers the label.
    val contentColor = androidx.compose.ui.graphics.lerp(
        colors.primary,
        colors.onPrimary,
        ((fill - 0.32f) / 0.28f).coerceIn(0f, 1f),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .drawBehind {
                val h = size.height
                val r = h / 2f
                val capsule = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = 0f,
                            top = 0f,
                            right = size.width,
                            bottom = h,
                            cornerRadius = CornerRadius(r, r),
                        ),
                    )
                }
                // Quiet resting wash.
                drawPath(capsule, greenWash)
                // Progress fill — clipped stadium growing left → right.
                if (fill > 0f) {
                    clipRect(right = size.width * fill) {
                        drawPath(capsule, colors.primary)
                    }
                }
            }
            .quietClickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = ScrollGrid.PILL_INSET)
            .semantics {
                contentDescription = label
                role = Role.Button
            },
    ) {
        Text(
            text = actionLabel,
            // Material's sans on purpose: a UI verb in sans pairs with the
            // serif page rather than posing as part of it (docs/DESIGN.md).
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.6.sp),
            color = contentColor,
        )
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.size(18.dp)) {
            // Near the label's stem weight, so the chevron reads as part of
            // the word it follows rather than heavier than it.
            val stroke = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
            val w = size.width
            val h = size.height
            val path = Path().apply {
                if (chevronDown) {
                    moveTo(w * 0.22f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.62f)
                    lineTo(w * 0.78f, h * 0.38f)
                } else {
                    moveTo(w * 0.22f, h * 0.62f)
                    lineTo(w * 0.50f, h * 0.38f)
                    lineTo(w * 0.78f, h * 0.62f)
                }
            }
            drawPath(path, contentColor, style = stroke)
        }
    }
}

/**
 * Top-of-chapter previous invitation. Hosted in a layout slot above the list
 * whose height tracks overscroll (not a behind-the-list draw layer).
 * [pullProgress] fills the Open pill.
 */
@Composable
fun PreviousChapterPullChrome(
    nameTransliteration: String,
    pullProgress: Float,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accents = LocalQuranAccents.current
    // Compact so the full invitation fits in the ~156.dp rubber band at full pull.
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ScrollGrid.MARGIN)
            .padding(top = ScrollGrid.PULL_HEAD, bottom = ScrollGrid.PULL_FOOT),
    ) {
        Text(
            text = "PREVIOUS",
            style = MaterialTheme.typography.labelSmall
                .copy(fontSize = CAPS_LABEL_SIZE, letterSpacing = CAPS_TRACKING).forCaps(),
            color = accents.goldInk,
        )
        Spacer(Modifier.height(ScrollGrid.PULL_LABEL_GAP))
        Text(
            text = nameTransliteration,
            style = MaterialTheme.typography.titleMedium,
            color = QuranTheme.ink.tertiary,
        )
        Spacer(Modifier.height(ScrollGrid.PULL_PILL_GAP))
        NextChapterOpenPill(
            chapterName = nameTransliteration,
            onClick = onOpen,
            enabled = enabled,
            fillProgress = pullProgress.coerceIn(0f, 1f),
            actionLabel = "Open",
            chevronDown = false,
        )
    }
}

/**
 * The way back after a Root Viewer concordance jump: "‹ Back to Al-Baqarah ·
 * 2:255" on the reader's green action wash ([ReturnPill]). Hosted above the
 * paper stack in MainActivity so it survives closing the reader; the whole
 * pill returns, and scroll or page-turn arms the 30s fade. See
 * docs/ROOT_VIEWER.md and docs/DESIGN.md.
 */
@Composable
fun BackToOriginPill(
    target: RootReturnTarget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ReturnPill(
        label = "Back to ${target.chapterLabel}",
        detail = target.ayahLabel,
        heading = ReturnPillHeading.Back,
        contentDescription = target.label,
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * "Back to start" after a chapter reopens at the verse it was left on: the
 * same [ReturnPill], its chevron pointing up to the top of the chapter, with
 * a drawn × that puts it away. Goes on its own after
 * [ChapterPlace.BACK_TO_START_MS] or the first hand scroll / page turn. See
 * docs/DESIGN.md ("Chapter place").
 */
@Composable
fun BackToStartPill(
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ReturnPill(
        label = "Back to start",
        detail = null,
        heading = ReturnPillHeading.Up,
        contentDescription = "Back to the start of the chapter",
        onClick = onClick,
        onDismiss = onDismiss,
        dismissDescription = "Stay here",
        modifier = modifier,
    )
}

/**
 * "Scroll back" after the bar's chapter name took the reader to the top: the
 * same [ReturnPill], its chevron pointing down to where the reader was. Goes
 * on its own after [ChapterPlace.SCROLL_BACK_MS] or the first hand scroll.
 * See docs/DESIGN.md ("Chapter place").
 */
@Composable
fun ScrollBackPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ReturnPill(
        label = "Scroll back",
        detail = null,
        heading = ReturnPillHeading.Down,
        contentDescription = "Scroll back to where you were",
        onClick = onClick,
        modifier = modifier,
    )
}

/** Which way a [ReturnPill]'s chevron points: back (left), up or down the page. */
enum class ReturnPillHeading { Back, Up, Down }

/**
 * The reader's floating "take me back" control, in the same language as the
 * NEXT / Open pill ([NextChapterOpenPill]): a 44 dp stadium of `greenWash`
 * (green is action; gold stays Quranic ornament) edged with the search dials
 * pane's 1 dp `outlineVariant` hairline, the sans `labelLarge` verb
 * and a 1.6 dp chevron at the label's stem weight. The chevron leads because
 * the motion is backwards. [detail] is the destination's reference in green
 * ink; [onDismiss] adds a quiet × as its own 44 dp target at the end.
 */
@Composable
fun ReturnPill(
    label: String,
    detail: String?,
    heading: ReturnPillHeading,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    dismissDescription: String = "Dismiss",
) {
    val colors = MaterialTheme.colorScheme
    val accents = QuranTheme.accents
    val verb = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.6.sp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(44.dp)
            .widthIn(max = 340.dp)
            .background(accents.greenWash, CircleShape)
            // The search dials pane's hairline (SearchDialsPane), so the
            // floats over the page share one edge.
            .border(1.dp, colors.outlineVariant, CircleShape)
            .clip(CircleShape)
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(
                start = 14.dp,
                end = if (onDismiss != null) 0.dp else ScrollGrid.PILL_INSET,
            )
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            },
    ) {
        Canvas(Modifier.size(18.dp)) {
            val stroke = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
            val w = size.width
            val h = size.height
            val path = Path().apply {
                when (heading) {
                    ReturnPillHeading.Back -> {
                        moveTo(w * 0.62f, h * 0.22f)
                        lineTo(w * 0.38f, h * 0.50f)
                        lineTo(w * 0.62f, h * 0.78f)
                    }
                    ReturnPillHeading.Up -> {
                        moveTo(w * 0.22f, h * 0.62f)
                        lineTo(w * 0.50f, h * 0.38f)
                        lineTo(w * 0.78f, h * 0.62f)
                    }
                    ReturnPillHeading.Down -> {
                        moveTo(w * 0.22f, h * 0.38f)
                        lineTo(w * 0.50f, h * 0.62f)
                        lineTo(w * 0.78f, h * 0.38f)
                    }
                }
            }
            drawPath(path, colors.primary, style = stroke)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = verb,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (detail != null) {
            Text(
                text = " · $detail",
                style = verb,
                color = accents.greenInk,
                maxLines = 1,
            )
        }
        if (onDismiss != null) {
            val mark = QuranTheme.ink.quiet
            // Its own target: the inner clickable takes the touch before the
            // pill's, so × never also goes back.
            Canvas(
                Modifier
                    .padding(start = 4.dp)
                    .size(44.dp)
                    .quietClickable(role = Role.Button, onClick = onDismiss)
                    .semantics { this.contentDescription = dismissDescription },
            ) {
                val arm = 4.dp.toPx()
                val stroke = 1.6.dp.toPx()
                val c = center
                drawLine(mark, c + Offset(-arm, -arm), c + Offset(arm, arm), stroke, StrokeCap.Round)
                drawLine(mark, c + Offset(-arm, arm), c + Offset(arm, -arm), stroke, StrokeCap.Round)
            }
        }
    }
}

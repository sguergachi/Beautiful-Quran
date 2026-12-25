package com.beautifulquran.ui.reader

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.beautifulquran.data.AyahSelectorSide
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.VerseSoakRimInset
import com.beautifulquran.ui.theme.quietClickable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.beautifulquran.ui.theme.oneSpace

/*
 * A verse's own bookmark ribbon — ink that belongs to the ayah block, not a
 * floating overlay. Lives in the block's outer margin (opposite the ayah
 * selector). Idle: just the swallowtail tip of the ribbon, soft and quiet.
 * Parked place: a full green ribbon from the previous reading session.
 * Saved: the ruby strip down the block, stopping short of the next verse's tip.
 * Tap the margin to mark / unmark.
 *
 * How the cloth falls and gathers is [RibbonCloth].
 */

/** Matches the bookmark-side verse pad so the strip cannot cover English ﴿N﴾. */
internal val BookmarkStripWidth = 38.dp

internal const val BookmarkEdgeInsetDp = 8f    // from the block's outer edge
internal const val BookmarkRibbonWidthDp = 11f
internal const val BookmarkTopInsetDp = 24f    // align the tip with the verse's first ink line
internal const val BookmarkNubLengthDp = 14f   // just the swallowtail tip peeking out
/** Gather ordinal type — fits the reserved bookmark-gutter slot. */
internal const val GatherOrdinalSp = 16f
/** Fixed air from the gather soak's shader edge, not from the ayah box. */
internal const val GatherOrdinalSoakMarginDp = 6f
/** The shader's fixed rim plus [GatherOrdinalSoakMarginDp]. */
internal val GatherOrdinalSoakInset = VerseSoakRimInset + GatherOrdinalSoakMarginDp.dp
/** Remaining bookmark lane, so the ordinal never changes the verse measure. */
internal val GatherOrdinalSlotWidth = BookmarkStripWidth - GatherOrdinalSoakInset
private const val TOP_FOLD_DP = 3.5f    // soft fold over the page edge, matching web
private const val BOTTOM_GAP_DP = 48f   // leave air above the next verse's tip
private const val NOTCH_DP = 5.5f
private const val NUB_STROKE_DP = 1.25f // idle outline: affordance, not a mark
private const val RIBBON_GAP_DP = 3f     // two physical ribbons, never one overpainted strip
private const val VERSE_PLACE_EDGE_SHIFT_DP = 4f
private const val PLACE_RIBBON_WIDTH_RATIO = 0.72f // passive marker, quieter than tappable ruby
private const val SOLID_ALPHA = 0.92f
private const val INK_IN_DP = 24f       // cloth out before the outline is all ruby
private const val CURVE_SPANS = 20      // smooth spans down each edge, however long
private const val IDLE_NUB_ALPHA = 0.4f // quiet affordance when just the tail is showing

/** Reader reserves green's screen-edge lane; Home keeps its original inset. */
internal fun bookmarkRibbonInsetDp(
    reservePlaceLane: Boolean,
    edgeInsetDp: Float,
    ribbonWidthDp: Float,
): Float = edgeInsetDp +
    if (reservePlaceLane) placeRibbonWidthDp(ribbonWidthDp) + RIBBON_GAP_DP else 0f

internal fun placeRibbonInsetDp(reservePlaceLane: Boolean, edgeInsetDp: Float): Float =
    (edgeInsetDp - if (reservePlaceLane) VERSE_PLACE_EDGE_SHIFT_DP else 0f).coerceAtLeast(0f)

internal fun placeRibbonWidthDp(ribbonWidthDp: Float): Float =
    ribbonWidthDp * PLACE_RIBBON_WIDTH_RATIO

/** How far the tail falls from the idle tip to its rest above the block's foot. */
internal fun ribbonTravelDp(heightDp: Float, topInsetDp: Float, bottomGapDp: Float): Float =
    (heightDp - bottomGapDp - topInsetDp - BookmarkNubLengthDp).coerceAtLeast(0f)

/** A completion only consumes the animation generation it actually presented. */
internal fun remainingUnfurlSignal(current: Int, consumed: Int): Int =
    if (current == consumed) 0 else current

/**
 * The bookmark ribbon drawn inside a single [AyahBlock]. [side] is the edge
 * opposite the ayah selector. [chromeAlpha] / [interactive] follow the same
 * chrome rules as the selector (hidden / inert while reciting).
 */
@Composable
internal fun VerseBookmarkRibbon(
    bookmarked: Boolean,
    /** True for the place parked at the end of the previous reading session. */
    placeMarked: Boolean,
    side: AyahSelectorSide,
    chromeAlpha: () -> Float,
    interactive: Boolean,
    onToggle: () -> Boolean,
    /** False on Chapters, where this component draws only the green place cloth. */
    bookmarkTipVisible: Boolean = true,
    /** Optional secondary action for an exposed saved ribbon. */
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** False when the ribbon is navigation or asks before changing state. */
    animateOnTap: Boolean = true,
    /** Non-zero changes replay a saved ruby bookmark's physical unfurl. */
    unfurlSignal: Int = 0,
    /** Non-zero changes replay the passive green place marker's unfurl. */
    placeUnfurlSignal: Int = 0,
    /** Acknowledges a completed green unfurl so remounting cannot replay it. */
    onPlaceUnfurlConsumed: (Int) -> Unit = {},
    /** Reader-only paired lanes; Home ribbons retain their original geometry. */
    reservePlaceLane: Boolean = false,
    edgeInset: Dp = BookmarkEdgeInsetDp.dp,
    ribbonWidth: Dp = BookmarkRibbonWidthDp.dp,
    topInset: Dp = BookmarkTopInsetDp.dp,
    bottomGap: Dp = BOTTOM_GAP_DP.dp,
) {
    val mirrored = side == AyahSelectorSide.RIGHT
    val ruby = LocalQuranAccents.current.bookmarkRibbon
    val currentPlaceGreen = MaterialTheme.colorScheme.primary
    // Match the monochrome play/pause icon, not the green interactive accent.
    val playbackInk = MaterialTheme.colorScheme.onSurfaceVariant
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val rubyCloth = remember { RibbonCloth(down = bookmarked) }
    val placeCloth = remember { RibbonCloth(down = placeMarked) }
    val rubyPath = remember { Path() }
    val placePath = remember { Path() }
    // A tap is moving the ruby cloth; its own state change must not snap it.
    var animating by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var stripSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    // How far this block lets the tail fall below the idle tip, in dp.
    val latestTravel by rememberUpdatedState {
        with(density) {
            ribbonTravelDp(stripSize.height.toDp().value, topInset.value, bottomGap.value)
        }
    }
    val latestOnToggle by rememberUpdatedState(onToggle)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val latestChrome by rememberUpdatedState(chromeAlpha)
    val latestOnPlaceUnfurlConsumed by rememberUpdatedState(onPlaceUnfurlConsumed)

    // External bookmark changes snap without animation — only the tap path
    // below runs the unfurl.
    LaunchedEffect(bookmarked) {
        if (animating) return@LaunchedEffect
        if (rubyCloth.moving || rubyCloth.down != bookmarked) rubyCloth.rest(bookmarked)
    }
    LaunchedEffect(placeMarked, placeUnfurlSignal) {
        if (!placeMarked || placeUnfurlSignal <= 0) placeCloth.rest(placeMarked)
    }

    // Turns the cloth round from wherever it is, at the speed it has.
    fun moveRuby(down: Boolean) {
        job?.cancel()
        animating = true
        rubyCloth.release(down, latestTravel())
        job = scope.launch {
            rubyCloth.settle { latestTravel() }
            animating = false
        }
    }

    LaunchedEffect(unfurlSignal) {
        if (unfurlSignal <= 0 || !bookmarked) return@LaunchedEffect
        // Let the returning Home sheet finish its first measure, so the cloth
        // falls the ribbon's real full-page height.
        delay(16)
        job?.cancel()
        rubyCloth.rest(down = false)
        moveRuby(down = true)
    }

    LaunchedEffect(placeUnfurlSignal, placeMarked) {
        if (placeUnfurlSignal <= 0 || !placeMarked) return@LaunchedEffect
        placeCloth.rest(down = false)
        delay(16)
        placeCloth.release(down = true, travel = latestTravel())
        placeCloth.settle { latestTravel() }
        latestOnPlaceUnfurlConsumed(placeUnfurlSignal)
    }

    // Ruby owns the whole strip, including the pixels under the green place
    // cloth, so tapping green marks or unmarks the verse too. The hit area
    // never reaches into the verse or English ﴿N﴾.
    val onRibbonClick: () -> Unit = {
        if (latestChrome() >= 0.1f) {
            if (!animateOnTap) {
                job?.cancel()
                animating = false
                rubyCloth.rest(down = true)
                latestOnToggle()
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            } else {
                job?.cancel()
                animating = true
                val nowMarked = latestOnToggle()
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                moveRuby(down = nowMarked)
            }
        }
    }

    Box(
        modifier = modifier
            .width(BookmarkStripWidth)
            .onSizeChanged { stripSize = it },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Read chrome in the draw scope so LazyColumn items invalidate
            // every fade frame (parent State updates must be observed here).
            val chrome = chromeAlpha().coerceIn(0f, 1f)
            if (chrome <= 0.001f) return@Canvas

            val h = size.height
            if (h <= 0f) return@Canvas
            val edgeInsetPx = edgeInset.toPx()
            val ribbonW = ribbonWidth.toPx()
            val topInsetPx = topInset.toPx()
            val nubLen = BookmarkNubLengthDp.dp.toPx()
            val topFold = TOP_FOLD_DP.dp.toPx()
            val bottomGapPx = bottomGap.toPx()
            val notch = NOTCH_DP.dp.toPx()
            val nubStroke = NUB_STROKE_DP.dp.toPx()
            // Resting full length stops short of the block bottom so consecutive
            // saved ribbons (and the next verse's idle tip) never kiss.
            val retractedTipY = topInsetPx + nubLen
            val fullLen = (h - bottomGapPx).coerceAtLeast(retractedTipY)

            fun ax(logicalX: Float): Float =
                if (mirrored) size.width - logicalX else logicalX

            val travelDp = ribbonTravelDp(h.toDp().value, topInset.value, bottomGap.value)
            // The cloth moves outside snapshot state; its frame count is what
            // redraws this canvas.
            rubyCloth.frame
            placeCloth.frame
            val rubyPaid = rubyCloth.paidOut(travelDp)
            // The outline fills with ruby over the first of the cloth, and
            // empties as the last of it is gathered in. Never a step.
            val inkRun = minOf(INK_IN_DP, travelDp * 0.5f).coerceAtLeast(1f)
            val inked = if (!rubyCloth.moving) {
                // At rest the mark alone decides, even with no room to fall.
                if (rubyCloth.down) 1f else 0f
            } else {
                (rubyPaid / inkRun).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            }

            // Always a swallowtail tip — idle "nub" is just that tip, short and
            // faded; a saved mark is the same shape grown to the block bottom.
            // The edges are smooth curves, not a polyline whose corners would
            // crawl down a long ribbon as it falls.
            fun Path.ribbon(cloth: RibbonCloth, inset: Float, width: Float) {
                rewind()
                val top = topInsetPx + topFold
                val bot = (retractedTipY + cloth.paidOut(travelDp).dp.toPx())
                    .coerceAtLeast(topInsetPx + nubLen * 0.6f)
                val span = (bot - top).coerceAtLeast(1f)
                val notchDepth = minOf(notch, span * 0.45f)
                fun drift(y: Float) = cloth.drift((bot - y) / span).dp.toPx()
                val outer = inset
                val inner = inset + width
                val center = inset + width / 2f
                moveTo(ax(outer), top)
                quadraticTo(ax(outer), top - topFold, ax(center), top - topFold)
                quadraticTo(ax(inner), top - topFold, ax(inner), top)
                if (!cloth.moving) {
                    lineTo(ax(inner), bot)
                    lineTo(ax(center), bot - notchDepth)
                    lineTo(ax(outer), bot)
                    close()
                    return
                }
                val rise = span / CURVE_SPANS
                fun edge(x: Float, from: Int, to: Int) {
                    val turn = if (to > from) 1 else -1
                    var y0 = top + rise * from
                    var x0 = drift(y0)
                    var i = from
                    while (i != to) {
                        i += turn
                        val y1 = top + rise * i
                        val x1 = drift(y1)
                        // Through the true midpoint of each span, so the bend
                        // carries on evenly from one span to the next.
                        val mid = drift((y0 + y1) / 2f)
                        quadraticTo(
                            ax(x + 2f * mid - (x0 + x1) / 2f), (y0 + y1) / 2f,
                            ax(x + x1), y1,
                        )
                        y0 = y1
                        x0 = x1
                    }
                }
                edge(inner, 0, CURVE_SPANS)
                lineTo(ax(center + drift(bot - notchDepth)), bot - notchDepth)
                lineTo(ax(outer + drift(bot)), bot)
                edge(outer, CURVE_SPANS, 0)
                close()
            }
            val bookmarkInset = bookmarkRibbonInsetDp(
                reservePlaceLane = reservePlaceLane,
                edgeInsetDp = edgeInset.value,
                ribbonWidthDp = ribbonWidth.value,
            ).dp.toPx()
            rubyPath.ribbon(rubyCloth, bookmarkInset, ribbonW)

            if (placeMarked && placeCloth.paidOut(travelDp) > 0.01f) {
                val placeWidth = placeRibbonWidthDp(ribbonWidth.value).dp.toPx()
                val fill = Brush.verticalGradient(
                    *oneSpace(
                        0f to currentPlaceGreen,
                        0.55f to currentPlaceGreen,
                        1f to currentPlaceGreen.copy(alpha = 0.82f),
                    ),
                    startY = topInsetPx,
                    endY = fullLen.coerceAtLeast(1f),
                )
                placePath.ribbon(
                    cloth = placeCloth,
                    inset = placeRibbonInsetDp(
                        reservePlaceLane = reservePlaceLane,
                        edgeInsetDp = edgeInset.value,
                    ).dp.toPx(),
                    width = placeWidth,
                )
                drawPath(
                    path = placePath,
                    brush = fill,
                    alpha = chrome * SOLID_ALPHA,
                )
            }

            if (inked > 0f) {
                val fill = Brush.verticalGradient(
                    *oneSpace(
                        0f to ruby,
                        0.55f to ruby,
                        1f to ruby.copy(alpha = 0.82f),
                    ),
                    startY = topInsetPx,
                    endY = (retractedTipY + rubyPaid.dp.toPx()).coerceAtLeast(1f),
                )
                drawPath(rubyPath, fill, alpha = chrome * SOLID_ALPHA * inked)
            }
            if (inked < 1f && bookmarkTipVisible) {
                // An unmarked verse gets an empty ribbon silhouette. Ruby fill
                // is reserved for the reader's saved marks.
                drawPath(
                    path = rubyPath,
                    color = playbackInk,
                    alpha = chrome * IDLE_NUB_ALPHA * (1f - inked),
                    style = Stroke(
                        width = nubStroke,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
        if (interactive) {
            Box(
                Modifier
                    // The whole strip, edge to verse. Hit testing never leaves
                    // the parent's bounds and width() is clamped to them, so a
                    // wider or shifted box only shrinks the target.
                    .fillMaxSize()
                    .quietClickable(
                        role = Role.Button,
                        onLongClick = onLongClick?.let {
                            {
                                if (latestChrome() >= 0.1f) latestOnLongClick?.invoke()
                            }
                        },
                        onClick = onRibbonClick,
                    ),
            )
        }
    }
}

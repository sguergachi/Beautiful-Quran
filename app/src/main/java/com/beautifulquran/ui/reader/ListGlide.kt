package com.beautifulquran.ui.reader

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * One continuous glide to [index] / [offset], in place of
 * [LazyListState.animateScrollToItem]'s jump to near the target followed by a
 * short slide. Used by the bar's chapter name (to the top), "Scroll back"
 * (down to where the reader was) and Back to start.
 *
 * Trips up to [ListGlide.TRIP_VIEWPORTS] screens are scrolled every pixel of
 * the way. Longer ones glide the first half of that trip, leap over the
 * verses between at full speed (where nothing can be read anyway, and where
 * scrolling through would compose every verse crossed within a few frames),
 * and glide the second half into place.
 *
 * Verse heights are only known once laid out, so on the final stretch the
 * distance left is re-estimated every frame ([ListGlide.remainingPx]) and the
 * eased curve says what share of it this frame covers
 * ([ListGlide.stepShare]). While the target is still off screen no frame moves
 * more than a screen, so a wrong estimate cannot carry the page past it; the
 * estimate is exact once the target is on screen. A shortfall left at the end
 * is closed with a short slide. Cancelling the calling job, or a hand scroll
 * (user input outranks this scroll), stops it where it is. Under the
 * system's "remove animations" the curve finishes at once.
 */
internal suspend fun LazyListState.glideToItem(index: Int, offset: Int = 0) {
    val start = ListGlide.remainingPx(layoutInfo, firstVisibleItemIndex, firstVisibleItemScrollOffset, index, offset)
    if (start == 0f) return
    val viewport = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1).toFloat()
    val way = sign(start)
    val trip = ListGlide.tripPx(abs(start), viewport)
    var leapt = trip >= abs(start)
    var previous = 0f
    scroll {
        val lazy = LazyLayoutScrollScope(this@glideToItem, this)
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = tween(ListGlide.durationMs(trip / viewport), easing = ListGlide.EASING),
        ) { progress, _ ->
            if (!leapt) {
                if (progress < 0.5f) {
                    // First half: the opening of the trip, measured from the start.
                    scrollBy(way * (progress - previous) * trip)
                } else {
                    // Mid-flight: land as far short of the target as the curve
                    // still has to travel.
                    val landing = ListGlide.leapLanding(
                        info = layoutInfo,
                        firstIndex = firstVisibleItemIndex,
                        index = index,
                        leftPx = (1f - progress) * trip,
                    )
                    if (landing != null) lazy.snapToItem(landing, 0)
                    leapt = true
                }
                previous = progress
                return@animate
            }
            val remaining = ListGlide.remainingPx(
                layoutInfo,
                firstVisibleItemIndex,
                firstVisibleItemScrollOffset,
                index,
                offset,
            )
            var step = remaining * ListGlide.stepShare(previous, progress)
            if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
                step = step.coerceIn(-viewport, viewport)
            }
            scrollBy(step)
            previous = progress
        }
    }
    val left = ListGlide.remainingPx(layoutInfo, firstVisibleItemIndex, firstVisibleItemScrollOffset, index, offset)
    if (abs(left) > 1f) animateScrollToItem(index, offset) else scrollToItem(index, offset)
}

internal object ListGlide {
    /** Leaves gently, crosses quickly, settles slowly: a page being drawn. */
    val EASING = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)

    /** The longest stretch scrolled through; beyond it the middle is leapt. */
    const val TRIP_VIEWPORTS = 8f

    private const val MIN_MS = 380
    private const val MAX_MS = 900

    /** The distance actually glided: the whole trip, up to [TRIP_VIEWPORTS] screens. */
    fun tripPx(distancePx: Float, viewportPx: Float): Float =
        minOf(abs(distancePx), TRIP_VIEWPORTS * viewportPx)

    /**
     * Longer for longer trips, but by the logarithm of the screens crossed, so
     * nothing drags.
     */
    fun durationMs(viewports: Float): Int =
        (MIN_MS + 160 * ln(1f + viewports.coerceAtLeast(0f))).roundToInt().coerceIn(MIN_MS, MAX_MS)

    /**
     * The share of the distance still left at [previous] progress that should
     * be covered by [now], so the remaining distance shrinks along the curve.
     * At the end it is the whole remainder.
     */
    fun stepShare(previous: Float, now: Float): Float {
        val left = 1f - previous
        if (left <= 0f || now >= 1f) return 1f
        return ((now - previous) / left).coerceIn(0f, 1f)
    }

    /**
     * The item to leap to mid-flight so about [leftPx] remain to [index], on
     * the near side of it; null when that is not ahead of [firstIndex] (no
     * leap needed).
     */
    fun leapLanding(info: LazyListLayoutInfo, firstIndex: Int, index: Int, leftPx: Float): Int? {
        val items = ceil(leftPx / meanStep(info)).toInt().coerceAtLeast(1)
        return if (index > firstIndex) {
            (index - items).takeIf { it > firstIndex }
        } else {
            (index + items).takeIf { it < firstIndex }
        }
    }

    /**
     * Signed pixels from the current scroll position to item [index] at
     * [offset] (positive is down the page). Exact when the target is laid
     * out; otherwise the visible items' mean height (plus spacing) stands in
     * for the verses in between.
     */
    fun remainingPx(
        info: LazyListLayoutInfo,
        firstIndex: Int,
        firstOffset: Int,
        index: Int,
        offset: Int,
    ): Float {
        val items = info.visibleItemsInfo
        val first = items.firstOrNull { it.index == firstIndex }
        val target = items.firstOrNull { it.index == index }
        if (first != null && target != null) {
            return (target.offset - first.offset - firstOffset + offset).toFloat()
        }
        return (index - firstIndex) * meanStep(info) + offset - firstOffset
    }

    private fun meanStep(info: LazyListLayoutInfo): Float {
        val items = info.visibleItemsInfo
        if (items.isEmpty()) return 1f
        return (items.sumOf { it.size }.toFloat() / items.size + info.mainAxisItemSpacing).coerceAtLeast(1f)
    }
}

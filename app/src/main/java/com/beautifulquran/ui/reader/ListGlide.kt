package com.beautifulquran.ui.reader

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * A scroll that travels the whole way to [index] / [offset], every pixel of
 * it, instead of [LazyListState.animateScrollToItem]'s jump to near the
 * target followed by a short slide. Used by the bar's chapter name (to the
 * top) and by "Scroll back" (down to where the reader was).
 *
 * Verse heights are only known once laid out, so the distance left is
 * re-estimated every frame ([ListGlide.remainingPx]) and the eased curve says
 * what share of it this frame covers ([ListGlide.stepShare]). The estimate
 * becomes exact once the target is on screen, so the glide lands on the spot
 * and the closing [LazyListState.scrollToItem] only mops up rounding. A hand
 * on the page cancels it (user input outranks this scroll). Under the
 * system's "remove animations" the curve finishes at once.
 */
internal suspend fun LazyListState.glideToItem(index: Int, offset: Int = 0) {
    val start = ListGlide.remainingPx(layoutInfo, firstVisibleItemIndex, firstVisibleItemScrollOffset, index, offset)
    if (start != 0f) {
        val viewport = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
        var previous = 0f
        scroll {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(ListGlide.durationMs(abs(start) / viewport), easing = ListGlide.EASING),
            ) { progress, _ ->
                val remaining = ListGlide.remainingPx(
                    layoutInfo,
                    firstVisibleItemIndex,
                    firstVisibleItemScrollOffset,
                    index,
                    offset,
                )
                scrollBy(remaining * ListGlide.stepShare(previous, progress))
                previous = progress
            }
        }
    }
    scrollToItem(index, offset)
}

internal object ListGlide {
    /** Leaves gently, crosses quickly, settles slowly: a page being drawn. */
    val EASING = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)

    private const val MIN_MS = 380
    private const val MAX_MS = 900

    /**
     * Longer for longer trips, but by the logarithm of the screens crossed, so
     * the length of Al-Baqarah never drags.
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
        val mean = if (items.isEmpty()) 0f else items.sumOf { it.size }.toFloat() / items.size
        val step = mean + info.mainAxisItemSpacing
        return (index - firstIndex) * step + offset - firstOffset
    }
}

package com.beautifulquran.ui.reader

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Velocity

/**
 * Pull-to-close for the raised reciter list. Once the list is at its top, a
 * further downward drag pulls the whole panel down on a rubber band
 * ([reciterPickerPullStep]). Released past the close line, or flicked down,
 * it slides the rest of the way down behind the bar and folds; otherwise it
 * springs back with a little overshoot. It never fades.
 *
 * [offset] is read in the draw phase only (the panel's translation), so the
 * drag never recomposes the list.
 */
internal class ReciterPickerPull(
    private val maxPullPx: Float,
    private val closeAtPx: Float,
    private val flingPx: Float,
    private val view: View,
    private val onClose: () -> Unit,
) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
        private set
    private var closing = false

    /** The panel's measured height: how far a closing pull carries it down. */
    var panelHeightPx = 0f

    private fun moveTo(next: Float) {
        // One tick the moment the pull would close it, so the release is a choice.
        if (offset < closeAtPx && next >= closeAtPx) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        offset = next
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Pushing back up gives the pull back before the list scrolls again.
        if (source != NestedScrollSource.UserInput || available.y >= 0f || offset <= 0f) {
            return Offset.Zero
        }
        val before = offset
        moveTo(reciterPickerPullStep(offset, available.y, maxPullPx))
        return Offset(0f, offset - before)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Only a finger pulls the panel: a fling that reaches the top just stops.
        if (closing || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        moveTo(reciterPickerPullStep(offset, available.y, maxPullPx))
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (offset <= 0f) return Velocity.Zero
        if (reciterPickerPullCloses(offset, available.y, closeAtPx, flingPx)) {
            closing = true
            // Carry on down with the finger's speed until the whole panel has
            // retracted behind the bar, then fold the (now hidden) slot.
            try {
                animate(
                    initialValue = offset,
                    targetValue = maxOf(panelHeightPx, offset),
                    initialVelocity = available.y.coerceAtLeast(0f),
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { value, _ -> offset = value }
            } finally {
                onClose()
            }
        } else {
            animate(
                initialValue = offset,
                targetValue = 0f,
                initialVelocity = available.y,
                animationSpec = spring(
                    dampingRatio = 0.6f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { value, _ -> offset = value }
        }
        return available
    }
}

/**
 * Folds the raised reciter picker when a touch lands anywhere above it. The
 * touch still belongs to the page: a drag goes on to scroll the verses or the
 * ayah rail, while a plain tap only closes the picker (its lift is consumed so
 * a word under the finger is not also played).
 *
 * Put this on the screen root so it watches every touch on the way down.
 */
fun Modifier.foldReciterPickerOnOutsideTouch(state: ReciterPickerState): Modifier =
    this
        // Kept on the state, not a local: the touch loop below outlives recomposition.
        .onGloballyPositioned { state.rootTopInWindow = it.positionInWindow().y }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!state.open || state.rootTopInWindow + down.position.y >= state.topInWindow) {
                    return@awaitEachGesture
                }
                state.open = false
                var dragged = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!dragged &&
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    ) {
                        dragged = true
                    }
                    if (!change.pressed) {
                        if (!dragged) change.consume()
                        break
                    }
                }
            }
        }

package com.beautifulquran.ui.reader

import androidx.compose.animation.core.animate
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
import com.beautifulquran.ui.theme.PaperPhysics

/**
 * Pull-to-close for the raised reciter list. Once the list is at its top, a
 * further downward drag pulls the whole panel down on a rubber band
 * ([reciterPickerPullStep]). Released past the close line, or flicked down,
 * it folds at once and slides the rest of the way down behind the bar; otherwise it
 * eases back without passing its place. It never fades.
 *
 * [offset] is read in the draw phase only (the panel's translation), so the
 * drag never recomposes the list. The panel applies it as a draw-only
 * translation, never on a layer above the list: a moving layer would shift
 * the scroller's own coordinates, so it would read only part of each finger
 * step (and an under-measured fling) as the panel ran away from the finger.
 */
internal class ReciterPickerPull(
    private val maxPullPx: Float,
    private val closeAtPx: Float,
    private val flingPx: Float,
    /** Felt once as the pull crosses the line that would close it. */
    private val tick: () -> Unit,
    /** Told the speed the finger was closing it at (px/s), for the fold to carry on. */
    private val onClose: (speed: Float) -> Unit,
    /** 1 pulls down to close (the bar's picker), -1 pulls up (a header panel). */
    private val direction: Float = 1f,
) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
        private set
    private var closing = false

    private fun moveTo(next: Float) {
        // One tick the moment the pull would close it, so the release is a choice.
        if (offset < closeAtPx && next >= closeAtPx) {
            tick()
        }
        offset = next
    }

    /**
     * The picker was raised again, perhaps mid-fold after a pull closed it:
     * ease back to rest from wherever the pull left the panel and take pulls again.
     */
    suspend fun settle() {
        closing = false
        if (offset == 0f) return
        animate(
            initialValue = offset,
            targetValue = 0f,
            animationSpec = PaperPhysics.sheet(),
        ) { value, _ -> offset = value }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Pushing back up gives the pull back before the list scrolls again.
        val y = available.y * direction
        if (source != NestedScrollSource.UserInput || y >= 0f || offset <= 0f) {
            return Offset.Zero
        }
        val before = offset
        moveTo(reciterPickerPullStep(offset, y, maxPullPx))
        return Offset(0f, (offset - before) * direction)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Only a finger pulls the panel: a fling that reaches the top just stops.
        val y = available.y * direction
        if (closing || source != NestedScrollSource.UserInput || y <= 0f) return Offset.Zero
        moveTo(reciterPickerPullStep(offset, y, maxPullPx))
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (offset <= 0f) return Velocity.Zero
        if (reciterPickerPullCloses(offset, available.y * direction, closeAtPx, flingPx)) {
            // Close on release: the button turns back to the name and up arrow
            // at once, and the fold's slide carries the panel down behind the
            // bar from wherever the finger left it.
            closing = true
            onClose((available.y * direction).coerceAtLeast(0f))
        } else {
            animate(
                initialValue = offset,
                targetValue = 0f,
                initialVelocity = available.y * direction,
                animationSpec = PaperPhysics.sheet(),
            ) { value, _ -> offset = value }
        }
        return available
    }
}

/**
 * Folds the raised reciter picker when a touch lands anywhere above it. The
 * touch still belongs to the page's scrolling: a drag goes on to scroll the
 * verses or the ayah rail. Anything else it only closes the picker: its down
 * is consumed, so a tap or a hold on a word beneath neither plays it nor
 * starts a long press (Compose's tap and press detectors wait for an
 * unconsumed down; its scroll detector does not).
 *
 * Put this on the screen root so it watches every touch on the way down.
 */
fun Modifier.foldReciterPickerOnOutsideTouch(state: ReciterPickerState): Modifier =
    foldOnOutsideTouch(
        key = state,
        onRootTop = { state.rootTopInWindow = it },
        isOutside = { y -> state.open && state.rootTopInWindow + y < state.topInWindow },
        fold = { state.open = false },
    )

/** A touch above bottom quick settings folds it; the bar's own Close still answers. */
internal fun Modifier.foldQuickSettingsOnOutsideTouch(state: ReaderHeaderState): Modifier =
    foldOnOutsideTouch(
        key = state,
        onRootTop = { state.rootTopInWindow = it },
        isOutside = { y -> state.isOutside(state.rootTopInWindow + y, PaperPanelFrom.PLAYER_BAR) },
        fold = state::close,
    )

/** The same fold for any raised or lowered panel. [isOutside] takes a y local to this element. */
internal fun Modifier.foldOnOutsideTouch(
    key: Any,
    onRootTop: (Float) -> Unit,
    isOutside: (y: Float) -> Boolean,
    fold: () -> Unit,
): Modifier =
    this
        // Kept on the caller's state, not a local: the touch loop below outlives recomposition.
        .onGloballyPositioned { onRootTop(it.positionInWindow().y) }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!isOutside(down.position.y)) return@awaitEachGesture
                fold()
                down.consume()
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

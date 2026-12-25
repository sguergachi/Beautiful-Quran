package com.beautifulquran.ui.reader

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason.BoundReached
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.oneSpace
import com.beautifulquran.ui.theme.verticalFadingEdges
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The bar a [PaperPanel] slides out from behind. */
internal enum class PaperPanelFrom {
    /** Down from the header; pulled up to close. */
    HEADER,

    /** Up from the player bar or the Mushaf's transport; pulled down to close. */
    PLAYER_BAR,
}

/** Fade between the page and the panel's paper: the panel slides, it does not cut. */
private val PanelDissolve = 24.dp

/** The furthest the panel can be pulled; the band stiffens toward it. */
private val PanelMaxPull = 220.dp

/** Released past this, a pull closes the panel. */
private val PanelCloseAt = 72.dp

/** Flick speed (per second) that closes from any pull. */
private val PanelCloseFling = 1100.dp

/** Paper drawn past the panel's hidden edge, behind its bar, to cover a pull let go at speed. */
private val PanelUnderlap = 32.dp

/** Text rules of a panel raised from below, where the transport's own marks stand. */
private val PanelMargin = 28.dp

/** Paper-coloured fade at the list's top and bottom edges. */
private val PanelEdgeFade = 18.dp

/** How far a turned page travels as its ink crosses. */
private val PanelTurnTravel = 40.dp

/** One panel's fold: carries the finger's speed from the pull into the slide. */
internal class PaperPanelFold {
    /** px/s toward closed; spent by the next fold. */
    var speed = 0f
}

/**
 * Solid paper sliding out from behind a bar and back behind it, never a fade.
 * Shared by the reciter list and the reader's More panel. A panel sent
 * back mid-way turns round at the speed it has.
 *
 * [onFolded] runs once the panel is wholly behind its bar again.
 */
@Composable
internal fun PaperPanelSlide(
    shown: Boolean,
    from: PaperPanelFrom,
    modifier: Modifier = Modifier,
    onFolded: () -> Unit = {},
    content: @Composable (PaperPanelFold) -> Unit,
) {
    // 0 behind the bar, 1 out. It stops dead at the bar.
    val out = remember { Animatable(0f).apply { updateBounds(lowerBound = 0f) } }
    val fold = remember { PaperPanelFold() }
    val height = remember { mutableIntStateOf(0) }
    val folded by rememberUpdatedState(onFolded)
    LaunchedEffect(shown) {
        if (shown) {
            // Caught mid-fold, its last speed can still carry it to the bar,
            // which ends the animation there: open again from rest.
            while (out.animateTo(1f, PaperPhysics.sheetFraction).endReason == BoundReached) Unit
        } else if (out.value > 0f) {
            val speed = if (height.intValue > 0) fold.speed / height.intValue else 0f
            fold.speed = 0f
            out.animateTo(0f, PaperPhysics.awayFraction, initialVelocity = minOf(out.velocity, -speed))
            folded()
        }
    }
    val present by remember { derivedStateOf { out.value > 0f } }
    if (!shown && !present) return
    Box(
        modifier
            .clipToBounds()
            .layout { measurable, constraints ->
                val panel = measurable.measure(constraints)
                height.intValue = panel.height
                val showing = (panel.height * out.value).roundToInt().coerceAtMost(panel.height)
                layout(panel.width, showing) {
                    // From the header its foot leads; from the bar, its head.
                    panel.place(0, if (from == PaperPanelFrom.HEADER) showing - panel.height else 0)
                }
            },
    ) { content(fold) }
}

/**
 * The panel itself: a heading, a list that scrolls inside it, and a pull that
 * closes it from anywhere. A new [page] on an open panel crosses its ink in
 * the direction of [turn] (1 deeper, -1 back, 0 in place) while the paper
 * eases to the new page's height.
 *
 * [height] is the whole panel, dissolve and heading included: a page is as
 * tall as its content within that range, and scrolls past it.
 */
@Composable
internal fun <T> PaperPanel(
    page: T,
    heading: @Composable (T) -> Unit,
    shown: Boolean,
    from: PaperPanelFrom,
    fold: PaperPanelFold,
    height: (T) -> ClosedRange<Dp>,
    onPulledClosed: () -> Unit,
    turn: (from: T, to: T) -> Int = { _, _ -> 0 },
    content: @Composable ColumnScope.(T) -> Unit,
) {
    val header = from == PaperPanelFrom.HEADER
    val direction = if (header) -1f else 1f
    // One rule from the bar down: under the header, the verse column's own.
    val margin = if (header) ScrollGrid.MARGIN else PanelMargin
    val paper = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val view = LocalView.current
    val closed by rememberUpdatedState(onPulledClosed)
    val pull = remember(density, view, direction) {
        with(density) {
            ReciterPickerPull(
                maxPullPx = PanelMaxPull.toPx(),
                closeAtPx = PanelCloseAt.toPx(),
                flingPx = PanelCloseFling.toPx(),
                tick = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                onClose = { speed ->
                    fold.speed = speed
                    closed()
                },
                direction = direction,
            )
        }
    }
    // Raised again, perhaps mid-fold after a pull: back at rest.
    LaunchedEffect(shown) { if (shown) pull.settle() }
    // Where nothing scrolls, the panel carries the pull itself, so a slide
    // anywhere on it closes it. A list with somewhere to go takes the finger
    // first and passes on what is left.
    val scope = rememberCoroutineScope()
    val handle = Modifier.draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { delta ->
            val source = NestedScrollSource.UserInput
            val given = pull.onPreScroll(Offset(0f, delta), source)
            pull.onPostScroll(Offset.Zero, Offset(0f, delta) - given, source)
        },
        onDragStopped = { velocity -> scope.launch { pull.onPreFling(Velocity(0f, velocity)) } },
    )
    val dissolve: @Composable () -> Unit = {
        val clear = paper.copy(alpha = 0f)
        Box(
            Modifier
                .fillMaxWidth()
                .height(PanelDissolve)
                .background(
                    Brush.verticalGradient(
                        oneSpace(if (header) listOf(paper, clear) else listOf(clear, paper)),
                    ),
                ),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .then(handle)
            // Solid paper to the touch as well as the eye: a tap on the
            // heading, the dissolve or the margins never reaches the page below.
            .pointerInput(Unit) {}
            // The whole panel rides the pull and slides behind its bar, fully
            // opaque: it moves, it never fades. Drawn translated only, so the
            // list keeps measuring the finger in still coordinates.
            .drawWithContent {
                translate(top = pull.offset * direction) {
                    // Paper continues behind the bar, so a pull let go at
                    // speed never opens a gap beside it.
                    val lap = PanelUnderlap.toPx()
                    drawRect(
                        color = paper,
                        topLeft = Offset(0f, if (header) -lap else size.height),
                        size = Size(size.width, lap),
                    )
                    this@drawWithContent.drawContent()
                }
            },
    ) {
        if (!header) dissolve()
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val way = turn(initialState, targetState)
                val travel = with(density) { PanelTurnTravel.roundToPx() }
                val enter = fadeIn(PaperPhysics.ink()) +
                    slideInHorizontally(PaperPhysics.sheet()) { way * travel }
                val exit = fadeOut(PaperPhysics.inkOut()) +
                    slideOutHorizontally(PaperPhysics.sheet()) { -way * travel }
                enter togetherWith exit using SizeTransform(clip = true) { _, _ -> PaperPhysics.sheet() }
            },
            label = "panelPage",
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .background(paper),
        ) { current ->
            val room = height(current)
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(
                        min = room.start - PanelDissolve,
                        max = room.endInclusive - PanelDissolve,
                    ),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(
                        Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .padding(
                                start = margin,
                                end = margin,
                                // Clear of the page dissolving above it.
                                top = if (header) 12.dp else 8.dp,
                                bottom = 2.dp,
                            ),
                    ) {
                        heading(current)
                    }
                }
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        // Rows dissolve into the paper at both edges as they scroll.
                        .verticalFadingEdges(color = paper, top = PanelEdgeFade, bottom = PanelEdgeFade)
                        .nestedScroll(pull),
                ) {
                    val scroll = rememberScrollState()
                    Column(
                        Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            // Content that fits leaves the finger to the panel.
                            .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                            // At rest the first and last rows' ink sits clear of the
                            // edge fades; only rows scrolling past them dissolve.
                            .padding(horizontal = margin, vertical = PanelEdgeFade - 8.dp),
                    ) {
                        content(current)
                    }
                }
            }
        }
        if (header) dissolve()
    }
}

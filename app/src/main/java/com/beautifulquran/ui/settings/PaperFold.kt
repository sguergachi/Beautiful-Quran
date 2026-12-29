package com.beautifulquran.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.PaperPhysics
import kotlin.math.roundToInt

/**
 * A run of list rows that unfolds from under its head as one sheet.
 *
 * One clock, [progress], sets one [edge]: how far down the paper is open. Every
 * row takes the room above that edge and no more, so the rows beneath ride it
 * down; each row's ink comes up only after the edge has passed it, and is gone
 * before the edge comes back. Nothing is ever seen crushed, a fold touched
 * half-way turns round where it is, and a fold inside a fold ([inner]) needs no
 * timing of its own. docs/DESIGN.md, "Motion".
 *
 * The rows stay the lazy list's own. While the sheet moves it only opens as far
 * as the screen goes ([room]); the rows past that join once it is still.
 */
internal class PaperFold(
    private val rows: Int,
    /** A row's height until it has been measured. */
    private val guess: Int,
    /** Over how much paper a row's ink comes up. */
    private val soft: Int,
    /** The fold that hangs under each row, where one does. */
    private val inner: List<PaperFold?> = emptyList(),
    /** Paper between the head and the foot of the screen. */
    private val room: () -> Int,
) {
    var open by mutableStateOf(false)
        private set
    var moving by mutableStateOf(false)
        private set
    private val progress = Animatable(0f)
    private val heights = IntArray(rows) { Unmeasured }

    /** Whether the list holds any of its rows. */
    val present: Boolean get() = open || moving

    suspend fun toggle() {
        val still = !moving
        open = !open
        moving = true
        reachAt = Float.NaN
        val opening = open
        // From rest, the frame that brings the first rows in is a long one; the
        // clock starts after it, or the sheet would skip its first stretch.
        if (still) withFrameNanos { }
        progress.animateTo(
            if (opening) 1f else 0f,
            if (opening) PaperPhysics.sheetFraction else PaperPhysics.awayFraction,
        )
        moving = false
        // Folded away, what was open inside it is folded too.
        if (!opening) inner.forEach { it?.shut() }
    }

    private suspend fun shut() {
        open = false
        progress.snapTo(0f)
        moving = false
    }

    fun measured(row: Int, height: Int) {
        heights[row] = height
    }

    fun height(row: Int): Int = heights[row].takeIf { it != Unmeasured } ?: guess

    /** How far under the head [row] starts, counting what is open between. */
    fun before(row: Int): Int {
        var y = 0
        for (i in 0 until row) y += height(i) + (inner.getOrNull(i)?.edge() ?: 0)
        return y
    }

    // Every row asks several times a frame, so each step of the clock is worked
    // out once. A height learned on the way counts from the next one.
    private var reachAt = Float.NaN
    private var reach = 0

    /** How far down this sheet will open: all its rows, or the screen's worth. */
    private fun reach(at: Float): Int {
        if (at != reachAt) {
            reach = minOf(before(rows), room())
            reachAt = at
        }
        return reach
    }

    /** How far down the paper is open. */
    fun edge(): Int = when {
        moving -> progress.value.let { (it * reach(it)).roundToInt() }
        open -> before(rows)
        else -> 0
    }

    /** Open paper from [y] down to the edge; without limit once open and still. */
    fun left(y: Int): Int = when {
        moving -> edge() - y
        open -> Int.MAX_VALUE
        else -> 0
    }

    /** How far the ink of a row [height] tall at [y] has come up. */
    fun ink(y: Int, height: Int): Float {
        if (!moving) return if (open) 1f else 0f
        val from = y + height / 4
        // The last rows' ink lands with the paper, not after it.
        val over = minOf(soft, reach(progress.value) - from).coerceAtLeast(1)
        val t = ((edge() - from) / over.toFloat()).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private companion object {
        const val Unmeasured = -1
    }
}

/** Where a row stands: its number in its [fold], and, when that fold hangs under
 * a row of another, that row's own place ([under]). */
internal class FoldPlace(val fold: PaperFold, val row: Int, private val under: FoldPlace? = null) {
    val moving: Boolean get() = fold.moving || under?.fold?.moving == true

    private fun yUnder(outer: FoldPlace): Int =
        outer.fold.before(outer.row) + outer.fold.height(outer.row) + fold.before(row)

    /** Room for this row, below nothing once the edge is above it. */
    fun left(): Int = minOf(
        fold.left(fold.before(row)),
        under?.let { it.fold.left(yUnder(it)) } ?: Int.MAX_VALUE,
    )

    fun ink(height: Int): Float = minOf(
        fold.ink(fold.before(row), height),
        under?.let { it.fold.ink(yUnder(it), height) } ?: 1f,
    )

    /** The sheet's edge crosses this row, so whatever rules it off is drawn here. */
    fun atEdge(): Boolean = moving && left() <= fold.height(row)

    /** The same of the outermost sheet's edge alone: a block that holds this one
     * is ruled off there, whatever this row's own fold is doing. */
    fun atOuterEdge(): Boolean = when (under) {
        null -> atEdge()
        else -> under.fold.moving && under.fold.left(yUnder(under)) <= fold.height(row)
    }
}

/**
 * Gives the row the room its fold has opened, and its ink when that has come up.
 * With a [lift] it stands that far up into the row above, and takes less room.
 */
internal fun Modifier.unfolds(place: FoldPlace, lift: Dp = 0.dp): Modifier = this
    // Cut at the paper's edge only: a wash runs on past the sides, a lifted row
    // past its top.
    .drawWithContent {
        if (place.moving) {
            clipRect(left = -size.width, top = -lift.toPx(), right = size.width * 2f) { this@drawWithContent.drawContent() }
        } else {
            drawContent()
        }
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val up = lift.roundToPx()
        val height = (placeable.height - up).coerceAtLeast(0)
        place.fold.measured(place.row, height)
        layout(placeable.width, place.left().coerceIn(0, height)) {
            placeable.placeWithLayer(0, -up) { alpha = place.ink(height) }
        }
    }

package com.beautifulquran.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The header's marks, cut with one pen. On a shared 24-unit grid each stands
 * between the same two lines ([TOP] to [FOOT], ink included) in the same
 * weight, so back, search, the dots, the cross and the arrows align as one
 * set and turn into each other. Stock icons each bring their own size and pen.
 */
internal val HeaderGlyphSize = 26.dp

private const val GRID = 24f
private const val PEN = 1.85f
private const val TOP = 4.5f
private const val FOOT = 19.5f

/** Where a stroke's centre runs so its edge lands on [TOP] or [FOOT]. */
private const val HIGH = TOP + PEN / 2f
private const val LOW = FOOT - PEN / 2f

private fun DrawScope.at(x: Float, y: Float) = Offset(x * size.width / GRID, y * size.height / GRID)
private fun DrawScope.units(value: Float) = value * size.width / GRID

/** Points round the magnifier's ring: enough for a clean curve at any density. */
private const val RING_POINTS = 48

/**
 * The magnifier, folding into the up arrow as [up] runs 0 to 1: the ring, cut
 * where its handle meets it, closes flat along both arms while the handle
 * draws in to the right one's foot.
 */
@Composable
internal fun SearchUpGlyph(color: Color, up: () -> Float, modifier: Modifier = Modifier) {
    val ink = remember { Path() }
    Canvas(modifier.size(HeaderGlyphSize)) {
        val t = up()
        val radius = 5.1f
        val centre = HIGH + radius
        fun move(x: Float, y: Float, toX: Float, toY: Float) = at(lerp(x, toX, t), lerp(y, toY, t))
        ink.rewind()
        for (i in 0..RING_POINTS) {
            val round = i.toFloat() / RING_POINTS
            val angle = PI.toFloat() * (0.25f + 2f * round)
            // Right foot, apex, left foot, and back over the apex.
            val across = abs(1f - 2f * round) * 2f - 1f
            val point = move(
                centre + radius * cos(angle),
                centre + radius * sin(angle),
                12f + 7f * across,
                8.5f + 7f * abs(across),
            )
            if (i == 0) ink.moveTo(point.x, point.y) else ink.lineTo(point.x, point.y)
        }
        val rim = centre + radius * 0.7071f
        val joint = move(rim, rim, 19f, 15.5f)
        val end = move(LOW, LOW, 19f, 15.5f)
        ink.moveTo(joint.x, joint.y)
        ink.lineTo(end.x, end.y)
        // One path, so translucent ink never doubles where strokes meet.
        drawPath(ink, color, style = Stroke(units(PEN), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Two arms and a middle: every mark the last button takes. x, y pairs on the grid. */
private class Arms(val pen: Float, vararg val points: Float)

/** Three dots: arms of no length, under a pen as wide as a dot. */
private val Dots = Arms(
    3.5f,
    12f, TOP + 1.75f, 12f, TOP + 1.75f,
    12f, FOOT - 1.75f, 12f, FOOT - 1.75f,
    12f, 12f,
)
private val Cross = Arms(
    PEN,
    LOW, HIGH, HIGH, LOW,
    LOW, LOW, HIGH, HIGH,
    12f, 12f,
)
private val Down = Arms(
    PEN,
    19f, 8.5f, 12f, 15.5f,
    5f, 8.5f, 12f, 15.5f,
    12f, 15.5f,
)

/**
 * The dots, drawing out into the cross as [cross] runs 0 to 1, or into the
 * down arrow as [down] does. Both at once meet part-way, so search opened
 * over a lowered panel goes straight from cross to arrow.
 */
@Composable
internal fun MoreGlyph(
    color: Color,
    cross: () -> Float,
    down: () -> Float = { 0f },
    size: Dp = HeaderGlyphSize,
    modifier: Modifier = Modifier,
) {
    val ink = remember { Path() }
    Canvas(modifier.size(size)) {
        val c = cross()
        val d = down()
        fun mix(dots: Float, cross: Float, down: Float) = dots + (cross - dots) * c + (down - dots) * d
        fun point(i: Int) = at(
            mix(Dots.points[i], Cross.points[i], Down.points[i]),
            mix(Dots.points[i + 1], Cross.points[i + 1], Down.points[i + 1]),
        )
        ink.rewind()
        for (arm in 0..1) {
            val from = point(arm * 4)
            val to = point(arm * 4 + 2)
            ink.moveTo(from.x, from.y)
            // A line of no length draws no cap: a dot keeps a hair of one.
            ink.lineTo(to.x, if (to == from) to.y + 0.01f else to.y)
        }
        val middle = point(8)
        ink.moveTo(middle.x, middle.y)
        ink.lineTo(middle.x, middle.y + 0.01f)
        val pen = mix(Dots.pen, Cross.pen, Down.pen).coerceAtLeast(0f)
        drawPath(ink, color, style = Stroke(units(pen), cap = StrokeCap.Round))
    }
}

/**
 * The way back, its head opening into search's cross as [cross] runs 0 to 1
 * while its shaft draws in to the middle.
 */
@Composable
internal fun BackCloseGlyph(color: Color, cross: () -> Float, modifier: Modifier = Modifier) {
    val ink = remember { Path() }
    Canvas(modifier.size(HeaderGlyphSize)) {
        val t = cross()
        // It points back, which is to the right where the page reads that way.
        fun side(x: Float) = if (layoutDirection == LayoutDirection.Rtl) 24f - x else x
        fun point(x: Float, y: Float, toX: Float, toY: Float) = at(side(lerp(x, toX, t)), lerp(y, toY, t))
        ink.rewind()
        fun line(from: Offset, to: Offset) {
            ink.moveTo(from.x, from.y)
            ink.lineTo(to.x, to.y)
        }
        line(point(HIGH, 12f, HIGH, LOW), point(12f, HIGH, LOW, HIGH))
        line(point(HIGH, 12f, HIGH, HIGH), point(12f, LOW, LOW, LOW))
        line(point(HIGH, 12f, 12f, 12f), point(LOW, 12f, 12.01f, 12f))
        drawPath(ink, color, style = Stroke(units(PEN), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

package com.beautifulquran.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.QuietButton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * How the transport's marks turn into each other (docs/DESIGN.md, "The
 * transport's marks"). Each is one shape on a 24-unit grid whose points move,
 * drawn as one path so translucent ink never doubles. A loop always lands on
 * the picture it left from.
 */

private const val GRID = 24f

/** A corner of a filled shape, and how far it is rounded off. */
internal class Corner(val x: Float, val y: Float, val radius: Float = 0f)

private fun Path.addRounded(corners: List<Corner>, unit: Float) {
    val n = corners.size
    for (i in 0 until n) {
        val p = corners[i]
        val a = corners[(i + n - 1) % n]
        val b = corners[(i + 1) % n]
        val la = hypot(a.x - p.x, a.y - p.y)
        val lb = hypot(b.x - p.x, b.y - p.y)
        var cut = 0f
        var handle = 0f
        if (p.radius > 0f && la > 1e-3f && lb > 1e-3f) {
            val cross = (a.x - p.x) * (b.y - p.y) - (a.y - p.y) * (b.x - p.x)
            val dot = (a.x - p.x) * (b.x - p.x) + (a.y - p.y) * (b.y - p.y)
            val half = abs(atan2(cross, dot)) / 2f
            cut = minOf(p.radius / tan(half), la / 2f, lb / 2f)
            // A true arc's handles, measured back from the corner.
            handle = cut - cut * tan(half) * 4f / 3f * tan((PI.toFloat() / 2f - half) / 2f)
        }
        fun toward(q: Corner, length: Float, by: Float) =
            if (by == 0f) Offset(p.x, p.y) * unit
            else Offset(p.x + (q.x - p.x) * by / length, p.y + (q.y - p.y) * by / length) * unit
        val enter = toward(a, la, cut)
        if (i == 0) moveTo(enter.x, enter.y) else lineTo(enter.x, enter.y)
        if (cut > 0f) {
            val c1 = toward(a, la, handle)
            val c2 = toward(b, lb, handle)
            val leave = toward(b, lb, cut)
            cubicTo(c1.x, c1.y, c2.x, c2.y, leave.x, leave.y)
        }
    }
    close()
}

// ── Play and Pause ──────────────────────────────────────────────────────────

/**
 * Pause's two bars ([play] 0) or Play's back and tip (1). Both stay upright and
 * only their corners move: the left bar leans into the back of the triangle, the
 * right one draws in to its point.
 */
internal fun playPauseShapes(play: Float): List<List<Corner>> {
    // The two meet before the rest has landed: a gap closing on the long tail
    // of the landing would leave a hairline down the middle of Play.
    val met = (play * 1.3f).coerceIn(0f, 1f)
    val soft = lerp(2f, 0f, met)
    fun corner(x: Float, y: Float, toX: Float, toY: Float, radius: Float) =
        Corner(lerp(x, toX, play), lerp(y, toY, play), lerp(2f, radius, play))
    fun seam(x: Float, y: Float, toX: Float, toY: Float) =
        Corner(lerp(x, toX, met), lerp(y, toY, play), soft)
    return listOf(
        listOf(
            corner(6f, 5f, 8f, 5f, 1.1f),
            seam(10f, 5f, 12.63f, 7.93f),
            seam(10f, 19f, 12.63f, 16.07f),
            corner(6f, 19f, 8f, 19f, 1.1f),
        ),
        listOf(
            seam(14f, 5f, 12.57f, 7.93f),
            corner(18f, 5f, 18.2f, 11.5f, 0.8f),
            corner(18f, 19f, 18.2f, 12.5f, 0.8f),
            seam(14f, 19f, 12.57f, 16.07f),
        ),
    )
}

/**
 * Pause's two bars close up into Play's back and tip, without turning. While
 * sound is on its way a fine ring turns round the mark, which already shows
 * Pause: that is what a tap does. The spoken label follows the shape shown:
 * while another chapter plays, a sheet's button shows Play and must not be
 * announced as Pause (#725).
 */
@Composable
internal fun PlayPauseGlyph(playing: Boolean, buffering: Boolean, tint: Color) {
    val play by animateFloatAsState(
        if (playing) 0f else 1f, PaperPhysics.turn(0.0005f), label = "playPause",
    )
    // Most waits are too short to be worth a ring.
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(buffering) {
        if (buffering) delay(WAIT_BEFORE_RING_MS)
        waiting = buffering
    }
    val ring = animateFloatAsState(
        if (waiting) 1f else 0f,
        if (waiting) PaperPhysics.ink() else PaperPhysics.inkOut(),
        label = "waitRing",
    )
    val ink = remember { Path() }
    Box(contentAlignment = Alignment.Center) {
        if (waiting || ring.value > 0f) WaitRing(tint) { ring.value }
        Canvas(
            Modifier
                .size(34.dp)
                .semantics {
                    contentDescription = if (playing) "Pause" else "Play"
                    if (waiting) stateDescription = "Loading"
                },
        ) {
            ink.rewind()
            playPauseShapes(play).forEach { ink.addRounded(it, size.width / GRID) }
            drawPath(ink, tint)
        }
    }
}

private const val WAIT_BEFORE_RING_MS = 180L

@Composable
private fun WaitRing(tint: Color, alpha: () -> Float) {
    val turn by rememberInfiniteTransition(label = "waitRing").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "waitRing",
    )
    Canvas(Modifier.size(48.dp)) {
        val pen = 1.75.dp.toPx()
        drawArc(
            color = tint,
            startAngle = turn - 90f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(pen / 2f, pen / 2f),
            size = Size(size.width - pen, size.height - pen),
            alpha = alpha().coerceIn(0f, 1f),
            style = Stroke(pen, cap = StrokeCap.Round),
        )
    }
}

// ── Back and Forward ────────────────────────────────────────────────────────

private const val PITCH = 9f

/**
 * The two arrowheads as a belt, [phase] places along: one leaves through the
 * front edge, one takes its place, a new one grows in behind. Whole phases
 * are all the same picture.
 */
internal fun skipShapes(phase: Float): List<List<Corner>> {
    val f = phase - floor(phase)
    fun head(base: Float, scale: Float) = listOf(
        Corner(base, 12f - 6f * scale, scale),
        Corner(base + 8.4f * scale, 12f, scale),
        Corner(base, 12f + 6f * scale, scale),
    )
    // Gone before the others land, so no speck waits at the edge.
    val leaving = (1f - f / 0.8f).coerceAtLeast(0f)
    return listOf(head(4f, f), head(4f + PITCH * f, 1f), head(4f + PITCH * (1f + f), leaving))
        .filter { it[1].x - it[0].x > 0.05f }
}

/** How far a play bar's skip targets reach outward, past their 48 dp slot. */
internal val SkipOutwardTap = 12.dp

/**
 * Back or Forward. Each tap runs the arrowheads round once; quick taps add up.
 * [outwardTap] widens the hit box past [slotWidth] on the side away from Play —
 * left for Back, right for Forward. The arrowheads stay centred on the plain
 * [slotWidth] slot, so the caller must absorb [outwardTap] on the outer side
 * (a gap shrunk by the same amount, or solved slack in the row) or every
 * neighbour shifts outward by it. Callers using it pass height only in
 * [modifier]; the width comes from [slotWidth] + [outwardTap] here.
 */
@Composable
internal fun SkipButton(
    forward: Boolean,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outwardTap: Dp = 0.dp,
    slotWidth: Dp = 48.dp,
) {
    var goal by remember { mutableFloatStateOf(0f) }
    val phase by animateFloatAsState(goal, PaperPhysics.turn(0.0005f), label = "skip")
    val ink = remember { Path() }
    QuietButton(
        onClick = {
            goal += 1f
            onClick()
        },
        enabled = enabled,
        modifier = if (outwardTap > 0.dp) modifier.width(slotWidth + outwardTap) else modifier,
    ) {
        Canvas(
            Modifier
                .size(24.dp)
                .offset(x = if (forward) -outwardTap / 2 else outwardTap / 2)
                .semantics { contentDescription = label },
        ) {
            ink.rewind()
            skipShapes(phase).forEach { ink.addRounded(it, size.width / GRID) }
            scale(scaleX = if (forward) 1f else -1f, scaleY = 1f) { drawPath(ink, tint) }
        }
    }
}

// ── Repeat ──────────────────────────────────────────────────────────────────

/** The loop the two arrows run on: 14 by 10, its corners rounded by [BEND]. */
private const val LEFT = 5f
private const val ABOVE = 7f
private const val WIDE = 14f
private const val HIGH = 10f
private const val BEND = 2f
private val ARC = BEND * PI.toFloat() / 2f

/** Once round. */
internal val RepeatLap = 2f * (WIDE + HIGH - 4f * BEND) + 4f * ARC

/** The point [along] the loop, clockwise from the top edge's left end. */
internal fun repeatTrack(along: Float): Offset {
    var s = along.mod(RepeatLap)
    val right = LEFT + WIDE
    val foot = ABOVE + HIGH
    val across = WIDE - 2f * BEND
    val down = HIGH - 2f * BEND
    fun bend(cx: Float, cy: Float, from: Float): Offset {
        val a = from + s / BEND
        return Offset(cx + BEND * cos(a), cy + BEND * sin(a))
    }
    val quarter = PI.toFloat() / 2f
    if (s < across) return Offset(LEFT + BEND + s, ABOVE)
    s -= across
    if (s < ARC) return bend(right - BEND, ABOVE + BEND, -quarter)
    s -= ARC
    if (s < down) return Offset(right, ABOVE + BEND + s)
    s -= down
    if (s < ARC) return bend(right - BEND, foot - BEND, 0f)
    s -= ARC
    if (s < across) return Offset(right - BEND - s, foot)
    s -= across
    if (s < ARC) return bend(LEFT + BEND, foot - BEND, quarter)
    s -= ARC
    if (s < down) return Offset(LEFT, foot - BEND - s)
    s -= down
    return bend(LEFT + BEND, ABOVE + BEND, 2f * quarter)
}

private const val REPEAT_PEN = 2f
private const val ARROW_SAMPLES = 26

/** One arrow, tail to head, as a single outline: [neck] is where its head begins. */
private fun Path.addArrow(neck: Float, unit: Float) {
    val length = RepeatLap / 2f - 8f
    val half = REPEAT_PEN / 2f
    fun heading(s: Float): Offset {
        val d = repeatTrack(s + 0.05f) - repeatTrack(s - 0.05f)
        return d / d.getDistance()
    }
    fun side(s: Float, off: Float): Offset {
        val h = heading(s)
        return (repeatTrack(s) + Offset(-h.y, h.x) * off) * unit
    }
    fun line(p: Offset) = lineTo(p.x, p.y)
    side(neck, half).let { moveTo(it.x, it.y) }
    for (i in ARROW_SAMPLES - 1 downTo 0) line(side(neck - length + length * i / ARROW_SAMPLES, half))
    // The round end of the pen.
    val tail = neck - length
    val back = heading(tail)
    val across = Offset(-back.y, back.x)
    for (i in 1..7) {
        val a = PI.toFloat() * i / 8f
        line((repeatTrack(tail) + across * (half * cos(a)) - back * (half * sin(a))) * unit)
    }
    for (i in 0..ARROW_SAMPLES) line(side(tail + length * i / ARROW_SAMPLES, -half))
    // The head looks a little ahead, so it leans into a bend instead of snapping round.
    val ahead = repeatTrack(neck + 2f) - repeatTrack(neck - 0.5f)
    val way = ahead / ahead.getDistance()
    val wing = Offset(-way.y, way.x) * 3f
    val root = repeatTrack(neck)
    line((root - wing) * unit)
    line((root + way * 3.6f) * unit)
    line((root + wing) * unit)
    close()
}

internal enum class RepeatShown { OFF, MANY, ONE }

/**
 * Repeat's two arrows run once round their loop whenever the mode changes:
 * onward when it turns on or changes kind, back the way they came when it
 * turns off. The "1" is written in and taken out along its own stroke.
 */
@Composable
internal fun RepeatGlyph(shown: RepeatShown, rest: Color, lit: Color, size: Dp = 22.dp) {
    var last by remember { mutableStateOf(shown) }
    var goal by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shown) {
        if (shown != last) {
            goal += if (shown == RepeatShown.OFF) -1f else 1f
            last = shown
        }
    }
    val lap by animateFloatAsState(goal, PaperPhysics.lap(0.0005f), label = "repeatLap")
    val one by animateFloatAsState(
        if (shown == RepeatShown.ONE) 1f else 0f, PaperPhysics.turn(0.001f), label = "repeatOne",
    )
    // Between two live colours, so a theme change is never chased by this ink.
    val glow by animateFloatAsState(
        if (shown == RepeatShown.OFF) 0f else 1f, PaperPhysics.turn(0.001f), label = "repeatLit",
    )
    val ink = remember { Path() }
    val figure = remember { Path() }
    Canvas(
        Modifier
            .size(size)
            .semantics { contentDescription = "Repeat" },
    ) {
        val unit = this.size.width / GRID
        val color = lerp(rest, lit, glow)
        // At rest the top arrow's head begins at x = 17, as the track turns.
        val neck = WIDE - 2f * BEND + lap * RepeatLap
        ink.rewind()
        ink.addArrow(neck, unit)
        ink.addArrow(neck + RepeatLap / 2f, unit)
        drawPath(ink, color)
        // The pen lifts before the stroke runs out, so no dot is left behind.
        val written = (one - 0.15f) / 0.85f
        if (written > 0f) {
            figure.rewind()
            figure.addStroke(OneStroke, written, unit)
            drawPath(
                figure, color,
                style = Stroke(1.6f * unit * (written * 4f).coerceAtMost(1f), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private val OneStroke = listOf(Offset(10.9f, 10.5f), Offset(12.4f, 9.7f), Offset(12.4f, 14.3f))

/** The first [part] of a pen stroke through [points]. */
private fun Path.addStroke(points: List<Offset>, part: Float, unit: Float) {
    var left = points.zipWithNext { a, b -> (b - a).getDistance() }.sum() * part.coerceIn(0f, 1f)
    moveTo(points[0].x * unit, points[0].y * unit)
    for ((a, b) in points.zipWithNext()) {
        val length = (b - a).getDistance()
        val to = a + (b - a) * (left / length).coerceAtMost(1f)
        lineTo(to.x * unit, to.y * unit)
        left -= length
        if (left <= 0f) return
    }
}

// ── Speed ───────────────────────────────────────────────────────────────────

/**
 * Which character of [old] each character of [new] is carried over from, or -1
 * for a new one: the longest run they share in order, so in 1.25× → 1.5× only
 * the 2 leaves and the 5 slides up to the point.
 */
internal fun carriedFrom(old: String, new: String): IntArray {
    val best = Array(old.length + 1) { IntArray(new.length + 1) }
    for (i in old.indices.reversed()) for (j in new.indices.reversed()) {
        best[i][j] = if (old[i] == new[j]) 1 + best[i + 1][j + 1] else maxOf(best[i + 1][j], best[i][j + 1])
    }
    val from = IntArray(new.length) { -1 }
    var i = 0
    var j = 0
    while (i < old.length && j < new.length) {
        when {
            old[i] == new[j] -> from[j++] = i++
            best[i + 1][j] >= best[i][j + 1] -> i++
            else -> j++
        }
    }
    return from
}

private class SpeedInk(val char: Char, val layout: TextLayoutResult, x: Float, there: Float) {
    /** Left edge from the label's middle, px. */
    val x = Animatable(x, 0.05f)

    /** 0 out of sight, 1 in its place. */
    val there = Animatable(there, 0.002f)

    /** Which way it rolls: 1 waits below or leaves below, -1 above. */
    var side = 0f
    var leaving = false
}

private class SpeedLabel(private val measurer: TextMeasurer, private val style: TextStyle, first: String) {
    val glyphs = mutableStateListOf<SpeedInk>()
    val width: Animatable<Float, *>
    private var label = first

    init {
        val whole = measurer.measure(first, style)
        width = Animatable(whole.size.width.toFloat(), 0.05f)
        first.forEachIndexed { i, c -> glyphs += ink(c, place(whole, i), there = 1f) }
    }

    private fun ink(char: Char, x: Float, there: Float) =
        SpeedInk(char, measurer.measure(char.toString(), style), x, there)

    private fun place(whole: TextLayoutResult, i: Int) = whole.getBoundingBox(i).left - whole.size.width / 2f

    fun show(next: String, faster: Boolean, scope: CoroutineScope) {
        if (next == label) return
        val whole = measurer.measure(next, style)
        val old = glyphs.filter { !it.leaving }
        val from = carriedFrom(old.map { it.char }.joinToString(""), next)
        val way = if (faster) 1f else -1f
        old.forEachIndexed { i, glyph ->
            if (i !in from) {
                glyph.leaving = true
                glyph.side = -way
                scope.launch {
                    glyph.there.animateTo(0f, PaperPhysics.turn(0.002f))
                    glyphs.remove(glyph)
                }
            }
        }
        val coming = next.mapIndexed { j, c ->
            val x = place(whole, j)
            if (from[j] >= 0) {
                old[from[j]].also { scope.launch { it.x.animateTo(x, PaperPhysics.turn(0.05f)) } }
            } else {
                ink(c, x, there = 0f).also {
                    it.side = way
                    scope.launch { it.there.animateTo(1f, PaperPhysics.turn(0.002f)) }
                }
            }
        }
        val going = glyphs.filter { it.leaving }
        glyphs.clear()
        glyphs += going + coming
        scope.launch { width.animateTo(whole.size.width.toFloat(), PaperPhysics.turn(0.05f)) }
        label = next
    }
}

/**
 * The speed, as figures that move: those both speeds share slide to their new
 * places, the rest roll through, upward when it gets faster and downward when
 * it slows. Set smaller, never wrapped, where the slot is narrower than it.
 */
@Composable
internal fun SpeedGlyph(
    speed: Float,
    label: String,
    active: Boolean,
    rest: Color,
    lit: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val figures = remember(measurer, style) { SpeedLabel(measurer, style, label) }
    var lastSpeed by remember { mutableFloatStateOf(speed) }
    // A scope that outlives one change, so a quick second tap keeps the speed
    // the figures already have.
    val scope = rememberCoroutineScope()
    LaunchedEffect(figures, label) {
        figures.show(label, faster = speed > lastSpeed, scope)
        lastSpeed = speed
    }
    val glow by animateFloatAsState(if (active) 1f else 0f, PaperPhysics.turn(0.001f), label = "speedLit")
    Canvas(
        modifier
            .fillMaxSize()
            .semantics { text = AnnotatedString(label) },
    ) {
        val color = lerp(rest, lit, glow)
        val fit = (size.width / figures.width.value).coerceAtMost(1f)
        scale(fit) { figures.glyphs.forEach { drawFigure(it, color) } }
    }
}

/** A lining figure's height in ems, near enough alike in every face set here. */
private const val FIGURE_HEIGHT = 0.65f

private fun DrawScope.drawFigure(glyph: SpeedInk, color: Color) {
    val there = glyph.there.value.coerceIn(0f, 1f)
    val high = glyph.layout.size.height.toFloat()
    // Centred by the figure, not its line box, on the marks beside it.
    val figure = glyph.layout.layoutInput.style.fontSize.toPx() * FIGURE_HEIGHT
    drawText(
        glyph.layout,
        color = color,
        topLeft = Offset(
            center.x + glyph.x.value,
            center.y + figure / 2f - glyph.layout.firstBaseline + glyph.side * (1f - there) * high * 0.55f,
        ),
        // Clear before it reaches the figure taking its place.
        alpha = there * there,
    )
}

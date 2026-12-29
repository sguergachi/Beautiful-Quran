package com.beautifulquran.ui.settings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.quietClickable

/**
 * How much of a recitation is on this device: one ring of page ink, faint all
 * the way round and dark, clockwise from the top, to the [share] kept. The same
 * mark goes round a voice's portrait and beside each of its chapters.
 *
 * Empty, part full and whole are the same ring: one width, one ink, two
 * strengths. Only how far the dark runs ever changes.
 *
 * A chapter's ring is a button and always there. A portrait's is only a gauge,
 * so with nothing to gauge it is left off ([whenEmpty]): seventeen empty circles
 * down the page looked like seventeen things to select.
 *
 * It is centred on whatever it stands behind and takes no
 * room of its own.
 */
@Composable
internal fun Modifier.keptRing(
    share: Float,
    diameter: Dp,
    stroke: Dp,
    whenEmpty: Boolean = true,
    /** The bin inside may ask: the ring takes the same red as the drop reaches it. */
    drop: RedDrop? = null,
    /** How much of it to draw, asked while drawing: a portrait's fades as the
     * wheels under it come out ([RingCarry]). */
    strength: () -> Float = { 1f },
): Modifier {
    val ink = MaterialTheme.colorScheme.onSurface
    val red = lettingGoInk()
    val kept = animateFloatAsState(share, tween(240), label = "kept ring")
    val present = animateFloatAsState(if (whenEmpty || share > 0f) 1f else 0f, tween(240), label = "ring present")
    return drawBehind {
        keptRingArcs(ink, center, diameter.toPx(), stroke.toPx(), kept.value, present.value * strength()) { rest, asking ->
            if (drop == null) SolidColor(rest) else with(drop) { ink(rest, red.copy(alpha = asking)) }
        }
    }
}

/** The ring itself: dark to the [share], faint the rest of the way round. */
internal fun DrawScope.keptRingArcs(
    ink: Color,
    centre: Offset,
    diameter: Float,
    stroke: Float,
    share: Float,
    strength: Float,
    brush: (rest: Color, asking: Float) -> Brush = { rest, _ -> SolidColor(rest) },
) {
    if (strength <= 0f) return
    val radius = (diameter - stroke) / 2f
    val sweep = 360f * share.coerceIn(0f, 1f)
    // Two arcs end to end, not one over the other: the dark part would
    // otherwise carry the faint one's ink as well.
    fun arc(from: Float, degrees: Float, alpha: Float, asking: Float) = drawArc(
        brush = brush(ink.copy(alpha = alpha * strength), asking),
        startAngle = from - 90f,
        sweepAngle = degrees,
        useCenter = false,
        topLeft = Offset(centre.x - radius, centre.y - radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(stroke),
    )
    if (sweep < 360f) arc(sweep, 360f - sweep, RingRestAlpha, asking = RingAskingRestAlpha)
    if (sweep > 0f) arc(0f, sweep, RingKeptAlpha, asking = 1f)
}

/**
 * A whole download control in one mark: its [keptRing], and inside it the one
 * obvious next step. An arrow down fetches it or takes it up again, two bars
 * hold it, a bin lets go of what is all here. The bin asks first: pressed, it
 * takes a [RedDrop] and the words beside it turn red ([armed]), and the next
 * press deletes. Where
 * a tap is already taken, [onHold] brings up the same red bin.
 *
 * The arrow, never a play triangle: on this page that would promise sound. The
 * bin, not a tick: the closed ring already says a chapter is whole, and a tick
 * that deleted when pressed was a trap.
 */
@Composable
internal fun KeptWheel(
    share: Float,
    /** "Download", "Download all", "Resume", "Pause", or "Delete" once it is whole. */
    action: String,
    /** What a press does, for TalkBack: the ring itself carries no words. */
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The bin is red, and the next press deletes. */
    armed: Boolean = false,
    onHold: (() -> Unit)? = null,
    /** Set where this wheel comes out from under the reciter's portrait. */
    ringEnd: RingCarry.End? = null,
) {
    val glyph = when {
        armed || action == "Delete" -> WheelGlyph.Bin
        action == "Pause" -> WheelGlyph.Pause
        else -> WheelGlyph.Arrow
    }
    val drop = rememberRedDrop(armed)
    if (ringEnd != null) {
        val ink = MaterialTheme.colorScheme.onSurface
        val green = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else WaitingAlpha)
        SideEffect {
            ringEnd.wheel = { centre, edge ->
                keptRingArcs(ink, centre, WheelDp.dp.toPx(), KeptRingStrokeDp.dp.toPx(), share, 1f) { rest, _ -> edge(rest) }
                wheelGlyph(glyph, centre, edge(green))
            }
        }
    }
    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                // It asks for a second press, so it is read out when it comes.
                if (armed) liveRegion = LiveRegionMode.Polite
                if (enabled && onHold != null) onLongClick(label = "Delete", action = null)
            }
            .quietClickable(
                enabled = enabled,
                role = Role.Button,
                onLongClick = onHold,
                onClick = onClick,
            )
            .heightIn(min = 48.dp)
            .ringEnd(ringEnd)
            .keptRing(
                share,
                diameter = WheelDp.dp,
                stroke = KeptRingStrokeDp.dp,
                drop = drop,
                strength = { ringEnd?.ink() ?: 1f },
            )
            .redPool(drop, within = (WheelDp / 2f).dp),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(glyph, animationSpec = tween(GlyphMs), label = "wheel glyph") {
            WheelMark(it, enabled, drop, strength = { ringEnd?.ink() ?: 1f })
        }
    }
}

/** The bare bin that clears all storage: no ring, since nothing is gauged. */
@Composable
internal fun ClearMark(
    description: String,
    armed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drop = rememberRedDrop(armed)
    Box(
        modifier = modifier
            .size(48.dp)
            .semantics {
                contentDescription = description
                if (armed) liveRegion = LiveRegionMode.Polite
            }
            .quietClickable(enabled = enabled, role = Role.Button, onClick = onClick),
        // A mark right after its line, as a star after a name; the target runs on.
        contentAlignment = Alignment.CenterStart,
    ) { WheelMark(WheelGlyph.Bin, enabled, drop, Modifier.padding(start = 6.dp).redPool(drop, within = (WheelDp / 2f).dp)) }
}

/** The red of a bin that will delete on the next press, and of the words that say so. */
@Composable
internal fun lettingGoInk(): Color = LocalQuranAccents.current.bookmarkRibbon

/** Green, every one of them: each is something to press. Red where the [drop] has run. */
@Composable
private fun WheelMark(
    glyph: WheelGlyph,
    enabled: Boolean,
    drop: RedDrop,
    modifier: Modifier = Modifier,
    strength: () -> Float = { 1f },
) {
    val green = MaterialTheme.colorScheme.primary
    val red = lettingGoInk()
    Canvas(modifier.size(WheelGlyphDp.dp).alpha(if (enabled) 1f else WaitingAlpha)) {
        wheelGlyph(glyph, center, with(drop) { ink(green, red) }, strength())
    }
}

private fun DrawScope.wheelGlyph(glyph: WheelGlyph, centre: Offset, ink: Brush, strength: Float = 1f) {
    if (strength <= 0f) return
    glyph.strokes.forEach { points ->
        val path = Path()
        points.forEachIndexed { n, (x, y) ->
            val px = centre.x + x.dp.toPx()
            val py = centre.y + y.dp.toPx()
            if (n == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(
            path, ink, strength,
            style = Stroke(KeptRingStrokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * The wheel's three marks as pen strokes, in dp from the ring's centre. Drawn
 * here and not taken from the icon set, whose pause bars are twice as thick as
 * its other strokes: one pen, so they weigh the same as each other.
 */
private enum class WheelGlyph(vararg val strokes: List<Pair<Float, Float>>) {
    Arrow(listOf(0f to -4.6f, 0f to 4.6f), listOf(-4f to 0.6f, 0f to 4.6f, 4f to 0.6f)),
    Pause(listOf(-2.4f to -4f, -2.4f to 4f), listOf(2.4f to -4f, 2.4f to 4f)),
    Bin(
        listOf(-5f to -3.2f, 5f to -3.2f),
        listOf(-1.7f to -3.2f, -1.7f to -5.6f, 1.7f to -5.6f, 1.7f to -3.2f),
        listOf(-3.8f to -3.2f, -3.1f to 5.4f, 3.1f to 5.4f, 3.8f to -3.2f),
    ),
}

private const val GlyphMs = 110

/** The mark of a wheel that cannot be pressed just now. */
private const val WaitingAlpha = 0.4f
internal const val WheelDp = 28
private const val WheelGlyphDp = 15

/** One pen for the ring and the mark inside it, so they weigh the same. */
internal const val KeptRingStrokeDp = 2
private const val RingKeptAlpha = 0.62f
private const val RingRestAlpha = 0.13f
private const val RingAskingRestAlpha = 0.34f

/** The ink a chapter's facts take once any of it is being kept. */
internal const val KeptInkAlpha = 0.72f

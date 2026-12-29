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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.quietClickable

/**
 * How much of a recitation is on this device: one ring of page ink, faint all
 * the way round and dark, clockwise from the top, to the [share] kept. The same
 * mark goes round a voice's portrait and beside each of its chapters.
 *
 * Empty, part full and whole are the same ring: one width, one ink, two
 * strengths. Only how far the dark runs ever changes.
 *
 * It is centred on whatever it stands behind and takes no
 * room of its own.
 */
@Composable
internal fun Modifier.keptRing(share: Float, diameter: Dp, stroke: Dp): Modifier {
    val ink = MaterialTheme.colorScheme.onSurface
    val kept = animateFloatAsState(share, tween(240), label = "kept ring")
    return drawBehind {
        val width = stroke.toPx()
        val radius = (diameter.toPx() - width) / 2f
        val sweep = 360f * kept.value.coerceIn(0f, 1f)
        // Two arcs end to end, not one over the other: the dark part would
        // otherwise carry the faint one's ink as well.
        fun arc(from: Float, degrees: Float, alpha: Float) = drawArc(
            color = ink.copy(alpha = alpha),
            startAngle = from - 90f,
            sweepAngle = degrees,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width),
        )
        if (sweep < 360f) arc(sweep, 360f - sweep, RingRestAlpha)
        if (sweep > 0f) arc(0f, sweep, RingKeptAlpha)
    }
}

/**
 * A whole download control in one mark: its [keptRing], and inside it the one
 * obvious next step. An arrow down fetches it or takes it up again, two bars
 * hold it, a tick says it is all here. Letting go is two taps on the same spot:
 * the first turns the tick into a cross ([armed]), the second deletes. Where a
 * tap is already taken, [onHold] brings up the same cross.
 *
 * The arrow, never a play triangle: on this page that would promise sound. The
 * tick, never a bin: a kept chapter is good news, and a column of bins is not.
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
    /** The cross is up, and the next press deletes. */
    armed: Boolean = false,
    onHold: (() -> Unit)? = null,
) {
    val glyph = when {
        armed -> WheelGlyph.Cross
        action == "Pause" -> WheelGlyph.Pause
        action == "Delete" -> WheelGlyph.Tick
        else -> WheelGlyph.Arrow
    }
    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                // The cross asks for a second press, so it is read out when it comes.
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
            .keptRing(share, diameter = WheelDp.dp, stroke = WheelStrokeDp.dp),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(glyph, animationSpec = tween(GlyphMs), label = "wheel glyph") { WheelMark(it, enabled) }
    }
}

/** The bare cross that clears all storage: no ring, since nothing is gauged. */
@Composable
internal fun ClearMark(
    description: String,
    armed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
    ) { WheelMark(WheelGlyph.Cross, enabled, Modifier.padding(start = 6.dp)) }
}

/** Green, every one of them: each is something to press. */
@Composable
private fun WheelMark(glyph: WheelGlyph, enabled: Boolean, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(WheelGlyphDp.dp).alpha(if (enabled) 1f else 0.4f)) {
        glyph.strokes.forEach { points ->
            val path = Path()
            points.forEachIndexed { n, (x, y) ->
                val px = center.x + x.dp.toPx()
                val py = center.y + y.dp.toPx()
                if (n == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path, ink,
                style = Stroke(WheelStrokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/**
 * The wheel's four marks as pen strokes, in dp from the ring's centre. Drawn
 * here and not taken from the icon set, whose pause bars are twice as thick as
 * its other strokes: one pen, so they weigh the same as each other.
 */
private enum class WheelGlyph(vararg val strokes: List<Pair<Float, Float>>) {
    Arrow(listOf(0f to -4.6f, 0f to 4.6f), listOf(-4f to 0.6f, 0f to 4.6f, 4f to 0.6f)),
    Pause(listOf(-2.4f to -4f, -2.4f to 4f), listOf(2.4f to -4f, 2.4f to 4f)),
    Tick(listOf(-4.6f to 0.4f, -1.5f to 3.5f, 4.6f to -3.2f)),
    Cross(listOf(-3.6f to -3.6f, 3.6f to 3.6f), listOf(3.6f to -3.6f, -3.6f to 3.6f)),
}

private const val GlyphMs = 110
private const val WheelDp = 28
private const val WheelGlyphDp = 15

/** One pen for the ring and the mark inside it, so they weigh the same. */
private const val WheelStrokeDp = 2
private const val RingKeptAlpha = 0.62f
private const val RingRestAlpha = 0.13f

/** The ink a chapter's facts take once any of it is being kept. */
internal const val KeptInkAlpha = 0.72f

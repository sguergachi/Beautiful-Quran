package com.beautifulquran.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.oneSpace
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Ties the ring round a portrait to the wheel under it that says the same thing.
 * As the reciter's [fold] opens, the portrait's ring fades and the wheel, whole,
 * comes out from underneath the portrait to its row; as it closes, the wheel goes
 * back under and the ring returns. Several styles each have theirs come out.
 *
 * It leaves with the fold but on a clock of its own ([PaperPhysics.turn]): paper
 * is most of the way open in a tenth of a second, too quick to see where a wheel
 * came from. Touched half-way, it turns round where it is, as the fold does.
 *
 * The list draws the wheels on their way ([draw]): the rows they pass between are
 * cut at the paper's edge and could not, and closing, they are gone before the
 * wheels are home.
 */
internal class RingCarry(private val fold: PaperFold, feet: List<Int>) {
    private val travel = Animatable(0f)
    private var flying by mutableStateOf(false)

    /** The portrait. */
    val head = End { headInk() }
    private val feet: Map<Int, End> = feet.associateWith { id -> End { footInk(id) } }

    /** The wheel in the row of one of the reciter's recordings. */
    fun foot(reciterId: Int): End = feet.getValue(reciterId)

    /** Folds or unfolds, and sends the wheels with it. */
    suspend fun toggle() = coroutineScope {
        val opening = !fold.open
        launch {
            val still = !flying
            flying = true
            // As the fold does: the first frame has rows to bring in.
            if (still) withFrameNanos { }
            travel.animateTo(if (opening) 1f else 0f, PaperPhysics.turnFraction)
            flying = false
            feet.values.forEach { it.under = Offset.Unspecified }
        }
        fold.toggle()
    }

    /** One place a ring rests. */
    class End(private val inkNow: () -> Float) {
        var at by mutableStateOf<LayoutCoordinates?>(null)

        /** Draws a wheel, ring and mark, about a point, through the given edge. */
        internal var wheel: (DrawScope.(centre: Offset, edge: (Color) -> Brush) -> Unit)? = null

        /** How far from the portrait it was last seen: a closing row leaves the
         * list before its wheel is home. */
        internal var under = Offset.Unspecified

        /** How much of its ring this place draws itself. Asked while drawing. */
        fun ink(): Float = inkNow()

        val placed: Boolean get() = at?.isAttached == true
    }

    private fun carries(foot: End): Boolean =
        flying && head.placed && (foot.placed || foot.under.isSpecified)

    // Open, the wheels below say it, and the portrait goes without.
    private fun headInk(): Float = when {
        flying -> (1f - HeadFade * travel.value).coerceIn(0f, 1f)
        fold.open -> 0f
        else -> 1f
    }

    private fun footInk(id: Int): Float = if (carries(foot(id))) 0f else 1f

    /** The wheels on their way, in the coordinates of the [list] that draws them. */
    fun DrawScope.draw(list: LayoutCoordinates) {
        if (!flying) return
        val portrait = head.at?.takeIf { it.isAttached } ?: return
        val from = list.centreOf(portrait)
        feet.values.forEach { foot ->
            if (!carries(foot)) return@forEach
            foot.at?.takeIf { it.isAttached }?.let { foot.under = list.centreOf(it) - from }
            val centre = from + wheelUnder(travel.value, foot.under, HiddenDp.dp.toPx())
            foot.wheel?.invoke(this, centre) { ink -> pastPortrait(ink, from) }
        }
    }

    /** [ink] that is not there under the portrait at [centre], and comes up softly
     * just outside its edge. */
    private fun DrawScope.pastPortrait(ink: Color, centre: Offset): Brush {
        val edge = (PortraitRingDp / 2f).dp.toPx()
        val whole = edge + EdgeSoftDp.dp.toPx()
        val none = ink.copy(alpha = 0f)
        return Brush.radialGradient(
            *oneSpace(0f to none, edge / whole to none, 1f to ink),
            center = centre,
            radius = whole,
        )
    }

    private fun LayoutCoordinates.centreOf(end: LayoutCoordinates): Offset =
        localPositionOf(end, Offset(end.size.width / 2f, end.size.height / 2f))

    internal companion object {
        /** How far below the portrait's centre a wheel can lie and be wholly under it. */
        const val HiddenDp = (PortraitRingDp - WheelDp) / 2

        /** Over how much paper a wheel's ink comes up as it leaves the portrait's edge. */
        const val EdgeSoftDp = 10

        /** The portrait's ring is gone before the wheel has landed. */
        private const val HeadFade = 1.6f
    }
}

/**
 * Where a wheel is, from the portrait's centre, [along] its way: from [hidden]
 * below it (0), to its row, [row] away (1).
 */
internal fun wheelUnder(along: Float, row: Offset, hidden: Float): Offset {
    val start = Offset(0f, hidden)
    return start + (row - start) * along.coerceIn(0f, 1f)
}

/** Tells [end] where its ring rests. */
@Composable
internal fun Modifier.ringEnd(end: RingCarry.End?): Modifier {
    if (end == null) return this
    DisposableEffect(end) { onDispose { end.at = null } }
    return onPlaced { end.at = it }
}

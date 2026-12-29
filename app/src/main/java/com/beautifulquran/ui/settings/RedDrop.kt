package com.beautifulquran.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.ShippedNuqtaParams
import com.beautifulquran.ui.theme.nuqtaDropPath
import com.beautifulquran.ui.theme.nuqtaDropRadii
import com.beautifulquran.ui.theme.nuqtaFeather
import com.beautifulquran.ui.theme.nuqtaFingers
import com.beautifulquran.ui.theme.nuqtaFront
import com.beautifulquran.ui.theme.oneSpace
import kotlin.math.pow

/**
 * The drop of red ink a bin takes when it asks to be pressed again. It is the
 * nuqta's drop (docs/DESIGN.md, "one drop of ink") in the ribbon's red: it lands
 * a little off the can's centre, runs out fast along the paper's fibres and
 * creeps to a stop. The can and then its ring take the red as the front reaches
 * them, and the drop itself thins as it spreads and is gone when it settles.
 * Letting go lifts the red as a whole; the spread never runs backwards.
 */
@Stable
internal class RedDrop(asking: Boolean) {
    private val clock = Animatable(if (asking) 1f else 0f)
    private val pigment = Animatable(if (asking) 1f else 0f)

    suspend fun ask(asking: Boolean) {
        if (asking) {
            // Asked again while drying: a fresh drop, not the old one revived.
            if (pigment.value < 1f) clock.snapTo(0f)
            pigment.snapTo(1f)
            clock.animateTo(1f, tween(Drop.spreadMs, easing = LinearEasing))
        } else {
            pigment.animateTo(0f, tween(Drop.liftMs, easing = Drop.lift.easing()))
        }
    }

    /**
     * What a pen line round [DrawScope.center] is drawn with: [rest] where the
     * drop has not been, [red] where it has. Mixed here, at the draw, and never
     * by `animateColorAsState`: on a wide-gamut window the red is Display P3 and
     * the inks at rest are sRGB, and that call swaps its animation when the
     * colour space changes without telling whoever draws the old one. A Pixel's
     * bin stayed green inside a red ring.
     */
    fun DrawScope.ink(rest: Color, red: Color): Brush {
        val t = clock.value
        val wet = lerp(rest, red, pigment.value)
        if (t <= 0f || pigment.value <= 0f) return SolidColor(rest)
        if (t >= 1f) return SolidColor(wet)
        return Brush.radialGradient(
            *oneSpace(0f to wet, 1f - nuqtaFeather(t, Drop) to wet, 1f to rest),
            center = landing(),
            radius = (redDropFrontDp(t).dp.toPx()).coerceAtLeast(0.5f),
        )
    }

    /**
     * The wet drop itself, on the paper under the can, and never past [within]
     * of its centre. Its edge fades out over half its width: a drop this small
     * with a rim of its own is a bubble.
     */
    fun DrawScope.drawPool(red: Color, within: Float) {
        val t = clock.value
        val density = redDropPool(t) * pigment.value
        if (t <= 0f || density <= 0f) return
        val radii = nuqtaDropRadii(t, Drop, Fibres)
        val full = RedDropDp.dp.toPx()
        val pool = nuqtaDropPath(landing(), full, radii)
        val fades = Brush.radialGradient(
            *oneSpace(
                0f to red.copy(alpha = density),
                0.5f to red.copy(alpha = density * 0.7f),
                1f to red.copy(alpha = 0f),
            ),
            center = landing(),
            radius = (full * radii.max()).coerceAtLeast(0.5f),
        )
        clipPath(Path().apply { addOval(Rect(center, within)) }) { drawPath(pool, fades) }
    }

    private fun DrawScope.landing() = Offset(center.x + RedDropDx.dp.toPx(), center.y + RedDropDy.dp.toPx())
}

@Composable
internal fun rememberRedDrop(asking: Boolean): RedDrop {
    val drop = remember { RedDrop(asking) }
    LaunchedEffect(asking) { drop.ask(asking) }
    return drop
}

/** [drop]'s wet ink on the paper behind this mark, kept [within] this far of its centre. */
@Composable
internal fun Modifier.redPool(drop: RedDrop, within: Dp): Modifier {
    val red = lettingGoInk()
    return drawBehind { with(drop) { drawPool(red, within.toPx()) } }
}

/** How far the front has run at clock [t]. */
internal fun redDropFrontDp(t: Float): Float = RedDropDp * nuqtaFront(t, Drop.spreadSharpness)

/** How dense the drop still is: the same ink over more and more paper, then none. */
internal fun redDropPool(t: Float): Float =
    RedDropDensity * (1f - nuqtaFront(t, Drop.spreadSharpness)).pow(1.2f)

private val Drop = ShippedNuqtaParams
private val Fibres = nuqtaFingers(Drop.seed)

/** Far enough that the settled drop has passed the ring's far side. */
internal const val RedDropDp = 18f

/** Where it lands from the can's centre: a real drop is never concentric, and
 * the ring takes the red from one side round to the other. */
internal const val RedDropDx = -1.4f
internal const val RedDropDy = 1.6f
private const val RedDropDensity = 0.85f

package com.beautifulquran.ui.theme

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The chosen row of a list, ruled across the page: a pale tint between two
 * hairlines, square and straight, running edge to edge.
 *
 * The geometry is a ledger's, not a brush's. With rounded corners or a
 * drifting edge the wash becomes an object lying on the page, a bubble; ruled
 * straight across, it is a line of the page itself.
 *
 * It answers the tap at once: the whole band inks in where it stands while the
 * old one lifts. Ink that ran along the row from the finger took half a second
 * and made choosing feel slow.
 *
 * Reads its clock only while drawing, so the fade costs no recomposition.
 */
@Composable
fun Modifier.inkRowWash(selected: Boolean, color: Color): Modifier {
    val ink = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(RowChoiceMs, easing = LinearOutSlowInEasing),
        label = "row wash",
    )
    return drawBehind {
        if (ink.value <= 0f) return@drawBehind
        drawRect(color.copy(alpha = RowWashTint * ink.value))
        val rule = Size(size.width, RowWashRuleDp.dp.toPx())
        val ruleInk = color.copy(alpha = RowWashRule * ink.value)
        drawRect(ruleInk, Offset.Zero, rule)
        drawRect(ruleInk, Offset(0f, size.height - rule.height), rule)
    }
}

/** A row's whole answer to being chosen, band and name together. */
internal const val RowChoiceMs = 110

/** Ink strength of the tint, and of the hairlines that rule it off. */
private const val RowWashTint = 0.095f
private const val RowWashRule = 0.34f
private const val RowWashRuleDp = 0.75f

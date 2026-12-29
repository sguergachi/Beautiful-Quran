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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The chosen block of a list, ruled across the page: a pale tint between two
 * hairlines, square and straight, running edge to edge. The block is the chosen
 * row and everything unfolded beneath it, so it may be many list items long:
 * each lays its own stretch of the tint, end to end, and only the first and the
 * last rule it off ([ruleTop], [ruleBottom]).
 *
 * The geometry is a ledger's, not a brush's. With rounded corners or a
 * drifting edge the wash becomes an object lying on the page, a bubble; ruled
 * straight across, it is a stretch of the page itself.
 *
 * It answers the tap at once: the whole wash inks in where it stands while the
 * old one lifts. Ink that ran along the row from the finger took half a second
 * and made choosing feel slow.
 *
 * Reads its clock only while drawing, so the fade costs no recomposition.
 */
@Composable
fun Modifier.inkBlockWash(
    selected: Boolean,
    color: Color,
    /** How far past its own sides it runs, to reach the sheet's edges. */
    bleed: Dp,
    ruleTop: Boolean,
    /** Asked while drawing: as the block unfolds, its foot travels from row to row. */
    ruleBottom: () -> Boolean,
): Modifier {
    val ink = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(RowChoiceMs, easing = LinearOutSlowInEasing),
        label = "block wash",
    )
    return drawBehind {
        // A folded-away item has no height, and must leave no stray rule.
        if (ink.value <= 0f || size.height <= 0f) return@drawBehind
        val left = -bleed.toPx()
        val width = size.width + 2 * bleed.toPx()
        drawRect(color.copy(alpha = RowWashTint * ink.value), Offset(left, 0f), Size(width, size.height))
        val rule = Size(width, RowWashRuleDp.dp.toPx())
        val ruleInk = color.copy(alpha = RowWashRule * ink.value)
        if (ruleTop) drawRect(ruleInk, Offset(left, 0f), rule)
        if (ruleBottom()) drawRect(ruleInk, Offset(left, size.height - rule.height), rule)
    }
}

/** A row's whole answer to being chosen, band and name together. */
internal const val RowChoiceMs = 110

/** Ink strength of the tint, and of the hairlines that rule it off. */
private const val RowWashTint = 0.095f
private const val RowWashRule = 0.34f
private const val RowWashRuleDp = 0.75f

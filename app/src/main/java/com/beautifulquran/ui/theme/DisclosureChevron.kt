package com.beautifulquran.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/**
 * The cue for a section that opens in place, after Android's expand convention:
 * down to open it, up to fold it away.
 */
@Composable
fun DisclosureChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    // The arrow folds through a flat line into the other one, as the section
    // it opens unfolds. Drawn on the icon's own 24-unit grid.
    val up by animateFloatAsState(if (expanded) 1f else 0f, PaperPhysics.turn(0.002f), label = "chevron")
    Spacer(
        modifier.size(20.dp).drawWithCache {
            val unit = size.width / 24f
            val stroke = Stroke(2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path()
            onDrawBehind {
                val ends = lerp(10f, 14f, up) * unit
                path.rewind()
                path.moveTo(7.41f * unit, ends)
                path.lineTo(12f * unit, lerp(14.59f, 9.41f, up) * unit)
                path.lineTo(16.59f * unit, ends)
                drawPath(path, tint, style = stroke)
            }
        },
    )
}

/** The cue for a row that leads to another page. */
@Composable
fun ForwardChevron(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(20.dp),
    )
}

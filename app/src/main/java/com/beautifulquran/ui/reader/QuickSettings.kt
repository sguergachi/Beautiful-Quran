package com.beautifulquran.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.QuranTheme

/** A centered horizontal three-dot menu that draws itself into Close. */
@Composable
internal fun QuickSettingsToggle(
    state: ReaderHeaderState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val cross = markProgress(state.isOpen)
    val color by animateColorAsState(
        targetValue = if (state.isOpen) MaterialTheme.colorScheme.primary else QuranTheme.ink.muted,
        animationSpec = PaperPhysics.ink(),
        label = "quickSettingsInk",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxWidth().height(48.dp),
    ) {
        QuietButton(
            onClick = state::toggle,
            enabled = enabled || state.isOpen,
            modifier = Modifier.semantics {
                contentDescription = if (state.isOpen) "Close quick settings" else "Quick settings"
            },
        ) {
            MoreGlyph(
                color = color,
                cross = { cross.value },
                // The header's vertical dots become the bottom bar's horizontal ⋯.
                // A cross reads the same after this quarter turn.
                modifier = Modifier.graphicsLayer { rotationZ = 90f },
            )
        }
    }
}

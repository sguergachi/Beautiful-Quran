package com.beautifulquran.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.paperSelectHaptic
import com.beautifulquran.ui.theme.quietClickable

/** Reciter, Customize and Playback in one still band; an open subpage turns it into Close. */
@Composable
internal fun QuickSettingsToggle(
    state: ReaderHeaderState,
    enabled: Boolean,
    onOpen: (HeaderPanel) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = state.isOpen,
        contentAlignment = Alignment.Center,
        transitionSpec = { fadeIn(PaperPhysics.ink()) togetherWith fadeOut(PaperPhysics.inkOut()) },
        label = "quickSettingsToggle",
        modifier = modifier.fillMaxWidth().height(48.dp),
    ) { open ->
        if (open) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Close quick settings" }
                    .quietClickable(role = Role.Button, onClick = state::close),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Close",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            Row(Modifier.fillMaxWidth()) {
                QuickSettingButton("Reciter", HeaderPanel.RECITERS, enabled, onOpen, Modifier.weight(1f))
                QuickSettingButton("Customize", HeaderPanel.CUSTOMIZE, enabled, onOpen, Modifier.weight(1f))
                QuickSettingButton("Playback", HeaderPanel.PLAYBACK, enabled, onOpen, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickSettingButton(
    label: String,
    page: HeaderPanel,
    enabled: Boolean,
    onOpen: (HeaderPanel) -> Unit,
    modifier: Modifier,
) {
    val view = LocalView.current
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = QuranTheme.ink.muted,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
            .quietClickable(enabled = enabled, role = Role.Button) {
                view.paperSelectHaptic()
                onOpen(page)
            }
            .padding(vertical = 14.dp, horizontal = 2.dp),
    )
}

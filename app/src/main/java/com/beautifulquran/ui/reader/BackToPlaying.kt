package com.beautifulquran.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.playback.PlayerUiState
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.cachedAlpha

/**
 * The play bar's back arrow, offered after the reader has been pulled away
 * from the chapter that is playing (the overscroll into the previous chapter,
 * or the footer into the next). Playback never stops for that turn, so the
 * arrow only takes the page back to the voice: it leaves play, pause and the
 * verse exactly as they are.
 *
 * Chosen by the user on 2026-12-25. Opening another chapter from Home while
 * something plays is not this: Home offers its own return pill on the cover.
 */
internal object BackToPlaying {
    /**
     * Whether a chapter turn should leave a way back: it starts from the
     * chapter whose voice is loaded (playing or paused). Autoplay's own
     * hand-off carries the voice along with the page, so it never does.
     */
    fun leavesVoiceBehind(
        playingSurahId: Int?,
        renderedSurahId: Int,
        playbackHandOff: Boolean,
    ): Boolean = !playbackHandOff && playingSurahId != null && playingSurahId == renderedSurahId

    /**
     * The chapter the arrow returns to, or null while it stays hidden: the
     * reader has left a voice behind, a voice is still loaded, and the page
     * is not already on it.
     */
    fun target(
        leftVoiceBehind: Boolean,
        playingSurahId: Int?,
        renderedSurahId: Int,
    ): Int? = playingSurahId?.takeIf { leftVoiceBehind && it != renderedSurahId }
}

/**
 * Whether the arrow can stand in the reciter row now. A playback notice
 * takes the row's start edge for its dismiss mark, and the open Ink Lab takes
 * the whole row.
 */
internal fun backToPlayingDrawn(offered: Boolean, state: PlayerUiState, inkLabOpen: Boolean): Boolean =
    offered && state.error == null && !inkLabOpen

/** The start edge the arrow stands on: after the Ink Lab toggle when that is there. */
private fun backToPlayingStart(inkLabAvailable: Boolean): Dp = if (inkLabAvailable) 44.dp else 4.dp

/** How far the reciter's name keeps clear of the arrow, on both sides so it stays centred. */
@Composable
internal fun backToPlayingEdgePad(drawn: Boolean, inkLabAvailable: Boolean): State<Dp> =
    animateDpAsState(
        targetValue = if (drawn) backToPlayingStart(inkLabAvailable) + 44.dp else 0.dp,
        animationSpec = tween(200),
        label = "backToPlayingEdgePad",
    )

/** The arrow itself, for [PlayerBar]'s edge chrome. */
@Composable
internal fun BoxScope.BackToPlayingArrow(
    drawn: Boolean,
    inkLabAvailable: Boolean,
    enabled: Boolean,
    chromeAlpha: () -> Float,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = drawn,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(200)) { -it / 3 },
        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 3 },
        modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(start = backToPlayingStart(inkLabAvailable))
            .graphicsLayer { cachedAlpha(chromeAlpha()) },
    ) {
        QuietButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to the playing chapter",
                tint = QuranTheme.ink.furniture,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

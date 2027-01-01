package com.beautifulquran.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.media3.common.Player
import com.beautifulquran.ui.home.ReturnToAyahPill
import kotlinx.coroutines.delay

/**
 * The way back to the voice from any other chapter: the green pill naming the
 * playing verse ([ReturnToAyahPill]), centred in the play bar between the
 * reciter and the transport. It is the pill Home shows there, so it stands
 * still while the paper turns between the cover and the reader. Tapping the
 * pill only takes the page back: play, pause and the verse stay exactly as
 * they are. Its × inside the pill's left end, past a divider, closes the
 * elsewhere chapter and selects the verse on this page in the voice, keeping
 * whether it was playing. Outside the reader that same × hides the play bar
 * and stops playback.
 *
 * Chosen by the user on 2026-12-25, in place of a back arrow at the bar's edge
 * that showed only after a pull out of the playing chapter. The close inside
 * the pill came on 2027-01-01.
 */
internal object BackToPlaying {
    /**
     * The chapter the pill returns to, or null when there is none: nothing is
     * loaded, or the page is on the voice.
     */
    fun target(playingSurahId: Int?, renderedSurahId: Int): Int? =
        playingSurahId?.takeIf { it != renderedSurahId }

    /**
     * The voice's chapter when it is another than the page's, held through
     * autoplay's turn: between the last verse of [finishedSurahId] and the
     * first of the next the player has nothing loaded, and without this the
     * bar and its pill would leave and come back on every such turn.
     */
    fun voiceElsewhere(
        playingSurahId: Int?,
        finishedSurahId: Int?,
        playsOn: Boolean,
        renderedSurahId: Int,
    ): Int? = target(
        playingSurahId ?: finishedSurahId?.takeIf { playsOn && it < LAST_SURAH },
        renderedSurahId,
    )

    private const val LAST_SURAH = 114

    /** The next repeat mode for a voice in another chapter: off, verse, chapter. A range ends. */
    fun nextRepeatMode(mode: Int, ranged: Boolean): Int = when {
        ranged -> Player.REPEAT_MODE_OFF
        mode == Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
        mode == Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
        else -> Player.REPEAT_MODE_OFF
    }

    /**
     * How long a chapter opened to be played has to take the voice before the
     * pill may speak for the one it is taking it from.
     */
    const val START_GRACE_MS = 1_500L
}

/**
 * Whether the pill is up. It goes the moment there is nowhere to go back to,
 * but comes only once a chapter turn has landed, so the bar never grows under
 * the flying title. A reader opened on another chapter has it from the first
 * frame, carried over from the cover, unless it was opened to be played
 * ([startsPlaying]).
 */
@Composable
internal fun rememberBackToPlayingOffered(
    away: Boolean,
    chapterAdvancing: Boolean,
    startsPlaying: Boolean,
): Boolean {
    var graceOver by remember { mutableStateOf(!startsPlaying) }
    var offered by remember { mutableStateOf(away && !startsPlaying) }
    LaunchedEffect(Unit) {
        if (!graceOver) {
            delay(BackToPlaying.START_GRACE_MS)
            graceOver = true
        }
    }
    LaunchedEffect(away, chapterAdvancing, graceOver) {
        if (!away) offered = false else if (!chapterAdvancing && graceOver) offered = true
    }
    return offered && away
}

/**
 * The pill in the play bar's own column ([PlayerBar]'s `belowReciter`): the
 * bar opens room for it and closes after it. It leaves with the words it had,
 * so a voice that moves or ends does not rewrite it on the way out, and it
 * keeps them through autoplay's turn, when no verse is loaded to name.
 */
@Composable
internal fun BackToPlayingRow(
    visible: Boolean,
    chapterLabel: String,
    ayahLabel: String,
    onClick: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    val held = heldWhile(visible && chapterLabel.isNotEmpty(), chapterLabel to ayahLabel)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
        exit = fadeOut(tween(160)) + shrinkVertically(tween(180)),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ReturnToAyahPill(
                chapterLabel = held.first,
                ayahLabel = held.second,
                onClick = { if (visible) onClick() },
                onDismiss = onDismiss?.let { dismiss -> { if (visible) dismiss() } },
                dismissDescription = "Close and select this verse",
            )
        }
    }
}

/**
 * The same pill on a Mushaf leaf. Nothing may be set over the page or taken
 * from it, so the pill takes the reciter's line under the transport: [name]
 * gives way while the voice is elsewhere and comes back after it.
 */
@Composable
internal fun BoxScope.BackToPlayingOrName(
    visible: Boolean,
    chapterLabel: String,
    ayahLabel: String,
    onClick: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    name: @Composable () -> Unit,
) {
    val held = heldWhile(visible && chapterLabel.isNotEmpty(), chapterLabel to ayahLabel)
    AnimatedVisibility(
        visible = !visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(160)),
        modifier = Modifier.align(Alignment.Center),
    ) { name() }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(160)),
        modifier = Modifier.align(Alignment.Center),
    ) {
        ReturnToAyahPill(
            chapterLabel = held.first,
            ayahLabel = held.second,
            onClick = { if (visible) onClick() },
            onDismiss = onDismiss?.let { dismiss -> { if (visible) dismiss() } },
            dismissDescription = "Close and select this verse",
        )
    }
}

/** [value] while [live], then the last one it had. */
@Composable
private fun <T> heldWhile(live: Boolean, value: T): T {
    val held = remember { mutableStateOf(value) }
    if (live && held.value != value) held.value = value
    return held.value
}

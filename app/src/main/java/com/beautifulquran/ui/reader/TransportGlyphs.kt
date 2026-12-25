package com.beautifulquran.ui.reader

import androidx.compose.material.icons.rounded.Repeat
import androidx.media3.common.Player
import com.beautifulquran.playback.PlayerUiState

/*
 * What the three transports (the reader's PlayerBar, the mushaf gutter and
 * Home's floating control) show for the same player state. Their containers
 * differ; the glyphs (TransportMorphs.kt), labels and "lit" rules must not.
 */

/** Repeat is lit for any repeat mode or an active verse range. */
internal val PlayerUiState.repeatActive: Boolean
    get() = repeatMode != Player.REPEAT_MODE_OFF || repeatRange != null

/** Repeat-one for a single verse (by mode or by a one-verse range). */
internal val PlayerUiState.repeatShown: RepeatShown
    get() = when {
        repeatMode == Player.REPEAT_MODE_ONE || repeatRange?.let { it.first == it.last } == true -> RepeatShown.ONE
        repeatActive -> RepeatShown.MANY
        else -> RepeatShown.OFF
    }

internal val PlayerUiState.speedActive: Boolean get() = speed != 1f

/** `1×`, `1.25×` — whole speeds without a decimal. */
internal val PlayerUiState.speedLabel: String
    get() = "${if (speed % 1f == 0f) speed.toInt() else speed}×"

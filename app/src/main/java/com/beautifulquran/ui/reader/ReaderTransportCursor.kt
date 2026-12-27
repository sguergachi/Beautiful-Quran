package com.beautifulquran.ui.reader

import androidx.media3.common.Player
import com.beautifulquran.playback.PlaybackPositionEvents

/** Chains quick transport presses from their last intent until that seek actually lands. */
internal class ReaderTransportCursor {
    /**
     * [entryMs] is where the verse's voice began on the file clock, when a
     * restart or the verse before it running on told us (silence skipping
     * enters a verse past its quiet lead-in); otherwise 0, the file's start.
     */
    data class Position(val ayah: Int, val positionMs: Long, val entryMs: Long = 0L) {
        /** How long this verse has been heard since it began. */
        val sinceEntryMs: Long get() = (positionMs - entryMs).coerceAtLeast(0L)
    }

    private data class Entry(val ayah: Int, val clockId: Long, val landedMs: Long)

    private var pending: Position? = null
    private var issuedClockId = 0L
    private var entry: Entry? = null

    fun current(ayah: Int, positionMs: Long, events: PlaybackPositionEvents): Position {
        val target = pending
        if (target != null && events.clockId != issuedClockId) {
            val seek = events.reason == Player.DISCONTINUITY_REASON_SEEK
            val landed = seek && ayah == target.ayah && landedOn(target, events.positionMs)
            if (!seek || landed) {
                pending = null
                if (landed && target.positionMs == 0L) entry = Entry(ayah, events.clockId, events.positionMs)
            }
        }
        pending?.let { return it }
        val known = entry?.takeIf { it.ayah == ayah && it.clockId == events.clockId }
        val ranOn = events.reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        return Position(ayah, positionMs, known?.landedMs ?: if (ranOn) events.positionMs else 0L)
    }

    fun seek(ayah: Int, positionMs: Long, clockId: Long) {
        pending = Position(ayah, positionMs)
        issuedClockId = clockId
        entry = null
    }

    fun clear() {
        pending = null
        entry = null
    }

    companion object {
        /**
         * A verse restart asks for the verse's opening, and the player lands
         * past its skipped quiet lead-in, not on 0 ms. Waiting for an exact 0
         * left the restart pending for the rest of the verse, so the next Back
         * (at the third or fourth word) read as a double press and went to
         * the previous verse. A lead-in is never this long; a midpoint seek is
         * always further in.
         */
        private const val OPENING_LANDING_MAX_MS = 5_000L

        private fun landedOn(target: Position, landedMs: Long): Boolean =
            if (target.positionMs == 0L) landedMs in 0..OPENING_LANDING_MAX_MS else landedMs == target.positionMs

        /**
         * How long a verse has been heard, for a voice no cursor follows (it is
         * in another chapter): since it ran on or was restarted into its opening,
         * else since the file's start. By the file alone, Back never left a verse
         * whose skipped lead-in outlasts the restart window (Hani 4:148, 3933 ms).
         */
        fun heardMs(positionMs: Long, events: PlaybackPositionEvents): Long {
            val entered = when (events.reason) {
                Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> events.positionMs
                Player.DISCONTINUITY_REASON_SEEK -> events.positionMs.takeIf { it in 0..OPENING_LANDING_MAX_MS }
                else -> null
            }
            return (positionMs - (entered ?: 0L)).coerceAtLeast(0L)
        }
    }
}

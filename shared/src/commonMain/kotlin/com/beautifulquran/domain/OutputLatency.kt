package com.beautifulquran.domain

/** Manual wall-time corrections shared by the presentation and highlight clocks. */
object OutputLatency {
    /**
     * Word lead on every output but Bluetooth, for every reciter, on top of
     * each reciter's own source-clock advance ([ReciterSync]): on the phone's
     * speaker, wired and USB outputs the ink runs this far ahead of the voice.
     * Bluetooth keeps none: its delay is already in the player's presentation
     * clock. Asked for by the app's owner (2026-12-24) so the highlight leads
     * the reciter's audio slightly; set by ear, not measured.
     */
    const val NON_BLUETOOTH_LEAD_MS = 100L

    /**
     * The word lead both apps ship, on every reciter and route: the owner's,
     * set in the Ink Lab on the phone (2026-12-25).
     */
    const val WORD_LEAD_MS = 240

    /** [NON_BLUETOOTH_LEAD_MS] unless the player's routed output is Bluetooth. */
    fun routeLeadMs(bluetoothOutput: Boolean): Long = if (bluetoothOutput) 0L else NON_BLUETOOTH_LEAD_MS

    /**
     * Extra correction for Media3's presentation clock. Automatic mode adds
     * none: subtracting a Bluetooth preset again makes the ink late. A manual
     * lab correction is in wall milliseconds, so scale it to the media clock.
     */
    fun mediaLagMs(additionalLagMs: Long?, playbackSpeed: Float): Long =
        ((additionalLagMs ?: 0L).coerceAtLeast(0L) * playbackSpeed).toLong()

    /**
     * Media-timeline position adjusted so the highlight tracks what the
     * listener *hears*, not the decoder playhead.
     */
    fun heardMs(mediaPositionMs: Long, latencyMs: Long): Long =
        (mediaPositionMs - latencyMs.coerceAtLeast(0L)).coerceAtLeast(0L)

    /**
     * Karaoke query time fed to [HighlightEngine]: start from the heard
     * playhead, then advance by [leadMs] so word ink can run *ahead* of the
     * segment table (Ink Lab → Highlight lead). Default lead is 0.
     *
     * Net form (not sequential clamp) so lag and lead cancel cleanly:
     * `max(0, media − latency + lead)` once the lead is fully engaged.
     *
     * [leadNotBeforeMs] is where the verse's voice begins; null for a clock with
     * no verse opening. Encoded opening silence before it stays on the
     * heard clock. After the first word starts, lead **ramps** from 0 to
     * [leadMs] over the first [leadMs] of voiced audio so engagement is
     * continuous with silence. A hard `+lead` cliff at the gate is larger than
     * [HighlightClock]'s post-handoff settle step and freezes the clock through
     * word 1 — both words then light when settle ends on word 2. A voice that
     * begins with its file (0) ramps too: with the whole lead from the first
     * sample, a first word shorter than the lead was over before the first
     * frame and appeared inked, with no wash (Al-Dosari 37:5).
     *
     * The ramp runs the ink at twice the voice, so a first word would still be
     * inked in half its time. [openingFadeMs] slows it until the first word
     * ([openingWordMs] long) has had that much of its own time, or all of it.
     */
    fun highlightMs(
        mediaPositionMs: Long,
        latencyMs: Long,
        leadMs: Long = 0L,
        leadNotBeforeMs: Long? = null,
        openingWordMs: Long = 0L,
        openingFadeMs: Long = 0L,
    ): Long {
        val heardPositionMs = heardMs(mediaPositionMs, latencyMs)
        val lead = leadMs.coerceAtLeast(0L)
        if (leadNotBeforeMs == null) {
            return (mediaPositionMs - latencyMs.coerceAtLeast(0L) + lead)
                .coerceAtLeast(0L)
        }
        val gate = leadNotBeforeMs.coerceAtLeast(0L)
        if (heardPositionMs < gate) return heardPositionMs
        // Ramp lead after the gate so engagement is continuous with silence.
        val pastGate = heardPositionMs - gate
        val appliedLead = minOf(lead, openingLeadMs(pastGate, openingWordMs, openingFadeMs))
        return (heardPositionMs + appliedLead).coerceAtLeast(0L)
    }

    /** The lead gained [pastGate] ms into the voice: a gentle share while the first word is inked, then all of it. */
    private fun openingLeadMs(pastGate: Long, wordMs: Long, fadeMs: Long): Long {
        val inkedAt = maxOf(wordMs / 2, minOf(wordMs, fadeMs))
        return if (pastGate < inkedAt) pastGate * (wordMs - inkedAt) / inkedAt else pastGate - (2 * inkedAt - wordMs)
    }
}

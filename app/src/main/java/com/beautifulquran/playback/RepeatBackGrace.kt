package com.beautifulquran.playback

/** One Back press may undo a recent repeat wrap, measured in monotonic real time. */
internal class RepeatBackGrace {
    private data class Wrap(val lastAyah: Int, val firstAyah: Int, val atMs: Long, val ownSeek: Boolean)
    private var wrap: Wrap? = null

    /** [ownSeek]: the app itself is seeking to [firstAyah] to wrap; its echo must not clear this. */
    fun record(lastAyah: Int, firstAyah: Int, nowMs: Long, ownSeek: Boolean = false) {
        wrap = Wrap(lastAyah, firstAyah, nowMs, ownSeek)
    }

    /** Consumed by intent so rapid presses cannot keep returning to the loop end. */
    fun take(ayah: Int, nowMs: Long): Int? {
        val recent = wrap
        clear()
        return recent?.lastAyah?.takeIf {
            ayah == recent.firstAyah && nowMs - recent.atMs in 0..GRACE_MS
        }
    }

    fun clear() { wrap = null }

    /**
     * The player reported a seek to [ayah]. The echo of the app's own wrap seek
     * (it lands on the loop's first verse moments after the wrap) keeps the
     * grace; any other seek — a lock-screen scrub, an assistant, another
     * controller — is a new intent. Time-based because the reported position
     * is not reliably the requested opening when silence skipping is on.
     */
    fun afterSeek(ayah: Int, nowMs: Long) {
        val recent = wrap ?: return
        if (!(recent.ownSeek && ayah == recent.firstAyah && nowMs - recent.atMs in 0..SEEK_ECHO_MS)) clear()
    }

    companion object {
        const val GRACE_MS = 2_000L

        /** How long after an own wrap seek its echo may arrive. */
        const val SEEK_ECHO_MS = 750L
    }
}

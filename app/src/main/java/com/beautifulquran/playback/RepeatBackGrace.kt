package com.beautifulquran.playback

/** One Back press may undo a recent repeat wrap, measured in monotonic real time. */
internal class RepeatBackGrace {
    private data class Wrap(val lastAyah: Int, val firstAyah: Int, val atMs: Long)
    private var wrap: Wrap? = null

    fun record(lastAyah: Int, firstAyah: Int, nowMs: Long) {
        wrap = Wrap(lastAyah, firstAyah, nowMs)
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

    companion object {
        const val GRACE_MS = 2_000L
    }
}

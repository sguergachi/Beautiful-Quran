package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamWaitReleaseTest {
    private val wait = StreamWaitRelease()

    private fun buffering(from: Long, to: Long): Long {
        wait.engaged(from)
        return wait.holdMs(to)
    }

    @Test
    fun `a seek wakes with the voice however often it is repeated`() {
        // Back, or a repeated section coming round: the first word needs its ink.
        for (lap in 1L..5L) assertEquals(0L, buffering(lap * 1_000, lap * 1_000 + 70))
    }

    @Test
    fun `one download wakes with the voice`() = assertEquals(0L, buffering(1_000, 6_000))

    @Test
    fun `a stream that keeps running dry holds the page`() {
        buffering(1_000, 3_000)
        assertEquals(StreamWaitRelease.RELEASE_HOLD_MS, buffering(5_000, 7_000))
        assertEquals(StreamWaitRelease.RELEASE_HOLD_MS, buffering(7_300, 9_000))
        // A seek straight after is still a seek, and a stall long after is a fresh one.
        assertEquals(0L, buffering(10_000, 10_070))
        assertEquals(0L, buffering(60_000, 62_000))
    }

    @Test
    fun `a word tap's own download is no stall`() {
        wait.engaged(1_000)
        wait.dropped()
        assertEquals(0L, wait.holdMs(4_000))
        assertEquals(0L, buffering(5_000, 7_000))
    }

    @Test
    fun `nothing to release is no hold`() = assertEquals(0L, wait.holdMs(5_000))
}

package com.beautifulquran.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepeatBackGraceTest {
    private val grace = RepeatBackGrace()

    @Test
    fun `back just after range wrap returns to its last verse`() {
        grace.record(lastAyah = 9, firstAyah = 5, nowMs = 10_000)
        assertEquals(9, grace.take(5, 10_400))
    }

    @Test
    fun `the grace includes its deadline and expires immediately after`() {
        grace.record(9, 5, 10_000)
        assertEquals(9, grace.take(5, 12_000))
        grace.record(9, 5, 10_000)
        assertNull(grace.take(5, 12_001))
    }

    @Test
    fun `arriving at the first verse without a wrap has no grace`() {
        assertNull(grace.take(5, 10_400))
    }

    @Test
    fun `back on another verse cannot use a stale wrap`() {
        grace.record(9, 5, 10_000)
        assertNull(grace.take(6, 10_400))
        assertNull(grace.take(5, 10_500))
    }

    @Test
    fun `a second press before the seek lands does not reuse the wrap`() {
        grace.record(9, 5, 10_000)
        assertEquals(9, grace.take(5, 10_400))
        assertNull(grace.take(5, 10_450))
    }

    @Test
    fun `a manual seek or repeat selection clears grace`() {
        grace.record(9, 5, 10_000)
        grace.clear()
        assertNull(grace.take(5, 10_400))
    }

    @Test
    fun `chapter repeat supports openings with and without a basmalah`() {
        for (opening in 0..1) {
            grace.record(286, opening, 10_000)
            assertEquals(286, grace.take(opening, 10_400))
        }
    }

    @Test
    fun `single verse repeat restarts that verse once`() {
        grace.record(5, 5, 10_000)
        assertEquals(5, grace.take(5, 10_400))
        assertNull(grace.take(5, 10_450))
    }

    @Test
    fun `a later wrap replaces the earlier grace`() {
        grace.record(9, 5, 10_000)
        grace.record(9, 5, 20_000)
        assertEquals(9, grace.take(5, 20_400))
    }

    @Test
    fun `the echo of the app's own wrap seek keeps the grace`() {
        grace.record(9, 5, 10_000, ownSeek = true)
        grace.afterSeek(5, 10_050)
        grace.afterSeek(5, 10_300)
        assertEquals(9, grace.take(5, 10_400))
    }

    @Test
    fun `an external seek after the wrap clears the grace`() {
        grace.record(9, 5, 10_000, ownSeek = true)
        grace.afterSeek(5, 10_900)
        assertNull(grace.take(5, 11_000))
    }

    @Test
    fun `a seek to another verse or after a natural wrap clears the grace`() {
        grace.record(9, 5, 10_000, ownSeek = true)
        grace.afterSeek(6, 10_050)
        assertNull(grace.take(5, 10_100))
        grace.record(9, 5, 20_000)
        grace.afterSeek(5, 20_050)
        assertNull(grace.take(5, 20_100))
    }
}

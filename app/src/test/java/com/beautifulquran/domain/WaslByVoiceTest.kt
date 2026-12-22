package com.beautifulquran.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cases from the 2026-12-20 measurement (WaslByVoice's KDoc), relative to the next word's timed start. */
class WaslByVoiceTest {
    private fun around(boundary: Long, from: Long, to: Long) = listOf(AudibleSilence(boundary + from, boundary + to))

    @Test
    fun `any silence across a marked junction is a stop`() {
        // Shuraym's shortest marked stop: 183 ms ending just after the next word's start.
        assertTrue(WaslByVoice.stopped(10_000, around(10_000, -160, 23), marked = true))
        // Husary: timings start the next word where the silence starts.
        assertTrue(WaslByVoice.stopped(10_000, around(10_000, -8, 1_800), marked = true))
    }

    @Test
    fun `a short quiet inside an unmarked join is part of the join`() {
        // Husary 49:9 وَإِن طَآئِفَتَانِ: ikhfāʾ then the ṭāʾ's closure, 209 ms.
        assertFalse(WaslByVoice.stopped(10_000, around(10_000, -7, 202), marked = false))
        // Hani 46:17 حَقّٞ فَيَقُولُ: a voiceless fāʾ opening, 300 ms.
        assertFalse(WaslByVoice.stopped(10_000, around(10_000, -33, 267), marked = false))
    }

    @Test
    fun `a breath at an unmarked junction is a stop`() {
        // Alafasy 7:74 عَادٖ وَبَوَّأَكُمۡ: 692 ms.
        assertTrue(WaslByVoice.stopped(10_000, around(10_000, -656, 36), marked = false))
        assertTrue(WaslByVoice.stopped(10_000, around(10_000, -342, 63), marked = false))
    }

    @Test
    fun `a silence away from the junction says nothing about it`() {
        assertFalse(WaslByVoice.stopped(10_000, around(10_000, -1_200, -400), marked = true))
        assertFalse(WaslByVoice.stopped(10_000, around(10_000, 300, 900), marked = true))
        assertFalse(WaslByVoice.stopped(10_000, emptyList(), marked = true))
    }
}

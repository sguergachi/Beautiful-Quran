package com.beautifulquran.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Common unit tests for the Phase-1 KMP pilot modules; run on both JVM and JS. */
class PilotCommonTest {
    @Test
    fun reciterSyncMatchesKnownOffsets() {
        assertEquals(150L, ReciterSync.highlightAdvanceMs(7))
        assertEquals(200L, ReciterSync.highlightAdvanceMs(9))
        assertEquals(100L, ReciterSync.highlightAdvanceMs(20))
        for (id in 21..26) assertEquals(100L, ReciterSync.highlightAdvanceMs(id))
        for (id in listOf(1, 2, 3, 4, 5, 6, 14, 16, 17, 18, 19)) {
            assertEquals(50L, ReciterSync.highlightAdvanceMs(id))
        }
        assertEquals(0L, ReciterSync.highlightAdvanceMs(8))
        assertEquals(0L, ReciterSync.highlightAdvanceMs(27))
    }

    @Test
    fun basmalahPrefaceSkipsFatihahAndTawbah() {
        assertFalse(surahOpensWithBasmalahPreface(1))
        assertFalse(surahOpensWithBasmalahPreface(SURAH_WITHOUT_BASMALAH))
        for (id in 2..114) {
            if (id == SURAH_WITHOUT_BASMALAH) continue
            assertTrue(surahOpensWithBasmalahPreface(id), "surah $id")
        }
        assertEquals(4, BASMALAH_WORD_COUNT)
        assertEquals(0, BASMALAH_PLAYLIST_AYAH)
    }

    @Test
    fun waslByVoiceDistinguishesStopsFromJoins() {
        fun around(from: Long, to: Long) = listOf(AudibleSilence(10_000 + from, 10_000 + to))
        assertTrue(WaslByVoice.stopped(10_000, around(-160, 23), marked = true))
        assertTrue(WaslByVoice.stopped(10_000, around(-8, 1_800), marked = true))
        assertFalse(WaslByVoice.stopped(10_000, around(-7, 202), marked = false))
        assertFalse(WaslByVoice.stopped(10_000, around(-33, 267), marked = false))
        assertTrue(WaslByVoice.stopped(10_000, around(-656, 36), marked = false))
        assertTrue(WaslByVoice.stopped(10_000, around(-342, 63), marked = false))
        assertFalse(WaslByVoice.stopped(10_000, around(-1_200, -400), marked = true))
        assertFalse(WaslByVoice.stopped(10_000, emptyList(), marked = true))
    }

    @Test
    fun outputLatencyHandlesLeadLagAndRamping() {
        assertEquals(100L, OutputLatency.routeLeadMs(bluetoothOutput = false))
        assertEquals(0L, OutputLatency.routeLeadMs(bluetoothOutput = true))
        assertEquals(0L, OutputLatency.mediaLagMs(null, 1.5f))
        assertEquals(180L, OutputLatency.mediaLagMs(120L, 1.5f))
        assertEquals(820L, OutputLatency.heardMs(1_000L, 180L))
        assertEquals(0L, OutputLatency.heardMs(50L, 180L))
        assertEquals(1_000L, OutputLatency.heardMs(1_000L, -100L))
        assertEquals(2_020L, OutputLatency.highlightMs(1_000L, 180L, 1_200L))
        assertEquals(1_100L, OutputLatency.highlightMs(1_100L, 0L, 114L, leadNotBeforeMs = 1_179L))
        assertEquals(210L, OutputLatency.highlightMs(210L, 0L, 114L, leadNotBeforeMs = 210L))
        assertEquals(310L, OutputLatency.highlightMs(260L, 0L, 114L, leadNotBeforeMs = 210L))
        assertEquals(438L, OutputLatency.highlightMs(324L, 0L, 114L, leadNotBeforeMs = 210L))
        // Opening fade spreads lead across the first word: inkedAt=400, at pastGate=400 -> lead=88 -> 588.
        assertEquals(588L, OutputLatency.highlightMs(500L, 0L, 540L, leadNotBeforeMs = 100L, openingWordMs = 488L, openingFadeMs = 400L))
    }
}

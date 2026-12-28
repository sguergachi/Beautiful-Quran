package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.playback.Tarji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputLatencyTest {

    @Test
    fun `every output but Bluetooth leads the voice by 100 ms`() {
        assertEquals(100L, OutputLatency.routeLeadMs(bluetoothOutput = false))
        assertEquals(0L, OutputLatency.routeLeadMs(bluetoothOutput = true))
    }

    @Test
    fun `manual zero preserves presentation timing`() {
        for (speed in listOf(0.5f, 0.75f, 1f, 1.5f, 2f)) {
            assertEquals(OutputLatency.mediaLagMs(null, speed), OutputLatency.mediaLagMs(0L, speed))
            val auto = Tarji.earDelayHops(0L, 0L, speed, measuredSinkContentMs = 250.0)
            val manual = Tarji.earDelayHops(120L, 0L, speed, measuredSinkContentMs = 250.0)
            assertEquals(OutputLatency.mediaLagMs(120L, speed).toFloat(), (manual - auto) * Tarji.HOP_MS, 0.001f)
        }
    }

    @Test
    fun `presentation clock lights the heard word without a second Bluetooth delay`() {
        val segments = listOf(
            Segment(position = 1, startMs = 0, endMs = 1_000),
            Segment(position = 2, startMs = 1_000, endMs = 2_000),
        )
        for (speed in listOf(0.5f, 1f, 2f)) {
            val lag = OutputLatency.mediaLagMs(null, speed)
            val clock = HighlightClock()
            for (positionMs in listOf(950L, 1_000L, 1_050L)) {
                val queryMs = clock.sample(
                    "ayah1",
                    OutputLatency.highlightMs(positionMs, lag),
                )
                assertEquals(
                    if (positionMs < 1_000) 1 else 2,
                    HighlightEngine.activeWord(segments, queryMs),
                )
            }
        }
    }

    @Test
    fun `manual wall delay keeps the same heard word at every playback speed`() {
        val segments = listOf(
            Segment(position = 1, startMs = 0, endMs = 1_000),
            Segment(position = 2, startMs = 1_000, endMs = 2_000),
        )
        for (speed in listOf(0.5f, 1f, 2f)) {
            val lag = OutputLatency.mediaLagMs(180L, speed)
            val mediaPositionMs = 1_000L + (180 * speed).toLong()
            assertEquals(1, HighlightEngine.activeWord(
                segments, OutputLatency.heardMs(mediaPositionMs - 1, lag),
            ))
            assertEquals(2, HighlightEngine.activeWord(
                segments, OutputLatency.heardMs(mediaPositionMs, lag),
            ))
        }
    }

    @Test
    fun `heardMs subtracts latency and never goes negative`() {
        assertEquals(820L, OutputLatency.heardMs(1_000L, 180L))
        assertEquals(0L, OutputLatency.heardMs(50L, 180L))
        assertEquals(1_000L, OutputLatency.heardMs(1_000L, 0L))
    }

    @Test
    fun `highlightMs advances the clock by lead after lag`() {
        // Word timed at 5000 should light when media is at 3800 with 1200 lead.
        assertEquals(5_000L, OutputLatency.highlightMs(3_800L, latencyMs = 0L, leadMs = 1_200L))
        // Lag and lead net: 1000 − 180 + 1200 = 2020.
        assertEquals(2_020L, OutputLatency.highlightMs(1_000L, latencyMs = 180L, leadMs = 1_200L))
        // Zero lead matches heardMs.
        assertEquals(
            OutputLatency.heardMs(1_000L, 180L),
            OutputLatency.highlightMs(1_000L, latencyMs = 180L, leadMs = 0L),
        )
        assertEquals(0L, OutputLatency.highlightMs(50L, latencyMs = 180L, leadMs = 0L))
    }

    @Test
    fun `word lead does not move the heard clock used by non-word surfaces`() {
        assertEquals(820L, OutputLatency.heardMs(1_000L, latencyMs = 180L))
        assertEquals(
            2_020L,
            OutputLatency.highlightMs(1_000L, latencyMs = 180L, leadMs = 1_200L),
        )
    }

    @Test
    fun `word lead cannot cross encoded opening silence`() {
        val segments = listOf(
            Segment(position = 1, startMs = 1_179, endMs = 2_094),
            Segment(position = 2, startMs = 2_094, endMs = 2_814),
        )
        val duringSilence = OutputLatency.highlightMs(
            mediaPositionMs = 1_100,
            latencyMs = 0,
            leadMs = 114,
            leadNotBeforeMs = segments.first().startMs,
        )
        assertEquals(1_100L, duringSilence)
        assertEquals(null, HighlightEngine.activeWord(segments, duringSilence))

        val voiceStart = OutputLatency.highlightMs(
            mediaPositionMs = 1_179,
            latencyMs = 0,
            leadMs = 114,
            leadNotBeforeMs = segments.first().startMs,
        )
        // At the gate, ramped lead is still 0 — continuous with silence.
        assertEquals(1_179L, voiceStart)
        assertEquals(1, HighlightEngine.activeWord(segments, voiceStart))
    }

    @Test
    fun `word lead ramps in after the first word so handoff settle cannot skip it`() {
        // Hard +lead at the gate (210 → 324) exceeds HighlightClock.MAX_SETTLE_STEP_MS
        // (100) and freezes the post-ayah-handoff clock through a short word 1.
        val gate = 210L
        val lead = 114L
        assertEquals(
            210L,
            OutputLatency.highlightMs(210, latencyMs = 0, leadMs = lead, leadNotBeforeMs = gate),
        )
        // Half-way through the ramp: applied lead == pastGate.
        assertEquals(
            310L, // 260 + min(114, 50)
            OutputLatency.highlightMs(260, latencyMs = 0, leadMs = lead, leadNotBeforeMs = gate),
        )
        // Full lead once pastGate >= leadMs.
        assertEquals(
            438L, // 324 + 114
            OutputLatency.highlightMs(324, latencyMs = 0, leadMs = lead, leadNotBeforeMs = gate),
        )
        // No gate: full lead from the first sample (unchanged).
        assertEquals(
            374L,
            OutputLatency.highlightMs(260, latencyMs = 0, leadMs = lead),
        )
    }

    @Test
    fun `a short first word at the very start of its file is still lit`() {
        // Al-Dosari 37:5, 540 ms ahead: the whole lead at once was already past rabbu.
        val segments = listOf(
            Segment(position = 1, startMs = 0, endMs = 488),
            Segment(position = 2, startMs = 488, endMs = 1_738),
        )
        fun word(positionMs: Long) = HighlightEngine.activeWord(
            segments,
            OutputLatency.highlightMs(positionMs, latencyMs = 0, leadMs = 540, leadNotBeforeMs = 0),
        )
        assertEquals(1, word(0))
        assertEquals(1, word(240))
        assertEquals(2, word(250))
        // The full lead is there once the voice has run as long as the lead.
        assertEquals(1_140L, OutputLatency.highlightMs(600, latencyMs = 0, leadMs = 540, leadNotBeforeMs = 0))
    }

    @Test
    fun `a first word keeps the ink for its fade, then the lead builds up without a jump`() {
        val gate = 100L
        val lead = 540L
        for ((word, inkedAt) in listOf(300L to 300L, 488L to 400L, 900L to 450L, 1_600L to 1_060L)) {
            var previous = 0L
            var end: Long? = null
            for (past in 0L..2_000L) {
                val ink = OutputLatency.highlightMs(gate + past, 0, lead, gate, openingWordMs = word, openingFadeMs = 400) - gate
                assertTrue("word $word at $past: $previous then $ink", ink - previous in 0L..2L)
                assertTrue("never behind the voice nor past the lead", ink in past..past + lead)
                if (end == null && ink >= word) end = past
                previous = ink
            }
            assertEquals("first word of $word ms", inkedAt.toDouble(), end!!.toDouble(), 2.0)
            assertEquals(2_000L + lead, previous)
        }
    }

    @Test
    fun `ramped lead plus settle lights word 1 after media-item handoff`() {
        // Hani 3:7-shaped row: short word 1 inside the post-handoff settle window.
        val segments = listOf(
            Segment(position = 1, startMs = 210, endMs = 490),
            Segment(position = 2, startMs = 490, endMs = 1_340),
        )
        val clock = HighlightClock()
        val words = mutableListOf<Int?>()
        for (tick in 0 until 25) {
            val pos = tick * 33L
            val raw = OutputLatency.highlightMs(
                mediaPositionMs = pos,
                latencyMs = 0,
                leadMs = 114,
                leadNotBeforeMs = segments.first().startMs,
            )
            val key = "ayah7"
            val ms = clock.sample(key, raw)
            words.add(HighlightEngine.activeWord(segments, ms))
        }
        assertTrue(
            "word 1 must light before word 2 after handoff; saw $words",
            words.any { it == 1 },
        )
        val firstLit = words.first { it != null }
        assertEquals(1, firstLit)
    }

}

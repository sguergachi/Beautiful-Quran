package com.beautifulquran.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class TarjiSyncClockTest {

    @Test
    fun `44100 Hz hop clock keeps its exact content duration`() {
        assertEquals(
            19.954648526,
            analysisHopContentMs(sourceSampleRate = 44_100, decimation = 5, hopSamples = 176),
            0.000000001,
        )
        assertEquals(
            20.0,
            analysisHopContentMs(sourceSampleRate = 48_000, decimation = 6, hopSamples = 160),
            0.0,
        )
    }

    @Test
    fun `sink timestamps carry in content time and hold during pause`() {
        val sink = TarjiSinkPosition(rendererMs = 10_000.0, wallNanos = 1_000_000_000L)
        for (speed in listOf(0.75f, 1f, 1.25f, 1.5f)) {
            assertEquals(10_000.0 + 33 * speed, sink.at(1_033_000_000L, speed, true), 1e-6)
            assertEquals(10_000.0, sink.at(2_000_000_000L, speed, false), 0.0)
            assertEquals(10_000.0 + 132 * speed, sink.at(1_132_000_000L, speed, true), 1e-6)
            assertEquals(10_000.0 + 1000 * speed, sink.at(2_000_000_000L, speed, true), 1e-6)
        }
    }

    @Test
    fun `an optimistic resume cannot advance a paused sink snapshot through the pause`() {
        val paused = TarjiSinkPosition(500.0, 1_000_000_000L, playing = false)
        assertEquals(500.0, paused.at(11_000_000_000L, 1f, playing = true), 0.0)
        val resumed = TarjiSinkPosition(500.0, 11_000_000_000L, playing = true)
        assertEquals(533.0, resumed.at(11_033_000_000L, 1f, playing = true), 1e-6)
    }

    private val hopMs = 20.0

    /** A held note at level 0.1 whose loudness ripples [depth] deep at 5 Hz,
     * riding a slow swell — the 20 ms RMS of hop [hop]. */
    private fun voiceRms(hop: Int, depth: Float = 0.1f, swell: Float = 0.3f): Float {
        val seconds = (hop + 0.5) * hopMs / 1000.0
        return (0.1 * (1 + swell * kotlin.math.sin(2 * Math.PI * 0.7 * seconds)) *
            (1 + depth * kotlin.math.sin(2 * Math.PI * 5.0 * seconds))).toFloat()
    }

    private fun ripple(contentMs: Double): Float =
        kotlin.math.sin(2 * Math.PI * 5.0 * contentMs / 1000.0).toFloat()

    @Test
    fun `ear pulse is the voice's ripple, in phase, whatever its depth`() {
        val period = TarjiEarPulse.periodHops(5f, hopMs)
        assertEquals(10, period)
        for (depth in listOf(0.04f, 0.1f, 0.3f)) {
            val series = FloatArray(200) { voiceRms(it, depth) }
            val pulse = FloatArray(200) {
                if (it !in 40..150) 0f
                else TarjiEarPulse.at(series, series.size, it, 0, 199, period, TarjiEarPulse.AMPLITUDE_FLOOR)
            }
            /** Correlation with the ripple as heard [lagHops] later. */
            fun match(lagHops: Int): Float {
                var dot = 0f; var a = 0f; var b = 0f
                for (hop in 40..150) {
                    val heard = ripple((hop + lagHops + 0.5) * hopMs)
                    dot += pulse[hop] * heard; a += pulse[hop] * pulse[hop]; b += heard * heard
                }
                return dot / kotlin.math.sqrt(a * b)
            }
            // Zero phase: the pulse of a hop is the ripple of that same hop —
            // a hop either way already matches worse.
            assertEquals("depth $depth at the ear", true, match(0) > 0.93f)
            assertEquals("depth $depth is neither early nor late", true,
                match(0) > match(1) && match(0) > match(-1))
            // And it swings fully whatever the ripple's depth.
            val reach = (40..150).maxOf { kotlin.math.abs(pulse[it]) }
            assertEquals("depth $depth reach $reach", true, reach in 0.85f..1.5f)
        }
        // On a deep ripple the swell barely colours it.
        val deep = FloatArray(200) { voiceRms(it, 0.3f) }
        for (hop in 40..150) {
            assertEquals(ripple((hop + 0.5) * hopMs),
                TarjiEarPulse.at(deep, 200, hop, 0, 199, period, TarjiEarPulse.AMPLITUDE_FLOOR), 0.25f)
        }
    }

    @Test
    fun `ear pulse leaves a steady note and a bare swell alone`() {
        val period = TarjiEarPulse.periodHops(5f, hopMs)
        val steady = FloatArray(200) { 0.1f }
        val swell = FloatArray(200) { voiceRms(it, depth = 0f) }
        val breath = FloatArray(200) { 0.1f * (1f + 0.004f * if (it % 2 == 0) 1f else -1f) }
        for (hop in 40..150) {
            val floor = TarjiEarPulse.AMPLITUDE_FLOOR
            assertEquals(0f, TarjiEarPulse.at(steady, 200, hop, 0, 199, period, floor), 1e-4f)
            // A slow, deep swell is the level; what is left of it stays
            // under half a swing instead of a second-long flare.
            assertEquals(0f, TarjiEarPulse.at(swell, 200, hop, 0, 199, period, floor), 0.5f)
            // Flutter under the floor is not blown up into a flicker.
            assertEquals(0f, TarjiEarPulse.at(breath, 200, hop, 0, 199, period, floor), 0.2f)
        }
    }

    @Test
    fun `ear pulse period follows the detected rate`() {
        assertEquals(6, TarjiEarPulse.periodHops(8f, hopMs))
        assertEquals(12, TarjiEarPulse.periodHops(4.17f, hopMs))
        assertEquals(16, TarjiEarPulse.periodHops(3.1f, hopMs))
        assertEquals(16, TarjiEarPulse.periodHops(1.6f, hopMs))
        assertEquals(6, TarjiEarPulse.periodHops(10f, hopMs))
        assertEquals(10, TarjiEarPulse.periodHops(0f, hopMs))
    }
}

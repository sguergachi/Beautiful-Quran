package com.beautifulquran.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRateMeterTest {
    private val ms = 1_000_000L

    @Test
    fun `counts the frames inside the last second`() {
        val meter = FrameRateMeter()
        for (i in 0 until 120) meter.add(startNanos = i * 8_333_333L, totalNanos = 5 * ms)
        val reading = meter.reading(nowNanos = 1_000 * ms, refreshHz = 120f)
        assertEquals(120, reading.fps)
        assertEquals(0, reading.lateFrames)
        assertEquals(5f, reading.worstMs, 0.01f)
    }

    @Test
    fun `frames older than the window drop out`() {
        val meter = FrameRateMeter()
        for (i in 0 until 60) meter.add(startNanos = i * 16 * ms, totalNanos = 4 * ms)
        // Everything happened more than a second before now: an idle screen.
        assertEquals(0, meter.reading(nowNanos = 5_000 * ms, refreshHz = 60f).fps)
    }

    @Test
    fun `a frame past one refresh interval is late`() {
        val meter = FrameRateMeter()
        meter.add(0, 6 * ms)
        meter.add(8 * ms, 14 * ms)
        val reading = meter.reading(nowNanos = 100 * ms, refreshHz = 120f)
        assertEquals(1, reading.lateFrames)
        assertEquals(14f, reading.worstMs, 0.01f)
    }

    @Test
    fun `the ring keeps the newest frames when it fills`() {
        val meter = FrameRateMeter(capacity = 4)
        for (i in 0 until 10) meter.add(startNanos = i * ms, totalNanos = ms)
        assertEquals(4, meter.reading(nowNanos = 10 * ms, refreshHz = 60f).fps)
    }

    @Test
    fun `lines read as fps over the panel rate and worst frame`() {
        val lines = FrameRateReading(fps = 118, worstMs = 9.25f, lateFrames = 2, refreshHz = 120f).lines()
        assertEquals("118 fps · 120 Hz", lines[0])
        assertEquals("worst 9.3 ms · late 2", lines[1])
    }
}

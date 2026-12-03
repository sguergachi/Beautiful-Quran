package com.beautifulquran.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRateMeterTest {
    private val ms = 1_000_000L

    @Test
    fun `counts the frames inside the last second`() {
        val meter = FrameRateMeter()
        for (i in 0 until 120) meter.add(startNanos = i * 8_333_333L, totalNanos = 5 * ms)
        val reading = meter.reading(nowNanos = 1_000 * ms, modeHz = 120f)
        assertEquals(120, reading.fps)
        assertEquals(0, reading.lateFrames)
        assertEquals(5f, reading.worstMs, 0.01f)
    }

    @Test
    fun `frames older than the window drop out`() {
        val meter = FrameRateMeter()
        for (i in 0 until 60) meter.add(startNanos = i * 16 * ms, totalNanos = 4 * ms)
        // Everything happened more than a second before now: an idle screen.
        assertEquals(0, meter.reading(nowNanos = 5_000 * ms, modeHz = 60f).fps)
    }

    @Test
    fun `a frame past one refresh interval is late`() {
        val meter = FrameRateMeter()
        meter.add(0, 6 * ms)
        meter.add(8 * ms, 14 * ms)
        val reading = meter.reading(nowNanos = 100 * ms, modeHz = 120f)
        assertEquals(1, reading.lateFrames)
        assertEquals(14f, reading.worstMs, 0.01f)
    }

    @Test
    fun `the ring keeps the newest frames when it fills`() {
        val meter = FrameRateMeter(capacity = 4)
        for (i in 0 until 10) meter.add(startNanos = i * ms, totalNanos = ms)
        assertEquals(4, meter.reading(nowNanos = 10 * ms, modeHz = 60f).fps)
    }

    @Test
    fun `lines read as fps over the panel rate and worst frame`() {
        val lines = FrameRateReading(fps = 118, worstMs = 9.25f, lateFrames = 2, modeHz = 120f).lines()
        assertEquals("118 fps · mode 120 Hz", lines[0])
        assertEquals("worst 9.3 ms · late 2", lines[1])
    }

    @Test
    fun `a panel running below its mode is not called late`() {
        val meter = FrameRateMeter()
        // 60 Hz frames (16.7 ms apart, 12 ms each) while the mode says 120 Hz.
        for (i in 0 until 60) meter.add(startNanos = i * 16_666_667L, totalNanos = 12 * ms)
        val reading = meter.reading(nowNanos = 1_000 * ms, modeHz = 120f)
        assertEquals(0, reading.lateFrames)
        assertEquals(60, reading.fps)
    }

    @Test
    fun `a frame delivered out of order does not hide the newer ones`() {
        val meter = FrameRateMeter()
        meter.add(900 * ms, ms)
        meter.add(100 * ms, ms) // older start, delivered later
        meter.add(950 * ms, ms)
        assertEquals(2, meter.reading(nowNanos = 1_200 * ms, modeHz = 60f).fps)
    }
}

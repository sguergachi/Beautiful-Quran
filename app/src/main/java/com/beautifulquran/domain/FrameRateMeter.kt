package com.beautifulquran.domain

import java.util.Locale

/**
 * What the developer frame-rate overlay shows: how many frames the app
 * actually presented in the last second, and how well they met the panel's
 * deadline. Pure and clock-free, so it is tested without a window.
 */
data class FrameRateReading(
    /** Frames whose vsync fell in the window; 0 when nothing was drawn (an idle screen). */
    val fps: Int,
    /** The slowest frame's total duration in the window, in milliseconds. */
    val worstMs: Float,
    /** Frames that took longer than one refresh interval. */
    val lateFrames: Int,
    val refreshHz: Float,
) {
    /** Two short lines, small enough to sit in a corner. */
    fun lines(): List<String> = listOf(
        "$fps fps · ${refreshHz.toInt()} Hz",
        "worst ${String.format(Locale.US, "%.1f", worstMs)} ms · late $lateFrames",
    )
}

/**
 * A rolling record of presented frames, fed from the platform's per-frame
 * metrics (a background thread) and read from the UI thread. A passive
 * listener: it never asks for a frame, so an idle screen reads 0 fps rather
 * than the meter itself keeping the display awake.
 */
class FrameRateMeter(
    private val windowNanos: Long = 1_000_000_000L,
    capacity: Int = 512,
) {
    private val starts = LongArray(capacity)
    private val totals = LongArray(capacity)
    private var next = 0
    private var size = 0

    @Synchronized
    fun add(startNanos: Long, totalNanos: Long) {
        starts[next] = startNanos
        totals[next] = totalNanos
        next = (next + 1) % starts.size
        if (size < starts.size) size++
    }

    @Synchronized
    fun reading(nowNanos: Long, refreshHz: Float): FrameRateReading {
        val intervalNanos = if (refreshHz > 0f) (1_000_000_000.0 / refreshHz).toLong() else Long.MAX_VALUE
        var count = 0
        var late = 0
        var worst = 0L
        for (back in 1..size) {
            val index = (next - back + starts.size) % starts.size
            if (nowNanos - starts[index] > windowNanos) break
            count++
            if (totals[index] > intervalNanos) late++
            if (totals[index] > worst) worst = totals[index]
        }
        val fps = (count * 1_000_000_000.0 / windowNanos).toInt()
        return FrameRateReading(fps, worst / 1_000_000f, late, refreshHz)
    }
}

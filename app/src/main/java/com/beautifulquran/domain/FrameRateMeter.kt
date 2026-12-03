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
    /** Frames that took longer than one refresh interval (see [FrameRateMeter.reading]). */
    val lateFrames: Int,
    /** The display mode's rate, which an adaptive panel may be running below. */
    val modeHz: Float,
) {
    /** Two short lines, small enough to sit in a corner. */
    fun lines(): List<String> = listOf(
        "$fps fps · mode ${modeHz.toInt()} Hz",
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

    /**
     * The window's frames up to [nowNanos]. A frame is *late* when it took longer
     * than the shortest vsync spacing seen in the window, which is the rate the
     * panel is really running at: an adaptive panel in a 120 Hz mode may be
     * showing 60 Hz frames, and the mode's 8.3 ms would call every one of them
     * late. With too few frames to see a spacing it falls back to [modeHz].
     */
    @Synchronized
    fun reading(nowNanos: Long, modeHz: Float): FrameRateReading {
        var count = 0
        var worst = 0L
        var spacing = Long.MAX_VALUE
        var previousStart = -1L
        // Oldest to newest. Metrics arrive on another thread, so start times are
        // not guaranteed monotonic: out-of-window frames are skipped, never a
        // reason to stop.
        for (back in size downTo 1) {
            val index = (next - back + starts.size) % starts.size
            val start = starts[index]
            if (nowNanos - start > windowNanos || start > nowNanos + windowNanos) continue
            count++
            if (totals[index] > worst) worst = totals[index]
            if (previousStart >= 0L && start > previousStart) {
                spacing = minOf(spacing, start - previousStart)
            }
            previousStart = start
        }
        val modeInterval = if (modeHz > 0f) (1_000_000_000.0 / modeHz).toLong() else Long.MAX_VALUE
        val interval = if (spacing >= MIN_SPACING_NANOS && spacing < Long.MAX_VALUE) spacing else modeInterval
        var late = 0
        for (back in size downTo 1) {
            val index = (next - back + starts.size) % starts.size
            if (nowNanos - starts[index] > windowNanos || starts[index] > nowNanos + windowNanos) continue
            // Half a millisecond of slack: totals and vsync stamps are not exact.
            if (totals[index] > interval + SLACK_NANOS) late++
        }
        val fps = (count * 1_000_000_000.0 / windowNanos).toInt()
        return FrameRateReading(fps, worst / 1_000_000f, late, modeHz)
    }

    private companion object {
        /** Shorter than any real panel's vsync (250 Hz), so a duplicate stamp is not a spacing. */
        const val MIN_SPACING_NANOS = 4_000_000L
        const val SLACK_NANOS = 500_000L
    }
}

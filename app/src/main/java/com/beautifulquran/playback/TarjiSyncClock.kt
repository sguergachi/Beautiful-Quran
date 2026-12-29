package com.beautifulquran.playback

import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Exact content duration represented by one decimated analysis hop. */
internal fun analysisHopContentMs(
    sourceSampleRate: Int,
    decimation: Int,
    hopSamples: Int,
): Double = hopSamples * decimation * 1_000.0 / sourceSampleRate

/** A real sink presentation timestamp, published on the audio thread. */
internal data class TarjiSinkPosition(val rendererMs: Double, val wallNanos: Long, val playing: Boolean = true) {
    fun at(wallNanos: Long, speed: Float, playing: Boolean): Double = rendererMs +
        // Media3 can sleep for half a large output buffer between sink reads.
        if (playing && this.playing) ((wallNanos - this.wallNanos) / 1e6).coerceAtLeast(0.0) * speed else 0.0
}

/**
 * The visible pulse: the voice's own flutter around its local level, for any
 * hop of a per-hop series (20 ms RMS for intensity, folded pitch for vibrato).
 *
 * The detector's tremolo answers a different question — is there a periodic
 * reverberation on this hold — from a causal 1.3 s window, and what it leaves
 * after removing that window's trend is mostly the hold's slow swell: one
 * flare a half-second long where the ear hears five ripples. The light has a
 * luxury the detector does not: the hops after it are already in hand, and the
 * level around it can be taken from both sides:
 *
 *     pulse(h) = (series(h) − mean over one pulse period centred on h)
 *                ÷ the flutter's own recent amplitude
 *
 * A mean over exactly one period holds none of the pulse, so the swell drops
 * out and the ripple stays, in phase — a centred window has no lag to correct.
 * The result is ~−1..1 whatever the ripple's depth, floored so a steady note
 * does not have its noise blown up into a flicker.
 */
internal object TarjiEarPulse {

    /** One pulse period in hops, held to what still reads as a pulse. */
    fun periodHops(rateHz: Float, hopMs: Double): Int =
        if (rateHz > 0f && hopMs > 0.0) {
            (1000.0 / (rateHz * hopMs)).roundToLong().toInt().coerceIn(MIN_PERIOD_HOPS, MAX_PERIOD_HOPS)
        } else {
            DEFAULT_PERIOD_HOPS
        }

    /**
     * Pulse at [hop] of [series], a ring of [size] slots holding hops
     * [oldest]..[newest] (a plain array is a ring that never wraps).
     * [floor] is the smallest flutter, as a fraction of the level, that is
     * shown at full swing.
     */
    fun at(
        series: FloatArray,
        size: Int,
        hop: Int,
        oldest: Int,
        newest: Int,
        periodHops: Int,
        floor: Float,
    ): Float {
        if (newest < oldest) return 0f
        val half = periodHops / 2
        var sumSq = 0f
        var level = 0f
        var flutter = 0f
        for (j in hop - periodHops..hop) {
            // Centred mean over one period; an even period halves its ends.
            var mean = 0f
            for (k in j - half..j + half) {
                val weight = if (periodHops % 2 == 0 && (k == j - half || k == j + half)) 0.5f else 1f
                mean += weight * series[k.coerceIn(oldest, newest) % size]
            }
            mean /= if (periodHops % 2 == 0) periodHops.toFloat() else (2 * half + 1).toFloat()
            // A 1-2-1 blur takes the pitch-period beat out of a 20 ms RMS.
            val value = (series[(j - 1).coerceIn(oldest, newest) % size] +
                2f * series[j.coerceIn(oldest, newest) % size] +
                series[(j + 1).coerceIn(oldest, newest) % size]) * 0.25f
            val residual = value - mean
            sumSq += residual * residual
            if (j == hop) {
                level = mean
                flutter = residual
            }
        }
        val amplitude = sqrt(2f * sumSq / (periodHops + 1))
        val scale = maxOf(amplitude, floor * abs(level), 1e-6f)
        return (flutter / scale).coerceIn(-1.5f, 1.5f)
    }

    /**
     * The pulse at the centre of every hop from [from] on, for the Tarjīʿ Lab's replay. Hops before
     * [from] (a capture's lead-in) only supply the level behind the first.
     */
    fun series(
        hopRms: FloatArray,
        pitch: FloatArray,
        pitchLeadHops: FloatArray,
        rateHz: FloatArray,
        usesAmplitude: BooleanArray,
        hopMs: Double,
        from: Int,
    ): FloatArray {
        val newest = hopRms.size - 1
        return FloatArray(hopRms.size - from) { i ->
            val hop = from + i
            val period = periodHops(rateHz[hop], hopMs)
            if (usesAmplitude[hop]) {
                at(hopRms, hopRms.size, hop, 0, newest, period, AMPLITUDE_FLOOR)
            } else {
                between(pitch, hop + pitchLeadHops[hop], period, PITCH_FLOOR)
            }
        }
    }

    /** [at] between two hops of [series]: at [centre], counted in hops. */
    fun between(series: FloatArray, centre: Float, periodHops: Int, floor: Float): Float {
        val newest = series.lastIndex
        val at = centre.coerceIn(0f, newest.toFloat())
        val first = at.toInt()
        val a = at(series, series.size, first, 0, newest, periodHops, floor)
        val b = at(series, series.size, minOf(first + 1, newest), 0, newest, periodHops, floor)
        return a + (at - first) * (b - a)
    }

    /** Smallest intensity flutter shown at full swing (fraction of level). */
    const val AMPLITUDE_FLOOR = 0.03f
    /** Smallest pitch flutter shown at full swing — about five cents. */
    const val PITCH_FLOOR = 0.003f

    // 8 Hz .. 3 Hz at 20 ms hops. A slower pulse keeps the 3 Hz window: its
    // level then holds a little of the pulse, which costs depth, not phase.
    private const val MIN_PERIOD_HOPS = 6
    private const val MAX_PERIOD_HOPS = 16
    private const val DEFAULT_PERIOD_HOPS = 10
}

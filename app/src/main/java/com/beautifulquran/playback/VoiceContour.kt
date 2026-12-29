package com.beautifulquran.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * How high a verse's voice stands from moment to moment: its pitch and its
 * strength together, smoothed past the tremble of a tarjīʿ (which has a light
 * of its own) so that only the voice's real climbs and falls are left.
 *
 * Read from the recording ahead of time, so the smoothing looks both ways and
 * the contour never trails the voice. Heights only mean something against each
 * other: 1 is a climb of [SEMITONES] or a swell of [DECIBELS].
 */
internal class VoiceContour private constructor(
    private val height: FloatArray,
    private val hopMs: Double,
    private val originMs: Double,
    private val sounds: BooleanArray,
) {
    /** Height at [mediaMs] on the verse's own clock, held flat past either end. */
    fun heightAt(mediaMs: Float): Float {
        // A hop's measurement stands at its centre.
        val at = ((mediaMs - originMs) / hopMs - 0.5).coerceIn(0.0, height.lastIndex.toDouble())
        val i = at.toInt().coerceAtMost(height.lastIndex - 1)
        val f = (at - i).toFloat()
        return height[i] + (height[i + 1] - height[i]) * f
    }

    /** When the voice last sounded between [fromMs] and [toMs]; [fromMs] if it did not. */
    fun lastHeard(fromMs: Float, toMs: Float): Float {
        var i = ((toMs - originMs) / hopMs - 0.5).toInt().coerceAtMost(sounds.lastIndex)
        while (i >= 0) {
            val ms = (originMs + (i + 0.5) * hopMs).toFloat()
            if (ms <= fromMs) break
            if (sounds[i]) return ms
            i--
        }
        return fromMs
    }

    companion object {
        /**
         * [pitchHz] (0 where unvoiced) and [rms], one value a hop of [hopMs] from
         * [originMs]; null when there is too little. Hops not [voiced] weigh
         * next to nothing: the voice does not sink because a consonant shut it.
         */
        fun of(
            pitchHz: FloatArray, rms: FloatArray, hopMs: Double, originMs: Double = 0.0, voiced: BooleanArray? = null,
        ): VoiceContour? {
            val n = minOf(pitchHz.size, rms.size)
            if (n < 2 || hopMs <= 0.0) return null
            var loudest = 0f
            for (i in 0 until n) loudest = maxOf(loudest, rms[i])
            if (loudest <= 0f) return null
            val level = FloatArray(n) { (20f * log10(rms[it] / loudest + 1e-6f)).coerceAtLeast(-FLOOR_DB) }
            // Pitch in semitones, each value in the octave nearest where the
            // voice has just been: the detector folds, and a fold is not a leap
            // of the voice. The middle of the last few, so one stray reading
            // cannot carry the rest an octave off with it.
            val pitch = FloatArray(n)
            val heard = FloatArray(n)
            val recent = FloatArray(RECENT)
            val sorted = FloatArray(RECENT)
            var kept = 0
            var lastAt = 0
            for (i in 0 until n) {
                if (pitchHz[i] <= 0f || level[i] <= -FLOOR_DB / 2 || voiced?.get(i) == false) continue
                if ((i - lastAt) * hopMs > OCTAVE_MEMORY_MS) kept = 0
                var note = 12f * log2(pitchHz[i])
                if (kept > 0) {
                    val size = minOf(kept, RECENT)
                    recent.copyInto(sorted, 0, 0, size)
                    sorted.sort(0, size)
                    val near = sorted[size / 2]
                    note -= 12f * ((note - near) / 12f).roundToInt()
                    // A lone reading far from the voice is not the voice.
                    heard[i] = if (abs(note - near) > STRAY_SEMITONES) 0f else 1f
                } else heard[i] = 1f
                recent[kept++ % RECENT] = note
                lastAt = i
                pitch[i] = note
            }
            val reach = (SMOOTH_MS * 2.5 / hopMs).roundToInt().coerceAtLeast(1)
            val kernel = FloatArray(reach + 1) { exp(-0.5 * (it * hopMs / SMOOTH_MS) * (it * hopMs / SMOOTH_MS)).toFloat() }
            var note = Float.NaN
            val notes = FloatArray(n)
            val levels = FloatArray(n)
            for (i in 0 until n) {
                var p = 0f; var pw = 0f; var l = 0f; var lw = 0f
                for (k in -reach..reach) {
                    val j = i + k
                    if (j !in 0 until n) continue
                    val w = kernel[abs(k)]
                    val s = if (voiced?.get(j) == false) w * UNVOICED else w
                    l += s * level[j]; lw += s
                    p += w * heard[j] * pitch[j]; pw += w * heard[j]
                }
                levels[i] = l / lw
                // Through a consonant the voice is taken to stand where it stood.
                if (pw > 0.05f) note = p / pw
                notes[i] = note
            }
            val first = notes.firstOrNull { !it.isNaN() } ?: 0f
            return VoiceContour(FloatArray(n) {
                (if (notes[it].isNaN()) first else notes[it]) / SEMITONES + levels[it] / DECIBELS
            }, hopMs, originMs, BooleanArray(n) { heard[it] > 0f })
        }

        private const val UNVOICED = 0.02f

        const val SEMITONES = 3f
        const val DECIBELS = 12f
        private const val SMOOTH_MS = 110.0
        private const val FLOOR_DB = 40f
        private const val OCTAVE_MEMORY_MS = 600.0
        /** Voiced readings the octave is judged by: 220 ms. */
        private const val RECENT = 11
        private const val STRAY_SEMITONES = 4f
    }
}

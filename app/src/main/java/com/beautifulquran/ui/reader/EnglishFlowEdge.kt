package com.beautifulquran.ui.reader

import com.beautifulquran.domain.AudibleSilence
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * How wide, in media milliseconds, the English leaf blurs its wash edge so
 * words run into each other as one flow. A word the plan inks in a third of its
 * period and then holds still (short words, a gloss that borrows time) is a
 * step; a Gaussian of 200 ms turns a 450 ms step train into a near-steady
 * ramp (speed within 2% across the train), where the 140 ms the plans use still
 * leaves a 1.7x speed ripple.
 */
internal const val ENGLISH_FLOW_SIGMA_MS = 200f

/**
 * Seventeen taps a quarter σ apart, out to ±2σ. Sparser taps alias against a
 * ~150 ms fill and leave a 1.6x speed ripple at σ = 200 ms; at this spacing a
 * 450 ms step train comes out within 2% of a steady ramp.
 */
private val FLOW_OFFSETS = FloatArray(17) { (it - 8) / 4f }
private val FLOW_WEIGHTS = FloatArray(FLOW_OFFSETS.size) { exp(-.5f * FLOW_OFFSETS[it] * FLOW_OFFSETS[it]) }
    .let { raw -> val sum = raw.sum(); FloatArray(raw.size) { raw[it] / sum } }

/**
 * The media times a blur must never reach across: where the voice starts, where
 * the plan ends, and each end of a real pause. A stop is held, not eased into.
 */
internal fun englishFlowStops(
    voiceStartMs: Long,
    planEndMs: Long,
    silence: List<AudibleSilence>,
): LongArray = buildList {
    add(voiceStartMs)
    add(planEndMs)
    silence.filter { it.endMs - it.startMs >= ENGLISH_PAUSE_MS }.forEach { add(it.startMs); add(it.endMs) }
}.sorted().toLongArray()

/**
 * One wash edge, with its speed smoothed so the ink flows from word to word
 * instead of filling each and standing still.
 *
 * [edgeAt] is the plan's own monotone edge at a media time. A symmetric kernel
 * keeps each word's middle on its time (no delay is added), and the kernel
 * narrows to a third of the distance to the nearest of [stops], so at a pause,
 * the voice's start and the plan's end the blur is nothing and the edge is the
 * plan's exactly: the stop is crisp and the next word leaves with the voice.
 */
internal fun englishFlowEdge(
    positionMs: Long,
    stops: LongArray,
    sigmaMs: Float = ENGLISH_FLOW_SIGMA_MS,
    edgeAt: (Long) -> Float,
): Float {
    var nearest = Long.MAX_VALUE
    for (stop in stops) nearest = min(nearest, abs(positionMs - stop))
    val sigma = min(sigmaMs, nearest / 3f)
    if (sigma < 1f) return edgeAt(positionMs)
    var edge = 0f
    for (i in FLOW_OFFSETS.indices) {
        edge += FLOW_WEIGHTS[i] * edgeAt(positionMs + (FLOW_OFFSETS[i] * sigma).toLong())
    }
    return edge
}

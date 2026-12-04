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
 * The blur widths the conductor may use, narrowest first, and the share of
 * connected reading it may leave moving below a quarter of its mean speed.
 * Verses whose plan already flows keep the narrowest; a verse that steps is
 * given the least extra blur that brings it under the target.
 */
internal val ENGLISH_FLOW_SIGMAS = floatArrayOf(ENGLISH_FLOW_SIGMA_MS, 300f, 400f, 550f)
internal const val ENGLISH_FLOW_IDLE_TARGET = .02f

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

/** Windows this close to a stop are not scored: the blur narrows there on purpose, so a stop stays crisp. */
private const val FLOW_STOP_MARGIN_MS = 300L

/**
 * The share of connected reading (windows of 600 ms with no stop inside or within [FLOW_STOP_MARGIN_MS]) during
 * which the edge moves below a quarter of that window's mean speed, speed taken
 * over 140 ms: what a reader sees as the ink standing still between words.
 */
internal fun englishFlowIdle(
    startMs: Long,
    endMs: Long,
    stops: LongArray,
    sigmaMs: Float,
    edgeAt: (Long) -> Float,
): Float {
    val step = 20L
    val count = ((endMs - startMs) / step).toInt() + 1
    if (count < 40) return 0f
    val edge = FloatArray(count) { englishFlowEdge(startMs + it * step, stops, sigmaMs, edgeAt) }
    val speed = FloatArray(count - 7) { edge[it + 7] - edge[it] }
    var windows = 0
    var idle = 0f
    var at = 0
    while (at + 30 <= speed.size) {
        val from = startMs + at * step
        val to = from + (30 + 7) * step
        if (stops.none { it > from - FLOW_STOP_MARGIN_MS && it < to + FLOW_STOP_MARGIN_MS }) {
            var mean = 0f
            for (i in at until at + 30) mean += speed[i]
            mean /= 30
            if (mean > 1e-4f) {
                var slow = 0
                for (i in at until at + 30) if (speed[i] < mean * .25f) slow++
                windows++
                idle += slow / 30f
            }
        }
        at += 3
    }
    return if (windows == 0) 0f else idle / windows
}

/**
 * The verse's conductor: the narrowest blur in [ENGLISH_FLOW_SIGMAS] under which
 * the whole verse flows ([ENGLISH_FLOW_IDLE_TARGET]), the widest when none does.
 * A plan that already runs on keeps the gentlest blur and moves nothing; one
 * that steps (a gloss given a fraction of its period) is blurred only as much as
 * it needs, and never across a stop.
 */
internal fun englishFlowSigma(
    startMs: Long,
    endMs: Long,
    stops: LongArray,
    edgeAt: (Long) -> Float,
): Float {
    // Sample the plan's edge once on a 20 ms grid (padded by the widest kernel)
    // and score every width on those samples: a few thousand edge reads rather
    // than ~70k, so choosing costs well under a millisecond.
    val step = 20L
    val count = ((endMs - startMs) / step).toInt() + 1
    if (count < 40) return ENGLISH_FLOW_SIGMA_MS
    val pad = (2 * ENGLISH_FLOW_SIGMAS.last() / step).toInt() + 2
    val samples = FloatArray(count + 2 * pad) { edgeAt(startMs + (it - pad) * step) }
    val sampled = { at: Long ->
        val x = (at - startMs).toFloat() / step + pad
        val i = x.toInt().coerceIn(0, samples.size - 2)
        val f = (x - i).coerceIn(0f, 1f)
        samples[i] + (samples[i + 1] - samples[i]) * f
    }
    return ENGLISH_FLOW_SIGMAS.firstOrNull {
        englishFlowIdle(startMs, endMs, stops, it, sampled) <= ENGLISH_FLOW_IDLE_TARGET
    } ?: ENGLISH_FLOW_SIGMAS.last()
}

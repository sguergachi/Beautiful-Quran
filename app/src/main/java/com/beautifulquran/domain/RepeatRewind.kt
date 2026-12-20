package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment

/**
 * The rewind pulse: leading the eye back to the word a reciter will repeat.
 *
 * When the voice reaches its furthest word and then goes back several words
 * to say them again, there is a silence between the two, and in it the reader
 * cannot tell where the voice will come back in. In that silence the words
 * already read fade one at a time, newest first, at a steady tempo, ending on
 * the word the voice returns to: the eye travels back across the line with
 * them. The orange repeat wash then goes over the faded words again, each one
 * lifting back to full ink as it is re-said.
 *
 * The tempo is the silence's: the same number of words fade faster in a short
 * breath and slower in a long one, never slower than [Settings.maxStepMs] per
 * word, so a long pause lands early and rests on the target.
 *
 * Pure: a [Plan] per backtrack is worked out once per verse from its timings
 * and the audible pauses read from its audio ([AudibleSilence] ranges); [cover]
 * reads one word's fade at one frame. A cover is the share of paper laid over
 * the glyphs (0 is full ink), the same quantity the reader's paper covers use,
 * so the Arabic is never dimmed through glyph alpha.
 */
object RepeatRewind {

    data class Settings(
        /** Only a jump back at least this many words gets a rewind. */
        val minDistance: Int = 2,
        /** Slowest tempo: one word per this many media ms. */
        val maxStepMs: Long = 280L,
        /** Each word's fade spans this many steps, so neighbours overlap into one smooth wave. */
        val fadeSteps: Float = 1.6f,
        /** The last fade completes this long before the voice returns, so the target is still when it does. */
        val landMs: Long = 90L,
    )

    /** One backtrack's rewind, on the verse's timing clock. */
    data class Plan(
        /** The furthest word reached: the first to fade. */
        val from: Int,
        /** The word the voice returns to: the last to fade. */
        val to: Int,
        /** Occurrence index of [from] whose hold contains the silence. */
        val preIndex: Int,
        /** Occurrence index that re-says [to]. */
        val jumpIndex: Int,
        /** Last occurrence before the chain re-says [from] (inclusive) or leaves. */
        val endIndex: Int,
        /** When [from] starts fading. */
        val startMs: Long,
        /** Time between one word starting to fade and the next. */
        val stepMs: Long,
        /** Each word's fade. */
        val fadeMs: Long,
        /** When the voice returns at [to]. */
        val jumpMs: Long,
    )

    /** A detected pause counts as the silence before a jump when it ends this close to it. */
    private const val PAUSE_REACH_MS = 350L

    /** A gap this long between the timed words is a silence even with no audio analysis. */
    private const val TIMING_GAP_MS = 120L

    /** No silence known: take at most this much of the held word's tail. */
    private const val FALLBACK_MS = 450L
    private const val FALLBACK_SHARE = 0.35

    /** A rewind is never squeezed into less than this. */
    private const val MIN_WINDOW_MS = 160L

    /** Where in a word's fade it is deepest before settling: the pulse's beat. */
    private const val PEAK_AT = 0.45f

    /** Rewinds for one verse's ordered [segments], given its audible [quiet] ranges. */
    fun plan(
        segments: List<Segment>,
        quiet: List<LongRange> = emptyList(),
        settings: Settings = Settings(),
    ): List<Plan> {
        if (segments.size < 2) return emptyList()
        val plans = ArrayList<Plan>()
        var runningMax = -1
        for (i in 0 until segments.lastIndex) {
            val here = segments[i]
            runningMax = maxOf(runningMax, here.position)
            val next = segments[i + 1]
            // Only a jump back from the furthest word reached: a rewind from
            // inside an earlier repeat would fade words behind still-lit ones.
            if (here.position != runningMax) continue
            if (here.position - next.position < settings.minDistance) continue
            val jumpMs = next.startMs
            if (jumpMs <= here.startMs) continue
            val silenceStart = silenceStart(here, jumpMs, quiet)
            val end = (jumpMs - settings.landMs).coerceAtLeast(here.startMs)
            val start = minOf(silenceStart, end - MIN_WINDOW_MS).coerceAtLeast(here.startMs)
            val window = (end - start).coerceAtLeast(1L)
            val words = here.position - next.position + 1
            val stepMs = (window / (words - 1 + settings.fadeSteps))
                .toLong().coerceIn(1L, settings.maxStepMs)
            var endIndex = i + 1
            for (j in i + 1..segments.lastIndex) {
                val p = segments[j].position
                if (p > here.position) break
                endIndex = j
                if (p == here.position) break
            }
            plans += Plan(
                from = here.position,
                to = next.position,
                preIndex = i,
                jumpIndex = i + 1,
                endIndex = endIndex,
                startMs = start,
                stepMs = stepMs,
                fadeMs = (stepMs * settings.fadeSteps).toLong().coerceAtLeast(1L),
                jumpMs = jumpMs,
            )
        }
        return plans
    }

    /** Where the silence before a jump at [jumpMs] begins, inside [here]'s hold. */
    private fun silenceStart(here: Segment, jumpMs: Long, quiet: List<LongRange>): Long {
        val pause = quiet
            .filter { it.first < jumpMs && it.last > here.startMs && it.last >= jumpMs - PAUSE_REACH_MS }
            .maxByOrNull { it.last }
        if (pause != null) return maxOf(pause.first, here.startMs)
        if (jumpMs - here.endMs >= TIMING_GAP_MS) return here.endMs
        val tail = minOf(FALLBACK_MS, ((jumpMs - here.startMs) * FALLBACK_SHARE).toLong())
        return jumpMs - tail
    }

    /**
     * The paper cover on word [position] when the voice is at occurrence
     * [occurrence] and the ink clock reads [inkMs]. [depth] is the cover a
     * rewound word rests at; [pulse] is how much deeper it dips on its beat.
     */
    fun cover(
        plans: List<Plan>,
        segments: List<Segment>,
        occurrence: Int?,
        inkMs: Long,
        position: Int,
        depth: Float,
        pulse: Float,
    ): Float {
        if (occurrence == null) return 0f
        val plan = plans.firstOrNull { occurrence in it.preIndex..it.endIndex } ?: return 0f
        if (position < plan.to || position > plan.from) return 0f
        if (occurrence == plan.preIndex) {
            val beat = plan.startMs + (plan.from - position) * plan.stepMs
            val u = (inkMs - beat).toFloat() / plan.fadeMs
            return (depth * envelope(u, pulse)).coerceIn(0f, MAX_COVER)
        }
        // The repeat is under way: each word lifts back to full ink as the
        // first occurrence at or past it is said, under the orange wash.
        for (j in plan.jumpIndex..occurrence) {
            val seg = segments[j]
            if (seg.position < position) continue
            val holdEnd = segments.getOrNull(j + 1)?.startMs ?: seg.endMs
            val span = (holdEnd - seg.startMs).coerceAtLeast(1L)
            val lift = smootherstep(((inkMs - seg.startMs).toFloat() / span).coerceIn(0f, 1f))
            return (depth * (1f - lift)).coerceIn(0f, MAX_COVER)
        }
        return depth.coerceIn(0f, MAX_COVER)
    }

    /** Never deeper than this: a rewound word must still read as read. */
    const val MAX_COVER = 0.9f

    /**
     * One word's fade over its own time [u] (0..1): it sinks to `1 + pulse`
     * on its beat and settles back to 1, the depth it rests at. Smooth at
     * both ends, so the wave of fades has no edges.
     */
    internal fun envelope(u: Float, pulse: Float): Float {
        if (u <= 0f) return 0f
        if (u >= 1f) return 1f
        val peak = 1f + pulse.coerceAtLeast(0f)
        return if (u <= PEAK_AT) {
            peak * smootherstep(u / PEAK_AT)
        } else {
            peak + (1f - peak) * smootherstep((u - PEAK_AT) / (1f - PEAK_AT))
        }
    }

    private fun smootherstep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * t * (t * (t * 6f - 15f) + 10f)
    }
}

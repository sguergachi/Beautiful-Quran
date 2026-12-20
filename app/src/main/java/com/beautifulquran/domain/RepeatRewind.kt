package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment

/**
 * The rewind wash: leading the eye back to the word a reciter will repeat.
 *
 * When the voice reaches its furthest word and then goes back several words
 * to say them again, there is a silence between the two, and in it the reader
 * cannot tell where the voice will come back in. Through that silence one soft
 * edge washes backwards over the words already read — the forward wash run in
 * reverse — fading them from the newest back to the word the voice returns to,
 * and reaching that word's first letter as the voice does. The orange repeat
 * wash then goes over the faded words again, each one inking back to full
 * as it is re-said.
 *
 * The edge is one continuous motion across the words: each word takes a share
 * of the run in proportion to its length (its [weight]), so the edge moves
 * at one visual speed, and the whole run gathers slowly out of rest and
 * settles into the target, its paper deepening in over the run's opening so
 * it never appears at once. It always waits for the silence: it starts when
 * the voice stops, never on a word still being said, so a short breath plays
 * it quicker and a verse whose silence is not known yet has none. It lands a
 * little after the voice returns ([Settings.landAfterMs]): the silence alone
 * was too short a run to read, so the edge finishes its last word as the
 * orange wash begins re-inking it.
 *
 * Everything (the edge, and each word inking back as it is re-said) runs on
 * the one frame clock. Following the orange wash's own progress instead read
 * a value composition had not caught up with for a frame or two as each word
 * became the repeat word, and the faded words flickered under it.
 *
 * Pure: a [Plan] per backtrack is worked out once per verse from its timings
 * and the audible pauses read from its audio; [shade] reads one word at one
 * frame as how much of it, from its start, still shows full ink, and
 * [strength] how deep the paper lies behind the edge.
 */
object RepeatRewind {

    data class Settings(
        /** Only a jump back at least this many words gets a rewind. */
        val minDistance: Int = 2,
        /**
         * How long after the voice returns the edge reaches the target's first
         * letter, at most half the target's voiced span, so the target always
         * has time to ink back as it is said.
         */
        val landAfterMs: Long = 300L,
        /** Share of the run spent gathering speed out of rest: a long, slow ease in. */
        val easeIn: Float = 0.35f,
    )

    /** One backtrack's rewind, on the verse's timing clock. */
    data class Plan(
        /** The furthest word reached: the first the edge crosses. */
        val from: Int,
        /** The word the voice returns to: the last. */
        val to: Int,
        /** Occurrence index of [from] whose hold contains the silence. */
        val preIndex: Int,
        /** Occurrence index that re-says [to]. */
        val jumpIndex: Int,
        /** Last occurrence before the chain re-says [from] (inclusive) or leaves. */
        val endIndex: Int,
        /** When the edge leaves the end of [from]. */
        val startMs: Long,
        /** When the voice returns at [to]. */
        val jumpMs: Long,
        /** When the edge reaches [to]'s first letter: [jumpMs] or a little after. */
        val landMs: Long,
        /** [Settings.easeIn] for this run. */
        val easeIn: Float,
        /**
         * Where along the whole run (0..1) the edge finishes each word, in the
         * order it crosses them: [from], [from] − 1, …, [to]. The last is 1.
         */
        val bounds: FloatArray,
    ) {
        override fun equals(other: Any?): Boolean = other is Plan && other.from == from && other.to == to &&
            other.preIndex == preIndex && other.jumpIndex == jumpIndex && other.endIndex == endIndex &&
            other.startMs == startMs && other.jumpMs == jumpMs && other.landMs == landMs &&
            other.easeIn == easeIn && other.bounds.contentEquals(bounds)

        override fun hashCode(): Int = (from * 31 + to) * 31 + startMs.hashCode()
    }

    /** [shade]: the rewind does not touch the word. */
    const val UNTOUCHED = 1f

    /** A detected pause counts as the silence before a jump when it ends this close to it. */
    private const val PAUSE_REACH_MS = 350L

    /** A gap this long between the timed words is a silence even with no audio analysis. */
    private const val TIMING_GAP_MS = 120L


    /** The paper deepens in over this share of the run, so the edge never appears at full strength. */
    private const val RAMP_SHARE = 0.2f

    /**
     * Share of the run spent settling into the target. With [Settings.easeIn]
     * the edge holds one steady speed between, 1/(1 − (in + out)/2) of the
     * run's average: 1.33× at the default 0.35 in. Easings peaking higher read
     * as fast on device: a full smootherstep crosses the middle words at 1.9×.
     */
    private const val EASE_OUT = 0.15f

    /** The edge lands no later than this share of the target's voiced span. */
    private const val LAND_SHARE = 0.5f

    /**
     * An audible breath between the voice stopping and the jump splits the
     * silence in two; quiet this close before the pause nearest the jump is the
     * same silence, and the rewind starts where the voice stopped.
     */
    private const val BREATH_BRIDGE_MS = 350L

    /** Rewinds for one verse's ordered [segments], given its audible [quiet] ranges. */
    fun plan(
        segments: List<Segment>,
        quiet: List<LongRange> = emptyList(),
        settings: Settings = Settings(),
        /** A word's length (its letters), so the edge crosses long words for longer. */
        weight: (position: Int) -> Float = { 1f },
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
            // Wait for the silence: no rewind over a word still being said.
            val start = silenceStart(here, jumpMs, quiet) ?: continue
            var endIndex = i + 1
            for (j in i + 1..segments.lastIndex) {
                val p = segments[j].position
                if (p > here.position) break
                endIndex = j
                if (p == here.position) break
            }
            val nextHoldEnd = segments.getOrNull(i + 2)?.startMs ?: next.endMs
            val targetVoiced = (minOf(next.endMs, nextHoldEnd) - next.startMs).coerceAtLeast(0L)
            val land = jumpMs + minOf(settings.landAfterMs.coerceAtLeast(0L), (targetVoiced * LAND_SHARE).toLong())
            plans += Plan(
                from = here.position,
                to = next.position,
                preIndex = i,
                jumpIndex = i + 1,
                endIndex = endIndex,
                startMs = start,
                jumpMs = jumpMs,
                landMs = land,
                easeIn = settings.easeIn.coerceIn(0f, 1f - EASE_OUT),
                bounds = bounds(here.position, next.position, weight),
            )
        }
        return plans
    }

    private fun bounds(from: Int, to: Int, weight: (Int) -> Float): FloatArray {
        val w = FloatArray(from - to + 1) { k -> weight(from - k).coerceAtLeast(0.5f) }
        val total = w.sum()
        var run = 0f
        return FloatArray(w.size) { k ->
            run += w[k]
            if (k == w.lastIndex) 1f else run / total
        }
    }

    /**
     * Where the silence before a jump at [jumpMs] begins, inside [here]'s hold:
     * an audible pause ending near the jump, else a gap in the timings; null
     * when neither is known (timings are contiguous, the audio not yet read).
     */
    private fun silenceStart(here: Segment, jumpMs: Long, quiet: List<LongRange>): Long? {
        val pause = quiet
            .filter { it.first < jumpMs && it.last > here.startMs && it.last >= jumpMs - PAUSE_REACH_MS }
            .maxByOrNull { it.last }
        if (pause != null) {
            var start = pause.first
            while (true) {
                val before = quiet.filter { it.last < start && start - it.last <= BREATH_BRIDGE_MS && it.first > here.startMs }
                    .maxByOrNull { it.last } ?: break
                start = before.first
            }
            return maxOf(start, here.startMs)
        }
        if (jumpMs - here.endMs >= TIMING_GAP_MS) return here.endMs
        return null
    }

    /**
     * Every jump back from the furthest word reached, however short, as its
     * held word's start and the jump's: where the audio is searched for the
     * silence before it.
     */
    fun jumpsBack(segments: List<Segment>): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        var runningMax = -1
        for (i in 0 until segments.lastIndex) {
            runningMax = maxOf(runningMax, segments[i].position)
            if (segments[i].position == runningMax && segments[i + 1].position < runningMax) {
                out += segments[i].startMs to segments[i + 1].startMs
            }
        }
        return out
    }

    /** How many jumps in [segments] qualify for a rewind, silence known or not (for diagnostics). */
    fun farJumps(segments: List<Segment>, settings: Settings = Settings()): Int {
        var count = 0
        var runningMax = -1
        for (i in 0 until segments.lastIndex) {
            runningMax = maxOf(runningMax, segments[i].position)
            if (segments[i].position == runningMax &&
                segments[i].position - segments[i + 1].position >= settings.minDistance) count++
        }
        return count
    }

    /** The plan whose rewind or repeat owns occurrence [occurrence], if any. */
    fun planAt(plans: List<Plan>, occurrence: Int?): Plan? =
        occurrence?.let { k -> plans.firstOrNull { k in it.preIndex..it.endIndex } }

    /**
     * How much of word [position], from its start, shows full ink when the
     * voice is at occurrence [occurrence] and the ink clock reads [inkMs]: the
     * rest lies under the rewind's paper. [UNTOUCHED] when the rewind leaves
     * it alone. While re-said, a word inks back across its own voiced span,
     * eased, beneath the orange wash; the target from when the edge lands.
     */
    fun shade(
        plans: List<Plan>,
        segments: List<Segment>,
        occurrence: Int?,
        inkMs: Long,
        position: Int,
    ): Float {
        val plan = planAt(plans, occurrence) ?: return UNTOUCHED
        if (position < plan.to || position > plan.from) return UNTOUCHED
        if (inRun(plan, occurrence, inkMs)) {
            val g = ease(runTime(plan, inkMs), plan.easeIn)
            val k = plan.from - position
            val lo = if (k == 0) 0f else plan.bounds[k - 1]
            val hi = plan.bounds[k]
            val covered = if (hi <= lo) (if (g >= hi) 1f else 0f) else ((g - lo) / (hi - lo)).coerceIn(0f, 1f)
            return 1f - covered
        }
        // The repeat is under way: the first occurrence at or past this word
        // inks it back as it is said; words still ahead of the voice wait faded.
        for (j in plan.jumpIndex..occurrence!!) {
            val seg = segments[j]
            if (seg.position < position) continue
            val holdEnd = segments.getOrNull(j + 1)?.startMs ?: seg.endMs
            val voicedEnd = seg.endMs.coerceIn(seg.startMs + 1L, maxOf(holdEnd, seg.startMs + 1L))
            // The target inks back from where the edge landed on it.
            val from = seg.startMs.coerceAtLeast(plan.landMs).coerceAtMost(voicedEnd - 1L)
            val u = ((inkMs - from).toFloat() / (voicedEnd - from)).coerceIn(0f, 1f)
            return smootherstep(u)
        }
        return 0f
    }

    /**
     * How deep the rewind's paper lies this frame, as a share of its full
     * depth: it deepens in over the run's opening, then holds through the repeat.
     */
    fun strength(plans: List<Plan>, occurrence: Int?, inkMs: Long): Float {
        val plan = planAt(plans, occurrence) ?: return 0f
        if (!inRun(plan, occurrence, inkMs)) return 1f
        return smootherstep(runTime(plan, inkMs) / RAMP_SHARE)
    }

    /** The edge is still travelling: the silence, then the target's opening until it lands. */
    private fun inRun(plan: Plan, occurrence: Int?, inkMs: Long): Boolean =
        occurrence == plan.preIndex || (occurrence == plan.jumpIndex && inkMs < plan.landMs)

    private fun runTime(plan: Plan, inkMs: Long): Float =
        ((inkMs - plan.startMs).toFloat() / (plan.landMs - plan.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)

    private fun smootherstep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * t * (t * (t * 6f - 15f) + 10f)
    }

    /**
     * The run's progress at linear time [t]: speed gathers from rest over the
     * first [easeIn] of the run, holds steady, and settles to rest over the
     * last [EASE_OUT]. Speed changes along a smoothstep, so it starts and stops
     * changing gently too: the edge creeps off its first letters.
     */
    internal fun ease(t: Float, easeIn: Float = Settings().easeIn): Float {
        val x = t.coerceIn(0f, 1f)
        val a = easeIn.coerceIn(0f, 1f - EASE_OUT)
        val b = EASE_OUT
        val v = 1f / (1f - (a + b) / 2f)
        // Distance covered over a smoothstep speed ramp of length 1: u³ − u⁴/2.
        fun ramp(u: Float) = u * u * u - u * u * u * u / 2f
        return when {
            x < a -> v * a * ramp(x / a)
            x > 1f - b -> 1f - v * b * ramp((1f - x) / b)
            else -> v * (a / 2f + (x - a))
        }
    }
}

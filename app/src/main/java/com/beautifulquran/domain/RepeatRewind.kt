package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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
 * The rewind undoes the coat: behind its edge a word is back to its unread
 * look. The repeat then lays a fresh coat, the orange wash, over the unread
 * word as it is re-said, and that coat fades into ordinary read ink. So once
 * the repeat is under way a rewound word is simply unread ([shade] 0) until
 * its orange coat arrives; the renderer reveals it under that coat's own
 * edge (the coat and the reveal read one value in one draw, so they cannot
 * drift apart a frame the way two clocks did).
 *
 * The run is a breath in: the reciter's own silence before he speaks again.
 * When the voice stops, never on a word still being said, the eye is left a
 * moment on the last word ([Settings.restMs]); then the edge swells and eases
 * as lungs fill ([ease]), taking the rest of the silence. A
 * short breath is quick, a long one deep and slow. It ends where the voice comes back, read
 * from the audio, not the timed jump (which can fall early inside the silence,
 * or a little after the voice has resumed), and turns there with no rest: the
 * first word goes straight out in orange, pushed by the breath just taken
 * ([exhale]). Each word takes a share of the run in proportion to its length
 * (its [weight]). A verse whose silence is not known yet has no rewind.
 *
 * Pure: a [Plan] per backtrack is worked out once per verse from its timings
 * and the audible pauses read from its audio; [shade] reads one word at one
 * frame as how much of it, from its start, still shows its old coat.
 */
object RepeatRewind {

    data class Settings(
        /** Only a jump back at least this many words gets a rewind. */
        val minDistance: Int = 1,
        /**
         * How long after the voice returns the edge reaches the target's first
         * letter, at most half the target's voiced span, so the target always
         * has time to take its fresh coat as it is said. 0: as the voice returns.
         */
        val landAfterMs: Long = 0L,
        /**
         * How far the ink clock runs ahead of the heard voice. Words light early
         * by it on purpose; the silence is something the reader hears, so the
         * run is laid on the heard voice, the same on every output and reciter.
         */
        val leadMs: Long = 0L,
        /**
         * The eye follows the ink to the end of the last word; it rests there
         * this long before the breath, at most a fifth of the silence. The
         * breath's own slow first letters make it about 100 ms to the eye.
         */
        val restMs: Long = 60L,
        /** Where in the run (0..1) the breath draws hardest; it gathers up to there and eases off after. */
        val easeIn: Float = 0.5f,
    )

    /**
     * One backtrack's rewind, on the ink clock: [startMs] and [landMs] already
     * carry [Settings.leadMs], so they fall where the voice is heard to stop
     * and where the fresh coat begins.
     */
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
        /** When the voice stops: [from]'s own wash is finished by here. */
        val stopMs: Long,
        /** When the edge leaves the end of [from], after the rest there. */
        val startMs: Long,
        /** When the timings say the voice returns at [to]. */
        val jumpMs: Long,
        /**
         * When the edge reaches [to]'s first letter: [voiceBackMs], where the
         * fresh coat begins, so the breath turns without a rest (later only by
         * [Settings.landAfterMs]).
         */
        val landMs: Long,
        /** Where the silence is heard to end: the target's fresh coat waits for the voice. */
        val voiceBackMs: Long,
        /** [Settings.easeIn] for this run. */
        val easeIn: Float,
        /**
         * Where along the whole run (0..1) the edge finishes each word, in the
         * order it crosses them: [from], [from] − 1, …, [to]. The last is 1.
         */
        val bounds: FloatArray,
        /**
         * Per occurrence from [jumpIndex] to [endIndex]: the furthest word that
         * already took its fresh coat before the voice jumped back again inside
         * the chain (0: none). Those words are read ink once more.
         */
        val recoated: IntArray = IntArray(0),
        /** [to] still wears orange from the repeat this jump interrupts or follows. */
        val targetInOrange: Boolean = false,
        /** Letters the breath crosses, and those of [to] alone: how hard it draws ([exhale]). */
        val letters: Float = 0f,
        val targetLetters: Float = 0f,
    ) {
        override fun equals(other: Any?): Boolean = other is Plan && other.from == from && other.to == to &&
            other.preIndex == preIndex && other.jumpIndex == jumpIndex && other.endIndex == endIndex &&
            other.stopMs == stopMs && other.startMs == startMs && other.jumpMs == jumpMs && other.landMs == landMs && other.voiceBackMs == voiceBackMs &&
            other.easeIn == easeIn && other.letters == letters && other.targetLetters == targetLetters && other.bounds.contentEquals(bounds) &&
            other.recoated.contentEquals(recoated) && other.targetInOrange == targetInOrange

        override fun hashCode(): Int = (from * 31 + to) * 31 + startMs.hashCode()
    }

    /** [shade]: the rewind does not touch the word. */
    const val UNTOUCHED = 1f

    /** A detected pause counts as the silence before a jump when it ends this close to it. */
    private const val PAUSE_REACH_MS = 350L

    /**
     * A detected pause starting this soon after the timed jump is still the
     * silence before it: the timing boundary fell on the held word's tail.
     */
    private const val PAUSE_AFTER_MS = 300L

    /** A gap this long between the timed words is a silence even with no audio analysis. */
    private const val TIMING_GAP_MS = 120L


    /** The rest before the breath is at most one part in this many of the silence. */
    private const val REST_SHARE = 5

    /** The edge lands no later than this share of the target's voiced span. */
    private const val LAND_SHARE = 0.5f

    /**
     * An audible breath between the voice stopping and the jump splits the
     * silence in two; quiet this close before the pause nearest the jump is the
     * same silence, and the rewind starts where the voice stopped.
     */
    private const val BREATH_BRIDGE_MS = 350L

    /** The held word's own wash gets at least this long before the edge sets off over it. */
    private const val HELD_WASH_MS = 200L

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
        // First word of the repeat [here] is in, or none (as HighlightEngine holds its orange).
        var chainFrom = Int.MAX_VALUE
        for (i in 0 until segments.lastIndex) {
            val here = segments[i]
            if (here.position > runningMax) chainFrom = Int.MAX_VALUE
            else if (i > 0 && here.position <= segments[i - 1].position) chainFrom = minOf(chainFrom, here.position)
            runningMax = maxOf(runningMax, here.position)
            val next = segments[i + 1]
            // Only a jump back from the furthest word reached: a rewind from
            // inside an earlier repeat would fade words behind still-lit ones.
            if (here.position != runningMax) continue
            if (here.position - next.position < settings.minDistance) continue
            val jumpMs = next.startMs
            if (jumpMs <= here.startMs) continue
            // Wait for the silence: no rewind over a word still being said.
            val silence = silence(here, next, jumpMs, quiet) ?: continue
            var endIndex = i + 1
            for (j in i + 1..segments.lastIndex) {
                val p = segments[j].position
                if (p > here.position) break
                endIndex = j
                if (p == here.position) break
            }
            val nextHoldEnd = segments.getOrNull(i + 2)?.startMs ?: next.endMs
            // Up to the silence's end: where the voice really comes back.
            val voiceBack = silence.last
            val targetVoiced = (minOf(next.endMs, nextHoldEnd) - voiceBack).coerceAtLeast(0L)
            // From here on the ink clock: the same moments, heard [leadMs] later on it.
            val half = (voiceBack - silence.first).coerceAtLeast(0L) / 2
            val lead = settings.leadMs.coerceAtLeast(0L)
            val stop = silence.first + minOf(lead, half)
            val start = stop + minOf(settings.restMs.coerceAtLeast(0L), (voiceBack - stop) / REST_SHARE)
            // The first word waits to be heard, giving up the lead: spent on the
            // breath, it was a quarter of a short silence.
            val back = voiceBack + minOf(lead, targetVoiced / 4)
            val land = back + minOf(settings.landAfterMs.coerceAtLeast(0L), (targetVoiced * LAND_SHARE).toLong())
            plans += Plan(
                from = here.position,
                to = next.position,
                preIndex = i,
                jumpIndex = i + 1,
                endIndex = endIndex,
                stopMs = stop,
                startMs = start,
                jumpMs = jumpMs,
                landMs = land,
                voiceBackMs = back,
                easeIn = settings.easeIn.coerceIn(0.05f, 0.95f),
                bounds = bounds(here.position, next.position, weight),
                recoated = recoated(segments, i + 1, endIndex),
                targetInOrange = next.position >= chainFrom,
                letters = (next.position..here.position).sumOf { letters(it, weight).toDouble() }.toFloat(),
                targetLetters = letters(next.position, weight),
            )
        }
        return plans
    }

    /** See [Plan.recoated]. */
    private fun recoated(segments: List<Segment>, jumpIndex: Int, endIndex: Int): IntArray {
        var furthest = 0
        var done = 0
        return IntArray(endIndex - jumpIndex + 1) { k ->
            val position = segments[jumpIndex + k].position
            if (k > 0 && position <= segments[jumpIndex + k - 1].position) done = furthest
            furthest = maxOf(furthest, position)
            done
        }
    }

    private fun letters(position: Int, weight: (Int) -> Float): Float = weight(position).coerceAtLeast(0.5f)

    private fun bounds(from: Int, to: Int, weight: (Int) -> Float): FloatArray {
        val w = FloatArray(from - to + 1) { k -> letters(from - k, weight) }
        val total = w.sum()
        var run = 0f
        return FloatArray(w.size) { k ->
            run += w[k]
            if (k == w.lastIndex) 1f else run / total
        }
    }

    /**
     * The silence before a jump at [jumpMs] from [here] to [next]: from where
     * the voice stops, inside [here]'s hold, to where it comes back. An
     * audible pause around the jump, else a gap in the timings; null when
     * neither is known (timings are contiguous, the audio not yet read). The
     * voice's return stays inside [next]'s timed span, so the run never
     * outlasts the occurrence it lands on.
     */
    private fun silence(here: Segment, next: Segment, jumpMs: Long, quiet: List<LongRange>): LongRange? {
        val pause = quiet
            .filter { it.first < jumpMs + PAUSE_AFTER_MS && it.last > here.startMs && it.last >= jumpMs - PAUSE_REACH_MS }
            .minByOrNull { if (jumpMs in it) 0L else minOf(abs(it.first - jumpMs), abs(it.last - jumpMs)) }
        if (pause != null) {
            var start = pause.first
            while (true) {
                val before = quiet.filter { it.last < start && start - it.last <= BREATH_BRIDGE_MS && it.first > here.startMs }
                    .maxByOrNull { it.last } ?: break
                start = before.first
            }
            start = start.coerceIn(here.startMs, jumpMs + PAUSE_AFTER_MS)
            // A held word cut short keeps time for a soft wash of its own first,
            // though never more than half the silence.
            start = maxOf(start, minOf(here.startMs + HELD_WASH_MS, (start + pause.last) / 2))
            val back = pause.last.coerceIn(start + 1, maxOf(start + 1, next.endMs - 1))
            return start..back
        }
        if (jumpMs - here.endMs >= TIMING_GAP_MS) return here.endMs..jumpMs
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

    /**
     * The plan whose rewind or repeat owns occurrence [occurrence] at [inkMs],
     * if any. A phrase said three times ends one plan on the very occurrence
     * that holds the next rewind: the later plan takes it as its edge sets off.
     */
    fun planAt(plans: List<Plan>, occurrence: Int?, inkMs: Long): Plan? {
        val k = occurrence ?: return null
        return plans.lastOrNull { k in it.preIndex..it.endIndex && (k > it.preIndex || inkMs >= it.startMs) }
            ?: plans.firstOrNull { k in it.preIndex..it.endIndex }
    }

    /** Whether the edge is still travelling: until it lands, it lies over everything the words show. */
    fun running(plans: List<Plan>, occurrence: Int?, inkMs: Long): Boolean =
        planAt(plans, occurrence, inkMs)?.let { inRun(it, occurrence, inkMs) } ?: false

    /**
     * How much of word [position], from its start, still shows its old coat
     * when the voice is at occurrence [occurrence] and the ink clock reads
     * [inkMs]: the rest is back to unread. [UNTOUCHED] when the rewind leaves
     * it alone, or the word took its fresh coat before a further jump back
     * ([Plan.recoated]); 0 once the repeat is under way, until its orange coat comes.
     */
    fun shade(
        plans: List<Plan>,
        occurrence: Int?,
        inkMs: Long,
        position: Int,
    ): Float {
        val plan = planAt(plans, occurrence, inkMs) ?: return UNTOUCHED
        if (position < plan.to || position > plan.from) return UNTOUCHED
        if (inRun(plan, occurrence, inkMs)) {
            val g = ease(runTime(plan, inkMs), plan.easeIn)
            val k = plan.from - position
            val lo = if (k == 0) 0f else plan.bounds[k - 1]
            val hi = plan.bounds[k]
            val covered = if (hi <= lo) (if (g >= hi) 1f else 0f) else ((g - lo) / (hi - lo)).coerceIn(0f, 1f)
            return 1f - covered
        }
        if (occurrence != null && position <= plan.recoated.getOrElse(occurrence - plan.jumpIndex) { 0 }) return UNTOUCHED
        // The repeat is under way: the old coat is gone; the orange lays the new one.
        return 0f
    }

    /** The edge is still travelling: the silence, then the target's opening until it lands. */
    private fun inRun(plan: Plan, occurrence: Int?, inkMs: Long): Boolean =
        occurrence == plan.preIndex || (occurrence == plan.jumpIndex && inkMs < plan.landMs)

    private fun runTime(plan: Plan, inkMs: Long): Float =
        ((inkMs - plan.startMs).toFloat() / (plan.landMs - plan.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)

    /**
     * The run's progress at linear time [t], as lungs fill: the flow swells from
     * rest to its strongest at [easeIn], then slackens, but is still moving at
     * the turn ([TURN]): eased all the way to rest there, the edge stood still
     * for its last sixth and read as a breath held. It never draws at more than
     * 1.6× the run's average (peaks near 1.9× read as fast on device).
     */
    internal fun ease(t: Float, easeIn: Float = Settings().easeIn): Float {
        val x = t.coerceIn(0f, 1f)
        val p = easeIn.coerceIn(0.05f, 0.95f)
        val quarter = (PI / 2).toFloat()
        val fall = quarter * TURN
        // Distances at a peak flow of 1: a whole quarter wave up, part of one down.
        val up = p / quarter
        val down = (1f - p) / fall
        val covered = if (x < p) up * (1f - cos(quarter * x / p)) else up + down * sin(fall * (x - p) / (1f - p))
        return (covered / (up + down * sin(fall))).coerceIn(0f, 1f)
    }

    /** How far down its quarter wave the flow has fallen when the breath turns: 0.7 leaves 45% of its peak. */
    private const val TURN = 0.7f

    /** The strongest push: the word sets off at up to twice its own pace. */
    private const val EXHALE_MAX = 1f

    /**
     * How hard [plan]'s breath pushes its first word out, 0..[EXHALE_MAX], as
     * [HighlightWashWindow.push]: the breath's speed in letters against the
     * word's own over [wordMs]. A quick breath over many letters goes out
     * strong; a breath no faster than the word is said adds nothing.
     */
    fun exhale(plan: Plan, wordMs: Long): Float {
        val run = plan.landMs - plan.startMs
        if (run <= 0L || wordMs <= 0L || plan.letters <= 0f || plan.targetLetters <= 0f) return 0f
        val breath = plan.letters / run
        val word = plan.targetLetters / wordMs
        return (EXHALE_MAX * (1f - word / breath)).coerceIn(0f, EXHALE_MAX)
    }
}

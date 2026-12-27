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
 * It sets off as the voice falls, never on a word still being said; its first
 * letters go so gently that the eye still ends the last word. It swells and eases
 * as lungs fill ([ease]), taking the rest of the silence: a short breath is
 * quick, a long one deep and slow. It ends where the voice comes back, read
 * from the audio, not the timed jump (which can fall early inside the silence,
 * or a little after the voice has resumed), still moving as it turns. The word
 * itself then washes in at the reciter's own pace, like any other. Each word
 * takes a share of the run in proportion to its length (its [weight]). A verse
 * whose silence is not known yet has no rewind.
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
         * The edge is home this long before the voice is heard again, at most a
         * sixth of the run: in step with the voice it read as a hair late.
         */
        val landEarlyMs: Long = 50L,
        /** Where in the run (0..1) the breath draws hardest; it gathers up to there and eases off after. */
        val easeIn: Float = 0.35f,
    )

    /**
     * One backtrack's rewind, on the ink clock: [startMs] and [landMs] already
     * carry [Settings.leadMs], so they fall where the voice is heard to stop
     * and just before it is heard again.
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
        /** When the voice falls: [from]'s own wash is finished and the edge leaves its end. */
        val startMs: Long,
        /** When the timings say the voice returns at [to]. */
        val jumpMs: Long,
        /**
         * When the edge reaches [to]'s first letter: [Settings.landEarlyMs]
         * before the voice is heard. [to]'s fresh coat starts to show from here.
         */
        val landMs: Long,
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
    ) {
        override fun equals(other: Any?): Boolean = other is Plan && other.from == from && other.to == to &&
            other.preIndex == preIndex && other.jumpIndex == jumpIndex && other.endIndex == endIndex &&
            other.startMs == startMs && other.jumpMs == jumpMs && other.landMs == landMs &&
            other.easeIn == easeIn && other.bounds.contentEquals(bounds) &&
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

    /** A pause ending this close before the jump is at the mark, wherever it began. */
    private const val MARK_SLACK_MS = 120L

    /** A gap this long between the timed words is a silence even with no audio analysis. */
    private const val TIMING_GAP_MS = 120L

    /** [breathOffMark]: how long the quiet must be, and how far from the jump it may lie. */
    const val OFF_MARK_BREATH_MS = 300L
    private const val OFF_MARK_AFTER_MS = 1_000L
    private const val OFF_MARK_BEFORE_MS = 1_500L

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
            val start = silence.first + minOf(lead, half)
            // The breath runs on to where the voice is heard: the lead spent, it lost a
            // quarter of a short silence.
            val heard = voiceBack + minOf(lead, targetVoiced / 4) +
                minOf(settings.landAfterMs.coerceAtLeast(0L), (targetVoiced * LAND_SHARE).toLong())
            val land = heard - minOf(settings.landEarlyMs.coerceAtLeast(0L), (heard - start).coerceAtLeast(0L) / 6)
            plans += Plan(
                from = here.position,
                to = next.position,
                preIndex = i,
                jumpIndex = i + 1,
                endIndex = endIndex,
                startMs = start,
                jumpMs = jumpMs,
                landMs = land,
                easeIn = settings.easeIn.coerceIn(0.05f, 0.95f),
                bounds = bounds(here.position, next.position, weight),
                recoated = recoated(segments, i + 1, endIndex),
                targetInOrange = next.position >= chainFrom,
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
     * The silence before a jump at [jumpMs] from [here] to [next]: from where
     * the voice stops, inside [here]'s hold, to where it comes back. An
     * audible pause around the jump, else a gap in the timings; null when
     * neither is known (timings are contiguous, the audio not yet read). The
     * voice's return stays inside [next]'s timed span, so the run never
     * outlasts the occurrence it lands on.
     */
    private fun silence(here: Segment, next: Segment, jumpMs: Long, quiet: List<LongRange>): LongRange? {
        val pause = quiet
            .filter { it.last > here.startMs && atMark(here.startMs, jumpMs, next.endMs, it) }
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
        breathOffMark(here.startMs, jumpMs, next.endMs, quiet)?.let { breath ->
            val start = maxOf(breath.first, minOf(here.startMs + HELD_WASH_MS, (breath.first + breath.last) / 2))
            return start..breath.last
        }
        if (jumpMs - here.endMs >= TIMING_GAP_MS) return here.endMs..jumpMs
        return null
    }

    /**
     * Whether [pause] is the silence before a jump timed at [jumpMs], and not
     * the one before a short held word or after a short word said again:
     * beginning past the mark, it is nearer the mark than the end of the word
     * re-said (Hudhaify 3:114 stops after a 140 ms word: the run was 1 ms, at
     * the word's end); ending clearly before it, more of the held word lies
     * before the pause than after.
     */
    fun atMark(heldStartMs: Long, jumpMs: Long, targetEndMs: Long, pause: LongRange): Boolean = when {
        pause.first >= jumpMs + PAUSE_AFTER_MS || pause.last < jumpMs - PAUSE_REACH_MS -> false
        pause.first > jumpMs -> pause.first - jumpMs < targetEndMs - pause.first
        jumpMs - pause.last > MARK_SLACK_MS -> jumpMs - pause.last < pause.first - heldStartMs
        else -> true
    }

    /**
     * The breath before a jump whose timed mark sits well off it: the longest
     * of [quiet] in the held word or the target that is nearer the jump than
     * the word it cuts. Inside the target, less of its span lies before the
     * breath than after (that much is still the held word trailing off); inside
     * the held word, less lies after it than before (that much is already the
     * repeat). A pause after a target already said, or in the middle of a long
     * held word, is neither. Only a real breath ([OFF_MARK_BREATH_MS]) counts
     * this far out: across 620 sampled jumps back over 15 reciters it finds 5
     * of the 33 that had no silence at the mark; most of the rest have none.
     */
    fun breathOffMark(heldStartMs: Long, jumpMs: Long, targetEndMs: Long, quiet: List<LongRange>): LongRange? =
        quiet.filter {
            it.last - it.first >= OFF_MARK_BREATH_MS && it.first > heldStartMs && it.last < targetEndMs &&
                if (it.first >= jumpMs) {
                    val before = it.first - jumpMs
                    before <= OFF_MARK_AFTER_MS && before < targetEndMs - it.last
                } else {
                    val after = jumpMs - it.last
                    after in 0..OFF_MARK_BEFORE_MS && after < it.first - heldStartMs
                }
        }.maxByOrNull { it.last - it.first }

    /** One jump back: the held word it leaves, where it is timed, and the end of the word it returns to. */
    data class Jump(val heldStartMs: Long, val jumpMs: Long, val targetEndMs: Long)

    /**
     * Every jump back from the furthest word reached, however short: where the audio is searched for the
     * silence before it.
     */
    fun jumpsBack(segments: List<Segment>): List<Jump> {
        val out = ArrayList<Jump>()
        var runningMax = -1
        for (i in 0 until segments.lastIndex) {
            runningMax = maxOf(runningMax, segments[i].position)
            if (segments[i].position == runningMax && segments[i + 1].position < runningMax) {
                out += Jump(segments[i].startMs, segments[i + 1].startMs, segments[i + 1].endMs)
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

    /**
     * How far the edge has come over the whole run (0..1), for text that is not
     * in Arabic word order and so lays its own path; 1 once it is home.
     */
    fun travel(plans: List<Plan>, occurrence: Int?, inkMs: Long): Float {
        val plan = planAt(plans, occurrence, inkMs) ?: return 0f
        return if (inRun(plan, occurrence, inkMs)) ease(runTime(plan, inkMs), plan.easeIn) else 1f
    }

    /**
     * [segments] with every word a rewind sets off from ending as the voice
     * falls, so ink timed by them has finished that word by then.
     */
    fun heldToBreath(segments: List<Segment>, plans: List<Plan>): List<Segment> {
        if (plans.isEmpty()) return segments
        val ends = plans.associate { it.preIndex to it.startMs }
        return segments.mapIndexed { i, s ->
            val end = ends[i]?.coerceAtLeast(s.startMs + 1) ?: return@mapIndexed s
            if (end < s.endMs) s.copy(endMs = end) else s
        }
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
}

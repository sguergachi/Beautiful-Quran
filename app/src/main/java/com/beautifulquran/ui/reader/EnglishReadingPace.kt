package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.EnglishAlignment
import com.beautifulquran.domain.EnglishPhrase
import com.beautifulquran.domain.EnglishWordSpan

/** A compatible literal match's printed end and requested first-pass finish. */
internal data class EnglishWordFinish(
    val word: EnglishWordSpan,
    val desiredMs: Long,
    val deadlineMs: Long,
    val sourceEndMs: Long,
    val voicedEndMs: Long,
    val leadReason: String,
)

/**
 * A monotone cubic joins word finishes without easing to rest at each word.
 * Its input is cumulative audible time, so quiet still freezes the same edge.
 */
internal class EnglishReadingPace(
    private val time: DoubleArray,
    private val ink: DoubleArray,
    val finishes: List<EnglishWordFinish>,
    /** Pause checkpoints that were kept: (pause start, printed end of the word paused on). */
    val checkpoints: List<Pair<Long, Float>>,
    val rejected: Map<String, Int>,
    /** Reordered and terminal ranges in ink distance, each read at one steady rate (its slope). */
    private val protected: List<Triple<Double, Double, Double>>,
) {
    val deferredMatches: Int get() = rejected.values.sum()
    private val slope = DoubleArray(time.size).also { out ->
        val secants = DoubleArray(time.lastIndex) { (ink[it + 1] - ink[it]) / (time[it + 1] - time[it]) }
        out[0] = secants.first()
        out[out.lastIndex] = secants.last()
        for (at in 1 until out.lastIndex) {
            val before = secants[at - 1]
            val after = secants[at]
            val left = time[at] - time[at - 1]
            val right = time[at + 1] - time[at]
            val a = 2 * right + left
            val b = right + 2 * left
            out[at] = if (before <= 0 || after <= 0) 0.0 else (a + b) / (a / before + b / after)
        }
        for (at in out.indices) {
            protected.firstOrNull { ink[at] in it.first..it.second }?.let { out[at] = it.third }
        }
    }

    /** Exact derivative extrema relative to the prior unit-rate reading clock. */
    val velocityBounds: Pair<Double, Double> = velocityBounds(0.0, 1.0)

    /** The same extrema over only the intervals lying within ink [from]..[to]. */
    fun velocityBounds(from: Double, to: Double): Pair<Double, Double> {
        var minimum = Double.POSITIVE_INFINITY
        var maximum = 0.0
        for (at in 0 until time.lastIndex) {
            if (ink[at] < from || ink[at + 1] > to) continue
            val secant = (ink[at + 1] - ink[at]) / (time[at + 1] - time[at])
            val a = 3 * (slope[at] + slope[at + 1] - 2 * secant)
            val b = 2 * (3 * secant - 2 * slope[at] - slope[at + 1])
            val vertex = if (a != 0.0) (-b / (2 * a)).coerceIn(0.0, 1.0) else 0.0
            val extremum = (a * vertex + b) * vertex + slope[at]
            minimum = minOf(minimum, minOf(slope[at], slope[at + 1], extremum))
            maximum = maxOf(maximum, maxOf(slope[at], slope[at + 1], extremum))
        }
        return minimum to maximum
    }

    fun hasPositiveVelocity(): Boolean = velocityBounds.first > 0 && velocityBounds.second.isFinite()

    fun through(audible: Float): Float {
        val value = audible.coerceIn(0f, 1f).toDouble()
        var low = 0
        var high = time.lastIndex
        while (low + 1 < high) {
            val mid = (low + high) ushr 1
            if (time[mid] <= value) low = mid else high = mid
        }
        val width = time[high] - time[low]
        val p = (value - time[low]) / width
        val p2 = p * p
        val p3 = p2 * p
        return ((2 * p3 - 3 * p2 + 1) * ink[low] + (p3 - 2 * p2 + p) * width * slope[low] +
            (-2 * p3 + 3 * p2) * ink[high] + (p3 - p2) * width * slope[high]).toFloat().coerceIn(0f, 1f)
    }

    /** Cached exposure/follow inversion; playback never runs a second live clock. */
    fun audible(printed: Float): Float {
        val target = printed.coerceIn(0f, 1f)
        ink.indices.firstOrNull { ink[it].toFloat() == target }?.let { return time[it].toFloat() }
        var low = 0f
        var high = 1f
        repeat(32) {
            val mid = (low + high) / 2
            if (through(mid) < target) low = mid else high = mid
        }
        return (low + high) / 2
    }
}

/**
 * Pace bounds for a pause checkpoint, relative to the steady reading clock.
 * Wider than a word finish's fourfold: meeting the word the reciter stops on is
 * worth a brisker catch-up, but never a flick or a crawl.
 */
internal const val ENGLISH_CHECKPOINT_MIN_RATE = .2
internal const val ENGLISH_CHECKPOINT_MAX_RATE = 5.0

/** A media gap of this long or more after a segment onset means the pause is after that word. */
private const val CHECKPOINT_ONSET_MS = 100L

/**
 * Where the English must stand at each pause in [heard] speech of
 * [ENGLISH_PAUSE_MS] or more: the printed end of the phrases owned by the
 * Arabic word the reciter paused on (and every word before it). A pause at a
 * marked stop (one of [stopWords], its next word's timed start within the
 * detector's window of the pause) was paused on that marked word: timings
 * often start the next word a breath before the silence (Alafasy 4:143 times
 * وَمَن 131 ms before his waqf on هَـٰٓؤُلَآءِۚ, so the English ran on into
 * "And whoever"). Otherwise the word is the last [segments] onset at least
 * [CHECKPOINT_ONSET_MS] before the pause, so a pause inside a contiguous timing
 * row (Hani) still finds the word it ends.
 * None where that boundary falls inside a reordered phrase, or before any
 * English, or at the verse's end (which is fixed anyway), or where an earlier
 * row still sounds past the pause (the paused-on word is ambiguous).
 */
internal fun englishPauseCheckpoints(
    phrases: List<EnglishPhrase>,
    segments: List<Segment>,
    heard: List<LongRange>,
    stopWords: Set<Int> = emptySet(),
): List<Pair<Long, Float>> = heard.zipWithNext().mapNotNull { (a, b) ->
    if (b.first - a.last < ENGLISH_PAUSE_MS) return@mapNotNull null
    val word = markedStopNear(segments, stopWords, a.last, b.first) ?: run {
        val paused = segments.lastOrNull { it.startMs <= a.last - CHECKPOINT_ONSET_MS } ?: return@mapNotNull null
        // An earlier word still sounding past the pause (overlapping timing rows):
        // which word was paused on is ambiguous, so no checkpoint.
        if (segments.any { it.startMs < paused.startMs && it.endMs > a.last + CHECKPOINT_ONSET_MS / 5 }) return@mapNotNull null
        paused.position
    }
    val split = phrases.indexOfFirst { it.lastPosition > word }
    if (split <= 0) return@mapNotNull null
    if (phrases.subList(split, phrases.size).any { it.position <= word }) return@mapNotNull null
    a.last to phrases[split - 1].to
}.distinctBy { it.second }

/**
 * The marked stop a pause from [pauseStart] to [pauseEnd] belongs to: a word of
 * [stopWords] whose next word's timed start lies within the window the pause
 * detector searches around a marked stop ([EnglishPauses.MARKED_BEFORE_MS]
 * before to [EnglishPauses.MARKED_AFTER_MS] after). The nearest such boundary wins.
 */
private fun markedStopNear(segments: List<Segment>, stopWords: Set<Int>, pauseStart: Long, pauseEnd: Long): Int? {
    if (stopWords.isEmpty()) return null
    return stopWords.mapNotNull { word ->
        val next = segments.firstOrNull { it.position > word } ?: return@mapNotNull null
        val boundary = next.startMs
        if (pauseStart > boundary + EnglishPauses.MARKED_AFTER_MS || pauseEnd < boundary - EnglishPauses.MARKED_BEFORE_MS) null
        else word to kotlin.math.abs(pauseStart - boundary)
    }.minByOrNull { it.second }?.first
}

/** Reordered phrases and the established terminal residual cannot become literal word deadlines. */
internal fun englishReadingPace(
    alignment: EnglishAlignment,
    segments: List<Segment>,
    clock: EnglishWashWindow,
    extent: EnglishReadingExtent?,
    /** Pause checkpoints, (pause start, printed end of the paused-on word), from [englishPauseCheckpoints]. */
    checkpoints: List<Pair<Long, Float>> = emptyList(),
    /** Audible progress at a media time, through the same tempo the flow reads. */
    progressAt: (Long) -> Float = clock::progress,
): EnglishReadingPace? {
    if (alignment.timingWords.isEmpty() && checkpoints.isEmpty()) return null
    val finishes = ArrayList<EnglishWordFinish>()
    val rejected = linkedMapOf<String, Int>()
    fun reject(reason: String) { rejected[reason] = (rejected[reason] ?: 0) + 1 }
    fun distance(point: Float) = (extent?.ink(point) ?: point).toDouble()
    val grouped = alignment.timingWords.groupBy { it.position }
    val units = grouped.mapValues { it.value.last() }
    val ambiguous = grouped.filterValues { words ->
        val literals = words.map { word ->
            alignment.readingText.orEmpty().let { text ->
                text.substring(kotlin.math.round(word.from * text.length).toInt(), kotlin.math.round(word.to * text.length).toInt())
                    .filter { it.isLetter() }.lowercase()
            }
        }
        literals.distinct().size != literals.size
    }.keys
    val terminal = alignment.presentationSpans.last()
    val residualTail = alignment.spans.last().position != segments.last().position
    // The reviewed reading clock stays exact throughout inversions and the
    // entire carried terminal residual, not just its final punctuation.
    val rendered = Regex("\\S+").findAll(alignment.readingText.orEmpty()).map { it.range }.toList()
    val protected = ArrayList<Pair<Double, Double>>()
    val voiced = ArrayList<LongRange?>()
    alignment.presentationSpans.filter {
        it.lastPosition > it.position || (residualTail && it == terminal)
    }.map { phrase ->
        val unitsHere = rendered.filter {
            (it.last + 1f) / alignment.readingText!!.length > phrase.from + .0000001f &&
                it.first.toFloat() / alignment.readingText.length < phrase.to - .0000001f
        }
        val from = unitsHere.firstOrNull()?.let { it.first.toFloat() / alignment.readingText!!.length } ?: phrase.from
        val to = unitsHere.lastOrNull()?.let { (it.last + 1f) / alignment.readingText!!.length } ?: phrase.to
        // When its words are heard: from the first onset to the last end of the phrase's Arabic words.
        val words = segments.filter { it.position in phrase.position..phrase.lastPosition }
        Triple(distance(from), distance(to),
            if (words.isEmpty()) null else words.minOf { it.startMs }..words.maxOf { it.endMs })
    }.sortedBy { it.first }.forEach { range ->
        val previous = protected.lastOrNull()
        if (previous != null && range.first <= previous.second) {
            protected[protected.lastIndex] = previous.first to maxOf(previous.second, range.second)
            val a = voiced.last()
            val b = range.third
            voiced[voiced.lastIndex] = if (a == null || b == null) null else minOf(a.first, b.first)..maxOf(a.last, b.last)
        } else { protected += range.first to range.second; voiced += range.third }
    }
    val kept = ArrayList<Pair<Long, Float>>()
    // A reordered phrase reads at one steady rate inside (no literal word inside
    // it can rush it). Before any pause it sits on the steady clock's own time.
    // After a checkpoint it is placed over the time its own Arabic words are
    // heard: left on the steady clock, a phrase after a long-held word was
    // reached seconds before the voice (Alafasy 4:143's "Allah leaves astray"
    // during his held هَـٰٓؤُلَآءِ) and blocked the waqf's checkpoint; slid with
    // the checkpoint at the unit rate, it fell behind the catch-up after it.
    /** Protected ranges placed over their words' heard time (each after a kept checkpoint). */
    val placed = HashSet<Int>()
    /** Each protected range's (start time, end time, steady rate). */
    fun protectedKnots(): List<Triple<Double, Double, Double>> = protected.mapIndexed { i, (from, to) ->
        val heard = voiced[i]
        if (heard == null || i !in placed) Triple(from, to, 1.0)
        else {
            val start = progressAt(heard.first).toDouble()
            val end = progressAt(heard.last).toDouble()
            Triple(start, end, (to - from) / (end - start).coerceAtLeast(1e-9))
        }
    }
    fun knots() = (listOf(0.0 to 0.0, 1.0 to 1.0) + kept.map { progressAt(it.first).toDouble() to distance(it.second) } +
        protectedKnots().flatMapIndexed { i, t -> listOf(t.first to protected[i].first, t.second to protected[i].second) } +
        finishes.map { progressAt(it.deadlineMs).toDouble() to distance(it.word.to) })
        .distinctBy { it.second }.sortedBy { it.second }
    fun fitted(): EnglishReadingPace {
        val points = knots()
        // Each range's rate is the secant between the knots that survive at its ends:
        // where one shares an ink value with an earlier knot ((1, 1), a checkpoint),
        // [knots] keeps the earlier one's time, and the rate placed for the dropped
        // time bent the curve into an overshoot or a stall near that end.
        val timeAt = points.associate { it.second to it.first }
        val slopes = protectedKnots().mapIndexed { i, knot ->
            val start = timeAt[protected[i].first]
            val end = timeAt[protected[i].second]
            if (start != null && end != null && end > start) (protected[i].second - protected[i].first) / (end - start)
            else knot.third
        }
        return EnglishReadingPace(points.map { it.first }.toDoubleArray(), points.map { it.second }.toDoubleArray(),
            finishes.toList(), kept.toList(), rejected.toMap(), protected.mapIndexed { i, r -> Triple(r.first, r.second, slopes[i]) })
    }
    // Checkpoints first: where the reciter pauses, the English stands at the end
    // of the word they paused on, so the reading re-syncs at every stop. Word
    // finishes then fill in between them.
    for (checkpoint in checkpoints) {
        val end = distance(checkpoint.second)
        if (protected.any { end > it.first && end < it.second }) { reject("checkpoint_protected"); continue }
        // Already pinned: an end of the verse, another pause on the same word, or a
        // reordered phrase's end (read at one rate through all its words). Its start
        // is no pin: a pause just before the phrase takes that ink (a checkpoint comes
        // first in [knots]), and the phrase is then placed on the voice after it.
        if (end <= 0.0 || end >= 1.0 || kept.any { distance(it.second) == end } ||
            protected.any { it.second == end }) continue
        kept += checkpoint
        // The reordered phrases it now leads (up to any later checkpoint) go over their own heard time.
        val leads = protected.indices.filter { i ->
            protected[i].first >= end && kept.none { val d = distance(it.second); d > end && d <= protected[i].first }
        }
        fun admissible(): String? {
            // Every knot still in order of both time and ink, and a pace that neither flicks nor crawls.
            if (!knots().zipWithNext().all { (p, q) -> q.first > p.first }) return "checkpoint_order"
            val candidate = fitted()
            return if (!candidate.hasPositiveVelocity() || candidate.velocityBounds.first < ENGLISH_CHECKPOINT_MIN_RATE ||
                candidate.velocityBounds.second > ENGLISH_CHECKPOINT_MAX_RATE) "checkpoint_pace" else null
        }
        val unplaced = leads.filter { placed.add(it) }
        if (admissible() == null) continue
        // On the voice the phrases cannot be met within pace: try them on the steady clock.
        placed.removeAll(unplaced.toSet())
        val reason = admissible() ?: continue
        kept.removeAt(kept.lastIndex)
        reject(reason)
    }
    for (word in alignment.timingWords) {
        if (word.position in ambiguous) { reject("literal_ambiguity"); continue }
        if (word != units[word.position]) { reject("same_source_unit"); continue }
        val phrase = alignment.presentationSpans.firstOrNull { word.from < it.to } ?: continue
        if (phrase.position != phrase.lastPosition || phrase.position != word.position) {
            reject("reordered_phrase"); continue
        }
        if ((residualTail && phrase == terminal) || word.to >= 1f) { reject("terminal_policy"); continue }
        val source = segments.firstOrNull { it.position == word.position }
        if (source == null || source.endMs <= source.startMs) { reject("source_window"); continue }
        val voicedEnd = clock.spoken.orEmpty().lastOrNull {
            it.first < source.endMs && it.last > source.startMs
        }?.let { minOf(it.last, source.endMs) }
        if (voicedEnd == null || voicedEnd <= maxOf(source.startMs, clock.startMs)) { reject("voice_gate"); continue }
        // A 100 media-ms saving at 1x is preferred; it never creates a spent
        // onset or a duplicate audible coordinate during quiet/overlap.
        val desired = source.endMs - 100L
        val idealVoiced = desired > maxOf(source.startMs, clock.startMs) && clock.spoken.orEmpty().any {
            desired > it.first && desired <= it.last
        }
        val end = distance(word.to)
        val points = knots()
        if (kept.any { distance(it.second) == end }) continue // the pause already pins it
        val before = points.lastOrNull { it.second < end }
        val after = points.firstOrNull { it.second >= end }
        if (before == null || after == null || after.second == end || protected.any { end in it.first..it.second }) {
            reject("protected_range"); continue
        }
        fun compatible(at: Long) = progressAt(at).toDouble() > before.first &&
            progressAt(at).toDouble() < after.first
        var accepted = false
        var reason = "crossing_target"
        for (deadline in listOfNotNull(desired.takeIf { idealVoiced }, voicedEnd).distinct()) {
            if (!compatible(deadline)) { reason = "crossing_target"; continue }
            val leadReason = when {
                deadline == desired -> "lead_100"
                !idealVoiced && desired <= maxOf(source.startMs, clock.startMs) -> "voice_gate_relaxed"
                !idealVoiced -> "quiet_relaxed"
                reason == "nonpositive_velocity" || reason == "pace_range" -> "velocity_relaxed"
                else -> "ordering_relaxed"
            }
            // Judged only where it bends the curve: the knot moves the slopes at its two
            // neighbours, so the intervals out to theirs. There it must keep within
            // fourfold, or within the pace a kept checkpoint (up to fivefold) already set:
            // judged on the whole curve, one brisk catch-up vetoed every word in the verse.
            val reach = (points.lastOrNull { it.second < before.second }?.second ?: before.second) to
                (points.firstOrNull { it.second > after.second }?.second ?: after.second)
            val (wasSlowest, wasFastest) = fitted().velocityBounds(reach.first, reach.second)
            finishes += EnglishWordFinish(word, desired, deadline, source.endMs, voicedEnd, leadReason)
            val (slowest, fastest) = fitted().velocityBounds(reach.first, reach.second)
            if (slowest > 0 && fastest.isFinite() && slowest >= minOf(.25, wasSlowest) && fastest <= maxOf(4.0, wasFastest)) {
                accepted = true
                break
            }
            finishes.removeAt(finishes.lastIndex)
            // Exact endpoints cannot borrow a millisecond burst or an almost
            // stationary interval from the current reading pace. This broad
            // fourfold bound is admission policy, not a readability score.
            reason = if (slowest > 0 && fastest.isFinite()) "pace_range" else "nonpositive_velocity"
        }
        if (!accepted) reject(reason)
    }
    return fitted()
}

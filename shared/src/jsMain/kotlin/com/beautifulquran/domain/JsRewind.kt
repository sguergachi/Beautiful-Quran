@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment

private fun silences(spans: List<AudibleSilence>): Array<dynamic> = spans.map {
    val o = newObject()
    o.startMs = it.startMs.toDouble()
    o.endMs = it.endMs.toDouble()
    o.unsafeCast<Any>()
}.toTypedArray().unsafeCast<Array<dynamic>>()

/** [VerseLoudness]: where a verse's own audio falls quiet. */
@JsExport
class JsVerseLoudness internal constructor(private val loudness: VerseLoudness) {
    /** Every pause, given when each word after a marked stop is timed. */
    fun pauses(stopBoundaries: DoubleArray): Array<dynamic> =
        silences(loudness.pausesWith(stopBoundaries.map(Double::toLong)))

    /** The quiet, shallow or deep, before each place the reciter goes back to repeat. */
    fun quietBeforeJumps(timings: JsPreparedTimings): Array<dynamic> =
        silences(RepeatRewind.jumpsBack(timings.timings.segments).flatMap(loudness::quietBeforeJump).distinct().sortedBy { it.startMs })
}

/** [levels] are decibels per hop, any reference; hop 0 is heard at [originMs]. */
@JsExport
fun verseLoudness(levels: FloatArray, hopMs: Double, originMs: Double): JsVerseLoudness =
    JsVerseLoudness(VerseLoudness.of(levels, hopMs, originMs))

/** One frame of a verse's rewind ([RewindCovers]). */
@JsExport
class JsRewindCovers internal constructor(internal val covers: RewindCovers) {
    val from: Int get() = covers.from
    val to: Int get() = covers.to
    val running: Boolean get() = covers.running
    val orangeTarget: Int get() = covers.orangeTarget
    val travel: Double get() = covers.travel.toDouble()
    fun at(position: Int): Double = covers.at(position).toDouble()
}

/** A verse's rewinds ([RepeatRewind.plan]), for its timings and the quiet heard in it. */
@JsExport
class JsRewind internal constructor(
    private val timings: JsPreparedTimings,
    private val plans: List<RepeatRewind.Plan>,
) {
    val count: Int get() = plans.size

    /** `[startMs, landMs, from, to]` of each, for tests and the ink's breadcrumbs. */
    fun windows(): Array<DoubleArray> = Array(plans.size) { i ->
        plans[i].let { doubleArrayOf(it.startMs.toDouble(), it.landMs.toDouble(), it.from.toDouble(), it.to.toDouble()) }
    }

    /** The verse's timings with each word a rewind sets off from ending as the voice falls. */
    internal fun heldSegments(): List<Segment> = RepeatRewind.heldToBreath(timings.timings.segments, plans)

    fun coversAt(occurrence: Int?, inkMs: Double, drawnStartMs: Double?): JsRewindCovers? =
        RewindCovers.of(plans, occurrence, inkMs.toLong(), drawnStartMs?.toLong())?.let(::JsRewindCovers)

    fun heldWashMs(position: Int, startMs: Double): Double? =
        RewindCovers.heldWashMs(timings.timings.segments, plans, position, startMs.toLong())?.toDouble()

    fun openingHoldMs(position: Int, startMs: Double): Double? =
        RewindCovers.openingHoldMs(timings.timings.segments, plans, position, startMs.toLong())?.toDouble()
}

/** [words] are the reader's `Word`s; [pauses] and [nearJumps] come from [JsVerseLoudness]. */
@JsExport
fun rewindPlan(
    timings: JsPreparedTimings,
    words: Array<dynamic>,
    pauses: Array<dynamic>,
    nearJumps: Array<dynamic>,
    minWords: Int,
    landMs: Double,
    easeIn: Double,
    leadMs: Double,
): JsRewind {
    val letters = RewindCovers.letters(words.map(::wordOf))
    return JsRewind(timings, RepeatRewind.plan(
        timings.timings.segments,
        RewindCovers.quiet(pauses.map(::silenceOf), nearJumps.map(::silenceOf)),
        RepeatRewind.Settings(minDistance = minWords.coerceAtLeast(1), landAfterMs = landMs.toLong(),
            leadMs = leadMs.toLong(), easeIn = easeIn.toFloat()),
    ) { letters[it] ?: 1f })
}

/** [VerseJoins.runsOn]: whether [ayah] is heard running into the next verse in this playback. */
@JsExport
fun verseRunsOn(
    joined: Boolean,
    ayah: Int,
    ayahCount: Int,
    pausesBetweenVerses: Boolean,
    repeatsVerse: Boolean,
    repeatRangeLast: Int?,
): Boolean = VerseJoins.runsOn(joined, ayah, ayahCount, pausesBetweenVerses, repeatsVerse, repeatRangeLast)

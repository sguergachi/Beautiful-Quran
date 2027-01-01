@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

/** [HighlightEngine.PreparedTimings], handing out one plain `ActiveInfo` object per occurrence. */
@JsExport
class JsPreparedTimings internal constructor(internal val timings: HighlightEngine.PreparedTimings) {
    private val infos = arrayOfNulls<Any>(timings.segments.size)

    /** Index of the occurrence lit at [positionMs], or null. */
    fun activeOccurrence(positionMs: Double): Int? = timings.activeOccurrence(positionMs.toLong())

    fun infoAtOccurrence(index: Int): dynamic = infos[index] ?: activeInfoObject(timings.infoAtOccurrence(index)).also { infos[index] = it }

    fun activeInfo(positionMs: Double): dynamic = plain(timings.activeInfo(positionMs.toLong()))

    fun activeInfoLed(positionMs: Double, leadMs: Double): dynamic =
        plain(timings.activeInfo(positionMs.toLong(), leadMs.toLong()))

    fun closingInfo(positionMs: Double): dynamic = plain(timings.closingInfo(positionMs.toLong()))

    /** The cached object standing for [info], which is one of this table's own. */
    private fun plain(info: HighlightEngine.ActiveInfo?): dynamic {
        if (info == null) return null
        for (i in infos.indices) if (timings.infoAtOccurrence(i) === info) return infoAtOccurrence(i)
        return null
    }
}

private fun activeInfoObject(info: HighlightEngine.ActiveInfo): Any {
    val o = newObject()
    o.position = info.position
    o.startMs = info.startMs.toDouble()
    o.endMs = info.endMs.toDouble()
    o.holdEndMs = info.holdEndMs.toDouble()
    o.nextPosition = info.nextPosition
    o.isRepeat = info.isRepeat
    o.highWater = info.highWater
    o.repeatStart = info.repeatStart
    o.nextHoldMs = info.nextHoldMs?.toDouble()
    return o.unsafeCast<Any>()
}

@JsExport
fun highlightPrepare(segments: Array<dynamic>): JsPreparedTimings =
    JsPreparedTimings(HighlightEngine.PreparedTimings.prepare(segmentsOf(segments)))

/** [HighlightSyncState]: opaque to the web, which keeps its own copy of the sample beside it. */
@JsExport
class JsHighlightState internal constructor(
    internal val state: HighlightSyncState,
    internal val timings: JsPreparedTimings,
    /** [HighlightCalibration.closingLeadMs]: the lead the clock has built up as the voice ends. */
    val closingLeadMs: Double,
) {
    val suspended: Boolean get() = state.suspended
}

/**
 * [HighlightSync.sample]. Returns [previous] itself when it rejects a stale
 * sample. The web reads the player on every display frame, so it keeps the
 * projection's fractions ([HighlightCalibration.subMillisecond]).
 */
@JsExport
fun highlightSample(
    previous: JsHighlightState?,
    sample: dynamic,
    timingRevision: Double,
    timings: JsPreparedTimings,
    voiceStartMs: Double,
    calibration: dynamic,
): JsHighlightState {
    val speed = (sample.speed as Double).toFloat()
    val context = HighlightTimingContext(timingRevision.toLong(), timings.timings, voiceStartMs.toLong())
    val calibrated = HighlightCalibration(
        outputLagWallMs = (calibration.outputLagWallMs as Double).toLong(),
        wordLeadMs = (calibration.wordLeadMs as Double).toLong(),
        smoothCorrections = (calibration.smoothCorrections as? Boolean) ?: true,
        openingFadeMs = (calibration.openingFadeMs as? Double)?.toLong() ?: 0L,
        subMillisecond = true,
    )
    val next = HighlightSync.sample(
        previous?.state,
        HighlightPlaybackSample(
            item = HighlightItem(sample.item.surah as Int, sample.item.ayah as Int, sample.item.reciter as Int),
            positionMs = (sample.positionMs as Double).toLong(),
            sampledAtNanos = (sample.sampledAtNanos as Double).toLong(),
            isPlaying = sample.isPlaying as Boolean,
            isBuffering = sample.isBuffering as Boolean,
            speed = speed,
            clockRevision = (sample.clockRevision as Double).toLong(),
            inkGeneration = (sample.inkGeneration as Double).toLong(),
        ),
        context,
        calibrated,
    )
    return if (previous != null && next === previous.state) previous else JsHighlightState(next, timings, calibrated.closingLeadMs(speed, context).toDouble())
}

@JsExport
fun highlightSuspend(state: JsHighlightState, atNanos: Double): JsHighlightState =
    JsHighlightState(
        HighlightSync.suspendObservation(state.state, atNanos.toLong()), state.timings, state.closingLeadMs,
    )

/** [HighlightSync.frame] as a plain object, all but `item`, which the wrapper adds from its own sample. */
@JsExport
fun highlightFrame(state: JsHighlightState, atNanos: Double): dynamic {
    val frame = HighlightSync.frame(state.state, atNanos.toLong())
    val o = newObject()
    o.inkGeneration = frame.inkGeneration.toDouble()
    o.timingRevision = frame.timingRevision.toDouble()
    o.mediaMs = frame.mediaMs.toDouble()
    o.heardMs = frame.heardMs.toDouble()
    o.inkMs = frame.inkMs.toDouble()
    o.phase = frame.phase.name
    o.occurrence = frame.occurrence
    o.active = frame.occurrence?.let { state.timings.infoAtOccurrence(it) }
    o.linearProgress = frame.linearProgress.toDouble()
    return o
}

/** One word's [HighlightWashWindow], as the two clocks the web's masks read. */
@JsExport
class JsWashClock internal constructor(internal val window: HighlightWashWindow) {
    fun progressAt(inkMs: Double): Double = window.progressAt(inkMs.toLong()).toDouble()
    /** How long the reciter sounds inside the window. */
    val voicedMs: Double get() = window.voicedMs.toDouble()
    fun glossProgressAt(inkMs: Double): Double = window.glossProgressAt(inkMs.toLong()).toDouble()
}

/**
 * [span] is a `WashSpan`: `startMs`, `durationMs`, and optionally `glossMinMs`, `quiet`,
 * `voicedEndMs`, `holdUntilMs` and `openShare`.
 */
@JsExport
fun washClock(span: dynamic): JsWashClock = JsWashClock(
    HighlightWashWindow(
        surah = 0, ayah = 0, inkGeneration = 0L,
        startMs = wholeMs(span.startMs as Double),
        durationMs = wholeMs(span.durationMs as Double),
        quiet = (span.quiet.unsafeCast<Array<dynamic>?>() ?: emptyArray())
            .map { wholeMs(it.startMs as Double)..wholeMs(it.endMs as Double) },
        glossMinMs = (span.glossMinMs as? Double)?.let(::wholeMs) ?: 0L,
        voicedEndMs = (span.voicedEndMs as? Double)?.takeIf { it.isFinite() }?.let(::wholeMs),
        holdUntilMs = (span.holdUntilMs as? Double)?.let(::wholeMs),
        openShare = (span.openShare as? Double)?.toFloat() ?: 0f,
    ),
)

private fun wholeMs(ms: Double): Long = kotlin.math.round(ms).toLong()

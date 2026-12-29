package com.beautifulquran.domain

import kotlinx.serialization.Serializable

/** The audio-file identity. Ayah zero denotes the separate basmalah playlist item. */
@Serializable
data class HighlightItem(val surah: Int, val ayah: Int, val reciter: Int)

/**
 * One coherent platform read. Revisions come from authoritative player events,
 * not from guessing that a sufficiently large position change is a seek.
 * [sampledAtNanos] is monotonic time; zero is a valid timestamp in replay.
 */
data class HighlightPlaybackSample(
    val item: HighlightItem,
    val positionMs: Long,
    val sampledAtNanos: Long,
    val isPlaying: Boolean,
    val isBuffering: Boolean = false,
    val speed: Float = 1f,
    val clockRevision: Long = 0L,
    val inkGeneration: Long = 0L,
    /** [inkGeneration] began by playing on from the file before, not by a seek. */
    val playedOn: Boolean = false,
) {
    init {
        require(positionMs >= 0L)
        require(speed.isFinite() && speed > 0f)
        require(clockRevision >= 0L && inkGeneration >= 0L)
    }

    val advances: Boolean get() = isPlaying && !isBuffering
}

/** Immutable timing publication; a replacement must receive a new [revision]. */
data class HighlightTimingContext(
    val revision: Long,
    val timings: HighlightEngine.PreparedTimings,
    val voiceStartMs: Long,
) {
    init { require(revision >= 0L && voiceStartMs >= 0L) }

    /**
     * How long the first word has the ink, from the voice to the next word. 0
     * when no word follows: its window is stretched by the lead it reaches
     * ([HighlightCalibration.closingLeadMs]), so it is not rushed, and held
     * back it would still be inking when the file ends (103:1 at double speed).
     */
    val openingWordMs: Long =
        if (timings.segments.size < 2) 0L
        else (timings.infoAtOccurrence(0).holdEndMs - voiceStartMs).coerceAtLeast(0L)
}

/** Wall-time output correction and media-time word lead have different units. */
data class HighlightCalibration(
    val outputLagWallMs: Long = 0L,
    val wordLeadMs: Long = 0L,
    /** Slew small clock corrections instead of re-anchoring to each poll; see [HighlightSync.sample]. */
    val smoothCorrections: Boolean = true,
    /** Wall time a verse's first word is given to ink before the lead builds up ([OutputLatency.highlightMs]). */
    val openingFadeMs: Long = 0L,
    /**
     * Keep the fraction of a millisecond when a correction carries the projection
     * on. The web samples every display frame: dropping the fraction each time
     * would trail the voice by several ms. Android polls every 33 ms and does not.
     */
    val subMillisecond: Boolean = false,
) {
    init { require(outputLagWallMs >= 0L && wordLeadMs >= 0L && openingFadeMs >= 0L) }

    fun heardMs(mediaMs: Long, speed: Float): Long =
        OutputLatency.heardMs(mediaMs, OutputLatency.mediaLagMs(outputLagWallMs, speed))

    fun inkMs(mediaMs: Long, speed: Float, timing: HighlightTimingContext): Long =
        OutputLatency.highlightMs(
            mediaMs, OutputLatency.mediaLagMs(outputLagWallMs, speed), wordLeadMs, timing.voiceStartMs,
            timing.openingWordMs, (openingFadeMs * speed).toLong(),
        )

    /** How far the ink runs ahead as the voice ends: all of [wordLeadMs], or what a verse of one short word has built up. */
    fun closingLeadMs(speed: Float, timing: HighlightTimingContext): Long {
        val endMs = timing.timings.segments.lastOrNull()?.endMs ?: return wordLeadMs
        return (copy(outputLagWallMs = 0L).inkMs(endMs, speed, timing) - endMs).coerceAtLeast(0L)
    }
}

/** The transport phase is explicit even when no timing occurrence is selected. */
enum class HighlightPhase { MissingTimings, WaitingForVoice, Speaking, GapHold, Paused, Buffering, Completed }

/**
 * A V2 frame carries linear media progress. Arabic pacing and English meaning
 * projection remain separate consumers; this type makes no letter-level claim.
 */
data class HighlightFrame(
    val item: HighlightItem,
    val inkGeneration: Long,
    val timingRevision: Long,
    val mediaMs: Long,
    val heardMs: Long,
    val inkMs: Long,
    val phase: HighlightPhase,
    val occurrence: Int?,
    val active: HighlightEngine.ActiveInfo?,
    val linearProgress: Float,
)

/** Immutable reconciliation state, suitable for deterministic sample/frame replay. */
@ConsistentCopyVisibility
data class HighlightSyncState internal constructor(
    val sample: HighlightPlaybackSample,
    val timing: HighlightTimingContext,
    val calibration: HighlightCalibration,
    val acceptedMediaMs: Long,
    val projectionBaseMs: Long,
    val retainedInkMs: Long,
    val settleStartNanos: Long,
    val stableSamples: Int,
    val suspended: Boolean = false,
    /** Projection speed multiplier while a small correction is being slewed out; 1.0 otherwise. */
    val rate: Double = 1.0,
    /** What [projectionBaseMs] leaves out; always 0 without [HighlightCalibration.subMillisecond]. */
    val projectionFractionMs: Double = 0.0,
) {
    /** Where the media stands at [atNanos], before any rounding or calibration. */
    internal fun projectedMs(atNanos: Long): Double {
        val elapsedMs = if (sample.advances && !suspended) {
            (atNanos - sample.sampledAtNanos).coerceAtLeast(0L) / 1_000_000.0 * sample.speed * rate
        } else 0.0
        return projectionBaseMs + projectionFractionMs + elapsedMs
    }
}

/**
 * HighlightEngine V2 time authority. No time is acquired here.
 *
 * The settle guard uses elapsed wall time and playback speed rather than a
 * presumed 33 ms poll. Backward corrections never start a new performance.
 * Continuous frame projection is deliberately not capped at the next poll.
 */
object HighlightSync {
    const val ENGINE_VERSION = 2
    const val BASELINE_ENGINE_VERSION = 1
    private const val MIN_SETTLE_NS = 400_000_000L
    private const val SETTLE_CAP_NS = 1_500_000_000L
    private const val STABLE_SAMPLES = 4

    /**
     * A poll that lands within this far of where the projection expected it is
     * a correction, not a seek: it is absorbed by running the projection a
     * little fast or slow rather than by moving its anchor. Larger gaps keep
     * the hard re-anchor (and the held ink floor) they have always had.
     */
    private const val SLEW_MAX_ERROR_MS = 250.0

    /** The error is closed over about this long, so a 100 ms gap takes about a quarter second. */
    private const val SLEW_HORIZON_MS = 250.0

    /** Never run the projection more than this much faster or slower than the player. */
    private const val SLEW_MAX_RATE = 0.25

    /** A local checkpoint after the first captured sample makes mid-performance replay exact. */
    @Serializable
    data class Checkpoint(
        val acceptedMediaMs: Long,
        val projectionBaseMs: Long,
        val retainedInkMs: Long,
        val settleStartNanos: Long,
        val stableSamples: Int,
        val rate: Double = 1.0,
    )

    fun checkpoint(state: HighlightSyncState): Checkpoint = Checkpoint(state.acceptedMediaMs,
        state.projectionBaseMs, state.retainedInkMs, state.settleStartNanos, state.stableSamples, state.rate)

    /** Restore uses the exact sample, timing table, and calibration recorded alongside the checkpoint. */
    fun restore(sample: HighlightPlaybackSample, timing: HighlightTimingContext, calibration: HighlightCalibration,
        checkpoint: Checkpoint): HighlightSyncState = HighlightSyncState(sample, timing, calibration,
        checkpoint.acceptedMediaMs, checkpoint.projectionBaseMs, checkpoint.retainedInkMs,
        checkpoint.settleStartNanos, checkpoint.stableSamples, rate = checkpoint.rate)

    /** Stop extrapolation across an unobserved background interval; the next sample rebases it. */
    fun suspendObservation(state: HighlightSyncState, atNanos: Long): HighlightSyncState {
        val stopped = frame(state, atNanos)
        return state.copy(projectionBaseMs = stopped.mediaMs, retainedInkMs = stopped.inkMs, suspended = true,
            projectionFractionMs = 0.0)
    }

    /** Reconcile a sample; reject stale callbacks even when they carry an old seek. */
    fun sample(
        previous: HighlightSyncState?,
        next: HighlightPlaybackSample,
        timing: HighlightTimingContext,
        calibration: HighlightCalibration = HighlightCalibration(),
    ): HighlightSyncState {
        if (previous != null && next.sampledAtNanos < previous.sample.sampledAtNanos) return previous
        val old = previous?.sample
        if (old != null && (next.clockRevision < old.clockRevision || next.inkGeneration < old.inkGeneration ||
                timing.revision < previous.timing.revision)
        ) return previous

        val samePerformance = old != null && old.item == next.item && old.inkGeneration == next.inkGeneration
        val rearm = !samePerformance || old.clockRevision != next.clockRevision || previous.suspended
        val retained = if (samePerformance) {
            if (previous.suspended) previous.retainedInkMs else frame(previous, next.sampledAtNanos).inkMs
        } else 0L
        if (rearm) {
            return HighlightSyncState(
                next, timing, calibration, next.positionMs, next.positionMs,
                retained, next.sampledAtNanos, 0,
            )
        }

        val elapsedNs = next.sampledAtNanos - old.sampledAtNanos
        // The preceding sample owns speed/transport for this elapsed interval.
        val expectedMs = if (old.advances) elapsedNs / 1_000_000.0 * old.speed else 0.0
        val resuming = !old.advances && next.advances
        val settleStart = if (resuming) next.sampledAtNanos else previous.settleStartNanos
        val settleNs = next.sampledAtNanos - settleStart
        val settling = settleNs < SETTLE_CAP_NS &&
            (settleNs < MIN_SETTLE_NS || previous.stableSamples < STABLE_SAMPLES || resuming)
        val maxStepMs = maxOf(100.0, expectedMs * 3.0)
        val believableMs = maxOf(66.0, expectedMs * 2.0)
        val rawAdvance = next.positionMs - old.positionMs
        val gap = next.positionMs - previous.acceptedMediaMs
        val stable = if (old.advances && rawAdvance >= 0 && rawAdvance <= believableMs && gap >= 0) {
            (previous.stableSamples + 1).coerceAtMost(STABLE_SAMPLES)
        } else 0
        val accepted = when {
            gap < 0 -> previous.acceptedMediaMs
            settling && rawAdvance > maxStepMs -> previous.acceptedMediaMs
            settling && gap > believableMs -> previous.acceptedMediaMs + believableMs.toLong()
            else -> next.positionMs
        }
        // A steady poll lands within a millisecond of the projection; a rare
        // one is off by a hundred or two (audio-clock hiccups, a late callback).
        // Re-anchoring to it makes the ink hold, then jump. Instead keep the
        // projection continuous and change only its speed, so the error closes
        // smoothly. Speed is capped, and a gap too big to be a hiccup falls
        // through to the hard path below.
        if (calibration.smoothCorrections && !settling && old.advances && next.advances) {
            val exact = previous.projectedMs(next.sampledAtNanos)
            val projected = exact.toLong()
            val fraction = if (calibration.subMillisecond) exact - projected else 0.0
            val error = next.positionMs - projected - fraction
            if (kotlin.math.abs(error) <= SLEW_MAX_ERROR_MS) {
                return HighlightSyncState(
                    next, timing, calibration, accepted, projected, retained, settleStart, stable,
                    rate = 1.0 + (error / SLEW_HORIZON_MS).coerceIn(-SLEW_MAX_RATE, SLEW_MAX_RATE),
                    projectionFractionMs = fraction,
                )
            }
        }
        return HighlightSyncState(
            next, timing, calibration, accepted,
            // After a backward correction, project the actual raw series until
            // it catches retained ink; projecting the held ceiling adds debt.
            minOf(accepted, next.positionMs), retained,
            settleStart, stable,
        )
    }

    /** Project first, then calibrate. Reordering these operations changes the opening ramp. */
    fun frame(state: HighlightSyncState, frameNanos: Long): HighlightFrame {
        val sample = state.sample
        val mediaMs = state.projectedMs(frameNanos).toLong()
        val inkMs = maxOf(
            state.retainedInkMs,
            state.calibration.inkMs(mediaMs, sample.speed, state.timing),
        )
        val prepared = state.timing.timings
        val segments = prepared.segments
        val beforeVoice = inkMs < state.timing.voiceStartMs
        val occurrence = if (beforeVoice) null else prepared.activeOccurrence(inkMs)
        val info = occurrence?.let(prepared::infoAtOccurrence)
        val phase = when {
            segments.isEmpty() -> HighlightPhase.MissingTimings
            sample.isBuffering -> HighlightPhase.Buffering
            !sample.isPlaying -> HighlightPhase.Paused
            beforeVoice || inkMs < segments.first().startMs -> HighlightPhase.WaitingForVoice
            inkMs >= segments.last().endMs -> HighlightPhase.Completed
            info != null && inkMs >= info.endMs -> HighlightPhase.GapHold
            else -> HighlightPhase.Speaking
        }
        val start = if (occurrence == 0) maxOf(info!!.startMs, state.timing.voiceStartMs) else info?.startMs
        val progress = if (info == null || start == null) 0f else {
            val duration = info.holdEndMs - start
            if (duration <= 0L) 1f else ((inkMs - start).toDouble() / duration).toFloat().coerceIn(0f, 1f)
        }
        return HighlightFrame(
            sample.item, sample.inkGeneration, state.timing.revision, mediaMs,
            state.calibration.heardMs(mediaMs, sample.speed), inkMs, phase, occurrence, info, progress,
        )
    }
}

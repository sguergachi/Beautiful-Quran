package com.beautifulquran.playback

import android.os.SystemClock
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * The Tarjīʿ Lab's recorder: the reciter's PCM as it plays, and the clock that
 * says which moment of the verse each sample is.
 *
 * PCM is tapped inside the app's own audio pipeline ([VoiceTapAudioProcessor]
 * on the player's audio sink), so no `RECORD_AUDIO` permission is needed.
 * Unless the lab has armed a capture, the audio thread only counts what passes:
 * the reader's light is worked out from the recording itself, before it is
 * played ([VerseVoice]).
 */
class VoiceEnergy(private val elapsedRealtimeMs: () -> Long = SystemClock::elapsedRealtime) {

    /** Identity timestamp for the current sink session. */
    @Volatile
    var sessionStartWall = 0L
        private set

    /** Exact source-content time passed since this tap session started. */
    @Volatile
    var sessionContentMs = 0.0
        private set

    /** Current playback speed, pushed by [PlayerController]. */
    @Volatile
    var playbackSpeed = 1f

    @Volatile private var sourceOriginRendererMs = Double.NaN
    @Volatile private var sinkPosition: TarjiSinkPosition? = null

    /** Media-item time less session content time; NaN until both clocks are known. Main thread. */
    private var mediaOffsetMs = Double.NaN
    private var offsetSession = 0L

    /** First source PTS after a flush, never a buffer-capacity estimate. Audio thread. */
    internal fun anchorSource(rendererMs: Double) {
        if (sourceOriginRendererMs.isNaN()) sourceOriginRendererMs = rendererMs
    }

    /** The sink's output-corrected clock on its owning audio thread. */
    internal fun updateSinkPosition(rendererMs: Double, wallNanos: Long, playing: Boolean) {
        sinkPosition = TarjiSinkPosition(rendererMs, wallNanos, playing)
    }

    /** Match the local player clock to the sink timestamp at this same instant. Main thread. */
    fun updatePlaybackPosition(playbackPositionMs: Long, wallNanos: Long = System.nanoTime(), playing: Boolean = true) {
        val session = sessionStartWall
        val contentAtHeadMs = sinkPosition?.at(wallNanos, playbackSpeed, playing)
            ?.minus(sourceOriginRendererMs) ?: Double.NaN
        offsetSession = session
        mediaOffsetMs = playbackPositionMs - contentAtHeadMs
    }

    /** Exact source media timestamp for lab capture; NaN while the clock is unavailable. */
    fun mediaMsOfContent(contentMs: Double): Double =
        if (offsetSession == sessionStartWall) contentMs + mediaOffsetMs else Double.NaN

    // ── Capture ───────────────────────────────────────────────────────────
    // The lab records the decimated analysis stream itself, then re-runs the
    // pure detector offline with different knobs — no live capture needed to
    // tune. Recording starts only on the first hop *after the next tap-session
    // reset* (or after arming), so a seek's flush can never leak stale PCM of
    // the old position into the capture.

    /** True while a capture is being recorded. */
    @Volatile
    var captureActive = false
        private set

    /** Arm, append and disarm share a lock so buffer replacement cannot race
     * a UI-thread snapshot. Volatile flags also serve the capture poller. */
    @Volatile
    private var captureArmed = false
    @Volatile
    private var capturePendingFreshStart = false
    @Volatile
    private var captureHopCount = 0
    private var captureCapacityHops = MAX_CAPTURE_HOPS
    private var captureSamples = FloatArray(0)
    private var captureHopSamples = 0
    private var captureHopContentMs = FloatArray(0)

    /** Arm a lab capture of the decimated hop stream (UI thread). The next
     * hop after the next sink reset — or after arming — begins the
     * recording; hops are capped at [maxHops]. */
    @Synchronized
    fun armCapture(maxHops: Int = MAX_CAPTURE_HOPS) {
        captureHopCount = 0
        captureArmed = true
        captureCapacityHops = maxHops.coerceIn(MIN_CAPTURE_HOPS, MAX_CAPTURE_HOPS)
        capturePendingFreshStart = true
        captureActive = true
    }

    /** Stop recording and return what was captured, or null if no hop ever
     * flowed through the tap (playback was not running). */
    @Synchronized
    fun disarmCapture(): TarjiLabCapture? {
        captureArmed = false
        captureActive = false
        if (captureHopCount == 0 || captureHopSamples <= 0) return null
        val n = captureHopCount
        val samples = FloatArray(n * captureHopSamples)
        System.arraycopy(captureSamples, 0, samples, 0, samples.size)
        val content = FloatArray(n)
        System.arraycopy(captureHopContentMs, 0, content, 0, n)
        captureHopCount = 0
        return TarjiLabCapture(
            sampleRate = Tarji.SAMPLE_RATE,
            hopSamples = captureHopSamples,
            hopContentMs = content,
            pcm = samples,
        )
    }

    /** Called when the sink flushes or reconfigures. A discontinuity starts a
     * fresh stream: no partial hop may leak into the new media position. */
    fun resetTapSession(sourceOriginRendererMs: Double = Double.NaN) {
        capturePendingFreshStart = true
        sessionContentMs = 0.0
        this.sourceOriginRendererMs = sourceOriginRendererMs
        sinkPosition = null
        dropPartialHop()
        // Never reuse an identity: a flush inside the same millisecond would
        // otherwise keep the clock anchored to the old stream.
        sessionStartWall = maxOf(elapsedRealtimeMs(), sessionStartWall + 1)
    }

    // Decimation state (44.1/48 kHz stereo PCM → 8 kHz mono).
    private var decimSum = 0f
    private var decimCount = 0
    private var decimStep = 6
    private var sourceSampleRate = 0
    private var hop = FloatArray(Tarji.HOP_SAMPLES)
    private var hopFill = 0

    private fun dropPartialHop() {
        decimSum = 0f
        decimCount = 0
        hopFill = 0
    }

    /** [frames] went by with nobody recording. Audio thread. */
    fun onPassed(frames: Int, sampleRate: Int) {
        if (sampleRate <= 0) return
        dropPartialHop()
        sessionContentMs += frames * 1000.0 / sampleRate
    }

    /**
     * Record 16-bit PCM straight from the audio sink. Only reads [buffer]'s
     * content (position untouched); the tap passes it through afterwards.
     * Called on the audio thread.
     */
    fun onPcm16(buffer: ByteBuffer, channels: Int, sampleRate: Int) {
        if (channels <= 0 || sampleRate <= 0) return
        if (sampleRate != sourceSampleRate) {
            sourceSampleRate = sampleRate
            decimStep = maxOf(1, sampleRate / Tarji.SAMPLE_RATE)
            // One hop stays near HOP_MS of content at the decimated rate:
            // floor-decimation gives 8820 Hz for 44.1 kHz (176.4 samples).
            hop = FloatArray(((sampleRate / decimStep) * (Tarji.HOP_MS / 1000f)).roundToInt().coerceAtLeast(1))
            dropPartialHop()
        }
        // PCM16 is little-endian regardless of the buffer's own order flag —
        // byte-swapped reads keep their energy but lose all periodicity.
        val buf = buffer.asReadOnlyBuffer().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val startMs = sessionContentMs
        var frames = 0
        while (buf.remaining() >= 2 * channels) {
            // Envelope + pitch need one channel only; skip the rest.
            decimSum += buf.short / 32768f
            buf.position(buf.position() + 2 * (channels - 1))
            frames++
            if (++decimCount >= decimStep) {
                hop[hopFill++] = decimSum / decimStep
                decimSum = 0f
                decimCount = 0
                if (hopFill == hop.size) {
                    hopFill = 0
                    captureHop(startMs + frames * 1000.0 / sampleRate)
                }
            }
        }
        sessionContentMs = startMs + frames * 1000.0 / sampleRate
    }

    /** Append on the audio thread; the first hop after arming or a sink flush
     * allocates a fresh buffer. */
    @Synchronized
    private fun captureHop(endContentMs: Double) {
        if (!captureArmed) return
        if (capturePendingFreshStart) {
            // First hop of a fresh tap session (post-seek flush) or of the
            // arm itself: start recording here, in the new position.
            capturePendingFreshStart = false
            captureHopCount = 0
            captureHopSamples = hop.size
            captureSamples = FloatArray(captureCapacityHops * hop.size)
            captureHopContentMs = FloatArray(captureCapacityHops)
        }
        if (captureHopCount >= captureCapacityHops) {
            captureArmed = false
            captureActive = false
            return
        }
        System.arraycopy(hop, 0, captureSamples, captureHopCount * hop.size, hop.size)
        captureHopContentMs[captureHopCount] = endContentMs.toFloat()
        captureHopCount++
    }

    fun release() {
        captureArmed = false
        captureActive = false
        captureHopCount = 0
        sessionContentMs = 0.0
        sourceOriginRendererMs = Double.NaN
        sinkPosition = null
        mediaOffsetMs = Double.NaN
        dropPartialHop()
    }

    companion object {
        /** Lab capture cap: 48 s of 20 ms hops. */
        private const val MAX_CAPTURE_HOPS = 2400
        private const val MIN_CAPTURE_HOPS = 16

        /** The recorder owned by [PlayerController]. */
        @Volatile
        var active: VoiceEnergy? = null
    }
}

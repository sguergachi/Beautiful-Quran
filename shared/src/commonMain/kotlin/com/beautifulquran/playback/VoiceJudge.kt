package com.beautifulquran.playback

import com.beautifulquran.tarjilab.TarjiLabKnobs
import kotlin.coroutines.cancellation.CancellationException

/** The detector's rules over a verse's own recording, already measured hop by hop by the C engine ([VoiceHops]). */
object VoiceJudge {
    /** A verse's recording, hop by hop, for a detector to take in. */
    interface Heard {
        val hops: Int
        val hopMs: Double
        /** Where the first hop begins on the player's clock. */
        val originMs: Double
        val audioMs: Double get() = originMs + hops * hopMs
        fun feed(detector: Tarji, hop: Int)
    }

    class Measured(private val voice: VoiceHops) : Heard {
        override val hops get() = voice.size
        override val hopMs get() = voice.hopMs
        override val originMs get() = voice.originMs
        override fun feed(detector: Tarji, hop: Int) = detector.onHop(voice, hop)
    }

    /** What was found, and for a whole verse the bar it sets for drama. */
    class Judged(val track: VoiceTrack, val reference: TarjiVoiceReference?) {
        val voice: VerseVoice by lazy { VerseVoice(track) }
    }

    /** [heard] by the detector's rules. Pure. */
    fun judge(
        heard: Heard,
        knobs: TarjiLabKnobs,
        mode: TarjiDetectorMode = TarjiDetectorMode.Current,
        reciterId: Int = 0,
        /** Asked every few hops; false abandons the work (the answer is no longer wanted). */
        wanted: () -> Boolean = { true },
    ): Judged {
        val detector = Tarji()
        detector.hopContentDurationMs = heard.hopMs
        knobs.applyTo(detector)
        detector.dramaWeights = TarjiDramaWeights.forReciter(reciterId)
        val whole = mode == TarjiDetectorMode.Recording
        detector.seeksPulse = !whole
        val experiment = if (whole || mode == TarjiDetectorMode.Current) null else TarjiExperimentalDetector()
        val n = heard.hops
        val rms = FloatArray(n)
        val pitch = FloatArray(n)
        val lead = FloatArray(n)
        val voiced = BooleanArray(n)
        val rate = FloatArray(n)
        val amplitude = BooleanArray(n)
        val gain = FloatArray(n)
        val start = IntArray(n) { -1 }
        val frames = ArrayList<TarjiFrame>(if (whole) n else 0)
        for (hop in 0 until n) {
            if (hop and 63 == 0 && !wanted()) throw CancellationException("retuned")
            heard.feed(detector, hop)
            rms[hop] = detector.lastHopRms
            pitch[hop] = detector.lastFoldedPitchHz
            lead[hop] = detector.lastPitchLeadHops
            voiced[hop] = detector.measurements.voiced
            if (whole) {
                frames += detector.measurements.copy()
                continue
            }
            experiment?.next(detector.measurements, mode, detector)
            val decision = experiment?.decision
            rate[hop] = decision?.rateHz ?: detector.lastRateHz
            amplitude[hop] = decision?.usesAmplitude ?: detector.lastVisualUsesAmplitude
            gain[hop] = decision?.gain ?: detector.tremoloGain
            start[hop] = decision?.eventStartHop ?: if (detector.reverberating) detector.eventStartHop else -1
        }
        val r = if (whole) TarjiRecordingDetector.analyze(frames, detector, wanted = wanted) else null
        return Judged(VoiceTrack(heard.hopMs, heard.originMs, rms, pitch, lead, voiced, r?.rate ?: rate,
            r?.amplitude ?: amplitude, r?.gain ?: gain, r?.eventStart ?: start), r?.reference)
    }
}

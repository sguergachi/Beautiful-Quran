package com.beautifulquran.playback

/**
 * One reverberation the detector heard: from [startMs], where it was sure of
 * it, through the hops [first]..[last] that still show some of it.
 */
class VoiceEvent(val first: Int, val last: Int, val startMs: Float, val endMs: Float)

/** A verse's voice by the hop, as judged ([VoiceJudge]): all that [VerseVoice] is made of. */
class VoiceTrack(
    val hopMs: Double,
    val originMs: Double,
    val rms: FloatArray,
    val pitchHz: FloatArray,
    val pitchLeadHops: FloatArray,
    val voiced: BooleanArray,
    /** How fast each tremble is, whether it is one of strength or of pitch, and how strongly it shows. */
    val rateHz: FloatArray,
    val usesAmplitude: BooleanArray,
    val gain: FloatArray,
    /** The hop each tremble was first sure at, or -1 where there is none. */
    val eventStart: IntArray,
)

/**
 * What a reciter's voice does through one verse, hop by hop on the player's own
 * clock, read once from the recording: how it trembles ([pulse] and [gain],
 * gathered into [events]) and how it climbs and falls ([contour]). Nothing
 * here is measured while it plays.
 */
class VerseVoice(track: VoiceTrack) {
    val hopMs: Double = track.hopMs
    private val originMs = track.originMs
    val gain: FloatArray = track.gain
    val rateHz: FloatArray = track.rateHz
    val size: Int get() = gain.size

    /** What is known of [hop] is known as it ends. */
    fun msAt(hop: Int): Float = (originMs + (hop + 1) * hopMs).toFloat()

    /** The last hop known by [ms], kept inside the recording. */
    fun hopAt(ms: Float): Int = ((ms - originMs) / hopMs - 1.0).toInt().coerceIn(0, (size - 1).coerceAtLeast(0))

    /** The voice's own flutter as each hop ends, −1..1 ([TarjiEarPulse]); 0 where no tremble is shown. */
    val pulse = FloatArray(size) { hop ->
        if (gain[hop] <= 0f) 0f
        else TarjiEarPulse.pulse(track.rms, track.pitchHz, track.pitchLeadHops, rateHz, track.usesAmplitude, hopMs, hop, into = 0.5f)
    }

    val events: List<VoiceEvent> = ArrayList<VoiceEvent>().also { found ->
        val eventStart = track.eventStart
        var hop = 0
        while (hop < size) {
            val start = eventStart[hop]
            if (start < 0 || gain[hop] <= MIN_GAIN) { hop++; continue }
            val first = hop
            var last = hop
            // One start is one tremble, whatever goes dark inside it; then
            // through its dying away, unless another begins.
            while (++hop < size) {
                val here = eventStart[hop]
                if (here >= 0 && here != start) break
                if (gain[hop] <= MIN_GAIN) { if (here < 0) break }
                else if (here == start || last == hop - 1) last = hop
                else break
            }
            found += VoiceEvent(first, last, (originMs + start * hopMs).toFloat(), msAt(last))
            hop = last + 1
        }
    }

    val contour: VoiceContour? = VoiceContour.of(track.pitchHz, track.rms, hopMs, originMs, track.voiced)

    private companion object {
        const val MIN_GAIN = 0.01f
    }

}

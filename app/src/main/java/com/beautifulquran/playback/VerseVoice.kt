package com.beautifulquran.playback

/**
 * One reverberation the detector heard: from [startMs], where it was sure of
 * it, through the hops [first]..[last] that still show some of it.
 */
internal class VoiceEvent(val first: Int, val last: Int, val startMs: Float, val endMs: Float)

/**
 * What a reciter's voice does through one verse, hop by hop on the player's own
 * clock, read once from the recording: how it trembles ([pulse] and [gain],
 * gathered into [events]) and how it climbs and falls ([contour]). Nothing
 * here is measured while it plays.
 */
internal class VerseVoice(
    private val hopMs: Double,
    private val originMs: Double,
    rms: FloatArray,
    pitchHz: FloatArray,
    pitchLeadHops: FloatArray,
    voiced: BooleanArray,
    /** How fast each tremble is, whether it is one of strength or of pitch, and how strongly it shows. */
    val rateHz: FloatArray,
    usesAmplitude: BooleanArray,
    val gain: FloatArray,
    /** The hop each tremble was first sure at, or -1 where there is none. */
    eventStart: IntArray,
) {
    val size: Int get() = gain.size

    /** What is known of [hop] is known as it ends. */
    fun msAt(hop: Int): Float = (originMs + (hop + 1) * hopMs).toFloat()

    /** The last hop known by [ms], kept inside the recording. */
    fun hopAt(ms: Float): Int = ((ms - originMs) / hopMs - 1.0).toInt().coerceIn(0, (size - 1).coerceAtLeast(0))

    /** The voice's own flutter as each hop ends, −1..1 ([TarjiEarPulse]); 0 where no tremble is shown. */
    val pulse = FloatArray(size) { hop ->
        if (gain[hop] <= 0f) 0f else TarjiEarPulse.between(
            if (usesAmplitude[hop]) rms else pitchHz,
            hop + 0.5f + if (usesAmplitude[hop]) 0f else pitchLeadHops[hop],
            TarjiEarPulse.periodHops(rateHz[hop], hopMs),
            if (usesAmplitude[hop]) TarjiEarPulse.AMPLITUDE_FLOOR else TarjiEarPulse.PITCH_FLOOR,
        )
    }

    val events: List<VoiceEvent> = ArrayList<VoiceEvent>().also { found ->
        var hop = 0
        while (hop < size) {
            val start = eventStart[hop]
            if (start < 0 || gain[hop] <= MIN_GAIN) { hop++; continue }
            val first = hop
            // Through its dying away, unless another begins.
            while (hop < size && gain[hop] > MIN_GAIN && (eventStart[hop] < 0 || eventStart[hop] == start)) hop++
            found += VoiceEvent(first, hop - 1, (originMs + start * hopMs).toFloat(), msAt(hop - 1))
        }
    }

    val contour: VoiceContour? = VoiceContour.of(pitchHz, rms, hopMs, originMs, voiced)

    private companion object {
        const val MIN_GAIN = 0.01f
    }
}

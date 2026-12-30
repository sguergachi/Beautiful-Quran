package com.beautifulquran.playback

/**
 * A recording's pitch, strength and change of colour, one row of [FIELDS] every [hopMs] (about
 * 20 ms), the first beginning at [originMs] on the player's clock, read by the
 * C engine (`qs_hops` in native/quiet): of a verse, in the pass that also finds
 * its pauses. The pitch is one path through the whole recording, which [Tarji]
 * cannot follow from its own hop-by-hop samples; it takes these in their place.
 */
class VoiceHops(val rows: FloatArray, val hopMs: Double, val originMs: Double) {
    val size: Int get() = rows.size / FIELDS

    /** The fields of a row, in quiet.h's order. */
    companion object {
        const val RMS = 0
        const val RMS_FRAME = 1
        const val PITCH_HZ = 2
        const val CLARITY = 3
        const val PITCH_LEAD = 4
        /** dB the sound's colour differs 60 ms either side: low on one vowel, high between two. */
        const val CHANGE = 5
        const val FIELDS = 6
    }
}

package com.beautifulquran.playback

/** Exact content duration represented by one decimated analysis hop. */
internal fun analysisHopContentMs(
    sourceSampleRate: Int,
    decimation: Int,
    hopSamples: Int,
): Double = hopSamples * decimation * 1_000.0 / sourceSampleRate

/** A real sink presentation timestamp, published on the audio thread. */
internal data class TarjiSinkPosition(val rendererMs: Double, val wallNanos: Long, val playing: Boolean = true) {
    fun at(wallNanos: Long, speed: Float, playing: Boolean): Double = rendererMs +
        // Media3 can sleep for half a large output buffer between sink reads.
        if (playing && this.playing) ((wallNanos - this.wallNanos) / 1e6).coerceAtLeast(0.0) * speed else 0.0
}

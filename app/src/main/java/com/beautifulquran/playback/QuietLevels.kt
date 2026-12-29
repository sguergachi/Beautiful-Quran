package com.beautifulquran.playback

import kotlinx.coroutines.asCoroutineDispatcher
import kotlin.math.roundToInt

/**
 * An MP3's loudness read straight from its coded spectrum, by the C engine
 * in `native/quiet` — no decoder, no PCM. The same engine runs offline
 * (`native/quiet`'s CLI and shared library), so pauses found here and in
 * the timing tools agree.
 *
 * Reading a verse costs a few milliseconds of one little core per minute of
 * recitation: Huffman-decoding the mid channel's spectrum up to [BAND_HZ]
 * and nothing more (no IMDCT, no synthesis). A full
 * MediaCodec decode does all of that for every sample, in another process.
 */
internal object QuietLevels {
    /** The speech band the energy is summed over: above it is sibilance and codec noise. */
    const val BAND_HZ = 4_000

    /** Samples per MP3 granule, in MPEG-1 and MPEG-2 alike. */
    private const val GRANULE = 576

    /** Where in its granule a level is heard (`QS_CENTRE` in quiet.h). */
    private const val CENTRE = 0.8

    /** False on the JVM (unit tests) or if the library could not load. */
    val available: Boolean by lazy { runCatching { System.loadLibrary("quiet") }.isSuccess }

    /**
     * One level per granule: [db] (relative, dB), [hopMs] apart, the first
     * heard at [originMs] on the player's (gapless) clock. [voice] is its pitch
     * and strength, when asked for.
     */
    class Levels(val db: FloatArray, val hopMs: Double, val originMs: Double, val voice: VoiceHops? = null) {
        val audioMs: Double get() = db.size * hopMs
    }

    /**
     * [mp3]'s first [length] bytes, read; null if no MP3 audio is there or the
     * engine is absent. [voice] also measures the voice, for about three times
     * the work: the same spectrum, carried on to a few thousand samples a second.
     */
    fun read(mp3: ByteArray, length: Int = mp3.size, voice: Boolean = false): Levels? {
        if (!available || length <= 0) return null
        // A granule takes at least 24 bytes (8 kbit/s at 8 kHz); 64 spare.
        val out = FloatArray(length / 24 + 64)
        val meta = IntArray(4)
        val hops = read(mp3, length, BAND_HZ, out, meta, voice)
        val rate = meta[0]
        val n = meta[2]
        if (n < 4 || rate <= 0) return null
        val hopMs = GRANULE * 1000.0 / rate
        val startMs = -meta[1] * 1000.0 / rate
        return Levels(out.copyOf(n), hopMs, CENTRE * hopMs + startMs,
            hops?.let { VoiceHops(it, meta[3] * 1000.0 / rate, startMs) })
    }

    /**
     * The voice in [samples], [hopSamples] of them every [hopMs]: what [read]
     * says of a verse, of a piece of one already decoded. Null without the engine.
     */
    fun measure(samples: FloatArray, hopSamples: Int, hopMs: Double): VoiceHops? =
        if (!available) null else hops(samples, (hopSamples * 1000 / hopMs).roundToInt(), hopSamples)?.let { VoiceHops(it, hopMs, 0.0) }

    /**
     * The one thread all of the engine's work runs on: background priority,
     * pinned to the phone's efficiency cores. A verse is a few milliseconds of
     * work, and a little core spends far less energy on it than a big one at
     * full clock: on a Pixel 10, unpinned, Measure battery read +1.2 A for it.
     */
    val dispatcher: kotlinx.coroutines.CoroutineDispatcher by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { work ->
            Thread({
                // Off a device there are no priorities or cores to choose; the work runs all the same.
                if (available) {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                    pinnedCores = runCatching { pinToEfficiencyCores() }.getOrDefault(0L)
                }
                work.run()
            }, "quiet")
        }.asCoroutineDispatcher()
    }

    /** The CPUs [dispatcher]'s thread is pinned to, as a bit mask; 0 if not pinned. */
    @Volatile var pinnedCores: Long = 0L
        private set

    @JvmStatic
    private external fun hops(samples: FloatArray, rate: Int, hop: Int): FloatArray?

    @JvmStatic
    private external fun pinToEfficiencyCores(): Long

    /** Fills [out] with granule levels and [meta] (quiet_jni.c); the voice's hops, if asked for. */
    @JvmStatic
    private external fun read(mp3: ByteArray, length: Int, bandHz: Int, out: FloatArray, meta: IntArray, voice: Boolean): FloatArray?
}

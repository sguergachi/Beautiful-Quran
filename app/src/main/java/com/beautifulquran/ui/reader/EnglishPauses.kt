package com.beautifulquran.ui.reader

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.domain.VerseLoudness
import com.beautifulquran.playback.QuietLevels
import kotlinx.coroutines.launch
import kotlin.math.log10

/**
 * Where the reciter actually stops, read from the verse's own audio.
 *
 * Word timings rarely mark a pause: 96% of timed word boundaries leave under
 * 20 ms between words, so a breath or a waqf sits inside the word before it,
 * and English ink paced from the timings keeps moving straight through it.
 * The Arabic shows the stop because tajweed pacing holds it; the English needs
 * to know where it is. A pause here is a stretch at least [VerseLoudness.MIN_MS] long whose
 * median-filtered loudness sits [VerseLoudness.QUIET_DB] under the verse's 95th percentile.
 * Against Hani ar-Rifai's measured quiet
 * (native/quiet/prototype/hani-measured-quiet.txt) it finds 26 of 27 pauses
 * on a 25-verse sample, starting a little earlier than the table (the voice's
 * decaying tail) — which is where the English should land.
 *
 * The loudness comes from [QuietLevels] alone, which reads it from the MP3's
 * coded spectrum without decoding: the mid channel under 4 kHz, what a
 * listener hears of both speakers. Against Hani's measured quiet it finds
 * 95% of 570 spans, where a full decode of the first channel found 89%
 * (native/quiet/README.md). Audio it cannot read has no pauses. The ۞
 * verses' openings, needed before their audio arrives, are read by the same
 * engine under these same rules ahead of time (tools/build_silence.py).
 *
 * The Arabic ink reads the same pinned pauses: its silence gate
 * ([com.beautifulquran.domain.VoiceGate]) stands still in them, so a word
 * starts washing when its sound starts (docs/TAJWEED_PACING.md).
 */
internal object EnglishPauses {
    private const val KEPT = 48
    private const val TAG = "EnglishPauses"

    /** Logcat breadcrumbs (`adb logcat -s EnglishPauses`); absent on the JVM. */
    private fun log(message: String) {
        runCatching { android.util.Log.d(TAG, message) }
    }

    /** The rules themselves, shared with the web: see [VerseLoudness]. */
    const val MARKED_BEFORE_MS = VerseLoudness.MARKED_BEFORE_MS
    const val MARKED_AFTER_MS = VerseLoudness.MARKED_AFTER_MS

    typealias Loudness = VerseLoudness

    /** [pcm]'s loudness ([hopSamples] per [hopMs] hop), on the media clock. Pure. */
    fun analyze(pcm: FloatArray, hopSamples: Int, hopMs: Double): Loudness {
        val hops = pcm.size / hopSamples.coerceAtLeast(1)
        val db = FloatArray(hops) { h ->
            var sum = 0.0
            for (i in h * hopSamples until (h + 1) * hopSamples) sum += pcm[i] * pcm[i]
            (10 * log10(sum / hopSamples + 1e-12)).toFloat()
        }
        return VerseLoudness.of(db, hopMs)
    }

    /** Granule levels read by [QuietLevels], under the same rules as [analyze]. Pure. */
    fun analyze(levels: QuietLevels.Levels): Loudness =
        VerseLoudness.of(levels.db, levels.hopMs, levels.originMs)

    /** Deep-quiet pauses in [pcm]. Pure. */
    fun detect(pcm: FloatArray, hopSamples: Int, hopMs: Double): List<AudibleSilence> =
        analyze(pcm, hopSamples, hopMs).pauses

    private val ready = object : LinkedHashMap<String, Loudness>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Loudness>?) = size > KEPT
    }
    private val pending = HashSet<String>()

    /** A verse's analysed loudness, if worked out yet. Any thread. */
    fun ready(url: String): Loudness? = synchronized(ready) { ready[url] }

    /**
     * Detection runs here, not in the caller's scope: the reader restarts its
     * request effect on every verse change, and cancelling a detection mid-way
     * left its url pending, so the relaunch skipped it and that verse played
     * with no pauses. Main thread.
     */
    private val scope by lazy {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    }

    /**
     * Main thread: work out [url]'s pauses in the background, once; returns at
     * once. [voice] has the same reading measure the voice, for a page whose
     * words' light will ask for it ([VerseReading]).
     */
    fun request(context: Context, url: String, voice: Boolean = false) {
        synchronized(ready) { if (ready.containsKey(url) || !pending.add(url)) return }
        val app = context.applicationContext
        scope.launch { detect(app, url, voice) }
    }

    private suspend fun detect(context: Context, url: String, voice: Boolean) {
        try {
            QuietMeter.sampleUrl = url
            val found = readRetrying(context, url, voice) ?: error("no MP3 audio the engine can read")
            synchronized(ready) { ready[url] = found }
            log("${url.substringAfterLast('/')}: ${found.pauses.joinToString { "${it.startMs}-${it.endMs}" }}")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failed: Throwable) {
            // No pauses known: the English keeps its timing-only clock.
            log("${url.substringAfterLast('/')}: ${failed.javaClass.simpleName} ${failed.message}")
        } finally {
            synchronized(ready) { pending.remove(url) }
        }
    }

    /** [read], again after each of [RETRY_MS] while the network fails: nothing else asks for a verse twice. */
    private suspend fun readRetrying(context: Context, url: String, voice: Boolean): Loudness? {
        for (wait in RETRY_MS) {
            try {
                return read(context, url, voice)
            } catch (offline: java.io.IOException) {
                log("${url.substringAfterLast('/')}: ${offline.message}, again in $wait ms")
                kotlinx.coroutines.delay(wait)
            }
        }
        return read(context, url, voice)
    }

    private val RETRY_MS = longArrayOf(1_000L, 3_000L, 8_000L)

    /** [url]'s loudness by [QuietLevels]; null if the engine is absent or its bytes hold no MP3 audio. */
    private suspend fun read(context: Context, url: String, voice: Boolean): Loudness? {
        val levels = VerseReading.of(context, url, voice) ?: return null
        return kotlinx.coroutines.withContext(QuietLevels.dispatcher) { analyze(levels) }
    }

    /**
     * The pauses a performance of one verse uses, fixed once its voice has
     * begun: a detection landing mid-verse would rebuild the clock and jump the
     * ink. Written by the reader's poll, read by the English renderers.
     */
    /**
     * [pauses] are fixed once the verse's voice begins: the Mushaf leaf's clock
     * is one audible-time run, so any later change would move its edge.
     * [ahead] adds pauses detected late that start after the word now being
     * said: Scroll's clock times each word on its own, so they reshape only
     * words still to come. (Starting play on a long verse must not lose all of
     * its pauses to a second of decoding.)
     */
    data class Pinned(val reciterId: Int, val surahId: Int, val ayah: Int, val generation: Long,
                      val pauses: List<AudibleSilence>, val locked: Boolean,
                      val ahead: List<AudibleSilence> = pauses,
                      /** Shallow quiet before the verse's jumps back ([Loudness.quietBeforeJump]): the rewind wash's only. */
                      val rewindQuiet: List<AudibleSilence> = emptyList())

    val pinned = mutableStateOf<Pinned?>(null)

    /**
     * Pauses for this poll of a verse. [nextWordMs] is where the next timed word
     * starts after [positionMs] (null past the last).
     */
    fun pin(reciterId: Int, surahId: Int, ayah: Int, generation: Long, url: String,
            positionMs: Long, voiceStartMs: Long, nextWordMs: Long? = null,
            /** Timed starts of words that follow a marked stop ([WaslByVoice.marksStop]). */
            stopBoundaries: List<Long> = emptyList(),
            /** The verse's jumps back, for [Pinned.rewindQuiet]. */
            jumpsBack: List<RepeatRewind.Jump> = emptyList()): List<AudibleSilence> {
        val current = pinned.value
        val same = current != null && current.reciterId == reciterId && current.surahId == surahId &&
            current.ayah == ayah && current.generation == generation
        val loudness = ready(url)
        val found = loudness?.let { merged(url, it, stopBoundaries) }
        val nearJumps = loudness?.let { rewindQuiet(url, it, jumpsBack) }
        val next = if (same && current.locked) {
            val from = maxOf(nextWordMs ?: Long.MAX_VALUE, positionMs + LATE_MARGIN_MS)
            val late = found.orEmpty().filter { it.startMs >= from && it !in current.ahead }
            // Never under a word being said: a rewind appearing mid-hold would fight its wash.
            val lateRewind = nearJumps.orEmpty().filter { it.startMs >= from && it !in current.rewindQuiet }
            if (late.isEmpty() && lateRewind.isEmpty()) return current.pauses
            current.copy(
                ahead = if (late.isEmpty()) current.ahead else (current.ahead + late).sortedBy { it.startMs },
                rewindQuiet = if (lateRewind.isEmpty()) current.rewindQuiet
                else (current.rewindQuiet + lateRewind).sortedBy { it.startMs },
            )
        } else Pinned(reciterId, surahId, ayah, generation, found.orEmpty(), positionMs >= voiceStartMs,
            rewindQuiet = nearJumps.orEmpty())
        if (next != current) {
            pinned.value = next
            log("pin $surahId:$ayah gen=$generation locked=${next.locked} " +
                "pauses=${next.pauses.size} ahead=${next.ahead.size} rewind=${next.rewindQuiet.size} " +
                "at=$positionMs voice=$voiceStartMs")
        }
        return next.pauses
    }

    private var mergedKey: Triple<String, EnglishPauses.Loudness, List<Long>>? = null
    private var mergedValue: List<AudibleSilence> = emptyList()

    /** [Loudness.pausesWith], once per verse and boundaries: the poll pins every frame. */
    private fun merged(url: String, loudness: Loudness, boundaries: List<Long>): List<AudibleSilence> {
        val key = mergedKey
        if (key != null && key.first == url && key.second === loudness && key.third == boundaries) return mergedValue
        return loudness.pausesWith(boundaries).also {
            mergedKey = Triple(url, loudness, boundaries)
            mergedValue = it
        }
    }

    private var rewindKey: Triple<String, EnglishPauses.Loudness, List<RepeatRewind.Jump>>? = null
    private var rewindValue: List<AudibleSilence> = emptyList()

    /** [Loudness.quietBeforeJump] for every jump, once per verse and timings. */
    private fun rewindQuiet(url: String, loudness: Loudness, jumps: List<RepeatRewind.Jump>): List<AudibleSilence> {
        if (jumps.isEmpty()) return emptyList()
        val key = rewindKey
        if (key != null && key.first == url && key.second === loudness && key.third == jumps) return rewindValue
        return jumps.flatMap(loudness::quietBeforeJump).distinct().sortedBy { it.startMs }.also {
            rewindKey = Triple(url, loudness, jumps)
            rewindValue = it
        }
    }

    /** The pauses fixed at this verse's first voice (Mushaf leaf). */
    fun pinnedFor(surahId: Int, ayah: Int): List<AudibleSilence> =
        pinned.value?.takeIf { it.surahId == surahId && it.ayah == ayah }?.pauses.orEmpty()

    /** Those plus any found late for words still to come (Scroll). */
    fun aheadFor(surahId: Int, ayah: Int): List<AudibleSilence> =
        pinned.value?.takeIf { it.surahId == surahId && it.ayah == ayah }?.ahead.orEmpty()

    /** Keeps the smoothing around the word being said untouched by a late rebuild. */
    private const val LATE_MARGIN_MS = 400L
}

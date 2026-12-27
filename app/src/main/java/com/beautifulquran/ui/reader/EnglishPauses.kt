package com.beautifulquran.ui.reader

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.playback.QuietLevels
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Where the reciter actually stops, read from the verse's own audio.
 *
 * Word timings rarely mark a pause: 96% of timed word boundaries leave under
 * 20 ms between words, so a breath or a waqf sits inside the word before it,
 * and English ink paced from the timings keeps moving straight through it.
 * The Arabic shows the stop because tajweed pacing holds it; the English needs
 * to know where it is. A pause here is a stretch at least [MIN_MS] long whose
 * median-filtered loudness sits [QUIET_DB] under the verse's 95th percentile.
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
    const val QUIET_DB = -20f
    const val MIN_MS = 180L
    private const val MEDIAN_MS = 70.0
    private const val BRIDGE_MS = 80L
    private const val KEPT = 48
    private const val TAG = "EnglishPauses"

    /** Logcat breadcrumbs (`adb logcat -s EnglishPauses`); absent on the JVM. */
    private fun log(message: String) {
        runCatching { android.util.Log.d(TAG, message) }
    }

    /**
     * At a word the Mushaf marks for a stop (ۖ ۗ ۚ ۘ ۛ, or the saktah ۜ),
     * a reciter's pause can be shallow: Alafasy's after رَبِّنَاۗ in 3:7 sits
     * only 15–19 dB under his voice. Next to a marked word a quiet of
     * [MARKED_DB] for [MARKED_MIN_MS] is a pause: at 3:7's four marked
     * boundaries he holds below −12 dB for 400–850 ms. The rule is applied
     * only at marked words because the same window around unmarked ones also
     * finds up to 440 ms (`tools/english_pause_probe.py verse`); a marked stop
     * he recites through can likewise yield a short (~200 ms) hold. Within
     * [MARKED_BEFORE_MS] before the next word's timed start to
     * [MARKED_AFTER_MS] after it.
     */
    const val MARKED_DB = -12f
    const val MARKED_MIN_MS = 150L
    const val MARKED_BEFORE_MS = 600L
    const val MARKED_AFTER_MS = 800L

    /**
     * Before a reciter goes back to repeat, the breath is often short or
     * shallow: across 246 sampled jumps back over 8 reciters, the deep rule
     * found it at only 6 of 35 of Maher Al-Muaiqly's and 6 of 30 of Ahmed
     * Al-Ajmi's (60% overall); a quiet of [REWIND_DB] for [REWIND_MIN_MS] just
     * before the jump finds 91%. Like [MARKED_DB] it is looked for only at
     * such a boundary, starting from [REWIND_LOOK_BACK_MS] before it (never
     * before the held word) to [REWIND_LOOK_AFTER_MS] after, and only the
     * rewind wash reads it: English holds stay on the deep rule. A quiet is
     * followed to the target's timed end, or [REWIND_RETURN_MS] past the jump, to where the voice
     * really comes back, which is where the rewind lands: the timed jump can
     * fall early inside the silence.
     */
    const val REWIND_DB = -12f
    const val REWIND_MIN_MS = 120L
    const val REWIND_LOOK_BACK_MS = 1_500L
    const val REWIND_LOOK_AFTER_MS = 300L
    const val REWIND_RETURN_MS = 1_500L

    /**
     * [REWIND_DB] is crossed while a held word is still trailing off: at once
     * in Al-Afasy's 2:17, but 120 ms before the voice is gone in his 2:23, and
     * 100 ms or more in one of his rewinds in six. The quiet begins once the
     * level is within this of the quiet's own middle level (so half of it at
     * least is always left), never asking for more than [QUIET_DB], less the
     * last [REWIND_TAIL_MS] of the trailing off: the ear takes the voice to have
     * stopped as it falls, and waiting out the whole tail read as a late start.
     */
    const val REWIND_SETTLE_DB = 4f
    const val REWIND_TAIL_MS = 150L

    /** Waqf signs a reciter may stop at; ۙ (U+06D9) forbids a stop and is not one. */
    fun marksStop(arabic: String): Boolean = arabic.any { it in "\u06D6\u06D7\u06D8\u06DA\u06DB\u06DC" }

    /**
     * Where the words after a marked stop ([marksStop]) are first timed to begin:
     * a reciter's pause there can be shallow, so it is looked for there. Pure.
     */
    fun stopBoundaries(words: List<Word>, segments: List<Segment>): List<Long> {
        var highWater = Int.MIN_VALUE
        val firstStart = HashMap<Int, Long>()
        for (s in segments) if (s.position > highWater) { highWater = s.position; firstStart[s.position] = s.startMs }
        return words.zipWithNext().mapNotNull { (word, next) ->
            if (marksStop(word.arabic)) firstStart[next.position] else null
        }
    }

    /**
     * A verse's loudness, median-filtered, in dB relative to its 95th
     * percentile, per [hopMs] hop; hop 0 is heard at [originMs].
     */
    class Loudness(val hopMs: Double, private val db: FloatArray, private val originMs: Double = 0.0) {
        private fun at(hop: Int): Long = (originMs + hop * hopMs).toLong().coerceAtLeast(0L)
        private fun hopAt(ms: Long): Int = ((ms - originMs) / hopMs).toInt()

        private fun runs(threshold: Float, from: Int, to: Int): List<LongArray> {
            val out = ArrayList<LongArray>()
            var h = from
            while (h < to) {
                if (db[h] < threshold) {
                    val start = h
                    while (h < to && db[h] < threshold) h++
                    val a = at(start)
                    val b = at(h)
                    val last = out.lastOrNull()
                    if (last != null && a - last[1] <= BRIDGE_MS) last[1] = b else out += longArrayOf(a, b)
                } else h++
            }
            return out
        }

        /** Deep quiet anywhere: a breath the timings call voiced. */
        val pauses: List<AudibleSilence> by lazy {
            runs(QUIET_DB, 0, db.size).filter { it[1] - it[0] >= MIN_MS }.map { AudibleSilence(it[0], it[1]) }
        }

        /** The longest shallow quiet around a marked stop whose next word starts at [boundaryMs]. */
        fun pauseNear(boundaryMs: Long): AudibleSilence? {
            val from = hopAt(boundaryMs - MARKED_BEFORE_MS).coerceIn(0, db.size)
            val to = hopAt(boundaryMs + MARKED_AFTER_MS).coerceIn(from, db.size)
            return runs(MARKED_DB, from, to).filter { it[1] - it[0] >= MARKED_MIN_MS }
                .maxByOrNull { it[1] - it[0] }?.let { AudibleSilence(it[0], it[1]) }
        }

        /**
         * Shallow quiet before a jump back (see [REWIND_DB]), for the rewind
         * wash; where none lies at the timed mark, the breath a little way off
         * it, if there is one ([RepeatRewind.breathOffMark]).
         */
        fun quietBeforeJump(jump: RepeatRewind.Jump): List<AudibleSilence> {
            val from = hopAt(maxOf(jump.heldStartMs, jump.jumpMs - REWIND_LOOK_BACK_MS)).coerceIn(0, db.size)
            val to = hopAt(maxOf(jump.jumpMs + REWIND_RETURN_MS, jump.targetEndMs)).coerceIn(from, db.size)
            val near = runs(REWIND_DB, from, to)
                .filter { it[0] <= jump.jumpMs + REWIND_LOOK_AFTER_MS && it[1] - it[0] >= REWIND_MIN_MS }
                .map { AudibleSilence(settled(it[0], it[1], jump.jumpMs + REWIND_LOOK_AFTER_MS - 1), it[1]) }
            if (near.any { RepeatRewind.atMark(jump.heldStartMs, jump.jumpMs, jump.targetEndMs, it.startMs..it.endMs) }) return near
            val span = runs(REWIND_DB, hopAt(jump.heldStartMs).coerceIn(0, db.size), to).map { it[0]..it[1] }
            val off = RepeatRewind.breathOffMark(jump.heldStartMs, jump.jumpMs, jump.targetEndMs, span) ?: return near
            // Its trailing off keeps the quiet itself long enough to be found again.
            val start = minOf(settled(off.first, off.last, Long.MAX_VALUE), off.last - RepeatRewind.OFF_MARK_BREATH_MS)
            return near.filter { it.endMs < start } + AudibleSilence(maxOf(start, off.first), off.last)
        }

        /**
         * Where the quiet [startMs]..[endMs] has all but stopped trailing off
         * ([REWIND_SETTLE_DB]), no later than [latestMs].
         */
        private fun settled(startMs: Long, endMs: Long, latestMs: Long): Long {
            // One past the first: a hop's time is rounded down, so [hopAt] may name the one before.
            val from = (hopAt(startMs) + 1).coerceIn(0, db.size)
            val to = hopAt(endMs).coerceIn(from, db.size)
            if (to - from < 2) return startMs
            val middle = db.copyOfRange(from, to).also { it.sort() }[(to - from) / 2]
            val gone = (middle + REWIND_SETTLE_DB).coerceIn(QUIET_DB, REWIND_DB)
            var h = from
            while (h < to && db[h] >= gone) h++
            if (h == from) return startMs
            return minOf(at(h) - REWIND_TAIL_MS, latestMs).coerceAtLeast(startMs)
        }

        /** Every pause for a verse whose marked stops lead into words timed at [stopBoundaries]. */
        fun pausesWith(stopBoundaries: List<Long>): List<AudibleSilence> {
            val all = (pauses + stopBoundaries.mapNotNull(::pauseNear)).sortedBy { it.startMs }
            val merged = ArrayList<AudibleSilence>()
            for (p in all) {
                val last = merged.lastOrNull()
                if (last != null && p.startMs <= last.endMs) {
                    merged[merged.lastIndex] = AudibleSilence(last.startMs, maxOf(last.endMs, p.endMs))
                } else merged += p
            }
            return merged
        }
    }

    /** [pcm]'s loudness ([hopSamples] per [hopMs] hop), on the media clock. Pure. */
    fun analyze(pcm: FloatArray, hopSamples: Int, hopMs: Double): Loudness {
        val hops = pcm.size / hopSamples.coerceAtLeast(1)
        if (hops < 4) return Loudness(hopMs, FloatArray(0))
        val db = FloatArray(hops) { h ->
            var sum = 0.0
            for (i in h * hopSamples until (h + 1) * hopSamples) sum += pcm[i] * pcm[i]
            (10 * log10(sum / hopSamples + 1e-12)).toFloat()
        }
        return smooth(db, hopMs, 0.0)
    }

    /** Granule levels read by [QuietLevels], under the same rules as [analyze]. Pure. */
    fun analyze(levels: QuietLevels.Levels): Loudness =
        if (levels.db.size < 4) Loudness(levels.hopMs, FloatArray(0), levels.originMs)
        else smooth(levels.db, levels.hopMs, levels.originMs)

    /** Median-filters [db] over [MEDIAN_MS] and puts it relative to its 95th percentile. */
    private fun smooth(db: FloatArray, hopMs: Double, originMs: Double): Loudness {
        val hops = db.size
        val half = maxOf(1, (MEDIAN_MS / hopMs / 2).toInt())
        val window = FloatArray(2 * half + 1)
        val reference = db.sortedArray()[((hops - 1) * 0.95).toInt()]
        val smooth = FloatArray(hops) { h ->
            for (k in window.indices) window[k] = db[(h - half + k).coerceIn(0, hops - 1)]
            window.sort()
            window[half] - reference
        }
        return Loudness(hopMs, smooth, originMs)
    }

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

    /** Main thread: work out [url]'s pauses in the background, once; returns at once. */
    fun request(context: Context, url: String) {
        synchronized(ready) { if (ready.containsKey(url) || !pending.add(url)) return }
        val app = context.applicationContext
        scope.launch { detect(app, url) }
    }

    private suspend fun detect(context: Context, url: String) {
        try {
            QuietMeter.sampleUrl = url
            val found = readRetrying(context, url) ?: error("no MP3 audio the engine can read")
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
    private suspend fun readRetrying(context: Context, url: String): Loudness? {
        for (wait in RETRY_MS) {
            try {
                return read(context, url)
            } catch (offline: java.io.IOException) {
                log("${url.substringAfterLast('/')}: ${offline.message}, again in $wait ms")
                kotlinx.coroutines.delay(wait)
            }
        }
        return read(context, url)
    }

    private val RETRY_MS = longArrayOf(1_000L, 3_000L, 8_000L)

    /** [url]'s loudness by [QuietLevels]; null if the engine is absent or its bytes hold no MP3 audio. */
    private suspend fun read(context: Context, url: String): Loudness? {
        // Off the main thread: the first look loads the library.
        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (!QuietLevels.available) null else TarjiVersePulse.verseBytes(context, url)
        } ?: return null
        return kotlinx.coroutines.withContext(QuietLevels.dispatcher) {
            QuietMeter.timed(native = true) {
                val levels = QuietLevels.read(bytes) ?: return@timed null to 0.0
                analyze(levels) to levels.audioMs
            }
        }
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
            /** Timed starts of words that follow a marked stop ([marksStop]). */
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

package com.beautifulquran.ui.reader

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Segment
import com.beautifulquran.playback.NowPlaying
import com.beautifulquran.playback.Tarji
import com.beautifulquran.playback.TarjiDetectorMode
import com.beautifulquran.playback.TarjiDramaWeights
import com.beautifulquran.playback.TarjiExperimentalDetector
import com.beautifulquran.playback.TarjiFrame
import com.beautifulquran.playback.TarjiLabTrim
import com.beautifulquran.playback.TarjiRecordingDetector
import com.beautifulquran.playback.TarjiVoiceReference
import com.beautifulquran.playback.VerseVoice
import com.beautifulquran.playback.VoiceEvent
import com.beautifulquran.playback.VoiceHops
import com.beautifulquran.tarjilab.TarjiLabKnobs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * What a verse's voice will do to its words, worked out before it is played:
 * the detector's rules over the verse's own recording, already measured hop by
 * hop by the C engine ([VerseReading]). The words' light is read from the
 * answer ([light]); the Ink Lab also draws each candidate's pulse under it.
 */
internal object TarjiVersePulse {

    /** One word's share of the verse on the media-item clock. */
    class Window(val startMs: Double, val endMs: Double)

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

    /** Plain samples, measured by [Tarji] itself: the checks' recordings. */
    class Decoded(val pcm: FloatArray, val hopSamples: Int, override val hopMs: Double) : Heard {
        private val scratch = FloatArray(hopSamples)
        override val hops get() = pcm.size / hopSamples
        override val originMs get() = 0.0
        override fun feed(detector: Tarji, hop: Int) {
            detector.hopSamples = hopSamples
            pcm.copyInto(scratch, 0, hop * hopSamples, (hop + 1) * hopSamples)
            detector.onSamples8k(scratch)
        }
    }

    /** A verse's voice, and for a whole verse the bar it sets for drama. */
    class Judged(val voice: VerseVoice, val reference: TarjiVoiceReference?)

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
            if (hop and 63 == 0 && !wanted()) throw kotlinx.coroutines.CancellationException("retuned")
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
        return Judged(VerseVoice(heard.hopMs, heard.originMs, rms, pitch, lead, voiced, r?.rate ?: rate,
            r?.amplitude ?: amplitude, r?.gain ?: gain, r?.eventStart ?: start), r?.reference)
    }

    /**
     * The pulse across each of [windows], one value per analysis hop (−1..1):
     * the detector's pulse times its gain — the very quantity the Tarjīʿ Lab
     * draws in green as the reader's output (`tarjiAcceptedPulseWave`), so a
     * word's line and its lab graph are one picture. Windows may overlap. Pure.
     */
    fun lines(
        audio: Heard,
        knobs: TarjiLabKnobs,
        windows: List<Window>,
        mode: TarjiDetectorMode = TarjiDetectorMode.Current,
        reciterId: Int = 0,
        wanted: () -> Boolean = { true },
    ): List<FloatArray> = judge(audio, knobs, mode, reciterId, wanted).voice.lines(windows, audio.hopMs)

    private fun VerseVoice.lines(windows: List<Window>, hopMs: Double): List<FloatArray> = windows.map { window ->
        FloatArray(((window.endMs - window.startMs) / hopMs).toInt().coerceAtLeast(2)).also { line ->
            for (hop in 0 until size) {
                val ms = msAt(hop).toDouble()
                if (ms < window.startMs || ms >= window.endMs) continue
                line[((ms - window.startMs) / hopMs).toInt().coerceIn(0, line.lastIndex)] =
                    (pulse[hop] * gain[hop]).coerceIn(-1f, 1f)
            }
        }
    }

    /** A verse's voice shared out among the words it is said in. */
    class VerseLight(val voice: VerseVoice, sayings: List<Segment>) {
        private val sayings = sayings.sortedBy { it.startMs }
        private val given = eventsOf(voice, this.sayings.map { it.startMs.toFloat()..it.endMs.toFloat() })

        /** The trembles that are word [position]'s, in the saying of it nearest [startMs]. */
        fun eventsOf(position: Int, startMs: Float): List<VoiceEvent> =
            sayings.indices.filter { sayings[it].position == position }
                .minByOrNull { kotlin.math.abs(sayings[it].startMs - startMs) }?.let(given::get).orEmpty()
    }

    /**
     * Each word's window: the span the Tarjīʿ Lab shows for the word
     * ([TarjiLabTrim.wordSpanMs] with the lab's lead and tail), kept inside
     * the audio.
     */
    fun windows(ayah: Ayah, segments: List<Segment>, audioMs: Double): Map<Int, Window> {
        val out = LinkedHashMap<Int, Window>()
        for (word in ayah.words) {
            if (segments.none { it.position == word.position }) continue
            val span = TarjiLabTrim.wordSpanMs(
                segments, word.position, TarjiLabTrim.WORD_LEAD_MS, TarjiLabTrim.WORD_TAIL_MS,
            ) ?: continue
            val start = span.first.toDouble().coerceAtLeast(0.0)
            val end = span.last.toDouble().coerceAtMost(audioMs)
            if (end - start >= 40.0) out[word.position] = Window(start, end)
        }
        return out
    }

    // ── On the device ────────────────────────────────────────────────────

    /** For the lab's readout: verses being worked out now, and what the last failure said. */
    var working by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    var lastFailure by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set
    /** The last verse worked out, in a line: enough to tell a flat line from a wrong one. */
    var lastReport by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set

    enum class Outcome { Done, Failed }

    private data class Key(val reciter: Int, val surah: Int, val ayah: Int, val url: String,
                           val mode: TarjiDetectorMode, val knobs: TarjiLabKnobs,
                           val version: Int = 1)
    private data class ChapterKey(val reciter: Int, val surah: Int)
    private class Result(val key: Key, val lines: Map<Int, FloatArray>, val windows: Map<Int, Window>, val light: VerseLight)

    // Main thread only. A verse is read once and kept ([VerseReading]):
    // retuning the detector reruns only its rules, a fraction of the work.
    private val results = lru<Key, Result>(RESULTS_KEPT)

    /** The verses now known, newest last, for words to find their light in as they are said. */
    private val lights = androidx.compose.runtime.mutableStateMapOf<NowPlaying, VerseLight>()
    private val lit = ArrayDeque<NowPlaying>()

    /** [verse]'s voice, once its recording has been read. Snapshot state: who asks early hears when it is. */
    fun light(verse: NowPlaying): VerseLight? = lights[verse]
    private val timings = lru<ChapterKey, Map<Int, List<Segment>>>(4)

    private fun <K, V> lru(limit: Int) = object : LinkedHashMap<K, V>(limit, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?) = size > limit
    }

    private val references = lru<String, com.beautifulquran.playback.TarjiVoiceReference>(RESULTS_KEPT)

    /**
     * The bar a whole verse sets for the Recording method's drama: what the
     * Tarjīʿ Lab, which holds only part of the verse, must judge against so
     * its graph and the reader's agree. Main thread; null if the verse's
     * audio cannot be had.
     */
    suspend fun recordingReference(
        context: Context,
        reciter: com.beautifulquran.data.model.Reciter,
        surahId: Int,
        ayah: Int,
        knobs: TarjiLabKnobs,
    ): com.beautifulquran.playback.TarjiVoiceReference? {
        val url = reciter.audioUrl(surahId, ayah)
        val key = "$url|${knobs.copy(glintBrightness = 1f)}"
        references[key]?.let { return it }
        val voice = try {
            VerseReading.of(context, url, voice = true)?.voice
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failed: Throwable) {
            null
        } ?: return null
        val reference = withContext(Dispatchers.Default) {
            val job = coroutineContext[Job]
            judge(Measured(voice), knobs.copy(glintBrightness = 1f), TarjiDetectorMode.Recording, reciter.id) {
                job?.isActive != false
            }.reference
        } ?: return null
        references[key] = reference
        return reference
    }

    /**
     * Works out [ayah]'s lines and hands them to the words' traces. Main
     * thread; suspends, and is meant to be cancelled when the verse leaves the
     * screen or the detector is retuned — a dial being dragged asks for a new
     * answer every frame, and only the last one is wanted.
     */
    suspend fun compute(context: Context, ayah: Ayah): Outcome {
        // The verse's reciter and timings come from the app's own stores, the
        // same the reader loads from. They once came through whichever reader
        // screen was made last, and a second screen left every line unanswered.
        val name = "${ayah.surahId}:${ayah.number}"
        val quran = context.applicationContext as? com.beautifulquran.QuranApp
            ?: return failed("$name no app")
        val reciterId = quran.settings.settings.value.reciterId
        val reciters = quran.repository.reciters()
        val reciter = reciters.firstOrNull { it.id == reciterId } ?: reciters.firstOrNull()
            ?: return failed("$name no reciter")
        return compute(ayah, reciter, { quran.repository.timings(reciter.id, ayah.surahId) }, {
                VerseReading.of(quran, reciter.audioUrl(ayah.surahId, ayah.number), voice = true)?.voice
                    ?.let(::Measured) ?: error("no MP3 audio the engine can read")
            }, { reciter.id == quran.settings.settings.value.reciterId })
    }

    /** The production computation with its timing/audio boundaries explicit for JVM regression checks. */
    internal suspend fun compute(
        ayah: Ayah,
        reciter: Reciter,
        readTimings: suspend () -> Map<Int, List<Segment>>,
        readAudio: suspend () -> Heard,
        wanted: () -> Boolean = { true },
    ): Outcome {
        if (!wanted()) throw kotlinx.coroutines.CancellationException("retuned")
        val name = "${ayah.surahId}:${ayah.number}"
        InkEngine.clearTarjiTraces(ayah.surahId, ayah.number)
        val chapter = timings.getOrPut(ChapterKey(reciter.id, ayah.surahId)) { readTimings() }
        if (!wanted()) throw kotlinx.coroutines.CancellationException("retuned")
        val segments = chapter[ayah.number].orEmpty()
        if (segments.isEmpty()) return failed("$name has no word timings for ${reciter.name}")
        val url = reciter.audioUrl(ayah.surahId, ayah.number)
        val tuning = InkEngine.tuning
        val knobs = detectorKnobs(tuning)
        val mode = InkEngine.tarjiDetectorMode
        val key = Key(reciter.id, ayah.surahId, ayah.number, url, mode, knobs)
        fun checkCurrent() {
            if (!wanted() || mode != InkEngine.tarjiDetectorMode ||
                knobs != detectorKnobs(InkEngine.tuning)) throw kotlinx.coroutines.CancellationException("retuned")
        }
        checkCurrent()
        results[key]?.let { apply(ayah, it); return Outcome.Done }
        working++
        try {
            val heard = readAudio()
            checkCurrent()
            // On the engine's own efficiency core: a verse is a few milliseconds, and never waited for.
            val result = withContext(com.beautifulquran.playback.QuietLevels.dispatcher) {
                val job = coroutineContext[Job]
                val windows = windows(ayah, segments, heard.audioMs)
                val voice = judge(heard, knobs, mode, reciter.id) { job?.isActive != false && wanted() }.voice
                Result(key, windows.keys.zip(voice.lines(windows.values.toList(), heard.hopMs)).toMap(), windows,
                    VerseLight(voice, segments))
            }
            checkCurrent()
            results[key] = result
            apply(ayah, result)
            val strongest = result.lines.maxByOrNull { (_, line) -> line.maxOfOrNull { kotlin.math.abs(it) } ?: 0f }
            lastReport = "$name ${reciter.name}: " +
                "%.1f s of audio, ".format(heard.audioMs / 1000.0) +
                "${segments.size} timings, ${result.lines.size} lines" +
                (strongest?.let { (position, line) ->
                    ", strongest %.2f on word $position".format(line.maxOfOrNull { kotlin.math.abs(it) } ?: 0f)
                } ?: "")
            lastFailure = null
            return Outcome.Done
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failed: Throwable) {
            checkCurrent()
            return failed("$name ${failed.javaClass.simpleName}: ${failed.message}")
        } finally {
            working--
        }
    }

    private fun failed(why: String): Outcome {
        lastFailure = why
        return Outcome.Failed
    }

    /** The detector's own settings: what a verse's lines depend on, and nothing the paint does. */
    fun detectorKnobs(tuning: InkEngine.Tuning): TarjiLabKnobs =
        TarjiLabKnobs.fromTuning(tuning).copy(glintBrightness = 1f)

    private fun apply(ayah: Ayah, result: Result) {
        val verse = NowPlaying(ayah.surahId, ayah.number, result.key.reciter)
        lit.remove(verse)
        lit.addLast(verse)
        lights[verse] = result.light
        while (lit.size > LIT_KEPT) lights.remove(lit.removeFirst())
        for (word in ayah.words) {
            val line = result.lines[word.position] ?: continue
            val window = result.windows.getValue(word.position)
            InkEngine.tarjiTrace(ayah.surahId, ayah.number, word.position).set(line, window.startMs.toFloat(), (window.endMs - window.startMs).toFloat())
        }
    }

    private const val LIT_KEPT = 24
    private const val RESULTS_KEPT = 160

}

/**
 * Has the verse under the voice ([active]) judged, for its words' light, and
 * while the Ink Lab marks candidates every verse on the page, for their lines;
 * again when the detector is retuned. Every reader that builds ink motions for
 * a verse calls it.
 */
@androidx.compose.runtime.Composable
internal fun RequestTarjiPulseLines(ayah: Ayah, active: Boolean = false) {
    val mode = InkEngine.tarjiDetectorMode
    // Paper's ink has no light for the voice to move.
    val lit = active && com.beautifulquran.ui.theme.LocalQuranAccents.current.glintInk != null
    if (!InkEngine.tarjiMarkCandidates && !lit) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val tuning = InkEngine.tuning
    // Only what the detector reads: a paint dial must not redo the verse.
    val knobs = TarjiVersePulse.detectorKnobs(tuning)
    val app = context.applicationContext as? com.beautifulquran.QuranApp
    val reciterId = app?.settings?.settings?.collectAsState()?.value?.reciterId
    androidx.compose.runtime.LaunchedEffect(ayah, knobs, reciterId, mode) {
        InkEngine.clearTarjiTraces(ayah.surahId, ayah.number)
        // A dial being dragged changes the key every frame; wait for it to
        // rest before doing anything, and let the restart cancel the rest.
        kotlinx.coroutines.delay(150)
        var failures = 0
        while (true) {
            when (TarjiVersePulse.compute(context, ayah)) {
                TarjiVersePulse.Outcome.Done -> return@LaunchedEffect
                TarjiVersePulse.Outcome.Failed -> if (++failures >= 3) return@LaunchedEffect
            }
            kotlinx.coroutines.delay(750)
        }
    }
}

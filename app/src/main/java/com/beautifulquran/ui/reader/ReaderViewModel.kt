package com.beautifulquran.ui.reader

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.beautifulquran.data.BookmarkRepository
import com.beautifulquran.data.AnnotationRepository
import com.beautifulquran.data.EducationMoment
import com.beautifulquran.data.QuranRepository
import com.beautifulquran.DevProfiling
import com.beautifulquran.data.EnglishBookCache
import com.beautifulquran.data.englishBookContentKey
import com.beautifulquran.data.QuranDatabase
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.SettingsRepository
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.domain.BASMALAH_PLAYLIST_AYAH
import com.beautifulquran.domain.HighlightCalibration
import com.beautifulquran.domain.HighlightPlaybackSample
import com.beautifulquran.domain.HighlightEngineVersion
import com.beautifulquran.domain.HighlightItem
import com.beautifulquran.domain.HighlightSyncState
import com.beautifulquran.domain.HighlightObservation
import com.beautifulquran.domain.HighlightSession
import com.beautifulquran.domain.HighlightTimingContext
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.VerseJoins
import com.beautifulquran.domain.firstWordHighlightMs
import com.beautifulquran.domain.isHizbStop
import com.beautifulquran.domain.openingWashStartMs
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.domain.EnglishBook
import com.beautifulquran.domain.MushafCatalog
import com.beautifulquran.data.EnglishLeafText
import com.beautifulquran.domain.EnglishLeafRuler
import com.beautifulquran.domain.buildEnglishBookByLayout
import com.beautifulquran.domain.buildEnglishBook
import com.beautifulquran.domain.quranWordKey
import com.beautifulquran.domain.OutputLatency
import com.beautifulquran.domain.ReciterSync
import com.beautifulquran.domain.SURAH_FATIHA
import com.beautifulquran.domain.surahOpensWithBasmalahPreface
import com.beautifulquran.playback.NowPlaying
import com.beautifulquran.playback.PlayerController
import com.beautifulquran.playback.PlayerUiState
import com.beautifulquran.playback.chapterAfter
import com.beautifulquran.playback.verseGapFollows
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The word currently being recited: ayah number + 1-based word position.
 * [durationMs] is how long the reciter dwells on it (at 1× speed) and paces
 * the letter-by-letter fade. [isRepeat] is true when the reciter is re-reciting
 * a word from an earlier pass (drives the orange fade); [highWater] is the
 * furthest word reached in the ayah, so words already recited hold their ink
 * instead of dimming when the recitation jumps backward for a repeat. */
data class ActiveWord(
    val ayah: Int,
    val wordPosition: Int,
    /** Start on the media-item timing clock, used for acoustic event ownership. */
    val startMs: Long = 0L,
    val durationMs: Long,
    /** Voiced span of the word (segment end − start), without the karaoke
     * hold across the gap to the next word. Tajweed pacing distributes the
     * letters over this share of [durationMs] and rests for the remainder. */
    val spokenMs: Long = durationMs,
    /** On a verse's last word, how far the ink clock leads the voice: [durationMs]
     * and [spokenMs] run this much past the timing, so the word is held until the
     * voice ends rather than the ink. 0 on every other word. */
    val inkLeadMs: Long = 0L,
    /** Next timing owner, including a repeat backtrack; null at ayah end. */
    val nextWordPosition: Int? = null,
    /** [nextWordPosition]'s karaoke hold at 1x, for a short next word's ink lead-in. */
    val nextDurationMs: Long? = null,
    val isRepeat: Boolean = false,
    val highWater: Int = wordPosition,
    /** First word of the active repeat chain: while repeating, words
     * [repeatStart]..[wordPosition] all hold the orange fade until the chain
     * completes. Equals [wordPosition] when not repeating. */
    val repeatStart: Int = wordPosition,
    /**
     * Bumps on a genuine backward seek so the ink wash restarts even when the
     * same word stays Active (tap the current word to play it from the start).
     */
    val activation: Long = 0L,
    /**
     * True while this is an optimistic word-seek seed (tap or midpoint skip),
     * before the 33 ms poll acknowledges it.
     * Releasing a mushaf tap-hold on this value drops the waiting cover
     * before Media3 owns the leaf and disposes the captured wash.
     */
    val fromTap: Boolean = false,
    /** Explicit word-seek origin, retained through this playback generation's buffering. */
    val tapStartPosition: Int? = null,
    /** Media3's generation, retained when a tap pins [activation] for the wash. */
    val playbackActivation: Long = activation,
    val reciterId: Int? = null,
    /**
     * The verse is over and its pause is running ([PreparedTimings.closingInfo]):
     * this word is kept only to say where the page is. Every word is read, none
     * is Active, so the wet glint and a repeat's orange dry as they do when the
     * voice moves on to another word.
     */
    val finished: Boolean = false,
    /**
     * On the verse's last word, its Arabic when the reciter joins it to the next
     * verse and that verse plays on at once ([VerseJoins.runsOn]); null at a stop
     * and on every other word. The word is then no waqf, and the next verse's
     * first letter may bloom over its tail ([VerseArrival]).
     */
    val runsOnFrom: String? = null,
    /**
     * With [runsOnFrom], the last of this verse's file: the held sound the two
     * words meet on ([VerseJoins.Join.metMs]), which is the next verse's first
     * letter being said. This word ends where it begins ([finished] from there
     * on) and that letter is inked over it. Null where it is too short to see.
     */
    val meetingMs: LongRange? = null,
    /** This performance began by the voice playing on from the verse before ([HighlightPlaybackSample.playedOn]). */
    val playedOn: Boolean = false,
)

/** The verse's last word as the voice carries it on: its Arabic, and the sound tajweed holds into the next verse ([VerseJoins.Join.metMs]). */
internal data class RunsOn(val from: String, val metMs: LongRange? = null)

/**
 * One tick of the basmalah lead-in's wash, read for both renderings of it: the
 * Naskh calligraphy and the English leaf's prose line. They differ only in the
 * two claims about Arabic letterforms — artwork word bands and tajweed pacing —
 * which the prose line has no letters to carry.
 */
private data class BasmalahInk(val calligraphy: Float, val prose: Float)

/** Reuses the immutable UI snapshot while the 33 ms poll stays in one word. */
/**
 * The reader's ink calibration for [reciterId]: the Ink Lab output lag, plus the
 * word lead, the reciter's source-clock advance ([ReciterSync]), the lead on
 * every output but Bluetooth ([OutputLatency.routeLeadMs]) and, in English
 * reading, the English lead. The reader and the Timings Lab both take it from
 * here so the Lab previews exactly the ink the page draws.
 */
internal fun readerHighlightCalibration(
    reciterId: Int,
    readingMode: ReadingMode,
    smoothCorrections: Boolean = true,
    bluetoothOutput: Boolean = com.beautifulquran.playback.AudioOutputRoutes.routedBluetooth,
): HighlightCalibration =
    HighlightCalibration(
        outputLagWallMs = InkEngine.outputLatencyOverrideMs?.toLong()?.coerceAtLeast(0L) ?: 0L,
        wordLeadMs = InkEngine.highlightLeadMs.toLong().coerceAtLeast(0L) +
            ReciterSync.highlightAdvanceMs(reciterId) + OutputLatency.routeLeadMs(bluetoothOutput) +
            englishInkLeadMs(readingMode),
        smoothCorrections = smoothCorrections,
        openingFadeMs = InkEngine.tuning.openingFadeMs.toLong().coerceAtLeast(0L),
    )

/**
 * How much longer than its timing a verse's last word is held, so it ends with
 * the voice ([ActiveWord.inkLeadMs]): everything [readerHighlightCalibration]
 * runs ahead by, but for the reciter's clock advance, which is a correction and
 * not a lead. English keeps its own verse clock. Never more than [reachedMs],
 * what the clock has built up by then ([HighlightCalibration.closingLeadMs]).
 */
internal fun closingInkLeadMs(readingMode: ReadingMode, reciterId: Int, reachedMs: Long = Long.MAX_VALUE): Long =
    if (readingMode == ReadingMode.ENGLISH_ONLY || !InkEngine.tuning.waqfByVoice) 0L
    else (readerHighlightCalibration(reciterId, readingMode).wordLeadMs - ReciterSync.highlightAdvanceMs(reciterId))
        .coerceAtMost(reachedMs).coerceAtLeast(0L)

/** A reciter choice overtaking a suspended chapter read must replace both the voice and its marks. */
internal suspend fun <T> readStableTimingSelection(reciterId: () -> Int, read: suspend (Int) -> T): Pair<Int, T> {
    while (true) {
        val selected = reciterId()
        val rows = read(selected)
        if (selected == reciterId()) return selected to rows
    }
}

/** The word lit at [observation], a verse's last held through [leadMs] ([closingInkLeadMs]).
 * Shared by the reader and the Timings Lab, so an end mark is judged on the page's own ink. */
internal fun litWithLead(
    observation: HighlightObservation,
    timings: HighlightEngine.PreparedTimings,
    leadMs: Long,
): HighlightEngine.ActiveInfo? =
    observation.visibleActive ?: timings.activeInfo(observation.visiblePositionMs, leadMs)

/** English reading (Scroll or leaf) runs its ink [InkEngine.Tuning.englishLeadMs] ahead of the voice. */
internal fun englishInkLeadMs(readingMode: ReadingMode): Long =
    if (readingMode == ReadingMode.ENGLISH_ONLY) InkEngine.tuning.englishLeadMs.toLong().coerceAtLeast(0L) else 0L

/**
 * Hands the sampled media position to the live voice analysis (the glint and
 * tarjīʿ shimmer read it), before any word-only lead. Shared by the reader and
 * the Timings Lab so both shimmer on the same clock.
 */
internal fun feedVoiceEnergy(sample: HighlightPlaybackSample): com.beautifulquran.playback.VoiceEnergy? {
    val voice = com.beautifulquran.playback.VoiceEnergy.active ?: return null
    // Both the pulse and word clock already follow actual presentation.
    voice.outputLatencyMs = InkEngine.outputLatencyOverrideMs?.toLong()?.coerceAtLeast(0L) ?: 0L
    voice.updatePlaybackPosition(sample.positionMs, playing = sample.isPlaying)
    return voice
}

internal class ActiveWordPollCache {
    private var info: HighlightEngine.ActiveInfo? = null
    private var ayah = 0
    private var activation = 0L
    private var washStartMs = Long.MIN_VALUE
    private var word: ActiveWord? = null

    /**
     * The active word for one highlight observation: [info] at ink time
     * [positionMs], with the verse opening washed from the voice
     * ([openingWashStartMs]) — null while the first word's voice has not begun.
     */
    fun observed(
        ayah: Int,
        info: HighlightEngine.ActiveInfo?,
        positionMs: Long,
        segments: List<Segment>,
        voiceMs: Long,
        activation: Long,
        reciterId: Int? = null,
        inkLeadMs: Long = 0L,
        /** [info] is the verse's last word, already said ([ActiveWord.finished]). */
        finished: Boolean = false,
        playedOn: Boolean = false,
        /** How the last word runs into the next verse, asked for only on that word. */
        runsOn: () -> RunsOn? = { null },
    ): ActiveWord? {
        val washStart = info?.let { openingWashStartMs(it.startMs, it.position, segments, positionMs, voiceMs) }
        val on = if (info != null && info.nextPosition == null && !finished) runsOn() else null
        // Ink leads the voice to the file's end as everywhere, so the letter has the lead too.
        val meeting = on?.metMs?.let { it.first..it.last + inkLeadMs }?.takeIf {
            it.first > (washStart ?: info!!.startMs) && it.last - it.first >= InkEngine.MIN_MEETING_MS
        }
        return activeWord(
            ayah = ayah,
            info = if (washStart == null) null else info,
            activation = activation,
            washStartMs = washStart ?: Long.MIN_VALUE,
            reciterId = reciterId,
            inkLeadMs = inkLeadMs,
            finished = finished || meeting != null && positionMs >= meeting.first,
            runsOnFrom = on?.from,
            meetingMs = meeting,
            playedOn = playedOn,
        )
    }

    fun activeWord(
        ayah: Int,
        info: HighlightEngine.ActiveInfo?,
        activation: Long,
        /** Voice time for this word's wash. [Long.MIN_VALUE] keeps [info]'s start. */
        washStartMs: Long = Long.MIN_VALUE,
        reciterId: Int? = null,
        /** How far the ink clock runs ahead of the voice ([ActiveWord.inkLeadMs]). */
        inkLeadMs: Long = 0L,
        finished: Boolean = false,
        runsOnFrom: String? = null,
        meetingMs: LongRange? = null,
        playedOn: Boolean = false,
    ): ActiveWord? {
        if (info == null) {
            this.info = null
            word = null
            return null
        }
        val startMs = if (washStartMs == Long.MIN_VALUE) info.startMs else washStartMs
        val cached = word
        if (info === this.info &&
            ayah == this.ayah &&
            activation == this.activation &&
            startMs == this.washStartMs &&
            cached != null && cached.reciterId == reciterId && cached.finished == finished &&
            cached.runsOnFrom == runsOnFrom && cached.meetingMs == meetingMs &&
            (info.nextPosition != null || meetingMs != null || cached.inkLeadMs == inkLeadMs)
        ) {
            return cached
        }
        // Words before the last end where the next begins, as far ahead of the
        // voice as they started; the last has only the voice to end with, unless
        // the next verse's first letter begins in this file.
        val lead = if (info.nextPosition == null && meetingMs == null) inkLeadMs else 0L
        val durationMs = (minOf(info.holdEndMs + lead, meetingMs?.first ?: Long.MAX_VALUE) - startMs).coerceAtLeast(0L)
        return ActiveWord(
            ayah = ayah,
            wordPosition = info.position,
            startMs = startMs,
            durationMs = durationMs,
            spokenMs = (info.endMs + lead - startMs).coerceIn(0L, durationMs),
            inkLeadMs = lead,
            nextWordPosition = info.nextPosition,
            nextDurationMs = info.nextHoldMs,
            isRepeat = info.isRepeat,
            highWater = info.highWater,
            repeatStart = info.repeatStart,
            activation = activation,
            reciterId = reciterId,
            finished = finished,
            runsOnFrom = runsOnFrom,
            meetingMs = meetingMs,
            playedOn = playedOn,
        ).also {
            this.info = info
            this.ayah = ayah
            this.activation = activation
            this.washStartMs = startMs
            word = it
        }
    }
}

data class MushafUi(
    val catalog: MushafCatalog,
    val surahsById: Map<Int, Surah>,
    /** The English book's leaves — a Madinah page may take more than one. */
    val englishBook: EnglishBook,
    /**
     * True when the leaves were decided by *measuring* a leaf rather than by
     * counting characters into one ([EnglishLeafRuler]).
     *
     * The English leaf does not set a word until this is true. A book counted
     * into leaves and then repaginated is a page that rearranges itself under
     * the reader a moment after it opens, which is worse than a page that takes
     * a moment to arrive — nobody minds waiting for a page and everybody
     * notices one moving.
     */
    val measured: Boolean = false,
    /** The same immutable prose used to paginate this book, already held by the repository. */
    val englishText: Map<Long, String> = emptyMap(),
)

/**
 * The leaf may open only onto a finished book. The catalog builds
 * empty-but-non-null until the runtime snapshot loads, so nullness alone
 * cannot gate. Arabic needs only the catalog; English additionally waits for
 * the measured book, since a counted book repaginated under the reader is a
 * page rearranging itself.
 */
internal fun mushafBookReady(mushaf: MushafUi?, englishOnly: Boolean): Boolean {
    val catalog = mushaf?.catalog ?: return false
    if (catalog.isEmpty()) return false
    if (englishOnly && (!mushaf.measured || mushaf.englishBook.leafCount == 0)) return false
    return true
}

data class ReaderUiState(
    val content: SurahContent? = null,
    /** Next surah in order, or null on chapter 114 / while loading. */
    val nextSurah: Surah? = null,
    /** Previous surah in order, or null on chapter 1 / while loading. */
    val previousSurah: Surah? = null,
    val reciters: List<Reciter> = emptyList(),
    val currentReciter: Reciter? = null,
    val hasTimings: Boolean = false,
    val isLoading: Boolean = true,
    /**
     * True while a playback-driven chapter swap is in flight: the outgoing
     * content stays on the glass and the reader's entrance fade holds full,
     * so hitting play on another chapter's leaf swaps the ink without a
     * whole-screen flash.
     */
    val keepsContentThroughLoad: Boolean = false,
)

/** Off-screen chapter payload for continuous chapter advance. */
data class PreparedSurah(
    val content: SurahContent,
    val nextSurah: Surah?,
    val previousSurah: Surah?,
    val reciters: List<Reciter>,
    val reciter: Reciter,
    val timings: Map<Int, List<Segment>>,
    /**
     * [ReaderSessionGate.generation] when [materialize] started. [installPrepared]
     * no-ops if navigation has advanced since then, so a late continuous-scroll
     * install cannot cancel and override a newer [load].
     */
    val originGeneration: Long = 0L,
    /** Accepted runtime timing generation, independently of navigation. */
)

/** Reading-session state temporarily displaced by an in-page surface such as
 * the Root Word Viewer and its isolated word-audition playlist. */
data class ReaderPlaybackSnapshot(
    val ayah: Int,
    val positionMs: Long,
    val repeatMode: Int,
    val repeatRange: IntRange?,
    val speed: Float,
    /** When false, restore the chapter queue without autoplay (paused open). */
    val wasPlaying: Boolean = true,
)

internal data class PollingIdentity<K : Any>(
    val sampleKey: K,
    /** Cancels a sleeping paused poll so resume samples immediately. */
    val isPlaying: Boolean,
    /** Restarts immediately when Media3 reports any authoritative clock jump. */
    val discontinuityId: Long,
    val isBuffering: Boolean,
    val speed: Float,
    val inkGeneration: Long,
)

/** Result of a ribbon tap; animation and contextual education have separate owners. */
data class BookmarkToggleResult(
    val bookmarked: Boolean,
    val showNoteTip: Boolean = false,
)

internal fun <K : Any> pollingIdentity(
    state: PlayerUiState,
    loadedSurahId: Int,
    key: (NowPlaying) -> K?,
): PollingIdentity<K>? = state.nowPlaying
    ?.takeIf { it.surahId == loadedSurahId }
    ?.let(key)
    ?.let { PollingIdentity(it, state.isPlaying, state.positionEvents.clockId,
        state.isBuffering, state.speed, state.positionEvents.inkId) }

class ReaderViewModel(
    private val repository: QuranRepository,
    val settings: SettingsRepository,
    private val bookmarks: BookmarkRepository,
    val player: PlayerController,
    private val annotations: AnnotationRepository,
    private val englishBookCache: EnglishBookCache,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState

    private val _mushaf = MutableStateFlow<MushafUi?>(null)
    val mushaf: StateFlow<MushafUi?> = _mushaf

    /** Which English the book in [_mushaf] was paginated for. */
    private var mushafLeafText: EnglishLeafText? = null

    /**
     * [text] is which English the leaf is set from, and the book has to be
     * rebuilt when it changes: the gloss chain and the published translation
     * are different lengths, so they do not break into the same leaves.
     */
    fun ensureMushaf(
        text: EnglishLeafText,
        /**
         * The leaf, once it knows its own size. Given one, the book is
         * paginated by *measuring* each leaf rather than counting characters
         * into it — see [EnglishLeafRuler]. Null until the reader has laid out
         * once, so the book opens on the estimate and is repaginated a frame
         * later, the way an ebook repaginates when you turn a phone.
         */
        rulerFor: ((translation: (Int, Int) -> String) -> EnglishLeafRuler)? = null,
        /** What the ruler was made from: rebuild when the leaf changes size. */
        rulerKey: Any? = null,
        /** Everything the leaves depend on — see [EnglishBookCache.key]. */
        cacheKey: String = "",
        /** Keep the current leaf visible while the developer auditions its type. */
        retainMeasuredBook: Boolean = false,
    ) {
        if (_mushaf.value != null && mushafLeafText == text && mushafRulerKey == rulerKey) return
        // Never fall back. A book already paginated by measuring a leaf is not
        // replaced by one counting characters into it — the reader opens the
        // mushaf after the app has loaded, and its own first call carries no
        // ruler.
        if (rulerFor == null && mushafRulerKey != null && mushafLeafText == text) return
        val retain = retainMeasuredBook && _mushaf.value?.measured == true && mushafLeafText == text
        mushafLeafText = text
        mushafRulerKey = rulerKey
        // Retained so a runtime word/QCF refresh can repaginate the same book
        // instead of dropping a measured book back to the character estimate.
        mushafRulerFor = rulerFor
        mushafCacheKey = cacheKey
        // Two of these can be in flight at once: the app's root asks on load
        // from remembered figures, and the leaf asks again the moment it knows
        // its own size. They read and paginate off the main thread, so the
        // slower one can finish last — and it must not then install its book,
        // null out the ruler key, or write its leaves over the live ones.
        val generation = ++mushafGeneration
        mushafJob?.cancel()
        mushafJob = viewModelScope.launch {
            val catalog = repository.mushafCatalog()
            val surahs = repository.surahs().associateBy { it.id }
            val words: Map<Long, String>
            val book = if (rulerFor == null) {
                val prose = repository.englishVerseProse(text)
                words = repository.englishVerseText(text)
                buildEnglishBook(catalog) { surahId, ayah ->
                    prose[quranWordKey(surahId, ayah, 1)] ?: 0
                }
            } else {
                // The catalog is the Arabic leaf and the cover gate's whole
                // world, so publish it now with the character estimate: the
                // thousand-layout measure below must never hold them. The
                // English leaf waits for measured=true before setting a word,
                // and the gate holds English until the measured book lands.
                // A lab edit has a valid measured book to draw with the new
                // face while it repaginates. Cold starts still publish the
                // catalog immediately and hold English for a measured book.
                if (generation == mushafGeneration && !retain) {
                    val prose = repository.englishVerseProse(text)
                    _mushaf.value = MushafUi(
                        catalog,
                        surahs,
                        buildEnglishBook(catalog) { surahId, ayah ->
                            prose[quranWordKey(surahId, ayah, 1)] ?: 0
                        },
                        measured = false,
                    )
                }
                words = repository.englishVerseText(text)
                val contentCacheKey = englishBookContentKey(cacheKey, words)
                val verse = { surahId: Int, ayah: Int ->
                    words[quranWordKey(surahId, ayah, 1)].orEmpty()
                }
                val pageOf = { surahId: Int, ayah: Int ->
                    catalog.pageOf(surahId, ayah)
                }
                // A thousand text layouts, and the same answer every time they
                // are asked — so they are asked once and written down.
                val cached = withContext(Dispatchers.IO) {
                    DevProfiling.trace("englishBookCacheRead") {
                        englishBookCache.read(contentCacheKey, pageOf, verse)
                    }
                }
                if (generation != mushafGeneration) return@launch
                cached ?: withContext(Dispatchers.Default) {
                    val context = currentCoroutineContext()
                    DevProfiling.trace("englishBookLayout") {
                        buildEnglishBookByLayout(
                            catalog,
                            verse,
                            rulerFor(verse),
                            checkCancelled = context::ensureActive,
                        )
                    }
                }.also {
                    if (generation != mushafGeneration) return@launch
                    withContext(Dispatchers.IO) {
                        DevProfiling.trace("englishBookCacheWrite") {
                            englishBookCache.write(contentCacheKey, it)
                        }
                    }
                }
            }
            if (generation != mushafGeneration) return@launch
            _mushaf.value = MushafUi(catalog, surahs, book, measured = rulerFor != null, englishText = words)
        }
    }

    private var mushafRulerKey: Any? = null
    private var mushafGeneration = 0
    private var mushafRulerFor:
        ((translation: (Int, Int) -> String) -> EnglishLeafRuler)? = null
    private var mushafCacheKey: String = ""
    private var mushafJob: Job? = null

    /** Everything the English book's leaves depend on — see [EnglishBookCache]. */
    fun englishBookCacheKey(
        wellPx: Float,
        measurePx: Float,
        verseNumberScript: Int,
        leafText: Int,
    ): String = englishBookCache.key(
        wellPx = wellPx,
        measurePx = measurePx,
        verseNumberScript = verseNumberScript,
        leafText = leafText,
        database = QuranDatabase.DB_FILE_NAME,
    )

    /**
     * Verse under the reading line (scroll / rail / follow). Used for Assistant
     * "bookmark this" — not for Continue Listening (that only tracks audio).
     */
    private var focusedAyah: Int = 1

    val playerState: StateFlow<PlayerUiState> = player.state

    /**
     * Versioned navigation: every [load] / [installPrepared] bumps a generation
     * so a slower older materialize cannot install content, timings, or autoplay
     * after a newer intent. [surahId] is the chapter owned by the live generation.
     */
    private val sessions = ReaderSessionGate()
    private val surahId: Int get() = sessions.surahId

    /** Drives [bookmarkedAyahs]: the surah currently loaded into the reader, so
     * each verse ribbon only ever renders marks for the verses on screen. */
    private val loadedSurah = MutableStateFlow(0)

    /** The ayah numbers bookmarked *in the loaded surah*. Each verse ribbon
     * reads this; it recomposes only when a mark is added or removed. */
    val bookmarkedAyahs: StateFlow<Set<Int>> =
        combine(bookmarks.bookmarks, loadedSurah) { all, surah ->
            all.filter { it.surahId == surah }.map { it.ayah }.toSet()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), emptySet())

    /** Annotation text keyed by ayah number for the surah on screen. */
    val annotationsForSurah: StateFlow<Map<Int, String>> =
        combine(annotations.annotations, loadedSurah) { all, surah ->
            all.filter { it.surahId == surah }.associate { it.ayah to it.text }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), emptyMap())
    /** Raw segments for seek / Timings Lab; prepared tables power the poll. */
    private var timings: Map<Int, List<Segment>> = emptyMap()
    /** Per-ayah repeat/high-water tables built once at load — hot-path lookups
     * allocate nothing (see [HighlightEngine.PreparedTimings]). */
    private var preparedTimings: Map<Int, HighlightEngine.PreparedTimings> = emptyMap()
    private val transportCursor = ReaderTransportCursor()
    private var loadJob: Job? = null
    private val timingPublication = MutableStateFlow(ReaderTimingPublication())
    private val timingPublicationRevision: Long get() = timingPublication.value.revision

    private fun installTimings(loaded: Map<Int, List<Segment>>, reciterId: Int? = null) {
        wordInk.clear()
        endWordTapWait()
        timings = loaded
        preparedTimings = loaded.mapValues { (_, segs) ->
            HighlightEngine.PreparedTimings.prepare(segs)
        }
        timingPublication.value = ReaderTimingPublication(timingPublicationRevision + 1L, reciterId)
        DevProfiling.recordEvent("timing-publication reciter=$reciterId revision=$timingPublicationRevision ayahs=${loaded.size}")
    }

    /**
     * Surah timings plus, for preface surahs, Al-Fatihah 1:1 segments under
     * [BASMALAH_PLAYLIST_AYAH] so the lead-in clip and calligraphy wash share
     * the same word clock.
     */
    private suspend fun timingsWithBasmalahLeadIn(
        reciterId: Int,
        surahId: Int,
    ): Map<Int, List<Segment>> {
        val loaded = repository.timings(reciterId, surahId)
        val basmalah = if (surahOpensWithBasmalahPreface(surahId)) {
            repository.timings(reciterId, SURAH_FATIHA)[1]
        } else null
        return if (basmalah == null) loaded else loaded + (BASMALAH_PLAYLIST_AYAH to basmalah)
    }

    private suspend fun reloadCurrentTimings() {
        val gen = sessions.generation
        val id = sessions.surahId.takeIf { it != 0 } ?: return
        val reciter = _uiState.value.currentReciter ?: return
        wordInk.clear()
        val refreshed = timingsWithBasmalahLeadIn(reciter.id, id)
        if (!sessions.isCurrent(gen, id) || _uiState.value.currentReciter?.id != reciter.id) return
        installTimings(refreshed, reciter.id)
        _uiState.value = _uiState.value.copy(hasTimings = refreshed.isNotEmpty())
    }

    /** One schedule supplies every highlight/follow consumer with the same clock read. */
    private val playbackPolls = readerPlaybackPolls(player.state, loadedSurah, player::highlightSample,
        TICK_MS, PAUSED_TICK_MS, timingPublication)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), null)

    /** Publish only consumer boundaries; draw clocks can observe each shared sample separately. */
    private fun <K : Any, T> pollingWhileLoaded(
        key: (NowPlaying) -> K?,
        sample: (K, HighlightPlaybackSample) -> T?,
    ): StateFlow<T?> = playbackPolls.map { poll ->
        poll?.takeIf { it.timingPublication == timingPublication.value }
            ?.let { key(it.nowPlaying)?.let { key -> sample(key, poll.playback) } }
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), null)

    /** Never lets sampling jitter bounce the highlight backward across a word
     * boundary — the source of the random full → faint → wash word flicker. */
    private val highlightSession = HighlightSession(HighlightEngineVersion.VISIBLE)
    private val emptyPreparedTimings = HighlightEngine.PreparedTimings.prepare(emptyList())
    private val activeWordPollCache = ActiveWordPollCache()

    private var shimmerWasOn = false
    private var lastTarjiReport = 0L
    /** Media3 already follows presentation time; only an explicit lab lag is extra. */
    private fun outputLatencyMs(sample: HighlightPlaybackSample): Long =
        OutputLatency.mediaLagMs(
            InkEngine.outputLatencyOverrideMs?.toLong(),
            sample.speed,
        )

    /** Media position at the listener's ear, before any word-only ink lead. */
    private fun heardPositionMs(sample: HighlightPlaybackSample): Long =
        OutputLatency.heardMs(sample.positionMs, outputLatencyMs(sample))

    /**
     * Acoustic analysis reads the same sampled media position as the word clock,
     * before word-only lead. Its presentation-clock ownership is unchanged.
     */
    private fun updateVoicePosition(sample: HighlightPlaybackSample) {
        val voice = feedVoiceEnergy(sample)
        if (voice != null) {
            val now = System.nanoTime()
            if (DevProfiling.captureStart.get() != null && now - lastTarjiReport >= 100_000_000L) {
                lastTarjiReport = now
                DevProfiling.mark(
                    "tarji tap media=${sample.positionMs} pcm=${voice.pcmSampleRate} hops=${voice.hopCount} live=${voice.isLive} " +
                        "origin=${voice.mediaMsOfContent(0.0)} " +
                        "gain=${voice.shimmerGain} detected=${voice.reverberating} ear=${voice.earDelayTotalMs} " +
                        "hold=${voice.holdMs} hz=${voice.rateHz} " +
                        "sink=${voice.sinkLatencyMs} enabled=${InkEngine.tuning.glintResonance} " +
                        "depth=${InkEngine.tuning.glintResonanceDepth} brightness=${InkEngine.tuning.glintBrightness}",
                )
            }
            // Live tarjīʿ effect log: the shimmer's on/off transitions in
            // media time (the same gain the renderer gates on), so the
            // effect's engagement is confirmable in logcat as it happens.
            val shimmerOn = voice.shimmerGain > 0.01f
            if (shimmerOn != shimmerWasOn) {
                shimmerWasOn = shimmerOn
                android.util.Log.i(
                    "TarjiEffect",
                    if (shimmerOn) {
                        "tarjīʿ shimmer ON at media ${sample.positionMs} ms · " +
                            "${"%.1f".format(voice.rateHz)} Hz · hold ${"%.1f".format(voice.holdMs / 1000f)}s"
                    } else {
                        "tarjīʿ shimmer OFF at media ${sample.positionMs} ms"
                    },
                )
            }
        }
    }

    /** The verse audio a poll's item plays (the basmalah lead-in is Al-Fatihah 1:1). */
    private fun audioUrlFor(reciterId: Int, surahId: Int, ayah: Int): String? =
        verseAudioUrl(_uiState.value.reciters, reciterId, surahId, ayah)

    /**
     * The reciter's real pauses ([EnglishPauses]), fixed once a verse's voice
     * begins: English reading holds through them, the Arabic ink's silence
     * gate ([com.beautifulquran.domain.VoiceGate]) stands still in them, and
     * the rewind wash before a repeat ([com.beautifulquran.domain.RepeatRewind])
     * plays in them.
     */
    private fun pinEnglishPauses(
        playback: HighlightPlaybackSample,
        positionMs: Long,
        voiceStartMs: Long,
        segments: List<Segment>,
    ) {
        if (settings.settings.value.readingMode != ReadingMode.ENGLISH_ONLY && !InkEngine.readsPauses) return
        val item = playback.item
        val url = audioUrlFor(item.reciter, item.surah, item.ayah) ?: return
        EnglishPauses.pin(item.reciter, item.surah, item.ayah, playback.inkGeneration, url, positionMs, voiceStartMs,
            nextWordMs = segments.firstOrNull { it.startMs > positionMs }?.startMs,
            stopBoundaries = stopBoundaries(item.surah, item.ayah, segments),
            jumpsBack = if (InkEngine.tuning.rewindPulse) jumpsBack(segments) else emptyList())
    }

    /** [RepeatRewind.jumpsBack], once per timing table: the poll asks every frame. */
    private fun jumpsBack(segments: List<Segment>): List<com.beautifulquran.domain.RepeatRewind.Jump> {
        jumpsBackCache?.let { (key, value) -> if (key === segments) return value }
        return com.beautifulquran.domain.RepeatRewind.jumpsBack(segments).also { jumpsBackCache = segments to it }
    }

    private var jumpsBackCache: Pair<List<Segment>, List<com.beautifulquran.domain.RepeatRewind.Jump>>? = null

    /** [EnglishPauses.stopBoundaries] of the verse on the page. */
    private fun stopBoundaries(surahId: Int, ayah: Int, segments: List<Segment>): List<Long> {
        // Fixed per verse and timing table; the poll asks every frame.
        stopBoundaryCache?.let { (key, value) -> if (key.first == surahId && key.second == ayah && key.third === segments) return value }
        return computeStopBoundaries(surahId, ayah, segments).also {
            stopBoundaryCache = Triple(surahId, ayah, segments) to it
        }
    }

    private var stopBoundaryCache: Pair<Triple<Int, Int, List<Segment>>, List<Long>>? = null

    private fun computeStopBoundaries(surahId: Int, ayah: Int, segments: List<Segment>): List<Long> {
        val words = _uiState.value.content?.takeIf { it.surah.id == surahId }
            ?.ayahs?.firstOrNull { it.number == ayah }?.words ?: return emptyList()
        return EnglishPauses.stopBoundaries(words, segments)
    }

    private data class HighlightPoll(
        val playback: HighlightPlaybackSample,
        val timing: HighlightTimingContext,
        val calibration: HighlightCalibration,
        val observation: HighlightObservation,
    )

    /** One owner advances sync, voice analysis, and capture before any renderer reads it. */
    private val highlightPolls = playbackPolls.map { poll ->
        // A shared packet can be queued before a newer timing table is installed.
        val current = poll?.takeIf { it.timingPublication == timingPublication.value }
        if (current == null) highlightSession.suspendObservation(System.nanoTime())
        current?.let {
            val np = it.nowPlaying
            val playback = it.playback
            val prepared = preparedTimings[np.ayah] ?: emptyPreparedTimings
            val voiceMs = firstWordVoiceMs(np.ayah, np.reciterId, prepared.segments)
            updateVoicePosition(playback)
            val calibration = readerHighlightCalibration(
                np.reciterId, settings.settings.value.readingMode,
                settings.settings.value.let { it.smoothInkClock || !it.developerModeEnabled },
            )
            val timing = HighlightTimingContext(timingPublicationRevision, prepared, voiceMs)
            val observation = highlightSession.observe(playback, timing, calibration, DevProfiling.captureStart.get())
            DevProfiling.recordHighlight(playback, timing, calibration, observation)
            pinEnglishPauses(playback, observation.visiblePositionMs, voiceMs, prepared.segments)
            HighlightPoll(playback, timing, calibration, observation)
        }
    }.onCompletion { highlightSession.suspendObservation(System.nanoTime()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000, replayExpirationMillis = 0), null)

    /** Draw-only snapshots: consumers select word boundaries independently of frame updates. */
    internal val highlightSyncState: StateFlow<HighlightSyncState?> = highlightPolls
        .map { it?.observation?.syncState }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, replayExpirationMillis = 0), null)

    internal val englishWashClock: StateFlow<EnglishWashClock?> = highlightPolls.map { poll ->
        poll?.let {
            val playback = it.playback
            EnglishWashClock(
                playback.item.surah, playback.item.ayah, playback.inkGeneration,
                it.observation.visiblePositionMs, it.timing.voiceStartMs, it.timing.timings.segments,
                reciterId = playback.item.reciter,
                silence = (audibleSilenceFor(playback.item.reciter, playback.item.surah, playback.item.ayah) +
                    EnglishPauses.pinnedFor(playback.item.surah, playback.item.ayah)).sortedBy { s -> s.startMs },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, replayExpirationMillis = 0), null)

    /** Only a word/occurrence boundary publishes to composition. */
    private val polledActiveWord: StateFlow<ActiveWord?> = highlightPolls.map { poll ->
        poll?.let {
            val playback = it.playback
            val lead = closingInkLeadMs(settings.settings.value.readingMode, playback.item.reciter,
                it.calibration.closingLeadMs(playback.speed, it.timing))
            // Lit while the voice says it; through a pause, kept as read.
            val lit = litWithLead(it.observation, it.timing.timings, lead)
            activeWordPollCache.observed(
                ayah = playback.item.ayah,
                info = lit
                    ?: it.timing.timings.closingInfo(it.observation.visiblePositionMs)
                        ?.takeIf { _ -> pauseFollows(playback.item) },
                finished = lit == null,
                positionMs = it.observation.visiblePositionMs,
                segments = it.timing.timings.segments,
                voiceMs = it.timing.voiceStartMs,
                activation = playback.inkGeneration,
                playedOn = playback.playedOn,
                reciterId = playback.item.reciter,
                inkLeadMs = lead,
                runsOn = { runsOn(playback.item) },
            )
        }
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), null)

    /** The last word of [item]'s verse, if the voice carries it into the next verse ([ActiveWord.runsOnFrom]). */
    private fun runsOn(item: HighlightItem): RunsOn? {
        if (!InkEngine.tuning.waslByVoice) return null
        val content = _uiState.value.content?.takeIf { it.surah.id == item.surah } ?: return null
        val state = player.state.value
        val join = player.verseJoin(item.reciter, item.surah, item.ayah)
        val runsOn = VerseJoins.runsOn(
            joined = join != null,
            ayah = item.ayah,
            ayahCount = content.surah.ayahCount,
            pausesBetweenVerses = settings.settings.value.pausesBetweenVerses,
            repeatsVerse = state.repeatMode == Player.REPEAT_MODE_ONE,
            repeatRangeLast = state.repeatRange?.last,
        )
        if (!runsOn) return null
        val from = content.ayahs.firstOrNull { it.number == item.ayah }?.words?.lastOrNull()?.arabic ?: return null
        val into = content.ayahs.firstOrNull { it.number == item.ayah + 1 }?.words?.firstOrNull()?.arabic
        return InkEngine.runsOn(from, into, join)
    }

    /** A pause between verses comes after this one: until the next is heard its
     * words stay read, or they would fade back to unread as the silence begins. */
    private fun pauseFollows(item: HighlightItem): Boolean {
        val chosen = settings.settings.value
        return chosen.pausesBetweenVerses && verseGapFollows(
            endedAyah = item.ayah,
            hasNextItem = item.ayah < (_uiState.value.content?.surah?.ayahCount ?: 0),
            repeating = player.state.value.repeatActive,
            playsOnToNextChapter = chosen.autoplayNextChapter,
            listening = player.skipSilenceGaps,
        )
    }

    private val wordInk = WordInkPublication()

    /** True from a word tap until its sought word is heard ([WordTapVoiceWait]). */
    private val tapAwaitingVoice = MutableStateFlow(false)
    val wordTapAwaitingVoice: StateFlow<Boolean> = tapAwaitingVoice
    private var tapVoiceJob: Job? = null

    private fun endWordTapWait() {
        tapVoiceJob?.cancel()
        tapVoiceJob = null
        tapAwaitingVoice.value = false
    }

    val activeWord: StateFlow<ActiveWord?> = wordInk.activeWord

    /** The ayah focus/prepare target on the sheet. Normally the playing ayah,
     * but advances to the next ayah [InkEngine.fadeLeadMs] before the current
     * one's last word ends, so focus and recess-prepare lead the handoff.
     * Null while the chapter-opening basmalah lead-in is playing (no ayah yet). */
    val activeAyah: StateFlow<Int?> = pollingWhileLoaded(key = { it.ayah }) { ayah, playback ->
        if (ayah == BASMALAH_PLAYLIST_AYAH) null else ayahWithFadeLead(ayah, playback)
    }

    /**
     * The verse whose cover lifts before it is heard, near the end of a pause
     * between verses; null outside one. [activeAyah] stays on the verse just
     * recited all through the silence, so without this the next verse uncovers
     * in the same frames as its first word washes in, and the wash is not seen.
     */
    val openingAyah: StateFlow<Int?> = pollingWhileLoaded(key = { it }) { np, playback ->
        // Repeating one verse: what comes next is this verse again.
        if (player.state.value.repeatMode == Player.REPEAT_MODE_ONE) return@pollingWhileLoaded null
        val silence = player.verseSilence?.takeIf { it.verse == np }
            ?: return@pollingWhileLoaded null
        val ayahCount = _uiState.value.content?.surah?.ayahCount ?: return@pollingWhileLoaded null
        FadeLead.ayahWithFadeLead(
            ayah = np.ayah,
            isPlaying = playback.isPlaying,
            positionMs = SystemClock.elapsedRealtime(),
            endMs = silence.endsAtMs,
            leadMs = InkEngine.fadeLeadMs.toLong(),
            ayahCount = ayahCount,
            repeatRangeLast = player.state.value.repeatRange?.last,
        ).takeIf { it != np.ayah }
    }

    /**
     * Where the *camera* should be. The playing ayah, advanced
     * [InkEngine.scrollLeadMs] before its last word ends.
     *
     * Deliberately its own flow rather than a reuse of [activeAyah]: the ink
     * lead and the camera lead are different judgements about the same
     * handoff (see [InkEngine.scrollLeadMs]), and Continue Listening must keep
     * reading the raw media item, since a lead is a verse the listener has not
     * reached yet.
     */
    val scrollFocusAyah: StateFlow<Int?> = pollingWhileLoaded(key = { it.ayah }) { ayah, playback ->
        if (ayah == BASMALAH_PLAYLIST_AYAH) null else ayahWithScrollLead(ayah, playback)
    }

    /**
     * True while the dedicated basmalah lead-in clip is the current media item
     * on a preface surah. Drives Active ink on the header calligraphy.
     */
    val activeBasmalah: StateFlow<Boolean?> = pollingWhileLoaded(key = { it }) { np, _ ->
        np.ayah == BASMALAH_PLAYLIST_AYAH &&
            surahOpensWithBasmalahPreface(np.surahId)
    }

    /**
     * The basmalah lead-in's wash, sampled once for both the renderings that
     * want it. Two flows off one poll: the position is read on the ear clock,
     * and reading it twice per tick would be two different moments.
     */
    private val basmalahInk: StateFlow<BasmalahInk?> =
        pollingWhileLoaded(key = { it.ayah }) { ayah, playback ->
            if (ayah != BASMALAH_PLAYLIST_AYAH) return@pollingWhileLoaded null
            val timed = timings[BASMALAH_PLAYLIST_AYAH]
            // The real media duration once known: it is both the fallback ramp's
            // span and the ceiling the paced wash is fitted inside (a source row
            // that overruns its own MP3 must still finish). Until then the timing
            // span, so the wash still advances on the first ticks.
            val duration = player.durationMs
            val endMs = when {
                duration > 0L -> duration
                timed != null -> timed.last().endMs
                else -> 0L
            }
            // The pure ear clock: this consumer must not arm the ink clock's
            // "accept next sample" latch on the ink poll's behalf.
            val heardMs = heardPositionMs(playback)
            BasmalahInk(
                calligraphy = InkEngine.prefaceWashProgress(heardMs, endMs, timed),
                prose = InkEngine.prefaceProseWashProgress(heardMs, endMs, timed),
            )
        }

    /**
     * Calligraphy wash 0..1 while the basmalah lead-in plays: locked to the
     * clip's own word timings and paced by tajweed inside each word's band of
     * artwork, falling back to a plain clip ramp when those timings are missing
     * (see [InkEngine.prefaceWashProgress] /
     * [com.beautifulquran.domain.BasmalahWash]). Null when not on the lead-in.
     */
    val basmalahWashProgress: StateFlow<Float?> = basmalahInk
        .map { it?.calligraphy }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), null)

    /**
     * The same wash for the English leaf's display line, which has no Arabic
     * letterforms under it: even word bands, no tajweed
     * ([InkEngine.prefaceProseWashProgress]).
     */
    val englishBasmalahWashProgress: StateFlow<Float?> = basmalahInk
        .map { it?.prose }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(1_000), null)

    /** Advances the lit ayah to the next one during the final
     * [InkEngine.fadeLeadMs] of the current ayah's *recitation*, so its fade-in
     * leads the last word (including a waqf hold) rather than trailing encoded
     * silence on the media file. Only while playing. */
    /** [ayahWithFadeLead] on the camera's own number. */
    private fun ayahWithScrollLead(ayah: Int, playback: HighlightPlaybackSample): Int =
        ayahWithLead(ayah, InkEngine.scrollLeadMs.toLong(), playback)

    private fun ayahWithFadeLead(ayah: Int, playback: HighlightPlaybackSample): Int =
        ayahWithLead(ayah, InkEngine.fadeLeadMs.toLong(), playback)

    private fun ayahWithLead(ayah: Int, leadMs: Long, playback: HighlightPlaybackSample): Int {
        // A pause between verses holds the page on the one just recited, so
        // its translation can be read out: nothing moves ahead of the voice.
        if (settings.settings.value.pausesBetweenVerses) return ayah
        val ayahCount = _uiState.value.content?.surah?.ayahCount ?: return ayah
        // Prefer last word end so lead fires during the closing hold, not after
        // it in file-trailing silence (where activeWord is already null and the
        // Ink Lab slider appears to do nothing). Fall back to media duration
        // when timings are missing or still loading.
        val endMs = timings[ayah]?.lastOrNull()?.endMs?.takeIf { it > 0L }
            ?: player.durationMs
        return FadeLead.ayahWithFadeLead(
            ayah = ayah,
            isPlaying = playback.isPlaying,
            // The ear clock, not the raw playhead: [endMs] is a segment time,
            // and the ink it is supposed to lead is latency-corrected. Reading
            // player.positionMs here made the effective lead fadeLeadMs + route
            // latency (680 ms instead of 500 ms on A2DP), shifting whenever the
            // listener changed audio output.
            positionMs = heardPositionMs(playback),
            endMs = endMs,
            leadMs = leadMs,
            ayahCount = ayahCount,
            repeatRangeLast = player.state.value.repeatRange?.last,
        )
    }

    /** First-word highlight gate. Only a ۞ uses the measured voice. */
    private fun firstWordVoiceMs(ayah: Int, reciterId: Int, segments: List<Segment>): Long {
        val stored = segments.firstOrNull()?.startMs ?: return 0L
        if (!player.skipSilenceGaps || !isHizbAyah(ayah)) return stored
        return firstWordHighlightMs(segments, audibleSilenceFor(reciterId, surahId, ayah))
    }

    private fun isHizbAyah(ayah: Int): Boolean {
        if (ayah == BASMALAH_PLAYLIST_AYAH) return false
        val text = _uiState.value.content
            ?.takeIf { it.surah.id == surahId }
            ?.ayahs
            ?.firstOrNull { it.number == ayah }
            ?.text
            ?: return false
        return isHizbStop(text)
    }

    /** Playlist ayah 0 plays the shared Al-Fatihah 1:1 clip. */
    private fun audibleSilenceFor(reciterId: Int, surahId: Int, ayah: Int): List<AudibleSilence> {
        val audioSurah = if (ayah == BASMALAH_PLAYLIST_AYAH) SURAH_FATIHA else surahId
        val audioAyah = if (ayah == BASMALAH_PLAYLIST_AYAH) 1 else ayah
        return player.audibleSilence(reciterId, audioSurah, audioAyah)
    }

    init {
        viewModelScope.launch {
            player.state.map { it.positionIntentId }.distinctUntilChanged().collect {
                wordInk.onPositionIntent(it)
            }
        }
        viewModelScope.launch {
            polledActiveWord.collect { polled ->
                wordInk.onPoll(polled)
            }
        }
        // React when the reciter is changed on the settings sheet: reload the
        // timing data and, if this surah is playing, continue with the new voice.
        viewModelScope.launch {
            settings.settings
                .map { it.reciterId }
                .distinctUntilChanged()
                .drop(1)
                .collect { onReciterChanged() }
        }
        // A Timings Lab edit replaces the prepared timings.
        viewModelScope.launch {
            repository.timingOverridesChanged?.drop(1)?.collect { reloadCurrentTimings() }
        }
        // Word glosses and QCF layout arrive as one atomic runtime snapshot.
        viewModelScope.launch {
            repository.runtimeMushafChanged?.collect {
                repository.invalidateRuntimeMushafViews()
                // The book is paginated from the QCF snapshot the refresh
                // replaced: null it and repaginate the same book (measured
                // when the leaf had measured it) rather than keep stale pages.
                // This must not wait behind the surah below: on a fresh
                // install the fill lands while no chapter is loaded, and
                // returning early then kept the launch-time empty book
                // forever — the reader's ruler-less call refuses to replace a
                // measured book, so nothing ever rebuilt it.
                _mushaf.value = null
                mushafRulerKey = null
                mushafLeafText?.let { text ->
                    ensureMushaf(text, mushafRulerFor, null, mushafCacheKey)
                }
                val gen = sessions.generation
                val id = sessions.surahId.takeIf { it != 0 } ?: return@collect
                val refreshed = repository.surahContent(id)
                if (!sessions.isCurrent(gen, id)) return@collect
                _uiState.value = _uiState.value.copy(content = refreshed)
            }
        }
    }

    /**
     * Loads [surahId]. When [startPlaybackAtAyah] is set, starts recitation from
     * that ayah once content is ready (for example, "play chapter 2").
     */
    fun load(
        surahId: Int,
        startPlaybackAtAyah: Int? = null,
        startPlaybackAtWord: Int? = null,
        keepContent: Boolean = false,
    ) {
        if (
            this.surahId == surahId &&
            (_uiState.value.content != null || _uiState.value.isLoading)
        ) {
            if (startPlaybackAtAyah != null) {
                if (_uiState.value.content != null) {
                    playFromAyahWord(startPlaybackAtAyah, startPlaybackAtWord)
                } else {
                    // Same in-flight chapter: update autoplay without a new gen.
                    sessions.setPendingPlay(startPlaybackAtAyah, startPlaybackAtWord)
                    focusedAyah = startPlaybackAtAyah.coerceAtLeast(1)
                }
            }
            return
        }
        val gen = sessions.begin(surahId, startPlaybackAtAyah, startPlaybackAtWord)
        loadedSurah.value = surahId
        focusedAyah = startPlaybackAtAyah?.coerceAtLeast(1) ?: 1
        installTimings(emptyMap())
        // keepContent: a playback-driven swap keeps the outgoing chapter on
        // the glass until the new one commits — the leaf is already showing
        // its own glyphs, and blanking read as the whole screen flashing.
        val outgoing = _uiState.value.content
        _uiState.value = ReaderUiState(
            reciters = _uiState.value.reciters,
            currentReciter = _uiState.value.currentReciter,
            isLoading = true,
            content = if (keepContent) outgoing else null,
            keepsContentThroughLoad = keepContent && outgoing != null,
        )
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val prepared = materialize(surahId)
            if (prepared == null) {
                // The swap failed with nothing to commit: release the
                // entrance-fade hold or it would suppress the fade of the
                // next real navigation.
                if (sessions.isCurrent(gen, surahId)) {
                    _uiState.value = _uiState.value.copy(keepsContentThroughLoad = false)
                }
                return@launch
            }
            if (!sessions.isCurrent(gen, surahId)) return@launch
            commitPrepared(prepared)
            val playAyah = sessions.takePendingPlay(gen)
            if (playAyah != null) {
                playFromAyahWord(playAyah, sessions.takePendingPlayWord())
            }
        }
    }

    /**
     * Builds a chapter off-screen for continuous scroll advance — does not
     * touch [uiState], so the outgoing page stays put until [installPrepared]
     * commits at the mid-transition apex.
     */
    suspend fun materialize(surahId: Int): PreparedSurah? {
        // Snapshot before any suspend: a concurrent load()/install must make
        // this payload stale so installPrepared can reject it.
        val originGeneration = sessions.generation
        val reciters = repository.reciters()
        val reciter = currentReciter(reciters)
        val loadedTimings = timingsWithBasmalahLeadIn(reciter.id, surahId)
        val content = repository.surahContent(surahId)
        val surahs = repository.surahs()
        // NEXT is the book's next chapter, the same one Play on hands to.
        val nextId = chapterAfter(surahId, surahs.map { it.id })
        val nextSurah = surahs.firstOrNull { it.id == nextId }
        val previousSurah = surahs.firstOrNull { it.id == surahId - 1 }
        return freshenPreparedTimings(PreparedSurah(
            content = content,
            nextSurah = nextSurah,
            previousSurah = previousSurah,
            reciters = reciters,
            reciter = reciter,
            timings = loadedTimings,
            originGeneration = originGeneration,
        ))
    }

    private suspend fun freshenPreparedTimings(prepared: PreparedSurah): PreparedSurah {
        if (prepared.reciter.id == currentReciter(prepared.reciters).id) return prepared
        val (reciterId, current) = readStableTimingSelection({ currentReciter(prepared.reciters).id }) {
            timingsWithBasmalahLeadIn(it, prepared.content.surah.id)
        }
        return prepared.copy(
            reciter = prepared.reciters.first { it.id == reciterId },
            timings = current,
        )
    }

    /**
     * Publish a [materialize]d chapter as the live reader page.
     * No-ops when a newer [load]/installPrepared] began after this payload was
     * materialised — continuous advance must not override a fresher intent.
     * When still current, cancels any in-flight [load] for the same session
     * window and starts a new generation for the committed chapter.
     */
    suspend fun installPrepared(prepared: PreparedSurah) {
        if (!sessions.isCurrent(prepared.originGeneration)) return
        val current = freshenPreparedTimings(prepared)
        if (!sessions.isCurrent(prepared.originGeneration)) return
        loadJob?.cancel()
        loadJob = null
        sessions.begin(prepared.content.surah.id, pendingPlayAyah = null)
        commitPrepared(current)
    }

    /** Applies [prepared] to UI + timings. Caller must already own the live session. */
    private fun commitPrepared(prepared: PreparedSurah) {
        loadedSurah.value = prepared.content.surah.id
        focusedAyah = 1
        longAyahMidpointConsumed = 0
        transportCursor.clear()
        installTimings(prepared.timings, prepared.reciter.id)
        _uiState.value = ReaderUiState(
            content = prepared.content,
            nextSurah = prepared.nextSurah,
            previousSurah = prepared.previousSurah,
            reciters = prepared.reciters,
            currentReciter = prepared.reciter,
            hasTimings = prepared.timings.isNotEmpty(),
            isLoading = false,
            // The swap happened under a composed leaf: hold the reader at
            // full ink through the content change (the screen's entrance
            // effect reads this and skips its fade for exactly one swap).
            keepsContentThroughLoad = _uiState.value.keepsContentThroughLoad,
        )
    }

    /** Consumes the one-shot entrance hold after the kept chapter is on glass. */
    fun onKeptContentCommitted() {
        if (_uiState.value.keepsContentThroughLoad) {
            _uiState.value = _uiState.value.copy(keepsContentThroughLoad = false)
        }
    }

    private suspend fun onReciterChanged() {
        DevProfiling.recordEvent("reciter-selection selected=${settings.settings.value.reciterId} playing=${player.state.value.nowPlaying}")
        val gen = sessions.generation
        val id = sessions.surahId
        if (id == 0) return
        val reciters = _uiState.value.reciters.ifEmpty { repository.reciters() }
        val (reciterId, refreshed) = readStableTimingSelection({ currentReciter(reciters).id }) {
            timingsWithBasmalahLeadIn(it, id)
        }
        val reciter = reciters.first { it.id == reciterId }
        if (!sessions.isCurrent(gen, id)) return
        installTimings(refreshed, reciter.id)
        _uiState.value = _uiState.value.copy(
            currentReciter = reciter,
            hasTimings = timings.isNotEmpty(),
        )
        val playback = player.state.value
        val np = playback.nowPlaying
        if (np != null && np.surahId == id && np.reciterId != reciter.id) {
            val preservedRange = playback.repeatRange
            // Basmalah lead-in (ayah 0) restarts as a chapter opening.
            val resumeAyah = np.ayah.coerceAtLeast(1)
            playFromAyah(resumeAyah, autoplay = playback.playRequested)
            if (preservedRange != null) {
                player.setRepeatRange(
                    preservedRange.first,
                    preservedRange.last,
                    repeatEndPositionFor(preservedRange.last),
                )
            }
        }
    }

    private fun currentReciter(reciters: List<Reciter>): Reciter {
        val id = settings.settings.value.reciterId
        return reciters.firstOrNull { it.id == id } ?: reciters.first()
    }

    fun segmentsFor(ayah: Int): List<Segment>? = timings[ayah]

    /** Marks or unmarks [ayah], and identifies a mark that should teach notes. */
    fun toggleBookmark(ayah: Int): BookmarkToggleResult {
        val surah = surahId.takeIf { it != 0 } ?: return BookmarkToggleResult(false)
        val nowBookmarked = bookmarks.toggle(surah, ayah)
        val currentSettings = settings.settings.value
        return BookmarkToggleResult(
            bookmarked = nowBookmarked,
            showNoteTip = nowBookmarked &&
                currentSettings.developerModeEnabled &&
                currentSettings.educationGuidesEnabled &&
                currentSettings.annotationsEnabled &&
                !settings.isEducationDismissed(EducationMoment.BOOKMARK_NOTE),
        )
    }

    fun dismissBookmarkNoteTip() = settings.dismissEducation(EducationMoment.BOOKMARK_NOTE)

    /** Whether a settled chapter opening should teach its live ayah rail. */
    fun shouldShowAyahRailTip(): Boolean {
        val current = settings.settings.value
        return current.developerModeEnabled &&
            current.educationGuidesEnabled &&
            !settings.isEducationDismissed(EducationMoment.AYAH_RAIL)
    }

    fun dismissAyahRailTip() = settings.dismissEducation(EducationMoment.AYAH_RAIL)

    /** Writes (or, on blank [text], clears) the reader's note on a verse. The
     * surah is passed in rather than read from the loaded chapter so a draft
     * committed during a chapter advance still lands on the verse it was
     * written for. */
    fun writeAnnotation(surahId: Int, ayah: Int, text: String) {
        annotations.write(surahId, ayah, text)
    }

    /**
     * Long-ayah midpoint skip already issued for this ayah (0 = none).
     * Decided by intent, not [PlayerController.positionMs], because seeks are
     * async — a second FF before position catches up must not re-seek midpoint.
     */
    private var longAyahMidpointConsumed: Int = 0

    private fun transportPosition(): ReaderTransportCursor.Position? {
        val np = (player.liveNowPlaying ?: playerState.value.nowPlaying)
            ?.takeIf { it.surahId == surahId } ?: return null
        return transportCursor.current(np.ayah, player.positionMs, playerState.value.positionEvents)
    }

    /** Returns the seek target so its leaf can start turning before the clock lands. */
    fun fastForward(): ReaderInteraction.MushafPlayTarget? {
        val content = _uiState.value.content ?: return null
        val np = transportPosition() ?: return null
        // During the basmalah lead-in, skip ahead into ayah 1.
        if (np.ayah == BASMALAH_PLAYLIST_AYAH) {
            longAyahMidpointConsumed = 0
            return transportTarget(1).also { player.seekToAyah(1) }
        }
        val action = FastForwardPolicy.action(
            ayah = np.ayah,
            positionMs = np.positionMs,
            ayahCount = content.surah.ayahCount,
            midpointMs = midpointForLongAyah(np.ayah),
            midpointConsumedForAyah = longAyahMidpointConsumed,
        )
        longAyahMidpointConsumed = FastForwardPolicy.nextConsumedAyah(action)
        return when (action) {
            is FastForwardPolicy.Action.SeekToMidpoint -> {
                transportTarget(action.ayah, action.positionMs).also {
                    FastForwardPolicy.midpointSeek(
                        action,
                        timings[action.ayah].orEmpty(),
                        inkId = player.state.value.positionEvents.inkId,
                        positionIntentId = player.state.value.positionIntentId,
                        reciterId = _uiState.value.currentReciter?.id,
                    )?.let { seek -> publishWordSeekInk(seek.seed, seek.positionIntentId) }
                    player.seekToWord(action.ayah, wordEntryMs(action.positionMs))
                }
            }
            is FastForwardPolicy.Action.SeekToAyah -> {
                transportTarget(action.ayah).also { player.seekToAyah(action.ayah) }
            }
            FastForwardPolicy.Action.None -> null
        }
    }

    /** Returns the verse restart so its leaf can start turning before the clock lands. */
    fun fastBackward(): ReaderInteraction.MushafPlayTarget? {
        val np = transportPosition() ?: return null
        player.consumeRepeatBackAyah(np.ayah)?.let { lastAyah ->
            return transportTarget(lastAyah).also { player.seekToAyah(lastAyah) }
        }
        if (np.ayah == BASMALAH_PLAYLIST_AYAH) {
            return transportTarget(BASMALAH_PLAYLIST_AYAH).also { player.seekToBasmalah() }
        }
        if (np.sinceEntryMs > START_SEEK_GRACE_MS) {
            return transportTarget(np.ayah).also { player.seekToAyah(np.ayah) }
        }

        if (np.ayah > 1) {
            return transportTarget(np.ayah - 1).also { player.seekToAyah(np.ayah - 1) }
        } else if (np.ayah == 1) {
            // Restart from the basmalah lead-in when present.
            return transportTarget(player.chapterOpeningAyah).also { player.playLoadedFromAyah(1) }
        }
        return null
    }

    private fun transportTarget(ayah: Int, positionMs: Long = 0L): ReaderInteraction.MushafPlayTarget {
        // The cursor recognises its landing by the exact position the player is sent to.
        transportCursor.seek(ayah, wordEntryMs(positionMs), playerState.value.positionEvents.clockId)
        return ReaderInteraction.MushafPlayTarget(
            surahId, ayah.coerceAtLeast(1),
            if (positionMs == 0L) null else preparedTimings[ayah]?.activeInfo(positionMs)?.position,
        )
    }

    private fun midpointForLongAyah(ayah: Int): Long? =
        FastForwardPolicy.midpointMs(timings[ayah].orEmpty())

    /** Loads this surah as the playlist from [startAyah]; no-op until content
     * and reciter are ready. Returns false when not started.
     * [startWithBasmalah] prepends and begins on the everyayah basmalah clip
     * when opening a chapter from ayah 1 (not for mid-ayah word seeks). */
    private fun startSurah(
        startAyah: Int,
        startPositionMs: Long = 0L,
        preserveRepeatRange: Boolean = true,
        startWithBasmalah: Boolean = false,
        autoplay: Boolean = true,
    ): Boolean {
        val content = _uiState.value.content ?: return false
        val reciter = _uiState.value.currentReciter ?: return false
        transportCursor.clear()
        player.playSurah(
            surahId = content.surah.id,
            ayahCount = content.surah.ayahCount,
            startAyah = startAyah,
            reciter = reciter,
            surahName = content.surah.nameTransliteration,
            startPositionMs = startPositionMs,
            preserveRepeatRange = preserveRepeatRange,
            startWithBasmalah = startWithBasmalah,
            autoplay = autoplay,
        )
        return true
    }

    fun playFromAyah(ayah: Int, autoplay: Boolean = true) {
        // Not a word tap: an ordinary download wait covers the page again.
        endWordTapWait()
        // Playing a specific ayah abandons any active repeat range.
        // Chapter openings (ayah 1) include the basmalah lead-in.
        if (startSurah(
                ayah,
                preserveRepeatRange = false,
                startWithBasmalah = ayah == 1,
                autoplay = autoplay,
            )
        ) {
            rememberListened(ayah)
        }
    }

    /**
     * Starts [ayah] as close to [word] as the reciter's timings allow: the
     * word's own segment when it has one, otherwise the last segment that
     * begins before it (a word inside an unsplit span starts where that span
     * starts, not back at the top of the verse). Falls back to the verse when
     * the chapter has no timings at all.
     */
    fun playFromAyahWord(ayah: Int, word: Int?) {
        DevProfiling.recordEvent("word-tap surah=$surahId ayah=$ayah word=$word reciter=${_uiState.value.currentReciter?.id}")
        // A chapter's opening — ayah 1 at its first word — starts with the
        // basmalah lead-in, exactly as play-from-ayah-1 does. The mushaf's
        // play target is a word, and the word path used to seek straight
        // into ayah 1 and skip the bismillah.
        if (ayah == 1 && (word == null || word <= 1) && surahOpensWithBasmalahPreface(surahId)) {
            playFromAyah(ayah)
            return
        }
        if (word != null) {
            val start = startMsForWord(ayah, word)
            if (start != null) {
                seedTapInk(ayah, word)
                playFromWord(ayah, start)
                return
            }
        }
        playFromAyah(ayah)
    }

    /**
     * Lights the tapped word this frame. The 33 ms poll + highlight clock
     * settle can lag the seek by a beat, and mushaf wash only attaches to
     * an Active pack — so without this the audio starts and the ink does not.
     */
    private fun seedTapInk(ayah: Int, word: Int) {
        val segs = timings[ayah]?.takeIf { it.isNotEmpty() } ?: return
        val seg = segs.firstOrNull { it.position == word }
            ?: segs.filter { it.position <= word }.maxByOrNull { it.position }
            ?: return
        val first = segs.first()
        val opening = seg.position == first.position && seg.startMs == first.startMs
        val reciterId = _uiState.value.currentReciter?.id
        val start = if (opening && reciterId != null) {
            firstWordVoiceMs(ayah, reciterId, segs)
        } else {
            seg.startMs
        }
        val next = segs.firstOrNull { it.startMs > seg.startMs }?.position
        val duration = (seg.endMs - start).coerceAtLeast(0L)
        val seed = ActiveWord(
            ayah = ayah,
            wordPosition = word,
            startMs = start,
            durationMs = duration,
            spokenMs = duration,
            nextWordPosition = next,
            activation = player.state.value.positionEvents.inkId + 1L,
            fromTap = true,
            tapStartPosition = word,
            reciterId = reciterId,
        )
        publishWordSeekInk(seed, player.state.value.positionIntentId + 1L)
    }

    /** Word taps and midpoint skips establish their ink before Media3 can dim the page. */
    private fun publishWordSeekInk(seed: ActiveWord, positionIntentId: Long) {
        wordInk.seed(seed, positionIntentId = positionIntentId)
        tapVoiceJob?.cancel()
        tapAwaitingVoice.value = true
        tapVoiceJob = viewModelScope.launch {
            val wait = WordTapVoiceWait(seed.activation)
            // Bounded: a seek that never plays cannot hold the cover off forever.
            withTimeoutOrNull(WORD_TAP_VOICE_WAIT_MAX_MS) {
                player.state.first { wait.heard(it.positionEvents.inkId, it.isPlaying, it.isBuffering) }
            }
            tapAwaitingVoice.value = false
        }
        viewModelScope.launch {
            val timeout = WordTapConfirmationTimeout(2_000)
            while (wordInk.awaiting(seed)) {
                if (timeout.expired(player.state.value.isBuffering, android.os.SystemClock.uptimeMillis())) {
                    wordInk.expire(seed)
                    break
                }
                delay(100)
            }
        }
    }

    /** Timing start of [word] in [ayah], or of the nearest segment before it. */
    fun startMsForWord(ayah: Int, word: Int): Long? {
        val segments = timings[ayah]?.takeIf { it.isNotEmpty() } ?: return null
        val exact = segments.firstOrNull { it.position == word }
        if (exact != null) {
            val first = segments.first()
            val reciterId = _uiState.value.currentReciter?.id
            if (reciterId != null &&
                exact.position == first.position &&
                exact.startMs == first.startMs
            ) {
                return firstWordVoiceMs(ayah, reciterId, segments)
            }
            return exact.startMs
        }
        return segments.filter { it.position <= word }.maxByOrNull { it.position }?.startMs
    }

    /** Plays from the word whose voice begins at [positionMs] ([wordEntryMs]). */
    fun playFromWord(ayah: Int, positionMs: Long) {
        val reciter = _uiState.value.currentReciter ?: return
        transportCursor.clear()
        val np = playerState.value.nowPlaying
        // Keep the loop when the tapped verse is inside the active range;
        // only abandon it when the user jumps outside.
        val keepRepeat = playerState.value.repeatRange?.let { ayah in it } == true
        // Always restart ink: tap-to-play must re-run the wash even when the
        // same word stays Active or the seek is shorter than the jitter hold.
        val seekMs = wordEntryMs(positionMs)
        highlightSession.acceptNextSample()
        if (np != null && np.surahId == surahId && np.reciterId == reciter.id) {
            if (!keepRepeat) player.clearRepeatRange()
            player.seekToWordAndPlay(ayah, seekMs)
            rememberListened(ayah)
        } else if (startSurah(ayah, startPositionMs = seekMs, preserveRepeatRange = keepRepeat)) {
            rememberListened(ayah)
        }
    }

    /**
     * Autoplay's hand-off while another chapter than [finished] is on the
     * page: [next] starts with its basmalah and the page stays the reader's.
     * Nothing is loaded into the reader, whose bar and pill already speak for
     * a voice elsewhere, unless [next] is the very chapter being read.
     */
    fun playOnElsewhere(finished: Int, next: Int) {
        viewModelScope.launch {
            val surah = repository.surahs().firstOrNull { it.id == next } ?: return@launch
            val reciter = currentReciter(repository.reciters())
            // Something else was started while the names were read.
            if (player.state.value.finishedSurahId != finished) return@launch
            transportCursor.clear()
            player.playSurah(
                surahId = surah.id,
                ayahCount = surah.ayahCount,
                startAyah = 1,
                reciter = reciter,
                surahName = surah.nameTransliteration,
                preserveRepeatRange = false,
                startWithBasmalah = true,
            )
            settings.updateListeningPosition(surah.id, 1)
        }
    }

    /** The chapter the reader is on, or is on its way to. */
    val pageSurahId: Int get() = surahId

    /** Resume a loaded playlist from [ayah] and mark it as listened. */
    fun playLoadedFromAyah(ayah: Int) {
        transportCursor.clear()
        player.playLoadedFromAyah(ayah)
        rememberListened(ayah)
    }

    /**
     * Focus / scroll / rail target changed.
     * Bookmark "this verse" uses the focused ayah; does not touch Continue
     * Listening or the green ribbon (both track verses actually recited).
     */
    fun onAyahBecameActive(ayah: Int) {
        if (ayah < 1) return
        focusedAyah = ayah
    }

    /**
     * The verse currently being recited advanced (or play started on it).
     * Updates Continue Listening and green — never call for bare scroll/jump.
     */
    fun onListenedAyah(ayah: Int) {
        rememberListened(ayah)
    }

    /** A held pause makes its exact media verse the durable Continue / green target. */
    fun onPausedAyah(pausedSurahId: Int, ayah: Int) {
        if (pausedSurahId !in 1..114 || ayah < 1) return
        if (surahId == pausedSurahId) focusedAyah = ayah
        settings.updateListeningPosition(pausedSurahId, ayah)
    }

    /** Persist the shared Continue / green target for a verse actually heard. */
    private fun rememberListened(ayah: Int) {
        if (surahId in 1..114 && ayah >= 1) {
            focusedAyah = ayah
            settings.updateListeningPosition(surahId, ayah)
        }
    }

    /**
     * Best-effort verse for Assistant "bookmark this": the loaded chapter and
     * the verse under the reading line (scroll / jump / playback focus).
     */
    fun currentVerseForBookmark(): Pair<Int, Int>? {
        val surah = surahId.takeIf { it in 1..114 } ?: return null
        return surah to focusedAyah.coerceAtLeast(1)
    }

    /**
     * Captures this chapter's playhead (playing or paused) so the root viewer
     * can restore a full surah queue after word audition. Pauses only when
     * audio is live. Null when the player is not on this chapter.
     */
    fun pauseForRootViewer(): ReaderPlaybackSnapshot? {
        val state = playerState.value
        val nowPlaying = player.liveNowPlaying ?: state.nowPlaying ?: return null
        if (nowPlaying.surahId != surahId) return null
        val snapshot = ReaderPlaybackSnapshot(
            ayah = nowPlaying.ayah,
            positionMs = player.positionMs,
            repeatMode = state.repeatMode,
            repeatRange = state.repeatRange,
            speed = state.speed,
            wasPlaying = state.isPlaying,
        )
        if (state.isPlaying) player.pause()
        return snapshot
    }

    /**
     * Restores the full chapter playlist displaced by the root viewer's
     * audition. Auto-plays only when [ReaderPlaybackSnapshot.wasPlaying].
     */
    fun resumeAfterRootViewer(snapshot: ReaderPlaybackSnapshot) {
        val playlistAyah = snapshot.ayah.coerceAtLeast(1)
        if (!startSurah(
                startAyah = playlistAyah,
                startPositionMs = snapshot.positionMs,
                preserveRepeatRange = false,
                startWithBasmalah = snapshot.ayah == BASMALAH_PLAYLIST_AYAH,
                autoplay = snapshot.wasPlaying,
            )
        ) return
        player.setSpeed(snapshot.speed)
        val range = snapshot.repeatRange
        if (range != null) {
            player.setRepeatRange(range.first, range.last, repeatEndPositionFor(range.last))
        } else {
            player.setRepeatMode(snapshot.repeatMode)
        }
    }

    /** One of Player.REPEAT_MODE_*; always leaves range-repeat behind. */
    fun setRepeatMode(mode: Int) {
        if (mode == Player.REPEAT_MODE_ONE) {
            val ayah = playerState.value.nowPlaying
                ?.takeIf { it.surahId == surahId }
                ?.ayah
                ?.coerceAtLeast(1)
                ?: settings.settings.value.lastAyah
            setRepeatRange(ayah, ayah)
            return
        }
        player.clearRepeatRange()
        player.setRepeatMode(mode)
    }

    /** Back while the voice is in another chapter: restarts its verse, then steps to the one before. */
    fun fastBackwardElsewhere() {
        val ayah = player.liveNowPlaying?.ayah ?: return
        val heardMs = ReaderTransportCursor.heardMs(player.positionMs, playerState.value.positionEvents)
        when {
            heardMs <= START_SEEK_GRACE_MS -> player.previous()
            ayah == BASMALAH_PLAYLIST_AYAH -> player.seekToBasmalah()
            else -> player.seekToAyah(ayah)
        }
    }

    /**
     * The bar's repeat while the voice is in another chapter: the sheet sets
     * verses of the chapter on the page, so the loaded one steps through its
     * modes as it does from Home.
     */
    fun cycleRepeatElsewhere() {
        val state = playerState.value
        val mode = BackToPlaying.nextRepeatMode(state.repeatMode, ranged = state.repeatRange != null)
        player.clearRepeatRange()
        player.setRepeatMode(mode)
    }

    /**
     * Loops ayahs [from]..[to]. If already playing inside that range, keep the
     * current position (do not seek back to the first ayah). Otherwise start
     * the surah from [from].
     */
    fun setRepeatRange(from: Int, to: Int) {
        val content = _uiState.value.content ?: return
        val start = from.coerceIn(1, content.surah.ayahCount)
        val end = to.coerceIn(start, content.surah.ayahCount)
        val reciter = _uiState.value.currentReciter
        val np = playerState.value.nowPlaying
        val playingInRange = playerState.value.isPlaying &&
            reciter != null &&
            np != null &&
            np.surahId == surahId &&
            np.reciterId == reciter.id &&
            np.ayah in start..end
        if (!playingInRange) {
            if (!startSurah(start, preserveRepeatRange = false)) return
            rememberListened(start)
        }
        player.setRepeatRange(start, end, repeatEndPositionFor(end))
    }

    private fun repeatEndPositionFor(ayah: Int): Long? =
        timings[ayah]?.lastOrNull()?.endMs

    fun cycleSpeed() {
        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f)
        val current = playerState.value.speed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
        player.setSpeed(speeds[(idx + 1).mod(speeds.size)])
    }

    companion object {
        /** Longest a word tap may hold the stream-wait cover off. */
        private const val WORD_TAP_VOICE_WAIT_MAX_MS = 30_000L
        private const val TICK_MS = 33L
        private const val PAUSED_TICK_MS = 250L
        /**
         * Back restarts the verse once it has been heard this long, measured
         * from where its voice began when known; sooner, Back goes to the
         * previous verse. 1.5 s until 2026-12-25, when the user found Back
         * still leaving the verse too readily and chose 1.3 s.
         */
        private const val START_SEEK_GRACE_MS = 1_300L
        /** Suppress 33 ms player-position jitter without a seconds-long drift. */
    }
}

/**
 * Pure ayah-handoff lead: when playback is in the final [leadMs] of an ayah's
 * recitation span, report the *next* ayah so focus and ink-prepare can start
 * early. Session-tunable via [InkEngine.fadeLeadMs] (Ink Lab → Highlight).
 *
 * [endMs] should be the last word's end (not media-file duration) so trailing
 * encoded silence does not hide the lead entirely.
 */
internal object FadeLead {
    fun ayahWithFadeLead(
        ayah: Int,
        isPlaying: Boolean,
        positionMs: Long,
        endMs: Long,
        leadMs: Long,
        ayahCount: Int,
        repeatRangeLast: Int?,
    ): Int {
        if (!isPlaying) return ayah
        if (repeatRangeLast != null && ayah >= repeatRangeLast) return ayah
        if (ayah >= ayahCount) return ayah
        if (endMs <= 0L) return ayah
        val lead = leadMs.coerceAtLeast(0L)
        // Once inside the lead window, stay advanced through trailing silence
        // (position past endMs) until the media item itself advances.
        val remaining = endMs - positionMs
        return if (remaining <= lead) ayah + 1 else ayah
    }
}

private fun verseAudioUrl(reciters: List<Reciter>, reciterId: Int, surahId: Int, ayah: Int): String? {
    val reciter = reciters.firstOrNull { it.id == reciterId } ?: return null
    return if (ayah == BASMALAH_PLAYLIST_AYAH) reciter.audioUrl(SURAH_FATIHA, 1) else reciter.audioUrl(surahId, ayah)
}

/** Files whose pauses should be known before they play: the verse playing and the next two, by the voice queued. */
internal fun englishPauseUrls(playing: NowPlaying?, ui: ReaderUiState): List<String> {
    val np = playing ?: return emptyList()
    // Never past the surah's end.
    val last = ui.content?.takeIf { it.surah.id == np.surahId }?.surah?.ayahCount ?: np.ayah
    return (np.ayah..minOf(np.ayah + 2, last)).mapNotNull { verseAudioUrl(ui.reciters, np.reciterId, np.surahId, it) }
}

package com.beautifulquran.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.HighlightFrame
import com.beautifulquran.domain.HighlightWashWindow
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.playback.NowPlaying
import kotlin.math.roundToInt

/**
 * The reciter's voice as one word's light: its [LightGraph], looked up at the
 * moment being heard. It keeps no clock of its own; the ink's is the one read,
 * and only by a word whose light moves. A look-up that comes to the same
 * brightness as the last redraws nothing.
 */
internal class VoiceLight(private val now: State<Long>) {
    /** Brightness of the word's light: 1 at rest, over it on a crest or a climb, under it in a trough or a fall. */
    val level: Float get() = levelOf(now.value)

    /** How hot the light has become ([LightGraph.heat]); 0 without light ink. */
    val heat: Float get() = now.value.toInt() / FINE

    companion object {
        /** Steps of brightness smaller than this are not seen, so not drawn. */
        const val FINE = 1000f
        val REST = pack(1f, 0f)
        val Still = VoiceLight(mutableLongStateOf(REST))

        fun levelOf(packed: Long): Float = (packed shr 32).toInt() / FINE

        fun pack(level: Float, heat: Float): Long =
            ((level * FINE).roundToInt().toLong() shl 32) or ((heat * FINE).roundToInt().toLong() and 0xFFFF_FFFFL)
    }
}

/** One saying of a word: when it is said, and from when the reciter holds a letter of it. */
internal class SaidWord(
    val position: Int,
    private val verse: NowPlaying,
    private val window: HighlightWashWindow,
    private val speed: Float,
    /** Null where tajweed holds nothing, or the view has no letters to hold. */
    private val heldFromMs: Float?,
) {
    private var over = false
    /** The light it was last given. */
    var last = VoiceLight.REST
        private set
    /** Read before its voice was known: its light then comes in from rest, not mid-way. */
    private var waited = false
    private var fromMs = Float.NEGATIVE_INFINITY

    /** Whether the verse's voice is known yet. */
    val heard: Boolean get() = TarjiVersePulse.light(verse) != null

    private var made: Triple<TarjiVersePulse.VerseLight, InkEngine.Tuning, LightGraph?>? = null

    /** Its light, once the verse's recording has been read. Kept until that or a dial changes. */
    fun graph(): LightGraph? {
        val t = InkEngine.tuning
        val light = TarjiVersePulse.light(verse) ?: return null.also { waited = true }
        made?.let { if (it.first === light && it.second === t) return it.third }
        val start = window.startMs.toFloat()
        return lightGraph(
            light.voice, start, start + window.durationMs, light.eventsOf(position, start),
            heldFromMs, t.activeLightInk?.held ?: 0f, t, speed,
        ).also { made = Triple(light, t, it) }
    }

    /** The light at [frame]'s moment; where it last stood when [frame] is another performance's. */
    fun at(graph: LightGraph, frame: HighlightFrame): Long {
        if (!window.matches(frame)) return last
        // What is drawn now is seen a frame later.
        val ms = frame.heardMs + (DISPLAY_LEAD_MS - InkEngine.tuning.tarjiEarDelayMs) * speed
        if (waited) {
            waited = false
            fromMs = ms
        }
        over = ms > graph.endMs
        val here = ((ms - fromMs) / LATE_FADE_MS).coerceIn(0f, 1f)
        val heat = if (InkEngine.tuning.activeLightInk != null) graph.heatAt(ms) else 0f
        last = if (over) VoiceLight.REST else VoiceLight.pack(1f + (graph.levelAt(ms) - 1f) * here, heat * here)
        return last
    }

    /** [active] or drying, the light now; reads the frame only while there is light to move. */
    fun now(active: Boolean, timeline: HighlightTimeline): Long {
        // The shipped glimmer dries still; light ink stays with the voice, which the ink runs ahead of.
        if (over || !active && InkEngine.tuning.activeLightInk == null) return VoiceLight.REST
        val graph = graph() ?: return VoiceLight.REST
        return at(graph, timeline.frame() ?: return last)
    }

    private companion object {
        const val DISPLAY_LEAD_MS = 12f
        const val LATE_FADE_MS = 200f
    }
}

/** [word] as it is being said, for its light. [holdsLetters] false gives it a tremble's light only. */
internal fun saidWord(
    verse: Ayah,
    word: ActiveWord,
    arabic: String,
    voicedMs: Int?,
    speed: Float,
    segments: List<Segment>?,
    stops: Boolean,
    prevArabic: String?,
    holdsLetters: Boolean,
): SaidWord? {
    val reciter = word.reciterId ?: return null
    val window = mediaWashWindow(verse, word, voicedMs, speed) ?: return null
    val hold = if (!holdsLetters) null else TajweedPacing.holds(arabic, window.voicedMs.toFloat(),
        segments?.let { verseBeatMs(verse.words, it) }, stops, prevArabic).firstOrNull()
    val end = window.startMs + window.durationMs
    val heldFrom = hold?.let {
        // Voiced time into the word, as a moment of the recording: a pause before the letter is not part of it.
        (window.startMs..end step 10L).firstOrNull { ms -> window.progressAt(ms) * window.voicedMs >= it.startMs }
    }
    return SaidWord(word.wordPosition, NowPlaying(verse.surahId, verse.number, reciter), window, speed, heldFrom?.toFloat())
}

/**
 * The light of the word being [said], and of one just said while it dries. The
 * voice is still in a word when the ink, which leads it, goes on to the next.
 */
@Composable
internal fun rememberVoiceLight(active: Boolean, said: SaidWord?): VoiceLight {
    val timeline = LocalHighlightTimeline.current
    val latest = remember { mutableStateOf<SaidWord?>(null) }
    val saying = remember { mutableStateOf(active) }
    // Only ever written here: read, they would have the whole verse composed
    // again each time a word begins. The drawing reads them.
    if (active) {
        latest.value = said
        if (said != null) InkEngine.litWord = said
    }
    saying.value = active
    return remember(timeline) {
        VoiceLight(derivedStateOf { latest.value?.now(saying.value, timeline) ?: VoiceLight.REST })
    }
}

/** Ink Lab: carries the voice along a marked candidate's pulse line while it is said. */
@Composable
internal fun FollowPulseTrace(trace: InkEngine.TarjiTrace) {
    val timeline = LocalHighlightTimeline.current
    LaunchedEffect(trace, timeline) {
        try {
            snapshotFlow { timeline.frame()?.heardMs }.collect { heardMs ->
                if (heardMs != null && trace.spanMs > 0f) {
                    trace.played = ((heardMs - trace.startMs) / trace.spanMs).coerceIn(0f, 1f)
                }
            }
        } finally {
            trace.played = 0f
        }
    }
}

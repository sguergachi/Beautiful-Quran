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

/** One saying of a word ([SpokenLight]), in the verse and performance it is said in. */
internal class SaidWord(
    val position: Int,
    private val verse: NowPlaying,
    private val window: HighlightWashWindow,
    speed: Float,
    heldFromMs: Float?,
) {
    private val spoken = SpokenLight(position, window, speed, heldFromMs)
    /** The light it was last given. */
    val last: Long get() = VoiceLight.pack(spoken.level, spoken.heat)

    /** Whether the verse's voice is known yet. */
    val heard: Boolean get() = TarjiVersePulse.light(verse) != null

    /** Its light, once the verse's recording has been read. */
    fun graph(): LightGraph? = spoken.graph(TarjiVersePulse.light(verse), InkEngine.tuning)

    /** The light at [frame]'s moment; where it last stood when [frame] is another performance's. */
    fun at(graph: LightGraph, frame: HighlightFrame): Long {
        if (window.matches(frame)) spoken.hear(graph, frame.heardMs.toFloat(), InkEngine.tuning)
        return last
    }

    /** [active] or drying, the light now; reads the frame only while there is light to move. */
    fun now(active: Boolean, timeline: HighlightTimeline): Long {
        if (!spoken.moves(active, InkEngine.tuning)) return VoiceLight.REST
        val graph = graph() ?: return VoiceLight.REST
        return at(graph, timeline.frame() ?: return last)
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
    val heldFrom = if (!holdsLetters) null else heldFromMs(
        arabic, window, segments?.let { verseBeatMs(verse.words, it) }, stops, prevArabic)
    return SaidWord(word.wordPosition, NowPlaying(verse.surahId, verse.number, reciter), window, speed, heldFrom)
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

package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.HighlightWashWindow
import com.beautifulquran.domain.InkKnobs
import com.beautifulquran.domain.TajweedPacing

/**
 * One saying of a word as light: its [LightGraph], once the verse's recording
 * has been read, and where in it the voice is now. It keeps no clock of its
 * own; the ink's is the one it is told.
 */
class SpokenLight(
    val position: Int,
    private val window: HighlightWashWindow,
    private val speed: Float,
    /** From when the reciter holds a letter of it ([heldFromMs]); null where nothing is held. */
    private val heldFromMs: Float?,
) {
    /** Brightness the word was last given: 1 at rest, over it on a crest or a climb, under it in a trough or a fall. */
    var level = 1f
        private set
    /** How hot that has made the light ([LightGraph.heat]); 0 without light ink. */
    var heat = 0f
        private set
    private var over = false
    /** Read before its voice was known: its light then comes in from rest, not mid-way. */
    private var waited = false
    private var fromMs = Float.NEGATIVE_INFINITY
    private var made: Triple<VerseLight, InkKnobs, LightGraph?>? = null

    /** Its light, null while [light] is, or when the voice does nothing in it. Kept until that or a dial changes. */
    fun graph(light: VerseLight?, t: InkKnobs): LightGraph? {
        if (light == null) return null.also { waited = true }
        made?.let { if (it.first === light && it.second === t) return it.third }
        val start = window.startMs.toFloat()
        return lightGraph(
            light.voice, start, start + window.durationMs, light.eventsOf(position, start),
            heldFromMs, t.activeLightInk?.held ?: 0f, t, speed,
        ).also { made = Triple(light, t, it) }
    }

    /** Whether there is light to move: [active], or still drying. */
    fun moves(active: Boolean, t: InkKnobs): Boolean =
        // The plain glimmer dries still; light ink stays with the voice, which the ink runs ahead of.
        !over && (active || t.activeLightInk != null)

    fun rest() {
        level = 1f
        heat = 0f
    }

    /** Sets [level] and [heat] for the moment [heardMs] of the recording is heard. */
    fun hear(graph: LightGraph, heardMs: Float, t: InkKnobs) {
        // What is drawn now is seen a frame later.
        val ms = heardMs + (DISPLAY_LEAD_MS - t.tarjiEarDelayMs) * speed
        if (waited) {
            waited = false
            fromMs = ms
        }
        over = ms > graph.endMs
        if (over) return rest()
        val here = ((ms - fromMs) / LATE_FADE_MS).coerceIn(0f, 1f)
        level = 1f + (graph.levelAt(ms) - 1f) * here
        heat = if (t.activeLightInk != null) graph.heatAt(ms) * here else 0f
    }

    private companion object {
        const val DISPLAY_LEAD_MS = 12f
        const val LATE_FADE_MS = 200f
    }
}

/**
 * When, on the recording's clock, the reciter begins to hold a letter of
 * [arabic] said in [window]; null where tajweed holds nothing. [stops] and
 * [prevArabic] as in [TajweedPacing.holds].
 */
fun heldFromMs(
    arabic: String, window: HighlightWashWindow, beatMs: Float?, stops: Boolean, prevArabic: String?,
): Float? {
    val hold = TajweedPacing.holds(arabic, window.voicedMs.toFloat(), beatMs, stops, prevArabic).firstOrNull() ?: return null
    // Voiced time into the word, as a moment of the recording: a pause before the letter is not part of it.
    return (window.startMs..window.startMs + window.durationMs step 10L)
        .firstOrNull { ms -> window.progressAt(ms) * window.voicedMs >= hold.startMs }?.toFloat()
}

/** The reciter's beat over the words before the verse's last ([TajweedPacing.beatMs]). */
fun verseBeatMs(words: List<Word>, segments: List<Segment>): Float? {
    val closing = words.lastOrNull()?.position ?: return null
    val arabic = words.associate { it.position to it.arabic }
    return TajweedPacing.beatMs(segments.mapNotNull { s ->
        if (s.position == closing) null else arabic[s.position]?.let { it to s.endMs - s.startMs }
    })
}

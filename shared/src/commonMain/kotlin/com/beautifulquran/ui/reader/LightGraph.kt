package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.InkKnobs
import com.beautifulquran.domain.InkPolicy
import com.beautifulquran.playback.VerseVoice
import com.beautifulquran.playback.VoiceEvent
import com.beautifulquran.ui.theme.GLINT_NOMINAL_PULSE_HZ
import com.beautifulquran.ui.theme.glintLightLevel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** One word's brightness from beginning to end, on the player's clock ([lightGraph]). */
class LightGraph(val startMs: Float, val stepMs: Float, val level: FloatArray, val heat: FloatArray) {
    val endMs: Float get() = startMs + level.lastIndex * stepMs

    fun levelAt(ms: Float): Float = read(level, ms)

    /** How hot the brightness has made the light: [level], slowly. 0 at rest, 1 at a full climb. */
    fun heatAt(ms: Float): Float = read(heat, ms)

    private fun read(line: FloatArray, ms: Float): Float {
        val at = ((ms - startMs) / stepMs).coerceIn(0f, line.lastIndex.toFloat())
        val i = at.toInt().coerceAtMost(line.lastIndex - 1)
        return line[i] + (line[i + 1] - line[i]) * (at - i)
    }
}

/**
 * How bright a word is at every moment of being said: the one place the voice
 * becomes light (docs/LIGHT_INK.md). Pure, and worked out once a word, from a
 * recording already read ([VerseVoice]); drawing only looks up "now".
 *
 * Two things the voice does move it, and they add:
 *  - it **trembles** ([events], the tarjīʿ that are this word's): the light is
 *    brighter on every crest of sound and dimmer in every trough;
 *  - it **climbs and falls** from [heldFromMs], where the reciter begins to
 *    hold a letter: brightest exactly where the voice stands highest, a little
 *    under rest where it sinks below where the hold began.
 *
 * The whole recording is in hand, so all smoothing looks both ways: nothing
 * here is late, and a crest of light is a crest of sound. Null when the voice
 * does neither.
 */
fun lightGraph(
    voice: VerseVoice,
    startMs: Float,
    endMs: Float,
    events: List<VoiceEvent>,
    heldFromMs: Float?,
    /** How much of a climb shows; 0 leaves only the tremble. */
    held: Float,
    t: InkKnobs,
    speed: Float = 1f,
): LightGraph? {
    val contour = voice.contour?.takeIf { heldFromMs != null && held > 0f }
    if (voice.size < 2 || events.isEmpty() && contour == null) return null
    val first = (voice.hopAt(minOf(startMs, events.minOfOrNull { it.startMs } ?: startMs)) - 1).coerceAtLeast(0)
    val last = voice.hopAt(endMs + if (contour == null) MARGIN_MS else SETTLED_MS)
    if (last <= first) return null
    val step = voice.msAt(1) - voice.msAt(0)

    val tremble = FloatArray(last - first + 1)
    val until = voice.hopAt(endMs)
    for (event in events) for (hop in maxOf(event.first, first)..minOf(event.last, until)) {
        tremble[hop - first] = InkPolicy.resonance(
            voice.pulse[hop], voice.gain[hop], t.glintResonanceDepth, t.glintResonance)
    }
    smooth(tremble, bothWays(t.tarjiLightSmoothMs * speed) / step)

    val climb = FloatArray(tremble.size)
    if (contour != null) {
        val from = heldFromMs!!
        val stood = contour.heightAt(from)
        val lastMs = contour.lastHeard(from, endMs)
        val left = climbOf(contour.heightAt(lastMs) - stood)
        for (i in climb.indices) {
            val ms = voice.msAt(first + i)
            climb[i] = held * when {
                ms < from -> 0f
                ms <= lastMs -> climbOf(contour.heightAt(ms) - stood)
                // Let go, it settles.
                else -> left * exp((lastMs - ms) / SETTLES_MS)
            }
        }
    }

    // Added as swings of the light, not summed first: a trough on a climb is no deeper than one at rest.
    fun swing(by: Float) = glintLightLevel(by, t.glintBrightness, t.tarjiLightRise, t.tarjiLightFall) - 1f
    val level = FloatArray(climb.size) { 1f + swing(tremble[it]) + swing(climb[it]) }
    if (level.none { abs(it - 1f) > UNSEEN }) return null
    val full = swing(1f)
    val heat = FloatArray(level.size) { if (full > 0f) (level[it] - 1f) / full else 0f }
    smooth(heat, HEAT_MS / step)
    return LightGraph(voice.msAt(first), step, level, heat)
}

/**
 * The words of a verse each tremble lights: [sayings] are their spans, in
 * order. Whether a word may tremble is the voice's to say, never its spelling's:
 * a reciter holds what no long madd or ghunnah is written on, and stops where
 * no verse ends. A tremble is one word's, the one it is said in for longest; it
 * may be caught a little before that word's own mark ([MARK_MS]: marks are not
 * that exact). Another word has a share only if more of it is said there than
 * marks can be wrong by: less is the word before, still ringing. A word shows
 * one real tremble: after it, a consonant or the room's echo cannot light it
 * again, though a slight one before it (often the syllable's own attack) does
 * not use it up.
 */
fun eventsOf(voice: VerseVoice, sayings: List<ClosedFloatingPointRange<Float>>): List<List<VoiceEvent>> {
    val given = List(sayings.size) { ArrayList<VoiceEvent>() }
    val shares = ArrayList<Pair<Int, VoiceEvent>>()
    // Trembles that follow on without the voice settling between them are one to the eye.
    fun spent(word: Int, by: VoiceEvent) = by.first - 1 > (given[word].lastOrNull()?.last ?: by.first) && given[word].any { event ->
        (maxOf(event.first, voice.hopAt(sayings[word].start))..minOf(event.last, voice.hopAt(sayings[word].endInclusive)))
            .any { voice.gain[it] >= SPENDS }
    }
    for (event in voice.events) {
        val owner = sayings.indices.filter { i ->
            event.startMs >= sayings[i].start - MARK_MS && shared(event, sayings[i]) > 0f && !spent(i, event)
        }.maxByOrNull { shared(event, sayings[it]) } ?: continue
        given[owner] += event
        for (i in sayings.indices) if (i != owner && shared(event, sayings[i]) > MARK_MS && !spent(i, event)) {
            // Only as much as is said in it: the ink is in a word before the voice is.
            val first = maxOf(event.first, voice.hopAt(sayings[i].start))
            shares += i to VoiceEvent(first, event.last, voice.msAt(first), event.endMs)
        }
    }
    // Only now: a share does not use up the word's own.
    for ((word, share) in shares) given[word] += share
    return given
}

/** A verse's voice shared out among the words it is said in. */
class VerseLight(val voice: VerseVoice, sayings: List<Segment>) {
    private val sayings = sayings.sortedBy { it.startMs }
    private val given = eventsOf(voice, this.sayings.map { it.startMs.toFloat()..it.endMs.toFloat() })

    /** The trembles that are word [position]'s, in the saying of it nearest [startMs]. */
    fun eventsOf(position: Int, startMs: Float): List<VoiceEvent> =
        sayings.indices.filter { sayings[it].position == position }
            .minByOrNull { abs(sayings[it].startMs - startMs) }?.let(given::get).orEmpty()
}

private fun shared(event: VoiceEvent, said: ClosedFloatingPointRange<Float>): Float =
    minOf(event.endMs, said.endInclusive) - maxOf(event.startMs, said.start)

/** A climb as light: true to small ones, easing off as they grow, and never moving where the highest is. */
private fun climbOf(height: Float): Float {
    val eased = height / sqrt(1f + (height / CLIMB_MOST) * (height / CLIMB_MOST))
    return if (eased > 0f) eased else eased * CLIMB_FALL
}

/**
 * The time constant that, run forward and back, softens a tarjīʿ exactly as
 * much as one pass of [smoothMs] does: the dial keeps its meaning, less the lag.
 */
private fun bothWays(smoothMs: Float): Float {
    val omega = 2f * PI.toFloat() * GLINT_NOMINAL_PULSE_HZ / 1000f
    return sqrt(sqrt(1f + (omega * smoothMs) * (omega * smoothMs)) - 1f) / omega
}

/** Low-pass by a time constant of [steps], forward then back, so nothing moves in time. */
private fun smooth(line: FloatArray, steps: Float) {
    if (steps <= 0f) return
    val keep = exp(-1f / steps)
    for (i in 1..line.lastIndex) line[i] = line[i] + (line[i - 1] - line[i]) * keep
    for (i in line.lastIndex - 1 downTo 0) line[i] = line[i] + (line[i + 1] - line[i]) * keep
}

private const val MARK_MS = 600f
/** Gain at which a tremble has been seen, if its word is being said. */
private const val SPENDS = 0.3f
/** What is kept past a word's end for the light to come to rest in. */
private const val MARGIN_MS = 300f
private const val SETTLED_MS = 2_400f
private const val SETTLES_MS = 600f
private const val HEAT_MS = 150f
/** The most a climb can come to, in full climbs. */
private const val CLIMB_MOST = 1.6f
/** How much of a fall shows, against a climb. */
private const val CLIMB_FALL = 0.4f
private const val UNSEEN = 0.002f

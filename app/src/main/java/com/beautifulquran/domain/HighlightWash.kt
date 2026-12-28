package com.beautifulquran.domain

/** A captured occurrence window on the calibrated media clock, independent of frame rate. */
data class HighlightWashWindow(
    val surah: Int,
    val ayah: Int,
    val inkGeneration: Long,
    val startMs: Long,
    val durationMs: Long,
    val reciterId: Int? = null,
    /**
     * The reciter's audible pauses on the same media clock (read from the
     * verse's audio, [com.beautifulquran.ui.reader.EnglishPauses]). Silence is
     * not part of a word: inside these the ink does not move. Empty keeps the
     * plain timing clock.
     */
    val quiet: List<LongRange> = emptyList(),
    /**
     * Shortest media time the gloss under the word takes to fade in
     * ([glossProgressAt]); 0 fades it with the voice. Past the Arabic's end the
     * window stays alive until the gloss has finished too ([settledAt]).
     */
    val glossMinMs: Long = 0L,
    /**
     * End of the word's own timed voice on the media clock, or null for the
     * window's end. Pauses past it are not this word's to gate: the visual
     * stretch past its timing is the next word's voice, and a paced word's
     * letter curve already rests through its timed gap.
     */
    val voicedEndMs: Long? = null,
    /**
     * When set, the ink waits until here to begin (a rewind is still crossing
     * the word), whatever the pauses say, and then has at least half the
     * word's length for a soft wash. A verse's first word sets it to
     * [startMs]: nothing to wait for, only [openShare] to skip.
     */
    val holdUntilMs: Long? = null,
    /** The share of the wash already run when ink held by [holdUntilMs] begins: its slow, unseen start. */
    val openShare: Float = 0f,
) {
    private val inkStartMs: Long = maxOf(startMs, holdUntilMs ?: startMs)
    private val inkDurationMs: Long = if (inkStartMs == startMs) durationMs
        else maxOf(startMs + durationMs - inkStartMs, durationMs / 2)
    private val gate: VoiceGate? by lazy { VoiceGate.of(inkStartMs, inkDurationMs, quiet, voicedEndMs) }

    /** How long the reciter sounds inside this window: all of it, less the pauses the ink stands still in. */
    val voicedMs: Long get() = gate?.audibleMs ?: durationMs.coerceAtLeast(0L)

    fun matches(frame: HighlightFrame): Boolean = frame.item.surah == surah && frame.item.ayah == ayah &&
        frame.inkGeneration == inkGeneration && (reciterId == null || frame.item.reciter == reciterId)

    fun progress(frame: HighlightFrame): Float = progressAt(frame.inkMs)

    /** Progress at ink time [inkMs]: audible milliseconds only, when the voice's pauses are known. */
    fun progressAt(inkMs: Long): Float {
        if (holdUntilMs == null || openShare <= 0f) return washAt(inkMs)
        return if (inkMs < inkStartMs) 0f else openShare + (1f - openShare) * washAt(inkMs)
    }

    private fun washAt(inkMs: Long): Float {
        if (inkDurationMs <= 0L) return if (inkMs >= inkStartMs) 1f else 0f
        gate?.let { return it.progress(inkMs) }
        return ((inkMs - inkStartMs).toDouble() / inkDurationMs).toFloat().coerceIn(0f, 1f)
    }

    /**
     * The gloss's linear clock at [inkMs]: the voiced milliseconds so far — a
     * pause holds it like the Arabic — and, once the voice has stopped, plain
     * time, over the voiced length or [glossMinMs], whichever is longer. So a
     * short word's gloss settles on after its Arabic instead of finishing in a
     * blink, and a pause after the word still lets it finish.
     */
    fun glossProgressAt(inkMs: Long): Float {
        val g = gate
        val voiced = g?.audibleMs ?: inkDurationMs.coerceAtLeast(0L)
        val voiceEnd = g?.voiceEndMs ?: (inkStartMs + inkDurationMs)
        val span = maxOf(voiced, glossMinMs)
        if (span <= 0L) return if (inkMs >= startMs) 1f else 0f
        // Not [progressAt]: [openShare] skips the moving edge's unseen toe, and a gloss has no edge.
        val elapsed = if (inkMs < voiceEnd) (washAt(inkMs) * voiced).toDouble()
            else (voiced + (inkMs - voiceEnd)).toDouble()
        return (elapsed / span).toFloat().coerceIn(0f, 1f)
    }

    /** Both the Arabic and its gloss have finished: the residual may be released. */
    fun settledAt(inkMs: Long): Boolean = progressAt(inkMs) >= 1f && glossProgressAt(inkMs) >= 1f
}

/**
 * A word's clock that counts only the time the reciter is sounding.
 *
 * Word timings are contiguous, so a breath or a waqf pause sits inside the
 * word on one side of it. Spread over the timed span, the ink would creep
 * through the silence and then hurry the voiced letters. Here progress is
 * audible time so far over the word's audible time: it stands still in a
 * pause, starts when sound starts and finishes when the voice stops.
 *
 * A scrap of sound under [CARRIED_TAIL_MS] at the very start of the word,
 * running straight into a pause, is the previous word's decaying echo (the
 * timing boundary fell on it), not this word's voice: it counts as silence.
 * When the pauses would leave less than [MIN_AUDIBLE_MS] or [MIN_AUDIBLE_SHARE]
 * of the word audible, the detection is not trusted and the plain clock is used.
 */
internal class VoiceGate private constructor(
    private val startMs: Long,
    private val endMs: Long,
    /** Disjoint, sorted silent spans clipped to the word. */
    private val silent: LongArray,
    val audibleMs: Long,
) {
    /** Where the voice last stops inside the word: a trailing pause's start, else the word's end. */
    val voiceEndMs: Long =
        if (silent.isNotEmpty() && silent[silent.size - 1] >= endMs) silent[silent.size - 2] else endMs

    /** Audible milliseconds from the word's start to [t]. */
    private fun audibleUntil(t: Long): Long {
        val until = t.coerceIn(startMs, endMs)
        var quiet = 0L
        var i = 0
        while (i < silent.size) {
            val a = silent[i]
            val b = silent[i + 1]
            if (a >= until) break
            quiet += minOf(b, until) - a
            i += 2
        }
        return (until - startMs) - quiet
    }

    fun progress(t: Long): Float = (audibleUntil(t).toDouble() / audibleMs).toFloat().coerceIn(0f, 1f)

    companion object {
        const val CARRIED_TAIL_MS = 250L
        const val MIN_AUDIBLE_MS = 80L
        const val MIN_AUDIBLE_SHARE = 0.15f

        /**
         * Pauses are clipped to the word's own voice, [voicedEndMs] (null: the
         * window's end); the window past it runs on plain time. The trust
         * checks and the echo rule judge that voiced span: a scrap that would
         * leave the word no voice of its own is the word, not an echo.
         */
        fun of(startMs: Long, durationMs: Long, quiet: List<LongRange>, voicedEndMs: Long? = null): VoiceGate? {
            if (quiet.isEmpty() || durationMs <= 0L) return null
            val endMs = startMs + durationMs
            val voicedEnd = (voicedEndMs ?: endMs).coerceIn(startMs, endMs)
            val voicedSpan = voicedEnd - startMs
            if (voicedSpan <= 0L) return null
            val spans = ArrayList<LongArray>()
            for (range in quiet.sortedBy { it.first }) {
                val a = maxOf(range.first, startMs)
                val b = minOf(range.last, voicedEnd)
                if (b <= a) continue
                val last = spans.lastOrNull()
                if (last != null && a <= last[1]) last[1] = maxOf(last[1], b) else spans += longArrayOf(a, b)
            }
            if (spans.isEmpty()) return null
            fun quietMs() = spans.sumOf { it[1] - it[0] }
            val first = spans.first()
            if (first[0] > startMs && first[0] - startMs < CARRIED_TAIL_MS) {
                val voiceStart = first[0]
                first[0] = startMs
                if (!trusted(voicedSpan - quietMs(), voicedSpan)) first[0] = voiceStart
            }
            val quiet = quietMs()
            if (!trusted(voicedSpan - quiet, voicedSpan)) return null
            val silent = LongArray(spans.size * 2)
            spans.forEachIndexed { i, span ->
                silent[2 * i] = span[0]
                silent[2 * i + 1] = span[1]
            }
            return VoiceGate(startMs, endMs, silent, durationMs - quiet)
        }

        private fun trusted(audibleMs: Long, spanMs: Long): Boolean =
            audibleMs >= MIN_AUDIBLE_MS && audibleMs >= spanMs * MIN_AUDIBLE_SHARE
    }
}

/** Entry and residual policy shared by ordinary ink and occurrence-aware repeat ink. */
data class HighlightWashState(
    val active: Boolean = false,
    val activation: Long = 0L,
    val window: HighlightWashWindow? = null,
    val provisional: Boolean = false,
)

/** Pure motion lifecycle. Drawing projects the captured window; it never starts a wall-time tween. */
object HighlightWash {
    /**
     * Ordinary ink rearms only on an active edge or explicit ink activation.
     * Repeat ink additionally rearms for a new occurrence of the same word.
     * An acknowledged tap can replace its provisional window without replaying it.
     * Actual player generation and reciter remain authoritative when UI activation is pinned.
     */
    fun transition(
        previous: HighlightWashState,
        active: Boolean,
        retain: Boolean,
        activation: Long,
        window: HighlightWashWindow?,
        provisional: Boolean = false,
        repeatOccurrence: Boolean = false,
    ): HighlightWashState {
        if (!active) {
            // A later tap can make an unconfirmed target part of the recited
            // prefix. Its provisional zero is not a spoken residual to retain.
            return if (retain && !previous.provisional) previous.copy(active = false) else HighlightWashState()
        }
        if (window == null) return HighlightWashState(active = true, activation = activation)
        val rearm = !previous.active || previous.activation != activation || previous.window == null ||
            previous.window.inkGeneration != window.inkGeneration || previous.window.surah != window.surah ||
            previous.window.ayah != window.ayah || previous.window.reciterId != window.reciterId || repeatOccurrence && previous.window.startMs != window.startMs
        if (rearm || previous.provisional && !provisional) {
            return HighlightWashState(true, activation, window, provisional)
        }
        return previous
    }

    /** A stale performance cannot advance a provisional target or replay an earlier residual. */
    fun progress(state: HighlightWashState, frame: HighlightFrame?): Float {
        val window = state.window ?: return if (state.active) 0f else 1f
        if (state.provisional) return 0f
        return if (frame != null && window.matches(frame)) window.progress(frame) else 1f
    }

    /** [progress] for the gloss under the word ([HighlightWashWindow.glossProgressAt]). */
    fun glossProgress(state: HighlightWashState, frame: HighlightFrame?): Float {
        val window = state.window ?: return if (state.active) 0f else 1f
        if (state.provisional) return 0f
        return if (frame != null && window.matches(frame)) window.glossProgressAt(frame.inkMs) else 1f
    }

    /** The residual has nothing left to draw: Arabic and gloss both done. */
    fun settled(state: HighlightWashState, frame: HighlightFrame?): Boolean =
        progress(state, frame) >= 1f && glossProgress(state, frame) >= 1f
}

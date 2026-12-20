package com.beautifulquran.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.domain.HighlightWash
import com.beautifulquran.domain.HighlightWashState
import com.beautifulquran.domain.HighlightWashWindow

private data class MediaEntry(
    val wash: HighlightWashState = HighlightWashState(),
    val pacing: TajweedPacing.Curve? = null,
    val feather: Float? = null,
    val revealStart: Float = 0f,
    val letterRevealStart: Float = 0f,
    /** Media milliseconds the window was stretched past the Arabic wash for the gloss's longer fade. */
    val glossTailMs: Long = 0L,
    /** Where the gloss fade already stands when this window opens: a short-word lead's share. */
    val glossStart: Float = 0f,
) {
    /** The sweep clock before any letter map: linear under a pacing curve, otherwise eased. */
    fun clock(linear: Float): Float = if (pacing != null) linear else InkEngine.sweepEasing.transform(linear)
}
private class MediaHistory(var entry: MediaEntry = MediaEntry())

/**
 * The Arabic wash's linear progress when its window was stretched by [tailMs]
 * for the gloss: the wash still ends where it always did, the stretch only
 * leaves the gloss time to finish. [windowMs] is the stretched window.
 */
internal fun arabicWashProgress(linear: Float, windowMs: Long, tailMs: Long): Float {
    if (tailMs <= 0L || windowMs <= tailMs) return linear
    return (linear * windowMs / (windowMs - tailMs)).coerceIn(0f, 1f)
}

/** Capture visual pacing once; transport and every residual use the shared media timeline. */
@Composable
private fun rememberMediaEntry(
    active: Boolean,
    retain: Boolean,
    activation: Long,
    window: HighlightWashWindow?,
    provisional: Boolean,
    pacing: TajweedPacing.Curve?,
    revealStart: Float = 0f,
    repeatOccurrence: Boolean = false,
    letterRevealStart: Float = 0f,
    glossTailMs: Long = 0L,
    glossStart: Float = 0f,
): State<MediaEntry> {
    val timeline = LocalHighlightTimeline.current
    val history = remember { MediaHistory() }
    val prior = history.entry
    var next = HighlightWash.transition(prior.wash, active, retain, activation, window, provisional, repeatOccurrence)
    // Release completed residuals at a word boundary without subscribing composition to frames.
    if (!active && next.window != null && !next.provisional &&
        Snapshot.withoutReadObservation { HighlightWash.progress(next, timeline.frame()) >= 1f }) {
        next = next.copy(window = null)
    }
    val entry = if (next.window != prior.wash.window || next.provisional != prior.wash.provisional) {
        MediaEntry(next, pacing, pacing?.let { InkEngine.pacedFeather() },
            revealStart.coerceIn(0f, 1f), letterRevealStart.coerceIn(0f, 1f), glossTailMs,
            glossStart.coerceIn(0f, 1f))
    } else prior.copy(wash = next)
    SideEffect { history.entry = entry }
    return rememberUpdatedState(entry)
}

internal fun mediaWashWindow(verse: Ayah?, word: ActiveWord?, wallDurationMs: Int?, speed: Float): HighlightWashWindow? =
    if (verse == null || word == null || wallDurationMs == null) null else HighlightWashWindow(
        verse.surahId, verse.number, word.playbackActivation, word.startMs,
        (wallDurationMs.toDouble() * speed).toLong().coerceAtLeast(1L), word.reciterId,
        quiet = verseQuiet(verse, word),
    )

/**
 * The playing verse's audible pauses ([EnglishPauses], pinned for this
 * performance) when the silence gate is on. A verse not yet analysed keeps
 * the plain clock.
 */
private fun verseQuiet(verse: Ayah, word: ActiveWord): List<LongRange> {
    if (!InkEngine.tuning.silenceGate) return emptyList()
    val pinned = EnglishPauses.pinned.value ?: return emptyList()
    if (pinned.surahId != verse.surahId || pinned.ayah != verse.number ||
        (word.reciterId != null && pinned.reciterId != word.reciterId)) return emptyList()
    return pinned.ahead.map { it.startMs..it.endMs }
}

/** Serial prose gates on the preceding edge, without queuing or restarting a media window. */
@Composable
internal fun rememberMediaLetterSweep(
    active: Boolean,
    retain: Boolean,
    activation: Long,
    window: HighlightWashWindow?,
    provisional: Boolean,
    pacing: TajweedPacing.Curve?,
    revealStart: Float,
    predecessor: State<Float>?,
    letterRevealStart: Float = 0f,
    /** English verse clock: this word's progress at a frame's ink time, replacing its own window. */
    verseClock: ((Long) -> Float?)? = null,
    /**
     * Media milliseconds the gloss keeps fading after the Arabic wash ends
     * ([InkEngine.glossTailMs]). The window is stretched by this much; the
     * Arabic's progress is rescaled to finish at the original end, the gloss
     * rides the whole stretched window.
     */
    glossTailMs: Long = 0L,
    /** The share of the gloss fade a short-word lead already ran ([WaslPrefix.glossShare]). */
    glossStart: Float = 0f,
): LetterSweep {
    val timeline = LocalHighlightTimeline.current
    val stretched = window?.let { if (glossTailMs > 0L) it.copy(durationMs = it.durationMs + glossTailMs) else it }
    val entry = rememberMediaEntry(active, retain, activation, stretched, provisional, pacing, revealStart,
        letterRevealStart = letterRevealStart, glossTailMs = if (stretched === window) 0L else glossTailMs,
        glossStart = glossStart)
    val prior = rememberUpdatedState(predecessor)
    val clock = rememberUpdatedState(verseClock)
    val raw = remember {
        derivedStateOf {
            if (prior.value?.value?.let { !canStartSequentialSweep(it) } == true) 0f else {
                val e = entry.value
                val window = e.wash.window
                // Only a word with a window reads the frame: every composed
                // word subscribing to it revalidates the whole page each frame.
                val frame = if (window != null) timeline.frame() else null
                val onClock = if (window != null && !e.wash.provisional && frame != null && window.matches(frame)) {
                    clock.value?.invoke(frame.inkMs)
                } else null
                onClock ?: run {
                    val linear = if (window == null) { if (e.wash.active) 0f else 1f }
                        else HighlightWash.progress(e.wash, frame)
                    e.clock(arabicWashProgress(linear, window?.durationMs ?: 0L, e.glossTailMs))
                }
            }
        }
    }
    val progress = remember {
        derivedStateOf {
            val e = entry.value
            continuedSweepProgress(e.pacing?.at(raw.value) ?: raw.value, e.revealStart)
        }
    }
    // The gloss has its own clock: a gentle fade over the word's voiced time
    // (the stretched window, after any lead's share), never the Arabic's steep
    // wash curve or its tajweed letter map — a whole line changing ink reads a
    // surge where a moving edge reads a wash.
    val gloss = remember {
        derivedStateOf {
            val e = entry.value
            val w = e.wash.window
            // Held like the Arabic while a sequential predecessor's residual is still running;
            // English Scroll's verse clock already is the gloss's own clock.
            if (w == null || e.wash.provisional || clock.value != null ||
                prior.value?.value?.let { !canStartSequentialSweep(it) } == true) progress.value else {
                val linear = HighlightWash.progress(e.wash, timeline.frame())
                InkEngine.glossFade(e.glossStart + (1f - e.glossStart) * linear)
            }
        }
    }
    val feather = remember { derivedStateOf { entry.value.feather } }
    val curve = remember { derivedStateOf { entry.value.pacing } }
    val letters = remember {
        derivedStateOf {
            val e = entry.value
            continuedSweepProgress(e.pacing?.atLetters(raw.value) ?: raw.value, e.letterRevealStart)
        }
    }
    val own = remember {
        derivedStateOf { entry.value.pacing?.at(raw.value) ?: raw.value }
    }
    return remember { LetterSweep(progress, feather, curve, raw, letters, own, gloss) }
}

/** Re-says have independent occurrence windows; only the cosmetic tint dissolve uses wall time. */
@Composable
internal fun rememberMediaRepeatWash(
    repeat: Boolean,
    active: Boolean,
    activation: Long,
    window: HighlightWashWindow?,
    provisional: Boolean,
    pacing: TajweedPacing.Curve?,
    base: State<Float>,
): RepeatWash {
    val timeline = LocalHighlightTimeline.current
    val entry = rememberMediaEntry(repeat && active, true, activation, window, provisional, pacing,
        repeatOccurrence = true)
    val baseState = rememberUpdatedState(base)
    val raw = remember {
        derivedStateOf {
            if (!canStartSequentialSweep(baseState.value.value)) 0f else {
                val e = entry.value
                val linear = if (e.wash.window == null) { if (e.wash.active) 0f else 1f }
                    else HighlightWash.progress(e.wash, timeline.frame())
                e.clock(linear)
            }
        }
    }
    val progress = remember { derivedStateOf { entry.value.pacing?.at(raw.value) ?: raw.value } }
    val letters = remember { derivedStateOf { entry.value.pacing?.atLetters(raw.value) ?: raw.value } }
    val complete = remember { derivedStateOf(structuralEqualityPolicy()) { progress.value >= 1f } }
    val alpha = remember { Animatable(if (repeat) 1f else 0f) }
    LaunchedEffect(repeat, complete.value) {
        if (repeat) alpha.snapTo(1f)
        else if (complete.value) alpha.animateTo(0f, tween(InkEngine.tuning.repeatFadeOutMs))
    }
    val feather = remember { derivedStateOf { entry.value.feather } }
    return remember { RepeatWash(progress, alpha.asState(), feather, letters) }
}

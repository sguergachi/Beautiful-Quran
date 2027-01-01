package com.beautifulquran.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.domain.HighlightWash
import com.beautifulquran.domain.HighlightWashState
import com.beautifulquran.domain.HighlightWashWindow
import com.beautifulquran.domain.InkPolicy

private data class MediaEntry(
    val wash: HighlightWashState = HighlightWashState(),
    val pacing: TajweedPacing.Curve? = null,
    val feather: Float? = null,
    val revealStart: Float = 0f,
    val letterRevealStart: Float = 0f,
    /** Where the gloss fade already stands when this window opens: a short-word lead's share. */
    val glossStart: Float = 0f,
    /** A long plain word's ink shows as its voice arrives ([InkEngine.washOpening]); null keeps the plain clock. */
    val opening: InkPolicy.WashOpening? = null,
) {
    /** The sweep clock before any letter map: linear under a pacing curve, otherwise eased. */
    fun clock(linear: Float): Float =
        if (pacing != null) linear else InkEngine.sweepEasing.transform(opening?.at(linear) ?: linear)
}

/** How a word's wash opens so its first letter is inked as it is said. Null for a word that is not Arabic ink
 * ([prose]), or runs its own curve ([paced]), or is held for a rewind or first in its verse, and so skips its
 * toe already ([HighlightWashWindow.openShare]). */
internal fun firstLetterOpening(window: HighlightWashWindow?, paced: Boolean, prose: Boolean, start: Float): InkPolicy.WashOpening? =
    if (window == null || paced || prose || window.holdUntilMs != null) null
    else InkEngine.washOpening(window.voicedMs, start)

private class MediaHistory(var entry: MediaEntry = MediaEntry())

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
    glossStart: Float = 0f,
    /** English text: no first letter to ink on time, and its repeat coat keeps an even pace. */
    prose: Boolean = false,
): State<MediaEntry> {
    val timeline = LocalHighlightTimeline.current
    val history = remember { MediaHistory() }
    val prior = history.entry
    var next = HighlightWash.transition(prior.wash, active, retain, activation, window, provisional, repeatOccurrence)
    // Release completed residuals at a word boundary without subscribing composition to frames.
    if (!active && next.window != null && !next.provisional &&
        Snapshot.withoutReadObservation { HighlightWash.settled(next, timeline.frame()) }) {
        next = next.copy(window = null)
    }
    val entry = if (next.window != prior.wash.window || next.provisional != prior.wash.provisional) {
        MediaEntry(next, pacing, pacing?.let { InkEngine.pacedFeather() },
            revealStart.coerceIn(0f, 1f), letterRevealStart.coerceIn(0f, 1f),
            glossStart = glossStart.coerceIn(0f, 1f),
            opening = firstLetterOpening(next.window, pacing != null, prose, revealStart.coerceIn(0f, 1f)))
    } else prior.copy(wash = next)
    SideEffect { history.entry = entry }
    return rememberUpdatedState(entry)
}

/**
 * [paced]: the word runs a tajweed letter curve, which already rests through
 * the timed gap after [ActiveWord.spokenMs]; the silence gate stops at the
 * spoken end so that gap is not taken out twice.
 */
internal fun mediaWashWindow(
    verse: Ayah?,
    word: ActiveWord?,
    wallDurationMs: Int?,
    speed: Float,
    paced: Boolean = false,
    /** When this word's ink may begin with no word before leading it in: after a rewind has
     * crossed it ([RepeatRewindInk.openingHold]), or on a verse's first word. */
    holdUntilMs: Long? = null,
): HighlightWashWindow? =
    if (verse == null || word == null || wallDurationMs == null) null else HighlightWashWindow(
        verse.surahId, verse.number, word.playbackActivation, word.startMs,
        (wallDurationMs.toDouble() * speed).toLong().coerceAtLeast(1L), word.reciterId,
        quiet = closingQuiet(verseQuiet(verse, word), word),
        voicedEndMs = word.startMs + if (paced) word.spokenMs else word.durationMs,
        holdUntilMs = holdUntilMs,
        openShare = if (holdUntilMs != null) InkEngine.unseenShare(paced) else 0f,
    )

/**
 * [quiet] for a verse's last word whose ink leads the voice: the silence after
 * the voice begins [ActiveWord.inkLeadMs] later on the ink clock, so the ink
 * stops as the voice is heard to, not ahead of it.
 */
internal fun closingQuiet(quiet: List<LongRange>, word: ActiveWord): List<LongRange> {
    val lead = word.inkLeadMs
    if (lead <= 0L) return quiet
    val end = word.startMs + word.durationMs
    return quiet.map {
        if (it.last < end - lead - CLOSING_QUIET_SLACK_MS || it.first >= end) it
        else minOf(it.first + lead, end)..maxOf(it.last, end)
    }
}

/** A silence this near the last word's timed end is the one after the voice. */
private const val CLOSING_QUIET_SLACK_MS = 80L

/**
 * What is heard of a word of [verse] whose end is drawn out, its closing word or
 * one that hums into the next ([TajweedPacing.Voice]): how long the
 * voice sounds in the very window it will be inked over ([sweepMs]), and the
 * beat of the words before it. [segments] is null while the timings are unknown.
 */
internal fun drawnOutVoice(
    verse: Ayah,
    word: ActiveWord,
    sweepMs: Int?,
    speed: Float,
    segments: List<Segment>?,
): TajweedPacing.Voice? {
    val window = mediaWashWindow(verse, word, sweepMs, speed, paced = true) ?: return null
    return TajweedPacing.Voice(window.voicedMs.toFloat(), segments?.let { verseBeatMs(verse.words, it) })
}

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
     * Shortest media time the gloss fade takes over this word after any lead
     * ([InkEngine.glossMinWordMs], [HighlightWashWindow.glossMinMs]). The
     * Arabic wash keeps its own window; the gloss may settle on past it.
     */
    glossMinMs: Long = 0L,
    /** The share of the gloss fade a short-word lead already ran ([WaslPrefix.glossShare]). */
    glossStart: Float = 0f,
    prose: Boolean = false,
): LetterSweep {
    val timeline = LocalHighlightTimeline.current
    val glossed = window?.let { if (glossMinMs > 0L) it.copy(glossMinMs = glossMinMs) else it }
    val entry = rememberMediaEntry(active, retain, activation, glossed, provisional, pacing, revealStart,
        letterRevealStart = letterRevealStart, glossStart = glossStart, prose = prose)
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
                    e.clock(linear)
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
    // (voiced time, at least glossMinMs, after any lead's share), never the Arabic's steep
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
                val linear = HighlightWash.glossProgress(e.wash, timeline.frame())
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
    // The next word's lead-in is timed by the voice, which a quicker opening does not hurry.
    val unopened = remember {
        derivedStateOf {
            val e = entry.value
            if (e.opening == null) raw.value
            else InkEngine.sweepEasing.transform(HighlightWash.progress(e.wash, timeline.frame()))
        }
    }
    return remember { LetterSweep(progress, feather, curve, raw, letters, own, gloss, unopened) }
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
    prose: Boolean = false,
): RepeatWash {
    val timeline = LocalHighlightTimeline.current
    val entry = rememberMediaEntry(repeat && active, true, activation, window, provisional, pacing,
        repeatOccurrence = true, prose = prose)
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

package com.beautifulquran.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.domain.RewindCovers

/** Plans for one verse's timings and pauses, rebuilt only when either changes. */
internal class RewindPlanCache {
    private var segments: List<Segment>? = null
    private var quiet: List<LongRange>? = null
    private var settings: RepeatRewind.Settings? = null
    private var verse: Ayah? = null
    private var plans: List<RepeatRewind.Plan> = emptyList()

    fun get(
        segments: List<Segment>,
        quiet: List<LongRange>,
        settings: RepeatRewind.Settings,
        verse: Ayah,
        /** Each word's printed letters where they are not the Arabic's (its gloss, in English Scroll). */
        printedLetters: Map<Int, Float>? = null,
    ): List<RepeatRewind.Plan> {
        if (segments !== this.segments || quiet != this.quiet || settings != this.settings || verse !== this.verse) {
            // Each word's letters: the edge crosses a long word for longer, at one speed.
            val letters = printedLetters ?: RewindCovers.letters(verse.words)
            plans = RepeatRewind.plan(segments, quiet, settings) { letters[it] ?: 1f }
            this.segments = segments
            this.quiet = quiet
            this.settings = settings
            this.verse = verse
            val jumps = RepeatRewind.farJumps(segments, settings)
            if (jumps > 0) log(
                "${verse.surahId}:${verse.number} far jumps=$jumps rewinds=${plans.size} pauses=${quiet.size} " +
                    plans.joinToString { "${it.from}->${it.to} ${it.startMs}-${it.landMs} (timed ${it.jumpMs})" },
            )
        }
        return plans
    }
}

/** Logcat breadcrumbs (`adb logcat -s RepeatRewind`): which far jumps found a silence to rewind in. */
private fun log(message: String) {
    runCatching { android.util.Log.d("RepeatRewind", message) }
}

/**
 * The rewind wash for one verse. [covers] is read in draw; [heldWashMs] is
 * read in composition, when a word becomes active.
 */
internal class RepeatRewindInk(
    private val timeline: HighlightTimeline,
    private val cache: RewindPlanCache,
    private val printedLetters: Map<Int, Float>? = null,
) {
    lateinit var covers: State<RewindCovers?>
        internal set

    /** This verse's plans as things stand, with the segments they index. */
    fun plans(v: Ayah): Pair<List<Segment>, List<RepeatRewind.Plan>>? {
        val t = InkEngine.tuning
        if (!t.rewindPulse) return null
        val state = timeline.sample.value ?: return null
        val item = state.sample.item
        if (item.surah != v.surahId || item.ayah != v.number) return null
        val segments = state.timing.timings.segments
        return segments to cache.get(
            segments,
            verseQuietFor(v.surahId, v.number, item.reciter),
            RepeatRewind.Settings(
                minDistance = t.rewindMinWords.coerceAtLeast(1),
                landAfterMs = t.rewindLandMs.coerceAtLeast(0).toLong(),
                easeIn = t.rewindEaseIn,
                leadMs = state.calibration.wordLeadMs,
            ),
            v,
            printedLetters,
        )
    }

    /** [RewindCovers.heldWashMs] for [word]. Read once as it becomes active; it never subscribes composition to the clock. */
    fun heldWashMs(v: Ayah?, word: ActiveWord?): Long? {
        if (v == null || word == null) return null
        return Snapshot.withoutReadObservation {
            val (segments, plans) = plans(v) ?: return@withoutReadObservation null
            RewindCovers.heldWashMs(segments, plans, word.wordPosition, word.startMs)
        }
    }

    /** [RewindCovers.openingHoldMs] for [word], when the voice has jumped back to it. */
    fun openingHold(v: Ayah?, word: ActiveWord?): Long? {
        if (v == null || word == null || !word.isRepeat) return null
        return Snapshot.withoutReadObservation {
            val (segments, plans) = plans(v) ?: return@withoutReadObservation null
            RewindCovers.openingHoldMs(segments, plans, word.wordPosition, word.startMs)
        }
    }
}

/**
 * The rewind wash for [verse]. [live] is whether the voice is in this verse;
 * any other never reads the frame clock, so only the playing verse pays for it.
 */
@Composable
internal fun rememberRepeatRewind(
    verse: Ayah?,
    live: Boolean,
    activeWord: ActiveWord?,
    /** See [RewindPlanCache.get]. */
    printedLetters: Map<Int, Float>? = null,
): RepeatRewindInk {
    val timeline = LocalHighlightTimeline.current
    val liveState = rememberUpdatedState(live)
    val verseState = rememberUpdatedState(verse)
    val composedStart = rememberUpdatedState(activeWord?.startMs)
    return remember(timeline, printedLetters) {
        RepeatRewindInk(timeline, RewindPlanCache(), printedLetters).also { ink ->
            ink.covers = derivedStateOf {
                val v = verseState.value
                if (!liveState.value || v == null) return@derivedStateOf null
                val (_, plans) = ink.plans(v) ?: return@derivedStateOf null
                if (plans.isEmpty()) return@derivedStateOf null
                val frame = timeline.frame() ?: return@derivedStateOf null
                RewindCovers.of(plans, frame.occurrence, frame.inkMs, composedStart.value)
            }
        }
    }
}

/** The verse's audible pauses as pinned for this performance ([EnglishPauses]); none until analysed. */
private fun verseQuietFor(surahId: Int, ayah: Int, reciterId: Int): List<LongRange> {
    val pinned = EnglishPauses.pinned.value ?: return emptyList()
    if (pinned.surahId != surahId || pinned.ayah != ayah || pinned.reciterId != reciterId) return emptyList()
    return RewindCovers.quiet(pinned.ahead, pinned.rewindQuiet)
}

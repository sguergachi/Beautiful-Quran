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

/**
 * One frame of a verse's rewind wash ([RepeatRewind]): for each word from
 * [to] on, how much of it from its start still shows its old coat
 * ([RepeatRewind.shade]). Equal frames compare equal, so outside a rewind the
 * draw is never invalidated by it.
 */
internal class RewindCovers(
    val to: Int,
    private val shades: FloatArray,
    /** The edge is still travelling ([RepeatRewind.running]). */
    val running: Boolean,
    /** The word the voice returns to, while the edge travels and it still wears an earlier repeat's orange. */
    val orangeTarget: Int = 0,
    /** How far the edge has come ([RepeatRewind.travel]), for text not in Arabic word order. */
    val travel: Float = 1f,
) {
    /** The furthest word: the edge sets off from its end. */
    val from: Int get() = to + shades.lastIndex

    fun at(position: Int): Float = shades.getOrElse(position - to) { RepeatRewind.UNTOUCHED }

    override fun equals(other: Any?): Boolean =
        other is RewindCovers && other.to == to && other.running == running &&
            other.orangeTarget == orangeTarget && other.travel == travel && other.shades.contentEquals(shades)

    override fun hashCode(): Int = 31 * to + shades.contentHashCode()
}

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
            val letters = printedLetters ?: verse.words.associate { w -> w.position to w.arabic.count(Char::isLetter).toFloat() }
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

    /**
     * Media ms the wash of [word] (its first coat, or its orange one) gets when the voice is about to
     * rewind from it: it finishes as the voice falls, where the rewind sets
     * off from the word's far end. Null when [word] holds no rewind. Read once as the
     * word becomes active; it never subscribes composition to the clock.
     */
    fun heldWashMs(v: Ayah?, word: ActiveWord?): Long? {
        if (v == null || word == null) return null
        return Snapshot.withoutReadObservation {
            val (segments, plans) = plans(v) ?: return@withoutReadObservation null
            plans.firstOrNull {
                val held = segments[it.preIndex]
                held.position == word.wordPosition && held.startMs == word.startMs
            }?.let { it.startMs - word.startMs }?.takeIf { it > 0L }
        }
    }

    /**
     * When the voice has jumped back to [word], the media ms its fresh coat
     * begins to show: as the edge gets home ([RepeatRewind.Plan.landMs]). The
     * silence gate alone cannot hold it: it reads only deep pauses, and the
     * rewind also fills shallow ones.
     */
    fun openingHold(v: Ayah?, word: ActiveWord?): Long? {
        if (v == null || word == null || !word.isRepeat) return null
        return Snapshot.withoutReadObservation {
            val (segments, plans) = plans(v) ?: return@withoutReadObservation null
            plans.firstOrNull {
                val target = segments[it.jumpIndex]
                target.position == word.wordPosition && target.startMs == word.startMs
            }?.let { maxOf(it.landMs, word.startMs) }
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
                val occurrence = frame.occurrence ?: return@derivedStateOf null
                val plan = RepeatRewind.planAt(plans, occurrence, frame.inkMs) ?: return@derivedStateOf null
                val shades = FloatArray(plan.from - plan.to + 1) { i ->
                    RepeatRewind.shade(plans, occurrence, frame.inkMs, plan.to + i)
                }
                // Timed past the jump but the edge has yet to set off (the jump often
                // falls early inside the silence): the words keep the coat they wear,
                // an earlier repeat's orange included.
                if (occurrence != plan.jumpIndex && shades.all { it == RepeatRewind.UNTOUCHED }) null
                else {
                    // The words change occurrence in composition, a poll behind this
                    // frame. Until they have, the orange they wear is the last
                    // repeat's, not the fresh coat: the rewind still lies over it.
                    val behind = composedStart.value?.let { it < plan.jumpMs } == true
                    val running = behind || RepeatRewind.running(plans, occurrence, frame.inkMs)
                    RewindCovers(plan.to, shades, running, if (running && plan.targetInOrange) plan.to else 0,
                        RepeatRewind.travel(plans, occurrence, frame.inkMs))
                }
            }
        }
    }
}

/** The verse's audible pauses as pinned for this performance ([EnglishPauses]); none until analysed. */
private fun verseQuietFor(surahId: Int, ayah: Int, reciterId: Int): List<LongRange> {
    val pinned = EnglishPauses.pinned.value ?: return emptyList()
    if (pinned.surahId != surahId || pinned.ayah != ayah || pinned.reciterId != reciterId) return emptyList()
    // Deep pauses and the shallow quiet found at the jumps, overlapping ones joined.
    val merged = ArrayList<LongRange>()
    for (q in (pinned.ahead + pinned.rewindQuiet).sortedBy { it.startMs }) {
        val last = merged.lastOrNull()
        if (last != null && q.startMs <= last.last) merged[merged.lastIndex] = last.first..maxOf(last.last, q.endMs)
        else merged += q.startMs..q.endMs
    }
    return merged
}

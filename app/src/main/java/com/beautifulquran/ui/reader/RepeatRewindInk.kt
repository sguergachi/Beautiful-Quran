package com.beautifulquran.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.RepeatRewind

/**
 * One frame of a verse's rewind wash ([RepeatRewind]): for each word from
 * [to] on, how much of it from its start shows full ink ([RepeatRewind.shade]).
 * Equal frames compare equal, so outside a rewind the draw is never
 * invalidated by it.
 */
internal class RewindCovers(private val to: Int, private val shades: FloatArray, val strength: Float) {
    fun at(position: Int): Float = shades.getOrElse(position - to) { RepeatRewind.UNTOUCHED }

    override fun equals(other: Any?): Boolean =
        other is RewindCovers && other.to == to && other.strength == strength && other.shades.contentEquals(shades)

    override fun hashCode(): Int = (31 * to + shades.contentHashCode()) * 31 + strength.hashCode()
}

/** Plans for one verse's timings and pauses, rebuilt only when either changes. */
private class RewindPlanCache {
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
    ): List<RepeatRewind.Plan> {
        if (segments !== this.segments || quiet != this.quiet || settings != this.settings || verse !== this.verse) {
            // Each word's letters: the edge crosses a long word for longer, at one speed.
            val letters = verse.words.associate { w -> w.position to w.arabic.count(Char::isLetter).toFloat() }
            plans = RepeatRewind.plan(segments, quiet, settings) { letters[it] ?: 1f }
            this.segments = segments
            this.quiet = quiet
            this.settings = settings
            this.verse = verse
        }
        return plans
    }
}

/**
 * The rewind wash for [verse], read in draw. [live] is whether the voice is
 * in this verse and it is drawn in Arabic word order; anything else never
 * reads the frame clock, so only the playing verse pays for it.
 */
@Composable
internal fun rememberRepeatRewind(verse: Ayah?, live: Boolean): State<RewindCovers?> {
    val timeline = LocalHighlightTimeline.current
    val liveState = rememberUpdatedState(live)
    val verseState = rememberUpdatedState(verse)
    val cache = remember { RewindPlanCache() }
    return remember {
        derivedStateOf {
            val t = InkEngine.tuning
            val v = verseState.value
            if (!liveState.value || !t.rewindPulse || v == null) return@derivedStateOf null
            val state = timeline.sample.value ?: return@derivedStateOf null
            val item = state.sample.item
            if (item.surah != v.surahId || item.ayah != v.number) return@derivedStateOf null
            val segments = state.timing.timings.segments
            val plans = cache.get(
                segments,
                verseQuietFor(v.surahId, v.number, item.reciter),
                RepeatRewind.Settings(
                    minDistance = t.rewindMinWords.coerceAtLeast(1),
                    minWordMs = t.rewindMinWordMs.toLong().coerceAtLeast(0L),
                ),
                v,
            )
            if (plans.isEmpty()) return@derivedStateOf null
            val frame = timeline.frame() ?: return@derivedStateOf null
            val occurrence = frame.occurrence ?: return@derivedStateOf null
            val plan = RepeatRewind.planAt(plans, occurrence) ?: return@derivedStateOf null
            val shades = FloatArray(plan.from - plan.to + 1) { i ->
                RepeatRewind.shade(plans, segments, occurrence, frame.inkMs, plan.to + i)
            }
            val strength = RepeatRewind.strength(plans, occurrence, frame.inkMs)
            if (strength <= 0f || shades.all { it == RepeatRewind.UNTOUCHED }) null
            else RewindCovers(plan.to, shades, strength)
        }
    }
}

/** The verse's audible pauses as pinned for this performance ([EnglishPauses]); none until analysed. */
private fun verseQuietFor(surahId: Int, ayah: Int, reciterId: Int): List<LongRange> {
    val pinned = EnglishPauses.pinned.value ?: return emptyList()
    if (pinned.surahId != surahId || pinned.ayah != ayah || pinned.reciterId != reciterId) return emptyList()
    return pinned.ahead.map { it.startMs..it.endMs }
}

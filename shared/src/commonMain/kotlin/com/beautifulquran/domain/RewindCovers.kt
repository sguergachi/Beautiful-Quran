package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word

/**
 * One frame of a verse's rewind wash ([RepeatRewind]): for each word from
 * [to] on, how much of it from its start still shows its old coat
 * ([RepeatRewind.shade]). Equal frames compare equal, so outside a rewind the
 * draw is never invalidated by it.
 */
class RewindCovers(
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

    companion object {
        /**
         * The covers at one frame of the ink clock, or null when no rewind has
         * hold of a word. [drawnStartMs] is when the word the page now shows as
         * active began: the page turns over a poll behind the frame clock.
         */
        fun of(plans: List<RepeatRewind.Plan>, occurrence: Int?, inkMs: Long, drawnStartMs: Long?): RewindCovers? {
            if (occurrence == null) return null
            val plan = RepeatRewind.planAt(plans, occurrence, inkMs) ?: return null
            val shades = FloatArray(plan.from - plan.to + 1) { i ->
                RepeatRewind.shade(plans, occurrence, inkMs, plan.to + i)
            }
            // Timed past the jump but the edge has yet to set off (the jump often
            // falls early inside the silence): the words keep the coat they wear,
            // an earlier repeat's orange included.
            if (occurrence != plan.jumpIndex && shades.all { it == RepeatRewind.UNTOUCHED }) return null
            // The words change occurrence a poll behind this frame. Until they
            // have, the orange they wear is the last repeat's, not the fresh
            // coat: the rewind still lies over it.
            val behind = drawnStartMs?.let { it < plan.jumpMs } == true
            val running = behind || RepeatRewind.running(plans, occurrence, inkMs)
            return RewindCovers(plan.to, shades, running, if (running && plan.targetInOrange) plan.to else 0,
                RepeatRewind.travel(plans, occurrence, inkMs))
        }

        /** Each word's length to the edge: its letters, so a long word is crossed for longer, at one speed. */
        fun letters(words: List<Word>): Map<Int, Float> =
            words.associate { w -> w.position to w.arabic.count(Char::isLetter).toFloat() }

        /**
         * Media ms the wash of the word said from [startMs] (its first coat, or its orange one) gets when
         * the voice is about to rewind from it: it finishes as the voice falls, where the rewind sets off
         * from the word's far end. Null when it holds no rewind.
         */
        fun heldWashMs(segments: List<Segment>, plans: List<RepeatRewind.Plan>, position: Int, startMs: Long): Long? =
            plans.firstOrNull {
                val held = segments[it.preIndex]
                held.position == position && held.startMs == startMs
            }?.let { it.startMs - startMs }?.takeIf { it > 0L }

        /**
         * When the voice has jumped back to the word said from [startMs], the media ms its fresh coat
         * begins to show: as the edge gets home ([RepeatRewind.Plan.landMs]). The silence gate alone
         * cannot hold it: it reads only deep pauses, and the rewind also fills shallow ones.
         */
        fun openingHoldMs(segments: List<Segment>, plans: List<RepeatRewind.Plan>, position: Int, startMs: Long): Long? =
            plans.firstOrNull {
                val target = segments[it.jumpIndex]
                target.position == position && target.startMs == startMs
            }?.let { maxOf(it.landMs, startMs) }

        /** The quiet a rewind is laid in: deep pauses and the shallow ones found at the jumps, overlapping ones joined. */
        fun quiet(pauses: List<AudibleSilence>, nearJumps: List<AudibleSilence>): List<LongRange> {
            val merged = ArrayList<LongRange>()
            for (q in (pauses + nearJumps).sortedBy { it.startMs }) {
                val last = merged.lastOrNull()
                if (last != null && q.startMs <= last.last) merged[merged.lastIndex] = last.first..maxOf(last.last, q.endMs)
                else merged += q.startMs..q.endMs
            }
            return merged
        }
    }
}

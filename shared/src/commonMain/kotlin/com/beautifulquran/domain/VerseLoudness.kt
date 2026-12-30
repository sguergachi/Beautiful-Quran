package com.beautifulquran.domain

/**
 * Where the reciter actually stops, read from the verse's own audio: the rules
 * both apps judge a quiet by. Each app brings its own levels (Android's native
 * engine reads the MP3's coded spectrum, the web decodes it); why these rules
 * is told on Android's `EnglishPauses`.
 *
 * A verse's loudness, median-filtered, in dB relative to its 95th
 * percentile, per [hopMs] hop; hop 0 is heard at [originMs].
 */
class VerseLoudness(val hopMs: Double, private val db: FloatArray, private val originMs: Double = 0.0) {
    private fun at(hop: Int): Long = (originMs + hop * hopMs).toLong().coerceAtLeast(0L)
    private fun hopAt(ms: Long): Int = ((ms - originMs) / hopMs).toInt()

    private fun runs(threshold: Float, from: Int, to: Int): List<LongArray> {
        val out = ArrayList<LongArray>()
        var h = from
        while (h < to) {
            if (db[h] < threshold) {
                val start = h
                while (h < to && db[h] < threshold) h++
                val a = at(start)
                val b = at(h)
                val last = out.lastOrNull()
                if (last != null && a - last[1] <= BRIDGE_MS) last[1] = b else out += longArrayOf(a, b)
            } else h++
        }
        return out
    }

    /** Deep quiet anywhere: a breath the timings call voiced. */
    val pauses: List<AudibleSilence> by lazy {
        runs(QUIET_DB, 0, db.size).filter { it[1] - it[0] >= MIN_MS }.map { AudibleSilence(it[0], it[1]) }
    }

    /** The longest shallow quiet around a marked stop whose next word starts at [boundaryMs]. */
    fun pauseNear(boundaryMs: Long): AudibleSilence? {
        val from = hopAt(boundaryMs - MARKED_BEFORE_MS).coerceIn(0, db.size)
        val to = hopAt(boundaryMs + MARKED_AFTER_MS).coerceIn(from, db.size)
        return runs(MARKED_DB, from, to).filter { it[1] - it[0] >= MARKED_MIN_MS }
            .maxByOrNull { it[1] - it[0] }?.let { AudibleSilence(it[0], it[1]) }
    }

    /**
     * Shallow quiet before a jump back (see [REWIND_DB]), for the rewind
     * wash; where none lies at the timed mark, the breath a little way off
     * it, if there is one ([RepeatRewind.breathOffMark]).
     */
    fun quietBeforeJump(jump: RepeatRewind.Jump): List<AudibleSilence> {
        val from = hopAt(maxOf(jump.heldStartMs, jump.jumpMs - REWIND_LOOK_BACK_MS)).coerceIn(0, db.size)
        val to = hopAt(maxOf(jump.jumpMs + REWIND_RETURN_MS, jump.targetEndMs)).coerceIn(from, db.size)
        val near = runs(REWIND_DB, from, to)
            .filter { it[0] <= jump.jumpMs + REWIND_LOOK_AFTER_MS && it[1] - it[0] >= REWIND_MIN_MS }
            .map { AudibleSilence(settled(it[0], it[1], jump.jumpMs + REWIND_LOOK_AFTER_MS - 1), it[1]) }
        if (near.any { RepeatRewind.atMark(jump.heldStartMs, jump.jumpMs, jump.targetEndMs, it.startMs..it.endMs) }) return near
        val span = runs(REWIND_DB, hopAt(jump.heldStartMs).coerceIn(0, db.size), to).map { it[0]..it[1] }
        val off = RepeatRewind.breathOffMark(jump.heldStartMs, jump.jumpMs, jump.targetEndMs, span) ?: return near
        // Its trailing off keeps the quiet itself long enough to be found again.
        val start = minOf(settled(off.first, off.last, Long.MAX_VALUE), off.last - RepeatRewind.OFF_MARK_BREATH_MS)
        return near.filter { it.endMs < start } + AudibleSilence(maxOf(start, off.first), off.last)
    }

    /**
     * Where the quiet [startMs]..[endMs] has all but stopped trailing off
     * ([REWIND_SETTLE_DB]), no later than [latestMs].
     */
    private fun settled(startMs: Long, endMs: Long, latestMs: Long): Long {
        // One past the first: a hop's time is rounded down, so [hopAt] may name the one before.
        val from = (hopAt(startMs) + 1).coerceIn(0, db.size)
        val to = hopAt(endMs).coerceIn(from, db.size)
        if (to - from < 2) return startMs
        val middle = db.copyOfRange(from, to).also { it.sort() }[(to - from) / 2]
        val gone = (middle + REWIND_SETTLE_DB).coerceIn(QUIET_DB, REWIND_DB)
        var h = from
        while (h < to && db[h] >= gone) h++
        if (h == from) return startMs
        return minOf(at(h) - REWIND_TAIL_MS, latestMs).coerceAtLeast(startMs)
    }

    /** Every pause for a verse whose marked stops lead into words timed at [stopBoundaries]. */
    fun pausesWith(stopBoundaries: List<Long>): List<AudibleSilence> {
        val all = (pauses + stopBoundaries.mapNotNull(::pauseNear)).sortedBy { it.startMs }
        val merged = ArrayList<AudibleSilence>()
        for (p in all) {
            val last = merged.lastOrNull()
            if (last != null && p.startMs <= last.endMs) {
                merged[merged.lastIndex] = AudibleSilence(last.startMs, maxOf(last.endMs, p.endMs))
            } else merged += p
        }
        return merged
    }

    companion object {
        const val QUIET_DB = -20f
        const val MIN_MS = 180L
        private const val MEDIAN_MS = 70.0
        private const val BRIDGE_MS = 80L

        /**
         * At a word the Mushaf marks for a stop (ۖ ۗ ۚ ۘ ۛ, or the saktah ۜ),
         * a reciter's pause can be shallow: Alafasy's after رَبِّنَاۗ in 3:7 sits
         * only 15–19 dB under his voice. Next to a marked word a quiet of
         * [MARKED_DB] for [MARKED_MIN_MS] is a pause: at 3:7's four marked
         * boundaries he holds below −12 dB for 400–850 ms. The rule is applied
         * only at marked words because the same window around unmarked ones also
         * finds up to 440 ms (`tools/english_pause_probe.py verse`); a marked stop
         * he recites through can likewise yield a short (~200 ms) hold. Within
         * [MARKED_BEFORE_MS] before the next word's timed start to
         * [MARKED_AFTER_MS] after it.
         */
        const val MARKED_DB = -12f
        const val MARKED_MIN_MS = 150L
        const val MARKED_BEFORE_MS = 600L
        const val MARKED_AFTER_MS = 800L

        /**
         * Before a reciter goes back to repeat, the breath is often short or
         * shallow: across 246 sampled jumps back over 8 reciters, the deep rule
         * found it at only 6 of 35 of Maher Al-Muaiqly's and 6 of 30 of Ahmed
         * Al-Ajmi's (60% overall); a quiet of [REWIND_DB] for [REWIND_MIN_MS] just
         * before the jump finds 91%. Like [MARKED_DB] it is looked for only at
         * such a boundary, starting from [REWIND_LOOK_BACK_MS] before it (never
         * before the held word) to [REWIND_LOOK_AFTER_MS] after, and only the
         * rewind wash reads it: English holds stay on the deep rule. A quiet is
         * followed to the target's timed end, or [REWIND_RETURN_MS] past the jump, to where the voice
         * really comes back, which is where the rewind lands: the timed jump can
         * fall early inside the silence.
         */
        const val REWIND_DB = -12f
        const val REWIND_MIN_MS = 120L
        const val REWIND_LOOK_BACK_MS = 1_500L
        const val REWIND_LOOK_AFTER_MS = 300L
        const val REWIND_RETURN_MS = 1_500L

        /**
         * [REWIND_DB] is crossed while a held word is still trailing off: at once
         * in Al-Afasy's 2:17, but 120 ms before the voice is gone in his 2:23, and
         * 100 ms or more in one of his rewinds in six. The quiet begins once the
         * level is within this of the quiet's own middle level (so half of it at
         * least is always left), never asking for more than [QUIET_DB], less the
         * last [REWIND_TAIL_MS] of the trailing off: the ear takes the voice to have
         * stopped as it falls, and waiting out the whole tail read as a late start.
         */
        const val REWIND_SETTLE_DB = 4f
        const val REWIND_TAIL_MS = 150L

        /** [levels] in dB per hop, median-filtered over [MEDIAN_MS] and put relative to their 95th percentile. */
        fun of(levels: FloatArray, hopMs: Double, originMs: Double = 0.0): VerseLoudness {
            val hops = levels.size
            if (hops < 4) return VerseLoudness(hopMs, FloatArray(0), originMs)
            val half = maxOf(1, (MEDIAN_MS / hopMs / 2).toInt())
            val window = FloatArray(2 * half + 1)
            val reference = levels.sortedArray()[((hops - 1) * 0.95).toInt()]
            val smooth = FloatArray(hops) { h ->
                for (k in window.indices) window[k] = levels[(h - half + k).coerceIn(0, hops - 1)]
                window.sort()
                window[half] - reference
            }
            return VerseLoudness(hopMs, smooth, originMs)
        }
    }
}

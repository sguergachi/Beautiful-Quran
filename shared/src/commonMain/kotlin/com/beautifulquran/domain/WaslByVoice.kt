package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word

/**
 * Whether the reciter joined two words or stopped between them, heard in
 * the verse's own audio rather than assumed from the text.
 *
 * The Mushaf text is written for wasl: a nūn sākinah or tanwīn before
 * يرملون or an ikhfāʾ/iqlāb letter is drawn merged into the next word. But
 * a reciter may stop there (waqf), and then nothing merges: the tanwīn is
 * dropped or read as an alif and the next word starts afresh. Ink that
 * still blooms the connection is showing a join the listener did not hear.
 *
 * A stop is a silence across the junction ([JUNCTION_MS] either side of the
 * next word's timed start). Measured on 400 verses each of Alafasy, Husary,
 * Minshawi, Shuraym and Hani (2026-12-20, `native/quiet` levels with the
 * app's pause rules):
 *
 * - At a waqf sign ([marked]) the reciters stop 65–100% of the time, in
 *   silences of 180 ms (Shuraym) to over 3 s (Husary). Any pause found there
 *   is a stop.
 * - Without a sign they join 97–99% of the time. The few quiet spots found
 *   there split cleanly: 180–300 ms of nasal ikhfāʾ or a voiceless opening
 *   (فَ, طَ) that is still part of the join, and 390 ms and up of real
 *   breath. Only a silence of [BREATH_MS] or more counts as a stop.
 *
 * Unknown audio (no pauses detected yet) keeps the written join.
 */
object WaslByVoice {
    /** How far from the next word's timed start the silence may begin or end. */
    const val JUNCTION_MS = 120L

    /** The shortest silence at an unmarked junction that is a stop, not a sound of the join. */
    const val BREATH_MS = 350L

    /**
     * True if [pauses] show the reciter stopping before the word timed from
     * [boundaryMs]. [marked] says the previous word carries a waqf sign.
     */
    fun stopped(boundaryMs: Long, pauses: List<AudibleSilence>, marked: Boolean): Boolean =
        pauses.any {
            it.startMs <= boundaryMs + JUNCTION_MS && it.endMs >= boundaryMs - JUNCTION_MS &&
                (marked || it.endMs - it.startMs >= BREATH_MS)
        }

    /** Waqf signs a reciter may stop at; ۙ (U+06D9) forbids a stop and is not one. */
    fun marksStop(arabic: String): Boolean = arabic.any { it in "\u06D6\u06D7\u06D8\u06DA\u06DB\u06DC" }

    /**
     * Where the words after a marked stop ([marksStop]) are first timed to begin:
     * a reciter's pause there can be shallow, so it is looked for there. Pure.
     */
    fun stopBoundaries(words: List<Word>, segments: List<Segment>): List<Long> {
        var highWater = Int.MIN_VALUE
        val firstStart = HashMap<Int, Long>()
        for (s in segments) if (s.position > highWater) { highWater = s.position; firstStart[s.position] = s.startMs }
        return words.zipWithNext().mapNotNull { (word, next) ->
            if (marksStop(word.arabic)) firstStart[next.position] else null
        }
    }
}

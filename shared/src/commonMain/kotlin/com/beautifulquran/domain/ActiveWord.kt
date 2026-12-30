package com.beautifulquran.domain

/** The word currently being recited: ayah number + 1-based word position.
 * [durationMs] is how long the reciter dwells on it (at 1× speed) and paces
 * the letter-by-letter fade. [isRepeat] is true when the reciter is re-reciting
 * a word from an earlier pass (drives the orange fade); [highWater] is the
 * furthest word reached in the ayah, so words already recited hold their ink
 * instead of dimming when the recitation jumps backward for a repeat. */
data class ActiveWord(
    val ayah: Int,
    val wordPosition: Int,
    /** Start on the media-item timing clock, used for acoustic event ownership. */
    val startMs: Long = 0L,
    val durationMs: Long,
    /** Voiced span of the word (segment end − start), without the karaoke
     * hold across the gap to the next word. Tajweed pacing distributes the
     * letters over this share of [durationMs] and rests for the remainder. */
    val spokenMs: Long = durationMs,
    /** On a verse's last word, how far the ink clock leads the voice: [durationMs]
     * and [spokenMs] run this much past the timing, so the word is held until the
     * voice ends rather than the ink. 0 on every other word. */
    val inkLeadMs: Long = 0L,
    /** Next timing owner, including a repeat backtrack; null at ayah end. */
    val nextWordPosition: Int? = null,
    /** [nextWordPosition]'s karaoke hold at 1x, for a short next word's ink lead-in. */
    val nextDurationMs: Long? = null,
    val isRepeat: Boolean = false,
    val highWater: Int = wordPosition,
    /** First word of the active repeat chain: while repeating, words
     * [repeatStart]..[wordPosition] all hold the orange fade until the chain
     * completes. Equals [wordPosition] when not repeating. */
    val repeatStart: Int = wordPosition,
    /**
     * Bumps on a genuine backward seek so the ink wash restarts even when the
     * same word stays Active (tap the current word to play it from the start).
     */
    val activation: Long = 0L,
    /**
     * True while this is an optimistic word-seek seed (tap or midpoint skip),
     * before the 33 ms poll acknowledges it.
     * Releasing a mushaf tap-hold on this value drops the waiting cover
     * before Media3 owns the leaf and disposes the captured wash.
     */
    val fromTap: Boolean = false,
    /** Explicit word-seek origin, retained through this playback generation's buffering. */
    val tapStartPosition: Int? = null,
    /** Media3's generation, retained when a tap pins [activation] for the wash. */
    val playbackActivation: Long = activation,
    val reciterId: Int? = null,
    /**
     * The verse is over and its pause is running ([HighlightEngine.PreparedTimings.closingInfo]):
     * this word is kept only to say where the page is. Every word is read, none
     * is Active, so the wet glint and a repeat's orange dry as they do when the
     * voice moves on to another word.
     */
    val finished: Boolean = false,
    /**
     * On the verse's last word, its Arabic when the reciter joins it to the next
     * verse and that verse plays on at once ([VerseJoins.runsOn]); null at a stop
     * and on every other word. The word is then no waqf, and the next verse's
     * first letter may bloom over its tail (`VerseArrival`).
     */
    val runsOnFrom: String? = null,
    /**
     * With [runsOnFrom], the last of this verse's file: the held sound the two
     * words meet on ([VerseJoins.Join.metMs]), which is the next verse's first
     * letter being said. This word ends where it begins ([finished] from there
     * on) and that letter is inked over it. Null where it is too short to see.
     */
    val meetingMs: LongRange? = null,
    /** This performance began by the voice playing on from the verse before ([HighlightPlaybackSample.playedOn]). */
    val playedOn: Boolean = false,
)

package com.beautifulquran.ui.reader

/** The last deposited film, independent of fonts, surfaces and playback clocks. */
data class PaperInkDeposit(
    val progress: Float,
    val wet: Float,
    val repeatPass: Float,
    val repeatTint: Float,
    val retained: Float,
    val underProgress: Float = 1f,
    val underWet: Float = 0f,
)

/**
 * What lies on a word this frame. An [upcoming] word has only what runs ahead
 * into it: its first letter fading in ([ahead], -1..0 of a word before it), or
 * the opening the voice already joins to ([joined]). It cannot keep an old wet
 * or repeat clock after a seek. A repeat lays its coat over the first one.
 */
fun paperInkDeposit(
    upcoming: Boolean, repeating: Boolean, rewindHoldsOrange: Boolean,
    sweep: Float, wet: Float, repeatSweep: Float, repeatAlpha: Float, underWet: Float,
    ahead: Float, joined: Float?, joinedWet: Float,
): PaperInkDeposit = PaperInkDeposit(
    progress = when {
        repeating -> if (rewindHoldsOrange) 1f else repeatSweep
        upcoming -> joined?.let { maxOf(ahead, it) } ?: ahead
        else -> sweep
    },
    wet = if (upcoming) joinedWet else if (rewindHoldsOrange) 0f else wet,
    repeatPass = if (repeating) 1f else 0f,
    repeatTint = if (repeating) repeatAlpha else 0f,
    retained = if (repeating) 1f else 0f,
    underProgress = sweep,
    underWet = if (repeating) underWet else 0f,
)

/**
 * Remembers visible ink when a word becomes unread again. The transport can
 * reset immediately while drawing dissolves the old deposit in place. A word
 * mounted unread has no departure; re-entering it cancels any old departure.
 */
class PaperInkEvaporation(
    private var upcoming: Boolean,
    private var read: Boolean = !upcoming,
) {
    private var last: PaperInkDeposit? = null
    private var departing: PaperInkDeposit? = null

    fun transition(upcoming: Boolean, read: Boolean = !upcoming) {
        if (upcoming && !this.upcoming) departing = last.takeIf { this.read }
        if (!upcoming) departing = null
        this.upcoming = upcoming
        this.read = read
    }

    fun isEvaporating(remaining: Float): Boolean = upcoming && departing != null && remaining > 0f

    /** Record even static ink, so a long-settled word cannot resurrect old gloss. */
    fun sample(current: PaperInkDeposit, remaining: Float): PaperInkDeposit {
        if (isEvaporating(remaining)) return departing!!
        // The word's state can read unread a moment before [transition] hears
        // of it (the state flips in composition; the transition runs after).
        // That frame's deposit is not the ink the word is leaving: recording it
        // made the departure start from unread, so the shader painted the faded
        // ink at once and no fade length mattered. While this still believes
        // the word is read, an unread deposit is that race and is not kept.
        if (!(read && !upcoming && current.progress < 0f)) last = current
        return current
    }
}

package com.beautifulquran.domain

import kotlin.math.roundToInt

/** A range in the paragraph, owned by a 1-based Arabic word position. */
data class EnglishInkSpan(val range: IntRange, val position: Int, val from: Float = 0f, val to: Float = 1f,
    val tailPosition: Int = position)

/**
 * The plans to draw while [conducted] (built from some earlier plans) may be stale.
 * A plan rebuilt mid-verse (a pause pinned from the audio, refined timings) keeps
 * that verse's previous conducted plan until its own arrives: the raw plan sits up
 * to max(tolerance, inertia) ms from the conducted one, so falling back to it
 * stepped the edge back and then forward again. A verse with none yet reads raw.
 */
fun <K> englishPresentedPlans(
    plans: Map<K, EnglishWashPlan>,
    conducted: Pair<Map<K, EnglishWashPlan>, Map<K, EnglishWashPlan>>?,
): Map<K, EnglishWashPlan> = when {
    conducted == null -> plans
    conducted.first === plans -> conducted.second
    else -> plans.mapValues { (key, plan) -> conducted.second[key] ?: plan }
}

/** Projects the continuous wash or semantic ownership through asides and page cuts. */
fun englishOwnedSpans(
    range: IntRange,
    alignment: EnglishAlignment,
    fragmentProgress: (Float) -> Float = { it },
    text: CharSequence = "",
    forwardWash: Boolean = true,
): List<EnglishInkSpan> = englishProjectedSpans(
    range, if (forwardWash) alignment.washSpans else alignment.spans, fragmentProgress, text,
)

fun englishProjectedSpans(
    range: IntRange,
    spans: List<EnglishWordSpan>,
    fragmentProgress: (Float) -> Float,
    text: CharSequence,
): List<EnglishInkSpan> = spans.mapNotNull { span ->
    val printed = englishWashBands(
        range, fragmentProgress(span.from), fragmentProgress(span.to), 1f, text,
    ).saying
    printed.takeUnless { it.isEmpty() }?.let { EnglishInkSpan(it, span.position, span.from, span.to) }
}

/**
 * The three bands a verse's sentence stands in while one of its words is being
 * said: what is behind the voice, the word itself, and what is still to come.
 *
 * [from] and [to] are where that word's English begins and ends as a share of
 * the *fragment* on this leaf, so a verse the book carried over needs no special
 * case: the half the voice is not on comes out with an empty middle band and
 * either all read or all ahead, which is what it is.
 */
fun englishWashBands(
    range: IntRange,
    from: Float,
    to: Float,
    unread: Float,
    text: CharSequence = "",
): EnglishWashBands {
    if (range.isEmpty()) {
        return EnglishWashBands(IntRange.EMPTY, IntRange.EMPTY, IntRange.EMPTY, IntRange.EMPTY)
    }
    val length = range.last - range.first + 1
    fun at(fraction: Float) =
        range.first + (fraction.coerceIn(0f, 1f) * length).roundToInt().coerceIn(0, length)
    val opens = englishBandEdge(at(from), range, text)
    val closes = maxOf(englishBandEdge(at(to), range, text), opens)
    val waits = maxOf(englishBandEdge(at(unread), range, text), closes)
    return EnglishWashBands(
        read = range.first until opens,
        saying = opens until closes,
        retained = closes until waits,
        ahead = waits..range.last,
    )
}

/**
 * Moves a band's edge out of the middle of an English word.
 *
 * The alignment's own boundaries are already word ends, and for a verse set
 * whole they arrive here unchanged. A carried verse, or one the reader has
 * asked to have its bracketed asides taken off, is a shorter string than the
 * one the shares were measured against, so the arithmetic can land a character
 * or two inside a word — and with the bands abutting, that edge is a hard cut
 * down the middle of a letter. The nearest gap between words is never far.
 */
private fun englishBandEdge(at: Int, range: IntRange, text: CharSequence): Int {
    if (text.isEmpty() || at <= range.first || at > range.last) return at
    if (!text[at - 1].isLetter() || !text[at].isLetter()) return englishMarkEdge(at, range, text)
    for (step in 1..EnglishBandEdgeReach) {
        val back = at - step
        if (back > range.first && !text[back - 1].isLetter()) return englishMarkEdge(back, range, text)
        val on = at + step
        if (on <= range.last && !text[on].isLetter()) return englishMarkEdge(on + 1, range, text)
    }
    return at
}

/**
 * Moves a band's edge off the marks a word wears, so they take its ink.
 *
 * The alignment's boundaries are *letter* ends, and the translation's brackets
 * and punctuation are not letters: left there, the `]` of "[think]" fell into
 * the next word's band and took the orange of a repeat that was never on it.
 * A run of marks touching a word belongs to that word — trailing marks to the
 * word before them, opening ones to the word after — and the edge goes to the
 * space beside the run. A run that joins two words (`well-known`) has no space
 * to go to, and the edge stays.
 */
private fun englishMarkEdge(at: Int, range: IntRange, text: CharSequence): Int {
    fun isMark(c: Char) = !c.isLetterOrDigit() && !c.isWhitespace()
    if (at <= range.first || at > range.last) return at
    if (!text[at - 1].isWhitespace() && isMark(text[at])) {
        var on = at
        while (on <= range.last && isMark(text[on])) on++
        if (on > range.last || text[on].isWhitespace()) return on
    }
    if (isMark(text[at - 1]) && !text[at].isWhitespace()) {
        var back = at
        while (back > range.first && isMark(text[back - 1])) back--
        if (back == range.first || text[back - 1].isWhitespace()) return back
    }
    return at
}

/** How far to look for a gap between words. Longer than any word worth cutting. */
private const val EnglishBandEdgeReach = 14

/** See [englishWashBands]. */
data class EnglishWashBands(
    /** Behind the voice: full ink, or rising out of the page recess. */
    val read: IntRange,
    /** The word being said — the only thing on the leaf that blooms. */
    val saying: IntRange,
    /**
     * Said already, but ahead of where the voice now stands: what a reciter
     * going back over a phrase leaves behind them. It keeps its ink — that is
     * the whole of "ink once laid never lifts" — and is empty whenever the
     * voice is at its own furthest point, which is nearly always.
     */
    val retained: IntRange,
    /** Never yet said: paper. */
    val ahead: IntRange,
)

/**
 * The repeat wash and its glimmer for one gloss, split into printed words as the
 * first pass is ([englishGlowReveals]): the repeat's edge at [progress] of the
 * gloss, each word on its own share of it with the creep edge when [creep]. One
 * reveal over the whole gloss on the wide repeat feather read as a broad orange
 * blob crossing the gloss, unlike the first pass's soft creeping light. Without
 * [creep], or with no printed words, it stays one reveal on [repeatFeather].
 */
fun englishRepeatReveals(
    span: IntRange,
    printedWords: List<IntRange>,
    progress: Float,
    creep: Boolean,
    repeatFeather: Float?,
): List<EnglishGlowReveal> {
    val words = if (creep) englishWordsIn(span, printedWords) else emptyList()
    if (words.isEmpty()) return listOf(EnglishGlowReveal(span, progress, repeatFeather))
    val edge = span.first + (span.last + 1 - span.first) * progress
    return words.mapNotNull { (_, piece) ->
        val p = englishTrailedWordProgress(edge, piece, null)
        if (p <= 0f) null else EnglishGlowReveal(piece, p, englishCreepFeather(piece.count()))
    }
}

/**
 * Each printed word touching [span], with the piece of it inside the span. A
 * joined run ("God-fearing") can straddle two owners' spans; kept only when wholly
 * inside, it fell out of both and got no glimmer or repeat tint at all. Clipped,
 * each owner draws its own part, and no letter is drawn by two.
 */
fun englishWordsIn(span: IntRange, printedWords: List<IntRange>): List<Pair<IntRange, IntRange>> =
    printedWords.mapNotNull { word ->
        if (word.last < span.first || word.first > span.last) null
        else word to maxOf(word.first, span.first)..minOf(word.last, span.last)
    }

/** One reveal of the first-pass glimmer: a printed word (or a whole span, with no words to split). */
data class EnglishGlowReveal(val range: IntRange, val progress: Float, val feather: Float?)

/**
 * The first-pass glimmer for one gloss, split into the printed words the wash
 * cover draws, each on that word's own progress and the cover's own feather
 * ([englishCreepFeather] on steady reading, the engine default otherwise). Sharing
 * both is what keeps the light on the edge of the ink; the glimmer used to take a
 * single reveal over the whole gloss on the wide default feather, which is still
 * dim at the front of a word the cover has already inked. Words the edge has not
 * reached draw nothing, and a gloss with no printed words keeps one span reveal.
 */
fun englishGlowReveals(
    span: IntRange,
    printedWords: List<IntRange>,
    washEdge: Float,
    steadyReading: Boolean,
    trails: Map<Int, EnglishTrail> = emptyMap(),
): List<EnglishGlowReveal> {
    val words = englishWordsIn(span, printedWords)
    if (words.isEmpty()) {
        return listOf(EnglishGlowReveal(span, englishInkLayerProgress(span, washEdge), null))
    }
    return words.mapNotNull { (word, piece) ->
        // A whole word rides the cover's own trailed ramp; a clipped piece ramps on its own letters.
        val progress = englishTrailedWordProgress(washEdge, piece, trails[word.first].takeIf { piece == word })
        if (progress <= 0f) null
        else EnglishGlowReveal(piece, progress, if (steadyReading) englishCreepFeather(piece.count()) else null)
    }
}

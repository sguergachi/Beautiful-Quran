package com.beautifulquran.ui.reader

import androidx.compose.ui.graphics.Color
import com.beautifulquran.ui.theme.InkWashFeather
import com.beautifulquran.ui.theme.ShapedWordBloom

/** The shader doubles this dial value: English leads by exactly one letter slot. */
internal const val ENGLISH_PAPER_INK_LEAD_FADE = 0.5f

/** Printed word bounds, cached with the paragraph rather than scanned on draw frames. */
internal fun englishPaperInkWordRanges(
    text: CharSequence,
    owners: List<IntRange>,
): Map<IntRange, List<IntRange>> = owners.filterNot { it.isEmpty() }.associateWith { owner ->
    ENGLISH_INK_WORD.findAll(text.subSequence(owner.first, owner.last + 1)).map { match ->
        (owner.first + match.range.first)..(owner.first + match.range.last)
    }.toList()
}

/**
 * A gloss's timing owner can cover several printed English words. Give each
 * its own ink field so the one-letter preview cannot cross a space. Project
 * both coats and the fallback through the same owner clock; repeats and rewind
 * evaporation therefore keep their deposited prefix.
 */
internal fun englishPaperInkBlooms(
    blooms: List<ShapedWordBloom>,
    wordsByOwner: Map<IntRange, List<IntRange>>,
): List<ShapedWordBloom> = buildList {
    for (bloom in blooms) {
        val words = wordsByOwner[bloom.range]
        when {
            words == null -> add(bloom)
            bloom is ShapedWordBloom.PaperInkWarm ->
                words.forEach { add(ShapedWordBloom.PaperInkWarm(it)) }
            bloom is ShapedWordBloom.PaperInk -> words.forEach { word ->
                fun progress(value: Float): Float = englishPaperInkWordProgress(
                    bloom.range.first + value * (bloom.range.last - bloom.range.first + 1),
                    word.first, word.last + 1,
                )
                fun bounded(layer: ShapedWordBloom): ShapedWordBloom = when (layer) {
                    is ShapedWordBloom.UpcomingDim -> layer.copy(range = word)
                    is ShapedWordBloom.InkReveal -> layer.copy(
                        range = word, progress = progress(layer.progress).coerceAtLeast(0f),
                    )
                    is ShapedWordBloom.ColorReveal -> layer.copy(
                        range = word, progress = progress(layer.progress).coerceAtLeast(0f),
                    )
                    else -> error("English paper ink fallback must be a cover or reveal")
                }
                val current = progress(bloom.frame.progress)
                val under = progress(bloom.frame.underProgress)
                add(ShapedWordBloom.PaperInk(
                    range = word,
                    frame = bloom.frame.copy(
                        progress = current,
                        wet = if (current < 0f) 0f else bloom.frame.wet,
                        underProgress = under,
                        underWet = if (under < 0f) 0f else bloom.frame.underWet,
                        leadFade = ENGLISH_PAPER_INK_LEAD_FADE,
                        fadeLeadOnEntry = true,
                    ),
                    fallback = bloom.fallback.map(::bounded),
                    after = bloom.after.map(::bounded),
                ))
            }
            else -> add(bloom)
        }
    }
}

private val ENGLISH_INK_WORD = Regex("\\S+")

/** The fallback and liquid field share one printed word's progress, never a phrase-wide mask. */
internal fun englishWordWashCover(
    range: IntRange,
    progress: Float,
    paper: Color,
    restingAlpha: Float,
    waitingCover: Float,
    recitedCover: Float,
    letterFeather: Boolean = false,
): ShapedWordBloom? = when {
    progress <= 0f -> ShapedWordBloom.UpcomingDim(range, paper, waitingCover)
    progress < 1f -> ShapedWordBloom.InkReveal(range, progress, paper, restingAlpha,
        feather = if (letterFeather) englishCreepFeather(range.count()) else null)
    recitedCover > 0f -> ShapedWordBloom.UpcomingDim(range, paper, recitedCover)
    else -> null
}

/**
 * A front standing at a word's first letter through a stop has not begun it: the
 * liquid hints that letter from progress 0, so it stood darker than its
 * neighbours for the whole silence. Unread until a twentieth of a letter is laid.
 */
internal fun englishPaperInkBegun(progress: Float, letters: Int): Float =
    if (progress * letters < 0.05f) -1f else progress

/** A shared Arabic owner's wetness cannot activate English words ahead of the wash. */
internal fun englishPaperInkWordVisible(progress: Float, wet: Float, departing: Boolean): Boolean =
    progress >= 0f && (progress < 1f || wet > 0f || departing)

/** A word a rewind washed back to unread: dry, and with no coat for a seek to dissolve. */
internal val ENGLISH_REWOUND_DEPOSIT = PaperInkDeposit(-1f, 0f, 0f, 0f, 0f, 0f)

/** Freshness belongs to a printed word's presentation phase, across Arabic owner boundaries. */
internal fun englishPaperWordWetness(
    progress: Float, positionMs: Long, endMs: Long, dryMs: Int, performanceWet: Float,
    previous: PaperInkDeposit? = null,
): Float {
    val phase = when {
        progress < 0f -> 0f
        progress < 1f -> 1f
        else -> (1f - (positionMs - endMs).coerceAtLeast(0).toFloat() / dryMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val cooled = previous?.takeIf { progress >= 1f && (it.progress >= 1f || it === ENGLISH_REWOUND_DEPOSIT) }?.wet ?: 1f
    return minOf(phase, performanceWet, cooled)
}

/** Only the prefix present on entry rises through seek recess; newly washed ink stays laid. */
internal class EnglishWashEntry {
    private var activation: Long? = null
    private var reciterId: Int? = null
    private var entryEdge = 0f

    fun onFrame(activation: Long, reciterId: Int?, washEdge: Float) {
        if (activation != this.activation || reciterId != this.reciterId) {
            this.activation = activation
            this.reciterId = reciterId
            entryEdge = washEdge
        }
    }

    fun recitedCover(range: IntRange, cover: Float): Float =
        if (range.last + 1 <= entryEdge) cover else 0f
}

/**
 * The repeat wash and its glimmer for one gloss, split into printed words as the
 * first pass is ([englishGlowReveals]): the repeat's edge at [progress] of the
 * gloss, each word on its own share of it with the creep edge when [creep]. One
 * reveal over the whole gloss on the wide repeat feather read as a broad orange
 * blob crossing the gloss, unlike the first pass's soft creeping light. Without
 * [creep], or with no printed words, it stays one reveal on [repeatFeather].
 */
internal fun englishRepeatReveals(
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
internal fun englishWordsIn(span: IntRange, printedWords: List<IntRange>): List<Pair<IntRange, IntRange>> =
    printedWords.mapNotNull { word ->
        if (word.last < span.first || word.first > span.last) null
        else word to maxOf(word.first, span.first)..minOf(word.last, span.last)
    }

/** One reveal of the first-pass glimmer: a printed word (or a whole span, with no words to split). */
internal data class EnglishGlowReveal(val range: IntRange, val progress: Float, val feather: Float?)

/**
 * The first-pass glimmer for one gloss, split into the printed words the wash
 * cover draws, each on that word's own progress and the cover's own feather
 * ([englishCreepFeather] on steady reading, the engine default otherwise). Sharing
 * both is what keeps the light on the edge of the ink; the glimmer used to take a
 * single reveal over the whole gloss on the wide default feather, which is still
 * dim at the front of a word the cover has already inked. Words the edge has not
 * reached draw nothing, and a gloss with no printed words keeps one span reveal.
 */
internal fun englishGlowReveals(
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

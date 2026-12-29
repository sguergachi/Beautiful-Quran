package com.beautifulquran.ui.reader

import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.domain.RewindCovers

/** How much of [range], from its start, shows read ink while a rewind has hold of it; the rest is unread. */
internal data class EnglishRewindShare(val range: IntRange, val ink: Float, val feather: Float?)

/** Letters the edge is still fading in one word as it enters the word before it, so it never stops at a space. */
internal const val ENGLISH_REWIND_OVERLAP = 1.5f

/**
 * The rewind wash ([RepeatRewind]) on translation prose, which is not in Arabic
 * word order: the edge runs back **along the printed line**, over exactly the
 * words the reciter is about to say again, stepping over any between them that
 * he is not. Run by Arabic position it jumped about the sentence.
 *
 * [forward] is how far the first wash has laid a printed word (0..1). A word it
 * is still crossing counts for that much, so where the breath is too shallow to
 * have finished the ink, the front turns round where it stands, on its own
 * soft edge ([washFeather]).
 *
 * Shares are one per printed word, in reading order; words not yet inked have none.
 */
internal fun englishRewindRun(
    covers: RewindCovers,
    spans: List<EnglishInkSpan>,
    printedWords: List<IntRange>,
    feather: Float,
    washFeather: (IntRange) -> Float? = { feather },
    forward: (IntRange) -> Float,
): List<EnglishRewindShare> {
    val pieces = spans.filter { it.position in covers.to..covers.from }
        .flatMap { span -> englishWordsIn(span.range, printedWords).map { it.second } }
        .distinct().sortedBy { it.first }
        .map { it to forward(it).coerceIn(0f, 1f) }
        .filter { it.second > 0f }
    if (pieces.isEmpty()) return emptyList()
    val letters = pieces.sumOf { (piece, laid) -> (piece.count() * laid).toDouble() }.toFloat()
    val edge = (1f - covers.travel) * (letters + ENGLISH_REWIND_OVERLAP)
    var before = 0f
    return pieces.map { (piece, laid) ->
        val length = piece.count() * laid
        val left = ((edge - before) / (length + ENGLISH_REWIND_OVERLAP)).coerceIn(0f, 1f)
        before += length
        EnglishRewindShare(piece, laid * left, if (laid < 1f) washFeather(piece) else feather)
    }
}

/**
 * Once the edge is home: every rewound word is unread until its orange coat is
 * laid, and is revealed under that coat, on the coat's own geometry
 * ([englishRepeatReveals]), so the two cannot part. [coat] is how much of the
 * word at a position the orange has covered.
 */
internal fun englishRewoundUnderCoat(
    covers: RewindCovers,
    spans: List<EnglishInkSpan>,
    printedWords: List<IntRange>,
    creep: Boolean,
    coat: (EnglishInkSpan) -> Float,
    coatFeather: (EnglishInkSpan) -> Float?,
): List<EnglishRewindShare> = spans
    .filter { it.position in covers.to..covers.from && covers.at(it.position) < RepeatRewind.UNTOUCHED }
    .flatMap { span ->
        val laid = coat(span)
        val words = if (creep) englishWordsIn(span.range, printedWords) else emptyList()
        if (words.isEmpty()) return@flatMap listOf(EnglishRewindShare(span.range, laid, coatFeather(span)))
        val edge = span.range.first + (span.range.last + 1 - span.range.first) * laid
        words.map { (_, piece) ->
            EnglishRewindShare(piece, englishTrailedWordProgress(edge, piece, null).coerceAtLeast(0f), englishCreepFeather(piece.count()))
        }
    }

/** The least ink the rewind leaves in any part of [range]; null where it has none of it. */
internal fun List<EnglishRewindShare>.over(range: IntRange): EnglishRewindShare? {
    var least: EnglishRewindShare? = null
    for (share in this) if (share.range.first <= range.last && share.range.last >= range.first &&
        (least == null || share.ink < least.ink)) least = share
    return least
}

/** [reveals] of a tint or a light, taken back along with the ink they lie on. */
internal fun List<EnglishRewindShare>.cap(reveals: List<EnglishGlowReveal>): List<EnglishGlowReveal> =
    if (isEmpty()) reveals else reveals.mapNotNull { reveal ->
        val share = over(reveal.range)
        when {
            share == null || share.ink >= reveal.progress -> reveal
            share.ink <= 0f -> null
            else -> reveal.copy(progress = share.ink, feather = share.feather)
        }
    }

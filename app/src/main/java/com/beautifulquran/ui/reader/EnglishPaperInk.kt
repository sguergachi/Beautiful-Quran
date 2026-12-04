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

/**
 * How many printed letters wide the translation wash's soft edge is. One letter
 * (the first steady-reading width) read as a hard side wipe on the glow themes:
 * a narrow front crossing the word. Three keeps letters arriving one behind
 * another — a fading creep with a visible faded leading edge — while staying far
 * narrower than the generic 1.6-word feather whose whole-word breath left the
 * stop/go gaps the steady-reading change removed.
 */
internal const val ENGLISH_CREEP_LETTERS = 3f

/** The creep edge as a share of the word's own width; a short word is capped at the generic feather. */
internal fun englishCreepFeather(wordLength: Int, generic: Float = InkWashFeather): Float =
    (ENGLISH_CREEP_LETTERS / wordLength.coerceAtLeast(1)).coerceAtMost(generic)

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

/** A shared Arabic owner's wetness cannot activate English words ahead of the wash. */
internal fun englishPaperInkWordVisible(progress: Float, wet: Float, departing: Boolean): Boolean =
    progress >= 0f && (progress < 1f || wet > 0f || departing)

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
    val cooled = previous?.takeIf { progress >= 1f && it.progress >= 1f }?.wet ?: 1f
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

    private var stopsWindows: Map<Int, EnglishWashWindow>? = null
    private var stopsSilence: List<com.beautifulquran.domain.AudibleSilence>? = null
    private var stopsVoiceStart = Long.MIN_VALUE
    private var stops = LongArray(0)

    /** The flow blur's stops, rebuilt only when the plan, silences or voice start change. */
    fun flowStops(
        windows: Map<Int, EnglishWashWindow>,
        silence: List<com.beautifulquran.domain.AudibleSilence>,
        voiceStartMs: Long,
    ): LongArray {
        if (windows !== stopsWindows || silence !== stopsSilence || voiceStartMs != stopsVoiceStart) {
            stopsWindows = windows
            stopsSilence = silence
            stopsVoiceStart = voiceStartMs
            stops = englishFlowStops(voiceStartMs, windows.values.maxOfOrNull { it.endMs } ?: voiceStartMs, silence)
        }
        return stops
    }

    fun recitedCover(range: IntRange, cover: Float): Float =
        if (range.last + 1 <= entryEdge) cover else 0f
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
): List<EnglishGlowReveal> {
    val words = printedWords.filter { it.first >= span.first && it.last <= span.last }
    if (words.isEmpty()) {
        return listOf(EnglishGlowReveal(span, englishInkLayerProgress(span, washEdge), null))
    }
    return words.mapNotNull { word ->
        val progress = englishPaperInkWordProgress(washEdge, word.first, word.last + 1)
        if (progress <= 0f) null
        else EnglishGlowReveal(word, progress, if (steadyReading) englishCreepFeather(word.count()) else null)
    }
}

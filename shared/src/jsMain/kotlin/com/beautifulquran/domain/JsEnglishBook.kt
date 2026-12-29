@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word

/**
 * The English book for the web: the leaves [buildEnglishBook] cuts and [englishLeaf] sets,
 * behind leaf numbers that start at 1.
 */
@JsExport
class JsEnglishBook internal constructor(
    private val book: EnglishBook,
    private val pageOf: (Int, Int) -> Int,
    private val text: (Int, Int) -> String,
) {
    val leafCount: Int get() = book.leafCount
    private val set = arrayOfNulls<Any>(book.leafCount)

    /** The leaf the verse opens on, or past a cut ([through], 0 to 1) the one that picks it up. */
    fun leafOfVerse(surahId: Int, ayah: Int, through: Double): Int =
        book.leafOfVerse(surahId, ayah, pageOf(surahId, ayah), through.toFloat()) + 1

    /** The Madinah page [leaf] opens on. */
    fun pageOfLeaf(leaf: Int): Int = book.leaf(leaf - 1)?.page ?: 1

    /** What [leaf] prints, in order: `{ surahId, basmalah }` where a chapter opens, `{ verses }` for a paragraph. */
    fun leaf(leaf: Int): Array<dynamic> {
        val at = book.leaf(leaf - 1) ?: return emptyArray()
        set[leaf - 1]?.let { return it.unsafeCast<Array<dynamic>>() }
        return englishLeaf(at.page, at.runs, text).blocks.map { block ->
            val o = newObject()
            when (block) {
                is EnglishLeafBlock.ChapterOpening -> {
                    o.surahId = block.surahId
                    o.basmalah = block.basmalah
                }
                is EnglishLeafBlock.Prose -> o.verses = block.verses.map(::JsEnglishFragment).toTypedArray()
            }
            o.unsafeCast<Any>()
        }.toTypedArray().also { set[leaf - 1] = it }.unsafeCast<Array<dynamic>>()
    }
}

/**
 * The book, set a chapter at a time so that a browser can draw between two of them. A chapter
 * opens a leaf of its own ([buildEnglishBook]), so where one is cut never depends on another.
 */
@JsExport
class JsEnglishBookBuilder {
    private val leaves = ArrayList<List<EnglishVerseRun>>(1_200)
    private val at = HashMap<Long, Int>(16_384)
    private val pages = ArrayList<Int>(6_300)
    private val texts = ArrayList<String>(6_300)

    private fun page(surahId: Int, ayah: Int) = at[quranWordKey(surahId, ayah, 1)]?.let { pages[it] } ?: 1
    private fun text(surahId: Int, ayah: Int) = at[quranWordKey(surahId, ayah, 1)]?.let { texts[it] }.orEmpty()

    /** The next chapter's verses in order: the number of each, the Madinah page it begins on, its English. */
    fun chapter(surahId: Int, ayahs: IntArray, pages: IntArray, texts: Array<String>) {
        for (i in ayahs.indices) {
            at[quranWordKey(surahId, ayahs[i], 1)] = this.texts.size
            this.pages += pages[i]
            this.texts += texts[i]
        }
        // The packing asks a page only which verses begin on it.
        val catalog = buildMushafCatalog(ayahs.indices.map { i ->
            MushafSourceWord(surahId, ayahs[i], Word(1, "", "", "", qcfPage = pages[i], qcfLine = 1))
        })
        val book = buildEnglishBook(catalog) { surah, ayah -> text(surah, ayah).length + ENGLISH_LEAF_MARK_CHARS }
        for (leaf in 0 until book.leafCount) book.leaf(leaf)?.let { leaves += it.runs }
    }

    fun build(): JsEnglishBook = JsEnglishBook(englishBookOf(leaves, ::page, ::text), ::page, ::text)
}

/** One verse of a leaf, or the part of it the leaf carries ([EnglishLeafVerse]). */
@JsExport
class JsEnglishFragment internal constructor(internal val verse: EnglishLeafVerse) {
    val surahId: Int get() = verse.surahId
    val ayah: Int get() = verse.ayah
    val text: String get() = verse.text
    val startsVerse: Boolean get() = verse.from == 0
    val endsVerse: Boolean get() = verse.endsVerse
    internal val words: List<IntRange> = PRINTED_WORD.findAll(verse.text).map { it.range }.toList()

    /** `[start, end)` of each printed word in [text], flattened. */
    val wordRanges: IntArray get() = words.flatMap { listOf(it.first, it.last + 1) }.toIntArray()

    /** The share of the whole verse at the middle of printed word [index]: what a tap on it asks for. */
    internal fun shareOf(index: Int): Float {
        val word = words[index]
        return verse.verseFractionAt((word.first + word.last + 1) / 2, verse.text.length)
    }

    internal val opensAt: Float get() = verse.from.toFloat() / verse.verseLength.coerceAtLeast(1)
    internal val closesAt: Float get() = verse.to.toFloat() / verse.verseLength.coerceAtLeast(1)
}

private val PRINTED_WORD = Regex("\\S+")

/** Which English says which Arabic word ([EnglishWordAlignment]), for one verse. */
@JsExport
class JsEnglishAlignment internal constructor(internal val alignment: EnglishAlignment, private val words: Int) {
    /** The Arabic word printed word [index] of [fragment] plays from. */
    fun positionAt(fragment: JsEnglishFragment, index: Int): Int =
        englishSeekWordPosition(fragment.shareOf(index), words, alignment.wordEnds)

    /** The Arabic words whose English begins on [fragment]. Every word is on exactly one leaf, in order. */
    fun positionsIn(fragment: JsEnglishFragment): IntArray {
        val spans = alignment.washSpans.associateBy { it.position }
        var at = 0f
        return (1..words).filter { position ->
            at = maxOf(at, spans[position]?.from ?: at)
            (fragment.startsVerse && at <= 0f) || at >= fragment.opensAt && (at < fragment.closesAt || fragment.endsVerse)
        }.toIntArray()
    }
}

/**
 * [text] is the verse as printed; [lemmas] are the bundled morphology's. [wordByWord] when the
 * leaf prints the words' own glosses. Never null: with nothing to align, the words share the
 * sentence evenly, as Android's ink does.
 */
@JsExport
fun englishAlignment(
    text: String,
    glosses: Array<String>,
    lemmas: Array<String>,
    arabic: Array<String>,
    wordByWord: Boolean,
): JsEnglishAlignment {
    val solved = EnglishWordAlignment.align(text, glosses.asList(), lemmas.asList(), arabic.asList())
        ?.let { if (wordByWord) it.copy(phrases = null) else it }
    if (solved != null) return JsEnglishAlignment(solved, arabic.size)
    val n = arabic.size.coerceAtLeast(1)
    return JsEnglishAlignment(EnglishAlignment(
        FloatArray(n) { (it + 1f) / n },
        List(n) { EnglishWordSpan(it.toFloat() / n, (it + 1f) / n, it + 1) },
    ), n)
}

/** One verse's English on the voice's clock: Android's plan ([englishPresentationPlan]) and its conductor. */
@JsExport
class JsEnglishPlan internal constructor(
    internal val alignment: EnglishAlignment,
    private val raw: EnglishWashPlan,
    private val segments: List<Segment>,
    private val voiceStartMs: Long,
    private val silence: List<AudibleSilence>,
) {
    internal var plan: EnglishWashPlan = raw
        private set

    /** Re-times the verse as a whole. Milliseconds of work: outside a frame that paints. */
    fun conduct() {
        if (plan === raw && InkKnobs.englishConductor) {
            plan = englishConductedPlan(raw, voiceStartMs, silence, segments, alignment.readingText, InkKnobs.englishInertiaMs)
        }
    }

    internal fun presentedMs(inkMs: Double): Long = inkMs.toLong().let { plan.conductor?.presentedMs(it) ?: it }

    /** How much of the verse's English is laid at [inkMs]. */
    fun through(inkMs: Double): Double = (englishWashThrough(plan, presentedMs(inkMs)) ?: 1f).toDouble()
}

/** [pauses] are the verse's audible silences; [rewind] holds each word before a jump back to its breath. */
@JsExport
fun englishPlan(
    alignment: JsEnglishAlignment,
    timings: JsPreparedTimings,
    words: Array<dynamic>,
    pauses: Array<dynamic>,
    rewind: JsRewind?,
    ink: JsInkPolicy,
): JsEnglishPlan {
    val verse = words.map(::wordOf)
    val silence = pauses.map(::silenceOf)
    val segments = rewind?.heldSegments() ?: timings.timings.segments
    val tempo = EnglishTempoWarp.of(segments, silence) { segment ->
        val index = verse.indexOfFirst { it.position == segment.position }
        verse.getOrNull(index)?.let { word ->
            ink.englishTempo(word.arabic, index == verse.lastIndex, verse.getOrNull(index - 1)?.arabic, segment.startMs, silence)
        }
    }
    val stops = verse.filter { WaslByVoice.marksStop(it.arabic) }.map { it.position }.toSet()
    val voiceStartMs = segments.firstOrNull()?.startMs ?: 0L
    val plan = englishPresentationPlan(alignment.alignment, segments, voiceStartMs, silence, tempo,
        InkKnobs.englishSmoothMs, InkKnobs.englishLeadMs, InkKnobs.englishEaseMs, stops)
    return JsEnglishPlan(alignment.alignment, plan, segments, voiceStartMs, silence)
}

/**
 * The ink of [fragment]'s printed words, one frame at a time: what Android's
 * `englishVerseBlooms` draws for a glowing theme.
 */
@JsExport
class JsEnglishInk internal constructor(private val fragment: JsEnglishFragment, private val clock: JsEnglishPlan) {
    private val verse = fragment.verse
    private val words = fragment.words
    private val range = verse.text.indices
    private val owned = englishOwnedSpans(range, clock.alignment, verse::fragmentInkProgress, verse.text, forwardWash = false)
    private val washed = englishProjectedSpans(range, clock.plan.spans.ifEmpty { clock.alignment.washSpans },
        verse::fragmentInkProgress, verse.text)
    private val trails = englishWordTrails(words) { previous, next ->
        val before = exposure(previous)
        val after = exposure(next)
        before != null && after != null && after.startMs - before.endMs < ENGLISH_PAUSE_MS
    }
    private val finishes = words.map { exposure(it)?.endMs ?: Long.MIN_VALUE / 2 }
    private val out = FloatArray(words.size * STRIDE)

    private fun exposure(word: IntRange) = englishWordExposure(clock.plan,
        verse.verseFractionAt(word.first, verse.text.length), verse.verseFractionAt(word.last + 1, verse.text.length))

    /**
     * [STRIDE] numbers for each printed word: how much of it is inked (below 1, the edge is in
     * it or before it) and that edge's feather; then the orange of a repeat: the letters it
     * covers, `from` to `to` as shares of the word, how much of them is laid, and its feather; then
     * how fresh the ink is, 1 while the edge is in the word and drying over [dryMs] after it.
     * [coats] is how much orange each Arabic word wears, by position from 1.
     */
    fun frame(inkMs: Double, covers: JsRewindCovers?, coats: FloatArray, rewindFeather: Double, dryMs: Double): FloatArray {
        val at = clock.presentedMs(inkMs)
        var edge = 0f
        for (span in washed) {
            val window = clock.plan.windows[span.position] ?: continue
            val progress = englishWashFragmentProgress(span, window.progress(at), verse::fragmentWashProgress)
            if (progress > 0f) edge = span.range.first + (span.range.last + 1 - span.range.first) * progress
        }
        fun coat(span: EnglishInkSpan): Float =
            minOf(coats.getOrElse(span.position - 1) { 0f }, englishInkLayerProgress(span.range, edge)).coerceAtLeast(0f)
        val rewound = covers?.covers?.let { rewind ->
            if (rewind.running) {
                englishRewindRun(rewind, owned, words, rewindFeather.toFloat(), { englishCreepFeather(it.count()) }) {
                    englishTrailedWordProgress(edge, it, trails[it.first])
                }
            } else englishRewoundUnderCoat(rewind, owned, words, creep = true, coat = ::coat) { null }
        }.orEmpty()
        words.forEachIndexed { i, word ->
            val share = rewound.over(word)
            val o = i * STRIDE
            out[o] = share?.ink ?: englishTrailedWordProgress(edge, word, trails[word.first]).coerceAtLeast(0f)
            out[o + 1] = share?.feather ?: englishCreepFeather(word.count())
            out[o + 4] = 0f
            val laid = out[o]
            out[o + 6] = when {
                laid <= 0f || share != null -> 0f
                laid < 1f -> 1f
                else -> (1f - (at - finishes[i]).coerceAtLeast(0L) / dryMs.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
        }
        for (span in owned) {
            val laid = coat(span)
            if (laid <= 0f) continue
            val reveals = englishRepeatReveals(span.range, words, laid, creep = true, repeatFeather = null)
            for (reveal in if (covers?.running == true) rewound.cap(reveals) else reveals) tint(reveal)
        }
        return out
    }

    /** A printed word two Arabic words share ("God-fearing") wears both their tints as one run of letters. */
    private fun tint(reveal: EnglishGlowReveal) {
        val i = words.indexOfFirst { reveal.range.first in it }
        if (i < 0) return
        val length = words[i].count().toFloat()
        val from = (reveal.range.first - words[i].first) / length
        val to = (reveal.range.last + 1 - words[i].first) / length
        val o = i * STRIDE
        if (out[o + 4] > 0f) {
            val before = (out[o + 3] - out[o + 2]) * out[o + 4]
            val start = minOf(out[o + 2], from)
            val end = maxOf(out[o + 3], to)
            out[o + 4] = ((before + (to - from) * reveal.progress) / (end - start)).coerceAtMost(1f)
            out[o + 2] = start
            out[o + 3] = end
        } else {
            out[o + 2] = from
            out[o + 3] = to
            out[o + 4] = reveal.progress
        }
        out[o + 5] = reveal.feather ?: englishCreepFeather(reveal.range.count())
    }

    companion object {
        internal const val STRIDE = 7
    }
}

@JsExport
val ENGLISH_INK_STRIDE: Int = JsEnglishInk.STRIDE

@JsExport
fun englishInk(fragment: JsEnglishFragment, plan: JsEnglishPlan): JsEnglishInk = JsEnglishInk(fragment, plan)

/** The prose the leaf's hand is measured with ([englishLeafReferenceBlock]). */
@JsExport
fun englishReferenceBlock(): String = englishLeafReferenceBlock()

/** [englishLeafHandPx]: the size at which a leaf of prose fills the well, from one measured probe. */
@JsExport
fun englishHandPx(probePx: Double, measuredPx: Double, wellPx: Double): Double =
    englishLeafHandPx(probePx.toFloat(), measuredPx.toFloat(), wellPx.toFloat()).toDouble()

/** [englishLeafFittedLeadingEm]: the leading that sets this leaf flush, or leaves a chapter's end short. */
@JsExport
fun englishLeadingEm(measuredPx: Double, wellPx: Double, pitchesPx: Double): Double =
    englishLeafFittedLeadingEm(ENGLISH_LEAF_LEADING_EM, measuredPx.toFloat(), wellPx.toFloat(), pitchesPx.toFloat()).toDouble()

@JsExport
val ENGLISH_LEADING_EM: Double = ENGLISH_LEAF_LEADING_EM.toDouble()

@JsExport
val ENGLISH_MIN_LEADING_EM: Double = ENGLISH_LEAF_MIN_LEADING_EM.toDouble()

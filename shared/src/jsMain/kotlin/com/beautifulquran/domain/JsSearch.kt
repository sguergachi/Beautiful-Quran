@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.WordSearchHit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.startCoroutine
import kotlin.coroutines.suspendCoroutine

@JsExport
val SEARCH_MAX_HITS: Int = WORD_SEARCH_MAX_HITS

@JsExport
val SEARCH_PREVIEW_LIMIT: Int = WORD_SEARCH_PREVIEW_LIMIT

@JsExport
fun searchNormalizeArabic(text: String): String = normalizeArabicForSearch(text)

@JsExport
fun searchShouldRun(query: String): Boolean = shouldRunWordSearch(query)

/** QSAC's concepts and thesaurus, unpacked once from `search_concepts.json`. */
@JsExport
class JsSearchLexicon {
    internal val concepts = ArrayList<SearchConcept>()
    internal val thesaurus = HashMap<String, List<RelatedSearchTerm>>()

    fun addConcept(
        name: String,
        primaryTerms: Array<String>,
        secondaryTerms: Array<String>,
        category: String,
        domain: String,
        ayahKeys: Array<Int>,
    ) {
        concepts += SearchConcept(
            name, primaryTerms.asList(), secondaryTerms.asList(), category, domain, ayahKeys.toIntArray(),
        )
    }

    /** [related] terms and their [distances], in step. */
    fun addRelated(term: String, related: Array<String>, distances: Array<Int>) {
        thesaurus[term] = related.mapIndexed { i, text -> RelatedSearchTerm(text, distances[i]) }
    }
}

/** Every word of the Quran, in order, ready to search. */
@JsExport
class JsSearchIndex {
    internal val rows = ArrayList<WordSearchIndexEntry>()

    val size: Int get() = rows.size

    fun add(
        surahId: Int,
        ayahNumber: Int,
        position: Int,
        arabic: String,
        translation: String,
        transliteration: String,
        root: String,
        ayahText: String,
        ayahTranslation: String,
        surahNameTransliteration: String,
        surahNameArabic: String,
    ) {
        val previous = rows.lastOrNull()?.takeIf { it.surahId == surahId && it.ayahNumber == ayahNumber }
        rows += WordSearchIndexEntry(
            surahId = surahId,
            ayahNumber = ayahNumber,
            position = position,
            arabic = arabic,
            arabicNorm = normalizeArabicForSearch(arabic),
            translation = translation,
            translationLower = translation.lowercase(),
            transliteration = transliteration,
            transliterationLower = transliteration.lowercase(),
            root = root,
            context = previous?.context ?: WordSearchAyahContext(
                ayahText, ayahTranslation, surahNameTransliteration, surahNameArabic,
            ),
        )
    }

    fun search(query: String, maxHits: Int, lexicon: JsSearchLexicon, sources: dynamic): Array<dynamic> =
        matchWordSearch(
            rows, query, maxHits, lexicon.concepts, lexicon.thesaurus, sources = sourcesOf(sources),
        ).map(::hitObject).toTypedArray()

    /**
     * [search] in slices of [sliceMs]: between them [pause] hands the page its
     * turn and calls back. [done] gets the hits, or null once [isCancelled].
     */
    fun searchInSlices(
        query: String,
        maxHits: Int,
        lexicon: JsSearchLexicon,
        sources: dynamic,
        sliceMs: Double,
        pause: (resume: () -> Unit) -> Unit,
        isCancelled: () -> Boolean,
        done: (hits: Array<dynamic>?, error: Throwable?) -> Unit,
    ) {
        var sliceStart = nowMs()
        suspend {
            matchWordSearchInSteps(
                rows, query, maxHits, lexicon.concepts, lexicon.thesaurus,
                checkCancelled = {
                    if (nowMs() - sliceStart >= sliceMs) {
                        if (isCancelled()) throw SearchAbandoned()
                        suspendCoroutine { rest -> pause { rest.resume(Unit) } }
                        if (isCancelled()) throw SearchAbandoned()
                        sliceStart = nowMs()
                    }
                },
                sources = sourcesOf(sources),
            )
        }.startCoroutine(
            Continuation(EmptyCoroutineContext) { outcome ->
                val error = outcome.exceptionOrNull()
                done(
                    outcome.getOrNull()?.map(::hitObject)?.toTypedArray(),
                    if (error is SearchAbandoned) null else error,
                )
            },
        )
    }
}

private class SearchAbandoned : RuntimeException()

private fun nowMs(): Double = js("performance.now()").unsafeCast<Double>()

private fun sourcesOf(o: dynamic) = WordSearchSources(
    arabic = o.arabic as Boolean,
    wordGloss = o.wordGloss as Boolean,
    transliteration = o.transliteration as Boolean,
    verseTranslation = o.verseTranslation as Boolean,
)

private fun hitObject(hit: WordSearchHit): dynamic {
    val o = newObject()
    o.surahId = hit.surahId
    o.ayahNumber = hit.ayahNumber
    o.position = hit.position
    o.arabic = hit.arabic
    o.translation = hit.translation
    o.transliteration = hit.transliteration
    o.ayahText = hit.ayahText
    o.ayahTranslation = hit.ayahTranslation
    o.surahNameTransliteration = hit.surahNameTransliteration
    o.surahNameArabic = hit.surahNameArabic
    o.matchLabel = hit.matchLabel
    o.matchTerms = hit.matchTerms.toTypedArray()
    o.targetPositions = hit.targetPositions.toTypedArray()
    o.correctedQuery = hit.correctedQuery
    o.matchReason = hit.matchReason
    o.displayText = hit.displayText
    o.displaySource = hit.displaySource.name.lowercase()
    return o
}

private val NO_HIT = WordSearchHit(0, 0, 0, "", "", "", "", "", "", "")

/** [sectionWordSearchHits] over the hits' surahs alone: each section lists its hits by index. */
@JsExport
fun searchSections(surahIds: Array<Int>, expandedSurahIds: Array<Int>, previewLimit: Int): Array<dynamic> =
    sectionWordSearchHits(
        surahIds.mapIndexed { i, surahId -> NO_HIT.copy(surahId = surahId, position = i) },
        expandedSurahIds.toSet(),
        previewLimit,
    ).map { section ->
        val o = newObject()
        o.surahId = section.surahId
        o.hits = section.hits.map { it.position }.toTypedArray()
        o.totalCount = section.totalCount
        o.expanded = section.expanded
        o.hiddenCount = section.hiddenCount
        o
    }.toTypedArray()

@JsExport
fun searchHitSpans(
    displayText: String,
    query: String,
    translation: String,
    matchLabel: String?,
    matchTerms: Array<String>,
    matchReason: String,
): Array<dynamic> = searchHitHighlightSpans(
    NO_HIT.copy(
        displayText = displayText,
        translation = translation,
        matchLabel = matchLabel,
        matchTerms = matchTerms.asList(),
        matchReason = matchReason,
    ),
    query,
).map { span ->
    val o = newObject()
    o.text = span.text
    o.highlighted = span.highlighted
    o
}.toTypedArray()

/** `{ surahIds, ayahTarget }`: the chapters [query] names, best first. */
@JsExport
fun searchFilterSurahs(surahs: Array<dynamic>, query: String): dynamic {
    val result = filterSurahs(
        surahs.map {
            Surah(
                it.id as Int, it.nameArabic as String, it.nameTransliteration as String,
                it.nameTranslation as String, "", it.ayahCount as Int,
            )
        },
        query,
    )
    val o = newObject()
    o.surahIds = result.surahs.map { it.id }.toTypedArray()
    o.ayahTarget = result.ayahTarget
    return o
}

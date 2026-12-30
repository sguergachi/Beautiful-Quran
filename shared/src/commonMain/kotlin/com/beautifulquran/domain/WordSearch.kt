package com.beautifulquran.domain

import com.beautifulquran.data.model.SurahWordSearchSection
import com.beautifulquran.data.model.WordSearchDisplaySource
import com.beautifulquran.data.model.WordSearchHit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** Soft cap so a very common English gloss cannot flood the cover sheet. */
const val WORD_SEARCH_MAX_HITS = 400

/** Minimum trimmed query length before Quran-wide word search runs. */
const val WORD_SEARCH_MIN_QUERY_LENGTH = 2

/** How many ayah hits to show per surah before the expand line. */
const val WORD_SEARCH_PREVIEW_LIMIT = 3

/** Keeps visible concept evidence ahead of any bounded corroboration bonus. */
private const val VISIBLE_CONCEPT_EVIDENCE_BONUS = 300

/** Text surfaces currently visible in the reader. Hidden translations must not affect search. */
data class WordSearchSources(
    val arabic: Boolean = true,
    val wordGloss: Boolean = true,
    val transliteration: Boolean = true,
    val verseTranslation: Boolean = true,
)

/**
 * The ayah- and surah-level text every word of one ayah shares.
 *
 * Held **once per ayah** and referenced by each word's [WordSearchIndexEntry].
 * The index covers 77,428 word rows across only 6,236 ayahs, so storing these
 * four strings per *word* — which is what `Cursor.getString()` hands back, a
 * fresh instance per row — duplicated ~31 M characters and retained tens of
 * megabytes for the life of the process. One instance per ayah cuts that to
 * ~2.3 M characters.
 */
data class WordSearchAyahContext(
    val ayahText: String,
    val ayahTranslation: String,
    val surahNameTransliteration: String,
    val surahNameArabic: String,
)

/**
 * Lightweight word row used to build (and unit-test) Quran-wide search
 * without needing the Android SQLite wrapper.
 *
 * Per-word strings are stored inline; everything ayah-wide lives behind
 * [context] so it is not copied 12× per verse.
 */
data class WordSearchIndexEntry(
    val surahId: Int,
    val ayahNumber: Int,
    val position: Int,
    val arabic: String,
    val arabicNorm: String,
    val translation: String,
    val translationLower: String,
    val transliteration: String,
    val transliterationLower: String,
    val root: String = "",
    /** Shared with every other word of this ayah — see [WordSearchAyahContext]. */
    val context: WordSearchAyahContext,
) {
    val ayahText: String get() = context.ayahText
    val ayahTranslation: String get() = context.ayahTranslation
    val surahNameTransliteration: String get() = context.surahNameTransliteration
    val surahNameArabic: String get() = context.surahNameArabic
}

fun WordSearchIndexEntry.toHit(): WordSearchHit =
    WordSearchHit(
        surahId = surahId,
        ayahNumber = ayahNumber,
        position = position,
        arabic = arabic,
        translation = translation,
        transliteration = transliteration,
        ayahText = ayahText,
        ayahTranslation = ayahTranslation,
        surahNameTransliteration = surahNameTransliteration,
        surahNameArabic = surahNameArabic,
    )

/**
 * Returns true when [query] is long enough to run word search. Callers that
 * also treat `surah:ayah` as a jump reference should skip word search for
 * those queries themselves.
 */
fun isWordSearchQuery(query: String): Boolean {
    return parseSearchQuery(query).text.length >= WORD_SEARCH_MIN_QUERY_LENGTH
}

/** Candidate term for cold first results; phrases may consist entirely of short words. */
fun quickSearchFallbackTerm(query: String): String? {
    val words = (if (EnglishContractions.mayExpand(query)) EnglishContractions.words(query) else
        query.split(Regex("[^\\p{L}\\p{N}]+")))
        .filter(String::isNotEmpty)
    return words.maxByOrNull(String::length)?.takeIf { words.size > 1 || it.length >= 4 }
}

/**
 * Ranks the reader-visible [sources], related QAC-root words, and QSAC
 * [concepts]. Enclosing the whole query in double quotes keeps only literal
 * whole-word/phrase matches from those visible sources.
 */
fun matchWordSearch(
    index: List<WordSearchIndexEntry>,
    query: String,
    maxHits: Int = WORD_SEARCH_MAX_HITS,
    concepts: List<SearchConcept> = emptyList(),
    thesaurus: Map<String, List<RelatedSearchTerm>> = emptyMap(),
    checkCancelled: () -> Unit = {},
    sources: WordSearchSources = WordSearchSources(),
): List<WordSearchHit> {
    var outcome: Result<List<WordSearchHit>>? = null
    // This checkpoint never suspends, so the search is over when startCoroutine returns.
    suspend {
        matchWordSearchInSteps(index, query, maxHits, concepts, thesaurus, { checkCancelled() }, sources)
    }.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
    return outcome!!.getOrThrow()
}

/**
 * [matchWordSearch], stopping at [checkCancelled] every few milliseconds of
 * work. It may suspend there, which is how the web's one thread stays free to
 * take the next keystroke, or throw to abandon the search.
 */
suspend fun matchWordSearchInSteps(
    index: List<WordSearchIndexEntry>,
    query: String,
    maxHits: Int = WORD_SEARCH_MAX_HITS,
    concepts: List<SearchConcept> = emptyList(),
    thesaurus: Map<String, List<RelatedSearchTerm>> = emptyMap(),
    checkCancelled: suspend () -> Unit,
    sources: WordSearchSources = WordSearchSources(),
): List<WordSearchHit> {
    val parsed = parseSearchQuery(query)
    if (parsed.text.length < WORD_SEARCH_MIN_QUERY_LENGTH || maxHits <= 0) return emptyList()
    // An Arabic query searches the Arabic text itself, whatever English
    // surface the reader shows; its literal matches then bridge to the
    // English semantic tiers through their own word glosses (see below).
    val arabicText = normalizeArabicForSearch(parsed.text)
    val isArabicQuery = arabicText.isNotEmpty()
    val sources = if (isArabicQuery) sources.copy(arabic = true) else sources
    // Glosses of the literally matched Arabic words (with how many words
    // carry each) and their ayahs' verse translations: the semantic bridge.
    val arabicSeedGlosses = LinkedHashMap<String, Int>()
    val arabicSeedTranslations = linkedSetOf<String>()
    // Ayahs that visibly show the typed Arabic (concept evidence).
    val arabicLiteralKeys = HashSet<Int>()
    var arabicSeedCache: List<ParsedSearchQuery>? = null
    data class RankedHit(
        val key: Int,
        val indexAt: Int,
        val position: Int,
        val score: Int,
        val matchLabel: String? = null,
        val matchTerms: List<String> = emptyList(),
        val correctedQuery: String? = null,
        val matchReason: String = "Text match",
    )
    val ranked = HashMap<Int, RankedHit>(512)
    val firstIndex = HashMap<Int, Int>(7_000)
    val matchedRoots = HashSet<String>()
    fun add(
        indexAt: Int,
        position: Int,
        score: Int,
        label: String? = null,
        terms: List<String> = emptyList(),
        correction: String? = null,
        reason: String = "Text match",
    ) {
        if (score <= 0) return
        val entry = index[indexAt]
        val key = entry.surahId * 1_000 + entry.ayahNumber
        val current = ranked[key]
        if (current == null || score > current.score ||
            (score == current.score && position > 0 && current.position == 0)
        ) {
            ranked[key] = RankedHit(
                key,
                indexAt,
                position,
                score,
                label,
                terms,
                correction,
                reason,
            )
        }
    }

    suspend fun scanOriginal(allowFuzzy: Boolean) {
        arabicSeedCache = null
        val arabic = normalizeArabicForSearch(parsed.text)
        // Ayah-level Arabic keeps word boundaries so a phrase can be bounded.
        val arabicPhrase = normalizeArabicPhraseForSearch(parsed.text)
        val latin = parsed.copy(text = if (arabic.isEmpty()) parsed.text.lowercase() else "")
        val arabicCache = HashMap<String, Int>()
        val glossCache = HashMap<String, Int>(24_000)
        val transliterationCache = HashMap<String, Int>(20_000)
        fun cached(
            text: String,
            query: ParsedSearchQuery,
            cache: HashMap<String, Int>,
        ): Int = cache.getOrPut(text) {
            searchLowerTextRelevance(text, query.text, query.exactOnly, allowFuzzy)
        }
        for (i in index.indices) {
            if ((i and 0xfff) == 0) checkCancelled()
            val entry = index[i]
            val arabicMatch = if (sources.arabic && arabic.isNotEmpty()) {
                // Arabic words carry proclitics (و ف ب ك ل ال) the typist
                // omits; the typed word must still begin the stripped word.
                arabicCache.getOrPut(entry.arabicNorm) {
                    maxOf(
                        arabicWordRelevance(entry.arabicNorm, arabic, parsed.exactOnly),
                        searchLowerTextRelevance(entry.arabicNorm, arabic, parsed.exactOnly, allowFuzzy),
                    )
                }
            } else null
            val glossMatch = if (sources.wordGloss) {
                cached(entry.translationLower, latin, glossCache)
            } else null
            val transliterationMatch = if (sources.transliteration) {
                cached(entry.transliterationLower, latin, transliterationCache)
            } else null
            val score = maxOf(arabicMatch ?: 0, glossMatch ?: 0, transliterationMatch ?: 0)
            val correction = if (allowFuzzy && score > 0) {
                if (sources.arabic && arabic.isNotEmpty()) {
                    fuzzyWordMatch(entry.arabicNorm, arabic)
                } else {
                    (if (sources.wordGloss) {
                        fuzzyWordMatch(entry.translationLower, latin.text)
                    } else null) ?: if (sources.transliteration) {
                        fuzzyWordMatch(entry.transliterationLower, latin.text)
                    } else null
                }
            } else null
            if (score > 0) add(
                i,
                entry.position,
                score,
                terms = listOfNotNull(correction),
                correction = correction,
                reason = if (allowFuzzy) "Spelling match" else "Text match",
            )
            if (!parsed.exactOnly && score > 0 && entry.root.isNotEmpty()) matchedRoots += entry.root
            val key = entry.surahId * 1_000 + entry.ayahNumber
            if (isArabicQuery && arabicMatch != null && arabicMatch > 0) {
                arabicSeedGlosses.add(entry.translationLower, 1)
                arabicSeedTranslations += entry.ayahTranslation
                arabicLiteralKeys += key
            }
        }
        var at = 0
        var ayahs = 0
        while (at < index.size) {
            if ((ayahs++ and 0x3f) == 0) checkCancelled()
            val anchor = index[at]
            val first = at
            firstIndex.getOrPut(anchor.surahId * 1_000 + anchor.ayahNumber) { first }
            var end = at + 1
            while (end < index.size && index[end].surahId == anchor.surahId &&
                index[end].ayahNumber == anchor.ayahNumber
            ) {
                end++
            }
            val ayahArabic = if (sources.arabic && arabic.isNotEmpty()) {
                normalizeArabicPhraseForSearch(anchor.ayahText)
            } else ""
            val arabicScore = if (ayahArabic.isEmpty()) 0 else searchTextRelevance(
                ayahArabic,
                parsed.copy(text = arabicPhrase),
                allowFuzzy,
            )
            if (arabicScore > 0) arabicLiteralKeys += anchor.surahId * 1_000 + anchor.ayahNumber
            val score = maxOf(
                arabicScore,
                if (sources.verseTranslation) {
                    searchTextRelevance(anchor.ayahTranslation, latin, allowFuzzy)
                } else 0,
                if (sources.wordGloss && (parsed.text.any(Char::isWhitespace) || EnglishContractions.mayExpand(parsed.text))) {
                    searchTextRelevance(sameAyahGlossLine(index, at), latin, allowFuzzy)
                } else {
                    0
                },
                if (sources.transliteration && parsed.text.any(Char::isWhitespace)) {
                    searchTextRelevance(sameAyahTransliterationLine(index, at), latin, allowFuzzy)
                } else 0,
            )
            val correction = if (allowFuzzy && score > 0) {
                if (sources.arabic && arabic.isNotEmpty()) {
                    fuzzyWordMatch(ayahArabic, arabicPhrase)
                } else {
                    (if (sources.verseTranslation) {
                        fuzzyWordMatch(EnglishTypography.fold(anchor.ayahTranslation).lowercase(), latin.text)
                    } else null) ?: (if (sources.wordGloss) {
                        fuzzyWordMatch(sameAyahGlossLine(index, at).lowercase(), latin.text)
                    } else null) ?: if (sources.transliteration) {
                        fuzzyWordMatch(sameAyahTransliterationLine(index, at).lowercase(), latin.text)
                    } else null
                }
            } else null
            add(
                at,
                position = 0,
                score = score,
                terms = listOfNotNull(correction),
                correction = correction,
                reason = if (allowFuzzy) "Spelling match" else "Text match",
            )
            at = end
        }
    }

    /**
     * Each content word of a phrase whose whole run matched no single word
     * (الرحمن الرحيم), with its own glosses and translations, so every word
     * contributes seeds. Particles never seed: في reaches every surah.
     */
    suspend fun arabicPhraseSeedGroups(): List<ArabicSeedGroup> {
        if (normalizeArabicPhraseForSearch(parsed.text).split(' ').size < 2) return emptyList()
        val terms = arabicQueryTerms(parsed.text)
        if (terms.isEmpty()) return emptyList()
        val groups = terms.map { ArabicSeedGroup(LinkedHashMap(), linkedSetOf()) }
        val caches = terms.map { HashMap<String, Boolean>() }
        for (i in index.indices) {
            if ((i and 0xfff) == 0) checkCancelled()
            val entry = index[i]
            terms.forEachIndexed { t, term ->
                val hit = caches[t].getOrPut(entry.arabicNorm) {
                    arabicWordRelevance(entry.arabicNorm, term, exactOnly = false) > 0
                }
                if (hit) {
                    groups[t].glosses.add(entry.translationLower, 1)
                    groups[t].translations += entry.ayahTranslation
                }
            }
        }
        return groups
    }

    /**
     * English queries that carry an Arabic query to its semantic tiers, the
     * most attested first: content words of the literally matched words'
     * glosses. Before word glosses sync, verse translations bridge instead.
     * Computed once per literal scan.
     */
    suspend fun arabicSeedQueries(): List<ParsedSearchQuery> {
        if (parsed.exactOnly) return emptyList()
        arabicSeedCache?.let { return it }
        val groups = if (arabicSeedTranslations.isNotEmpty()) {
            listOf(ArabicSeedGroup(arabicSeedGlosses, arabicSeedTranslations))
        } else {
            arabicPhraseSeedGroups()
        }
        val glossSeeds = interleaveSeeds(groups.map { arabicGlossSeeds(it.glosses) }).take(12)
        val seeds = glossSeeds.ifEmpty {
            val quranTranslations = firstIndex.values
                .map { index[it].ayahTranslation.lowercase() }
                .distinct()
            interleaveSeeds(groups.map { arabicTranslationSeeds(it.translations, quranTranslations) }).take(4)
        }
        return seeds.map { ParsedSearchQuery(it, exactOnly = false) }.also { arabicSeedCache = it }
    }

    suspend fun scanConcepts(
        allowFuzzy: Boolean,
        seedQueries: List<ParsedSearchQuery>? = null,
    ) {
        if (parsed.exactOnly || concepts.isEmpty()) return
        data class SemanticRank(
            val best: Int,
            val bonus: Int,
            val label: String,
            val correction: String?,
            val terms: List<String>,
        ) {
            val total: Int get() = best + bonus
        }
        val semantic = HashMap<Int, SemanticRank>()
        val evidenceCache = HashMap<Int, Boolean>()
        for (concept in concepts) {
            checkCancelled()
            val score = if (seedQueries != null) {
                seedQueries.maxOfOrNull { conceptRelevance(concept, it, allowFuzzy = false) } ?: 0
            } else {
                conceptRelevance(concept, parsed, allowFuzzy)
            }
            if (score <= 0) continue
            val correction = if (seedQueries != null) null else if (allowFuzzy) {
                sequenceOf(concept.name)
                    .plus(concept.primaryTerms)
                    .plus(concept.secondaryTerms)
                    .mapNotNull { fuzzyWordMatch(it.lowercase(), parsed.text.lowercase()) }
                    .firstOrNull()
            } else {
                null
            }
            val terms = conceptHighlightTerms(concept)
            val evidenceQueries = seedQueries
                ?: listOf(ParsedSearchQuery(correction ?: parsed.text, exactOnly = false))
            for (key in concept.ayahKeys) {
                fun evidence(): Boolean {
                    if (isArabicQuery && key in arabicLiteralKeys) return true
                    val at = firstIndex[key] ?: return false
                    val ayahTranslation = if (sources.verseTranslation) index[at].ayahTranslation else null
                    val glossLine = if (sources.wordGloss) sameAyahGlossLine(index, at) else null
                    val transliterationLine = if (sources.transliteration) {
                        sameAyahTransliterationLine(index, at)
                    } else null
                    return evidenceQueries.any { evidenceQuery ->
                        listOfNotNull(ayahTranslation, glossLine, transliterationLine).any {
                            searchTextRelevance(it, evidenceQuery, false) > 0
                        }
                    }
                }
                // Without a per-concept correction the evidence queries are
                // the same for every concept: judge each ayah once.
                val hasVisibleEvidence = if (correction == null) {
                    evidenceCache.getOrPut(key, ::evidence)
                } else {
                    evidence()
                }
                val groundedScore = score + if (hasVisibleEvidence) {
                    VISIBLE_CONCEPT_EVIDENCE_BONUS
                } else {
                    0
                }
                val current = semantic[key]
                semantic[key] = if (current == null) {
                    SemanticRank(groundedScore, bonus = 0, concept.name, correction, terms)
                } else {
                    SemanticRank(
                        best = maxOf(current.best, groundedScore),
                        bonus = (current.bonus + minOf(current.best, groundedScore) / 5)
                            .coerceAtMost(250),
                        label = if (groundedScore > current.best) concept.name else current.label,
                        correction = if (groundedScore > current.best) correction else current.correction,
                        terms = (current.terms + terms).distinctBy(String::lowercase),
                    )
                }
            }
        }
        for ((key, match) in semantic) {
            firstIndex[key]?.let {
                add(
                    it,
                    position = 0,
                    score = match.total,
                    label = match.label,
                    terms = listOfNotNull(match.correction) + match.terms,
                    correction = match.correction,
                    reason = "Concept · ${match.label}",
                )
            }
        }
    }

    data class RelatedMatch(val score: Int, val terms: List<String>)

    fun bestRelated(text: String, related: List<RelatedSearchTerm>): RelatedMatch? {
        var bestScore = 0
        var bestTerm: String? = null
        val terms = ArrayList<String>(related.size)
        val lower = EnglishTypography.fold(text).lowercase()
        for (candidate in related) {
            val score = searchLowerTextRelevance(
                lower,
                EnglishTypography.fold(candidate.text).lowercase(),
                exactOnly = false,
                allowFuzzy = false,
            ) - (1_100 + candidate.distance * 150)
            if (score > bestScore) {
                bestScore = score
                bestTerm = candidate.text
            }
            if (score > 0) terms += candidate.text
        }
        return bestTerm?.let { term ->
            RelatedMatch(bestScore, listOf(term) + terms.filterNot { it == term })
        }
    }

    suspend fun scanRelated(related: List<RelatedSearchTerm>) {
        if (related.isEmpty() || (!sources.wordGloss && !sources.verseTranslation)) return
        if (sources.wordGloss) {
            val noMatch = RelatedMatch(0, emptyList())
            val cache = HashMap<String, RelatedMatch>(24_000)
            for (i in index.indices) {
                if ((i and 0xfff) == 0) checkCancelled()
                val entry = index[i]
                val match = cache.getOrPut(entry.translationLower) {
                    bestRelated(entry.translationLower, related) ?: noMatch
                }
                if (match.score <= 0) continue
                add(
                    i,
                    entry.position,
                    match.score,
                    terms = match.terms,
                    reason = "Related · ${match.terms.first()}",
                )
            }
        }
        var at = 0
        var ayahs = 0
        while (at < index.size) {
            if ((ayahs++ and 0x3f) == 0) checkCancelled()
            val anchor = index[at]
            var end = at + 1
            while (end < index.size && index[end].surahId == anchor.surahId &&
                index[end].ayahNumber == anchor.ayahNumber
            ) {
                end++
            }
            val match = listOfNotNull(
                if (sources.verseTranslation) bestRelated(anchor.ayahTranslation, related) else null,
                if (sources.wordGloss) bestRelated(sameAyahGlossLine(index, at), related) else null,
            ).maxByOrNull { it.score }
            if (match != null) {
                add(
                    at,
                    position = 0,
                    score = match.score,
                    terms = match.terms,
                    reason = "Related · ${match.terms.first()}",
                )
            }
            at = end
        }
    }

    scanOriginal(allowFuzzy = false)
    if (isArabicQuery) {
        if (!parsed.exactOnly) scanConcepts(allowFuzzy = false, seedQueries = arabicSeedQueries())
    } else {
        scanConcepts(allowFuzzy = false)
    }
    if (ranked.size < 3) {
        if (isArabicQuery) {
            if (!parsed.exactOnly) {
                val related = arabicSeedQueries()
                    .flatMap { seed -> seed.text.split(' ').filter { it.length >= 3 } }
                    .flatMap { word -> thesaurus[word].orEmpty() }
                    .distinctBy { it.text.lowercase() }
                scanRelated(related)
            }
        } else {
            thesaurusLookupKey(parsed)?.let { key ->
                scanRelated(thesaurus[key].orEmpty())
            }
        }
    }
    if (ranked.isEmpty()) {
        scanOriginal(allowFuzzy = true)
        if (isArabicQuery) {
            if (!parsed.exactOnly) scanConcepts(allowFuzzy = false, seedQueries = arabicSeedQueries())
        } else {
            scanConcepts(allowFuzzy = true)
        }
    }
    if (!parsed.exactOnly && matchedRoots.isNotEmpty()) {
        for (i in index.indices) {
            if ((i and 0xfff) == 0) checkCancelled()
            if (index[i].root in matchedRoots) {
                add(
                    i,
                    index[i].position,
                    score = 1_450,
                    terms = listOf(if (sources.wordGloss) index[i].translation else index[i].arabic),
                    reason = "Same Arabic root",
                )
            }
        }
    }

    return ranked.values
        .sortedWith(
            compareByDescending<RankedHit> { it.score }
                .thenBy { it.key }
                .thenBy { it.position },
        )
        .take(maxHits)
        .map { match ->
            val anchor = index[match.indexAt]
            val display = snippetDisplayText(
                anchor,
                index,
                match.indexAt,
                parsed.text,
                match.matchLabel.orEmpty(),
                match.matchTerms,
                sources,
            )
            val targetIndices = (
                listOfNotNull(match.indexAt.takeIf { match.position > 0 }) +
                    visibleSearchTargetIndices(
                        index,
                        match.indexAt,
                        display.text,
                        parsed.text,
                        match.matchLabel.orEmpty(),
                        match.matchTerms,
                    )
                ).distinct().sortedBy { index[it].position }
            val targetAt = targetIndices.firstOrNull()
            val target = targetAt?.let(index::get)
            val base = (target ?: anchor).toHit().copy(
                matchLabel = match.matchLabel,
                matchTerms = match.matchTerms,
                targetPositions = targetIndices.map { index[it].position }.distinct(),
                correctedQuery = match.correctedQuery,
                matchReason = match.matchReason,
                displayText = display.text,
                displaySource = display.source,
            )
            if (target == null) {
                base.copy(position = 0, arabic = "", translation = "", transliteration = "")
            } else {
                base
            }
        }
}

/** The first whole word in [text] at most one edit from [query]. */
fun fuzzyWordMatch(text: String, query: String): String? {
    if (query.length < 4 || query.any { !it.isLetterOrDigit() }) return null
    var start = -1
    for (i in 0..text.length) {
        if (i < text.length && text[i].isLetterOrDigit()) {
            if (start < 0) start = i
        } else if (start >= 0) {
            if (isWithinOneEdit(text, start, i, query)) return text.substring(start, i)
            start = -1
        }
    }
    return null
}

/** True when one whole word in [text] is at most one edit from [query]. */
fun fuzzyWordContains(text: String, query: String): Boolean = fuzzyWordMatch(text, query) != null

/** Corrected vocabulary term shown only when spelling fallback won. */
fun spellingCorrection(hits: Iterable<WordSearchHit>): String? =
    hits.firstNotNullOfOrNull(WordSearchHit::correctedQuery)

/** Searchable concept vocabulary carried to the renderer as grounded highlight candidates. */
private fun conceptHighlightTerms(concept: SearchConcept): List<String> =
    sequenceOf(concept.name)
        .plus(concept.primaryTerms)
        .plus(concept.secondaryTerms)
        .flatMap { alignmentWordPattern.findAll(it).map { it.value } }
        .filter { it.length >= 3 && it.lowercase() !in highlightFillers }
        .distinctBy(String::lowercase)
        .toList()

private fun isWithinOneEdit(text: String, start: Int, end: Int, query: String): Boolean {
    val wordLength = end - start
    if (kotlin.math.abs(wordLength - query.length) > 1) return false
    var wordAt = start
    var queryAt = 0
    var edits = 0
    while (wordAt < end && queryAt < query.length) {
        if (text[wordAt] == query[queryAt]) {
            wordAt++
            queryAt++
        } else {
            edits++
            if (edits > 1) break
            when {
                wordLength > query.length -> wordAt++
                wordLength < query.length -> queryAt++
                else -> {
                    wordAt++
                    queryAt++
                }
            }
        }
    }
    edits += end - wordAt + query.length - queryAt
    if (edits <= 1) return true

    if (wordLength != query.length) return false
    val first = (0 until wordLength).firstOrNull { text[start + it] != query[it] } ?: return true
    if (first + 1 >= wordLength ||
        text[start + first] != query[first + 1] ||
        text[start + first + 1] != query[first]
    ) {
        return false
    }
    return (first + 2 until wordLength).all { text[start + it] == query[it] }
}

data class WordSearchSnippet(
    val text: String,
    val source: WordSearchDisplaySource,
)

/** Chooses only among text surfaces visible under the active reader settings. */
fun snippetDisplayText(
    entry: WordSearchIndexEntry,
    index: List<WordSearchIndexEntry>,
    at: Int,
    query: String,
    semanticLabel: String = "",
    semanticTerms: List<String> = emptyList(),
    sources: WordSearchSources = WordSearchSources(),
): WordSearchSnippet {
    val candidates = buildList {
        // An Arabic query is shown its Arabic ayah, not the English surface.
        if (sources.arabic && normalizeArabicForSearch(query).isNotEmpty()) {
            add(WordSearchSnippet(entry.ayahText, WordSearchDisplaySource.ARABIC))
        }
        if (sources.verseTranslation) {
            add(WordSearchSnippet(entry.ayahTranslation, WordSearchDisplaySource.VERSE_TRANSLATION))
        }
        if (sources.wordGloss) {
            add(WordSearchSnippet(sameAyahGlossLine(index, at), WordSearchDisplaySource.WORD_GLOSS))
        }
        if (sources.transliteration) {
            add(
                WordSearchSnippet(
                    sameAyahTransliterationLine(index, at),
                    WordSearchDisplaySource.TRANSLITERATION,
                ),
            )
        }
        if (sources.arabic) {
            add(WordSearchSnippet(entry.ayahText, WordSearchDisplaySource.ARABIC))
        }
    }
    // An Arabic query's snippet is its Arabic ayah even when the match is
    // semantic and no typed word appears in it (whole excerpt goes gold).
    if (normalizeArabicForSearch(query).isNotEmpty()) {
        candidates.firstOrNull { it.source == WordSearchDisplaySource.ARABIC }
            ?.let { return it }
    }
    return candidates.firstOrNull { candidate ->
        highlightNeedles(
            candidate.text,
            query,
            if (candidate.source == WordSearchDisplaySource.WORD_GLOSS) entry.translation else "",
            semanticLabel,
            semanticTerms = semanticTerms,
        ).isNotEmpty()
    } ?: candidates.firstOrNull() ?: WordSearchSnippet("", WordSearchDisplaySource.WORD_GLOSS)
}

/** Resolves an ayah-level result to the word gloss behind its visible gold term. */
fun visibleSearchTargetIndex(
    index: List<WordSearchIndexEntry>,
    at: Int,
    displayText: String,
    query: String,
    semanticLabel: String = "",
    semanticTerms: List<String> = emptyList(),
): Int? = visibleSearchTargetIndices(
    index,
    at,
    displayText,
    query,
    semanticLabel,
    semanticTerms,
).firstOrNull()

/** Every word gloss behind the visible highlighted terms, in Quran order. */
private fun visibleSearchTargetIndices(
    index: List<WordSearchIndexEntry>,
    at: Int,
    displayText: String,
    query: String,
    semanticLabel: String = "",
    semanticTerms: List<String> = emptyList(),
): List<Int> {
    if (at !in index.indices) return emptyList()
    val anchor = index[at]
    var lo = at
    while (
        lo > 0 && index[lo - 1].surahId == anchor.surahId &&
        index[lo - 1].ayahNumber == anchor.ayahNumber
    ) lo--
    var hi = at
    while (
        hi + 1 < index.size && index[hi + 1].surahId == anchor.surahId &&
        index[hi + 1].ayahNumber == anchor.ayahNumber
    ) hi++

    val parsedQuery = parseSearchQuery(query)
    val arabicQuery = normalizeArabicForSearch(parsedQuery.text).isNotEmpty()
    val arabicTerms = arabicQueryTerms(parsedQuery.text)
    if (arabicTerms.isNotEmpty()) {
        val arabicTargets = (lo..hi).filter { i ->
            arabicTerms.any { term ->
                arabicWordRelevance(index[i].arabicNorm, term, parsedQuery.exactOnly) > 0
            }
        }
        // Semantic (concept/related) ayahs may not contain the typed word:
        // fall through and ground them in the gloss behind the gold term.
        if (arabicTargets.isNotEmpty()) return arabicTargets
    }

    val needles = highlightNeedles(displayText, query, "", semanticLabel, semanticTerms)
    val terms = (needles
        .flatMap { needle ->
            listOf(needle) + Regex("[\\p{L}\\p{N}]+").findAll(needle).map { it.value } +
                if (EnglishContractions.mayExpand(needle)) EnglishContractions.words(needle) else emptyList()
        } + if (arabicQuery) {
            // Arabic display can never show the English semantic terms, so
            // ground the hit in the word gloss behind them directly.
            (semanticTerms + semanticLabel).flatMap {
                Regex("[\\p{L}\\p{N}]+").findAll(it).map { it.value }
            }
        } else {
            emptyList()
        })
        .filter { it.length >= 3 && it.lowercase() !in highlightFillers }
        .distinctBy(String::lowercase)
    val targets = (lo..hi).filter { i ->
        (terms.maxOfOrNull { term ->
            glossAlignmentRelevance(index[i].translationLower, term)
        } ?: 0) > 0
    }
    if (targets.isNotEmpty()) return targets

    val auxiliaryOnly = needles
        .flatMap { Regex("[\\p{L}\\p{N}]+").findAll(it).map { it.value } }
        .all { it.lowercase() in translationOnlyAuxiliaries }
    if (!auxiliaryOnly) return emptyList()

    // Saheeh International sometimes adds an English auxiliary that has no
    // one-to-one Quran word gloss ("could see", "could have taken"). Walk
    // outward from that visible match and pulse its nearest grounded verb.
    for (term in neighboringVisibleTerms(displayText, needles)) {
        val target = (lo..hi).maxByOrNull { i ->
            glossAlignmentRelevance(index[i].translationLower, term)
        } ?: continue
        if (glossAlignmentRelevance(index[target].translationLower, term) > 0) return listOf(target)
    }
    return emptyList()
}

private val alignmentWordPattern = Regex("[\\p{L}\\p{N}]+")

private fun alignmentForm(word: String): String = when {
    word.length > 4 && word.endsWith("ing") -> word.dropLast(3)
    word.length > 6 && word.endsWith("ness") -> word.dropLast(4)
    word.length > 5 && word.endsWith("ies") -> word.dropLast(3) + "y"
    word.length > 4 && word.endsWith("s") -> word.dropLast(1)
    else -> word
}

/** Whole-token/stem score for mapping visible translation evidence to a Quran gloss. */
fun glossAlignmentRelevance(gloss: String, visibleTerm: String): Int {
    val glossWords = alignmentWordPattern.findAll(gloss.lowercase()).map { it.value }.toList()
    val termWords = alignmentWordPattern.findAll(visibleTerm.lowercase()).map { it.value }.toList()
    if (glossWords.isEmpty() || termWords.isEmpty()) return 0
    if (glossWords.windowed(termWords.size).any { it == termWords }) return 2
    val glossForms = glossWords.mapTo(HashSet(glossWords.size), ::alignmentForm)
    return if (termWords.all { alignmentForm(it) in glossForms }) 1 else 0
}

/** Nearby content words that can ground a translation-only auxiliary match. */
private fun neighboringVisibleTerms(text: String, needles: List<String>): List<String> {
    val words = Regex("[\\p{L}\\p{N}]+").findAll(text).toList()
    val range = needles.firstNotNullOfOrNull { needle ->
        text.indexOf(needle, ignoreCase = true).takeIf { it >= 0 }?.let { it until it + needle.length }
    } ?: return emptyList()
    val first = words.indexOfFirst { it.range.last >= range.first }
    val last = words.indexOfLast { it.range.first <= range.last }
    if (first < 0 || last < first) return emptyList()
    return buildList {
        for (distance in 1..minOf(4, maxOf(words.size - last, first + 1))) {
            listOf(last + distance, first - distance).forEach { at ->
                val term = words.getOrNull(at)?.value ?: return@forEach
                if (term.length >= 2 && term.lowercase() !in targetContextFillers) add(term)
            }
        }
    }.distinctBy(String::lowercase)
}

/** Space-joined English glosses, coalescing adjacent shared-phrase copies. */
fun sameAyahGlossLine(index: List<WordSearchIndexEntry>, at: Int): String {
    if (at !in index.indices) return ""
    val anchor = index[at]
    var lo = at
    while (
        lo > 0 &&
        index[lo - 1].surahId == anchor.surahId &&
        index[lo - 1].ayahNumber == anchor.ayahNumber
    ) {
        lo--
    }
    var hi = at
    while (
        hi + 1 < index.size &&
        index[hi + 1].surahId == anchor.surahId &&
        index[hi + 1].ayahNumber == anchor.ayahNumber
    ) {
        hi++
    }
    val parts = ArrayList<String>(hi - lo + 1)
    for (i in lo..hi) {
        val entry = index[i]
        val part = entry.translation.trim()
        val previous = index.getOrNull(i - 1)?.takeIf { i > lo }
        val sharedPhrase = previous != null &&
            part.equals(previous.translation.trim(), ignoreCase = true) &&
            entry.arabicNorm != previous.arabicNorm
        if (part.isNotEmpty() && !sharedPhrase) {
            parts += part
        }
    }
    return parts.joinToString(" ")
}

/** Space-joined transliteration shown beneath Arabic when that reader option is enabled. */
fun sameAyahTransliterationLine(index: List<WordSearchIndexEntry>, at: Int): String =
    sameAyahLine(index, at) { it.transliteration }

private fun sameAyahLine(
    index: List<WordSearchIndexEntry>,
    at: Int,
    text: (WordSearchIndexEntry) -> String,
): String {
    if (at !in index.indices) return ""
    val anchor = index[at]
    var lo = at
    while (
        lo > 0 && index[lo - 1].surahId == anchor.surahId &&
        index[lo - 1].ayahNumber == anchor.ayahNumber
    ) lo--
    var hi = at
    while (
        hi + 1 < index.size && index[hi + 1].surahId == anchor.surahId &&
        index[hi + 1].ayahNumber == anchor.ayahNumber
    ) hi++
    return (lo..hi).joinToString(" ") { text(index[it]).trim() }.trim()
}

/**
 * Groups flat hits into surah sections. Collapsed sections keep the first
 * [previewLimit] hits; expanded sections (ids in [expandedSurahIds]) keep all.
 */
fun sectionWordSearchHits(
    hits: List<WordSearchHit>,
    expandedSurahIds: Set<Int>,
    previewLimit: Int = WORD_SEARCH_PREVIEW_LIMIT,
): List<SurahWordSearchSection> {
    if (hits.isEmpty()) return emptyList()
    val grouped = linkedMapOf<Int, MutableList<WordSearchHit>>()
    for (hit in hits) {
        grouped.getOrPut(hit.surahId) { mutableListOf() }.add(hit)
    }
    return grouped.map { (surahId, surahHits) ->
        val expanded = surahId in expandedSurahIds
        val visible = if (expanded || surahHits.size <= previewLimit) {
            surahHits
        } else {
            surahHits.take(previewLimit)
        }
        val first = surahHits.first()
        SurahWordSearchSection(
            surahId = surahId,
            surahNameTransliteration = first.surahNameTransliteration,
            surahNameArabic = first.surahNameArabic,
            hits = visible,
            totalCount = surahHits.size,
            expanded = expanded,
        )
    }
}

/**
 * Builds spans for an ayah, highlighting the whitespace-token at 1-based
 * [position]. Falls back to highlighting every exact surface-form match of
 * [fallbackWord] when the token split does not line up.
 */
fun ayahHighlightSpans(
    ayahText: String,
    position: Int,
    fallbackWord: String,
): List<AyahTextSpan> {
    if (ayahText.isEmpty()) return emptyList()
    val tokens = ayahText.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (position in 1..tokens.size) {
        val spans = ArrayList<AyahTextSpan>(tokens.size * 2)
        tokens.forEachIndexed { index, token ->
            if (index > 0) spans.add(AyahTextSpan(" ", highlighted = false))
            spans.add(AyahTextSpan(token, highlighted = index + 1 == position))
        }
        return spans
    }
    if (fallbackWord.isEmpty()) {
        return listOf(AyahTextSpan(ayahText, highlighted = false))
    }
    val spans = ArrayList<AyahTextSpan>()
    var start = 0
    var i = ayahText.indexOf(fallbackWord)
    if (i < 0) return listOf(AyahTextSpan(ayahText, highlighted = false))
    while (i >= 0) {
        if (i > start) spans.add(AyahTextSpan(ayahText.substring(start, i), highlighted = false))
        spans.add(AyahTextSpan(fallbackWord, highlighted = true))
        start = i + fallbackWord.length
        i = ayahText.indexOf(fallbackWord, start)
    }
    if (start < ayahText.length) {
        spans.add(AyahTextSpan(ayahText.substring(start), highlighted = false))
    }
    return spans
}

/** How many whole words of context to keep on each side of a search hit. */
const val SNIPPET_WORDS_BEFORE = 8
const val SNIPPET_WORDS_AFTER = 14

/**
 * Builds spans for an English search snippet: a short window of text centered
 * on the match (query or word gloss), with the match highlighted. Used by the
 * cover-sheet word results so the gold term is always on-screen.
 */
fun englishTranslationHighlightSpans(
    ayahTranslation: String,
    query: String,
    wordGloss: String,
    semanticLabel: String = "",
    semanticTerms: List<String> = emptyList(),
): List<AyahTextSpan> {
    if (ayahTranslation.isEmpty()) return emptyList()
    val needles = highlightNeedleSpecs(
        ayahTranslation,
        query.trim(),
        wordGloss.trim(),
        semanticLabel.trim(),
        semanticTerms,
    )
    val snippet = windowAroundMatch(
        text = ayahTranslation,
        needle = needles.firstOrNull()?.text,
        wordsBefore = SNIPPET_WORDS_BEFORE,
        wordsAfter = SNIPPET_WORDS_AFTER,
        wholeWord = needles.firstOrNull()?.wholeWord == true,
    )
    return highlightAllOccurrences(snippet, needles)
}

/** Every ranked result has visible gold: precise terms, or the whole ayah-level context. */
fun searchHitHighlightSpans(hit: WordSearchHit, query: String): List<AyahTextSpan> {
    val spans = englishTranslationHighlightSpans(
        hit.displayText, query, EnglishTypography.typesetName(hit.translation),
        hit.matchLabel.orEmpty(), hit.matchTerms,
    )
    if (spans.any(AyahTextSpan::highlighted)) return spans
    val context = spans.joinToString("") { it.text }.ifBlank { hit.matchReason }
    return listOf(AyahTextSpan(context, highlighted = true))
}

/**
 * Trims [text] to roughly [wordsBefore]…[wordsAfter] words around the first
 * occurrence of [needle], adding an ellipsis when the ends were cut.
 * When [needle] is null or missing, returns [text] unchanged.
 */
fun windowAroundMatch(
    text: String,
    needle: String?,
    wordsBefore: Int = SNIPPET_WORDS_BEFORE,
    wordsAfter: Int = SNIPPET_WORDS_AFTER,
    wholeWord: Boolean = false,
): String {
    if (needle.isNullOrEmpty() || text.isEmpty()) return text
    val matchStart = firstOccurrence(SearchedText(text), needle, wholeWord)
    if (matchStart < 0) return text
    val matchEnd = matchStart + needle.length
    val words = Regex("\\S+").findAll(text).toList()
    if (words.isEmpty()) return text
    val matchWord = words.indexOfFirst { mr ->
        matchStart < mr.range.last + 1 && matchEnd > mr.range.first
    }.let { if (it < 0) 0 else it }
    val from = (matchWord - wordsBefore).coerceAtLeast(0)
    val to = (matchWord + wordsAfter).coerceAtMost(words.lastIndex)
    val startChar = words[from].range.first
    val endChar = words[to].range.last + 1
    val core = text.substring(startChar, endChar).trim()
    val prefix = if (from > 0) "…" else ""
    val suffix = if (to < words.lastIndex) "…" else ""
    return prefix + core + suffix
}

/**
 * Finds every visible term that earned a result: the query, related Quran
 * vocabulary, query-related gloss words, and non-filler concept-label words.
 * Unrelated fallback words stay ink.
 */
fun highlightNeedles(
    haystack: String,
    query: String,
    wordGloss: String,
    semanticLabel: String = "",
    semanticTerms: List<String> = emptyList(),
): List<String> = highlightNeedleSpecs(
    haystack,
    query,
    wordGloss,
    semanticLabel,
    semanticTerms,
).map(HighlightNeedle::text)

private data class HighlightNeedle(
    val text: String,
    val wholeWord: Boolean,
    val wordPrefix: Boolean = false,
)

private fun highlightNeedleSpecs(
    haystack: String,
    query: String,
    wordGloss: String,
    semanticLabel: String,
    semanticTerms: List<String>,
): List<HighlightNeedle> {
    val searched = SearchedText(haystack)
    val needles = linkedMapOf<String, HighlightNeedle>()
    fun add(text: String, wholeWord: Boolean = true, wordPrefix: Boolean = false) {
        val term = text.trim()
        if (term.isNotEmpty() && firstOccurrence(searched, term, wholeWord, wordPrefix) >= 0) {
            needles.getOrPut(term.lowercase()) { HighlightNeedle(term, wholeWord, wordPrefix) }
        }
    }
    val parsed = parseSearchQuery(query)
    add(parsed.text, wholeWord = parsed.exactOnly, wordPrefix = !parsed.exactOnly)
    // Typed Arabic has no tashkeel, the page does: gold the surface word
    // whose stripped form carries the typed word instead of nothing.
    val arabicTerms = arabicQueryTerms(parsed.text)
    if (arabicTerms.isNotEmpty()) {
        Regex("\\S+").findAll(haystack).forEach { match ->
            val surface = normalizeArabicForSearch(match.value)
            if (arabicTerms.any { arabicWordRelevance(surface, it, parsed.exactOnly) > 0 }) {
                add(match.value, wholeWord = false)
            }
        }
    }
    if (!parsed.exactOnly) {
        EnglishContractions.ranges(haystack, parsed.text).forEach { add(haystack.substring(it)) }
    }
    val phraseWords = EnglishTypography.fold(parsed.text)
        .split(Regex("[\\s()\\[\\]]+")).filter(String::isNotEmpty)
    if (phraseWords.size > 1) {
        // Keep the source spelling and offsets; brackets do not interrupt a typed phrase.
        val phrase = phraseWords.joinToString("[\\s()\\[\\]]+", transform = Regex::escape)
        val ending = if (parsed.exactOnly) "(?![\\p{L}\\p{N}])" else "[\\p{L}\\p{N}]*"
        Regex("(?<![\\p{L}\\p{N}])[\\[(]*$phrase$ending[)\\]]*", RegexOption.IGNORE_CASE)
            .findAll(EnglishTypography.fold(haystack))
            .forEach { add(haystack.substring(it.range), wholeWord = true) }
    }
    val arabicQuery = normalizeArabicForSearch(query).isNotEmpty()
    fun visibleTerm(term: String): String? {
        if (firstOccurrence(searched, term, wholeWord = true) >= 0) return term
        val sourceWords = alignmentWordPattern.findAll(term).map { it.value }.toList()
        if (sourceWords.size != 1) return null
        return searched.wordOfForm(alignmentForm(sourceWords.single().lowercase()))
    }
    fun presentTokens(text: String) = text
        .split(Regex("[\\s,;:]+"))
        .map { it.trim().trim('(', ')', '[', ']', '"', '\'') }
        .filter { it.length >= 3 }
        .mapNotNull(::visibleTerm)

    val glossTokens = presentTokens(wordGloss).filterNot { it.lowercase() in highlightFillers }
    if (arabicQuery) {
        glossTokens.forEach(::add)
    } else {
        glossTokens
            .filter { searchTextRelevance(it, parsed) > 0 }
            .forEach(::add)
    }
    semanticTerms.forEach { term ->
        visibleTerm(term)?.let(::add)
        presentTokens(term)
            .filterNot { it.lowercase() in highlightFillers }
            .forEach(::add)
    }
    presentTokens(semanticLabel)
        .filterNot { it.lowercase() in highlightFillers }
        .forEach(::add)
    if (needles.isEmpty() && !parsed.exactOnly && searchTextRelevance(haystack, parsed, false) > 0) {
        // Reordered phrases rank as words; show those same words when no phrase is visible.
        EnglishContractions.words(parsed.text)
            .filter { it.length >= 2 && it.lowercase() !in highlightFillers }
            .forEach { term ->
                visibleTerm(term)?.let(::add) ?: add(term, wholeWord = false, wordPrefix = true)
            }
    }
    return needles.values.toList()
}

/** Text looked through for many terms, folded and split into words only once. */
private class SearchedText(private val typeset: String) {
    /** Folded and lowercased character for character: an index here is an index in the text given. */
    val caseless: String = caselessForSearch(typeset)

    /** The first word of each [alignmentForm], as typeset. */
    fun wordOfForm(form: String): String? = (
        wordByForm ?: HashMap<String, String>().also { words ->
            for (match in alignmentWordPattern.findAll(typeset)) {
                val at = alignmentForm(match.value.lowercase())
                if (at !in words) words[at] = match.value
            }
            wordByForm = words
        }
        )[form]

    private var wordByForm: HashMap<String, String>? = null
}

private fun caselessForSearch(typeset: String): String {
    val folded = EnglishTypography.fold(typeset)
    val lower = folded.lowercase()
    // A few letters outside English (İ) grow in lowercase, which would move every index after them.
    if (lower.length == folded.length) return lower
    return buildString(folded.length) { for (ch in folded) append(ch.lowercaseChar()) }
}

private fun firstOccurrence(
    searched: SearchedText,
    rawTerm: String,
    wholeWord: Boolean,
    wordPrefix: Boolean = false,
    startIndex: Int = 0,
): Int {
    val text = searched.caseless
    val term = caselessForSearch(rawTerm)
    var at = text.indexOf(term, startIndex)
    while (at >= 0) {
        val end = at + term.length
        val startsWord = at == 0 || !text[at - 1].isLetterOrDigit()
        val endsWord = end == text.length || !text[end].isLetterOrDigit()
        if (wholeWord && startsWord && endsWord || wordPrefix && startsWord ||
            !wholeWord && !wordPrefix
        ) return at
        at = text.indexOf(term, at + 1)
    }
    return -1
}

private val highlightFillers = setOf(
    "and", "are", "for", "from", "has", "have", "into", "that", "the", "their", "then",
    "they", "this", "those", "was", "were", "will", "with", "you", "your",
)

private val targetContextFillers = highlightFillers + setOf(
    "but", "can", "could", "had", "he", "her", "him", "his", "how", "if", "in", "is", "it",
    "its", "may", "might", "nor", "not", "or", "shall", "she", "should", "so", "than",
    "them", "there", "these", "to", "we", "what", "when", "where", "which", "who",
    "whom", "whose", "why", "would",
)

/**
 * Gloss words that never stand for an Arabic query's meaning: pronouns,
 * auxiliaries and the Quran-wide connectives of the word-by-word gloss.
 * Declared after [targetContextFillers], which it extends.
 */
private val arabicSeedFillers = targetContextFillers + setOf(
    "all", "also", "any", "been", "being", "did", "does", "each", "even", "every",
    "indeed", "most", "one", "ones", "only", "our", "over", "own", "said", "say",
    "says", "some", "surely", "upon", "verily", "very", "yourselves", "themselves",
)

private val seedWordSeparator = Regex("[^\\p{L}\\p{N}]+")

/** One Arabic word's matches: gloss → matched words carrying it, and their ayahs' translations. */
private class ArabicSeedGroup(
    val glosses: MutableMap<String, Int>,
    val translations: MutableSet<String>,
)

private fun MutableMap<String, Int>.add(key: String, count: Int) {
    this[key] = (this[key] ?: 0) + count
}

/** Content words (and multi-word content phrases) of matched glosses, most-carried first. */
private fun arabicGlossSeeds(glosses: Map<String, Int>): List<String> {
    val weights = LinkedHashMap<String, Int>()
    for ((gloss, count) in glosses) {
        val words = gloss.lowercase().split(seedWordSeparator)
            .filter { it.length >= 3 && it !in arabicSeedFillers }
            .distinct()
        if (words.size > 1) weights.add(words.joinToString(" "), count)
        words.forEach { weights.add(it, count) }
    }
    // Stable: equally carried seeds keep Quran order.
    return weights.entries.sortedByDescending { it.value }.map { it.key }
}

/**
 * Words repeated across most matched verses' translations and rare in the
 * whole Quran ([quranTranslations]) — the query's meaning, not one verse's
 * other subjects. One verse is no evidence: a seed needs two verses and half.
 */
private fun arabicTranslationSeeds(
    translations: Set<String>,
    quranTranslations: List<String>,
): List<String> {
    val matched = translations.size
    if (matched < 2) return emptyList()
    val minCount = maxOf(2, (matched + 1) / 2)
    val counts = HashMap<String, Int>()
    for (translation in translations) {
        translation.lowercase().split(seedWordSeparator)
            .filter { it.length >= 3 && it !in arabicSeedFillers }
            .distinct()
            .forEach { counts.add(it, 1) }
    }
    return counts.filterValues { it >= minCount }.keys
        .map { word -> word to quranTranslations.count { word in it } }
        .filter { it.second in 1..200 }
        .sortedBy { it.second }
        .map { it.first }
}

/** Round-robin over each word's seeds so a phrase's every word contributes. */
private fun interleaveSeeds(lists: List<List<String>>): List<String> {
    val out = LinkedHashSet<String>()
    val longest = lists.maxOfOrNull { it.size } ?: 0
    for (i in 0 until longest) for (list in lists) list.getOrNull(i)?.let(out::add)
    return out.toList()
}

private val translationOnlyAuxiliaries = setOf(
    "can", "could", "may", "might", "shall", "should", "will", "would",
)

private fun highlightAllOccurrences(text: String, needles: List<HighlightNeedle>): List<AyahTextSpan> {
    if (needles.isEmpty()) return listOf(AyahTextSpan(text, highlighted = false))
    val searched = SearchedText(text)
    val ranges = needles.flatMap { needle ->
        buildList {
            var at = firstOccurrence(searched, needle.text, needle.wholeWord, needle.wordPrefix)
            while (at >= 0) {
                var end = at + needle.text.length
                if (needle.wordPrefix) {
                    while (end < text.length && text[end].isLetterOrDigit()) end++
                }
                add(at until end)
                at = firstOccurrence(
                    searched,
                    needle.text,
                    needle.wholeWord,
                    needle.wordPrefix,
                    end,
                )
            }
        }
    }.sortedWith(compareBy<IntRange> { it.first }.thenByDescending { it.last })
    val visible = ArrayList<IntRange>(ranges.size)
    for (range in ranges) {
        if (visible.lastOrNull()?.last?.let { range.first <= it } != true) visible += range
    }
    if (visible.isEmpty()) return listOf(AyahTextSpan(text, highlighted = false))
    val spans = ArrayList<AyahTextSpan>()
    var start = 0
    for (range in visible) {
        if (range.first > start) {
            spans.add(AyahTextSpan(text.substring(start, range.first), highlighted = false))
        }
        val end = range.last + 1
        spans.add(AyahTextSpan(text.substring(range.first, end), highlighted = true))
        start = end
    }
    if (start < text.length) {
        spans.add(AyahTextSpan(text.substring(start), highlighted = false))
    }
    return spans
}

data class AyahTextSpan(val text: String, val highlighted: Boolean)

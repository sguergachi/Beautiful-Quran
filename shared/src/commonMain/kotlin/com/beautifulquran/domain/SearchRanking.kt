package com.beautifulquran.domain

import kotlin.concurrent.Volatile
import kotlin.math.sqrt

/** One QSAC concept and the ayahs assigned to it in the offline search asset. */
data class SearchConcept(
    val name: String,
    val primaryTerms: List<String>,
    val secondaryTerms: List<String>,
    val category: String,
    val domain: String,
    val ayahKeys: IntArray,
)

/** A grounded Quran-vocabulary term reached through the offline thesaurus. */
data class RelatedSearchTerm(val text: String, val distance: Int)

/** A user query after recognizing an enclosing pair of exact-search quotes. */
data class ParsedSearchQuery(val text: String, val exactOnly: Boolean)

/** Double quotes around the whole query disable spelling and semantic expansion. */
fun parseSearchQuery(query: String): ParsedSearchQuery {
    val trimmed = query.trim()
    val quoted = trimmed.length >= 2 && (
        trimmed.first() == '"' && trimmed.last() == '"' ||
            trimmed.first() == '“' && trimmed.last() == '”'
        )
    return ParsedSearchQuery(
        text = (if (quoted) trimmed.substring(1, trimmed.lastIndex) else trimmed).trim(),
        exactOnly = quoted,
    )
}

private val searchSeparator = Regex("[^\\p{L}\\p{N}]+")
private val queryFillers = setOf(
    "a", "an", "about", "and", "find", "for", "from", "in", "me", "of", "on",
    "quran", "regarding", "related", "show", "the", "to", "verse", "verses", "with",
)

private fun canonicalWords(text: String): List<String> = text
    .lowercase()
    .split(searchSeparator)
    .filter(String::isNotEmpty)

private fun canonicalWordForms(text: String): List<List<String>> =
    if (EnglishContractions.mayExpand(text)) EnglishContractions.forms(text).flatMap { forms ->
        if (forms.size > 1) listOf(forms) else canonicalWords(forms.single()).map(::listOf)
    } else canonicalWords(text).map(::listOf)

private fun stem(word: String): String = when {
    word.length > 6 && word.endsWith("ness") -> word.dropLast(4)
    word.length > 5 && word.endsWith("ies") -> word.dropLast(3) + "y"
    word.length > 4 && word.endsWith("s") -> word.dropLast(1)
    else -> word
}

/**
 * Relevance of [text] to [query]. Exact phrases lead, reordered content words
 * follow, then substrings and a one-edit spelling match.
 */
fun searchTextRelevance(
    text: String,
    query: ParsedSearchQuery,
    allowFuzzy: Boolean = true,
): Int = searchLowerTextRelevance(
    // Display text is typeset (curled quotes, en dashes); match it as typed.
    EnglishTypography.fold(text).lowercase(),
    EnglishTypography.fold(query.text).lowercase(),
    query.exactOnly,
    allowFuzzy,
)

/** What ranking needs to know about a lowercase query, worked out once for all the text it is held against. */
private class Needle(val text: String) {
    val exactPhrase = canonicalWords(text).joinToString(" ")
    val isSingleWord = text.all(Char::isLetterOrDigit) && !EnglishContractions.mayExpand(text)
    val isFiller = text in queryFillers

    /** Stems of each content word's forms, or none when a reordered match would say nothing new. */
    val contentStems: List<List<String>>

    init {
        val words = canonicalWordForms(text)
        val content = words.filterNot { forms -> forms.all(queryFillers::contains) }.ifEmpty { words }
        contentStems =
            if (content.size > 1 || content.size < words.size) content.map { it.map(::stem) } else emptyList()
    }
}

@Volatile
private var lastNeedle = Needle("")

private fun needleFor(text: String): Needle =
    lastNeedle.takeIf { it.text == text } ?: Needle(text).also { lastNeedle = it }

/** Avoids repeated case-folding for index fields and parsed queries already in lowercase. */
fun searchLowerTextRelevance(
    target: String,
    needle: String,
    exactOnly: Boolean,
    allowFuzzy: Boolean,
): Int {
    if (target.isEmpty() || needle.isEmpty()) return 0
    if (target == needle) return 3_200
    if (containsBounded(target, needle)) return 3_000
    if (exactOnly) {
        val canonicalNeedle = needleFor(needle).exactPhrase
        if (canonicalNeedle.isEmpty()) return 0
        val phrase = canonicalWords(target).joinToString(" ")
        return if (containsBounded(phrase, canonicalNeedle)) 3_000 else 0
    }
    val contractionScore = EnglishContractions.relevance(target, needle)
    if (contractionScore > 0) return contractionScore
    if (containsWordPrefix(target, needle)) return 2_200
    val read = needleFor(needle)
    if (allowFuzzy && read.isSingleWord) {
        return if (fuzzyWordContains(target, needle)) 1_600 else 0
    }
    if (read.isSingleWord && !read.isFiller) return 0

    val content = read.contentStems
    // A stem is the start of its word, so a word whose stems are nowhere in the text settles it cheaply.
    if (content.isEmpty() || !EnglishContractions.mayExpand(target) &&
        content.any { stems -> stems.none { it.removeSuffix("y") in target } }
    ) return 0
    val words = canonicalWordForms(target).flatten()
    val stems = words.mapTo(HashSet(words.size), ::stem)
    return if (content.all { forms -> forms.any { it in stems } }) 2_600 else 0
}

private fun containsBounded(text: String, needle: String): Boolean {
    var at = text.indexOf(needle)
    while (at >= 0) {
        val end = at + needle.length
        if ((at == 0 || !text[at - 1].isLetterOrDigit()) &&
            (end == text.length || !text[end].isLetterOrDigit())
        ) {
            return true
        }
        at = text.indexOf(needle, at + 1)
    }
    return false
}

/** Typed text may complete a word, but it may not begin inside another word. */
private fun containsWordPrefix(text: String, needle: String): Boolean {
    var at = text.indexOf(needle)
    while (at >= 0) {
        if (at == 0 || !text[at - 1].isLetterOrDigit()) return true
        at = text.indexOf(needle, at + 1)
    }
    return false
}

/** Score a concept name/vocabulary match below literal text but above broad hierarchy matches. */
fun conceptRelevance(
    concept: SearchConcept,
    query: ParsedSearchQuery,
    allowFuzzy: Boolean = true,
): Int {
    if (query.exactOnly || normalizeArabicForSearch(query.text).isNotEmpty()) return 0
    fun score(text: String) = searchTextRelevance(text, query, allowFuzzy)
    fun best(terms: Iterable<String>) = terms.maxOfOrNull(::score) ?: 0
    val relevance = maxOf(
        score(concept.name) - 1_400,
        best(concept.primaryTerms) - 1_400,
        best(concept.secondaryTerms) - 1_500,
        score(concept.category) - 1_900,
        score(concept.domain) - 2_100,
    ).coerceAtLeast(0)
    if (relevance == 0) return 0
    return relevance + if (concept.ayahKeys.isEmpty()) {
        0
    } else {
        (800 / sqrt(concept.ayahKeys.size.toDouble())).toInt().coerceAtMost(150)
    }
}

/** The one meaningful English word eligible for thesaurus expansion. */
fun thesaurusLookupKey(query: ParsedSearchQuery): String? {
    if (query.exactOnly || normalizeArabicForSearch(query.text).isNotEmpty()) return null
    val words = canonicalWords(query.text)
    return words.filterNot(queryFillers::contains).ifEmpty { words }.singleOrNull()
}

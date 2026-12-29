package com.beautifulquran.domain

/**
 * Strips tashkeel / tatweel and unifies alef / ya variants so typed Arabic
 * (usually undiacritized) can match Uthmani surface forms in the DB.
 *
 * Mirrors `normalize_for_alignment` in `tools/build_db.py` — keep them in
 * sync if either side changes.
 */
fun normalizeArabicForSearch(input: String): String {
    if (input.isEmpty()) return input
    val out = StringBuilder(input.length)
    for (typed in input) {
        val ch = when (typed) {
            '\u0671', '\u0622', '\u0623', '\u0625' -> '\u0627' // ٱ أ إ آ → ا
            '\u0649' -> '\u064A' // ى → ي
            '\u0640' -> continue // tatweel
            else -> typed
        }
        // Letters only: harakat, Quranic annotation signs and every other
        // combining mark lie outside this range.
        if (ch in '\u0621'..'\u064A') out.append(ch)
    }
    return out.toString()
}

private val arabicWordSeparator = Regex("[^\\p{L}\\p{M}\\p{N}]+")

/**
 * [normalizeArabicForSearch] per word, keeping one space between words so a
 * phrase still has word boundaries (the plain form joins an ayah into one
 * run of letters, where no typed phrase can be bounded).
 */
fun normalizeArabicPhraseForSearch(input: String): String = input
    .split(arabicWordSeparator)
    .map(::normalizeArabicForSearch)
    .filter(String::isNotEmpty)
    .joinToString(" ")

/**
 * Attached proclitics a typist omits: conjunction (و ف), preposition
 * (ب ك ل) and article (ال), stacked in that order; ل + ال is written لل.
 * Longest first so the deepest strip is tried before its prefixes.
 */
private val arabicProclitics: List<String> = buildList {
    for (conjunction in listOf("", "و", "ف")) {
        for (preposition in listOf("", "ب", "ك", "ل")) {
            for (article in listOf("", "ال")) {
                val clitic = conjunction + if (preposition == "ل" && article == "ال") {
                    "لل"
                } else {
                    preposition + article
                }
                if (clitic.isNotEmpty()) add(clitic)
            }
        }
    }
}.distinct().sortedByDescending(String::length)

/** Shorter typed words would match inside unrelated words once a clitic is stripped (له in الله). */
private const val ARABIC_CLITIC_MIN_QUERY = 3

/**
 * Relevance of one normalized Arabic [word] to one normalized typed [query]
 * word. The typed word must begin the word, or begin it once a known
 * proclitic is stripped — never sit inside it (رب is not in ضرب). Every
 * literal form outranks the semantic tiers (concepts top out near 2,500).
 * [exactOnly] (quoted) keeps the whole word, bare or behind a proclitic —
 * never a longer word that merely begins with it.
 */
fun arabicWordRelevance(word: String, query: String, exactOnly: Boolean): Int {
    if (word.isEmpty() || query.isEmpty()) return 0
    if (word == query) return 3_200
    var cliticPrefix = false
    if (query.length >= ARABIC_CLITIC_MIN_QUERY) {
        for (clitic in arabicProclitics) {
            if (word.length <= clitic.length || !word.startsWith(clitic)) continue
            if (word.length - clitic.length == query.length &&
                word.regionMatches(clitic.length, query, 0, query.length)
            ) {
                return 3_000
            }
            if (word.startsWith(query, clitic.length)) cliticPrefix = true
        }
    }
    if (exactOnly) return 0
    return when {
        word.startsWith(query) -> 2_800
        cliticPrefix -> 2_700
        else -> 0
    }
}

/**
 * Common Arabic particles, already normalized (ى→ي, أ/إ→ا): too frequent to
 * stand for a phrase's meaning.
 */
private val arabicStopwords = setOf(
    "في", "من", "علي", "الي", "عن", "ما", "لا", "ان", "او", "ام", "ثم", "قد", "لم",
    "لن", "يا", "هو", "هي", "هم", "انا", "نحن", "انت", "انتم", "الذي", "الذين",
    "التي", "هذا", "هذه", "ذلك", "تلك", "كان", "كانوا", "اذا", "اذ", "كل", "حتي",
    "بل", "مع", "عند", "لما", "قال", "قالوا", "ولا", "وما", "ومن", "فيها", "منهم",
)

/**
 * The normalized typed Arabic words worth matching on their own: a single
 * word always, but in a phrase only words of three letters or more that are
 * not particles (في would otherwise match everything).
 */
fun arabicQueryTerms(query: String): List<String> {
    val words = query.split(arabicWordSeparator)
        .map(::normalizeArabicForSearch)
        .filter(String::isNotEmpty)
    if (words.size <= 1) return words
    return words.filter { it.length >= ARABIC_CLITIC_MIN_QUERY && it !in arabicStopwords }.distinct()
}

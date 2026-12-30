package com.beautifulquran.domain

import com.beautifulquran.data.model.Surah

/** A `surah:ayah` reference parsed from a search query, e.g. `2:255`. Ayah is null for `2:`. */
data class AyahReference(val surah: Int, val ayah: Int?)

/** Matches `aa:bb` or `aa:` (surah number, optional ayah number), ignoring surrounding space. */
private val ayahReferenceRegex = Regex("""^\s*(\d+)\s*:\s*(\d+)?\s*$""")

fun parseAyahReference(query: String): AyahReference? {
    val match = ayahReferenceRegex.matchEntire(query) ?: return null
    // toIntOrNull, not toInt: the regex matches digit runs of any length, so a
    // long number (e.g. "99999999999:1") overflows Int and would otherwise
    // throw NumberFormatException from the search flow. An unparseable number
    // is simply not a reference.
    val surah = match.groupValues[1].toIntOrNull() ?: return null
    val ayahText = match.groupValues[2]
    val ayah = if (ayahText.isEmpty()) null else (ayahText.toIntOrNull() ?: return null)
    return AyahReference(surah = surah, ayah = ayah)
}

/** What a search query resolves to: the surahs to list, and — when the query
 * was a valid `surah:ayah` reference — the ayah to open the match at. */
data class SurahFilterResult(val surahs: List<Surah>, val ayahTarget: Int? = null)

/** The home search: blank shows everything; a `surah:ayah` reference resolves
 * to that one surah (empty when out of range); anything else matches names
 * (transliteration/translation case-insensitively, Arabic exactly) or the
 * bare surah number. Text matches are relevance-ranked; quotes disable fuzzy
 * matching just as they do for Quran-wide results. */
fun filterSurahs(surahs: List<Surah>, query: String): SurahFilterResult {
    val reference = parseAyahReference(query)
    return when {
        query.isBlank() -> SurahFilterResult(surahs)
        reference != null -> {
            val surah = surahs.firstOrNull { it.id == reference.surah }
            val ayahInRange = reference.ayah == null ||
                reference.ayah in 1..(surah?.ayahCount ?: 0)
            if (surah != null && ayahInRange) {
                SurahFilterResult(listOf(surah), reference.ayah)
            } else {
                SurahFilterResult(emptyList())
            }
        }
        else -> {
            // Match on the trimmed query so stray leading/trailing whitespace
            // (common from keyboard autocomplete) never hides an otherwise
            // matching surah name or number.
            val parsed = parseSearchQuery(query)
            val arabic = normalizeArabicForSearch(parsed.text)
            SurahFilterResult(
                surahs.mapNotNull { surah ->
                    val score = maxOf(
                        searchTextRelevance(surah.nameTransliteration, parsed),
                        searchTextRelevance(surah.nameTranslation, parsed),
                        if (arabic.isEmpty()) 0 else searchTextRelevance(
                            normalizeArabicForSearch(surah.nameArabic),
                            parsed.copy(text = arabic),
                        ),
                        if (surah.id.toString() == parsed.text) 3_200 else 0,
                    )
                    score.takeIf { it > 0 }?.let { surah to it }
                }.sortedWith(
                    compareByDescending<Pair<Surah, Int>> { it.second }.thenBy { it.first.id },
                ).map { it.first },
            )
        }
    }
}

/** Word search runs for typed queries that are not `surah:ayah` jumps. */
fun shouldRunWordSearch(query: String): Boolean {
    if (!isWordSearchQuery(query)) return false
    return parseAyahReference(query.trim()) == null
}

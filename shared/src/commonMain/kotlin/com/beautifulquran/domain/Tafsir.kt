package com.beautifulquran.domain

import com.beautifulquran.data.TafsirEdition

/** What the reader is told of a tafsir, and where Quran Foundation keeps it. */
data class TafsirSource(val resourceId: Int, val scholar: String, val work: String, val about: String)

val TafsirEdition.source: TafsirSource
    get() = when (this) {
        TafsirEdition.IBN_KATHIR -> TafsirSource(
            169, "Ibn Kathir", "Tafsir Ibn Kathir, abridged",
            "Ismail ibn Kathir of Damascus (d. 1373) explains the Quran by the Quran first, then by the " +
                "Prophet's words and those of the first generations. This is the abridged English edition, " +
                "from Quran Foundation.",
        )
        TafsirEdition.MUFTI_SHAFI -> TafsirSource(
            168, "Mufti Shafi", "Ma'arif al-Quran",
            "Mufti Muhammad Shafi of Karachi (d. 1976) explains the verses for general readers, with the " +
                "rulings drawn from them and the questions of his own time. This is the English edition of " +
                "his Ma'arif al-Quran, from Quran Foundation.",
        )
        TafsirEdition.WAHIDUDDIN_KHAN -> TafsirSource(
            817, "Wahiduddin Khan", "Tazkirul Quran",
            "Maulana Wahiduddin Khan of Delhi (d. 2021) draws out, in a few paragraphs, what each group of " +
                "verses asks of its reader. This is the English edition of his Tazkirul Quran, from Quran " +
                "Foundation.",
        )
    }

/** What one run of a tafsir's text is, which decides how it is set. */
enum class TafsirKind { HEADING, PARAGRAPH, ARABIC }

data class TafsirBlock(val kind: TafsirKind, val text: String)

/** One stretch of commentary and the verses it explains, often several at once. */
data class TafsirPassage(
    val edition: TafsirEdition,
    val surahId: Int,
    val fromAyah: Int,
    val toAyah: Int,
    private val html: String,
) {
    /** Read when the passage is opened: a chapter's together are over a megabyte. */
    val blocks: List<TafsirBlock> by lazy(LazyThreadSafetyMode.NONE) { tafsirBlocks(html).toList() }

    /** Opening words to set under the verse: enough to fill three lines, without the Arabic. */
    val excerpt: String by lazy(LazyThreadSafetyMode.NONE) { tafsirExcerpt(tafsirBlocks(html)) }
}

/**
 * The passage in one tafsir row, or null when the row has no text of its own: its verse
 * is covered by a neighbour's. [verseKey] is the verse the row is filed under, which a
 * tafsir may make the first or the last of the ones it explains, so the span is read
 * from the verse ids (1..6236 through the whole book).
 */
fun tafsirPassage(
    edition: TafsirEdition,
    verseKey: String,
    verseId: Int,
    startVerseId: Int,
    endVerseId: Int,
    html: String,
): TafsirPassage? {
    if (tafsirBlocks(html).none()) return null
    val (surah, ayah) = verseKey.split(":").map { it.toInt() }
    return TafsirPassage(edition, surah, ayah - (verseId - startVerseId), ayah + (endVerseId - verseId), html)
}

private val BLOCK_TAGS = setOf("p", "div", "br", "li", "ul", "ol", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6")
private val SPACE = Regex("[\\s\\u00A0]+")
private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-z]+);")
private val HEADING_TAG = Regex("<h[1-6]", RegexOption.IGNORE_CASE)
private const val HEADING_CHARS = 90

/** Punctuation Tazkirul Quran's source left in its typesetter's private codes. */
private val MISCODED = mapOf('\uE028' to '(', '\uE029' to ')', '\uE092' to '’', '\uE097' to '—')
private val NAMED = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")

/**
 * The rows' small HTML as plain runs: block tags part them, every other tag is dropped.
 * A work with no heading tags at all (Ma'arif al-Quran) has its headings told by their look.
 * Tags are found by hand: on Android each step of `Regex.findAll` copies the whole text.
 */
fun tafsirBlocks(html: String): Sequence<TafsirBlock> = sequence {
    val run = StringBuilder()
    val tagged = HEADING_TAG in html
    var heading = false
    var at = 0
    while (at < html.length) {
        val open = html.indexOf('<', at).let { if (it < 0) html.length else it }
        run.append(html, at, open)
        if (open == html.length) break
        val closing = html.getOrNull(open + 1) == '/'
        val nameAt = if (closing) open + 2 else open + 1
        val end = html.indexOf('>', nameAt)
        if (end < 0 || html.getOrNull(nameAt)?.isLetter() != true) {
            run.append('<')
            at = open + 1
            continue
        }
        at = end + 1
        var nameEnd = nameAt
        while (html[nameEnd].isLetterOrDigit()) nameEnd++
        val name = html.substring(nameAt, nameEnd).lowercase()
        if (name !in BLOCK_TAGS) continue
        blockOf(run, heading, tagged)?.let { yield(it) }
        run.clear()
        heading = name[0] == 'h' && !closing
    }
    blockOf(run, heading, tagged)?.let { yield(it) }
}

private fun blockOf(run: StringBuilder, heading: Boolean, tagged: Boolean): TafsirBlock? {
    if (run.isBlank()) return null
    val text = decodeEntities(run.toString()).replace(SPACE, " ").trim()
        .let { if (it.any(MISCODED::containsKey)) it.map { c -> MISCODED[c] ?: c }.joinToString("") else it }
    if (text.isEmpty()) return null
    val kind = when {
        text.count { it in '\u0600'..'\u06FF' } > text.count { it in 'a'..'z' || it in 'A'..'Z' } -> TafsirKind.ARABIC
        heading || !tagged && looksLikeHeading(text) -> TafsirKind.HEADING
        else -> TafsirKind.PARAGRAPH
    }
    return TafsirBlock(kind, text)
}

/** A short line that opens with a capital and never closes its sentence. */
private fun looksLikeHeading(text: String): Boolean =
    text.length <= HEADING_CHARS && text.first() in 'A'..'Z' && (text.last().isLetter() || text.last() == ')')

internal fun decodeEntities(text: String): String = if ('&' in text) text.replace(ENTITY, ::decodeEntity) else text

private fun decodeEntity(match: MatchResult): String {
    val name = match.groupValues[1]
    val code = when {
        name.startsWith("#x") -> name.drop(2).toIntOrNull(16)
        name.startsWith("#") -> name.drop(1).toIntOrNull()
        else -> return NAMED[name] ?: match.value
    }
    return code?.takeIf { it in 1..0xFFFF }?.toChar()?.toString() ?: match.value
}

private fun tafsirExcerpt(blocks: Sequence<TafsirBlock>): String = buildString {
    for (block in blocks) {
        // Ma'arif al-Quran opens some seven hundred passages with the bare word.
        if (block.kind == TafsirKind.ARABIC || block.text == "Commentary") continue
        if (isNotEmpty()) append(' ')
        append(block.text)
        if (block.kind == TafsirKind.HEADING && block.text.last().isLetterOrDigit()) append('.')
        if (length >= EXCERPT_CHARS) break
    }
}

/**
 * The passage explaining [ayah], from the chapter's by the last verse each explains. Null for
 * the few verses none covers.
 */
fun tafsirExplaining(passages: Map<Int, TafsirPassage>, ayah: Int): TafsirPassage? =
    passages[ayah] ?: passages.values.filter { ayah in it.fromAyah..it.toAyah }.minByOrNull { it.toAyah }

private const val EXCERPT_CHARS = 400

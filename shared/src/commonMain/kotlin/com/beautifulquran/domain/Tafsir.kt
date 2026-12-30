package com.beautifulquran.domain

/** What one run of a tafsir's text is, which decides how it is set. */
enum class TafsirKind { HEADING, PARAGRAPH, ARABIC }

data class TafsirBlock(val kind: TafsirKind, val text: String)

/** One stretch of commentary and the verses it explains, often several at once. */
data class TafsirPassage(val surahId: Int, val fromAyah: Int, val toAyah: Int, private val html: String) {
    /** Read when the passage is unfolded: a chapter's together are over a megabyte. */
    val blocks: List<TafsirBlock> by lazy(LazyThreadSafetyMode.NONE) { tafsirBlocks(html).toList() }

    /** Opening words for the folded passage: enough to fill its three lines, without the Arabic. */
    val excerpt: String by lazy(LazyThreadSafetyMode.NONE) { tafsirExcerpt(tafsirBlocks(html)) }
}

/**
 * The passage in one tafsir row, or null when the row has no text of its own: its verse
 * is covered by a neighbour's. [verseKey] is the verse the row is filed under, which a
 * tafsir may make the first or the last of the ones it explains, so the span is read
 * from the verse ids (1..6236 through the whole book).
 */
fun tafsirPassage(verseKey: String, verseId: Int, startVerseId: Int, endVerseId: Int, html: String): TafsirPassage? {
    if (tafsirBlocks(html).none()) return null
    val (surah, ayah) = verseKey.split(":").map { it.toInt() }
    return TafsirPassage(surah, ayah - (verseId - startVerseId), ayah + (endVerseId - verseId), html)
}

private val BLOCK_TAGS = setOf("p", "div", "br", "li", "ul", "ol", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6")
private val SPACE = Regex("[\\s\\u00A0]+")
private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-z]+);")
private val NAMED = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")

/**
 * The rows' small HTML as plain runs: block tags part them, every other tag is dropped.
 * Tags are found by hand: on Android each step of `Regex.findAll` copies the whole text.
 */
fun tafsirBlocks(html: String): Sequence<TafsirBlock> = sequence {
    val run = StringBuilder()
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
        blockOf(run, heading)?.let { yield(it) }
        run.clear()
        heading = name[0] == 'h' && !closing
    }
    blockOf(run, heading)?.let { yield(it) }
}

private fun blockOf(run: StringBuilder, heading: Boolean): TafsirBlock? {
    if (run.isBlank()) return null
    val text = run.toString().let { if ('&' in it) it.replace(ENTITY, ::decodeEntity) else it }.replace(SPACE, " ").trim()
    if (text.isEmpty()) return null
    val kind = when {
        text.count { it in '\u0600'..'\u06FF' } > text.count { it in 'a'..'z' || it in 'A'..'Z' } -> TafsirKind.ARABIC
        heading -> TafsirKind.HEADING
        else -> TafsirKind.PARAGRAPH
    }
    return TafsirBlock(kind, text)
}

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
        if (block.kind == TafsirKind.ARABIC) continue
        if (isNotEmpty()) append(' ')
        append(block.text)
        if (block.kind == TafsirKind.HEADING && block.text.last().isLetterOrDigit()) append('.')
        if (length >= EXCERPT_CHARS) break
    }
}

/**
 * How many of [blocks] are on the page after [unfolds] taps. The longest passages run to
 * eleven thousand words; set in one go they would hold up the page they are part of.
 */
fun tafsirBlocksShown(blocks: List<TafsirBlock>, unfolds: Int): Int {
    var chars = 0
    for ((index, block) in blocks.withIndex()) {
        if (chars >= unfolds * UNFOLD_CHARS) return index
        chars += block.text.length
    }
    return blocks.size
}

/** Where the open passage set under [ayah] stands, in the page's own pixels. */
data class OpenTafsir(val ayah: Int, val top: Float, val bottom: Float)

/**
 * The verse whose open passage the floating Fold closes: the one filling most of the page
 * between [pageTop] and [pageBottom]. Null when none is really being read, only a last line
 * or two still leaving; a passage too short to fill a quarter of the page counts once whole.
 */
fun tafsirToFold(open: List<OpenTafsir>, pageTop: Float, pageBottom: Float): Int? {
    fun shown(passage: OpenTafsir) = minOf(passage.bottom, pageBottom) - maxOf(passage.top, pageTop)
    return open.filter { shown(it) > 0 && shown(it) >= minOf((pageBottom - pageTop) / 4, it.bottom - it.top) }
        .maxByOrNull(::shown)?.ayah
}

private const val EXCERPT_CHARS = 400
private const val UNFOLD_CHARS = 5_000

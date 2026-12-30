@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

/** `{surahId, fromAyah, toAyah, excerpt(), blocks(): {kind, text}[]}`, or null for a row without text. */
@JsExport
fun tafsirPassageOf(verseKey: String, verseId: Int, startVerseId: Int, endVerseId: Int, html: String): dynamic {
    val passage = tafsirPassage(verseKey, verseId, startVerseId, endVerseId, html) ?: return null
    val blocks by lazy(LazyThreadSafetyMode.NONE) { passage.blocks.map(::blockObject).toTypedArray() }
    val o = newObject()
    o.surahId = passage.surahId
    o.fromAyah = passage.fromAyah
    o.toAyah = passage.toAyah
    o.excerpt = { passage.excerpt }
    o.blocks = { blocks }
    return o
}

private fun blockObject(block: TafsirBlock): dynamic {
    val o = newObject()
    o.kind = block.kind.name.lowercase()
    o.text = block.text
    return o
}

/** Index into [tops] / [bottoms] of the open passage the floating Fold closes, or -1. */
@JsExport
fun tafsirIndexToFold(tops: Array<Double>, bottoms: Array<Double>, pageTop: Double, pageBottom: Double): Int =
    tafsirToFold(
        tops.indices.map { OpenTafsir(it, tops[it].toFloat(), bottoms[it].toFloat()) },
        pageTop.toFloat(), pageBottom.toFloat(),
    ) ?: -1

@JsExport
fun tafsirBlocksOnPage(blocks: Array<dynamic>, unfolds: Int): Int =
    tafsirBlocksShown(blocks.map { TafsirBlock(TafsirKind.PARAGRAPH, it.text as String) }, unfolds)

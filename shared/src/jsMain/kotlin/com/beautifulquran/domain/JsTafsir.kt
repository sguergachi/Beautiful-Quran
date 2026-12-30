@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.TafsirEdition

/** `{scholar, surahId, fromAyah, toAyah, excerpt(), blocks(): {kind, text}[]}`, or null for a row without text. */
@JsExport
fun tafsirPassageOf(edition: String, verseKey: String, verseId: Int, startVerseId: Int, endVerseId: Int, html: String): dynamic {
    val passage = tafsirPassage(TafsirEdition.valueOf(edition.uppercase()), verseKey, verseId, startVerseId, endVerseId, html) ?: return null
    val blocks by lazy(LazyThreadSafetyMode.NONE) { passage.blocks.map(::blockObject).toTypedArray() }
    val o = newObject()
    o.scholar = passage.edition.source.scholar
    o.surahId = passage.surahId
    o.fromAyah = passage.fromAyah
    o.toAyah = passage.toAyah
    o.excerpt = { passage.excerpt }
    o.blocks = { blocks }
    return o
}

/** [partsNearest]: indexes of the parts, nearest first. */
@JsExport
fun textPartsNearest(firsts: Array<Int>, verse: Int): Array<Int> = partsNearest(firsts.toList(), verse).toTypedArray()

@JsExport
fun textProgressLine(share: Float, waiting: Boolean, verse: Int?): String = textProgress(share, waiting, verse)

@JsExport
fun textWithdrawnLine(): String = TEXT_WITHDRAWN

private fun blockObject(block: TafsirBlock): dynamic {
    val o = newObject()
    o.kind = block.kind.name.lowercase()
    o.text = block.text
    return o
}

/** `{edition, resourceId, scholar, work, about}[]`, in the order they are offered. */
@JsExport
fun tafsirSources(): Array<dynamic> = TafsirEdition.entries.map { edition ->
    val source = edition.source
    val o = newObject()
    o.edition = edition.name.lowercase()
    o.resourceId = source.resourceId
    o.scholar = source.scholar
    o.work = source.work
    o.about = source.about
    o
}.toTypedArray()

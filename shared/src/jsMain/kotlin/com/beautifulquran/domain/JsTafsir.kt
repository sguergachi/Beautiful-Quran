@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.TafsirEdition

/** `{scholar, surahId, fromAyah, toAyah, excerpt(), blocks(): {kind, text}[]}`, or null for a row without text. */
@JsExport
fun tafsirPassageOf(edition: String, verseKey: String, verseId: Int, startVerseId: Int, endVerseId: Int, html: String): dynamic {
    val passage = tafsirPassage(TafsirEdition.valueOf(edition.uppercase()), verseKey, verseId, startVerseId, endVerseId, html) ?: return null
    return passageObject(passage)
}

private fun passageObject(passage: TafsirPassage): dynamic {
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

/** [TafsirStream] as `{surahId, next(ayah), add(page, ayahs, htmls), passages()}`; null for a work that is only read whole. */
@JsExport
fun tafsirStreamOf(edition: String, surahId: Int, ayahCount: Int): dynamic {
    val work = TafsirEdition.valueOf(edition.uppercase())
    if (!work.streams) return null
    val stream = TafsirStream(work, surahId, ayahCount)
    var passages = emptyArray<dynamic>()
    val o = newObject()
    o.surahId = surahId
    o.next = { ayah: Int -> stream.next(ayah) }
    o.add = { page: Int, ayahs: Array<Int>, htmls: Array<String> ->
        stream.add(page, ayahs.zip(htmls))
        passages = stream.passages.values.map(::passageObject).toTypedArray()
    }
    o.passages = { passages }
    return o
}

@JsExport
fun tafsirPageVerses(): Int = TAFSIR_PAGE_VERSES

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

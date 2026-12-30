package com.beautifulquran.data

import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.source
import com.beautifulquran.domain.tafsirPassage
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One scholar's commentary, read as far as it has arrived. */
class TafsirRepository(
    private val edition: TafsirEdition,
    api: TextApi,
    store: TextStore,
    scope: CoroutineScope,
    ayahCounts: suspend () -> List<Int>,
    wanted: () -> Boolean,
) : QfTextRepository(edition.resource, api, store, scope, ayahCounts, wanted, readsPartly = true) {
    /** The chapter's passages by the last verse each explains, the one it is set under. */
    suspend fun passages(surahId: Int): Map<Int, TafsirPassage> =
        payloads(surahId).mapNotNull { parseTafsirRow(edition, it) }.associateBy { it.toAyah }
}

internal val TafsirEdition.resource get() = QfResource("tafsirs", source.resourceId.toLong())

/** A chapter's commentary as the reader has it: as much as has arrived until it is [downloaded]. */
data class ChapterTafsir(
    val edition: TafsirEdition = TafsirEdition.IBN_KATHIR,
    /** The chapter: a kept flow still holds the last one's for a moment after another is opened. */
    val surahId: Int = 0,
    /** By the last verse each explains, the one it is set under. */
    val passages: Map<Int, TafsirPassage> = emptyMap(),
    val downloaded: Boolean = false,
)

/** [surahId]'s commentary by every scholar at hand: [main]'s own is read first, [all] follow. */
internal fun tafsirsOf(surahId: Int, main: ChapterTafsir, all: Map<TafsirEdition, ChapterTafsir>): Map<TafsirEdition, ChapterTafsir> =
    listOf(mapOf(main.edition to main), all).map { by -> by.filterValues { it.surahId == surahId } }.reduce { a, b -> a + b }

internal fun parseTafsirRow(edition: TafsirEdition, payload: String): TafsirPassage? {
    val row = Json.parseToJsonElement(payload).jsonObject
    fun int(name: String) = row.getValue(name).jsonPrimitive.int
    return tafsirPassage(
        edition = edition,
        verseKey = row.getValue("verse_key").jsonPrimitive.content,
        verseId = int("verse_id"),
        startVerseId = int("start_verse_id"),
        endVerseId = int("end_verse_id"),
        html = row["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    )
}

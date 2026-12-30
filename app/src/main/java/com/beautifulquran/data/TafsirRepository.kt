package com.beautifulquran.data

import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.tafsirPassage
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One scholar's commentary. */
class TafsirRepository(
    private val edition: TafsirEdition,
    api: QfContentSyncApi,
    store: QfContentCacheDatabase,
    scope: CoroutineScope,
    ayahCounts: suspend () -> List<Int>,
    wanted: () -> Boolean,
) : QfTextRepository(edition.resource, api, store, scope, minRows = 1_500, ayahCounts, wanted) {
    /** The chapter's passages by the last verse each explains, the one it is set under. */
    suspend fun passages(surahId: Int): Map<Int, TafsirPassage> =
        payloads(surahId).mapNotNull { parseTafsirRow(edition, it) }.associateBy { it.toAyah }
}

/** A chapter's commentary as the reader has it: nothing in it until [downloaded]. */
data class ChapterTafsir(
    val edition: TafsirEdition = TafsirEdition.IBN_KATHIR,
    /** By the last verse each explains, the one it is set under. */
    val passages: Map<Int, TafsirPassage> = emptyMap(),
    val downloaded: Boolean = false,
)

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

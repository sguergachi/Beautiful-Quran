package com.beautifulquran.data

import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.EnglishTypography
import com.beautifulquran.domain.translationText
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One English translation of the verses, beside the bundled Saheeh International. */
class TranslationRepository(
    edition: TranslationEdition,
    api: QfContentSyncApi,
    store: QfContentCacheDatabase,
    scope: CoroutineScope,
    ayahCounts: suspend () -> List<Int>,
    wanted: () -> Boolean,
) : QfTextRepository(edition.resource, api, store, scope, minRows = 6_236, ayahCounts, wanted) {
    /**
     * The chapter's verses by number, typeset; empty until downloaded. Only Saheeh's text dropped its
     * closing quotes, so none is restored here: every mark is the translator's.
     */
    suspend fun verses(surahId: Int): Map<Int, String> = payloads(surahId).associate { payload ->
        val row = Json.parseToJsonElement(payload).jsonObject
        val text = translationText(row.getValue("text").jsonPrimitive.content)
        row.getValue("verse_number").jsonPrimitive.int to EnglishTypography.typeset(text, quoteContinues = true)
    }
}

/** A chapter in the translation the reader chose. */
data class ChapterRendering(val edition: TranslationEdition, val verses: Map<Int, String>)

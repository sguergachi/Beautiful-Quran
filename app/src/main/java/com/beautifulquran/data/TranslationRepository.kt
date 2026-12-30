package com.beautifulquran.data

import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.EnglishTypography
import com.beautifulquran.domain.source
import com.beautifulquran.domain.translationText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One English translation of the verses, beside the bundled Saheeh International. */
class TranslationRepository(
    edition: TranslationEdition,
    api: TextApi,
    store: TextStore,
    scope: CoroutineScope,
    ayahCounts: suspend () -> List<Int>,
    wanted: () -> Boolean,
) : QfTextRepository(edition.resource, api, store, scope, ayahCounts, wanted, readsPartly = false) {
    /**
     * The chapter's verses by number, typeset; empty until all of it is here, so two
     * translators are never mixed on a page. Only Saheeh's text dropped its
     * closing quotes, so none is restored here: every mark is the translator's.
     */
    suspend fun verses(surahId: Int): Map<Int, String> = if (!downloaded()) emptyMap() else payloads(surahId).associate { payload ->
        val row = Json.parseToJsonElement(payload).jsonObject
        val text = translationText(row.getValue("text").jsonPrimitive.content)
        row.getValue("verse_key").jsonPrimitive.content.substringAfter(':').toInt() to EnglishTypography.typeset(text, quoteContinues = true)
    }
}

internal val TranslationEdition.resource get() = QfResource("translations", source.resourceId.toLong())

/** Moves when the verses read differently: another translation [chosen], or that one arriving or deleted. */
@OptIn(ExperimentalCoroutinesApi::class)
fun Map<TranslationEdition, TranslationRepository>.changes(chosen: Flow<TranslationEdition>): Flow<Pair<TranslationEdition, Int>> =
    chosen.distinctUntilChanged().flatMapLatest { edition -> this[edition]?.revision?.map { edition to it } ?: flowOf(edition to 0) }

/** A chapter in the translation the reader chose. */
data class ChapterRendering(val edition: TranslationEdition, val verses: Map<Int, String>)

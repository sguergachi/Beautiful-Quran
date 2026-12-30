package com.beautifulquran.data

import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.TafsirStream
import com.beautifulquran.domain.streams
import com.beautifulquran.domain.tafsirPassage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One scholar's commentary. While the whole of it is on its way, the pages around the verse being
 * read are fetched by themselves and held in memory: only the synced copy may be kept.
 */
class TafsirRepository(
    private val edition: TafsirEdition,
    api: QfContentSyncApi,
    store: QfContentCacheDatabase,
    scope: CoroutineScope,
    private val ayahCounts: suspend () -> List<Int>,
    private val wanted: () -> Boolean,
    private val readPage: suspend (surahId: Int, page: Int) -> List<Pair<Int, String>> = { _, _ -> error("No pages") },
) : QfTextRepository(edition.resource, api, store, scope, minRows = 1_500, ayahCounts, wanted) {
    /** The verse being read, by surah. */
    @Volatile private var place: Pair<Int, Int>? = null
    @Volatile private var stream: TafsirStream? = null
    /** The streamed passages, replaced whole so any thread may read them. */
    @Volatile private var streamed: Pair<Int, Map<Int, TafsirPassage>>? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        if (edition.streams) scope.launch { for (ignored in wake) readAround() }
    }

    /** The chapter's passages by the last verse each explains, the one it is set under. */
    suspend fun passages(surahId: Int): Map<Int, TafsirPassage> =
        if (downloaded()) payloads(surahId).mapNotNull { parseTafsirRow(edition, it) }.associateBy { it.toAyah }
        else streamed?.takeIf { it.first == surahId }?.second.orEmpty()

    /** The reader has come to [ayah]. */
    fun near(surahId: Int, ayah: Int) {
        place = surahId to ayah
        wake.trySend(Unit)
    }

    override fun refreshIfNeeded() {
        super.refreshIfNeeded()
        wake.trySend(Unit)
    }

    override fun clear() {
        streamed = null
        super.clear()
    }

    /** Reads page by page until the place, which may move meanwhile, has what it needs. */
    private suspend fun readAround() {
        while (wanted() && !downloaded()) {
            val (surahId, ayah) = place ?: return
            if (stream?.surahId != surahId || streamed == null) {
                stream = TafsirStream(edition, surahId, ayahCounts()[surahId - 1])
            }
            val chapter = stream ?: return
            val page = chapter.next(ayah) ?: return
            val rows = try {
                readPage(surahId, page)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The whole work's own sync keeps trying; the next verse or connection tries here.
                android.util.Log.w("QfText", "tafsir page failed", error)
                return
            }
            if (!wanted() || downloaded()) return
            chapter.add(page, rows)
            streamed = surahId to chapter.passages
            changed()
        }
    }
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

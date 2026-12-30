package com.beautifulquran.data

import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.tafsirPassage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One scholar's commentary, kept on the device through QF Content Sync. It has its own
 * checkpoint and file, so neither it nor the reader's words can hold up or empty the other.
 * Unlike the words' verse supplements it may be read past seven days offline: the terms ask
 * only that a synced copy catch up when there is a connection.
 */
class TafsirRepository(
    private val edition: TafsirEdition,
    api: QfContentSyncApi,
    private val store: QfContentCacheDatabase,
    private val scope: CoroutineScope,
    /** Verses in each chapter, in order: the rows are numbered through the whole book. */
    private val ayahCounts: suspend () -> List<Int>,
    /** Whether the reader has it chosen and switched on: nothing is downloaded before that. */
    private val wanted: () -> Boolean,
) {
    private val resource = edition.resource
    private val filter = QfResourceFilter("${resource.group}:${resource.id}")
    private val _revision = MutableStateFlow(0)

    /** Moves whenever the stored commentary changes. */
    val revision: StateFlow<Int> = _revision

    private val syncer = QfContentSyncer(api, store, validate = {
        // Inside the store's transaction, so a purge during the download undoes the save.
        if (syncGeneration != generation) throw CancellationException("QF tafsir was purged during its sync")
        check(store.count(resource) >= MIN_ROWS) { "QF tafsir is incomplete" }
    })
    private var job: Job? = null
    @Volatile private var syncing = false
    @Volatile private var opened = false
    /** Moves when the copy is purged. */
    @Volatile private var generation = 0
    @Volatile private var syncGeneration = 0

    /**
     * Launch, connectivity and switch hook: syncs a copy that is missing or six days old.
     * One already here keeps up to date while switched off, as its licence asks.
     */
    @Synchronized
    fun refreshIfNeeded() {
        if (syncing) return
        job?.cancel()
        job = scope.launch {
            val age = store.state(filter)?.let { System.currentTimeMillis() - it.updatedAtMs }
            if (age == null && !wanted() && !opened) return@launch
            if (age != null && age in 0..QF_REVALIDATE_AFTER_MS) return@launch
            for (retryDelay in RETRY_DELAYS_MS) {
                if (sync()) return@launch
                delay(retryDelay)
            }
        }
    }

    /** Opened on the tafsir page, which asks for it as plainly as choosing it does. */
    fun open() {
        opened = true
        refreshIfNeeded()
    }

    /** False when it is worth trying again. */
    private suspend fun sync(): Boolean {
        syncing = true
        syncGeneration = generation
        try {
            if (syncer.sync(filter)) _revision.update { it + 1 }
        } catch (error: CancellationException) {
            throw error
        } catch (error: QfAccessRevokedException) {
            // Only this: the words' own sync finds out for itself if everything was withdrawn.
            clear()
        } catch (error: Exception) {
            android.util.Log.w("Tafsir", "sync failed", error)
            return false
        } finally {
            syncing = false
        }
        return true
    }

    fun clear() {
        generation++
        store.clear()
        _revision.update { it + 1 }
    }

    suspend fun downloaded(): Boolean = store.state(filter) != null

    /** The chapter's passages by the last verse each explains, the one it is set under. */
    suspend fun passages(surahId: Int): Map<Int, TafsirPassage> {
        // An app left open for days catches up here; the first download waits its turn at launch.
        if (downloaded()) refreshIfNeeded()
        val counts = ayahCounts()
        val before = counts.take(surahId - 1).sum()
        return store.payloads(resource, before + 1..before + counts[surahId - 1])
            .mapNotNull { parseTafsirRow(edition, it) }.associateBy { it.toAyah }
    }

    private companion object {
        val RETRY_DELAYS_MS = longArrayOf(5_000, 15_000, 60_000, 5 * 60_000)
        const val MIN_ROWS = 1_500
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

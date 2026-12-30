package com.beautifulquran.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a work the reader can download stands. */
enum class TextStatus {
    ABSENT,
    DOWNLOADING,

    /** Asked for, but the last try failed: it goes on by itself, at the latest when a connection returns. */
    WAITING,
    KEPT,
}

/**
 * One whole work, a tafsir or a translation, kept on the device through QF Content Sync. It has
 * its own checkpoint and file, so neither it nor the reader's words can hold up or empty the
 * other. Unlike the words' verse supplements it may be read past seven days offline: the terms
 * ask only that a synced copy catch up when there is a connection.
 */
open class QfTextRepository(
    private val resource: QfResource,
    api: QfContentSyncApi,
    private val store: QfContentCacheDatabase,
    private val scope: CoroutineScope,
    /** Fewer rows than this is not the whole work. */
    minRows: Int,
    /** Verses in each chapter, in order: the rows are numbered through the whole book. */
    private val ayahCounts: suspend () -> List<Int>,
    /** Whether the reader has asked for it: nothing is downloaded before that. */
    private val wanted: () -> Boolean,
) {
    private val filter = QfResourceFilter("${resource.group}:${resource.id}")
    private val _revision = MutableStateFlow(0)
    private val _status = MutableStateFlow<TextStatus?>(null)

    /** Moves whenever the stored text changes. */
    val revision: StateFlow<Int> = _revision

    /** Null until the device has been asked. */
    val status: StateFlow<TextStatus?> = _status

    private val syncer = QfContentSyncer(api, store, validate = {
        // Inside the store's transaction, so a purge during the download undoes the save.
        check(syncGeneration == generation) { "$filter was purged during its sync" }
        check(store.count(resource) >= minRows) { "$filter is incomplete" }
    })
    private var job: Job? = null
    @Volatile private var syncing = false
    /** Moves when the copy is purged. */
    @Volatile private var generation = 0
    @Volatile private var syncGeneration = 0

    /**
     * Launch, connectivity and settings hook: syncs a copy that is missing or six days old.
     * One already here keeps up to date while not in use, as its licence asks.
     */
    @Synchronized
    open fun refreshIfNeeded() {
        if (syncing) return
        job?.cancel()
        job = scope.launch {
            for (retryDelay in RETRY_DELAYS_MS) {
                val age = store.state(filter)?.let { System.currentTimeMillis() - it.updatedAtMs }
                if (age != null) _status.value = TextStatus.KEPT
                else if (!wanted()) {
                    _status.value = TextStatus.ABSENT
                    return@launch
                }
                if (age != null && age in 0..QF_REVALIDATE_AFTER_MS) return@launch
                if (age == null) _status.value = TextStatus.DOWNLOADING
                if (sync()) return@launch
                if (age == null) _status.value = if (wanted()) TextStatus.WAITING else TextStatus.ABSENT
                delay(retryDelay)
            }
        }
    }

    /** False when it is worth trying again. */
    private suspend fun sync(): Boolean {
        syncing = true
        syncGeneration = generation
        try {
            if (syncer.sync(filter)) _revision.update { it + 1 }
            _status.value = TextStatus.KEPT
        } catch (error: CancellationException) {
            throw error
        } catch (error: QfAccessRevokedException) {
            // Only this: the words' own sync finds out for itself if everything was withdrawn.
            clear()
        } catch (error: Exception) {
            android.util.Log.w("QfText", "sync failed", error)
            return false
        } finally {
            syncing = false
        }
        return true
    }

    /** The reader's own delete, and a withdrawal of access. */
    open fun clear() {
        generation++
        store.discard()
        _status.value = TextStatus.ABSENT
        _revision.update { it + 1 }
    }

    /** Tells the screens to read again. */
    protected fun changed() = _revision.update { it + 1 }

    suspend fun downloaded(): Boolean = store.state(filter) != null

    /** The rows filed under the chapter's verses. */
    protected suspend fun payloads(surahId: Int): List<String> {
        // An app left open for days catches up here; the first download waits its turn at launch.
        if (downloaded()) refreshIfNeeded()
        val counts = ayahCounts()
        val before = counts.take(surahId - 1).sum()
        return store.payloads(resource, before + 1..before + counts[surahId - 1])
    }

    private companion object {
        val RETRY_DELAYS_MS = longArrayOf(5_000, 15_000, 60_000, 5 * 60_000)
    }
}

package com.beautifulquran.data

import com.beautifulquran.domain.partsNearest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a work the reader can download stands. */
enum class TextStatus {
    ABSENT,
    DOWNLOADING,

    /** Asked for, but the last tries brought nothing: it goes on by itself, at once when a chapter is opened. */
    WAITING,
    KEPT,

    /** Quran Foundation took it back: it is asked for again only on new cause, such as the next launch. */
    WITHDRAWN,
}

/** A piece of a work, named by its content, and the first verse (1..6236) it holds. */
data class TextPart(val hash: String, val first: Int)

/** Our Worker's parts of its Content Sync copies (worker/src/texts.mjs). */
interface TextApi {
    suspend fun parts(resource: QfResource): List<TextPart>

    /** Its rows as (verse, record). */
    suspend fun part(resource: QfResource, hash: String): List<Pair<Int, String>>
}

/**
 * One whole work, a tafsir or a translation, downloaded in parts from the verse in hand outward and
 * kept on the device. Every part is saved as it lands and none is asked for twice: a download cut
 * short goes on from there, and a later copy brings only the parts that changed. It may be read
 * past seven days offline: the terms ask only that it catch up when there is a connection.
 */
open class QfTextRepository(
    private val resource: QfResource,
    private val api: TextApi,
    private val store: TextStore,
    private val scope: CoroutineScope,
    /** Verses in each chapter, in order: the rows are numbered through the whole book. */
    private val ayahCounts: suspend () -> List<Int>,
    /** Whether the reader has asked for it: nothing is downloaded before that. */
    private val wanted: () -> Boolean,
    /** Whether what has arrived can be read before the rest. */
    private val readsPartly: Boolean,
) {
    private val _revision = MutableStateFlow(0)
    private val _status = MutableStateFlow<TextStatus?>(null)
    private val _share = MutableStateFlow(0f)

    /** Moves whenever the stored text changes where the reader is. */
    val revision: StateFlow<Int> = _revision

    /** Null until the device has been asked. */
    val status: StateFlow<TextStatus?> = _status

    /** How much of a first download is here, 0 to 1. A whole copy stays 1 while it is brought up to date. */
    val share: StateFlow<Float> = _share

    private var job: Job? = null
    /** Guarded by this, together with the [_status] it goes with. */
    private var syncing = false
    /** Failed tries since anything last arrived, or there was new cause to try. */
    @Volatile private var failures = 0
    /** Moves when the copy is purged, so a download already running cannot bring it back. */
    private var generation = 0
    /** The verse being read, by surah. */
    @Volatile private var place = 1 to 1

    /** The reader has come to [ayah]: what is still to come starts from there. */
    fun near(surahId: Int, ayah: Int) {
        place = surahId to ayah
    }

    /**
     * Launch, connectivity, settings and reading hook: syncs a copy that is missing or six days old,
     * and keeps trying for as long as it is wanted. One already here keeps up to date while not in
     * use, as its licence asks.
     */
    @Synchronized
    fun refreshIfNeeded() {
        // Also for one under way: a phone changing networks says so just before it cuts the old one,
        // and what fails then should not sit out a long wait.
        failures = 0
        if (syncing) {
            // Asked for again while the download its delete stopped is still letting go.
            if (_status.value == TextStatus.ABSENT && wanted()) _status.value = TextStatus.DOWNLOADING
            return
        }
        job?.cancel()
        job = scope.launch {
            while (true) {
                val age = store.updatedAtMs()?.let { System.currentTimeMillis() - it }
                if (age != null) {
                    _share.value = 1f
                    _status.value = TextStatus.KEPT
                } else if (!wanted()) {
                    _status.value = TextStatus.ABSENT
                    return@launch
                }
                if (age != null && age in 0..QF_REVALIDATE_AFTER_MS) return@launch
                if (sync(first = age == null)) return@launch
                delay(RETRY_DELAYS_MS[(failures - 1).coerceIn(RETRY_DELAYS_MS.indices)])
            }
        }
    }

    /** False when it is worth trying again. */
    private suspend fun sync(first: Boolean): Boolean {
        val run = currentCoroutineContext()
        synchronized(this) {
            // Another may have taken over since its launch.
            run.ensureActive()
            syncing = true
            if (first && _status.value != TextStatus.WAITING) _status.value = TextStatus.DOWNLOADING
        }
        var after: TextStatus? = null
        try {
            download()
            failures = 0
            after = TextStatus.KEPT
        } catch (error: CancellationException) {
            throw error
        } catch (error: QfAccessRevokedException) {
            // Only this: the words' own sync finds out for itself if everything was withdrawn.
            clear(withdrawn = true)
        } catch (error: Exception) {
            android.util.Log.w("QfText", "sync failed", error)
            failures++
            if (first) after = when {
                !wanted() -> TextStatus.ABSENT
                // A single slip is made good before anyone need hear of it.
                failures == 1 && _status.value != TextStatus.WAITING -> TextStatus.DOWNLOADING
                else -> TextStatus.WAITING
            }
            return false
        } finally {
            synchronized(this) {
                syncing = false
                after?.let { _status.value = it }
            }
        }
        return true
    }

    private suspend fun download() {
        val started = synchronized(store) { generation }
        fun whileCurrent(block: () -> Unit) = synchronized(store) {
            check(generation == started) { "$resource was purged during its download" }
            block()
        }
        repeat(3) {
            val parts = api.parts(resource)
            check(parts.firstOrNull()?.first == 1) { "$resource has no beginning" }
            val hashes = parts.mapTo(mutableSetOf()) { it.hash }
            if (!downloaded()) whileCurrent { store.keepOnly(hashes) }
            try {
                fetch(parts, ::whileCurrent)
            } catch (error: QfClientErrorException) {
                // The work moved on under us: read the list again. The parts here still count.
                return@repeat
            }
            whileCurrent { store.finish(hashes, System.currentTimeMillis()) }
            _revision.update { it + 1 }
            return
        }
        error("$resource kept changing")
    }

    /** Saves each part not yet here, always those nearest the reader, who may move meanwhile. */
    private suspend fun fetch(parts: List<TextPart>, whileCurrent: (() -> Unit) -> Unit) {
        // The first alone, so nothing slows what is being waited for.
        var together = 1
        while (true) {
            val (surahId, ayah) = place
            val before = ayahCounts().take(surahId - 1).sum()
            val here = store.parts()
            if (!downloaded()) _share.value = parts.count { it.hash in here } / parts.size.toFloat()
            val next = partsNearest(parts.map { it.first }, before + ayah).filter { parts[it].hash !in here }.take(together)
            if (next.isEmpty()) return
            // Stopped by the reader; the parts here wait for them to ask again.
            check(downloaded() || wanted()) { "$resource is no longer wanted" }
            val failed = coroutineScope {
                next.map { index ->
                    async {
                        // One that fails must not take the others' work with it.
                        runCatching {
                            val rows = api.part(resource, parts[index].hash)
                            whileCurrent { store.save(parts[index].hash, rows) }
                            failures = 0
                            if (!downloaded()) synchronized(this@QfTextRepository) {
                                if (_status.value == TextStatus.WAITING) _status.value = TextStatus.DOWNLOADING
                            }
                            if (!downloaded()) _share.update { minOf(1f, it + 1f / parts.size) }
                            val chapter = before + 1..before + ayahCounts()[surahId - 1]
                            val last = parts.getOrNull(index + 1)?.first ?: Int.MAX_VALUE
                            val inChapter = parts[index].first <= chapter.last && last > chapter.first
                            if (readsPartly && inChapter && !downloaded()) _revision.update { it + 1 }
                        }.exceptionOrNull()
                    }
                }.awaitAll()
            }
            failed.firstNotNullOfOrNull { it }?.let { throw it }
            together = 3
        }
    }

    /** The reader's own delete, or Quran Foundation's withdrawal. */
    fun clear(withdrawn: Boolean = false) {
        synchronized(store) {
            generation++
            store.clear()
        }
        _share.value = 0f
        _status.value = if (withdrawn) TextStatus.WITHDRAWN else TextStatus.ABSENT
        _revision.update { it + 1 }
    }

    /** Whether the whole of it is here. */
    suspend fun downloaded(): Boolean = store.updatedAtMs() != null

    /** The rows here that are filed under the chapter's verses. */
    protected suspend fun payloads(surahId: Int): List<String> {
        // An app left open for days catches up here, and opening a chapter is asking again for one held
        // up; the first download waits its turn at launch.
        if (downloaded() || status.value == TextStatus.WAITING) refreshIfNeeded()
        val counts = ayahCounts()
        val before = counts.take(surahId - 1).sum()
        return store.payloads(before + 1..before + counts[surahId - 1])
    }

    private companion object {
        val RETRY_DELAYS_MS = longArrayOf(2_000, 5_000, 15_000, 60_000, 5 * 60_000)
    }
}

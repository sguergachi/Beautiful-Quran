package com.beautifulquran.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeMushafCacheTest {
    private val filter = QF_READER_FILTER
    private val resource = QfResource("mushafs", 1)
    private val row = QfCacheRow(
        resource, "mushaf_word", "5:2:19",
        """{"record_type":"mushaf_word","record_key":"5:2:19","surah_id":5,"ayah_number":2,"position":19,"translation_en":"seeking","transliteration":"yabtaghūna","qcf_v2":"x","qcf_page":106,"qcf_line":12,"qcf_span_end":19,"ayah_page":106}""",
        "1",
    )

    @Test
    fun `rows saved while 2 72 had eleven words move onto its ten`() {
        fun word(ayah: Int, position: Int, spanEnd: Int = position, gloss: String = "g$position") =
            RuntimeMushafWord(2, ayah, position, gloss, "", if (gloss.isEmpty()) "" else "x", 11, 3, spanEnd, 11)
        val neighbour = word(71, 11)
        val saved = listOf(neighbour) + (1..11).map { position ->
            when (position) {
                4 -> word(72, 4, spanEnd = 5)
                5 -> word(72, 5, gloss = "")
                else -> word(72, position)
            }
        }

        val moved = onOneWord272(saved)

        assertEquals(neighbour, moved.first())
        assertEquals((1..10).toList(), moved.drop(1).map { it.position })
        assertEquals((1..10).toList(), moved.drop(1).map { it.qcfSpanEnd })
        assertEquals(listOf(1, 2, 3, 4, 6, 7, 8, 9, 10, 11).map { "g$it" }, moved.drop(1).map { it.translation })
        assertEquals(moved, onOneWord272(moved))
    }

    @Test
    fun `entrance waits only for a missing or expired initial cache`() {
        fun status(phase: RuntimeCachePhase, updated: Long? = null) =
            RuntimeCacheStatus(phase, updated, null, null, 0, null)

        assertFalse(runtimeMushafEntranceReady(status(RuntimeCachePhase.EMPTY), 100L))
        assertFalse(runtimeMushafEntranceReady(status(RuntimeCachePhase.REFRESHING), 100L))
        assertFalse(runtimeMushafEntranceReady(status(RuntimeCachePhase.REFRESHING, 0L), QF_MAX_CACHE_AGE_MS + 1))
        assertTrue(runtimeMushafEntranceReady(status(RuntimeCachePhase.REFRESHING, 90L), 100L))
        assertFalse(runtimeMushafEntranceReady(status(RuntimeCachePhase.ERROR), 100L))
        assertTrue(runtimeMushafEntranceReady(status(RuntimeCachePhase.ERROR, 90L), 100L))
    }

    @Test
    fun `missing cache withholds fields then atomically publishes snapshot`() = runTest {
        val store = Store()
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(api, store, backgroundScope, { 100L }, minimumWords = 1)

        assertNull(cache.word(5, 2, 19))
        runCurrent()
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        assertEquals(106, cache.word(5, 2, 19)?.qcfPage)
        assertEquals(2L, cache.status().apiCalls)
        assertEquals(1, store.rowReads)
    }

    @Test
    fun `expired cache is withheld while an offline refresh fails`() = runTest {
        val supplement = row.copy(resource = WORD_SUPPLEMENT_RESOURCE)
        val store = Store(QfSyncState(filter, "old", 0L), listOf(row, supplement))
        val cache = RuntimeMushafCache(
            failingApi(), store, backgroundScope,
            nowMs = { QF_MAX_CACHE_AGE_MS + 1 }, minimumWords = 1,
        )

        assertNull(cache.word(5, 2, 19))
        runCurrent()
        assertEquals(RuntimeCachePhase.ERROR, cache.status().phase)
        assertFalse(cache.diagnostics.value.requestsSettled)
        assertNull(cache.word(5, 2, 19))
        assertFalse(store.hasResource(WORD_SUPPLEMENT_RESOURCE))
    }

    @Test
    fun `six day cache remains readable while an offline refresh fails`() = runTest {
        val store = Store(QfSyncState(filter, "old", 0L), listOf(row))
        val failing = CountingApi { error("offline") }
        val cache = RuntimeMushafCache(
            failing, store, backgroundScope,
            nowMs = { QF_REVALIDATE_AFTER_MS + 1 }, minimumWords = 1,
        )

        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        runCurrent()
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        assertEquals(1, failing.syncs)
    }

    @Test
    fun `launch hook does not call API while cache is fresh`() = runTest {
        val store = Store(QfSyncState(filter, "cached", 90L), listOf(row))
        val api = CountingApi { error("should not fetch") }
        val cache = RuntimeMushafCache(api, store, backgroundScope, nowMs = { 100L }, minimumWords = 1)

        cache.refreshIfNeeded()
        runCurrent()

        assertEquals(0, api.syncs)
        assertEquals(RuntimeCachePhase.FRESH, cache.status().phase)
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        assertEquals(0, api.syncs)
    }

    @Test
    fun `manual refresh forces the atomic update while cache is fresh`() = runTest {
        val store = Store(QfSyncState(filter, "cached", 90L), listOf(row))
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(api, store, backgroundScope, nowMs = { 100L }, minimumWords = 1)

        assertTrue(cache.warm())
        cache.refresh()
        runCurrent()

        assertEquals(1, api.syncs)
        assertTrue(api.lastRequest is QfSyncRequest.Incremental)
        assertEquals(2L, cache.status().lastRefreshApiCalls)
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
    }

    @Test
    fun `launch warm parses and retains every fresh row without an API call`() = runTest {
        val store = Store(QfSyncState(filter, "cached", 90L, 190L), listOf(row))
        val api = CountingApi { error("should not fetch") }
        val cache = RuntimeMushafCache(api, store, backgroundScope, nowMs = { 100L }, minimumWords = 1)

        assertTrue(cache.warm())
        assertEquals(1, cache.cachedWordCount())
        assertEquals(1, store.rowReads)
        assertEquals(0, api.syncs)
        assertEquals(190L, cache.status().lastRefreshApiCalls)

        assertTrue(cache.warm())
        assertEquals(1, store.rowReads)
    }

    @Test
    fun `direct adapter reports physical HTTP calls instead of wrapper hops`() = runTest {
        val store = Store()
        val api = ReportingApi(httpCalls = 3)
        val cache = RuntimeMushafCache(api, store, backgroundScope, { 100L }, minimumWords = 1)

        assertNull(cache.word(5, 2, 19))
        runCurrent()

        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        assertEquals(3L, cache.status().apiCalls)
        assertEquals(3L, cache.status().lastRefreshApiCalls)
        assertEquals(QfSyncProgress(3, 3), cache.diagnostics.value.syncProgress)
        assertEquals(1, api.syncs)
    }

    @Test
    fun `physical request activity remains visible until its response completes`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val cache = RuntimeMushafCache(
            ReportingApi(1, started, release), Store(), backgroundScope,
            { 100L }, minimumWords = 1,
        )

        cache.refresh()
        started.await()
        assertEquals(1L, cache.diagnostics.value.apiCalls)
        assertFalse(cache.diagnostics.value.requestsSettled)
        assertEquals(QfSyncProgress(0, 1), cache.diagnostics.value.syncProgress)

        release.complete(Unit)
        runCurrent()
        assertTrue(cache.diagnostics.value.requestsSettled)
        assertEquals(QfSyncProgress(1, 1), cache.diagnostics.value.syncProgress)
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
    }

    @Test
    fun `concurrent refresh coalesces to one sync`() = runTest {
        val store = Store()
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(api, store, backgroundScope, { 100L }, minimumWords = 1)
        val committed = async { cache.refreshes.first() }
        runCurrent()

        cache.refresh()
        cache.refresh()
        runCurrent()
        committed.await()

        assertEquals(1, api.syncs)
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
    }

    @Test
    fun `failed refresh is not retried from a reader lookup`() = runTest {
        val store = Store()
        val api = CountingApi { error("offline") }
        val cache = RuntimeMushafCache(api, store, backgroundScope, { 100L }, minimumWords = 1)

        assertNull(cache.word(5, 2, 19))
        runCurrent()
        assertNull(cache.word(5, 2, 19))
        runCurrent()
        assertEquals(1, api.syncs)

        cache.refreshIfNeeded()
        runCurrent()
        assertEquals(2, api.syncs)
    }

    @Test
    fun `missing cache retries a transient first load failure automatically`() = runTest {
        val api = CountingApi { error("offline") }
        val cache = RuntimeMushafCache(
            api, Store(), backgroundScope,
            nowMs = { testScheduler.currentTime }, minimumWords = 1,
        )

        cache.refreshIfNeeded()
        runCurrent()
        assertEquals(1, api.syncs)

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, api.syncs)
        assertFalse(runtimeMushafEntranceReady(cache.status(), testScheduler.currentTime))
    }

    @Test
    fun `automatic retry is bounded and a connectivity hook starts a new episode`() = runTest {
        val api = CountingApi { error("offline") }
        val cache = RuntimeMushafCache(
            api, Store(), backgroundScope,
            nowMs = { testScheduler.currentTime }, minimumWords = 1,
        )

        cache.refreshIfNeeded()
        runCurrent()
        RETRY_WINDOW_MS.forEach { delay ->
            advanceTimeBy(delay)
            runCurrent()
        }
        advanceTimeBy(10 * 60_000L)
        runCurrent()
        assertEquals(5, api.syncs)

        cache.refreshIfNeeded()
        runCurrent()
        assertEquals(6, api.syncs)
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(7, api.syncs)
    }

    @Test
    fun `shared timing revocation prevents an in-flight word snapshot from restoring QF data`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val store = Store(QfSyncState(filter, "old", 90L), listOf(row))
        val cache = RuntimeMushafCache(ReportingApi(1, started, release), store, backgroundScope, { 100L }, minimumWords = 1)
        cache.refresh()
        runCurrent()
        assertTrue(started.isCompleted)
        cache.clearRevokedContent()
        release.complete(Unit)
        runCurrent()
        assertFalse(store.hasState())
        assertNull(cache.word(5, 2, 19))
        assertEquals(0, cache.cachedWordCount())
    }

    @Test
    fun `revoked QF access purges the readable cache immediately`() = runTest {
        val store = Store(QfSyncState(filter, "old", 90L), listOf(row))
        val cache = RuntimeMushafCache(
            CountingApi { throw QfAccessRevokedException() },
            store,
            backgroundScope,
            nowMs = { 100L },
            minimumWords = 1,
        )
        assertTrue(cache.warm())

        cache.refresh()
        runCurrent()

        assertNull(cache.word(5, 2, 19))
        assertFalse(store.hasState())
        assertFalse(store.hasResource(resource))
        assertEquals(RuntimeCachePhase.ERROR, cache.status().phase)
    }

    @Test
    fun `six day timer refreshes a still readable cache`() = runTest {
        val store = Store(QfSyncState(filter, "old", 0L), listOf(row))
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(
            api, store, backgroundScope,
            nowMs = { testScheduler.currentTime }, minimumWords = 1,
        )

        cache.refreshIfNeeded()
        runCurrent()
        assertEquals(0, api.syncs)
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)

        advanceTimeBy(QF_REVALIDATE_AFTER_MS)
        runCurrent()
        assertEquals(1, api.syncs)
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
    }

    @Test
    fun `unchanged token still advances every refresh and expiry deadline`() = runTest {
        val store = Store(QfSyncState(filter, "token", 0L), listOf(row))
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(
            api, store, backgroundScope,
            nowMs = { testScheduler.currentTime }, minimumWords = 1,
        )

        cache.refreshIfNeeded()
        repeat(3) { expectedRefreshes ->
            advanceTimeBy(QF_REVALIDATE_AFTER_MS)
            runCurrent()
            assertEquals(expectedRefreshes + 1, api.syncs)
            assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        }
    }

    @Test
    fun `seven day timer withholds the snapshot and notifies readers`() = runTest {
        val store = Store(QfSyncState(filter, "old", 0L), listOf(row))
        val api = CountingApi { error("offline") }
        val cache = RuntimeMushafCache(
            api, store, backgroundScope,
            nowMs = { testScheduler.currentTime }, minimumWords = 1,
        )

        cache.refreshIfNeeded()
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        val notified = async { cache.changes.first() }
        runCurrent()

        advanceTimeBy(QF_MAX_CACHE_AGE_MS + 1)
        advanceUntilIdle()

        assertNull(cache.word(5, 2, 19))
        notified.await()
        assertTrue(api.syncs >= 1)
    }

    @Test
    fun `corrupt fresh cached rows are withheld and repaired in background`() = runTest {
        val bad = QfCacheRow(
            resource, "mushaf_word", "5:2:19",
            """{"record_type":"mushaf_word","record_key":"5:2:19","surah_id":5,"ayah_number":2,"position":19,"translation_en":"seeking","transliteration":"x","qcf_v2":"x","qcf_page":0,"qcf_line":0,"qcf_span_end":19,"ayah_page":106}""",
            "1",
        )
        val store = Store(QfSyncState(filter, "old", 0L), listOf(bad))
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(
            api, store, backgroundScope,
            nowMs = { 100L }, minimumWords = 1,
        )

        assertNull(cache.word(5, 2, 19))
        runCurrent()
        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        assertEquals(1, api.syncs)
        assertEquals(2, store.rowReads)
    }

    @Test
    fun `corrupt retained rows purge once then bootstrap clean`() = runTest {
        val bad = row.copy(recordKey = "bogus")
        val store = Store(QfSyncState(filter, "old", 90L), listOf(bad))
        val api = SnapshotApi()
        val cache = RuntimeMushafCache(api, store, backgroundScope, { 100L }, minimumWords = 1)

        assertNull(cache.word(5, 2, 19))
        runCurrent()

        assertEquals("seeking", cache.word(5, 2, 19)?.translation)
        assertEquals(1, api.syncs)
        assertEquals(RuntimeCachePhase.FRESH, cache.status().phase)
    }

    private fun failingApi() = CountingApi { error("offline") }

    private val RETRY_WINDOW_MS = longArrayOf(5_000L, 15_000L, 60_000L, 5 * 60_000L)

    @Test
    fun `empty book entry kicks one fill per thirty seconds`() = runTest {
        var now = 0L
        val store = Store()
        val api = CountingApi { error("offline") }
        val cache = RuntimeMushafCache(api, store, backgroundScope, nowMs = { now }, minimumWords = 1)

        cache.refreshForEmptyBook()
        runCurrent()
        cache.refreshForEmptyBook()
        runCurrent()
        assertEquals(1, api.syncs)

        now += 31_000L
        cache.refreshForEmptyBook()
        runCurrent()
        assertEquals(2, api.syncs)
    }

    private inner class SnapshotApi : QfContentSyncApi {
        var syncs = 0
        var lastRequest: QfSyncRequest? = null
        override suspend fun sync(request: QfSyncRequest): QfSyncPage {
            syncs++
            lastRequest = request
            return QfSyncPage(
                listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/mushafs/1")),
                null,
                "token",
            )
        }
        override suspend fun snapshot(relativePath: String) = QfSnapshot(resource, listOf(row))
    }

    private inner class ReportingApi(
        private val httpCalls: Int,
        private val started: CompletableDeferred<Unit>? = null,
        private val release: CompletableDeferred<Unit>? = null,
    ) : QfContentSyncApi, QfNetworkCallReporter, QfSyncProgressReporter {
        var syncs = 0
        private var reporter: () -> Unit = {}
        private var progressReporter: (QfSyncProgress) -> Unit = {}
        override fun setNetworkCallReporter(reporter: () -> Unit) {
            this.reporter = reporter
        }
        override fun setSyncProgressReporter(reporter: (QfSyncProgress) -> Unit) {
            progressReporter = reporter
        }
        override suspend fun sync(request: QfSyncRequest): QfSyncPage {
            syncs++
            return QfSyncPage(
                listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/mushafs/1")),
                null,
                "token",
            )
        }
        override suspend fun snapshot(relativePath: String): QfSnapshot {
            progressReporter(QfSyncProgress(0, httpCalls))
            repeat(httpCalls) { index ->
                reporter()
                started?.complete(Unit)
                release?.await()
                progressReporter(QfSyncProgress(index + 1, httpCalls))
            }
            return QfSnapshot(resource, listOf(row))
        }
    }

    private class CountingApi(private val onSync: () -> QfSyncPage) : QfContentSyncApi {
        var syncs = 0
        override suspend fun sync(request: QfSyncRequest): QfSyncPage {
            syncs++
            return onSync()
        }
        override suspend fun snapshot(relativePath: String): QfSnapshot = error("offline")
    }

    private class Store(
        private var state: QfSyncState? = null,
        private var rows: List<QfCacheRow> = emptyList(),
    ) : QfContentSyncStore {
        var rowReads = 0
        fun hasState() = state != null
        fun hasResource(resource: QfResource) = rows.any { it.resource == resource }
        override fun state(filter: QfResourceFilter) = state?.takeIf { it.filter == filter }
        override fun rows(resource: QfResource, recordType: String, recordKeyPrefix: String?): List<QfCacheRow> {
            rowReads++
            return rows.filter { it.resource == resource && it.recordType == recordType }
        }
        override fun clear() { state = null; rows = emptyList() }
        override fun deleteResource(resource: QfResource) {
            rows = rows.filterNot { it.resource == resource }
        }
        override fun apply(
            filter: QfResourceFilter,
            changes: List<QfContentChange>,
            snapshots: List<QfSnapshot>,
            nextToken: String,
            nowMs: Long,
            lastRefreshApiCalls: Long?,
            reset: Boolean,
            validate: () -> Unit,
        ): Boolean {
            val previous = rows
            rows = snapshots.single().rows
            try {
                validate()
                state = QfSyncState(filter, nextToken, nowMs, lastRefreshApiCalls)
                return rows != previous
            } catch (error: Exception) {
                rows = previous
                throw error
            }
        }
    }
}

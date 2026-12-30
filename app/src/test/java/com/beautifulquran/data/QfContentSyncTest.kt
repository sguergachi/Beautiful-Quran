package com.beautifulquran.data

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QfContentSyncTest {
    private val filter = QfResourceFilter("recitations:7")
    private val resource = QfResource("recitations", 7)
    private val row = QfCacheRow(resource, "audio_file", "1:1", "{\"id\":1}", "2026-08-10")

    @Test
    fun `bootstrap follows pages, replaces snapshots, and checkpoints only at the end`() = runBlocking {
        val store = FakeStore()
        val api = FakeApi(
            pages = listOf(
                QfSyncPage(
                    changes = listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/recitations/7")),
                    nextPagePath = "/api/v4/resources/sync?cursor=second",
                    nextSyncToken = null,
                ),
                QfSyncPage(
                    changes = listOf(QfContentChange.Upsert(row)),
                    nextPagePath = null,
                    nextSyncToken = "next-token",
                ),
            ),
            snapshots = listOf(QfSnapshot(resource, listOf(row))),
        )

        QfContentSyncer(api, store) { 42L }.sync(filter)

        assertEquals(listOf(QfSyncRequest.Bootstrap(filter), QfSyncRequest.NextPage("/api/v4/resources/sync?cursor=second")), api.requests)
        assertEquals("next-token", store.savedState?.token)
        assertEquals(42L, store.savedState?.updatedAtMs)
        assertEquals(listOf(row), store.rows)
    }

    @Test
    fun `a catch-up of too many pages starts over with a fresh copy`() = runBlocking {
        val store = FakeStore(QfSyncState(filter, "old-token", 1L))
        val requests = mutableListOf<QfSyncRequest>()
        val api = object : QfContentSyncApi {
            override suspend fun sync(request: QfSyncRequest): QfSyncPage {
                requests += request
                return if (request is QfSyncRequest.Bootstrap) {
                    QfSyncPage(
                        listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/recitations/7")),
                        null, "new-token",
                    )
                } else {
                    QfSyncPage(listOf(QfContentChange.Upsert(row)), "/api/v4/resources/sync?cursor=more", null)
                }
            }

            override suspend fun snapshot(relativePath: String) = QfSnapshot(resource, listOf(row))
        }

        QfContentSyncer(api, store).sync(filter)

        assertEquals("new-token", store.savedState?.token)
        assertEquals(11, requests.size)
        assertEquals(QfSyncRequest.Bootstrap(filter), requests.last())
    }

    @Test
    fun `failed snapshot never advances checkpoint`() = runBlocking {
        val store = FakeStore(QfSyncState(filter, "old-token", 1L))
        val api = object : QfContentSyncApi {
            override suspend fun sync(request: QfSyncRequest) = QfSyncPage(
                listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/recitations/7")),
                null,
                "new-token",
            )

            override suspend fun snapshot(relativePath: String): QfSnapshot = error("network failed")
        }

        runCatching { QfContentSyncer(api, store).sync(filter) }
        assertEquals("old-token", store.savedState?.token)
        assertTrue(store.rows.isEmpty())
    }

    @Test
    fun `downloaded snapshot file is deleted when a later page fails`() = runBlocking {
        val file = File.createTempFile("qf-sync-test-", ".json")
        val api = object : QfContentSyncApi {
            var page = 0
            override suspend fun sync(request: QfSyncRequest): QfSyncPage {
                if (page++ > 0) error("later page failed")
                return QfSyncPage(
                    listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/recitations/7")),
                    "/api/v4/resources/sync?cursor=second",
                    null,
                )
            }

            override suspend fun snapshot(relativePath: String) = QfSnapshot(resource, file = file)
        }

        runCatching { QfContentSyncer(api, FakeStore()).sync(filter) }

        assertFalse(file.exists())
    }

    @Test
    fun `successful checkpoint records exact API usage for that refresh`() = runBlocking {
        var calls = 0L
        val store = FakeStore()
        val api = object : QfContentSyncApi {
            override suspend fun sync(request: QfSyncRequest): QfSyncPage {
                calls++
                return QfSyncPage(
                    listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/recitations/7")),
                    null,
                    "new-token",
                )
            }

            override suspend fun snapshot(relativePath: String): QfSnapshot {
                calls++
                return QfSnapshot(resource, listOf(row))
            }
        }

        QfContentSyncer(api, store).sync(filter) { calls }

        assertEquals(2L, store.savedState?.lastRefreshApiCalls)
    }

    @Test
    fun `freshness expires after exactly seven days`() {
        assertTrue(isQfContentFresh(0L, QF_MAX_CACHE_AGE_MS))
        assertFalse(isQfContentFresh(0L, QF_MAX_CACHE_AGE_MS + 1))
        assertFalse(isQfContentFresh(null, 0L))
    }

    @Test
    fun `http failures map to their sync meaning`() {
        assertFailsWithResync { throwSyncHttpError(410, "qf_content_unavailable") }
        assertFailsWithResync { throwSyncHttpError(410, "resync_required") }
        try {
            throwSyncHttpError(403, "qf_access_revoked")
            error("expected revocation")
        } catch (error: QfAccessRevokedException) {
        }
        try {
            throwSyncHttpError(400, "not_found")
            error("expected client error")
        } catch (error: QfClientErrorException) {
            assertEquals(400, error.status)
        }
        try {
            throwSyncHttpError(404, null)
            error("expected client error")
        } catch (error: QfClientErrorException) {
            assertEquals(404, error.status)
        }
        try {
            throwSyncHttpError(503, null)
            error("expected generic failure")
        } catch (error: IllegalStateException) {
        }
    }

    private fun assertFailsWithResync(block: () -> Nothing) {
        try {
            block()
            error("expected resync")
        } catch (error: QfResyncRequiredException) {
        }
    }

    @Test
    fun `invalid checkpoint bootstraps and atomically replaces prior rows`() = runBlocking {
        val store = FakeStore(QfSyncState(filter, "old-token", 1L))
        store.rows = listOf(row.copy(recordKey = "stale"))
        val requests = mutableListOf<QfSyncRequest>()
        val api = object : QfContentSyncApi {
            override suspend fun sync(request: QfSyncRequest): QfSyncPage {
                requests += request
                if (request is QfSyncRequest.Incremental) throw QfResyncRequiredException()
                return QfSyncPage(
                    listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/recitations/7")),
                    null,
                    "new-token",
                )
            }

            override suspend fun snapshot(relativePath: String) = QfSnapshot(resource, listOf(row))
        }

        QfContentSyncer(api, store) { 42L }.sync(filter)

        assertEquals(
            listOf(QfSyncRequest.Incremental(filter, "old-token"), QfSyncRequest.Bootstrap(filter)),
            requests,
        )
        assertEquals("new-token", store.savedState?.token)
        assertEquals(42L, store.savedState?.updatedAtMs)
        assertEquals(listOf(row), store.rows)
    }

    @Test
    fun `duplicate row delivery is idempotent and later deletion wins`() = runBlocking {
        val store = FakeStore()
        QfContentSyncer(
            FakeApi(
                pages = listOf(
                    QfSyncPage(
                        listOf(
                            QfContentChange.Upsert(row),
                            QfContentChange.Upsert(row),
                            QfContentChange.FreshnessMarker,
                        ),
                        null,
                        "one",
                    ),
                ),
                snapshots = emptyList(),
            ),
            store,
        ).sync(filter)
        assertEquals(listOf(row), store.rows)

        QfContentSyncer(
            FakeApi(
                pages = listOf(
                    QfSyncPage(
                        listOf(
                            QfContentChange.DeleteRow(resource, "audio_file", "1:1"),
                        ),
                        null,
                        "two",
                    ),
                ),
                snapshots = emptyList(),
            ),
            store,
        ).sync(filter)
        assertTrue(store.rows.isEmpty())
        assertEquals("two", store.savedState?.token)
    }

    @Test
    fun `sync reports whether reader content actually changed`() = runBlocking {
        val store = FakeStore(QfSyncState(filter, "old", 1L)).also { it.rows = listOf(row) }
        val unchanged = QfContentSyncer(
            FakeApi(
                listOf(QfSyncPage(listOf(QfContentChange.Upsert(row)), null, "same")),
                emptyList(),
            ),
            store,
        ).sync(filter)
        val changed = QfContentSyncer(
            FakeApi(
                listOf(QfSyncPage(listOf(QfContentChange.Upsert(row.copy(payload = "new"))), null, "changed")),
                emptyList(),
            ),
            store,
        ).sync(filter)

        assertFalse(unchanged)
        assertTrue(changed)
    }

    @Test
    fun `full snapshot computes only changed row mutations`() {
        val removed = row.copy(recordKey = "1:2", payload = "old")
        val changed = row.copy(payload = "new")
        val added = row.copy(recordKey = "1:3", payload = "added")

        val delta = qfSnapshotDelta(
            existing = listOf(row, removed),
            incoming = listOf(changed, added),
        )

        assertEquals(listOf(changed, added), delta.upserts)
        assertEquals(listOf(removed), delta.deletes)
        assertTrue(qfSnapshotDelta(listOf(row), listOf(row)).upserts.isEmpty())
        assertTrue(qfSnapshotDelta(listOf(row), listOf(row)).deletes.isEmpty())
    }

    private class FakeApi(
        private val pages: List<QfSyncPage>,
        private val snapshots: List<QfSnapshot>,
    ) : QfContentSyncApi {
        val requests = mutableListOf<QfSyncRequest>()
        private var page = 0
        private var snapshot = 0

        override suspend fun sync(request: QfSyncRequest): QfSyncPage {
            requests += request
            return pages[page++]
        }

        override suspend fun snapshot(relativePath: String): QfSnapshot = snapshots[snapshot++]
    }

    private class FakeStore(initial: QfSyncState? = null) : QfContentSyncStore {
        var savedState = initial
        var rows = emptyList<QfCacheRow>()

        override fun state(filter: QfResourceFilter) = savedState?.takeIf { it.filter == filter }

        override fun rows(
            resource: QfResource,
            recordType: String,
            recordKeyPrefix: String?,
        ) = rows.filter {
            it.resource == resource &&
                it.recordType == recordType &&
                (recordKeyPrefix == null || it.recordKey.startsWith(recordKeyPrefix))
        }

        override fun clear() {
            savedState = null
            rows = emptyList()
        }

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
            val result = if (reset) mutableListOf() else rows.toMutableList()
            val fetched = snapshots.iterator()
            changes.forEach { change ->
                when (change) {
                    is QfContentChange.Snapshot -> {
                        val snapshot = fetched.next()
                        result.removeAll { it.resource == snapshot.resource }
                        result += snapshot.rows
                    }
                    is QfContentChange.Upsert -> {
                        result.removeAll {
                            it.resource == change.row.resource && it.recordType == change.row.recordType && it.recordKey == change.row.recordKey
                        }
                        result += change.row
                    }
                    is QfContentChange.DeleteRow -> result.removeAll {
                        it.resource == change.resource && it.recordType == change.recordType && it.recordKey == change.recordKey
                    }
                    is QfContentChange.DeleteResource -> result.removeAll { it.resource == change.resource }
                    QfContentChange.FreshnessMarker -> Unit
                }
            }
            rows = result
            try {
                validate()
                savedState = QfSyncState(filter, nextToken, nowMs, lastRefreshApiCalls)
                return result != previous
            } catch (error: Exception) {
                rows = previous
                throw error
            }
        }
    }
}

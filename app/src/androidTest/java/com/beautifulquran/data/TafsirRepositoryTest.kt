package com.beautifulquran.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** From a sync exchange to the passages under a chapter's verses, on the real database. */
@RunWith(AndroidJUnit4::class)
class TafsirRepositoryTest {
    private val target: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(target.cacheDir, "tafsir-test")
    private val scope = CoroutineScope(Dispatchers.IO)
    private var failure: Exception? = null
    private var wanted = true
    private var downloads = 0
    private var duringDownload: () -> Unit = {}
    private val pagesRead = java.util.concurrent.CopyOnWriteArrayList<Pair<Int, Int>>()
    private var next: () -> QfSyncPage = { page(QfContentChange.Snapshot(RESOURCE, SNAPSHOT)) }

    private val repository by lazy {
        TafsirRepository(
            TafsirEdition.IBN_KATHIR,
            object : QfContentSyncApi {
                override suspend fun sync(request: QfSyncRequest) = failure?.let { throw it } ?: next()
                override suspend fun snapshot(relativePath: String): QfSnapshot {
                    downloads++
                    duringDownload()
                    return QfSnapshot(RESOURCE, file = snapshotFile())
                }
            },
            QfContentCacheDatabase(object : ContextWrapper(target) {
                override fun getNoBackupFilesDir(): File = dir
            }, "tafsir.db"),
            scope,
            // One long chapter, then a short one numbered on from it.
            ayahCounts = { listOf(1_997, 3) },
            wanted = { wanted },
            readPage = { surah, page ->
                pagesRead += surah to page
                ((page - 1) * 10 + 1..page * 10).map { it to if (it % 5 == 1) "<p>Page $it</p>" else "" }
            },
        )
    }

    private fun page(vararg changes: QfContentChange) = QfSyncPage(changes.toList(), null, "token")

    private fun row(id: Int, key: String, end: Int, text: String) =
        """{"id":$id,"verse_id":$id,"verse_key":"$key","start_verse_id":$id,"end_verse_id":$end,"text":"$text"}"""

    /** Shaped as the source sends it: the first verse of a group holds its text, the others none. */
    private fun snapshotFile() = File(dir, "snapshot.json").apply {
        val rows = (1..1_997).map { row(it, "1:$it", it, "<p>One $it</p>") } +
            listOf(row(1_998, "2:1", 2_000, "<p>Two</p>"), row(1_999, "2:2", 1_999, ""), row(2_000, "2:3", 2_000, ""))
        writeText("""{"schema_version":1,"resource_group":"tafsirs","resource_id":169,"records":[${rows.joinToString(",")}]}""")
    }

    private fun syncTo(revision: Int) = runBlocking {
        repository.refreshIfNeeded()
        withTimeout(20_000) { repository.revision.first { it == revision } }
    }

    @Before
    fun emptyDirectory() {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After
    fun cleanUp() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test
    fun aGroupsPassageIsSetUnderItsLastVerse() = runBlocking {
        syncTo(1)
        val second = repository.passages(2)
        assertEquals(setOf(3), second.keys)
        assertEquals(1, second.getValue(3).fromAyah)
        assertEquals("Two", second.getValue(3).blocks.single().text)
        assertEquals(1_997, repository.passages(1).size)
    }

    @Test
    fun aFailedSyncIsTriedAgainOnTheNextHook() = runBlocking {
        failure = IllegalStateException("offline")
        repository.refreshIfNeeded()
        Thread.sleep(500)
        assertTrue(repository.passages(2).isEmpty())
        failure = null
        syncTo(1)
        assertEquals(setOf(3), repository.passages(2).keys)
    }

    @Test
    fun withdrawnAccessClearsEverythingFromTheSource() = runBlocking {
        failure = QfAccessRevokedException()
        syncTo(1)
        assertTrue(repository.passages(1).isEmpty())
    }

    @Test
    fun nothingIsDownloadedUntilItIsSwitchedOn() = runBlocking {
        wanted = false
        repository.refreshIfNeeded()
        Thread.sleep(500)
        assertEquals(0, downloads)
        wanted = true
        syncTo(1)
        assertEquals(1, downloads)
    }

    @Test
    fun aPurgeDuringTheDownloadIsNotUndoneByIt() = runBlocking {
        duringDownload = { repository.clear() }
        repository.refreshIfNeeded()
        Thread.sleep(3_000)
        assertEquals(1, downloads)
        assertTrue(repository.passages(1).isEmpty())
        duringDownload = {}
        syncTo(2)
        assertEquals(1_997, repository.passages(1).size)
    }

    @Test
    fun theVersesInHandAreReadWhileTheWholeIsOnItsWay() = runBlocking {
        val arrive = java.util.concurrent.CountDownLatch(1)
        duringDownload = { arrive.await() }
        repository.near(1, 33)
        repository.refreshIfNeeded()
        withTimeout(10_000) { repository.revision.first { it == 3 } }
        assertEquals(listOf(1 to 4, 1 to 5, 1 to 3), pagesRead.toList())
        assertEquals("Page 31", repository.passages(1).getValue(35).blocks.single().text)
        assertTrue(repository.passages(2).isEmpty())
        assertEquals(TextStatus.DOWNLOADING, repository.status.value)

        arrive.countDown()
        withTimeout(20_000) { repository.status.first { it == TextStatus.KEPT } }
        assertEquals(1_997, repository.passages(1).size)
        repository.near(1, 900)
        Thread.sleep(300)
        assertEquals(3, pagesRead.size)
    }

    private companion object {
        val RESOURCE = TafsirEdition.IBN_KATHIR.resource
        const val SNAPSHOT = "/api/v4/resources/snapshots/tafsirs/169"
    }
}

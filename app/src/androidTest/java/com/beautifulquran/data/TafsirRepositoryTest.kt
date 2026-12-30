package com.beautifulquran.data

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

/** From the Worker's parts to the passages under a chapter's verses, on the real database. */
@RunWith(AndroidJUnit4::class)
class TafsirRepositoryTest {
    private val target: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(target.cacheDir, "tafsir-test")
    private val scopes = mutableListOf<CoroutineScope>()
    private var wanted = true
    private val asked = CopyOnWriteArrayList<String>()

    /** What the Worker does before it answers for "list" or a part. */
    @Volatile private var before: (String) -> Unit = {}

    /** Three verses in the first chapter's every part, then a chapter of three explained together. */
    @Volatile private var work = listOf("a" to 1, "b" to 4, "c" to 7, "d" to 10)
        .map { (hash, first) -> TextPart(hash, first) }

    private val store by lazy {
        TextStore(object : ContextWrapper(target) {
            override fun getNoBackupFilesDir(): File = dir
        }, "tafsir.db")
    }

    private val repository by lazy { repository() }

    /** Another over the same files is the app opened again. */
    private fun repository() = TafsirRepository(
        TafsirEdition.IBN_KATHIR,
        object : TextApi {
            override suspend fun parts(resource: QfResource): List<TextPart> {
                answer("list")
                return work
            }

            override suspend fun part(resource: QfResource, hash: String): List<Pair<Int, String>> {
                answer(hash)
                val first = (work.find { it.hash == hash } ?: throw QfClientErrorException(404)).first
                return if (first == 10) listOf(row(10, "2:1", 12, hash)) else (first..first + 2).map { row(it, "1:$it", it, hash) }
            }
        },
        store,
        CoroutineScope(Dispatchers.IO).also { scopes += it },
        ayahCounts = { listOf(9, 3) },
        wanted = { wanted },
    )

    private fun answer(name: String) {
        asked += name
        before(name)
    }

    private fun row(id: Int, key: String, end: Int, text: String) = id to
        """{"id":$id,"verse_id":$id,"verse_key":"$key","start_verse_id":$id,"end_verse_id":$end,"text":"<p>$text</p>"}"""

    private suspend fun TafsirRepository.await(status: TextStatus) {
        refreshIfNeeded()
        withTimeout(10_000) { this@await.status.first { it == status } }
    }

    private suspend fun text(surahId: Int, ayah: Int) = repository.passages(surahId)[ayah]?.blocks?.single()?.text

    /** As if the copy had been completed a week ago. */
    private suspend fun age() {
        // The download that has just said it is done is let finish.
        delay(200)
        store.finish(store.parts(), System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1_000L)
    }

    @Before
    fun emptyDirectory() {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        dir.deleteRecursively()
    }

    @Test
    fun aGroupsPassageIsSetUnderItsLastVerse() = runBlocking {
        repository.await(TextStatus.KEPT)
        val second = repository.passages(2)
        assertEquals(setOf(3), second.keys)
        assertEquals(1, second.getValue(3).fromAyah)
        assertEquals("d", second.getValue(3).blocks.single().text)
        assertEquals(9, repository.passages(1).size)
    }

    @Test
    fun startsAtTheVerseInHandAndIsReadAsItArrives() = runBlocking {
        val rest = CountDownLatch(1)
        before = { if (it != "list" && it != "c") rest.await() }
        repository.near(1, 8)
        repository.refreshIfNeeded()
        withTimeout(10_000) { while (asked.size < 5) delay(20) }
        assertEquals(listOf("list", "c"), asked.take(2))
        assertEquals(setOf("a", "b", "d"), asked.drop(2).toSet())
        assertEquals(1, repository.revision.value)
        assertEquals(setOf(7, 8, 9), repository.passages(1).keys)
        assertTrue(repository.passages(2).isEmpty())
        assertEquals(TextStatus.DOWNLOADING, repository.status.value)
        rest.countDown()
        repository.await(TextStatus.KEPT)
        assertEquals(9, repository.passages(1).size)
    }

    @Test
    fun goesOnAfterAnInterruptionWithoutAskingForAnythingTwice() = runBlocking {
        before = { check(it != "c") { "offline" } }
        repository.await(TextStatus.WAITING)
        assertEquals(setOf("list", "a", "b", "c", "d"), asked.toSet())
        assertEquals("d", text(2, 3))
        scopes.forEach { it.cancel() }

        asked.clear()
        before = {}
        val reopened = repository()
        reopened.await(TextStatus.KEPT)
        assertEquals(listOf("list", "c"), asked.toList())
        assertEquals(9, reopened.passages(1).size)
    }

    @Test
    fun aSingleSlipIsMadeGoodUnseen() = runBlocking {
        var slipped = false
        before = { if (it == "c" && !slipped) { slipped = true; error("reset") } }
        val seen = CopyOnWriteArrayList<TextStatus?>()
        val watching = CoroutineScope(Dispatchers.IO).also { scopes += it }.launch { repository.status.collect { seen += it } }
        repository.await(TextStatus.KEPT)
        watching.cancel()
        assertTrue(slipped)
        assertTrue(TextStatus.WAITING !in seen)
    }

    @Test
    fun openingAChapterTriesAgainAtOnce() = runBlocking {
        before = { error("offline") }
        repository.await(TextStatus.WAITING)
        before = {}
        repository.passages(1)
        // By itself it would have waited five seconds.
        withTimeout(2_000) { repository.status.first { it == TextStatus.KEPT } }
        assertEquals(9, repository.passages(1).size)
    }

    @Test
    fun aConnectionThatComesBackWhileATryIsFailingIsNotMissed() = runBlocking {
        before = { error("offline") }
        repository.await(TextStatus.WAITING)
        val cut = CountDownLatch(1)
        val busy = CountDownLatch(1)
        before = { busy.countDown(); cut.await(); error("network changed") }
        repository.refreshIfNeeded()
        busy.await()
        delay(100)
        repository.refreshIfNeeded()
        before = {}
        cut.countDown()
        // Two seconds, not the five and fifteen that would follow the failures before it.
        withTimeout(4_000) { repository.status.first { it == TextStatus.KEPT } }
        assertEquals(9, repository.passages(1).size)
    }

    @Test
    fun deletedAndAskedForAgainWhileItDownloads() = runBlocking {
        val held = CountDownLatch(1)
        before = { if (it == "c") held.await() }
        repository.refreshIfNeeded()
        withTimeout(10_000) { while ("c" !in asked) delay(20) }
        repository.clear()
        repository.refreshIfNeeded()
        assertEquals(TextStatus.DOWNLOADING, repository.status.value)
        held.countDown()
        repository.await(TextStatus.KEPT)
        assertEquals(9, repository.passages(1).size)
        assertEquals(setOf("a", "b", "c", "d"), store.parts())
    }

    @Test
    fun aLaterCopyBringsOnlyWhatChangedAndIsReadOnceAllOfItIsHere() = runBlocking {
        repository.await(TextStatus.KEPT)
        age()
        asked.clear()
        work = listOf(TextPart("a2", 1), work[1], work[2], TextPart("d2", 10))
        val failed = CountDownLatch(1)
        before = { if (it == "d2") { failed.countDown(); error("offline") } }
        val started = repository.revision.value
        repository.refreshIfNeeded()
        failed.await()
        withTimeout(10_000) { while ("a2" !in store.parts()) delay(20) }
        assertEquals("a", text(1, 1))
        before = {}
        withTimeout(15_000) { repository.revision.first { it > started } }
        // Only the part that failed is asked for again, and none that had not changed.
        assertEquals(listOf("a2"), asked.filter { it != "list" && it != "d2" })
        assertEquals("a2", text(1, 1))
        assertEquals("b", text(1, 4))
        assertEquals("d2", text(2, 3))
        assertEquals(setOf("a2", "b", "c", "d2"), store.parts())
    }

    @Test
    fun readsTheListAgainWhenTheWorkMovesOn() = runBlocking {
        before = { if (it == "a") work = work.dropLast(1) + TextPart("d2", 10) }
        repository.await(TextStatus.KEPT)
        assertEquals(2, asked.count { it == "list" })
        assertEquals(asked.size - 1, asked.toSet().size)
        assertEquals("d2", text(2, 3))
    }

    @Test
    fun withdrawnAccessClearsEverythingFromTheSource() = runBlocking {
        repository.await(TextStatus.KEPT)
        age()
        before = { throw QfAccessRevokedException() }
        repository.await(TextStatus.WITHDRAWN)
        assertTrue(repository.passages(1).isEmpty())
        assertTrue(store.parts().isEmpty())
        // Offered again, it can be asked for again.
        delay(200)
        before = {}
        repository.await(TextStatus.KEPT)
    }

    @Test
    fun nothingIsDownloadedUntilItIsSwitchedOn() = runBlocking {
        wanted = false
        repository.await(TextStatus.ABSENT)
        assertTrue(asked.isEmpty())
        wanted = true
        repository.await(TextStatus.KEPT)
    }

    @Test
    fun stopsWhenNoLongerWantedAndGoesOnFromThere() = runBlocking {
        before = { if (it == "a") wanted = false }
        repository.refreshIfNeeded()
        withTimeout(10_000) { repository.status.first { it == TextStatus.ABSENT } }
        assertEquals(listOf("list", "a"), asked.toList())
        assertEquals(setOf("a"), store.parts())
        before = {}
        wanted = true
        repository.await(TextStatus.KEPT)
        assertEquals(1, asked.count { it == "a" })
    }

    @Test
    fun aPurgeDuringTheDownloadIsNotUndoneByIt() = runBlocking {
        before = { if (it == "c") { wanted = false; repository.clear() } }
        repository.refreshIfNeeded()
        withTimeout(10_000) { while ("c" !in asked) delay(20) }
        delay(1_000)
        assertTrue(store.parts().isEmpty())
        assertTrue(repository.passages(1).isEmpty())
        assertEquals(TextStatus.ABSENT, repository.status.value)
    }

    @Test
    fun aCopyFromBeforePartsIsLetGoOf() = runBlocking {
        SQLiteDatabase.openOrCreateDatabase(File(dir, "tafsir.db"), null).use {
            it.execSQL("CREATE TABLE cached_rows (payload TEXT)")
            it.execSQL("CREATE TABLE sync_state (token TEXT)")
            it.version = 5
        }
        repository.await(TextStatus.KEPT)
        assertEquals(9, repository.passages(1).size)
    }
}

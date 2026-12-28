package com.beautifulquran.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** A save of the book never holds up a read of it: chapters open while it runs. */
@RunWith(AndroidJUnit4::class)
class QfContentCacheDatabaseTest {
    private val target: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(target.cacheDir, "qf-content-cache-test")
    private val threads = Executors.newFixedThreadPool(2)
    private val saveMayFinish = CountDownLatch(1)

    /** The real class on a scratch file: the app's own cache is not touched. */
    private val store by lazy {
        QfContentCacheDatabase(object : ContextWrapper(target) {
            override fun getNoBackupFilesDir(): File = dir
        })
    }

    @Before
    fun emptyDirectory() {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After
    fun cleanUp() {
        saveMayFinish.countDown()
        threads.shutdown()
        threads.awaitTermination(5, TimeUnit.SECONDS)
        dir.deleteRecursively()
    }

    private fun row(payload: String) =
        QfCacheRow(WORD_TRANSLATION_RESOURCE, "word_translation", "1", payload, "")

    private fun save(token: String, payload: String, validate: () -> Unit = {}) = store.apply(
        filter = QF_READER_FILTER,
        changes = listOf(QfContentChange.Upsert(row(payload))),
        snapshots = emptyList(),
        nextToken = token,
        nowMs = 1L,
        lastRefreshApiCalls = 1L,
        validate = validate,
    )

    private fun payloads() =
        store.rows(WORD_TRANSLATION_RESOURCE, "word_translation").map { it.payload }

    /** Starts a save and leaves it open, its rows written and not committed. */
    private fun holdSaveOpen(token: String, payload: String) = CountDownLatch(1).let { written ->
        threads.submit(
            Callable {
                save(token, payload) {
                    // Inside the save its own rows are there to be checked.
                    check(payloads() == listOf(payload))
                    written.countDown()
                    saveMayFinish.await(30, TimeUnit.SECONDS)
                }
            },
        ).also { check(written.await(10, TimeUnit.SECONDS)) { "The save did not start" } }
    }

    private fun <T> readNow(read: () -> T): T =
        threads.submit(Callable { read() }).get(3, TimeUnit.SECONDS)

    @Test
    fun aFirstSaveDoesNotHoldUpReading() {
        val saving = holdSaveOpen("first", "new")
        assertNull(readNow { store.state(QF_READER_FILTER) })
        assertEquals(emptyList<String>(), readNow { payloads() })
        saveMayFinish.countDown()
        saving.get(5, TimeUnit.SECONDS)
        assertEquals("first", readNow { store.state(QF_READER_FILTER) }?.token)
        assertEquals(listOf("new"), readNow { payloads() })
    }

    @Test
    fun aRefreshLeavesTheLastBookReadable() {
        save("first", "old")
        val saving = holdSaveOpen("second", "new")
        assertEquals("first", readNow { store.state(QF_READER_FILTER) }?.token)
        assertEquals(listOf("old"), readNow { payloads() })
        saveMayFinish.countDown()
        saving.get(5, TimeUnit.SECONDS)
        assertEquals("second", readNow { store.state(QF_READER_FILTER) }?.token)
        assertEquals(listOf("new"), readNow { payloads() })
    }
}

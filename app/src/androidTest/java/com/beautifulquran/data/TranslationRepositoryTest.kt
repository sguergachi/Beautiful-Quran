package com.beautifulquran.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beautifulquran.data.model.TranslationEdition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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

/** A translation downloaded, read, deleted and downloaded again, on the real database. */
@RunWith(AndroidJUnit4::class)
class TranslationRepositoryTest {
    private val target: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(target.cacheDir, "translation-test")
    private val scope = CoroutineScope(Dispatchers.IO)
    private var offline = false
    private var wanted = false
    private var seenPartly = 0

    private val repository: TranslationRepository by lazy {
        TranslationRepository(
            TranslationEdition.ABDEL_HALEEM,
            object : TextApi {
                override suspend fun parts(resource: QfResource): List<TextPart> {
                    check(!offline) { "offline" }
                    return listOf(TextPart("a", 1), TextPart("b", 6_236))
                }
                override suspend fun part(resource: QfResource, hash: String): List<Pair<Int, String>> {
                    // Two translators are never mixed on a page: nothing shows before all of it is here.
                    seenPartly += repository.verses(2).size
                    return if (hash == "a") (1..6_235).map(::row) else listOf(row(6_236))
                }
            },
            TextStore(object : ContextWrapper(target) {
                override fun getNoBackupFilesDir(): File = dir
            }, "translation.db"),
            scope,
            ayahCounts = { listOf(6_234, 2) },
            wanted = { wanted },
        )
    }

    private fun row(id: Int): Pair<Int, String> {
        val key = if (id > 6_234) "2:${id - 6_234}" else "1:$id"
        val text = if (id == 6_235) "Say, 'He is God<sup foot_note=\\\"1\\\">1</sup> the One," else "Verse $id"
        return id to """{"id":$id,"verse_id":$id,"verse_key":"$key","text":"$text"}"""
    }

    private suspend fun awaitStatus(status: TextStatus) = withTimeout(20_000) { repository.status.first { it == status } }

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
    fun isDownloadedDeletedAndDownloadedAgain() = runBlocking {
        repository.refreshIfNeeded()
        awaitStatus(TextStatus.ABSENT)
        repeat(2) {
            wanted = true
            repository.refreshIfNeeded()
            awaitStatus(TextStatus.KEPT)
            // No footnote number, and no closing quote the translator did not write.
            assertEquals(mapOf(1 to "Say, ‘He is God the One,", 2 to "Verse 6236"), repository.verses(2))
            assertEquals(6_234, repository.verses(1).size)
            assertEquals(0, seenPartly)
            wanted = false
            repository.clear()
            awaitStatus(TextStatus.ABSENT)
            assertTrue(repository.verses(2).isEmpty())
        }
    }

    @Test
    fun tellsWhoShowsItThatTheVersesReadDifferently() = runBlocking {
        val chosen = MutableStateFlow(TranslationEdition.SAHEEH)
        val seen = CopyOnWriteArrayList<TranslationEdition>()
        val watching = scope.launch {
            mapOf(TranslationEdition.ABDEL_HALEEM to repository).changes(chosen).collect { seen += it.first }
        }
        suspend fun awaitSeen(count: Int) = withTimeout(20_000) { while (seen.size < count) delay(20) }
        awaitSeen(1)
        chosen.value = TranslationEdition.ABDEL_HALEEM
        awaitSeen(2)
        wanted = true
        repository.refreshIfNeeded()
        awaitSeen(3)
        assertEquals(2, repository.verses(2).size)
        repository.clear()
        awaitSeen(4)
        watching.cancel()
    }

    @Test
    fun waitsForAConnectionThenGoesOn() = runBlocking {
        offline = true
        wanted = true
        repository.refreshIfNeeded()
        awaitStatus(TextStatus.WAITING)
        offline = false
        repository.refreshIfNeeded()
        awaitStatus(TextStatus.KEPT)
        assertEquals(2, repository.verses(2).size)
    }
}

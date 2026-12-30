package com.beautifulquran.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beautifulquran.data.model.TranslationEdition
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

/** A translation downloaded, read, deleted and downloaded again, on the real database. */
@RunWith(AndroidJUnit4::class)
class TranslationRepositoryTest {
    private val target: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(target.cacheDir, "translation-test")
    private val scope = CoroutineScope(Dispatchers.IO)
    private var offline = false
    private var wanted = false
    private val resource = TranslationEdition.ABDEL_HALEEM.resource

    private val repository by lazy {
        TranslationRepository(
            TranslationEdition.ABDEL_HALEEM,
            object : QfContentSyncApi {
                override suspend fun sync(request: QfSyncRequest): QfSyncPage {
                    check(!offline) { "offline" }
                    return QfSyncPage(listOf(QfContentChange.Snapshot(resource, "/api/v4/resources/snapshots/translations/85")), null, "token")
                }
                override suspend fun snapshot(relativePath: String) = QfSnapshot(resource, file = snapshotFile())
            },
            QfContentCacheDatabase(object : ContextWrapper(target) {
                override fun getNoBackupFilesDir(): File = dir
            }, "translation.db"),
            scope,
            ayahCounts = { listOf(6_234, 2) },
            wanted = { wanted },
        )
    }

    private fun snapshotFile() = File(dir, "snapshot.json").apply {
        val rows = (1..6_236).map { id ->
            val ayah = if (id > 6_234) id - 6_234 else id
            val text = if (id == 6_235) "Say, 'He is God<sup foot_note=\\\"1\\\">1</sup> the One," else "Verse $id"
            """{"id":$id,"verse_id":$id,"verse_key":"${if (id > 6_234) 2 else 1}:$ayah","verse_number":$ayah,"text":"$text","foot_notes":{}}"""
        }
        writeText("""{"schema_version":1,"resource_group":"translations","resource_id":85,"records":[${rows.joinToString(",")}]}""")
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
            wanted = false
            repository.clear()
            awaitStatus(TextStatus.ABSENT)
            assertTrue(repository.verses(2).isEmpty())
        }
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

package com.beautifulquran.data

import com.beautifulquran.data.model.Riwaya
import com.beautifulquran.domain.quranWordKey
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReadingEnglishCacheTest {
    @get:Rule val folder = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1_000
    private var now = 0L
    private var asked = 0
    private var answer: suspend (Int) -> JsonElement = ::part
    private val file get() = File(folder.root, "duri.json")

    private fun part(part: Int): JsonElement = Json.parseToJsonElement("""{"words":[[$part,1,2,"word $part"]]}""")

    // Unconfined runs each download to its end before words() returns.
    private fun open() = ReadingEnglishCache(folder.root, CoroutineScope(Dispatchers.Unconfined), { riwaya, part ->
        assertEquals(Riwaya.DURI, riwaya)
        asked++
        answer(part)
    }) { now }

    @Test
    fun `asks nothing for Hafs and once for a reading`() {
        val cache = open()
        assertTrue(cache.words(Riwaya.HAFS).isEmpty())
        assertEquals(0, asked)
        cache.words(Riwaya.DURI)
        assertEquals(4, asked)
        assertEquals("word 3", cache.words(Riwaya.DURI)[quranWordKey(3, 1, 2)])
        assertEquals(4, asked)
    }

    @Test
    fun `is kept for the next launch, renewed from the sixth day and dropped after the seventh`() {
        open().words(Riwaya.DURI)
        now = 6 * day
        assertEquals(4, open().words(Riwaya.DURI).size)
        assertEquals(4, asked)

        answer = { error("down") }
        now = 7 * day
        assertEquals(4, open().words(Riwaya.DURI).size)
        assertEquals(5, asked)
        assertTrue(file.exists())

        now = 7 * day + 1
        assertTrue(open().words(Riwaya.DURI).isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `waits a minute after a failure unless the network comes back`() {
        val cache = open()
        answer = { error("down") }
        cache.words(Riwaya.DURI)
        cache.words(Riwaya.DURI)
        assertEquals(1, asked)
        answer = ::part
        cache.retry()
        assertEquals(4, cache.words(Riwaya.DURI).size)
        now = 60_001
        cache.retry()
        assertEquals(5, asked)
    }

    @Test
    fun `is deleted when access is refused or withdrawn`() {
        val cache = open()
        cache.words(Riwaya.DURI)
        now = 6 * day + 1
        answer = { throw QfAccessRevokedException() }
        cache.words(Riwaya.DURI)
        assertFalse(file.exists())
        assertTrue(cache.words(Riwaya.DURI).isEmpty())

        // A download under way when access goes keeps nothing either.
        val held = CompletableDeferred<Unit>()
        answer = { held.await(); part(it) }
        cache.retry()
        cache.clear()
        held.complete(Unit)
        assertFalse(file.exists())
        assertTrue(cache.words(Riwaya.DURI).isEmpty())
    }

    @Test
    fun `a damaged file is thrown away and asked for again`() {
        file.writeText("""{"updatedAtMs":0,"words":[[1,1,1,""]]}""")
        val cache = open()
        cache.words(Riwaya.DURI)
        assertEquals(4, cache.words(Riwaya.DURI).size)
    }
}

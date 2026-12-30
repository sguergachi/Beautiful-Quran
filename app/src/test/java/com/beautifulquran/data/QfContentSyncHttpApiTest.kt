package com.beautifulquran.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QfContentSyncHttpApiTest {
    @Test
    fun `a tafsir client asks for its own resource and nothing else`() = runBlocking {
        val paths = mutableListOf<String>()
        val row = """{"id":9,"verse_id":6205,"verse_key":"108:1","start_verse_id":6205,"end_verse_id":6207,"text":"<p>Text</p>"}"""
        val api = QfContentSyncHttpApi(
            "https://content.example",
            resources = setOf(TafsirEdition.IBN_KATHIR.resource),
            supplementVerses = emptyList(),
            transport = { path ->
                paths += path
                if (path.contains("/snapshots/tafsirs/169")) snapshot("tafsirs", 169, row)
                else json(
                    """{"sync":{"mutations":[{"type":"RESOURCE_CREATE","resource_group":"tafsirs","resource_id":169,""" +
                        """"snapshot_url":"/api/v4/resources/snapshots/tafsirs/169"}],"has_more":false,""" +
                        """"next_page_url":null,"next_sync_token":"t"}}""",
                )
            },
        )

        val page = api.sync(QfSyncRequest.Bootstrap(QfResourceFilter("tafsirs:169")))
        val saved = api.snapshot((page.changes.single() as QfContentChange.Snapshot).relativePath).rows.single()

        assertEquals(2, paths.size)
        assertTrue(paths.first().endsWith("resources=tafsirs%3A169"))
        assertEquals(TAFSIR_RECORD, saved.recordType)
        val passage = parseTafsirRow(TafsirEdition.IBN_KATHIR, saved.payload)!!
        assertEquals(listOf(108, 1, 3), listOf(passage.surahId, passage.fromAyah, passage.toAyah))
    }

    @Test
    fun `decodes the production sync shape and all reader resources`() = runBlocking {
        val paths = mutableListOf<String>()
        val progress = mutableListOf<QfSyncProgress>()
        var calls = 0
        val api = QfContentSyncHttpApi("https://content.example", transport = { path ->
            paths += path
            when {
                path.contains("/resources/sync?") -> json(SYNC)
                path.contains("/snapshots/mushafs/1") -> snapshot("mushafs", 1, MUSHAF_ROW)
                path.contains("/snapshots/word_by_word_translations/59") ->
                    snapshot("word_by_word_translations", 59, WORD_ROW)
                path.contains("/snapshots/word_by_word_transliterations/60") ->
                    snapshot("word_by_word_transliterations", 60, WORD_ROW)
                path.contains("/verses/by_key/") -> {
                    val key = path.substringAfter("/by_key/").substringBefore('?')
                    val id = 10_000L + paths.size
                    json("""{"verse":{"verse_key":"$key","words":[{"id":$id,"char_type_name":"word","transliteration":{"text":"live-$key"}},{"id":999999,"char_type_name":"end"}]}}""")
                }
                else -> error("Unexpected path $path")
            }
        })
        api.setNetworkCallReporter { calls++ }
        api.setSyncProgressReporter(progress::add)

        val page = api.sync(QfSyncRequest.Bootstrap(QF_READER_FILTER))
        val snapshots = page.changes.filterIsInstance<QfContentChange.Snapshot>()
            .map { api.snapshot(it.relativePath) }

        assertEquals("checkpoint", page.nextSyncToken)
        assertEquals(3, snapshots.size)
        assertEquals(5, page.changes.filterIsInstance<QfContentChange.Upsert>().size)
        assertEquals("mushaf", snapshots.first().rows.single().recordType)
        assertEquals("word_translation", snapshots[1].rows.single().recordType)
        assertEquals("word_transliteration", snapshots[2].rows.single().recordType)
        assertEquals(9, calls)
        assertEquals(QfSyncProgress(9, 9), progress.last())
        assertTrue(paths.first().contains("bootstrap=true"))
    }

    @Test
    fun `rejects a mutation outside the fixed reader resource set`() = runBlocking {
        val api = QfContentSyncHttpApi("https://content.example", transport = {
            json("""{"sync":{"has_more":false,"next_page_url":null,"next_sync_token":"x","mutations":[{"type":"RESOURCE_UPDATE","resource_group":"tafsirs","resource_id":1}]}}""")
        })

        val failure = runCatching { api.sync(QfSyncRequest.Bootstrap(QF_READER_FILTER)) }
            .exceptionOrNull()

        assertTrue(failure?.message?.contains("Unexpected QF resource") == true)
    }

    @Test
    fun `rejected sync call resyncs instead of retrying its token`() = runBlocking {
        // The transport stands in for HTTP here: a 404 on the sync call
        // surfaces as QfClientErrorException, which sync() must translate so
        // the syncer falls back to a clean bootstrap.
        val api = QfContentSyncHttpApi("https://content.example", transport = {
            throw QfClientErrorException(404)
        })

        val failure = runCatching { api.sync(QfSyncRequest.Bootstrap(QF_READER_FILTER)) }
            .exceptionOrNull()

        assertTrue(failure is QfResyncRequiredException)
    }

    @Test
    fun `gzip bodies decode while plain bodies pass through`() {
        val payload = """{"sync":{},"records":[1,2,3]}""".repeat(200)
        val gzipped = java.io.ByteArrayOutputStream().also { raw ->
            java.util.zip.GZIPOutputStream(raw).bufferedWriter().use { it.write(payload) }
        }.toByteArray()

        val decoded = decodeContent(gzipped.inputStream(), "gzip").readBytes().toString(Charsets.UTF_8)
        assertEquals(payload, decoded)
        assertTrue(gzipped.size * 5 < payload.length)

        val plain = "plain body".byteInputStream()
        assertEquals("plain body", decodeContent(plain, null).readBytes().toString(Charsets.UTF_8))
        val identity = "plain body".byteInputStream()
        assertEquals("plain body", decodeContent(identity, "identity").readBytes().toString(Charsets.UTF_8))
    }

    private fun snapshot(group: String, id: Int, row: String) =
        json("""{"schema_version":1,"resource_group":"$group","resource_id":$id,"records":[$row]}""")

    private fun json(value: String) = Json.parseToJsonElement(value)

    private companion object {
        const val MUSHAF_ROW = """{"id":1,"record_type":"mushaf"}"""
        const val WORD_ROW = """{"id":2,"word_id":1,"text":"word"}"""
        const val SYNC = """{"sync":{"has_more":false,"next_page_url":null,"next_sync_token":"checkpoint","mutations":[{"type":"RESOURCE_CREATE","resource_group":"mushafs","resource_id":1,"snapshot_url":"/api/v4/resources/snapshots/mushafs/1"},{"type":"RESOURCE_CREATE","resource_group":"word_by_word_translations","resource_id":59,"snapshot_url":"/api/v4/resources/snapshots/word_by_word_translations/59"},{"type":"RESOURCE_CREATE","resource_group":"word_by_word_transliterations","resource_id":60,"snapshot_url":"/api/v4/resources/snapshots/word_by_word_transliterations/60"}]}}"""
    }
}

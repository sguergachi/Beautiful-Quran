package com.beautifulquran.data

import com.beautifulquran.domain.TAFSIR_PAGE_VERSES
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.source
import com.beautifulquran.data.model.Riwaya
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Authenticated QF Content Sync, reached only through our secret-holding Worker. */
class QfContentSyncHttpApi internal constructor(
    baseUrl: String,
    private val cacheDir: File? = null,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val resources: Set<QfResource> = READER_RESOURCES,
    private val supplementVerses: List<String> = SUPPLEMENT_VERSES,
    transport: ((String) -> JsonElement)? = null,
) : QfContentSyncApi, QfNetworkCallReporter, QfSyncProgressReporter {
    private val baseUrl = baseUrl.removeSuffix("/").also {
        require(URI(it).scheme == "https") { "QF Content API must use HTTPS" }
    }
    private val customTransport = transport
    private val transport = transport ?: { path -> httpGet(path) }
    @Volatile private var reportNetworkCall: () -> Unit = {}
    @Volatile private var reportProgress: (QfSyncProgress) -> Unit = {}
    private var completedCalls = 0
    private var expectedCalls = 1

    init {
        cacheDir?.listFiles { file -> file.name.startsWith(SNAPSHOT_FILE_PREFIX) }
            ?.forEach(File::delete)
    }

    override fun setNetworkCallReporter(reporter: () -> Unit) {
        reportNetworkCall = reporter
    }

    override fun setSyncProgressReporter(reporter: (QfSyncProgress) -> Unit) {
        reportProgress = reporter
    }

    override suspend fun sync(request: QfSyncRequest): QfSyncPage = withContext(Dispatchers.IO) {
        completedCalls = 0
        expectedCalls = 1
        reportProgress(QfSyncProgress(0, expectedCalls))
        // A rejected sync call means its checkpoint never will: resync clean
        // instead of retrying the same token. Supplement failures below stay
        // generic backoff territory.
        val page = try {
            parseSyncPage(get(syncPath(request)))
        } catch (error: QfClientErrorException) {
            throw QfResyncRequiredException()
        }
        val finalPage = page.nextPagePath == null
        expectedCalls = 1 + page.changes.count { it is QfContentChange.Snapshot } +
            if (finalPage) supplementVerses.size else 0
        completedCalls = 1
        reportProgress(QfSyncProgress(completedCalls, expectedCalls))
        if (!finalPage) return@withContext page

        val supplements = supplementVerses.flatMap { verseKey ->
            parseSupplement(verseKey, get(supplementPath(verseKey))).also {
                completedCalls++
                reportProgress(QfSyncProgress(completedCalls, expectedCalls))
            }
        }
        check(supplements.map { it.recordKey }.distinct().size == supplements.size) {
            "Duplicate QF word supplement"
        }
        page.copy(changes = page.changes + supplements.map(QfContentChange::Upsert))
    }

    /** One part of [riwaya]'s own English (worker/src/readings.mjs). Not part of the Mushaf sync or its count. */
    suspend fun readingEnglish(riwaya: Riwaya, part: Int): JsonElement = withContext(Dispatchers.IO) {
        transport("/api/readings/${riwaya.key}/$part")
    }

    /** The text at each verse of one [TafsirStream] page. For reading now: only a synced copy may be kept. */
    suspend fun tafsirPage(edition: TafsirEdition, surahId: Int, page: Int): List<Pair<Int, String>> =
        withContext(Dispatchers.IO) {
            val id = edition.source.resourceId
            transport("/api/v4/tafsirs/$id/by_chapter/$surahId?page=$page&per_page=$TAFSIR_PAGE_VERSES")
                .jsonObject.getValue("tafsirs").jsonArray.map { row ->
                    val fields = row.jsonObject
                    val (surah, ayah) = fields.requiredString("verse_key").split(":").map(String::toInt)
                    check(surah == surahId) { "Unexpected tafsir row" }
                    ayah to fields["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                }
        }

    override suspend fun snapshot(relativePath: String): QfSnapshot = withContext(Dispatchers.IO) {
        requireRelativeApiPath(relativePath)
        val snapshot = if (customTransport == null && cacheDir != null) {
            downloadSnapshot(relativePath)
        } else {
            parseSnapshot(get(relativePath))
        }
        snapshot.also {
            completedCalls++
            reportProgress(QfSyncProgress(completedCalls.coerceAtMost(expectedCalls), expectedCalls))
        }
    }

    private fun downloadSnapshot(path: String): QfSnapshot {
        val match = SNAPSHOT_PATH.matchEntire(path) ?: error("Unexpected QF snapshot path")
        val resource = QfResource(match.groupValues[1], match.groupValues[2].toLong())
        check(resource in resources) { "Unexpected QF snapshot resource" }
        reportNetworkCall()
        val file = File.createTempFile(SNAPSHOT_FILE_PREFIX, ".json", cacheDir)
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 180_000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("User-Agent", "Beautiful-Quran/0.7")
            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val code = runCatching {
                    json.parseToJsonElement(body).jsonObject["error"]?.jsonObject
                        ?.get("code")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                throwSyncHttpError(status, code)
            }
            connection.inputStream.use { input ->
                file.outputStream().buffered().use { output ->
                    decodeContent(input, connection.contentEncoding).use { decoded ->
                        val buffer = ByteArray(32 * 1024)
                        var total = 0
                        while (true) {
                            val count = decoded.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= MAX_RESPONSE_BYTES) { "QF Content API response is too large" }
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
            return QfSnapshot(resource, file = file)
        } catch (error: Exception) {
            file.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun get(path: String): JsonElement {
        requireRelativeApiPath(path)
        reportNetworkCall()
        return transport(path)
    }

    private fun httpGet(path: String): JsonElement {
        val connection = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15_000
            connection.readTimeout = 180_000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Accept-Encoding", "gzip")
            connection.setRequestProperty("User-Agent", "Beautiful-Quran/0.7")
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                decodeContent(input, connection.contentEncoding.takeIf { status in 200..299 }).use { decoded ->
                    while (true) {
                        val count = decoded.read(buffer)
                        if (count < 0) break
                        check(output.size() + count <= MAX_RESPONSE_BYTES) {
                            "QF Content API response is too large"
                        }
                        output.write(buffer, 0, count)
                    }
                }
                output.toString(StandardCharsets.UTF_8)
            }.orEmpty()
            val errorCode = runCatching {
                    json.parseToJsonElement(body).jsonObject["error"]?.jsonObject
                        ?.get("code")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
            if (status !in 200..299) {
                throwSyncHttpError(status, errorCode)
            }
            return json.parseToJsonElement(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun syncPath(request: QfSyncRequest): String = when (request) {
        is QfSyncRequest.Bootstrap ->
            "/api/v4/resources/sync?bootstrap=true&resources=${encode(request.filter.value)}"
        is QfSyncRequest.Incremental ->
            "/api/v4/resources/sync?sync_token=${encode(request.token)}&resources=${encode(request.filter.value)}"
        is QfSyncRequest.NextPage -> request.relativePath.also(::requireRelativeApiPath)
    }

    private fun parseSyncPage(root: JsonElement): QfSyncPage {
        val sync = root.jsonObject["sync"]?.jsonObject ?: error("QF sync response has no sync object")
        val changes = sync["mutations"]?.jsonArray?.map { parseMutation(it.jsonObject) }
            ?: error("QF sync response has no mutations")
        val hasMore = sync["has_more"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: error("QF sync response has no has_more")
        val nextPage = sync.nullableString("next_page_url")
        val nextToken = sync.nullableString("next_sync_token")
        check(hasMore == (nextPage != null)) { "QF sync pagination mismatch" }
        check(hasMore || !nextToken.isNullOrBlank()) { "Final QF sync page has no token" }
        return QfSyncPage(changes, nextPage, nextToken)
    }

    private fun parseMutation(value: JsonObject): QfContentChange {
        val resource = QfResource(value.requiredString("resource_group"), value.requiredLong("resource_id"))
        check(resource in resources) { "Unexpected QF resource mutation" }
        return when (value.requiredString("type")) {
            "RESOURCE_CREATE", "RESOURCE_INVALIDATE" -> QfContentChange.Snapshot(
                resource,
                value.requiredString("snapshot_url").also(::requireRelativeApiPath),
            )
            "RESOURCE_DELETE" -> QfContentChange.DeleteResource(resource)
            "RESOURCE_UPDATE" -> QfContentChange.FreshnessMarker
            "ROW_CREATE", "ROW_UPDATE" -> {
                val recordType = value.requiredString("record_type")
                val recordKey = value.requiredString("record_key")
                val payload = value["data"]?.jsonObject ?: error("QF row mutation has no data")
                QfContentChange.Upsert(
                    QfCacheRow(
                        resource,
                        recordType,
                        recordKey,
                        payload.toString(),
                        value.requiredString("changed_at"),
                    ),
                )
            }
            "ROW_DELETE" -> QfContentChange.DeleteRow(
                resource,
                value.requiredString("record_type"),
                value.requiredString("record_key"),
            )
            else -> error("Unsupported QF Content Sync mutation")
        }
    }

    private fun parseSnapshot(root: JsonElement): QfSnapshot {
        val value = root.jsonObject
        check(value["schema_version"]?.jsonPrimitive?.intOrNull == 1) { "Unsupported QF snapshot schema" }
        val resource = QfResource(value.requiredString("resource_group"), value.requiredLong("resource_id"))
        check(resource in resources) { "Unexpected QF snapshot resource" }
        val inferredType = resource.recordType
        val rows = value["records"]?.jsonArray?.map { element ->
            val row = element.jsonObject
            val type = inferredType ?: row.requiredString("record_type")
            val key = row.requiredLong("id").toString()
            QfCacheRow(resource, type, key, row.toString(), row.string("updated_at").orEmpty())
        } ?: error("QF snapshot has no records")
        return QfSnapshot(resource, rows)
    }

    private fun parseSupplement(verseKey: String, root: JsonElement): List<QfCacheRow> {
        val verse = root.jsonObject["verse"]?.jsonObject ?: error("QF verse supplement is missing")
        check(verse.requiredString("verse_key") == verseKey) { "QF verse supplement mismatch" }
        return verse["words"]?.jsonArray?.mapNotNull { element ->
            val word = element.jsonObject
            if (word.string("char_type_name") != "word") return@mapNotNull null
            val wordId = word.requiredLong("id")
            val transliteration = word["transliteration"]?.jsonObject?.string("text")?.trim().orEmpty()
            check(transliteration.isNotEmpty()) { "QF supplement omitted transliteration $wordId" }
            val payload = buildJsonObject {
                put("word_id", wordId)
                put("text", transliteration)
            }
            QfCacheRow(WORD_SUPPLEMENT_RESOURCE, "word_transliteration", wordId.toString(), payload.toString(), "")
        } ?: error("QF verse supplement has no words")
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 40 * 1024 * 1024
        const val SNAPSHOT_FILE_PREFIX = "qf-snapshot-"
        val SNAPSHOT_PATH = Regex("/api/v4/resources/snapshots/([^/]+)/(\\d+)")
        val SUPPLEMENT_VERSES = listOf("1:1", "2:181", "8:6", "9:1", "36:52")
        val READER_RESOURCES = setOf(
            QF_MUSHAF_RESOURCE,
            WORD_TRANSLATION_RESOURCE,
            WORD_TRANSLITERATION_RESOURCE,
        )
        fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
        fun supplementPath(verseKey: String) =
            "/api/v4/verses/by_key/$verseKey?words=true&language=en"
    }
}

/**
 * Decodes a response body per its Content-Encoding. The snapshots are tens
 * of megabytes of JSON and compress ~13x over the wire; servers that ignore
 * the offer come back unencoded and pass through untouched. The size cap
 * downstream always counts decoded bytes.
 */
internal fun decodeContent(input: java.io.InputStream, contentEncoding: String?): java.io.InputStream =
    if (contentEncoding?.contains("gzip", ignoreCase = true) == true) {
        java.util.zip.GZIPInputStream(input)
    } else {
        input
    }

internal val QF_MUSHAF_RESOURCE = QfResource("mushafs", 1)
internal val WORD_TRANSLATION_RESOURCE = QfResource("word_by_word_translations", 59)
internal val WORD_TRANSLITERATION_RESOURCE = QfResource("word_by_word_transliterations", 60)
internal val WORD_SUPPLEMENT_RESOURCE = QfResource("word_supplements", 1)
internal val TafsirEdition.resource get() = QfResource("tafsirs", source.resourceId.toLong())
internal const val TAFSIR_RECORD = "tafsir"
internal val TranslationEdition.resource get() = QfResource("translations", source.resourceId.toLong())
internal const val TRANSLATION_RECORD = "translation"

/** What a snapshot's records are, for the resources that hold one kind and do not say. */
internal val QfResource.recordType: String?
    get() = when {
        this == WORD_TRANSLATION_RESOURCE -> "word_translation"
        this == WORD_TRANSLITERATION_RESOURCE -> "word_transliteration"
        group == "tafsirs" -> TAFSIR_RECORD
        group == "translations" -> TRANSLATION_RECORD
        else -> null
    }

internal val QF_READER_FILTER = QfResourceFilter(
    "mushafs:1;word_by_word_translations:59;word_by_word_transliterations:60",
)

private fun JsonObject.requiredString(name: String) =
    string(name) ?: error("QF field $name is missing")

private fun JsonObject.requiredLong(name: String) =
    get(name)?.jsonPrimitive?.longOrNull ?: error("QF field $name is missing")

private fun JsonObject.string(name: String) =
    get(name)?.jsonPrimitive?.contentOrNull

private fun JsonObject.nullableString(name: String): String? =
    get(name)?.takeUnless { it.toString() == "null" }?.jsonPrimitive?.contentOrNull

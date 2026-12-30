package com.beautifulquran.data

import com.beautifulquran.data.model.Riwaya
import com.beautifulquran.domain.quranWordKey
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * The English of the words a reading recites otherwise than Hafs (1:4 "King", not
 * "Master"), a few hundred of them, asked for when that reading is first opened.
 *
 * Quran Foundation's, so held to the same rules as the Mushaf's words
 * (docs/QF_CONTENT_SYNC.md): never bundled, kept seven days, renewed from the sixth,
 * deleted when access is withdrawn. Without it the reader shows the usual English.
 */
class ReadingEnglishCache(
    private val directory: File,
    private val scope: CoroutineScope,
    private val fetch: suspend (Riwaya, part: Int) -> JsonElement,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private class Kept(val updatedAtMs: Long, val words: Map<Long, String>)

    private val kept = ConcurrentHashMap<Riwaya, Kept>()
    private val opened = ConcurrentHashMap.newKeySet<Riwaya>()
    private val fetching = HashSet<Riwaya>()
    private val askedAtMs = HashMap<Riwaya, Long>()
    private var generation = 0

    private val _changes = MutableSharedFlow<Riwaya>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val changes: SharedFlow<Riwaya> = _changes

    /** [riwaya]'s own English by [quranWordKey]; empty for Hafs and until it has arrived. Reads a file once. */
    fun words(riwaya: Riwaya): Map<Long, String> {
        if (riwaya == Riwaya.HAFS) return emptyMap()
        synchronized(opened) { if (opened.add(riwaya)) restore(riwaya) }
        val found = kept[riwaya]
        val age = found?.let { nowMs() - it.updatedAtMs }
        if (age == null || age !in 0..QF_REVALIDATE_AFTER_MS) refresh(riwaya, waitMs = RETRY_AFTER_MS)
        if (found == null || isQfContentFresh(found.updatedAtMs, nowMs())) return found?.words.orEmpty()
        discard(riwaya)
        return emptyMap()
    }

    /** The network is back: asks again for what is still missing or due. */
    fun retry() = opened.forEach { riwaya ->
        val age = kept[riwaya]?.let { nowMs() - it.updatedAtMs }
        if (age == null || age !in 0..QF_REVALIDATE_AFTER_MS) refresh(riwaya, waitMs = 0)
    }

    /** Access was withdrawn: nothing is kept, and a download under way is dropped. */
    fun clear() {
        synchronized(this) { generation++ }
        Riwaya.entries.forEach(::discard)
    }

    private fun discard(riwaya: Riwaya) {
        file(riwaya).delete()
        if (kept.remove(riwaya) != null) _changes.tryEmit(riwaya)
    }

    private fun refresh(riwaya: Riwaya, waitMs: Long) {
        val from = synchronized(this) {
            val last = askedAtMs[riwaya]
            if (last != null && nowMs() - last in 0 until waitMs) return
            if (!fetching.add(riwaya)) return
            askedAtMs[riwaya] = nowMs()
            generation
        }
        scope.launch {
            try {
                val rows = JsonArray((1..PARTS).flatMap { fetch(riwaya, it).jsonObject.getValue("words").jsonArray })
                val fresh = Kept(nowMs(), parse(rows))
                synchronized(this@ReadingEnglishCache) {
                    if (generation != from) return@launch
                    write(riwaya, fresh.updatedAtMs, rows)
                    kept[riwaya] = fresh
                }
                _changes.tryEmit(riwaya)
            } catch (error: CancellationException) {
                throw error
            } catch (_: QfAccessRevokedException) {
                discard(riwaya)
            } catch (_: Exception) {
                // Offline, or the service is down: the next chapter opened asks again.
            } finally {
                synchronized(this@ReadingEnglishCache) { fetching -= riwaya }
            }
        }
    }

    private fun restore(riwaya: Riwaya) {
        val file = file(riwaya)
        if (!file.exists()) return
        runCatching {
            val saved = Json.parseToJsonElement(file.readText()).jsonObject
            kept[riwaya] = Kept(saved.getValue("updatedAtMs").jsonPrimitive.long, parse(saved.getValue("words").jsonArray))
        }.onFailure { file.delete() }
    }

    private fun write(riwaya: Riwaya, updatedAtMs: Long, rows: JsonArray) {
        directory.mkdirs()
        val next = File(directory, "${riwaya.key}.new")
        next.writeText(buildJsonObject { put("updatedAtMs", updatedAtMs); put("words", rows) }.toString())
        check(next.renameTo(file(riwaya))) { "Could not keep the ${riwaya.key} English" }
    }

    private fun parse(rows: JsonArray): Map<Long, String> = rows.associate { row ->
        val (surah, ayah, position, english) = row.jsonArray
        val text = english.jsonPrimitive.content
        require(text.isNotBlank()) { "Empty English for a word" }
        quranWordKey(surah.jsonPrimitive.int, ayah.jsonPrimitive.int, position.jsonPrimitive.int) to text
    }

    private fun file(riwaya: Riwaya) = File(directory, "${riwaya.key}.json")

    private companion object {
        /** worker/src/duriEnglish.mjs */
        const val PARTS = 4
        const val RETRY_AFTER_MS = 60_000L
    }
}

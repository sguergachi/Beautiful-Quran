package com.beautifulquran.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class RuntimeMushafWord(
    val surahId: Int,
    val ayahNumber: Int,
    val position: Int,
    val translation: String,
    val transliteration: String,
    val qcfV2: String,
    val qcfPage: Int,
    val qcfLine: Int,
    val qcfSpanEnd: Int,
    val ayahPage: Int,
)

/**
 * Rows saved while 2:72's word 4 was still split in two, on today's numbering.
 * The second half never held a glyph or a gloss of its own, so it goes and the
 * words after it move down by one.
 */
internal fun onOneWord272(words: List<RuntimeMushafWord>): List<RuntimeMushafWord> {
    fun RuntimeMushafWord.is272() = surahId == 2 && ayahNumber == 72
    if (words.none { it.is272() && it.position == 11 }) return words
    return words.mapNotNull { word ->
        when {
            !word.is272() || word.position < 4 -> word
            word.position == 4 -> word.copy(qcfSpanEnd = 4)
            word.position == 5 -> null
            else -> word.copy(position = word.position - 1, qcfSpanEnd = word.qcfSpanEnd - 1)
        }
    }
}

/** SQLite materializes the joined reader view once, inside the sync transaction. */
internal interface QfRuntimeMushafStore {
    fun readerWords(): List<RuntimeMushafWord>
    fun rebuildReaderWords(
        canonical: Map<Int, Map<Int, List<String>>>,
        expectedPages: IntRange,
    )
}

/** Seven-day local cache for every QF word and QCF field. */
class RuntimeMushafCache(
    api: QfContentSyncApi,
    private val store: QfContentSyncStore,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val minimumWords: Int = 77_428,
    private val expectedQcfPages: IntRange = 1..604,
    private val canonicalWords: () -> Map<Int, Map<Int, List<String>>> = { emptyMap() },
    /** QF withdrew access: everything else it supplied goes too. */
    private val onAccessRevoked: () -> Unit = {},
) {
    private val _diagnostics = MutableStateFlow(RuntimeCacheDiagnostics())
    val diagnostics: StateFlow<RuntimeCacheDiagnostics> = _diagnostics
    private var validatedWords: ParsedMushaf? = null
    private val syncer = QfContentSyncer(
        counted(api), store, beforeApply = ::markRequestsSettled,
        validate = ::validateAppliedContent, nowMs = nowMs,
    )
    private var syncing = false
    @Volatile private var cacheGeneration = 0L
    private var activeCacheGeneration = 0L
    @Volatile private var cachedState: QfSyncState? = null
    @Volatile private var parsedToken: String? = null
    @Volatile private var unreadableToken: String? = null
    @Volatile private var scheduledState: Pair<String, Long>? = null
    @Volatile private var purgedSupplementToken: String? = null
    @Volatile private var blockReadRefresh = false
    private var parsedWords = emptyMap<String, RuntimeMushafWord>()
    private var purgedCorruptRows = false
    private var parsedBySurah = emptyMap<Int, Map<Pair<Int, Int>, RuntimeMushafWord>>()
    private var refreshJob: Job? = null
    private var expiryJob: Job? = null
    private var retryJob: Job? = null
    private var retryAttempt = 0
    private var lastKickMs: Long? = null
    private val _changes = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val changes: SharedFlow<Unit> = _changes
    private val _refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Successful cache commits, distinct from expiry-driven reader changes. */
    val refreshes: SharedFlow<Unit> = _refreshes

    init {
        (api as? QfNetworkCallReporter)?.setNetworkCallReporter(::countApiCall)
        (api as? QfSyncProgressReporter)?.setSyncProgressReporter(::reportSyncProgress)
    }

    fun status(now: Long = nowMs()): RuntimeCacheStatus {
        val diagnostics = _diagnostics.value
        val resource = diagnostics.resources[MUSHAF_ID]
        val updated = resource?.updatedAtMs
        val phase = when {
            resource?.refreshing == true -> RuntimeCachePhase.REFRESHING
            resource?.lastError != null -> RuntimeCachePhase.ERROR
            updated == null -> RuntimeCachePhase.EMPTY
            !isQfContentFresh(updated, now) -> RuntimeCachePhase.EXPIRED
            now - updated !in 0..QF_REVALIDATE_AFTER_MS -> RuntimeCachePhase.REFRESH_DUE
            else -> RuntimeCachePhase.FRESH
        }
        return RuntimeCacheStatus(
            phase, updated, updated?.plus(QF_REVALIDATE_AFTER_MS),
            updated?.plus(QF_MAX_CACHE_AGE_MS), diagnostics.apiCalls, resource?.lastError,
            resource?.lastRefreshApiCalls,
        )
    }

    /** Returns once a book is saved and no refresh is running. */
    suspend fun awaitSettled() {
        diagnostics.first { it.resources[MUSHAF_ID]?.run { updatedAtMs != null && !refreshing } == true }
    }

    /** Parse and retain the complete fresh snapshot before the reader opens. */
    fun warm(): Boolean = currentWords() != null

    /** Number of QF word rows retained in memory for immediate chapter reads. */
    fun cachedWordCount(): Int = _diagnostics.value.cachedWords

    fun words(surahId: Int): Map<Pair<Int, Int>, RuntimeMushafWord>? =
        currentWords()?.let { parsedBySurah[surahId].orEmpty() }

    fun word(surahId: Int, ayah: Int, position: Int): RuntimeMushafWord? =
        currentWords()?.get(key(surahId, ayah, position))

    fun allWords(): Collection<RuntimeMushafWord>? = currentWords()?.values
    internal fun snapshotWords(): Map<String, RuntimeMushafWord>? = currentWords()

    /** Launch / connectivity hook. Starts a new bounded retry episode when due. */
    fun refreshIfNeeded() {
        blockReadRefresh = false
        val state = rememberedState()
        rememberUpdatedAt(state)
        scheduleChecks(state)
        purgeExpiredSupplement(state)
        val age = state?.let { nowMs() - it.updatedAtMs }
        if (age == null || age !in 0..QF_REVALIDATE_AFTER_MS) refresh()
    }

    /** Reader entry with an empty book asks for one attempt; at most one per 30 s. */
    fun refreshForEmptyBook() {
        val last = lastKickMs
        if (last != null && nowMs() - last < KICK_THROTTLE_MS) return
        refresh()
    }

    fun refresh() = startRefresh(resetBackoff = true)

    private fun startRefresh(resetBackoff: Boolean) {
        synchronized(this) {
            if (syncing) return
            syncing = true
            activeCacheGeneration = cacheGeneration
            if (resetBackoff) {
                retryJob?.cancel()
                retryJob = null
                retryAttempt = 0
            }
        }
        lastKickMs = nowMs()
        blockReadRefresh = false
        _diagnostics.update { it.copy(requestsSettled = false, syncProgress = null) }
        updateResource {
            it.copy(updatedAtMs = rememberedState()?.updatedAtMs, refreshing = true, lastError = null)
        }
        scope.launch {
            try {
                validatedWords = null
                val contentChanged = syncer.sync(FILTER) { _diagnostics.value.apiCalls }
                val state = requireNotNull(store.state(FILTER)) { "QF sync did not save its checkpoint" }
                synchronized(this@RuntimeMushafCache) {
                    checkAccessGeneration()
                    cachedState = state
                    validatedWords?.let { installParsed(state, it) } ?: run {
                        if (parsedToken != null) parsedToken = state.token
                    }
                }
                unreadableToken = null
                purgedSupplementToken = null
                retryAttempt = 0
                purgedCorruptRows = false
                retryJob?.cancel()
                retryJob = null
                rememberUpdatedAt(state)
                scheduleChecks(state)
                if (contentChanged) _changes.tryEmit(Unit)
                _refreshes.tryEmit(Unit)
            } catch (error: Exception) {
                validatedWords = null
                if (error is CancellationException) throw error
                blockReadRefresh = true
                if (error is QfAccessRevokedException) {
                    clearRevokedContent()
                    onAccessRevoked()
                } else {
                    cachedState = store.state(FILTER)
                    updateResource { it.copy(lastError = error.message ?: error::class.simpleName) }
                    scheduleRetry()
                }
            } finally {
                synchronized(this@RuntimeMushafCache) { syncing = false }
                updateResource { it.copy(refreshing = false) }
            }
        }
    }

    /** Credential revocation applies to every QF-derived runtime resource. */
    internal fun clearRevokedContent() = synchronized(this) {
        cacheGeneration++
        blockReadRefresh = true
        validatedWords = null
        retryJob?.cancel()
        retryJob = null
        refreshJob?.cancel()
        expiryJob?.cancel()
        store.clear()
        cachedState = null
        parsedToken = null
        unreadableToken = null
        parsedWords = emptyMap()
        parsedBySurah = emptyMap()
        _diagnostics.update { it.copy(cachedWords = 0) }
        updateResource { RuntimeCacheResource(lastError = "QF content access was revoked") }
        _changes.tryEmit(Unit)
    }

    private fun checkAccessGeneration() {
        if (activeCacheGeneration != cacheGeneration) throw CancellationException("QF cache was purged during refresh")
    }

    private fun currentWords(): Map<String, RuntimeMushafWord>? {
        val state = rememberedState()
        rememberUpdatedAt(state)
        val now = nowMs()
        purgeExpiredSupplement(state)
        if (!blockReadRefresh && (state == null || now - state.updatedAtMs !in 0..QF_REVALIDATE_AFTER_MS)) {
            startRefresh(resetBackoff = false)
        }
        if (!isQfContentFresh(state?.updatedAtMs, now)) return null
        val current = state ?: return null
        if (parsedToken == current.token) return parsedWords
        if (unreadableToken == current.token) return null
        return install(current)
    }

    private fun install(expected: QfSyncState): Map<String, RuntimeMushafWord>? {
        val parsed = runCatching(::parseStoredContent).getOrElse { error ->
            // Retained rows that fail validation with a fresh checkpoint can
            // never heal by syncing: the server correctly returns no changes
            // for them. Purge once per corruption episode so the next refresh
            // bootstraps clean instead of looping on the same bytes. Transient
            // SQLite failures never purge, and cancellation propagates.
            if (error !is android.database.sqlite.SQLiteException &&
                error !is CancellationException && !purgedCorruptRows
            ) {
                purgedCorruptRows = true
                store.clear()
                cachedState = null
                parsedWords = emptyMap()
                parsedBySurah = emptyMap()
                _diagnostics.update { it.copy(cachedWords = 0) }
            }
            unreadableToken = expected.token
            updateResource { it.copy(lastError = error.message ?: error::class.simpleName) }
            refresh()
            return null
        }
        installParsed(expected, parsed)
        return synchronized(this) {
            if (cachedState?.token == expected.token && parsedToken == expected.token) parsedWords else null
        }
    }

    private fun validateAppliedContent(changes: List<QfContentChange>) {
        checkAccessGeneration()
        if (changes.any { it !is QfContentChange.FreshnessMarker }) {
            (store as? QfRuntimeMushafStore)?.rebuildReaderWords(canonicalWords(), expectedQcfPages)
            validatedWords = parseStoredContent()
        }
    }

    private fun parseStoredContent(): ParsedMushaf {
        (store as? QfRuntimeMushafStore)?.readerWords()?.let(::onOneWord272)?.takeIf { it.size >= minimumWords }?.let {
            return parsedRuntimeMushaf(it)
        }
        val wordRows = store.rows(QF_MUSHAF_RESOURCE, RECORD_TYPE)
        if (wordRows.size >= minimumWords && wordRows.all { it.recordKey.count { character -> character == ':' } == 2 }) {
            return parsedMushaf(wordRows)
        }
        val mushafRows = store.rows(QF_MUSHAF_RESOURCE, "mushaf") +
            store.rows(QF_MUSHAF_RESOURCE, "mushaf_page") + wordRows
        val rows = mapQfMushaf(
            canonicalWords(),
            mushafRows,
            store.rows(WORD_TRANSLATION_RESOURCE, "word_translation"),
            store.rows(WORD_TRANSLITERATION_RESOURCE, "word_transliteration"),
            store.rows(WORD_SUPPLEMENT_RESOURCE, "word_transliteration"),
            expectedQcfPages,
            json,
        )
        return parsedMushaf(rows)
    }

    private fun parsedMushaf(rows: List<QfCacheRow>): ParsedMushaf {
        return parsedRuntimeMushaf(rows.map { row ->
            val word = parseMushafWord(json.parseToJsonElement(row.payload).jsonObject)
            check(row.recordKey == key(word.surahId, word.ayahNumber, word.position))
            word
        })
    }

    private fun parsedRuntimeMushaf(words: List<RuntimeMushafWord>): ParsedMushaf {
        val byKey = words.associateBy { key(it.surahId, it.ayahNumber, it.position) }
            .also { check(it.size >= minimumWords) }
        return ParsedMushaf(
            byKey,
            byKey.values.groupBy { it.surahId }.mapValues { (_, words) ->
                words.associateBy { word -> word.ayahNumber to word.position }
            },
        )
    }

    private fun installParsed(expected: QfSyncState, parsed: ParsedMushaf) {
        synchronized(this) {
            if (cachedState?.token != expected.token) {
                return
            }
            parsedWords = parsed.byKey
            parsedBySurah = parsed.bySurah
            parsedToken = expected.token
            unreadableToken = null
            purgedCorruptRows = false
            _diagnostics.update { it.copy(cachedWords = parsed.byKey.size) }
        }
    }

    private fun rememberedState(): QfSyncState? = synchronized(this) {
        cachedState?.let { return it }
        return store.state(FILTER).also { cachedState = it }
    }

    private fun rememberUpdatedAt(state: QfSyncState?) {
        val updated = state?.updatedAtMs
        val lastRefreshApiCalls = state?.lastRefreshApiCalls
        val resource = _diagnostics.value.resources[MUSHAF_ID]
        if (resource?.updatedAtMs != updated || resource?.lastRefreshApiCalls != lastRefreshApiCalls) {
            updateResource {
                it.copy(
                    updatedAtMs = updated,
                    lastRefreshApiCalls = lastRefreshApiCalls,
                )
            }
        }
    }

    private fun counted(api: QfContentSyncApi) = object : QfContentSyncApi {
        override suspend fun sync(request: QfSyncRequest): QfSyncPage {
            if (api !is QfNetworkCallReporter) countApiCall()
            return api.sync(request)
        }

        override suspend fun snapshot(relativePath: String): QfSnapshot {
            if (api !is QfNetworkCallReporter) countApiCall()
            return api.snapshot(relativePath)
        }
    }

    private fun countApiCall() {
        _diagnostics.update { it.copy(apiCalls = it.apiCalls + 1, requestsSettled = false) }
    }

    private fun reportSyncProgress(progress: QfSyncProgress) {
        _diagnostics.update { it.copy(requestsSettled = false, syncProgress = progress) }
    }

    private fun markRequestsSettled() {
        checkAccessGeneration()
        _diagnostics.update { it.copy(requestsSettled = true) }
    }

    /** Refresh while current, then notify readers exactly when retained data expires. */
    private fun scheduleChecks(state: QfSyncState?) {
        if (state == null) {
            refreshJob?.cancel()
            expiryJob?.cancel()
            scheduledState = null
            return
        }
        val identity = state.token to state.updatedAtMs
        if (scheduledState == identity) return
        refreshJob?.cancel()
        expiryJob?.cancel()
        scheduledState = identity
        val token = state.token
        val now = nowMs()
        val refreshDelay = state.updatedAtMs + QF_REVALIDATE_AFTER_MS - now
        if (refreshDelay > 0) {
            refreshJob = scope.launch {
                delay(refreshDelay)
                refresh()
            }
        }
        expiryJob = scope.launch {
            delay((state.updatedAtMs + QF_MAX_CACHE_AGE_MS - now).coerceAtLeast(0) + 1)
            val current = cachedState ?: store.state(FILTER)
            if (current?.token == token && !isQfContentFresh(current.updatedAtMs, nowMs())) {
                purgeExpiredSupplement(current)
                parsedToken = null
                _diagnostics.update { it.copy(cachedWords = 0) }
                _changes.tryEmit(Unit)
                refreshIfNeeded()
            }
        }
    }

    private fun updateResource(transform: (RuntimeCacheResource) -> RuntimeCacheResource) {
        _diagnostics.update { current ->
            current.copy(
                resources = current.resources + (MUSHAF_ID to transform(
                    current.resources[MUSHAF_ID] ?: RuntimeCacheResource(),
                )),
            )
        }
    }

    /** Bounded transient retry; launch, connectivity, and manual hooks start a new episode. */
    private fun scheduleRetry() {
        if (retryJob?.isActive == true) return
        if (retryAttempt >= RETRY_DELAYS_MS.size) return
        val retryDelay = RETRY_DELAYS_MS[retryAttempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)]
        retryAttempt++
        retryJob = scope.launch {
            delay(retryDelay)
            retryJob = null
            startRefresh(resetBackoff = false)
        }
    }

    /** Non-Content-Sync verse supplements may be retained for at most one week. */
    private fun purgeExpiredSupplement(state: QfSyncState?) {
        if (state == null || isQfContentFresh(state.updatedAtMs, nowMs()) || purgedSupplementToken == state.token) return
        synchronized(this) {
            if (purgedSupplementToken == state.token) return
            purgedSupplementToken = state.token
        }
        store.deleteResource(WORD_SUPPLEMENT_RESOURCE)
    }

    private companion object {
        const val MUSHAF_ID = 1
        const val RECORD_TYPE = "mushaf_word"
        const val KICK_THROTTLE_MS = 30_000L
        val RETRY_DELAYS_MS = longArrayOf(5_000, 15_000, 60_000, 5 * 60_000)
        val FILTER = QF_READER_FILTER
        fun key(surahId: Int, ayah: Int, position: Int) = "$surahId:$ayah:$position"
    }
}

private data class ParsedMushaf(
    val byKey: Map<String, RuntimeMushafWord>,
    val bySurah: Map<Int, Map<Pair<Int, Int>, RuntimeMushafWord>>,
)

internal fun parseMushafWord(record: JsonObject): RuntimeMushafWord {
    val surah = record.int("surah_id")
    val ayah = record.int("ayah_number")
    val position = record.int("position")
    val qcf = record.string("qcf_v2")
    val qcfPage = record.int("qcf_page")
    val qcfLine = record.int("qcf_line")
    val spanEnd = record.int("qcf_span_end")
    val ayahPage = record.int("ayah_page")
    check(record.string("record_type") == "mushaf_word") { "Unexpected mushaf record type" }
    check(surah in 1..114 && ayah > 0 && position > 0) { "Invalid mushaf word identity" }
    check(record.string("record_key") == "$surah:$ayah:$position") { "Mushaf record_key mismatch" }
    check(
        if (qcf.isEmpty()) qcfPage == 0 && qcfLine == 0
        else qcfPage in 1..604 && qcfLine > 0,
    ) { "Invalid mushaf QCF coordinates" }
    check(spanEnd >= position) { "Invalid mushaf qcf_span_end" }
    check(ayahPage in 1..604) { "Invalid mushaf ayah_page" }
    return RuntimeMushafWord(
        surahId = surah,
        ayahNumber = ayah,
        position = position,
        translation = record.string("translation_en"),
        transliteration = record.string("transliteration"),
        qcfV2 = qcf,
        qcfPage = qcfPage,
        qcfLine = qcfLine,
        qcfSpanEnd = spanEnd,
        ayahPage = ayahPage,
    )
}

/** The reader may open only when a complete, still-current QF cache exists. */
internal fun runtimeMushafEntranceReady(status: RuntimeCacheStatus, nowMs: Long): Boolean =
    status.updatedAtMs?.let { isQfContentFresh(it, nowMs) } == true

private fun JsonObject.int(name: String) =
    get(name)?.jsonPrimitive?.intOrNull ?: error("Mushaf field $name is missing")

private fun JsonObject.string(name: String) =
    get(name)?.jsonPrimitive?.contentOrNull ?: error("Mushaf field $name is missing")

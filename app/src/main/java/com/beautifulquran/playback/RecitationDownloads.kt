package com.beautifulquran.playback

import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Surah
import com.beautifulquran.domain.surahOpensWithBasmalahPreface
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

internal data class ChapterDownload(
    val surah: Surah,
    val cached: Int,
    val bytes: Long = 0L,
) {
    val ayahCount: Int get() = surah.ayahCount
    val complete: Boolean get() = cached >= ayahCount
    val empty: Boolean get() = cached <= 0 && bytes <= 0L
}

internal data class ReciterDownloads(
    val reciter: Reciter,
    val chapters: List<ChapterDownload>,
) {
    val cachedAyahs: Int get() = chapters.sumOf { it.cached }
    val bytes: Long get() = chapters.sumOf { it.bytes }
}

internal data class EveryayahRef(
    val slug: String,
    val surah: Int,
    val ayah: Int,
)

internal data class CachedAyah(val bytes: Long, val complete: Boolean)

internal data class ChapterRef(val reciterId: Int, val surahId: Int)

internal data class DownloadRequest(val reciter: Reciter, val surah: Surah) {
    val ref: ChapterRef get() = ChapterRef(reciter.id, surah.id)
}

internal data class DownloadClock(val ayah: Int = 0, val ayahCount: Int = 0)

internal data class PausedDownload(
    val request: DownloadRequest,
    val clock: DownloadClock = DownloadClock(),
)

internal data class DownloadProgress(
    val running: Boolean = false,
    val active: ChapterRef? = null,
    val pausedChapters: Set<ChapterRef> = emptySet(),
    val pausedClocks: Map<ChapterRef, DownloadClock> = emptyMap(),
    val reciterName: String = "",
    val surahName: String = "",
    val reciterId: Int = 0,
    val surahId: Int = 0,
    val ayah: Int = 0,
    val ayahCount: Int = 0,
    val queued: List<ChapterRef> = emptyList(),
    /** Disk changed after the last catalog scan; UI must not render that scan as truth. */
    val reconciling: Map<ChapterRef, Long> = emptyMap(),
)

internal fun isChapterReconciling(
    progress: DownloadProgress,
    reciterId: Int,
    surahId: Int,
): Boolean = ChapterRef(reciterId, surahId) in progress.reconciling

internal fun isReciterReconciling(progress: DownloadProgress, reciterId: Int): Boolean =
    progress.reconciling.keys.any { it.reciterId == reciterId }

/** Live controls stay authoritative while a background disk scan catches up. */
internal fun isChapterActionSettling(
    progress: DownloadProgress,
    reciterId: Int,
    surahId: Int,
): Boolean = isChapterReconciling(progress, reciterId, surahId) &&
    !isChapterDownloading(progress, reciterId, surahId) &&
    !isChapterWaiting(progress, reciterId, surahId) &&
    !isChapterPaused(progress, reciterId, surahId)

internal fun isReciterActionSettling(progress: DownloadProgress, reciterId: Int): Boolean =
    isReciterReconciling(progress, reciterId) &&
        !isReciterBusy(progress, reciterId) &&
        !isReciterPaused(progress, reciterId)

/** An older scan may acknowledge only the exact revisions it actually read. */
internal fun remainingReconciliations(
    current: Map<ChapterRef, Long>,
    acknowledged: Map<ChapterRef, Long>,
): Map<ChapterRef, Long> = current.filter { (ref, revision) ->
    acknowledged[ref] != revision
}

internal fun mergeDownloadQueue(
    pending: List<DownloadRequest>,
    incoming: List<DownloadRequest>,
    active: DownloadRequest?,
): List<DownloadRequest> {
    val seen = LinkedHashSet<ChapterRef>()
    if (active != null) seen += active.ref
    pending.forEach { seen += it.ref }
    val out = pending.toMutableList()
    for (req in incoming) {
        if (seen.add(req.ref)) out += req
    }
    return out
}

/**
 * One worker with independent waiting and paused buckets. A cancelled active
 * request may also be waiting when Resume arrives before its writer yields.
 */
internal class DownloadQueue {
    private val waiting = ArrayDeque<DownloadRequest>()
    private val paused = LinkedHashMap<ChapterRef, PausedDownload>()

    var active: DownloadRequest? = null
        private set
    var cancellingActive: Boolean = false
        private set

    val waitingRequests: List<DownloadRequest> get() = waiting.toList()
    val pausedDownloads: List<PausedDownload> get() = paused.values.toList()

    fun enqueue(incoming: List<DownloadRequest>) {
        incoming.forEach { paused.remove(it.ref) }
        val merged = mergeDownloadQueue(
            pending = waiting.toList(),
            incoming = incoming,
            active = active.takeUnless { cancellingActive },
        )
        waiting.clear()
        waiting.addAll(merged)
    }

    fun resumeChapter(ref: ChapterRef): Boolean {
        val request = paused.remove(ref)?.request ?: return false
        prepend(listOf(request))
        return true
    }

    fun takeNext(): DownloadRequest? {
        if (active != null || waiting.isEmpty()) return null
        cancellingActive = false
        return waiting.removeFirst().also { active = it }
    }

    fun finish(request: DownloadRequest) {
        if (active !== request) return
        active = null
        cancellingActive = false
    }

    fun pauseChapter(ref: ChapterRef, clock: DownloadClock = DownloadClock()): Boolean {
        active?.takeIf { it.ref == ref }?.let {
            paused[ref] = PausedDownload(it, clock)
            cancellingActive = true
            return true
        }
        val request = waiting.firstOrNull { it.ref == ref } ?: return false
        waiting.removeAll { it.ref == ref }
        paused[ref] = PausedDownload(request)
        return false
    }

    fun pauseReciter(reciterId: Int, clock: DownloadClock = DownloadClock()): Boolean {
        var cancelled = false
        active?.takeIf { it.reciter.id == reciterId }?.let {
            paused[it.ref] = PausedDownload(it, clock)
            cancellingActive = true
            cancelled = true
        }
        val requests = waiting.filter { it.reciter.id == reciterId }
        waiting.removeAll { it.reciter.id == reciterId }
        requests.forEach { paused[it.ref] = PausedDownload(it) }
        return cancelled
    }

    fun resumeReciter(reciterId: Int) {
        val requests = paused.values
            .filter { it.request.reciter.id == reciterId }
            .map { it.request }
        requests.forEach { paused.remove(it.ref) }
        prepend(requests)
    }

    private fun prepend(requests: List<DownloadRequest>) {
        val seen = LinkedHashSet<ChapterRef>()
        active?.takeUnless { cancellingActive }?.let { seen += it.ref }
        val next = ArrayDeque<DownloadRequest>()
        for (request in requests + waiting) {
            if (seen.add(request.ref)) next += request
        }
        waiting.clear()
        waiting.addAll(next)
    }

    fun removeChapter(ref: ChapterRef): Boolean {
        waiting.removeAll { it.ref == ref }
        paused.remove(ref)
        return cancelActiveIf { it.ref == ref }
    }

    fun removeReciter(reciterId: Int): Boolean {
        waiting.removeAll { it.reciter.id == reciterId }
        paused.entries.removeAll { it.value.request.reciter.id == reciterId }
        return cancelActiveIf { it.reciter.id == reciterId }
    }

    fun clear() {
        waiting.clear()
        paused.clear()
        cancellingActive = cancellingActive || active != null
        active = null
    }

    private fun cancelActiveIf(predicate: (DownloadRequest) -> Boolean): Boolean {
        if (active?.let(predicate) != true) return false
        cancellingActive = true
        return true
    }
}

internal fun isChapterDownloading(progress: DownloadProgress, reciterId: Int, surahId: Int): Boolean =
    progress.active == ChapterRef(reciterId, surahId)

internal fun isChapterWaiting(progress: DownloadProgress, reciterId: Int, surahId: Int): Boolean =
    ChapterRef(reciterId, surahId) in progress.queued

internal fun isChapterPaused(progress: DownloadProgress, reciterId: Int, surahId: Int): Boolean =
    ChapterRef(reciterId, surahId) in progress.pausedChapters

internal fun isReciterDownloading(progress: DownloadProgress, reciterId: Int): Boolean =
    progress.active?.reciterId == reciterId

internal fun isReciterBusy(progress: DownloadProgress, reciterId: Int): Boolean =
    isReciterDownloading(progress, reciterId) ||
        progress.queued.any { it.reciterId == reciterId }

internal fun isReciterPaused(progress: DownloadProgress, reciterId: Int): Boolean =
    progress.pausedChapters.any { it.reciterId == reciterId }

internal fun downloadPercent(ayah: Int, ayahCount: Int): Int? {
    if (ayahCount <= 0) return null
    if (ayah <= 0) return 0
    return ((100 * ayah) / ayahCount).coerceIn(1, 100)
}

internal fun chapterProgressFraction(
    downloading: Boolean,
    paused: Boolean,
    percent: Int?,
    complete: Boolean,
): Float? = when {
    complete -> 1f
    downloading || paused -> (percent ?: 0).coerceIn(0, 100) / 100f
    else -> null
}

/**
 * Queue updates must not wipe the in-flight ayah clock. Passing both [ayah]
 * and [ayahCount] is a real tick; otherwise keep the previous pair when the
 * same chapter is still active.
 */
internal fun retainedDownloadClock(
    activeReciterId: Int,
    activeSurahId: Int,
    prev: DownloadProgress,
    ayah: Int?,
    ayahCount: Int?,
): Pair<Int, Int> {
    if (ayah != null && ayahCount != null) return ayah to ayahCount
    val same = prev.reciterId == activeReciterId && prev.surahId == activeSurahId
    return if (same) prev.ayah to prev.ayahCount else 0 to 0
}

/** Immutable UI truth derived from the queue while its lock is held. */
internal fun downloadProgress(
    queue: DownloadQueue,
    previous: DownloadProgress = DownloadProgress(),
    reconciling: Map<ChapterRef, Long> = emptyMap(),
    ayah: Int? = null,
    ayahCount: Int? = null,
): DownloadProgress {
    val active = queue.active.takeUnless { queue.cancellingActive }
    val waiting = queue.waitingRequests
    val paused = queue.pausedDownloads
    val representative = active ?: paused.firstOrNull()?.request
    val activeClock = active?.let {
        retainedDownloadClock(
            it.reciter.id,
            it.surah.id,
            previous,
            ayah,
            ayahCount,
        )
    }
    val clock = activeClock?.let { DownloadClock(it.first, it.second) }
        ?: paused.firstOrNull()?.clock
        ?: DownloadClock()
    return DownloadProgress(
        running = active != null || waiting.isNotEmpty(),
        active = active?.ref,
        pausedChapters = paused.mapTo(LinkedHashSet()) { it.request.ref },
        pausedClocks = paused.associate { it.request.ref to it.clock },
        reciterName = representative?.reciter?.name.orEmpty(),
        surahName = representative?.surah?.nameTransliteration.orEmpty(),
        reciterId = representative?.reciter?.id ?: 0,
        surahId = representative?.surah?.id ?: 0,
        ayah = clock.ayah,
        ayahCount = clock.ayahCount,
        queued = waiting.map { it.ref },
        reconciling = reconciling,
    )
}

/** Reciter-subtitle progress. No reciter name — that line already names them. */
internal fun reciterProgressLabel(progress: DownloadProgress, reciterId: Int): String {
    if (!isReciterBusy(progress, reciterId) && !isReciterPaused(progress, reciterId)) return ""
    val parts = mutableListOf<String>()
    if (progress.reciterId == reciterId && progress.surahName.isNotEmpty()) {
        parts += progress.surahName
        downloadPercent(progress.ayah, progress.ayahCount)?.let { parts += "$it%" }
    }
    val waiting = progress.queued.count { it.reciterId == reciterId }
    if (waiting > 0) parts += if (waiting == 1) "1 waiting" else "$waiting waiting"
    return parts.joinToString(" · ")
}

/**
 * A voice's verbs, left to right, on the header over its open chapter
 * list, in the chapters' verb column. Live work first: Pause while any chapter
 * fetches, Resume while some are paused (only those: Resume never starts a
 * chapter). Otherwise Download all fetches every chapter not yet whole,
 * partials included, and Delete lets the kept ones go, to its left as on a
 * partial chapter. Set inline after the voice line's chevron, Download all
 * read as a second choice of the voice; the closed line carries it at the
 * right edge instead (see [closedVoiceAction]).
 */
internal fun allChaptersLabels(
    busy: Boolean,
    paused: Boolean,
    hasDownloadable: Boolean,
    hasBytes: Boolean,
): List<String> = when {
    busy -> listOf("Pause")
    paused -> if (hasBytes) listOf("Delete", "Resume") else listOf("Resume")
    hasDownloadable -> if (hasBytes) listOf("Delete", "Download all") else listOf("Download all")
    hasBytes -> listOf("Delete")
    else -> emptyList()
}

/**
 * The one verb a voice's line carries while its chapters are closed, at the
 * right edge over the chapters' verb column: Download all, Pause or Resume,
 * so a voice can be fetched without opening it. Delete waits in the open
 * header, next to what it would let go.
 */
internal fun closedVoiceAction(labels: List<String>): String? =
    labels.lastOrNull { it != "Delete" }

/**
 * First line of the header over a voice's open chapters: what of it is kept
 * and the space it takes. The original Download manager's reciter fact line,
 * with "All 114" for a whole recitation.
 */
internal fun chaptersHeadline(row: ReciterDownloads): String {
    val total = row.chapters.size
    val done = row.chapters.count { it.complete }
    val size = if (row.bytes > 0L) " · ${formatBytesAmount(row.bytes)}" else ""
    return when {
        row.bytes <= 0L && done == 0 -> "Nothing downloaded"
        done == total -> "All $total$size"
        else -> "$done of $total$size"
    }
}

/**
 * Second line of that header: what is happening, or what is left. Live work
 * names itself (the reciter progress label); otherwise chapters and verses
 * still to fetch — counts, never a guessed size.
 */
internal fun chaptersDetail(
    row: ReciterDownloads,
    busy: Boolean,
    paused: Boolean,
    liveLabel: String,
): String {
    val total = row.chapters.size
    val left = row.chapters.count { !it.complete }
    val versesLeft = row.chapters.sumOf { (it.ayahCount - it.cached).coerceAtLeast(0) }
    val chaptersLeft = if (left == 1) "1 chapter left" else "$left chapters left"
    return when {
        busy && liveLabel.isNotEmpty() -> liveLabel
        paused -> "Paused · $chaptersLeft"
        left == 0 -> "Plays offline"
        row.bytes <= 0L && left == total ->
            "$total ${if (total == 1) "chapter" else "chapters"} · ${groupedCount(versesLeft)} verses"
        else -> "$chaptersLeft · ${groupedCount(versesLeft)} ${if (versesLeft == 1) "verse" else "verses"}"
    }
}

/** Kept share of a voice's verses, for the hairline under its header. */
internal fun chaptersProgressFraction(row: ReciterDownloads): Float? {
    val verses = row.chapters.sumOf { it.ayahCount }
    if (verses <= 0 || row.cachedAyahs <= 0) return null
    return row.cachedAyahs.coerceAtMost(verses).toFloat() / verses
}

private fun groupedCount(n: Int): String = String.format(Locale.ROOT, "%,d", n)

internal fun verseCountLabel(count: Int): String =
    if (count == 1) "1 verse" else "$count verses"

internal fun chapterDownloadCountLabel(completed: Int, total: Int): String {
    val safeTotal = total.coerceAtLeast(0)
    val safeCompleted = completed.coerceIn(0, safeTotal)
    val unit = if (safeTotal == 1) "verse" else "verses"
    return "$safeCompleted/$safeTotal $unit"
}

internal fun chapterProgressFactLine(completed: Int, total: Int, percent: Int?): String =
    chapterDownloadCountLabel(completed, total) + percent?.let { " · $it%" }.orEmpty()

internal fun chapterFactLine(
    row: ChapterDownload,
    downloading: Boolean,
    waiting: Boolean,
    paused: Boolean,
    percent: Int? = null,
): String {
    val verses = verseCountLabel(row.ayahCount)
    return when {
        downloading -> {
            val p = percent?.let { " · $it%" }.orEmpty()
            verses + p
        }
        waiting -> "$verses · Waiting"
        paused || (!row.empty && !row.complete) -> buildString {
            append(verses)
            if (!row.empty && !row.complete) append(" · ${row.cached} of ${row.ayahCount}")
            if (row.bytes > 0L) append(" · ${formatBytesAmount(row.bytes)}")
        }
        row.complete -> if (row.bytes > 0L) {
            "$verses · ${formatBytesAmount(row.bytes)}"
        } else {
            verses
        }
        else -> verses
    }
}

internal fun chapterActionLabel(
    row: ChapterDownload,
    downloading: Boolean,
    waiting: Boolean,
    paused: Boolean,
): String = when {
    downloading || waiting -> "Pause"
    paused || (!row.complete && !row.empty) -> "Resume"
    row.complete -> "Delete"
    else -> "Download"
}

/** Paused or partial chapters also offer Delete to the left of Resume. */
internal fun chapterOffersDelete(
    row: ChapterDownload,
    downloading: Boolean,
    waiting: Boolean,
    paused: Boolean,
): Boolean = !downloading && !waiting &&
    (paused || (!row.complete && !row.empty))

/**
 * Trailing chapter verbs, left to right. Pause flips in place to Resume;
 * Delete sits to its left so Resume stays on the right edge.
 */
internal fun chapterTrailingLabels(action: String, alsoDelete: Boolean): List<String> =
    if (alsoDelete) listOf("Delete", action) else listOf(action)

internal fun chapterActionIsFetch(action: String): Boolean =
    action == "Download" || action == "Download all" || action == "Pause" || action == "Resume"

private val EVERYAYAH_URI =
    Regex("""(?:everyayah\.com|verse-clips\.invalid)/data/([^/]+)/(\d{3})(\d{3})\.mp3""")

internal fun parseEveryayahUri(uri: String): EveryayahRef? {
    val match = EVERYAYAH_URI.find(uri) ?: return null
    return EveryayahRef(
        slug = match.groupValues[1],
        surah = match.groupValues[2].toInt(),
        ayah = match.groupValues[3].toInt(),
    )
}

/** MediaItem id `surah:ayah:reciterId` — used if a cache key is the media id. */
internal fun parseMediaCacheKey(key: String): Triple<Int, Int, Int>? {
    val parts = key.split(':')
    if (parts.size != 3) return null
    val surah = parts[0].toIntOrNull() ?: return null
    val ayah = parts[1].toIntOrNull() ?: return null
    val reciterId = parts[2].toIntOrNull() ?: return null
    return Triple(surah, ayah, reciterId)
}

/** Trailing chapter state. Empty rows say Download so the fetch is visible. */
internal fun chapterStateLabel(
    row: ChapterDownload,
    downloading: Boolean,
    waiting: Boolean,
    percent: Int? = null,
): String? = when {
    downloading -> percent?.let { "$it%" } ?: "Downloading"
    waiting -> "Waiting"
    row.complete -> if (row.bytes > 0L) formatBytesAmount(row.bytes) else null
    !row.empty -> "${row.cached} of ${row.ayahCount}"
    else -> "Download"
}

internal fun chapterStateIsLive(downloading: Boolean, waiting: Boolean): Boolean =
    downloading || waiting

/** Green fetch states — empty, partial, live — not settled size. */
internal fun chapterStateIsAction(
    row: ChapterDownload,
    downloading: Boolean,
    waiting: Boolean,
): Boolean = downloading || waiting || !row.complete

internal fun reciterDownloadLabel(row: ReciterDownloads): String {
    val done = row.chapters.count { it.complete }
    val size = if (row.bytes > 0L) formatBytesAmount(row.bytes) else null
    val count = when {
        row.bytes <= 0L -> "Nothing downloaded"
        done == row.chapters.size -> "All chapters"
        else -> "$done of ${row.chapters.size}"
    }
    return if (size != null) "$count · $size" else count
}

internal fun countCachedAyahs(ayahCount: Int, cached: (ayah: Int) -> Boolean): Int {
    var n = 0
    for (ayah in 1..ayahCount) if (cached(ayah)) n++
    return n
}

internal fun isUriFullyCached(cache: Cache, uri: String): Boolean {
    val length = ContentMetadata.getContentLength(cache.getContentMetadata(uri))
    return length != C.LENGTH_UNSET.toLong() &&
        cache.getCachedBytes(uri, 0, length) >= length
}

internal fun hitsFromCacheKeys(
    keys: Iterable<String>,
    reciters: List<Reciter> = emptyList(),
    cachedBytes: (String) -> Long,
    fullyCached: (String) -> Boolean,
): Map<EveryayahRef, CachedAyah> {
    val slugs = reciters.associate { it.id to it.slug }
    val out = LinkedHashMap<EveryayahRef, CachedAyah>()
    for (key in keys) {
        val n = cachedBytes(key)
        if (n <= 0L) continue
        val ref = parseEveryayahUri(key) ?: parseMediaCacheKey(key)?.let { id ->
            if (id.second <= 0) null else slugs[id.third]?.let { EveryayahRef(it, id.first, id.second) }
        } ?: continue
        val previous = out[ref]
        out[ref] = CachedAyah(
            bytes = (previous?.bytes ?: 0L) + n,
            complete = previous?.complete == true || fullyCached(key),
        )
    }
    return out
}

internal fun cacheKeysForChapter(
    keys: Iterable<String>,
    reciter: Reciter,
    surahId: Int,
): List<String> = keys.filter { key ->
    val uri = parseEveryayahUri(key)
    if (uri != null) return@filter uri.slug == reciter.slug && uri.surah == surahId
    val id = parseMediaCacheKey(key) ?: return@filter false
    id.third == reciter.id && id.first == surahId
}

internal fun cacheKeysForReciter(
    keys: Iterable<String>,
    reciter: Reciter,
): List<String> = keys.filter { key ->
    val uri = parseEveryayahUri(key)
    if (uri != null) return@filter uri.slug == reciter.slug
    val id = parseMediaCacheKey(key) ?: return@filter false
    id.third == reciter.id
}

internal fun inferredKeptChapters(
    keys: Iterable<String>,
    reciters: List<Reciter>,
): Set<ChapterRef> {
    val idsBySlug = reciters.associate { it.slug to it.id }
    return keys.mapNotNullTo(LinkedHashSet()) { key ->
        val ref = parseEveryayahUri(key)?.let { uri ->
            idsBySlug[uri.slug]?.let { ChapterRef(it, uri.surah) to uri.ayah }
        } ?: parseMediaCacheKey(key)?.let { id ->
            ChapterRef(id.third, id.first) to id.second
        } ?: return@mapNotNullTo null
        // 1:1 is also the shared basmalah lead-in. Another Fatiha ayah or an
        // explicit ownership marker must prove that chapter 1 itself was kept.
        ref.first.takeUnless { it.surahId == 1 && ref.second == 1 }
    }
}

internal fun isSharedBasmalahKey(key: String, reciter: Reciter): Boolean {
    val uri = parseEveryayahUri(key)
    if (uri != null) return uri.slug == reciter.slug && uri.surah == 1 && uri.ayah == 1
    val id = parseMediaCacheKey(key) ?: return false
    return id.third == reciter.id && id.first == 1 && id.second == 1
}

internal fun needsSharedBasmalah(owned: Set<ChapterRef>, reciterId: Int): Boolean =
    owned.any { ref ->
        ref.reciterId == reciterId && ref.surahId != 1 &&
            surahOpensWithBasmalahPreface(ref.surahId)
    }

internal fun shouldKeepSharedBasmalahAfterDeleting(
    owned: Set<ChapterRef>,
    deleted: ChapterRef,
): Boolean {
    val remaining = owned - deleted
    return ChapterRef(deleted.reciterId, 1) in remaining ||
        needsSharedBasmalah(remaining, deleted.reciterId)
}

internal fun reciterDownloads(
    reciters: List<Reciter>,
    surahs: List<Surah>,
    ayahs: Map<EveryayahRef, CachedAyah>,
    ownedChapters: Set<ChapterRef> = reciters.flatMapTo(LinkedHashSet()) { reciter ->
        ayahs.keys.mapNotNull { ref ->
            if (ref.slug != reciter.slug || (ref.surah == 1 && ref.ayah == 1)) null
            else ChapterRef(reciter.id, ref.surah)
        }
    },
): List<ReciterDownloads> = reciters.map { reciter ->
    ReciterDownloads(
        reciter = reciter,
        chapters = surahs.map { surah ->
            ChapterDownload(
                surah = surah,
                cached = countCachedAyahs(surah.ayahCount) { ayah ->
                    if (surah.id == 1 && ayah == 1 &&
                        ChapterRef(reciter.id, 1) !in ownedChapters
                    ) return@countCachedAyahs false
                    ayahs[EveryayahRef(reciter.slug, surah.id, ayah)]?.complete == true
                },
                bytes = (1..surah.ayahCount).sumOf { ayah ->
                    if (surah.id == 1 && ayah == 1 &&
                        ChapterRef(reciter.id, 1) !in ownedChapters
                    ) return@sumOf 0L
                    ayahs[EveryayahRef(reciter.slug, surah.id, ayah)]?.bytes ?: 0L
                },
            )
        },
    )
}

/** Basmalah is a real first playlist item for every chapter except 1 and 9. */
internal fun chapterAudioRequests(reciter: Reciter, surah: Surah): List<Pair<Int, String>> =
    buildList {
        if (surahOpensWithBasmalahPreface(surah.id)) add(0 to reciter.basmalahAudioUrl())
        for (ayah in 1..surah.ayahCount) add(ayah to reciter.audioUrl(surah.id, ayah))
    }

internal object RecitationDownloads {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val queue = DownloadQueue()
    private var stopped = false
    private var job: Job? = null
    private var activeWriter: CacheWriter? = null
    private var activeWriterFinished: CountDownLatch? = null
    private val reconciling = LinkedHashMap<ChapterRef, Long>()
    private var reconciliationRevision = 0L

    private val _progress = MutableStateFlow(DownloadProgress())
    val progress: StateFlow<DownloadProgress> = _progress

    fun scan(
        context: android.content.Context,
        reciters: List<Reciter>,
        surahs: List<Surah>,
    ): List<ReciterDownloads> {
        val app = context.applicationContext
        val keys = RecitationCache.keepKeys(app)
        val ayahs = hitsFromCacheKeys(
            keys = keys,
            reciters = reciters,
            cachedBytes = { key -> RecitationCache.keptBytes(app, key) },
            fullyCached = { key -> RecitationCache.isFullyKept(app, key) },
        )
        val owned = RecitationCache.keptChapters(app) + inferredKeptChapters(keys, reciters)
        return reciterDownloads(reciters, surahs, ayahs, owned)
    }

    /** Release only transitions represented by the scan the UI just applied. */
    fun acknowledgeReconciled(snapshot: Map<ChapterRef, Long>) {
        synchronized(lock) {
            val remaining = remainingReconciliations(reconciling, snapshot)
            reconciling.clear()
            reconciling.putAll(remaining)
            publishLocked()
        }
    }

    fun downloadAll(context: android.content.Context, reciter: Reciter, surahs: List<Surah>) {
        enqueue(context, surahs.map { DownloadRequest(reciter, it) })
    }

    fun downloadChapter(context: android.content.Context, reciter: Reciter, surah: Surah) {
        enqueue(context, listOf(DownloadRequest(reciter, surah)))
    }

    fun resumeChapter(context: android.content.Context, reciter: Reciter, surah: Surah) {
        val app = context.applicationContext
        synchronized(lock) {
            stopped = false
            val request = DownloadRequest(reciter, surah)
            if (!queue.resumeChapter(request.ref)) queue.enqueue(listOf(request))
            publishLocked()
            startWorkerLocked(app)
        }
    }

    private fun cancel(): CountDownLatch? {
        val running: Job?
        val writerFinished: CountDownLatch?
        synchronized(lock) {
            stopped = true
            queue.clear()
            running = job
            writerFinished = cancelWriterLocked()
            _progress.value = DownloadProgress()
        }
        running?.cancel()
        return writerFinished
    }

    fun pauseChapter(reciterId: Int, surahId: Int) {
        synchronized(lock) {
            val ref = ChapterRef(reciterId, surahId)
            val clock = _progress.value.let { DownloadClock(it.ayah, it.ayahCount) }
            if (queue.pauseChapter(ref, clock)) cancelWriterLocked()
            publishLocked()
        }
    }

    fun pauseReciter(reciterId: Int) {
        synchronized(lock) {
            val clock = _progress.value.let { DownloadClock(it.ayah, it.ayahCount) }
            if (queue.pauseReciter(reciterId, clock)) cancelWriterLocked()
            publishLocked()
        }
    }

    fun resumeReciter(context: android.content.Context, reciterId: Int) {
        val app = context.applicationContext
        synchronized(lock) {
            stopped = false
            queue.resumeReciter(reciterId)
            publishLocked()
            startWorkerLocked(app)
        }
    }

    fun clearKept(context: android.content.Context) {
        cancel()?.await()
        RecitationCache.clearKeep(context)
    }

    fun clearListen(context: android.content.Context) {
        RecitationCache.clearListen(context)
    }

    fun clearChapter(context: android.content.Context, reciter: Reciter, surah: Surah) {
        val app = context.applicationContext
        val writerFinished: CountDownLatch?
        synchronized(lock) {
            val cancelled = queue.removeChapter(ChapterRef(reciter.id, surah.id))
            writerFinished = if (cancelled) cancelWriterLocked() else null
            publishLocked()
            startWorkerLocked(app)
        }
        writerFinished?.await()
        val keys = RecitationCache.keepKeys(app)
        val owned = RecitationCache.keptChapters(app) + inferredKeptChapters(keys, listOf(reciter))
        val deleted = ChapterRef(reciter.id, surah.id)
        val keepSharedBasmalah = shouldKeepSharedBasmalahAfterDeleting(owned, deleted)
        RecitationCache.unmarkKeptChapter(app, deleted)
        for (key in cacheKeysForChapter(keys, reciter, surah.id)) {
            if (keepSharedBasmalah && isSharedBasmalahKey(key, reciter)) continue
            RecitationCache.removeKeptKey(app, key)
        }
        if (!keepSharedBasmalah && surah.id != 1) {
            keys.filter { isSharedBasmalahKey(it, reciter) }
                .forEach { RecitationCache.removeKeptKey(app, it) }
        }
    }

    fun clearReciter(context: android.content.Context, reciter: Reciter) {
        val app = context.applicationContext
        val writerFinished: CountDownLatch?
        synchronized(lock) {
            val cancelled = queue.removeReciter(reciter.id)
            writerFinished = if (cancelled) cancelWriterLocked() else null
            publishLocked()
            startWorkerLocked(app)
        }
        writerFinished?.await()
        RecitationCache.unmarkKeptReciter(app, reciter.id)
        for (key in cacheKeysForReciter(RecitationCache.keepKeys(app), reciter)) {
            RecitationCache.removeKeptKey(app, key)
        }
    }

    private fun enqueue(context: android.content.Context, incoming: List<DownloadRequest>) {
        val app = context.applicationContext
        synchronized(lock) {
            stopped = false
            queue.enqueue(incoming)
            publishLocked()
            startWorkerLocked(app)
        }
    }

    private fun startWorkerLocked(app: android.content.Context) {
        if (job?.isCompleted != false && queue.waitingRequests.isNotEmpty()) {
            job = scope.launch { runQueue(app) }
        }
    }

    private suspend fun runQueue(app: android.content.Context) {
        val worker = coroutineContext[Job]
        RecitationCache.awaitVerseClipCheck()
        val keep = RecitationCache.keep(app)
        val writer = RecitationCache.downloadDataSourceFactory(app, httpFactory(app))
        try {
            while (true) {
                val req = synchronized(lock) {
                    if (stopped) return@synchronized null
                    queue.takeNext()?.also { publishLocked() }
                } ?: break
                try {
                    var completedAyahs = 0
                    for ((ayah, uri) in chapterAudioRequests(req.reciter, req.surah)) {
                        coroutineContext.ensureActive()
                        if (synchronized(lock) { queue.cancellingActive }) break
                        if (isUriFullyCached(keep, uri)) {
                            RecitationCache.markKeptChapter(app, req.ref)
                            RecitationCache.dropListenIfKept(app, uri)
                            if (ayah > 0) synchronized(lock) {
                                publishLocked(++completedAyahs, req.surah.ayahCount)
                            }
                            continue
                        }
                        val cacheWriter = CacheWriter(
                            writer.createDataSource(),
                            DataSpec.Builder().setUri(uri).build(),
                            null,
                            null,
                        )
                        val writerFinished = CountDownLatch(1)
                        val shouldCache = synchronized(lock) {
                            if (queue.cancellingActive || stopped) {
                                false
                            } else {
                                activeWriter = cacheWriter
                                activeWriterFinished = writerFinished
                                true
                            }
                        }
                        if (!shouldCache) break
                        try {
                            cacheWriter.cache()
                            if (isUriFullyCached(keep, uri)) {
                                RecitationCache.markKeptChapter(app, req.ref)
                                RecitationCache.dropListenIfKept(app, uri)
                                if (ayah > 0) {
                                    synchronized(lock) {
                                        publishLocked(++completedAyahs, req.surah.ayahCount)
                                    }
                                }
                            } else if (RecitationCache.keptBytes(app, uri) > 0L) {
                                RecitationCache.markKeptChapter(app, req.ref)
                            }
                        } catch (_: IOException) {
                            // Best-effort; the player can fetch on demand.
                            if (RecitationCache.keptBytes(app, uri) > 0L) {
                                RecitationCache.markKeptChapter(app, req.ref)
                            }
                        } catch (_: InterruptedException) {
                            if (RecitationCache.keptBytes(app, uri) > 0L) {
                                RecitationCache.markKeptChapter(app, req.ref)
                            }
                            return
                        } finally {
                            synchronized(lock) {
                                if (activeWriter === cacheWriter) {
                                    activeWriter = null
                                    activeWriterFinished = null
                                }
                                writerFinished.countDown()
                            }
                        }
                    }
                } finally {
                    synchronized(lock) {
                        reconciling[req.ref] = ++reconciliationRevision
                        queue.finish(req)
                        publishLocked()
                    }
                }
            }
        } finally {
            val leftover: List<DownloadRequest>
            synchronized(lock) {
                if (job === worker) job = null
                leftover = if (stopped) emptyList() else queue.waitingRequests
                publishLocked()
            }
            if (leftover.isNotEmpty()) enqueue(app, emptyList())
        }
    }

    private fun publishLocked(ayah: Int? = null, ayahCount: Int? = null) {
        _progress.value = downloadProgress(
            queue = queue,
            previous = _progress.value,
            reconciling = reconciling.toMap(),
            ayah = ayah,
            ayahCount = ayahCount,
        )
    }

    /** CacheWriter is blocking; deletion waits for this exact write to yield. */
    private fun cancelWriterLocked(): CountDownLatch? {
        activeWriter?.cancel()
        return activeWriterFinished
    }

    private fun httpFactory(app: android.content.Context) = VerseClipDataSource.Factory(
        DefaultHttpDataSource.Factory()
            .setUserAgent("BeautifulQuran/1.0")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true),
        (app.applicationContext as com.beautifulquran.QuranApp).repository.verseClips,
    )
}

package com.beautifulquran.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beautifulquran.QuranApp
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.reciterSourceLine
import com.beautifulquran.data.model.reciterVoiceLine
import com.beautifulquran.playback.ChapterRef
import com.beautifulquran.playback.RecitationCache
import com.beautifulquran.playback.RecitationDownloads
import com.beautifulquran.playback.RecitationUsage
import com.beautifulquran.playback.ReciterDownloads
import com.beautifulquran.playback.allChaptersAction
import com.beautifulquran.playback.chaptersProgressFraction
import com.beautifulquran.playback.reciterDownloadLabel
import com.beautifulquran.playback.voiceKeptFact
import com.beautifulquran.playback.chapterActionLabel
import com.beautifulquran.playback.chapterFactLine
import com.beautifulquran.playback.chapterCanLetGo
import com.beautifulquran.playback.chapterProgressFactLine
import com.beautifulquran.playback.deletePrompt
import com.beautifulquran.playback.downloadPercent
import com.beautifulquran.playback.formatUsage
import com.beautifulquran.playback.isChapterActionSettling
import com.beautifulquran.playback.isChapterDownloading
import com.beautifulquran.playback.isChapterPaused
import com.beautifulquran.playback.isChapterReconciling
import com.beautifulquran.playback.isChapterWaiting
import com.beautifulquran.playback.isReciterActionSettling
import com.beautifulquran.playback.isReciterBusy
import com.beautifulquran.playback.isReciterPaused
import com.beautifulquran.playback.reciterProgressLabel
import com.beautifulquran.ui.theme.lining
import com.beautifulquran.ui.theme.DisclosureChevron
import com.beautifulquran.ui.theme.verticalFadingEdges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.beautifulquran.ui.theme.QuranTheme

private sealed class Pending {
    data object DeleteAll : Pending()
    data class DeleteChapter(val reciterId: Int, val surahId: Int) : Pending()
    data class DeleteReciter(val reciterId: Int) : Pending()
}

private fun Pending?.affectsReciter(reciterId: Int): Boolean = when (this) {
    Pending.DeleteAll -> true
    is Pending.DeleteReciter -> this.reciterId == reciterId
    is Pending.DeleteChapter -> this.reciterId == reciterId
    null -> false
}

private fun Pending?.affectsChapter(reciterId: Int, surahId: Int): Boolean = when (this) {
    Pending.DeleteAll -> true
    is Pending.DeleteReciter -> this.reciterId == reciterId
    is Pending.DeleteChapter -> this.reciterId == reciterId && this.surahId == surahId
    null -> false
}

/** How long a ring's cross waits for its second tap. */
private const val ArmedMs = 4_000L
private const val ClearPrompt = "Tap again to delete everything"

/** Settings SelectRow rhythm — name + note, no forced cell height. */
private val RowPad = 8.dp

/**
 * Every voice, and what of each is on this device: choose a reciter, star the
 * ones Settings keeps, and fetch or let go of their chapters — per reciter,
 * per chapter, or all at once (#952). Each voice names its style, audio
 * quality and source. Nothing here is a word to press: every download is a ring
 * ([KeptWheel]), and deleting is two taps on it.
 */
@Composable
internal fun RecitersPage(
    reciters: List<Reciter>,
    surahs: List<Surah>,
    selectedReciterId: Int,
    favoriteReciterIds: Set<Int>,
    onSelect: (Reciter) -> Unit,
    onToggleFavorite: (Reciter) -> Unit,
    onBack: () -> Unit,
    // False while the page sits composed under Settings, unseen: its storage
    // scan then stops, so a visit does not poll for the rest of the session.
    showing: Boolean = true,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val progress by RecitationDownloads.progress.collectAsStateWithLifecycle()
    var usage by remember { mutableStateOf(RecitationUsage()) }
    var reciterRows by remember { mutableStateOf<List<ReciterDownloads>>(emptyList()) }
    var catalogLoaded by remember { mutableStateOf(false) }
    var expandedReciterIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var deleting by remember { mutableStateOf<Pending?>(null) }
    val refreshLock = remember { Mutex() }

    suspend fun refresh() {
        refreshLock.withLock {
            val reconciliations = RecitationDownloads.progress.value.reconciling
            val snap = withContext(Dispatchers.IO) {
                RecitationDownloads.scan(context, reciters, surahs) to
                    RecitationCache.indexedUsage(context)
            }
            reciterRows = snap.first
            usage = snap.second
            catalogLoaded = true
            if (reconciliations.isNotEmpty()) {
                RecitationDownloads.acknowledgeReconciled(reconciliations)
            }
        }
    }

    fun delete(target: Pending, remove: () -> Unit) {
        if (deleting != null) return
        pending = null
        deleting = target
        (context.applicationContext as QuranApp).player.stop()
        coroutineScope.launch {
            try {
                withContext(Dispatchers.IO) { remove() }
            } finally {
                try {
                    refresh()
                } finally {
                    deleting = null
                }
            }
        }
    }

    // A cross left alone goes back to what it was, so a stray tap minutes later
    // cannot delete. TalkBack and slow readers get the time they ask for.
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(pending) {
        if (pending == null) return@LaunchedEffect
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                ArmedMs, containsIcons = true, containsText = true, containsControls = true,
            ) ?: ArmedMs,
        )
        pending = null
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(reciters, surahs) { catalogLoaded = false }
    LaunchedEffect(reciters, surahs, lifecycle, showing) {
        if (!showing) return@LaunchedEffect
        while (isActive) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) refresh()
            delay(2_000)
        }
    }
    LaunchedEffect(progress.running, progress.pausedChapters) {
        if (catalogLoaded && !progress.running && progress.reconciling.isEmpty()) refresh()
    }
    LaunchedEffect(progress.reconciling) {
        if (progress.reconciling.isNotEmpty()) refresh()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        // The list keeps a 640 dp measure by its margins, not by its width, so
        // the chosen voice's band can reach the sheet's edges on a tablet too.
        val pageMargin = 28.dp + ((maxWidth - 640.dp) / 2).coerceAtLeast(0.dp)
        val visibleRows = if (catalogLoaded) {
            reciterRows
        } else {
            reciters.map { ReciterDownloads(it, emptyList()) }
        }.sortedBy { it.reciter.name }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .verticalFadingEdges(
                    color = MaterialTheme.colorScheme.background,
                    top = 20.dp,
                    bottom = 40.dp,
                ),
            contentPadding = PaddingValues(horizontal = pageMargin),
        ) {
            item(key = "reciters-header") {
                Column {
                    Spacer(Modifier.height(20.dp))
                    BackChevron(onBack)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Reciters",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    // Only what the page does not already say: what a star does.
                    LeafIntro("Starred reciters show in the player.")
                    // The page's storage, with its own ring in the rings' column:
                    // empty when nothing is stored, else a cross that clears it.
                    // The ring's 48 dp target carries the air around the line.
                    Spacer(Modifier.height(4.dp))
                    val clearing = pending == Pending.DeleteAll
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KeptWheel(
                            share = if (clearing) 1f else 0f,
                            action = "Clear".takeIf { catalogLoaded && usage.total > 0L },
                            description = if (clearing) ClearPrompt else "Delete all downloads",
                            enabled = deleting == null,
                            armed = clearing,
                            onClick = {
                                if (clearing) {
                                    delete(Pending.DeleteAll) {
                                        RecitationDownloads.clearKept(context)
                                        RecitationDownloads.clearListen(context)
                                    }
                                } else {
                                    pending = Pending.DeleteAll
                                }
                            },
                            modifier = Modifier.width(ReciterPortraitSizeDp.dp),
                        )
                        Spacer(Modifier.width(ReciterPortraitGapDp.dp))
                        Text(
                            text = when {
                                !catalogLoaded -> "Downloads …"
                                clearing -> ClearPrompt
                                else -> formatUsage(usage)
                            },
                            style = MaterialTheme.typography.bodyMedium.lining(),
                            color = QuranTheme.ink.muted,
                        )
                    }
                    // No "All reciters" label: the title already says it.
                    Spacer(Modifier.height(14.dp))
                }
            }
            visibleRows.forEachIndexed { index, reciterRow ->
                val reciterId = reciterRow.reciter.id
                val expanded = catalogLoaded && reciterId in expandedReciterIds
                val reconciling = isReciterActionSettling(progress, reciterId) ||
                    deleting.affectsReciter(reciterId)
                val downloadable = reciterRow.chapters.filter { ch ->
                    !ch.complete &&
                        !isChapterReconciling(progress, reciterId, ch.surah.id) &&
                        !isChapterDownloading(progress, reciterId, ch.surah.id) &&
                        !isChapterWaiting(progress, reciterId, ch.surah.id) &&
                        !isChapterPaused(progress, reciterId, ch.surah.id)
                }
                val busy = isReciterBusy(progress, reciterId)
                val paused = isReciterPaused(progress, reciterId) && !busy
                val liveLabel = reciterProgressLabel(progress, reciterId)
                val voiceShare = chaptersProgressFraction(reciterRow) ?: 0f
                val voiceAction = allChaptersAction(
                    busy = busy,
                    paused = paused,
                    whole = reciterRow.chapters.isNotEmpty() && reciterRow.chapters.all { it.complete },
                )
                val onVoiceAction: (String) -> Unit = { action ->
                    pending = null
                    when (action) {
                        "Pause" -> RecitationDownloads.pauseReciter(reciterId)
                        "Resume" -> RecitationDownloads.resumeReciter(context, reciterId)
                        "Download all" -> RecitationDownloads.downloadAll(
                            context,
                            reciterRow.reciter,
                            downloadable.map { it.surah },
                        )
                    }
                }
                val toggle: () -> Unit = {
                    if (catalogLoaded) {
                        pending = null
                        expandedReciterIds = if (expanded) {
                            expandedReciterIds - reciterId
                        } else {
                            expandedReciterIds + reciterId
                        }
                    }
                }
                item(key = "reciter-$reciterId") {
                    val reciter = reciterRow.reciter
                    Column {
                        if (index > 0) Spacer(Modifier.height(6.dp))
                        ReciterChoiceRow(
                            reciter = reciter,
                            selected = reciterId == selectedReciterId,
                            onSelect = { onSelect(reciter) },
                            favorite = reciterId in favoriteReciterIds,
                            onToggleFavorite = { onToggleFavorite(reciter) },
                            detail = reciterVoiceLine(reciter),
                            // How much is kept is drawn round the portrait.
                            portrait = {
                                ReciterPortrait(reciter, kept = voiceShare)
                            },
                            note = voiceKeptFact(reciterRow),
                            pageMargin = pageMargin,
                            // The right edge is the chevron's alone, on every voice.
                            trailing = { DisclosureChevron(expanded = expanded) },
                            onOpen = toggle,
                            openLabel = if (expanded) "Hide chapters" else "Show chapters",
                        )
                        // Closed, a voice is its name, its facts and its ring.
                        // Opening unrolls the row for all its chapters, and
                        // then each of them.
                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(tween(220), expandFrom = Alignment.Bottom),
                            exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Bottom),
                        ) {
                            Box(Modifier.padding(top = 8.dp)) {
                                DownloadRow(
                                    name = "All chapters",
                                    subject = "all chapters of ${reciter.name}",
                                    fact = liveLabel.ifEmpty {
                                        "${reciterDownloadLabel(reciterRow)} · ${reciterSourceLine(reciter)}"
                                    },
                                    kept = reciterRow.bytes > 0L,
                                    share = voiceShare,
                                    action = voiceAction,
                                    prompt = deletePrompt(reciterRow.bytes)
                                        .takeIf { pending == Pending.DeleteReciter(reciterId) },
                                    canLetGo = !busy && (paused || reciterRow.bytes > 0L),
                                    enabled = deleting == null && !reconciling,
                                    onAction = onVoiceAction,
                                    onArm = { pending = Pending.DeleteReciter(reciterId) },
                                    onDelete = {
                                        delete(Pending.DeleteReciter(reciterId)) {
                                            RecitationDownloads.clearReciter(context, reciter)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                if (expanded) {
                    itemsIndexed(
                        items = reciterRow.chapters,
                        key = { _, row -> "chapter-$reciterId-${row.surah.id}" },
                    ) { _, row ->
                        val confirming = pending ==
                            Pending.DeleteChapter(reciterId, row.surah.id)
                        val downloading = isChapterDownloading(
                            progress, reciterId, row.surah.id,
                        )
                        val waiting = isChapterWaiting(
                            progress, reciterId, row.surah.id,
                        )
                        val chapterPaused = isChapterPaused(
                            progress, reciterId, row.surah.id,
                        )
                        val chapterReconciling = isChapterActionSettling(
                            progress, reciterId, row.surah.id,
                        ) || deleting.affectsChapter(reciterId, row.surah.id)
                        val pausedClock = progress.pausedClocks[
                            ChapterRef(reciterId, row.surah.id)
                        ]?.takeIf { it.ayahCount > 0 }
                        val pausedAyahs = pausedClock?.ayah ?: row.cached
                        val chapterPercent = when {
                            downloading -> downloadPercent(progress.ayah, progress.ayahCount)
                            chapterPaused -> downloadPercent(
                                pausedAyahs,
                                pausedClock?.ayahCount ?: row.ayahCount,
                            )
                            else -> null
                        }
                        val completedAyahs = when {
                            downloading -> progress.ayah
                            chapterPaused -> pausedAyahs
                            else -> null
                        }
                        val share = if (row.complete) {
                            1f
                        } else {
                            (completedAyahs ?: row.cached) / row.ayahCount.coerceAtLeast(1).toFloat()
                        }
                        val live = downloading || (chapterPaused && pausedAyahs > 0)
                        DownloadRow(
                            name = row.surah.nameTransliteration,
                            subject = row.surah.nameTransliteration,
                            fact = if (live) {
                                chapterProgressFactLine(
                                    completed = completedAyahs ?: 0,
                                    total = row.ayahCount,
                                    percent = chapterPercent.takeIf { downloading },
                                )
                            } else {
                                chapterFactLine(row, downloading, waiting, chapterPaused)
                            },
                            kept = live || row.complete,
                            share = share,
                            action = chapterActionLabel(row, downloading, waiting, chapterPaused),
                            canLetGo = chapterCanLetGo(row, downloading, waiting, chapterPaused),
                            prompt = deletePrompt(row.bytes).takeIf { confirming },
                            enabled = deleting == null && !chapterReconciling,
                            onAction = { action ->
                                pending = null
                                when (action) {
                                    "Download" -> RecitationDownloads.downloadChapter(
                                        context,
                                        reciterRow.reciter,
                                        row.surah,
                                    )
                                    "Resume" -> RecitationDownloads.resumeChapter(
                                        context,
                                        reciterRow.reciter,
                                        row.surah,
                                    )
                                    "Pause" -> RecitationDownloads.pauseChapter(
                                        reciterId,
                                        row.surah.id,
                                    )
                                }
                            },
                            onArm = { pending = Pending.DeleteChapter(reciterId, row.surah.id) },
                            onDelete = {
                                delete(Pending.DeleteChapter(reciterId, row.surah.id)) {
                                    RecitationDownloads.clearChapter(
                                        context,
                                        reciterRow.reciter,
                                        row.surah,
                                    )
                                }
                            },
                        )
                    }
                }
            }
            item(key = "reciters-foot") { Spacer(Modifier.height(48.dp)) }
        }
    }
}

/**
 * One thing to keep, all of a voice's chapters or a single one: its ring, which
 * is the whole control, then its name over its facts. The words are only ever
 * read, never pressed. A whole one's tap, or a hold on any other with something
 * to let go, puts up the ring's cross and the [prompt]; the next tap deletes.
 */
@Composable
private fun DownloadRow(
    name: String,
    /** What the ring acts on, for TalkBack. */
    subject: String,
    fact: String,
    /** Its facts stand in the darker ink once any of it is here or on its way. */
    kept: Boolean,
    share: Float,
    action: String,
    /** What the next tap will let go, while the cross is up. */
    prompt: String?,
    canLetGo: Boolean,
    enabled: Boolean,
    onAction: (String) -> Unit,
    onArm: () -> Unit,
    onDelete: () -> Unit,
) {
    val armed = prompt != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Under the portrait and its ring, a smaller one of its own.
        KeptWheel(
            share = share,
            action = action,
            description = prompt?.let { "$it, $subject" } ?: "${action.removeSuffix(" all")} $subject",
            enabled = enabled,
            armed = armed,
            onHold = onArm.takeIf { canLetGo && !armed },
            onClick = {
                when {
                    armed -> onDelete()
                    action == "Delete" -> onArm()
                    else -> onAction(action)
                }
            },
            modifier = Modifier.width(ReciterPortraitSizeDp.dp),
        )
        Spacer(Modifier.width(ReciterPortraitGapDp.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = RowPad),
        ) {
            // A rung under the voices' names: chapters belong to the voice
            // above them and must not read as more voices.
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = QuranTheme.ink.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = prompt ?: fact,
                style = MaterialTheme.typography.labelSmall.lining(),
                color = if (kept || armed) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = KeptInkAlpha)
                } else {
                    QuranTheme.ink.muted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

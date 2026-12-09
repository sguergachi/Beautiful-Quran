package com.beautifulquran.ui.settings

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beautifulquran.QuranApp
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.reciterAudioLine
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.playback.ChapterDownload
import com.beautifulquran.playback.ChapterRef
import com.beautifulquran.playback.RecitationCache
import com.beautifulquran.playback.RecitationDownloads
import com.beautifulquran.playback.RecitationUsage
import com.beautifulquran.playback.ReciterDownloads
import com.beautifulquran.playback.allChaptersLabels
import com.beautifulquran.playback.chaptersDetail
import com.beautifulquran.playback.chaptersHeadline
import com.beautifulquran.playback.chaptersProgressFraction
import com.beautifulquran.playback.chapterActionIsFetch
import com.beautifulquran.playback.closedVoiceAction
import com.beautifulquran.playback.chapterActionLabel
import com.beautifulquran.playback.chapterFactLine
import com.beautifulquran.playback.chapterOffersDelete
import com.beautifulquran.playback.chapterProgressFactLine
import com.beautifulquran.playback.chapterProgressFraction
import com.beautifulquran.playback.chapterTrailingLabels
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
import com.beautifulquran.playback.reciterDownloadLabel
import com.beautifulquran.playback.reciterProgressLabel
import com.beautifulquran.ui.theme.lining
import com.beautifulquran.ui.theme.DisclosureChevron
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.quietClickable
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

/** Reserved trailing column so Keep / Delete never shove the name. */
private val ActionSlotWidth = 128.dp
/** Settings SelectRow rhythm — name + note, no forced cell height. */
private val RowPad = 8.dp
private const val ProgressInkAlpha = 0.72f

/**
 * Every voice, and what of each is on this device: choose a reciter, star the
 * ones Settings keeps, and fetch or let go of their chapters — per reciter,
 * per chapter, or all at once (#952). Each voice names its style, audio
 * quality and source. Confirmations happen in place (Keep / Delete).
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

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(reciters, surahs, lifecycle) {
        catalogLoaded = false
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

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val visibleRows = if (catalogLoaded) {
            reciterRows
        } else {
            reciters.map { ReciterDownloads(it, emptyList()) }
        }.sortedBy { it.reciter.name }
        LazyColumn(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxHeight()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalFadingEdges(
                    color = MaterialTheme.colorScheme.background,
                    top = 20.dp,
                    bottom = 40.dp,
                ),
            contentPadding = PaddingValues(horizontal = 28.dp),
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
                    LeafIntro("Choose a voice. Starred voices wait in the player's quick list.")
                    // The storage line is a fact about the page, not more of its
                    // opening sentence: it stands a line's air below it.
                    Spacer(Modifier.height(16.dp))
                    when {
                        !catalogLoaded -> FactActionRow(
                            factStyle = MaterialTheme.typography.bodyMedium.lining(),
                            fact = "Downloads",
                            action = "…",
                            fetch = false,
                            enabled = false,
                            onAction = {},
                        )
                        pending == Pending.DeleteAll -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .tightToFactLine(MaterialTheme.typography.bodyMedium.lineHeight)
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                        ) {
                            Text(
                                text = "Delete all downloads?",
                                style = MaterialTheme.typography.bodyMedium.lining(),
                                color = QuranTheme.ink.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            ConfirmActions(
                                confirmLabel = "Delete",
                                onKeep = { pending = null },
                                onConfirm = {
                                    delete(Pending.DeleteAll) {
                                        RecitationDownloads.clearKept(context)
                                        RecitationDownloads.clearListen(context)
                                    }
                                },
                                modifier = Modifier.padding(start = 16.dp),
                            )
                        }
                        deleting == Pending.DeleteAll -> FactActionRow(
                            factStyle = MaterialTheme.typography.bodyMedium.lining(),
                            fact = formatUsage(usage),
                            action = "…",
                            fetch = false,
                            enabled = false,
                            onAction = {},
                        )
                        usage.total <= 0L -> FactActionRow(
                            factStyle = MaterialTheme.typography.bodyMedium.lining(),
                            fact = formatUsage(usage),
                            action = null,
                            fetch = false,
                            enabled = false,
                            onAction = {},
                        )
                        else -> FactActionRow(
                            factStyle = MaterialTheme.typography.bodyMedium.lining(),
                            fact = formatUsage(usage),
                            action = "Delete all",
                            fetch = false,
                            enabled = deleting == null,
                            onAction = { pending = Pending.DeleteAll },
                        )
                    }
                    // No "All reciters" label: the title already says it.
                    Spacer(Modifier.height(28.dp))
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
                val voiceLabels = allChaptersLabels(
                    busy = busy,
                    paused = paused,
                    hasDownloadable = downloadable.isNotEmpty(),
                    hasBytes = reciterRow.bytes > 0L,
                )
                val onVoiceAction: (String) -> Unit = { action ->
                    when (action) {
                        "Pause" -> RecitationDownloads.pauseReciter(reciterId)
                        "Resume" -> RecitationDownloads.resumeReciter(context, reciterId)
                        "Delete" -> pending = Pending.DeleteReciter(reciterId)
                        "Download all" -> RecitationDownloads.downloadAll(
                            context,
                            reciterRow.reciter,
                            downloadable.map { it.surah },
                        )
                    }
                }
                val toggle = {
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
                        if (index > 0) Spacer(Modifier.height(12.dp))
                        ReciterChoiceRow(
                            reciter = reciter,
                            selected = reciterId == selectedReciterId,
                            onSelect = { onSelect(reciter) },
                            favorite = reciterId in favoriteReciterIds,
                            onToggleFavorite = { onToggleFavorite(reciter) },
                            detail = reciterAudioLine(reciter),
                            footer = {
                                ReciterDownloadLine(
                                    name = reciter.name,
                                    expanded = expanded,
                                    fact = when {
                                        !catalogLoaded -> "…"
                                        liveLabel.isNotEmpty() -> liveLabel
                                        else -> reciterDownloadLabel(reciterRow)
                                    },
                                    // Open, the header over the chapters
                                    // carries the voice's verbs instead.
                                    action = if (expanded || !catalogLoaded) null else closedVoiceAction(voiceLabels),
                                    reconciling = reconciling,
                                    actionEnabled = deleting == null && !reconciling,
                                    onAction = onVoiceAction,
                                )
                            },
                            onOpen = toggle,
                            openLabel = if (expanded) "Hide chapters" else "Show chapters",
                        )
                    }
                }
                if (expanded) {
                    item(key = "all-chapters-$reciterId") {
                        // The original Download manager's reciter header,
                        // over the chapters: what is kept and what is left,
                        // with the voice's verbs in the chapters' column —
                        // never on the voice line, where they read as a
                        // second choice of the voice.
                        Column(Modifier.padding(start = LocalNuqtaParams.current.sizeDp.dp + 16.dp)) {
                            Spacer(Modifier.height(8.dp))
                            ChaptersHeader(
                                name = reciterRow.reciter.name,
                                headline = chaptersHeadline(reciterRow),
                                detail = chaptersDetail(
                                    row = reciterRow,
                                    busy = busy,
                                    paused = paused,
                                    liveLabel = liveLabel,
                                ),
                                live = busy || paused,
                                labels = voiceLabels,
                                confirming = pending == Pending.DeleteReciter(reciterId),
                                reconciling = reconciling,
                                actionEnabled = deleting == null && !reconciling,
                                onAction = onVoiceAction,
                                onKeep = { pending = null },
                                onDelete = {
                                    delete(Pending.DeleteReciter(reciterId)) {
                                        RecitationDownloads.clearReciter(context, reciterRow.reciter)
                                    }
                                },
                            )
                            ChapterHairline(progress = chaptersProgressFraction(reciterRow))
                        }
                    }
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
                        // Chapters hang from the names' column, under their voice.
                        Column(Modifier.padding(start = LocalNuqtaParams.current.sizeDp.dp + 16.dp)) {
                            ChapterRow(
                                row = row,
                                downloading = downloading,
                                waiting = waiting,
                                paused = chapterPaused,
                                completedAyahs = completedAyahs,
                                percent = chapterPercent,
                                confirming = confirming,
                                reconciling = chapterReconciling,
                                actionEnabled = deleting == null && !chapterReconciling,
                                onAction = { action ->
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
                                        "Delete" -> pending = Pending.DeleteChapter(
                                            reciterId,
                                            row.surah.id,
                                        )
                                    }
                                },
                                onKeep = { pending = null },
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
                            ChapterHairline(
                                progress = chapterProgressFraction(
                                    downloading = downloading,
                                    paused = chapterPaused,
                                    percent = chapterPercent,
                                    complete = row.complete,
                                ),
                            )
                        }
                    }
                }
            }
            item(key = "reciters-foot") { Spacer(Modifier.height(48.dp)) }
        }
    }
}

/**
 * A voice's download line: what of it is kept (or fetching now), set a rung
 * above a fact in body ink, with a green chevron right after: a tap anywhere
 * on the voice opens its chapters, and the chevron says so. Closed, the line
 * also carries the voice's one live verb (Download all, Pause, Resume) at the
 * right edge, over the chapters' verb column, so a voice can be fetched
 * without opening it; open, the header over the chapters has the verbs.
 */
@Composable
private fun ReciterDownloadLine(
    name: String,
    expanded: Boolean,
    fact: String,
    action: String?,
    reconciling: Boolean,
    actionEnabled: Boolean,
    onAction: (String) -> Unit,
) {
    val factStyle = MaterialTheme.typography.labelMedium.lining()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .tightToFactLine(factStyle.lineHeight)
            .fillMaxWidth()
            .heightIn(min = 44.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = fact,
                style = factStyle,
                color = QuranTheme.ink.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            DisclosureChevron(
                expanded = expanded,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
        if (action != null) {
            ActionSlot {
                ActionWord(
                    label = if (reconciling) "…" else action,
                    fetch = chapterActionIsFetch(action),
                    enabled = actionEnabled && !reconciling,
                    onClick = { onAction(action) },
                    modifier = Modifier.semantics { contentDescription = "$action chapters of $name" },
                )
            }
        }
    }
}

@Composable
private fun FactActionRow(
    fact: String,
    action: String?,
    fetch: Boolean,
    enabled: Boolean = true,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    factStyle: TextStyle = MaterialTheme.typography.labelSmall,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .tightToFactLine(factStyle.lineHeight)
            .fillMaxWidth()
            .heightIn(min = 44.dp),
    ) {
        Text(
            text = fact,
            style = factStyle,
            color = QuranTheme.ink.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (action != null) {
            ActionWord(
                label = action,
                fetch = fetch,
                enabled = enabled,
                onClick = onAction,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

/**
 * A fact line keeps its verb's 44 dp touch target but takes only its own line
 * in the layout: the target's spare height is trimmed above and below, so the
 * fact sits straight under its name (as Settings' notes do) and every reciter
 * block has the same height whether or not it carries a verb (#897). The
 * target still extends into the name row above, inside the block's bounds.
 */
private fun Modifier.tightToFactLine(lineHeight: TextUnit): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val line = lineHeight.roundToPx()
    val trim = ((placeable.height - line) / 2).coerceAtLeast(0)
    layout(placeable.width, placeable.height - 2 * trim) {
        placeable.place(0, -trim)
    }
}

@Composable
private fun ChapterHairline(progress: Float?) {
    val gold = LocalQuranAccents.current.gold
    val progressInk = MaterialTheme.colorScheme.onSurface.copy(alpha = ProgressInkAlpha)
    val fill by animateFloatAsState(
        targetValue = progress ?: 0f,
        animationSpec = tween(durationMillis = 240),
        label = "chapter download progress",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(gold.copy(alpha = 0.22f)),
    ) {
        if (progress != null && fill > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fill)
                    .fillMaxHeight()
                    .background(progressInk),
            )
        }
    }
}

@Composable
private fun ConfirmActions(
    confirmLabel: String,
    onKeep: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        ActionWord(
            label = "Keep",
            fetch = true,
            onClick = onKeep,
            modifier = Modifier.padding(end = 16.dp),
        )
        ActionWord(
            label = confirmLabel,
            fetch = false,
            onClick = onConfirm,
        )
    }
}

/** One size for every trailing verb — Download, Resume, Pause, Delete. */
@Composable
private fun ActionWord(
    label: String,
    fetch: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (fetch) {
            MaterialTheme.colorScheme.primary
        } else {
            QuranTheme.ink.body
        },
        maxLines = 1,
        modifier = modifier
            .quietClickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .wrapContentHeight(Alignment.CenterVertically),
    )
}

@Composable
private fun ActionSlot(content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier
            .widthIn(min = ActionSlotWidth)
            .heightIn(min = 44.dp)
            .padding(start = 12.dp),
    ) {
        content()
    }
}

/**
 * The header over a voice's open chapters, in a chapter row's grammar: what
 * of the voice is kept and its size, then what is happening or left, with its
 * verbs (Download all, Pause, Resume, Delete) in the chapters' verb column.
 */
@Composable
private fun ChaptersHeader(
    name: String,
    headline: String,
    detail: String,
    live: Boolean,
    labels: List<String>,
    confirming: Boolean,
    reconciling: Boolean,
    actionEnabled: Boolean,
    onAction: (String) -> Unit,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = RowPad),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyMedium.lining(),
                color = QuranTheme.ink.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall.lining(),
                color = if (live) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = ProgressInkAlpha)
                } else {
                    QuranTheme.ink.muted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ActionSlot {
            ChapterVerbs(
                labels = labels,
                subject = "chapters of $name",
                confirming = confirming,
                reconciling = reconciling,
                actionEnabled = actionEnabled,
                onAction = onAction,
                onKeep = onKeep,
                onDelete = onDelete,
            )
        }
    }
}

/** A chapter-column verb group: the verbs, Keep / Delete, or a settling "…". */
@Composable
private fun ChapterVerbs(
    labels: List<String>,
    subject: String,
    confirming: Boolean,
    reconciling: Boolean,
    actionEnabled: Boolean,
    onAction: (String) -> Unit,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
) {
    if (confirming) {
        ConfirmActions(
            confirmLabel = "Delete",
            onKeep = onKeep,
            onConfirm = onDelete,
        )
    } else if (reconciling) {
        ActionWord(
            label = "…",
            fetch = false,
            enabled = false,
            onClick = {},
        )
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { i, label ->
                ActionWord(
                    label = label,
                    fetch = chapterActionIsFetch(label),
                    enabled = actionEnabled,
                    onClick = { onAction(label) },
                    modifier = Modifier
                        .padding(start = if (i == 0) 0.dp else 16.dp)
                        .semantics { contentDescription = "$label $subject" },
                )
            }
        }
    }
}

@Composable
private fun ChapterRow(
    row: ChapterDownload,
    downloading: Boolean,
    waiting: Boolean,
    paused: Boolean,
    completedAyahs: Int?,
    percent: Int?,
    confirming: Boolean,
    reconciling: Boolean,
    actionEnabled: Boolean,
    onAction: (String) -> Unit,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
) {
    val progressInk = MaterialTheme.colorScheme.onSurface.copy(alpha = ProgressInkAlpha)
    val facts = if (downloading || paused) {
        chapterProgressFactLine(
            completed = completedAyahs ?: 0,
            total = row.ayahCount,
            percent = percent.takeIf { downloading },
        )
    } else {
        chapterFactLine(row, downloading, waiting, paused)
    }
    val action = chapterActionLabel(row, downloading, waiting, paused)
    val alsoDelete = chapterOffersDelete(row, downloading, waiting, paused)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = RowPad),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            // A rung under the voices' names: chapters belong to the voice
            // above them and must not read as more voices.
            Text(
                text = row.surah.nameTransliteration,
                style = MaterialTheme.typography.bodyMedium,
                color = QuranTheme.ink.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = facts,
                style = MaterialTheme.typography.labelSmall,
                color = if (downloading || paused || row.complete) {
                    progressInk
                } else {
                    QuranTheme.ink.muted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ActionSlot {
            ChapterVerbs(
                labels = chapterTrailingLabels(action, alsoDelete),
                subject = row.surah.nameTransliteration,
                confirming = confirming,
                reconciling = reconciling,
                actionEnabled = actionEnabled,
                onAction = onAction,
                onKeep = onKeep,
                onDelete = onDelete,
            )
        }
    }
}

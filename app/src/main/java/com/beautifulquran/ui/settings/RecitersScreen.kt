package com.beautifulquran.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
import com.beautifulquran.playback.chaptersProgressFraction
import com.beautifulquran.playback.chapterActionIsFetch
import com.beautifulquran.playback.chapterActionLabel
import com.beautifulquran.playback.chapterFactLine
import com.beautifulquran.playback.chapterOffersDelete
import com.beautifulquran.playback.chapterProgressFactLine
import com.beautifulquran.playback.chapterProgressFraction
import com.beautifulquran.playback.chapterLineLabels
import com.beautifulquran.playback.deletePrompt
import com.beautifulquran.playback.voiceLineFact
import com.beautifulquran.playback.voiceVerbText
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
                    // Only what the page does not already say: what a star does.
                    LeafIntro("Starred reciters show in the player.")
                    // The storage line is a fact about the page, not more of its
                    // opening sentence: it stands a line's air below it.
                    Spacer(Modifier.height(16.dp))
                    // The page's storage, said as a voice's line is: the fact,
                    // then its verb.
                    val usageStyle = MaterialTheme.typography.bodyMedium.lining()
                    when {
                        !catalogLoaded -> FactVerbsLine(
                            fact = "Downloads",
                            verbs = listOf(LineVerb.Settling),
                            style = usageStyle,
                            factColor = QuranTheme.ink.muted,
                        )
                        pending == Pending.DeleteAll -> FactVerbsLine(
                            fact = "Delete all downloads?",
                            verbs = listOf(
                                LineVerb("Keep", fetch = true) { pending = null },
                                LineVerb("Delete", fetch = false) {
                                    delete(Pending.DeleteAll) {
                                        RecitationDownloads.clearKept(context)
                                        RecitationDownloads.clearListen(context)
                                    }
                                },
                            ),
                            style = usageStyle,
                            factColor = QuranTheme.ink.muted,
                        )
                        else -> FactVerbsLine(
                            fact = formatUsage(usage),
                            verbs = when {
                                deleting == Pending.DeleteAll -> listOf(LineVerb.Settling)
                                usage.total <= 0L -> emptyList()
                                else -> listOf(
                                    LineVerb("Delete all", fetch = false, enabled = deleting == null) {
                                        pending = Pending.DeleteAll
                                    },
                                )
                            },
                            style = usageStyle,
                            factColor = QuranTheme.ink.muted,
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
                    val lineStyle = MaterialTheme.typography.labelMedium.lining()
                    val fold by rememberUpdatedState(toggle)
                    Column {
                        if (index > 0) Spacer(Modifier.height(12.dp))
                        ReciterChoiceRow(
                            reciter = reciter,
                            selected = reciterId == selectedReciterId,
                            onSelect = { onSelect(reciter) },
                            favorite = reciterId in favoriteReciterIds,
                            onToggleFavorite = { onToggleFavorite(reciter) },
                            detail = reciterAudioLine(reciter),
                            portrait = { ReciterPortrait(reciter) },
                            // The right edge is the chevron's alone, on every voice.
                            trailing = { DisclosureChevron(expanded = expanded) },
                            onOpen = toggle,
                            openLabel = if (expanded) "Hide chapters" else "Show chapters",
                        )
                        // Expanded voice details and chapters align to the
                        // portrait's leading edge; the gauge shares that start.
                        Column(
                            Modifier.padding(
                                start = LocalNuqtaParams.current.sizeDp.dp + 16.dp,
                            ),
                        ) {
                            // Closed, a voice is its name, its facts and its gauge.
                            // Opening unrolls what of it is kept, and its verbs, above
                            // the gauge and pushes the gauge down: the line is then
                            // the header its chapters are shelved under.
                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(tween(220), expandFrom = Alignment.Bottom),
                                exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Bottom),
                            ) {
                                // A tap on the line's fact folds the voice, as one
                                // on its name does: the verbs keep their own taps,
                                // and TalkBack hears the name's action only.
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .pointerInput(Unit) { detectTapGestures { fold() } }
                                        .padding(top = 16.dp, bottom = 12.dp),
                                ) {
                                    val subject = "chapters of ${reciter.name}"
                                    when {
                                        pending == Pending.DeleteReciter(reciterId) -> FactVerbsLine(
                                            fact = deletePrompt(reciterRow.bytes),
                                            verbs = listOf(
                                                LineVerb("Keep", fetch = true, description = "Keep $subject") {
                                                    pending = null
                                                },
                                                LineVerb("Delete", fetch = false, description = "Delete $subject") {
                                                    delete(Pending.DeleteReciter(reciterId)) {
                                                        RecitationDownloads.clearReciter(context, reciter)
                                                    }
                                                },
                                            ),
                                            style = lineStyle,
                                            factColor = QuranTheme.ink.muted,
                                        )
                                        else -> FactVerbsLine(
                                            fact = voiceLineFact(reciterRow, liveLabel, voiceLabels),
                                            verbs = if (reconciling) {
                                                listOf(LineVerb.Settling)
                                            } else {
                                                voiceLabels.map { label ->
                                                    LineVerb(
                                                        text = voiceVerbText(
                                                            label = label,
                                                            nothingKept = reciterRow.bytes <= 0L,
                                                            total = reciterRow.chapters.size,
                                                        ),
                                                        fetch = chapterActionIsFetch(label),
                                                        enabled = deleting == null,
                                                        description = "$label $subject",
                                                    ) { onVoiceAction(label) }
                                                }
                                            },
                                            style = lineStyle,
                                            factColor = QuranTheme.ink.body,
                                        )
                                    }
                                }
                            }
                        }
                        DownloadGauge(
                            progress = chaptersProgressFraction(reciterRow),
                            modifier = Modifier.padding(
                                start = LocalNuqtaParams.current.sizeDp.dp + 16.dp,
                            ),
                        )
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
                        // Expanded chapter rows share the portrait's leading edge.
                        Column(
                            Modifier.padding(
                                start = LocalNuqtaParams.current.sizeDp.dp + 16.dp,
                            ),
                        ) {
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
                            DownloadGauge(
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

/** A verb ending a fact line; [Settling] stands in while storage settles. */
private class LineVerb(
    val text: String,
    val fetch: Boolean,
    val enabled: Boolean = true,
    val description: String? = null,
    val onClick: () -> Unit = {},
) {
    companion object {
        val Settling = LineVerb("…", fetch = false, enabled = false)
    }
}

/**
 * One grammar for the page's storage, each voice and each chapter: the fact,
 * then its verbs, each after a " · ", in the fact's own size. Green fetches
 * (Download, Pause, Resume, Keep); ink lets go (Delete). With no fact, the
 * verbs are the whole line ("Download all 114 chapters").
 */
@Composable
private fun FactVerbsLine(
    fact: String?,
    verbs: List<LineVerb>,
    style: TextStyle,
    factColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.tightToFactLine(style.lineHeight),
    ) {
        if (fact != null) {
            Text(
                text = fact,
                style = style,
                color = factColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        verbs.forEachIndexed { i, verb ->
            if (fact != null || i > 0) {
                Text(text = " · ", style = style, color = QuranTheme.ink.muted, maxLines = 1)
            }
            ActionWord(
                label = verb.text,
                fetch = verb.fetch,
                enabled = verb.enabled,
                onClick = verb.onClick,
                style = style,
                modifier = verb.description?.let { d ->
                    Modifier.semantics { contentDescription = d }
                } ?: Modifier,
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

/**
 * A voice's or chapter's gauge: a gold hairline track, filled in ink to the
 * share that is kept, under its line and running to the right edge.
 */
@Composable
private fun DownloadGauge(progress: Float?, modifier: Modifier = Modifier) {
    val gold = LocalQuranAccents.current.gold
    val progressInk = MaterialTheme.colorScheme.onSurface.copy(alpha = ProgressInkAlpha)
    val fill by animateFloatAsState(
        targetValue = progress ?: 0f,
        animationSpec = tween(durationMillis = 240),
        label = "download gauge",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(2.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .align(Alignment.Center)
                .background(gold.copy(alpha = 0.28f)),
        )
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

/** A verb in its line's size: green fetches, ink lets go. */
@Composable
private fun ActionWord(
    label: String,
    fetch: Boolean,
    onClick: () -> Unit,
    style: TextStyle,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        style = style,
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
    val name = row.surah.nameTransliteration
    val lineStyle = MaterialTheme.typography.labelSmall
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
        if (confirming) {
            FactVerbsLine(
                fact = deletePrompt(row.bytes),
                verbs = listOf(
                    LineVerb("Keep", fetch = true, description = "Keep $name", onClick = onKeep),
                    LineVerb("Delete", fetch = false, description = "Delete $name", onClick = onDelete),
                ),
                style = lineStyle,
                factColor = QuranTheme.ink.muted,
            )
        } else {
            FactVerbsLine(
                fact = facts,
                verbs = if (reconciling) {
                    listOf(LineVerb.Settling)
                } else {
                    chapterLineLabels(action, alsoDelete).map { label ->
                        LineVerb(
                            text = label,
                            fetch = chapterActionIsFetch(label),
                            enabled = actionEnabled,
                            description = "$label $name",
                        ) { onAction(label) }
                    }
                },
                style = lineStyle,
                factColor = if (downloading || paused || row.complete) {
                    progressInk
                } else {
                    QuranTheme.ink.muted
                },
            )
        }
    }
}

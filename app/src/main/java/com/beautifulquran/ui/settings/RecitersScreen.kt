package com.beautifulquran.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beautifulquran.QuranApp
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.reciterSourceLine
import com.beautifulquran.data.model.reciterRiwaya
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
import com.beautifulquran.ui.theme.inkBlockWash
import com.beautifulquran.ui.theme.paperSelectHaptic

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

/** Half the gap between two reciters, inside the block each of them washes. */
private val BlockPad = 3.dp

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
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val progress by RecitationDownloads.progress.collectAsStateWithLifecycle()
    var usage by remember { mutableStateOf(RecitationUsage()) }
    var reciterRows by remember { mutableStateOf<List<ReciterDownloads>>(emptyList()) }
    var catalogLoaded by remember { mutableStateOf(false) }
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
        val list = rememberLazyListState()
        val folds = remember(reciters, surahs, density) { ReciterFolds(reciters, surahs.size, list, density) }
        // A new catalogue is on the page a moment before its scan is.
        val visibleRows = if (catalogLoaded && folds.fit(reciterRows)) {
            reciterRows
        } else {
            reciters.map { ReciterDownloads(it, emptyList()) }
        }
        val groups = remember(visibleRows) { reciterGroups(visibleRows) }
        val washInk = MaterialTheme.colorScheme.primary
        LazyColumn(
            state = list,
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
                    // The page's storage: a plain line, then a cross that
                    // clears it all in two taps. Its 48 dp target carries the
                    // air around the line.
                    Spacer(Modifier.height(4.dp))
                    val clearing = pending == Pending.DeleteAll
                    val storageStyle = MaterialTheme.typography.bodyMedium.lining()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        // Both sayings hold their width, so the cross stays
                        // under the finger for its second tap.
                        Box(Modifier.weight(1f, fill = false)) {
                            @Composable
                            fun line(text: String, shown: Boolean) = Text(
                                text = text,
                                style = storageStyle,
                                color = QuranTheme.ink.muted,
                                modifier = if (shown) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
                            )
                            line(if (catalogLoaded) formatUsage(usage) else "Downloads …", shown = !clearing)
                            line(ClearPrompt, shown = clearing)
                        }
                        if (catalogLoaded && usage.total > 0L) {
                            ClearMark(
                                description = if (clearing) ClearPrompt else "Delete all downloads",
                                armed = clearing,
                                enabled = deleting == null,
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
                            )
                        }
                    }
                    // No "All reciters" label: the title already says it.
                    Spacer(Modifier.height(11.dp))
                }
            }
            // One recording: its row, and its chapters while it is open. A
            // style belongs to a reciter whose row stands above it, and hangs
            // [within] that one's fold.
            fun voice(reciterRow: ReciterDownloads, within: FoldPlace? = null) {
                val style = within != null
                val isChosen = reciterRow.reciter.id == selectedReciterId
                val reciterId = reciterRow.reciter.id
                val fold = folds.chapters.getValue(reciterId)
                val expanded = catalogLoaded && fold.open
                // Folding its reciter lifts a style's wash as the reciter's lays.
                val washed = isChosen && within?.fold?.open != false
                val reconciling = isReciterActionSettling(progress, reciterId) ||
                    deleting.affectsReciter(reciterId)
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
                            reciterRow.chapters.filter { ch ->
                                !ch.complete &&
                                    !isChapterReconciling(progress, reciterId, ch.surah.id) &&
                                    !isChapterDownloading(progress, reciterId, ch.surah.id) &&
                                    !isChapterWaiting(progress, reciterId, ch.surah.id) &&
                                    !isChapterPaused(progress, reciterId, ch.surah.id)
                            }.map { it.surah },
                        )
                    }
                }
                val toggle: () -> Unit = {
                    if (catalogLoaded) {
                        pending = null
                        coroutineScope.launch { fold.toggle() }
                    }
                }
                val voiceCanLetGo = !busy && (paused || reciterRow.bytes > 0L)
                val voiceEnabled = deleting == null && !reconciling
                val onVoiceDelete: () -> Unit = {
                    delete(Pending.DeleteReciter(reciterId)) {
                        RecitationDownloads.clearReciter(context, reciterRow.reciter)
                    }
                }
                if (within != null) {
                    val reciter = reciterRow.reciter
                    val spoken = "${reciter.name}, ${reciter.style}"
                    item(key = "reciter-$reciterId") {
                            val armed = pending == Pending.DeleteReciter(reciterId)
                            Box(
                                Modifier
                                    .inkBlockWash(washed, washInk, pageMargin, ruleTop = true) {
                                        fold.edge() == 0 || within.atEdge()
                                    }
                                    .unfolds(within)
                                    .padding(vertical = 2.dp),
                            ) {
                                ReciterChoiceRow(
                                    reciter = reciter,
                                    kind = ReciterRowKind.Style,
                                    title = AnnotatedString(reciter.style),
                                    spokenName = spoken,
                                    selected = reciterId == selectedReciterId,
                                    onSelect = { onSelect(reciter) },
                                    favorite = reciterId in favoriteReciterIds,
                                    onToggleFavorite = { onToggleFavorite(reciter) },
                                    detail = AnnotatedString(
                                        when {
                                            armed -> deletePrompt(reciterRow.bytes)
                                            liveLabel.isNotEmpty() -> liveLabel
                                            else -> listOfNotNull(
                                                reciterRiwaya(reciter),
                                                reciterDownloadLabel(reciterRow).takeIf { reciterRow.bytes > 0L },
                                                reciterSourceLine(reciter),
                                            ).joinToString(" · ")
                                        },
                                    ),
                                    // The reciter's portrait stands above, so a
                                    // style leads with the ring that fetches it.
                                    portrait = {
                                        DownloadWheel(
                                            subject = "all chapters of $spoken",
                                            share = voiceShare,
                                            action = voiceAction,
                                            prompt = deletePrompt(reciterRow.bytes).takeIf { armed },
                                            canLetGo = voiceCanLetGo,
                                            enabled = voiceEnabled,
                                            onAction = onVoiceAction,
                                            onArm = { pending = Pending.DeleteReciter(reciterId) },
                                            onDelete = onVoiceDelete,
                                        )
                                    },
                                    note = voiceKeptFact(reciterRow),
                                    pageMargin = pageMargin,
                                    trailing = { DisclosureChevron(expanded = expanded) },
                                    onOpen = toggle,
                                    openLabel = if (expanded) "Hide chapters" else "Show chapters",
                                )
                            }
                    }
                } else {
                    item(key = "reciter-$reciterId") {
                        val reciter = reciterRow.reciter
                        Column(
                            Modifier
                                .inkBlockWash(washed, washInk, pageMargin, ruleTop = true) { fold.edge() == 0 }
                                .padding(vertical = BlockPad),
                        ) {
                            ReciterChoiceRow(
                                reciter = reciter,
                                selected = reciterId == selectedReciterId,
                                onSelect = { onSelect(reciter) },
                                favorite = reciterId in favoriteReciterIds,
                                onToggleFavorite = { onToggleFavorite(reciter) },
                                detail = AnnotatedString(reciterVoiceLine(reciter)),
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
                        }
                    }
                    // Closed, a voice is its name, its facts and its ring. The
                    // first row to unfold is the one for all its chapters.
                    if (catalogLoaded && fold.present) {
                        item(key = "chapters-$reciterId") {
                            val place = FoldPlace(fold, 0)
                            Column(
                                Modifier
                                    .inkBlockWash(washed, washInk, pageMargin, ruleTop = false) { place.atEdge() }
                                    .unfolds(place)
                                    .padding(top = 8.dp),
                            ) {
                                DownloadRow(
                                    name = "All chapters",
                                    subject = "all chapters of ${reciterRow.reciter.name}",
                                    fact = liveLabel.ifEmpty {
                                        "${reciterDownloadLabel(reciterRow)} · ${reciterSourceLine(reciterRow.reciter)}"
                                    },
                                    kept = reciterRow.bytes > 0L,
                                    share = voiceShare,
                                    action = voiceAction,
                                    prompt = deletePrompt(reciterRow.bytes)
                                        .takeIf { pending == Pending.DeleteReciter(reciterId) },
                                    canLetGo = voiceCanLetGo,
                                    enabled = voiceEnabled,
                                    onAction = onVoiceAction,
                                    onArm = { pending = Pending.DeleteReciter(reciterId) },
                                    onDelete = onVoiceDelete,
                                )
                                TotalsRule()
                            }
                        }
                    }
                }
                if (catalogLoaded && fold.present) {
                    itemsIndexed(
                        // On the move, only as many as the screen can hold.
                        items = if (fold.moving || within?.fold?.moving == true) {
                            reciterRow.chapters.take(folds.screenful())
                        } else {
                            reciterRow.chapters
                        },
                        key = { _, row -> "chapter-$reciterId-${row.surah.id}" },
                    ) { i, row ->
                        val place = remember(fold, within?.fold) {
                            FoldPlace(fold, if (style) i else i + 1, within)
                        }
                        // Written only as the paper's edge comes to it, so the
                        // first frame does not have a whole screen to compose.
                        val near by remember(place) {
                            derivedStateOf { !place.moving || place.left() > -folds.ahead }
                        }
                        if (!near) return@itemsIndexed
                        val last = i == reciterRow.chapters.lastIndex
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
                        Column(
                            Modifier
                                .inkBlockWash(washed, washInk, pageMargin, ruleTop = false) {
                                    last || place.atEdge()
                                }
                                .unfolds(place)
                                .padding(bottom = if (last) BlockPad else 0.dp),
                        ) {
                            // A style's own row is its total, as All chapters is
                            // a lone voice's.
                            if (style && i == 0) TotalsRule()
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
            }
            groups.forEach { group ->
                if (!group.several) {
                    voice(group.voices.single())
                    return@forEach
                }
                val groupFold = folds.styles.getValue(group.name)
                val open = groupFold.open
                val ids = group.voices.map { it.reciter.id }
                val chosen = group.voices.map { it.reciter }.firstOrNull { it.id == selectedReciterId }
                // One thing on the page is chosen, and one thing is washed: the
                // style itself while it can be seen, the reciter while folded.
                val standsForChosen = chosen != null && !open
                val fold: () -> Unit = {
                    pending = null
                    coroutineScope.launch { groupFold.toggle() }
                }
                // Choosing the reciter chooses one of the styles and unfolds
                // them, so the other is one tap away. With one of them already
                // chosen there is nothing to choose, and the row just folds.
                val choose: () -> Unit = {
                    if (chosen == null) {
                        view.paperSelectHaptic()
                        onSelect(group.styleToChoose(favoriteReciterIds))
                        if (!open) fold()
                    } else {
                        fold()
                    }
                }
                item(key = "group-${group.name}") {
                    val together = group.together
                    Box(
                        Modifier
                            .inkBlockWash(standsForChosen, washInk, pageMargin, ruleTop = true) { true }
                            .padding(vertical = BlockPad),
                    ) {
                        ReciterChoiceRow(
                            reciter = group.voices.first().reciter,
                            kind = ReciterRowKind.Group,
                            selected = standsForChosen,
                            onSelect = choose,
                            favorite = !open && ids.any { it in favoriteReciterIds },
                            detail = groupDetail(group, chosen.takeIf { standsForChosen }),
                            portrait = {
                                ReciterPortrait(
                                    group.voices.first().reciter,
                                    kept = chaptersProgressFraction(together) ?: 0f,
                                )
                            },
                            note = listOfNotNull(
                                chosen?.let { "${it.style} chosen" },
                                voiceKeptFact(together),
                            ).joinToString().ifEmpty { null },
                            pageMargin = pageMargin,
                            trailing = { DisclosureChevron(expanded = open) },
                            onOpen = fold,
                            openLabel = if (open) "Hide styles" else "Show styles",
                        )
                    }
                }
                if (groupFold.present) {
                    // The first style's band stays off the portrait's ring.
                    item(key = "styles-${group.name}") {
                        Spacer(Modifier.unfolds(FoldPlace(groupFold, 0)).height(4.dp))
                    }
                    group.voices.forEachIndexed { i, one -> voice(one, FoldPlace(groupFold, i + 1)) }
                }
            }
            item(key = "reciters-foot") { Spacer(Modifier.height(48.dp)) }
        }
    }
}

/** Every fold on the page: each voice's chapters, and each reciter's styles. */
private class ReciterFolds(
    reciters: List<Reciter>,
    private val chapterCount: Int,
    private val list: LazyListState,
    density: Density,
) {
    private val guess = with(density) { 54.dp.roundToPx() }
    private val soft = with(density) { 84.dp.roundToPx() }

    /** How far past the edge rows are made ready. */
    val ahead = guess * 2

    // Unobserved: this is asked while the list is being laid out, and answers
    // with how it last stood.
    private fun roomUnder(head: String): Int = Snapshot.withoutReadObservation {
        val info = list.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == head }
        // A row more than shows, so rows joining past the edge are never seen.
        info.viewportEndOffset - (item?.let { it.offset + it.size } ?: 0) + guess
    }

    /** Rows enough to fill the screen whatever they measure. */
    fun screenful(): Int = Snapshot.withoutReadObservation {
        list.layoutInfo.viewportSize.height / (guess * 3 / 4) + 3
    }

    // A lone voice's fold starts with the row for all its chapters.
    private val several = reciterGroups(reciters.map { ReciterDownloads(it, emptyList()) })
        .filter { it.several }
        .associate { group -> group.name to group.voices.map { it.reciter } }
    val chapters: Map<Int, PaperFold> = reciters.associate { reciter ->
        val rows = if (reciter.name in several) chapterCount else chapterCount + 1
        reciter.id to PaperFold(rows, guess, soft) { roomUnder("reciter-${reciter.id}") }
    }

    // Row 0 is the air above the first style.
    val styles: Map<String, PaperFold> = several.mapValues { (name, voices) ->
        PaperFold(
            rows = voices.size + 1,
            guess = guess,
            soft = soft,
            inner = listOf(null) + voices.map { chapters.getValue(it.id) },
        ) { roomUnder("group-$name") }
    }

    fun fit(rows: List<ReciterDownloads>): Boolean =
        rows.size == chapters.size && rows.all { it.reciter.id in chapters && it.chapters.size == chapterCount }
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
        DownloadWheel(subject, share, action, prompt, canLetGo, enabled, onAction, onArm, onDelete)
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

/**
 * The rule between a total and the chapters it totals, as in a ledger. Page ink,
 * and only between the margins: a green line out to the sheet's edges is the
 * chosen block's.
 */
@Composable
private fun TotalsRule() {
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = TotalsRuleAlpha)
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(9.dp)
            .drawBehind {
                val weight = 0.75.dp.toPx()
                drawRect(ink, Offset(0f, (size.height - weight) / 2f), Size(size.width, weight))
            },
    )
}

private const val TotalsRuleAlpha = 0.2f

/** A recording's or a chapter's ring, wired for the two taps that delete. */
@Composable
private fun DownloadWheel(
    subject: String,
    share: Float,
    action: String,
    prompt: String?,
    canLetGo: Boolean,
    enabled: Boolean,
    onAction: (String) -> Unit,
    onArm: () -> Unit,
    onDelete: () -> Unit,
) {
    val armed = prompt != null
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
}

/** A folded group's facts, with the style in use picked out in darker ink. */
@Composable
private fun groupDetail(group: ReciterGroup, chosen: Reciter?): AnnotatedString {
    val line = reciterGroupLine(group.voices.map { it.reciter })
    val at = chosen?.let { line.indexOf(it.style) } ?: -1
    if (at < 0) return AnnotatedString(line)
    val ink = MaterialTheme.colorScheme.onSurface
    return AnnotatedString(
        line,
        listOf(AnnotatedString.Range(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold), at, at + chosen!!.style.length)),
    )
}

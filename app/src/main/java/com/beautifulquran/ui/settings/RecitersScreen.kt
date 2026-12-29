package com.beautifulquran.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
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
import com.beautifulquran.ui.theme.RowChoiceMs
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

/** How long a red bin waits for the tap that deletes. */
private const val ArmedMs = 4_000L
private const val ClearPrompt = "Tap again to delete everything"

/** Settings SelectRow rhythm — name + note, no forced cell height. */
private val RowPad = 8.dp

/** Half the gap between two reciters, inside the block each of them washes. */
private val BlockPad = 3.dp

/** How far the line over the styles sits up into the air under the reciter's row,
 * so that it is as close to the one as to the others. */
private val LabelLift = 8.dp

/** What a reciter's wash shows of itself below the last of their styles. */
private val GroupFoot = 10.dp

/**
 * Every voice, and what of each is on this device: choose a reciter, star the
 * ones Settings keeps, and fetch or let go of their chapters — per reciter,
 * per chapter, or all at once (#952). Each voice names its style, audio
 * quality and source. Nothing here is a word to press: every download is a ring
 * ([KeptWheel]), and a kept one's bin asks in red before it deletes.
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

    // A red bin left alone goes back to what it was, so a stray tap minutes later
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
        var page by remember { mutableStateOf<LayoutCoordinates?>(null) }
        LazyColumn(
            state = list,
            modifier = Modifier
                .fillMaxSize()
                .verticalFadingEdges(
                    color = MaterialTheme.colorScheme.background,
                    top = 20.dp,
                    bottom = 40.dp,
                )
                .onPlaced { page = it }
                .drawBehind {
                    val sheet = page?.takeIf { it.isAttached } ?: return@drawBehind
                    clipRect { folds.rings.values.forEach { with(it) { draw(sheet) } } }
                },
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
                    // The page's storage: a plain line, then a bin that
                    // clears it all, once it has asked in red. Its 48 dp
                    // target carries the air around the line.
                    Spacer(Modifier.height(4.dp))
                    val clearing = pending == Pending.DeleteAll
                    val storageStyle = MaterialTheme.typography.bodyMedium.lining()
                    val clearAll = {
                        delete(Pending.DeleteAll) {
                            RecitationDownloads.clearKept(context)
                            RecitationDownloads.clearListen(context)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        // Both sayings hold their width, so the bin stays
                        // under the finger for its second tap.
                        Box(
                            Modifier
                                .weight(1f, fill = false)
                                .pressedToo(clearing, clearAll),
                        ) {
                            @Composable
                            fun line(text: String, shown: Boolean) = Text(
                                text = text,
                                style = storageStyle,
                                color = if (clearing) lettingGoInk() else QuranTheme.ink.muted,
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
                                    if (clearing) clearAll() else pending = Pending.DeleteAll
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
            // [within] that one's fold and, when it is the chosen reciter's
            // ([held]), inside that one's wash. [onPicked] follows its choosing.
            fun voice(
                reciterRow: ReciterDownloads,
                within: FoldPlace? = null,
                held: Boolean = false,
                onPicked: () -> Unit = {},
            ) {
                val style = within != null
                val isChosen = reciterRow.reciter.id == selectedReciterId
                val reciterId = reciterRow.reciter.id
                val fold = folds.chapters.getValue(reciterId)
                val rings = folds.rings.getValue(reciterRow.reciter.name)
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
                        // A style's wheel stays in its row; only a reciter's come out from under the portrait.
                        coroutineScope.launch { if (style) fold.toggle() else rings.toggle() }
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
                                    .inkBlockWash(held, washInk, pageMargin, ruleTop = false) { within.atEdge() }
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
                                    onSelect = {
                                        onSelect(reciter)
                                        onPicked()
                                    },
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
                                    onDetail = onVoiceDelete.takeIf { armed },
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
                                            ringEnd = rings.foot(reciterId),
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
                                    ReciterPortrait(
                                        reciter,
                                        kept = voiceShare,
                                        chosen = isChosen,
                                        ringEnd = rings.head,
                                    )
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
                                    ringEnd = rings.foot(reciterId),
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
                                .inkBlockWash(held, washInk, pageMargin, ruleTop = false) { place.atOuterEdge() }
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
                val rings = folds.rings.getValue(group.name)
                val open = groupFold.open
                val ids = group.voices.map { it.reciter.id }
                val chosen = group.voices.map { it.reciter }.firstOrNull { it.id == selectedReciterId }
                // The reciter's wash holds everything under them, and the style
                // in use lies inside it, washed once more.
                // Only the row that names the style in use carries its play mark:
                // the style's own while it can be seen, the reciter's while folded.
                val standsForChosen = chosen != null && !open
                val fold: () -> Unit = {
                    pending = null
                    coroutineScope.launch { rings.toggle() }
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
                            .inkBlockWash(chosen != null, washInk, pageMargin, ruleTop = true) { groupFold.edge() == 0 }
                            .padding(vertical = BlockPad),
                    ) {
                        ReciterChoiceRow(
                            reciter = group.voices.first().reciter,
                            kind = ReciterRowKind.Group,
                            selected = chosen != null,
                            plays = standsForChosen,
                            onSelect = choose,
                            favorite = !open && ids.any { it in favoriteReciterIds },
                            detail = groupDetail(group, chosen.takeIf { standsForChosen }),
                            playsAt = chosen?.let(group::placeOf)?.first ?: 0,
                            portrait = {
                                ReciterPortrait(
                                    group.voices.first().reciter,
                                    kept = chaptersProgressFraction(together) ?: 0f,
                                    chosen = chosen != null,
                                    ringEnd = rings.head,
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
                    // Says the rows under it are choices, not more reciters.
                    item(key = "styles-${group.name}") {
                        val place = FoldPlace(groupFold, 0)
                        Text(
                            text = "Pick recitation style",
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = FontStyle.Italic,
                            color = QuranTheme.ink.muted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .inkBlockWash(chosen != null, washInk, pageMargin, ruleTop = false) { place.atEdge() }
                                .unfolds(place, lift = LabelLift)
                                .padding(start = (ReciterPortraitSizeDp + ReciterPortraitGapDp).dp, bottom = 4.dp),
                        )
                    }
                    group.voices.forEachIndexed { i, one -> 
                        voice(one, FoldPlace(groupFold, i + 1), held = chosen != null) {
                            // Picked, so the question is answered: once the band
                            // has landed on the style, the styles fold away.
                            pending = null
                            coroutineScope.launch {
                                delay(RowChoiceMs.toLong())
                                if (!groupFold.open) return@launch
                                folds.showHead(group, i)
                                if (groupFold.open) rings.toggle()
                            }
                        }
                    }
                    // The reciter's wash runs on past the last style, so that one
                    // chosen lies inside it like any other.
                    item(key = "styles-foot-${group.name}") {
                        Spacer(
                            Modifier
                                .fillMaxWidth()
                                .inkBlockWash(chosen != null, washInk, pageMargin, ruleTop = false) { true }
                                .unfolds(FoldPlace(groupFold, group.voices.size + 1))
                                .height(GroupFoot),
                        )
                    }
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

    // Row 0 is the line that says they are choices, the last one the foot.
    val styles: Map<String, PaperFold> = several.mapValues { (name, voices) ->
        PaperFold(
            rows = voices.size + 2,
            guess = guess,
            soft = soft,
            inner = listOf(null) + voices.map { chapters.getValue(it.id) },
        ) { roomUnder("group-$name") }
    }

    /** By reciter: the portrait's ring, and the wheels that come out from under it. */
    val rings: Map<String, RingCarry> = reciters.groupBy { it.name }.mapValues { (name, voices) ->
        RingCarry(styles[name] ?: chapters.getValue(voices.single().id), voices.map { it.id })
    }

    /**
     * Brings the head of [group] back when a style picked under it, its [place]th,
     * was reached by scrolling past another's chapters: the styles fold up into
     * their head, and without it the list would be left wherever its rows ran out.
     */
    suspend fun showHead(group: ReciterGroup, place: Int) {
        val style = "reciter-${group.voices[place].reciter.id}"
        val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == style }?.index ?: return
        // Over the style: the styles before it with their open chapters, the
        // line that says they are choices, then the head.
        val over = group.voices.take(place).sumOf {
            1 + if (chapters.getValue(it.reciter.id).present) chapterCount else 0
        }
        val head = at - over - 2
        val first = list.firstVisibleItemIndex
        if (head < first || (head == first && list.firstVisibleItemScrollOffset > 0)) {
            list.animateScrollToItem(head, -soft / 3)
        }
    }

    fun fit(rows: List<ReciterDownloads>): Boolean =
        rows.size == chapters.size && rows.all { it.reciter.id in chapters && it.chapters.size == chapterCount }
}

/**
 * One thing to keep, all of a voice's chapters or a single one: its ring, which
 * is the whole control, then its name over its facts. The words are only ever
 * read, until they ask: a whole one's tap, or a hold on any other with something
 * to let go, turns the bin red and the facts into the [prompt], and the next tap
 * on either deletes.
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
    /** What the next tap will let go, while the bin is red. */
    prompt: String?,
    canLetGo: Boolean,
    enabled: Boolean,
    onAction: (String) -> Unit,
    onArm: () -> Unit,
    onDelete: () -> Unit,
    ringEnd: RingCarry.End? = null,
) {
    val armed = prompt != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Under the portrait and its ring, a smaller one of its own.
        DownloadWheel(subject, share, action, prompt, canLetGo, enabled, onAction, onArm, onDelete, ringEnd)
        Spacer(Modifier.width(ReciterPortraitGapDp.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pressedToo(armed && enabled, onDelete)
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
                color = when {
                    armed -> lettingGoInk()
                    kept -> MaterialTheme.colorScheme.onSurface.copy(alpha = KeptInkAlpha)
                    else -> QuranTheme.ink.muted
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

/** Red words that say what a tap does take the tap as well; TalkBack has the bin. */
private fun Modifier.pressedToo(asking: Boolean, onDelete: () -> Unit): Modifier =
    if (asking) pointerInput(Unit) { detectTapGestures { onDelete() } } else this

/** A recording's or a chapter's ring, whose bin asks before it deletes. */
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
    ringEnd: RingCarry.End? = null,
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
        ringEnd = ringEnd,
    )
}

/** A folded group's facts, with the style in use picked out in darker ink. */
@Composable
private fun groupDetail(group: ReciterGroup, chosen: Reciter?): AnnotatedString {
    val line = reciterGroupLine(group.voices.map { it.reciter })
    val place = chosen?.let(group::placeOf) ?: return AnnotatedString(line)
    val ink = MaterialTheme.colorScheme.onSurface
    return AnnotatedString(
        line,
        listOf(AnnotatedString.Range(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold), place.first, place.last + 1)),
    )
}

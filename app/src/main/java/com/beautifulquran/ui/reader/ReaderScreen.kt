package com.beautifulquran.ui.reader

import android.app.Activity
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beautifulquran.DevProfiling
import com.beautifulquran.QuranApp
import com.beautifulquran.data.tafsirsOf
import com.beautifulquran.data.AyahSelectorSide
import com.beautifulquran.data.EnglishLeafText
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.RuntimeCachePhase
import com.beautifulquran.data.VerseNumberScript
import com.beautifulquran.data.model.Surah
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.BASMALAH_PLAYLIST_AYAH
import com.beautifulquran.domain.EnglishVerseAlignments
import com.beautifulquran.domain.MushafToken
import com.beautifulquran.domain.englishSeekWordPosition
import com.beautifulquran.domain.mushafFontPreloadPages
import com.beautifulquran.ui.reader.MushafQcfFonts
import com.beautifulquran.ui.reader.focus.FocusEngine
import com.beautifulquran.ui.reader.focus.rememberReaderFocusController
import com.beautifulquran.ui.share.ShareRibbon
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.cachedAlpha
import com.beautifulquran.ui.theme.FloatingPaperControl
import com.beautifulquran.ui.theme.InkRevealOverlay
import com.beautifulquran.ui.theme.IslamicReturnToAyahButton
import com.beautifulquran.ui.theme.LocalGildingTilt
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.LocalQuranInk
import com.beautifulquran.ui.theme.LocalScrollArabicType
import com.beautifulquran.ui.theme.LocalThemeMode
import com.beautifulquran.ui.theme.LocalQuranTypePalette
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.ReturnArrowHeading
import com.beautifulquran.ui.theme.absorbPointerEvents
import com.beautifulquran.ui.theme.bookCacheSuffix
import com.beautifulquran.ui.theme.contextualGuideProgressiveBlur
import com.beautifulquran.ui.theme.contrastingOverlayAccents
import com.beautifulquran.ui.theme.contrastingOverlayColorScheme
import com.beautifulquran.ui.theme.contrastingOverlayInk
import com.beautifulquran.ui.theme.lightink.LightInk
import com.beautifulquran.ui.theme.paperToggleHaptic
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.verticalFadingEdges
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Paused highlight polling is 250 ms; leave one scheduling beat for a fresh sample. */
private const val HELD_WORD_REFRESH_MS = 300L

/**
 * How long a chapter takes to settle onto the paper when it first opens.
 *
 * The old 220ms, coming straight off a progress wheel, read as the page
 * appearing from nowhere rather than as ink arriving on paper.
 */
private const val ReaderEntranceFadeMs = 450

/** A verse the list rests on this long is remembered as where its chapter was left. */
private const val CHAPTER_PLACE_SETTLE_MS = 400L

/** One-shot request to reveal a held word after opening or foreground resume. */
private data class WordFocusRequest(
    val generation: Int,
    val ayah: Int,
    val wordPosition: Int,
    val activation: Long,
) {
    fun matches(word: ActiveWord?): Boolean =
        word?.ayah == ayah &&
            word.wordPosition == wordPosition &&
            word.activation == activation
}

/** Flying next-chapter opening while it slides from footer → header slot. */
private data class FlyingChapterHeader(
    val surah: Surah,
    val startYInRoot: Float,
    val endYInRoot: Float,
    /**
     * List translation already applied by rubber-band overscroll at release.
     * The fly continues from this lift so the page never snaps back down.
     */
    val startLiftPx: Float,
)

private sealed interface LazyItem {
    val key: String
    data object Header : LazyItem {
        override val key = "header"
    }
    /** Chapter-opening basmalah calligraphy — its own focusable list item
     *  above ayah 1 (playlist sentinel [BASMALAH_PLAYLIST_AYAH]). */
    data object Basmalah : LazyItem {
        override val key = "basmalah"
    }
    data class AyahItem(val ayahIndex: Int) : LazyItem {
        override val key = "ayah_$ayahIndex"
    }
    data class PageDivider(val page: Int) : LazyItem {
        override val key = "page_$page"
    }
    /** End-of-chapter invitation to the next surah (absent on 114). */
    data object NextChapter : LazyItem {
        override val key = "next_chapter"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    surahId: Int,
    startAyah: Int?,
    /** True when [startAyah] is the verse this chapter was last left on rather
     *  than one asked for, so the reader offers "Back to start" (ChapterPlace). */
    startAyahRestored: Boolean = false,
    /** True when the open asks for the recitation rather than for [startAyah]
     *  itself (the play bar, Continue), so the page goes with the voice. */
    startFollowsVoice: Boolean = false,
    /** True when [startAyah] came from an autoplay intent, not a bare focus selection. */
    startPlaybackRequested: Boolean = false,
    /** Positive = word hit; zero = translator-only [startSearchText] hit. */
    startWordPosition: Int? = null,
    /** Every timed word grounded by the selected search result. */
    startWordPositions: List<Int> = emptyList(),
    startSearchText: String? = null,
    /** True only after the reader sheet has finished turning into view. */
    readerSheetSettled: () -> Boolean = { true },
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    /**
     * The chapter autoplay is handing on to, or 0. The reader answers with
     * [onChapterHandOffClaimed] when it runs the NEXT-footer transition itself,
     * or [onChapterHandOffDeclined] when it cannot (the caller then just loads).
     */
    chapterHandOffNext: Int = 0,
    onChapterHandOffClaimed: () -> Unit = {},
    onChapterHandOffDeclined: (nextId: Int) -> Unit = {},
    /** Opens the following chapter from the end-of-chapter footer. */
    onOpenNextChapter: (surahId: Int) -> Unit = {},
    /** Opens the previous chapter from a top-of-chapter overscroll pull. */
    onOpenPreviousChapter: (surahId: Int) -> Unit = {},
    /**
     * The pill back to the voice ([BackToPlaying]): reopens the playing chapter
     * at the playing verse. Playback itself is left alone.
     */
    onReturnToPlaying: (surahId: Int, ayah: Int) -> Unit = { _, _ -> },
    onAyahSelectorExpandedChange: (Boolean) -> Unit = {},
    /** Bumped by the root when a tap lands on dim it owns (the pinned player bar). */
    ayahWheelDismissSignal: Int = 0,
    /** Reports whether a verse annotation editor is open, so the paper stack
     *  can hold its page turn while the reader is writing. */
    onEditingAnnotationChange: (Boolean) -> Unit = {},
    /** Opens the Root Word Viewer (default word long-press). In developer mode
     *  MainActivity may intercept this into a chooser that can also open the
     *  Timings Lab. See docs/ROOT_VIEWER.md. */
    onOpenRootViewer: (surahId: Int, ayah: Int, wordPosition: Int) -> Unit = { _, _, _ -> },
    /** Fired on the first hand scroll/drag while a concordance "Back to"
     *  line is showing — MainActivity owns the floating line and its timer. */
    onRootReturnUserMoved: () -> Unit = {},
    /** True while a concordance "Back to" line is showing above the stack
     *  (hides the return-to-ayah ornament so the two never compete). */
    rootReturnVisible: Boolean = false,
    /** True while an ink-bleed overlay (Root Viewer / Timings Lab / chooser)
     *  is riding over this reader, so the status bar stays visible under its
     *  header. */
    keepStatusBarVisible: Boolean = false,
    /** Reports reader-owned ink surfaces to the paper stack so a horizontal
     * page turn cannot begin while the surface is entering, open, or closing. */
    onInkOverlayVisibilityChange: (Boolean) -> Unit = {},
    /** Gather mode — ordered verse selection for text share (docs/SHARE.md). */
    gathering: Boolean = false,
    /** 1-based ordinal for a gathered verse, or null when not selected. */
    gatherOrdinal: (surahId: Int, ayah: Int) -> Int? = { _, _ -> null },
    onToggleGatheredAyah: (surahId: Int, ayah: Int) -> Unit = { _, _ -> },
    shareCount: Int = 0,
    preparingShareText: Boolean = false,
    preparingShareImage: Boolean = false,
    shareError: String? = null,
    onShareMarkTap: (surahId: Int, ayah: Int) -> Unit = { _, _ -> },
    /** More's Share verses: gather, with nothing chosen yet. */
    onStartGather: () -> Unit = {},
    onShareCancel: () -> Unit = {},
    onShareText: () -> Unit = {},
    onShareImage: () -> Unit = {},
    /** True while the gather bar is on the page, its slide away included. */
    onGatherBarChange: (Boolean) -> Unit = {},
    /**
     * Hosts the chapter bar alongside this sheet. Home covers it until a
     * playback session exists; then it stays above Home through the turn.
     */
    playbackHost: PinnedPlaybackHost? = null,
    playbackPinned: Boolean = false,
    /**
     * Full measured height of the pinned bar, including the navigation
     * inset and the return pill while that pill is open. Read from the
     * bottom bar only. The spacer uses this height as-is and must not add
     * its own navigation padding.
     */
    playbackBarBodyHeight: () -> Dp = { ChapterPlaybackBodyHeight },
) {
    // One hold for the whole reader: only one finger can hold a mark.
    val markHoldHost = rememberMarkHoldHost()
    LaunchedEffect(surahId) { viewModel.load(surahId) }
    // The glow themes' word light, ready before the first word is said.
    val lit = lightInkOn(LocalQuranAccents.current.glintInk) != null
    LaunchedEffect(lit) { if (lit) LightInk.prime() }
    DisposableEffect(onAyahSelectorExpandedChange) {
        onDispose { onAyahSelectorExpandedChange(false) }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    // Deliberately NOT delegated: the value is only read inside individual
    // list items (via derivedStateOf), so a word change recomposes exactly
    // one ayah block — never the whole screen.
    val activeWordState = viewModel.activeWord.collectAsStateWithLifecycle()
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    val bookTypeface = settings.activeBookTypeface
    val typePalette = LocalQuranTypePalette.current
    // Snapshot the shared Continue / green-ribbon target for this visit. A
    // deliberate pause moves this local marker and persists the same target.
    var parkedPlace by remember(surahId) {
        mutableStateOf(
            viewModel.settings.settings.value.let { saved ->
                readingPlace(saved.lastSurah, saved.lastAyah)
            },
        )
    }
    var placeUnfurlTarget by remember(surahId) { mutableStateOf<ReadingPlace?>(null) }
    // "Back to start": the chapter the offer was made for while it stands, or
    // null once it has gone (timed out, scrolled, turned, dismissed, taken).
    var backToStartSurah by remember { mutableStateOf<Int?>(null) }
    var backToStartConsidered by remember { mutableStateOf(false) }
    // "Scroll back": where the list stood when the bar's chapter name took the
    // reader to the top, or null once the offer has gone (timed out, scrolled,
    // jumped, taken).
    var scrollBack by remember { mutableStateOf<ScrollBackPlace?>(null) }
    // The glide to the top / back down / to the start under way, so a finger
    // put down on the page can stop it where it is.
    val listGlide = remember { arrayOfNulls<Job>(1) }
    var placeUnfurlToken by remember(surahId) { mutableIntStateOf(0) }
    val mushafUi by viewModel.mushaf.collectAsStateWithLifecycle()
    val mushafMode = settings.readingLayout == ReadingLayout.MUSHAF
    // The English leaf sets a straddling verse whole on the page it begins on,
    // so every "which leaf is the voice on" answer is the verse's opening leaf
    // rather than the word's own. See MushafCatalog.readingPageOf.
    val mushafWholeVerses = mushafMode && settings.readingMode == ReadingMode.ENGLISH_ONLY
    val quranApp = LocalContext.current.applicationContext as QuranApp
    // A missing gloss is "still loading" only while QF content sync runs;
    // offline, failed or empty glosses must not shimmer forever.
    val contentSyncing = remember(quranApp) {
        quranApp.runtimeMushaf?.let { cache ->
            cache.diagnostics.map { cache.status().phase == RuntimeCachePhase.REFRESHING }.distinctUntilChanged()
        } ?: flowOf(false)
    }.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(mushafMode) {
        if (mushafMode) {
            viewModel.ensureMushaf(settings.englishLeafText)
            // Entering the leaf with no book asks for one fill attempt. The
            // bounded retry stops after minutes; without this kick an empty
            // book reached outside cold start would sit silent forever. Warm
            // caches skip: their book builds from retained rows.
            if (mushafUi?.catalog?.isEmpty() != false) {
                quranApp.runtimeMushaf?.let { cache ->
                    if (cache.status().phase != RuntimeCachePhase.FRESH) {
                        cache.refreshForEmptyBook()
                    }
                }
            }
        }
    }
    // The English book is paginated by *measuring* each leaf, which cannot be
    // done until the leaf has a size. So the book opens on the character
    // estimate and is repaginated once the leaf reports its well and measure —
    // and again whenever those change, the way an ebook repaginates on a turn
    // of the phone. See EnglishLeafRuler.
    val mushafLeafMetrics = remember { mutableStateOf<FloatArray?>(null) }
    val rulerDensity = LocalDensity.current
    // Its own measurer (rememberTextMeasurer makes a fresh instance per call
    // site): the ruler lays out a thousand leaves off the main thread and must
    // not share a cache with the one the leaves are drawn from.
    val rulerMeasurer = rememberTextMeasurer()
    val rulerWindow = LocalWindowInfo.current.containerSize
    val leafMetrics = mushafLeafMetrics.value
    val inkLabOpen = playbackHost?.inkLabOpen == true
    val leafMetricsFromOpenInkLab = remember { mutableStateOf(false) }
    LaunchedEffect(
        mushafMode,
        leafMetrics,
        inkLabOpen,
        leafMetricsFromOpenInkLab.value,
        settings.englishLeafText,
        settings.verseNumberScript,
        bookTypeface,
        typePalette.bookCacheSuffix,
    ) {
        if (settings.developerModeEnabled) delay(250)
        val well = leafMetrics?.getOrNull(0) ?: return@LaunchedEffect
        val measure = leafMetrics.getOrNull(1) ?: return@LaunchedEffect
        if (!mushafMode || well <= 0f || measure <= 0f) return@LaunchedEffect
        // Remembered so the next launch can paginate the book at the root,
        // before the reader exists — see SettingsRepository.rememberLeafMetrics.
        if (!inkLabOpen && !leafMetricsFromOpenInkLab.value) {
            viewModel.settings.rememberLeafMetrics(
                wellPx = well,
                measurePx = measure,
                windowWidthPx = rulerWindow.width,
                windowHeightPx = rulerWindow.height,
            )
        }
        viewModel.ensureMushaf(
            text = settings.englishLeafText,
            retainMeasuredBook = settings.developerModeEnabled,
            rulerFor = { translation ->
                englishLeafRuler(
                    wellPx = well,
                    measurePx = measure,
                    density = rulerDensity,
                    measurer = rulerMeasurer,
                    typePalette = typePalette,
                    verseNumberScript = settings.verseNumberScript,
                    translation = translation,
                )
            },
            rulerKey = listOf(
                well,
                measure,
                settings.verseNumberScript,
                bookTypeface,
                typePalette.bookCacheSuffix,
            ),
            cacheKey = viewModel.englishBookCacheKey(
                wellPx = well,
                measurePx = measure,
                verseNumberScript = settings.verseNumberScript.ordinal,
                leafText = settings.englishLeafText.ordinal,
            ) + typePalette.bookCacheSuffix,
        )
    }
    val mushafCatalog = mushafUi?.catalog
    // The English book's leaves. A Madinah page takes more than one where its
    // English will not fit a leaf at a legible size, so the pager is indexed by
    // leaf and every leaf still names its page. Null keeps the Arabic leaf on
    // the identity mapping it has always had.
    val englishBook = mushafUi?.englishBook?.takeIf { mushafWholeVerses }
    // Leaf index -> Madinah page, and page -> its first leaf.
    val leafPage = remember(englishBook) {
        { index: Int -> englishBook?.leaf(index)?.page ?: (index + 1) }
    }
    val pageLeaf = remember(englishBook) {
        { page: Int -> englishBook?.firstLeafOf(page) ?: (page - 1) }
    }
    // The leaf the reader asked for, as soon as there is a catalog to ask.
    val mushafOpeningPage = remember(
        mushafCatalog,
        englishBook,
        surahId,
        startAyah,
        startWordPosition,
        mushafWholeVerses,
    ) {
        val catalog = mushafCatalog ?: return@remember null
        val ayah: Int = startAyah?.coerceAtLeast(1) ?: 1
        val page: Int = catalog.readingPageOf(
            surahId,
            ayah,
            (startWordPosition ?: 1).coerceAtLeast(1),
            wholeVerses = mushafWholeVerses,
        )
        // Typed locals, and no elvis unboxed in place — the second instance in
        // this file of the fault fixed in `repeatStartAyah`, and it arrived the
        // same way: an NPE on Integer.intValue() where nothing is nullable.
        val book = englishBook
        val leaves: Int = book?.leafCount ?: catalog.pageCount
        val leaf: Int = book?.leafOfVerse(surahId, ayah, page) ?: (page - 1)
        mushafLeafIndex(leaf, leaves)
    }
    // Keyed on whether there is a catalog at all, so the state is built once
    // and built knowing where the book opens.
    //
    // `initialPage` is read exactly once, at construction. Left at 0 with a
    // LaunchedEffect to correct it, the pager mounted al-Fatihah first and
    // started that leaf's fade before jumping — so opening al-Kahf flashed the
    // wrong page every time, and no amount of catalog warmth could fix it,
    // because by then the state existed. MushafPager itself is not composed
    // until `mushafUi` is non-null, which is the same composition this key
    // flips on: the first leaf ever mounted is the right one.
    val mushafPagerState = key(mushafCatalog != null, englishBook != null) {
        rememberPagerState(
            initialPage = mushafOpeningPage ?: 0,
            pageCount = { englishBook?.leafCount ?: mushafCatalog?.pageCount ?: 1 },
        )
    }
    // Where a dial scrub landed. The reader owns the pager, so the dial hands
    // a leaf back rather than scrolling it itself; the effect is the third and
    // last writer of the pager's position.
    var mushafSeekPage by remember { mutableStateOf<Int?>(null) }
    var mushafSeekSurahId by remember { mutableStateOf<Int?>(null) }
    var mushafTransportTarget by remember(surahId) {
        mutableStateOf<ReaderInteraction.MushafPlayTarget?>(null)
    }
    // Separate physical contact from landing work: every hand fades the folio,
    // but only a confirmed distant landing parks expensive neighbour leaves.
    val mushafScrubbing = remember { mutableStateOf(false) }
    val mushafDialLanding = remember { mutableStateOf(false) }
    LaunchedEffect(mushafSeekPage) {
        val target = mushafSeekPage ?: return@LaunchedEffect
        val catalog = mushafCatalog ?: return@LaunchedEffect
        // A dial release must move the book at once. MushafPage already loads
        // a missing QCF face off the main thread; awaiting it here pins the
        // old leaf under the released comb until that load finishes.
        val leaves = englishBook?.leafCount ?: catalog.pageCount
        // The dial hands back what it counts: a leaf in English, a page in
        // Arabic.
        val landing = if (englishBook != null) target - 1 else pageLeaf(target)
        mushafPagerState.scrollToPage(mushafLeafIndex(landing, leaves))
        mushafSeekPage = null
    }
    // Later navigation only: a chapter opened from the index while the reader
    // is already on a leaf. The opening leaf itself arrives as `initialPage`
    // above, so this no-ops on the way in rather than turning the page to
    // where it already is. The target's face is warmed before the jump: a
    // leaf composing without a resident face holds blank for its face wait
    // and then fades in, which read as the whole screen flashing out and
    // back when play loaded another chapter.
    val activityContext = LocalContext.current
    val bookmarkedAyahs by viewModel.bookmarkedAyahs.collectAsStateWithLifecycle()
    // Like bookmarkedAyahs: read per-ayah so a note change recomposes only
    // that one block.
    val annotationsForSurah = viewModel.annotationsForSurah.collectAsStateWithLifecycle()
    val tafsirForSurah = viewModel.tafsirForSurah.collectAsStateWithLifecycle()
    // Saveable: an in-progress note must survive rotation and process death —
    // it is the one piece of user data with no other copy anywhere. The draft
    // carries its own (surah, ayah) so a chapter advance mid-edit can never
    // land it on the verse that happens to be loaded when it commits.
    var editingAnnotationSurah by rememberSaveable { mutableStateOf(0) }
    var editingAnnotationAyah by rememberSaveable { mutableStateOf(0) }
    var editingAnnotationText by rememberSaveable { mutableStateOf("") }
    var bookmarkNoteTipSurah by rememberSaveable { mutableIntStateOf(0) }
    var bookmarkNoteTipAyah by rememberSaveable { mutableIntStateOf(0) }
    var bookmarkNoteTipOpen by rememberSaveable { mutableStateOf(false) }
    var bookmarkNoteTipRendered by remember { mutableStateOf(false) }
    var bookmarkNoteTipRibbonCenterY by remember { mutableFloatStateOf(Float.NaN) }
    var ayahRailTipOpen by rememberSaveable { mutableStateOf(false) }
    var ayahRailTipRendered by remember { mutableStateOf(false) }
    // The rail's centre in root coordinates. A page turn scales and slides
    // this sheet, so the rail reports a new centre on every frame of a turn:
    // composition reads only whether there is one (and the value itself only
    // while the lesson is up), or the whole reader recomposed per frame of
    // every turn and its cached sheet layer re-rendered with it.
    var ayahRailTipCenterY by remember { mutableFloatStateOf(Float.NaN) }
    val ayahRailTipHasTarget by remember { derivedStateOf { ayahRailTipCenterY.isFinite() } }
    /**
     * Commits the open draft and closes the editor. Called when the field loses
     * focus, *before* opening another verse's note (so a draft is never carried
     * across verses), and when the reader leaves the sheet.
     */
    fun commitOpenAnnotation() {
        if (editingAnnotationAyah == 0) return
        viewModel.writeAnnotation(editingAnnotationSurah, editingAnnotationAyah, editingAnnotationText)
        editingAnnotationSurah = 0
        editingAnnotationAyah = 0
        editingAnnotationText = ""
    }
    // Turning the sheet commits — paper has no Save button (docs/ANNOTATIONS.md).
    val openAnnotation = rememberUpdatedState(
        Triple(editingAnnotationSurah, editingAnnotationAyah, editingAnnotationText),
    )
    DisposableEffect(Unit) {
        onDispose {
            val (surah, ayah, text) = openAnnotation.value
            if (ayah != 0) viewModel.writeAnnotation(surah, ayah, text)
        }
    }
    val focusManager = LocalFocusManager.current
    // Gathering takes the page's taps: a note still being written commits first.
    LaunchedEffect(gathering) {
        if (gathering && editingAnnotationAyah != 0) {
            commitOpenAnnotation()
            focusManager.clearFocus()
        }
    }
    val editingAnnotationChangeLatest = rememberUpdatedState(onEditingAnnotationChange)
    LaunchedEffect(editingAnnotationAyah) {
        editingAnnotationChangeLatest.value(editingAnnotationAyah != 0)
    }
    // System Back ends the edit first: it clears focus, which hides the
    // keyboard and commits through the field's focus-loss path. Only the next
    // press may turn the paper stack beneath. Composed after MainActivity's
    // stack handlers, so this one wins while an editor is open.
    BackHandler(enabled = editingAnnotationAyah != 0) { focusManager.clearFocus() }

    val listState = rememberLazyListState()
    // Two ways out of the editor besides Done, both meaning "I've stopped
    // writing": dismissing the keyboard, and moving the page. Without the
    // first the field keeps focus and its caret blinks on a page with no
    // keyboard; without the second the keyboard rides over the verses the
    // reader is trying to scroll to. Clearing focus commits through the
    // field's own focus-loss path.
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible, editingAnnotationAyah) {
        if (!imeVisible && editingAnnotationAyah != 0) focusManager.clearFocus()
    }
    val listDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(
        listDragged,
        editingAnnotationAyah,
        bookmarkNoteTipOpen,
        ayahRailTipOpen,
    ) {
        if (listDragged && editingAnnotationAyah != 0) focusManager.clearFocus()
        if (listDragged && bookmarkNoteTipOpen) {
            viewModel.dismissBookmarkNoteTip()
            bookmarkNoteTipOpen = false
        }
        if (listDragged && ayahRailTipOpen) {
            viewModel.dismissAyahRailTip()
            ayahRailTipOpen = false
        }
    }
    // Gilding sheen: the phone's tilt (LocalGildingTilt), so light catches the
    // header rosette and the bar's medallion as the phone moves in the hand.
    val sheen = LocalGildingTilt.current
    // Follow / jump / annotation precedence — pure rules in ReaderInteraction.
    var didInitialScroll by rememberSaveable { mutableStateOf(false) }
    var interaction by remember {
        mutableStateOf(
            ReaderInteraction.initialState(
                requestedAyah = startAyah.takeUnless { didInitialScroll },
                isThisSurahPlaying = playerState.nowPlaying?.surahId == surahId,
                isPlaying = playerState.isPlaying || playerState.awaitingSound,
                playbackAyah = playerState.nowPlaying?.ayah,
                playbackRequested = startPlaybackRequested,
                restoredPlace = startAyahRestored,
                followsVoice = startFollowsVoice,
            ),
        )
    }
    fun dispatch(event: ReaderInteractionEvent) {
        interaction = ReaderInteraction.reduce(interaction, event)
    }
    val followEnabled = interaction.followEnabled
    val requestedJumpAyah = interaction.pendingJumpAyah
    var showRepeatDialog by remember { mutableStateOf(false) }
    /** True while the repeat bleed is still on screen (including close wash). */
    var repeatRendered by remember { mutableStateOf(false) }
    var retainedRepeatChoice by rememberSaveable { mutableStateOf<RepeatChoice?>(null) }
    val bookmarkNoteTipVisible = bookmarkNoteTipOpen &&
        bookmarkNoteTipSurah != 0 && bookmarkNoteTipAyah != 0
    val ayahRailTipVisible = ayahRailTipOpen && ayahRailTipHasTarget
    // Guide **Got it** rests near the playback fold; mute transport while open
    // so an overlapping thumb cannot fire Repeat / Play instead of dismiss.
    val contextualGuideOpen = bookmarkNoteTipOpen || ayahRailTipOpen
    LaunchedEffect(settings.developerModeEnabled, settings.educationGuidesEnabled) {
        if (!settings.developerModeEnabled || !settings.educationGuidesEnabled) {
            bookmarkNoteTipOpen = false
            ayahRailTipOpen = false
        }
    }
    val haptics = LocalHapticFeedback.current
    val onPinchFontScale = remember(viewModel.settings, haptics) {
        { scale: Float ->
            viewModel.settings.updateFontScale(scale)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val onRootReturnUserMovedLatest = rememberUpdatedState(onRootReturnUserMoved)
    // Continuous next-chapter advance: fly the opening from footer → header.
    var chapterAdvancing by remember { mutableStateOf(false) }
    val headerMorph = remember { Animatable(0f) }
    val flyProgress = remember { Animatable(0f) }
    /** The sole visible opening while travelling from the footer to the header. */
    var flyingHeader by remember { mutableStateOf<FlyingChapterHeader?>(null) }
    /** Latest opening-block root Y from the footer (for the fly animation). */
    var footerOpeningRootY by remember { mutableFloatStateOf(Float.NaN) }
    var readerRootY by remember { mutableFloatStateOf(0f) }
    /**
     * 0 = verse body parked after a chapter handoff; 1 = settled.
     * Next-chapter parks below and rises; previous-chapter parks above and
     * settles downward when [verseEnterFromAbove] is true.
     */
    val verseReveal = remember { Animatable(1f) }
    /** Surah the delayed verse motion belongs to; 0 = none. */
    var verseRevealForSurah by remember { mutableIntStateOf(0) }
    /** When true, parked verses sit above the header and animate downward. */
    var verseEnterFromAbove by remember { mutableStateOf(false) }
    val chapterAdvanceEasing = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    // Bottom overscroll fills the Continue pill (0..1). Release at full opens.
    var nextChapterPull by remember { mutableFloatStateOf(0f) }
    var nextChapterPullArmed by remember { mutableStateOf(false) }
    // Top overscroll fills the Previous invitation (0..1). Release at full opens.
    var previousChapterPull by remember { mutableFloatStateOf(0f) }
    var previousChapterPullArmed by remember { mutableStateOf(false) }
    /** True when the current pointer gesture began docked at a chapter edge. */
    var gestureBeganAtChapterTop by remember { mutableStateOf(false) }
    var gestureBeganAtChapterBottom by remember { mutableStateOf(false) }
    /** 0 = idle/settled; 1 = current page fully exited downward (prev advance). */
    val previousPageExit = remember { Animatable(0f) }
    var previousExiting by remember { mutableStateOf(false) }
    /** Rubber-band lift captured at previous-advance release. */
    var previousExitStartRubberPx by remember { mutableFloatStateOf(0f) }
    /** 0 = new previous chapter entering from above; 1 = settled. */
    val previousPageEnter = remember { Animatable(1f) }
    /**
     * Top-bar chapter title pinned at advance start so the previous surah
     * name can fade out instead of vanishing when the list remounts.
     */
    var pinnedTopNavTitle by remember {
        mutableStateOf<Surah?>(null)
    }

    // In-surah search: matches are ayahs whose translation contains the query,
    // or whose words it marks (English glosses and the words the translation's
    // match aligns to, or the Arabic for an Arabic query). The marked words are
    // marked on the page in every view. Aligning translations is real work on
    // a long chapter, so it runs off the main thread; a result only counts for
    // the query it was found for, so nothing navigates to a stale match.
    val search = rememberSurahSearchState()
    val activeQuery = search.activeQuery
    val searchResult by produceState(InSurahSearchResult.None, uiState.content, activeQuery) {
        val content = uiState.content
        value = if (activeQuery == null || content == null) {
            InSurahSearchResult.None
        } else {
            withContext(Dispatchers.Default) { InSurahSearch.find(content.ayahs, activeQuery) }
        }
    }
    val searchMarks = searchResult.takeIf { it.query == activeQuery }?.marks.orEmpty()
    val searchMatches = searchResult.takeIf { it.query == activeQuery }?.matches.orEmpty()
    val currentMatch = search.index.coerceIn(0, (searchMatches.size - 1).coerceAtLeast(0))

    // The chapter actually on the page, which is not always the navigation
    // argument: a mushaf tap past a surah boundary loads that surah in place,
    // without renavigating (the pager must stay on the leaf the reader is
    // looking at). Transport, ink and follow all key off what is rendered —
    // comparing against the stale argument leaves the play button convinced
    // nothing of "this" surah is playing, so pause restarts instead of pausing.
    val renderedSurahId = uiState.content?.surah?.id ?: surahId
    val isThisSurahPlaying = playerState.nowPlaying?.surahId == renderedSurahId
    // On any other chapter than the playing one, the way back to the voice.
    val backToPlayingSurah = BackToPlaying.voiceElsewhere(
        playingSurahId = playerState.nowPlaying?.surahId,
        finishedSurahId = playerState.finishedSurahId,
        playsOn = settings.autoplayNextChapter,
        renderedSurahId = renderedSurahId,
    )
    fun returnToPlaying() {
        val voice = playerState.nowPlaying ?: return
        if (backToPlayingSurah != voice.surahId) return
        onReturnToPlaying(voice.surahId, voice.ayah)
    }
    val offersBackToPlaying = rememberBackToPlayingOffered(
        away = backToPlayingSurah != null,
        chapterAdvancing = chapterAdvancing,
        startsPlaying = startPlaybackRequested,
    )
    val playingNow = isThisSurahPlaying && playerState.isPlaying
    val parkedPlaceAyah = parkedPlace.ayahIn(renderedSurahId)
    val placeUnfurlAyah = placeUnfurlTarget.ayahIn(renderedSurahId)
    var playedHere by remember(renderedSurahId) { mutableStateOf(playingNow) }
    val pausedPlaceAyah = pausedReadingPlaceRibbonAyah(
        renderedSurahId = renderedSurahId,
        mediaSurahId = playerState.nowPlaying?.surahId,
        mediaAyah = playerState.nowPlaying?.ayah,
        isPlaying = playerState.isPlaying,
        isBuffering = playerState.isBuffering,
        playedHere = playedHere,
    )
    LaunchedEffect(playingNow, pausedPlaceAyah) {
        if (playingNow) {
            playedHere = true
        } else if (pausedPlaceAyah != null) {
            // Ignore Media3's brief non-playing dip between repeat items. The
            // ribbon arrives with the chrome only after the pause holds.
            delay(350)
            val place = ReadingPlace(renderedSurahId, pausedPlaceAyah)
            parkedPlace = place
            viewModel.onPausedAyah(place.surahId, place.ayah)
            placeUnfurlTarget = place
            placeUnfurlToken++
            playedHere = false
        }
    }
    // Lead-adjusted: crosses to the next ayah ~500ms before the current one's
    // audio ends, so the block fade to the next ayah starts a touch early.
    val activeAyahState = viewModel.activeAyah.collectAsStateWithLifecycle()
    val openingAyahState = viewModel.openingAyah.collectAsStateWithLifecycle()
    val activeBasmalah by viewModel.activeBasmalah.collectAsStateWithLifecycle()
    val activeAyah = if (isThisSurahPlaying) activeAyahState.value else null

    // When a repeat range loops back, the player dips out of "playing" for a
    // frame or two before it resumes at the range's start. Debounce that so the
    // receded chrome / status-bar overlay hold steady across the restart instead
    // of flashing in — only a genuine, sustained pause brings the chrome back.
    var recitingActive by remember { mutableStateOf(playingNow) }
    LaunchedEffect(playingNow) {
        if (playingNow) {
            recitingActive = true
        } else {
            delay(350)
            recitingActive = false
        }
    }
    // Waiting on the stream download: while the spinner holds, the whole
    // page — the recited tail and the opening basmalah included — waits
    // under Upcoming paper. The wait is the buffering itself, not a question
    // of whether anything has been spoken: the moment it begins the page
    // fades as one synchronized action (no spoken-word gate — the recited
    // tail is exactly the lit region the wait must cover), and it releases
    // with the voice, except on a starving stream, whose brief ready windows
    // would strobe the page between download bursts (StreamWaitRelease). Explicit word-play keeps its requested prefix through
    // this cover; WordTapInk scopes that exception to the sought performance.
    // A word tap is not that wait: until its sought word is heard the page
    // keeps the ordinary recitation look (WordTapVoiceWait).
    val wordTapAwaitingVoice by viewModel.wordTapAwaitingVoice.collectAsStateWithLifecycle()
    val recessingAyahs = recitingActive || wordTapAwaitingVoice
    var streamWait by remember { mutableStateOf(false) }
    val streamWaitRelease = remember { StreamWaitRelease() }
    LaunchedEffect(playerState.isBuffering, wordTapAwaitingVoice) {
        if (streamWaitEngages(playerState.isBuffering, wordTapAwaitingVoice)) {
            streamWaitRelease.engaged(SystemClock.elapsedRealtime())
            streamWait = true
        } else if (wordTapAwaitingVoice) {
            streamWaitRelease.dropped()
            streamWait = false
        } else {
            delay(streamWaitRelease.holdMs(SystemClock.elapsedRealtime()))
            streamWait = false
        }
    }
    val view = LocalView.current
    val activityWindow = LocalActivity.current?.window
    DisposableEffect(view, recitingActive, keepStatusBarVisible) {
        val window = activityWindow
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (recitingActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        // Immersive reading hides the status bar — in the mushaf too, where the
        // leaf reserves its top inset from statusBarsIgnoringVisibility, so the
        // page holds still as the clock goes. (It was held back while the mushaf
        // still had a gilt frame, which jumped into the cutout when the bar
        // left; the frame is gone.) The one exception is the Timings Lab sheet
        // riding over this reader: the Lab is a workbench, and its playback must
        // not push the clock off its own header.
        if (recitingActive && !keepStatusBarVisible) {
            controller?.hide(WindowInsetsCompat.Type.statusBars())
            controller?.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat
                    .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller?.show(WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller?.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    val readerItems = remember(uiState.content, uiState.nextSurah) {
        val c = uiState.content
        if (c == null) emptyList() else buildList {
            // Header is the true list top so a fling from mid-chapter lands on
            // it cleanly. Previous-chapter pull is overscroll-only, and only
            // from a gesture that *began* already at this top.
            add(LazyItem.Header)
            // Own list item so the focus engine can home / place / return onto
            // the calligraphy the same way it does for any verse — not buried
            // inside the taller surah-header geometry.
            if (surahOpensWithBasmalahPreface(c.surah.id)) {
                add(LazyItem.Basmalah)
            }
            var lastPage = 0
            c.ayahs.forEachIndexed { i, ayah ->
                val page = ayah.page
                if (page != 0 && page != lastPage && lastPage != 0) {
                    add(LazyItem.PageDivider(page))
                }
                lastPage = page
                add(LazyItem.AyahItem(i))
            }
            if (uiState.nextSurah != null) {
                add(LazyItem.NextChapter)
            }
        }
    }

    // Maps between focus targets and their slot in the lazy item list, so the
    // focus engine can resolve either direction cheaply. Ayah numbers are
    // 1-based; [BASMALAH_PLAYLIST_AYAH] (0) maps to the dedicated basmalah
    // item that sits above ayah 1 on preface chapters.
    val itemIndexOfAyah = remember(readerItems) {
        buildMap {
            readerItems.forEachIndexed { index, item ->
                when (item) {
                    LazyItem.Basmalah -> put(BASMALAH_PLAYLIST_AYAH, index)
                    is LazyItem.AyahItem -> put(item.ayahIndex + 1, index)
                    LazyItem.Header, is LazyItem.PageDivider, LazyItem.NextChapter -> Unit
                }
            }
        }
    }
    val ayahNumberByItemIndex = remember(readerItems) {
        buildMap {
            readerItems.forEachIndexed { index, item ->
                // Ayahs only — basmalah is a focus target via itemIndexOfAyah
                // but must not enter the rail readout (1..N).
                if (item is LazyItem.AyahItem) put(index, item.ayahIndex + 1)
            }
        }
    }
    // The last ayah number in the surah — the highest position the reading
    // marker can reach. Derived once from the (stable) item list.
    val lastAyahNumber = remember(readerItems) {
        readerItems.count { it is LazyItem.AyahItem }.coerceAtLeast(1)
    }
    // An open onto a verse mid-chapter (Continue, a bookmark, a search hit)
    // puts the list on that verse before its first layout. Left at the top,
    // the list first composed and measured the chapter's opening — header
    // art, basmalah, first verses — that nobody sees, then the settle below
    // forced two synchronous remeasures to reach the verse, all in the middle
    // of the page turn (a 113 ms frame on a Pixel 10, 2026-11-07). The settle
    // still owns the exact anchor; it now finds the verse already laid out.
    val prePositioned = remember { booleanArrayOf(false) }
    val prePositionIndex = startAyah
        ?.takeIf {
            !prePositioned[0] && !didInitialScroll && !mushafMode && requestedJumpAyah == 0 &&
                it in 1..(uiState.content?.ayahs?.size ?: 0)
        }
        ?.let { itemIndexOfAyah[it] }
    if (prePositionIndex != null) {
        prePositioned[0] = true
        // After this composition applies, before the list's first measure.
        SideEffect { listState.requestScrollToItem(prePositionIndex) }
    }
    // Bottom reading band above the player bar / edge fade. Used as the focus
    // engine's bottom guard (verse anchors never park lines there) and as the
    // word-follow band (active words are lifted clear of it). Top band margin
    // stays 0 so short-verse top anchors are never fought.
    val density = LocalDensity.current
    val wordBandBottomMarginPx = with(density) { ActiveWordBottomMargin.toPx() }
    val wordBandBottomGuardPx = with(density) { ActiveWordBottomMargin.roundToPx() }
    // The one authority over where verses sit and how the reader scrolls to
    // them: jumps from the selector, recitation-follow, word-band follow, the
    // initial settle, and return-to-verse all route through this, so nothing
    // fights the list state.
    val focusController = rememberReaderFocusController(
        listState = listState,
        itemIndexOfAyah = itemIndexOfAyah,
        ayahNumberByItemIndex = ayahNumberByItemIndex,
        lastAyahNumber = lastAyahNumber,
        bottomGuardPx = wordBandBottomGuardPx,
    )
    var initialFocusSettled by remember { mutableStateOf(false) }
    var restoreFocusGeneration by remember { mutableIntStateOf(1) }
    var wordFocusRequest by remember { mutableStateOf<WordFocusRequest?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        // Composition can attach before Activity.onResume (cold open) or while
        // already resumed (opening the reader from another sheet). Generation 1
        // owns that initial restore; only later foreground resumes need a new one.
        var currentResumeSeen =
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (currentResumeSeen) restoreFocusGeneration++ else currentResumeSeen = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Commentary opens under several verses at once, when it arrives and when the voice stops,
    // and closes under them when switched off.
    val hadTafsir = remember { booleanArrayOf(false) }
    LaunchedEffect(tafsirForSurah.value, recitingActive, initialFocusSettled) {
        val has = tafsirForSurah.value.passages.isNotEmpty()
        if (!has && !hadTafsir[0]) return@LaunchedEffect
        hadTafsir[0] = has
        if (recitingActive || !initialFocusSettled) return@LaunchedEffect
        focusController.holdFocusedAyah(ANNOTATION_FADE_MS + 100)
    }
    // The verse whose tafsir page lies over the reader; 0 before the first.
    var tafsirAyah by rememberSaveable(renderedSurahId) { mutableIntStateOf(0) }
    var showTafsir by rememberSaveable(renderedSurahId) { mutableStateOf(false) }
    var tafsirRendered by remember { mutableStateOf(false) }
    var tafsirOrigin by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
    var listCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val scope = rememberCoroutineScope()
    // Stay in the word modifier's LaunchedEffect: advancing the word, pausing,
    // or hand scrolling must cancel its correction even while it waits for a
    // verse glide's focus lock. A screen-scope launch outlives that word.
    val onKeepWordInView: suspend (() -> Pair<Float, Float>?) -> Unit = remember(
        focusController,
        wordBandBottomMarginPx,
        wordFocusRequest,
    ) {
        val request = wordFocusRequest
        { measure ->
            val measured = focusController.keepWordInView(
                bandTopMarginPx = 0f,
                bandBottomMarginPx = wordBandBottomMarginPx,
                measureInViewport = measure,
            )
            if (measured && wordFocusRequest == request) wordFocusRequest = null
        }
    }
    val onKeepAnnotationInView:
        suspend (Float, Float, () -> Pair<Float, Float>?) -> Unit = remember(focusController) {
            { keyboardOverlapPx, keyboardPaddingPx, measure ->
                focusController.keepAnnotationInView(
                    keyboardOverlapPx = keyboardOverlapPx,
                    keyboardPaddingPx = keyboardPaddingPx,
                    measureInViewport = measure,
                )
            }
        }
    // The verse at the reading line, and the continuous position through the
    // surah — the single read-out the rail, the return control, and the play
    // target all share.
    val scrolledAyah = focusController.focusedAyah
    val scrolledAyahPosition = focusController.focusedPosition

    // Track the verse under the reading line for Assistant "bookmark this".
    LaunchedEffect(scrolledAyah.value, surahId) {
        val ayah = scrolledAyah.value
        if (ayah >= 1) viewModel.onAyahBecameActive(ayah)
    }
    // Until the page rests at its verse, the one it is opening at: the first is under the line in passing.
    LaunchedEffect(scrolledAyah.value, surahId, renderedSurahId, initialFocusSettled) {
        val settled = initialFocusSettled && renderedSurahId > 0
        val ayah = if (settled) scrolledAyah.value else startAyah ?: 1
        viewModel.readTextsNear(if (settled) renderedSurahId else surahId, ayah.coerceAtLeast(1))
    }

    // While reciting, chrome recedes into the paper — the words and core
    // transport controls stay present. Read inside graphicsLayer / Canvas
    // draw blocks so the fade is draw-phase-only (docs/PERFORMANCE.md).
    val chromeAlpha = animateFloatAsState(
        targetValue = if (recitingActive) 0.08f else 1f,
        animationSpec = tween(ChromeRecedeMs, easing = FastOutSlowInEasing),
        label = "chromeAlpha",
    )
    val topBarAlpha = animateFloatAsState(
        targetValue = if (recitingActive) 0f else 1f,
        animationSpec = tween(ChromeRecedeMs, easing = FastOutSlowInEasing),
        label = "topBarAlpha",
    )

    val onInkOverlayVisibilityChangeLatest = rememberUpdatedState(onInkOverlayVisibilityChange)
    // Union of reader-owned ink surfaces. Report open *and* still-rendered so
    // MainActivity keeps stackGesturesBlocked through the close wash (same
    // pattern as ShareHost + shareSendRendered).
    LaunchedEffect(
        showRepeatDialog,
        repeatRendered,
        bookmarkNoteTipVisible,
        bookmarkNoteTipRendered,
        ayahRailTipVisible,
        ayahRailTipRendered,
        showTafsir,
        tafsirRendered,
    ) {
        onInkOverlayVisibilityChangeLatest.value(
            showRepeatDialog || repeatRendered ||
                bookmarkNoteTipVisible || bookmarkNoteTipRendered ||
                ayahRailTipVisible || ayahRailTipRendered ||
                showTafsir || tafsirRendered,
        )
    }
    DisposableEffect(Unit) {
        onDispose { onInkOverlayVisibilityChangeLatest.value(false) }
    }
    // System Back must dismiss the bleed, not pop the paper stack beneath it
    // (MainActivity's stack BackHandlers fire otherwise — see overlay backs there).
    BackHandler(enabled = showRepeatDialog) { showRepeatDialog = false }
    BackHandler(enabled = showTafsir) { showTafsir = false }
    BackHandler(enabled = bookmarkNoteTipVisible) {
        viewModel.dismissBookmarkNoteTip()
        bookmarkNoteTipOpen = false
    }
    BackHandler(enabled = ayahRailTipVisible) {
        viewModel.dismissAyahRailTip()
        ayahRailTipOpen = false
    }

    // Reading by hand pauses the follow mode via pointerInput.

    val statusBarTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    // Where the reciting focus target sits relative to its ideal focus, and
    // whether it is taller than the screen — the return-to-verse control reads
    // the former, the word-level follow gate reads the latter. Both watch
    // layoutInfo, so they recompute only when their answer actually changes.
    // The camera still does not take the *ink* lead — lifting the next ayah's
    // recess early is a promise about ink, not a reason to move the page — but
    // it takes a lead of its own, so the paper can start travelling while the
    // closing word is being held rather than only once the next file opens.
    // Two numbers for one handoff, on purpose: see [InkEngine.scrollLeadMs].
    // During the basmalah lead-in the target is ayah 0 (its dedicated item).
    val listeningAyah = playerState.nowPlaying?.ayah
    // English reading holds the reciter's real pauses, the Arabic ink's
    // silence gate stands still in them, a nūn/tanwīn join blooms only where
    // the reciter did not stop, and the rewind wash before a repeat plays in
    // them: work them out from the audio ahead of the voice (EnglishPauses).
    if (settings.readingMode == ReadingMode.ENGLISH_ONLY || InkEngine.readsPauses) {
        // Keyed on the files themselves: a new reciter is chosen before their voice is
        // queued, and asking then asked for the old reciter's file and never again.
        val pauseUrls = remember(playerState.nowPlaying, uiState.reciters, uiState.content?.surah) {
            englishPauseUrls(playerState.nowPlaying, uiState)
        }
        val lit = LocalQuranAccents.current.glintInk != null
        LaunchedEffect(pauseUrls) { pauseUrls.forEach { url -> EnglishPauses.request(quranApp, url, voice = lit) } }
    }
    val scrollLeadAyah by viewModel.scrollFocusAyah.collectAsStateWithLifecycle()
    val playbackFocusTarget = FocusEngine.playbackFocusTarget(
        playingAyah = (scrollLeadAyah ?: listeningAyah)
            ?.takeIf { it >= 1 && isThisSurahPlaying },
        activeBasmalah = isThisSurahPlaying && activeBasmalah == true,
    )
    val activeAyahPlacement = remember(playbackFocusTarget) {
        derivedStateOf { focusController.placementOf(playbackFocusTarget) }
    }

    // A fresh query restarts from its first match…
    LaunchedEffect(activeQuery) { search.index = 0 }
    // …and the sheet glides to whichever match is current.
    LaunchedEffect(searchMatches, currentMatch, mushafMode, mushafCatalog) {
        val target = searchMatches.getOrNull(currentMatch) ?: return@LaunchedEffect
        dispatch(ReaderInteractionEvent.SearchNavigated)
        val catalog = mushafCatalog
        if (mushafMode && catalog != null) {
            val leaves = englishBook?.leafCount ?: catalog.pageCount
            val onPage = catalog.pageOf(renderedSurahId, target, 1)
            val page = mushafLeafIndex(
                englishBook?.leafOfVerse(renderedSurahId, target, onPage) ?: (onPage - 1),
                leaves,
            )
            withContext(Dispatchers.Default) {
                MushafQcfFonts.preload(
                    activityContext,
                    mushafFontPreloadPages(page, catalog.pageCount),
                    catalog.riwaya,
                )
            }
            mushafPagerState.animateScrollToPage(page)
        } else if (!mushafMode) {
            focusController.focus(target, animate = true, preRoll = true)
        }
    }

    LaunchedEffect(requestedJumpAyah) {
        val content = uiState.content ?: return@LaunchedEffect
        val request = requestedJumpAyah
            .takeIf { it > 0 }
            ?: return@LaunchedEffect
        // A word tap can supersede this effect before its launch gets a frame.
        if (interaction.pendingJumpAyah != request) return@LaunchedEffect
        val target = request.coerceIn(1, content.surah.ayahCount)
        // Do NOT clear pendingJump before focus() finishes: this effect is
        // keyed on it, so settling early cancels the coroutine mid-slide and the
        // jump reads as a pop. Clear in finally once the approach has landed (or
        // a newer jump has superseded this one). Follow was already set by
        // JumpRequested via the arbiter.
        // Focus only — Continue Listening updates when audio plays this verse.
        viewModel.onAyahBecameActive(target)
        if (isThisSurahPlaying) viewModel.player.seekToAyah(target)
        try {
            focusController.focus(target, animate = true, preRoll = true)
        } finally {
            dispatch(ReaderInteractionEvent.JumpSettled(request))
        }
    }

    /** The first ayah of the loaded chapter on the leaf in view, or null when
     * the reader is not on a leaf. */
    // Read in the draw/derived phase, not in the reader's own scope: reading
    // pagerState.currentPage directly here recomposed the entire reader body on
    // every settled page, which is exactly what MushafPager takes such care to
    // avoid by handing playback down as one State.
    // What the dial names. The English book has its own pagination — a Madinah
    // page takes as many leaves as its English needs — so the rule counts
    // *leaves* there and Madinah pages on the Arabic leaf, and the folio says
    // the same number the dial does.
    val mushafLeafPage = remember(mushafCatalog, englishBook) {
        {
            if (englishBook != null) {
                mushafPagerState.currentPage + 1
            } else {
                leafPage(mushafPagerState.currentPage)
            }
        }
    }
    // The leaves that open a chapter, walked once when the catalog arrives.
    // These are the dial's coarse tier: it keeps drawing them after the single
    // leaves have closed up, so a hand moving at a normal pace is steering by
    // chapters and a hand that slows down is steering by leaves — one comb at
    // two magnifications.
    val mushafChapterFirstPages = remember(mushafCatalog, englishBook) {
        val catalog = mushafCatalog ?: return@remember IntArray(0)
        IntArray(114) { idx ->
            val surahId = idx + 1
            val page = catalog.firstPageOf(surahId)
            // A chapter opens where its first verse is *set*, which on the
            // English book is a leaf partway through a Madinah page as often
            // as not.
            englishBook?.let { it.leafOfVerse(surahId, 1, page) + 1 } ?: page
        }
    }
    // What the dial writes over its thumb. The scrubbed leaf almost never
    // belongs to the chapter that is loaded, so this reads the leaf's own
    // chapter rather than the reader's — and it carries the run of verses the
    // leaf holds, which is what the label says once the dial has zoomed in far
    // enough for a single leaf to be a thing you can aim at.
    val mushafPageLabel = remember(mushafCatalog, mushafUi, englishBook) {
        label@{ page: Int, requestedSurahId: Int? ->
            val catalog = mushafCatalog ?: return@label null
            // Whatever the rule is counting: a Madinah page's verses, or one
            // English leaf's. The label names what is actually on that paper.
            val keys = englishBook?.leaf(page - 1)?.verses
                ?: catalog.page(page)?.ayahKeys?.toList()
                ?: return@label null
            if (keys.isEmpty()) return@label null
            val surahId = requestedSurahId?.takeIf { requested ->
                keys.any { it.first == requested }
            } ?: keys.first().first
            val surah = mushafUi?.surahsById?.get(surahId) ?: return@label null
            var fromAyah = Int.MAX_VALUE
            var toAyah = Int.MIN_VALUE
            keys.forEach { (id, ayah) ->
                if (id == surahId) {
                    fromAyah = minOf(fromAyah, ayah)
                    toAyah = maxOf(toAyah, ayah)
                }
            }
            MushafDialLabel(
                number = surahId,
                chapter = surah.nameTransliteration,
                fromAyah = fromAyah.takeUnless { it == Int.MAX_VALUE } ?: 1,
                toAyah = toAyah.takeUnless { it == Int.MIN_VALUE } ?: 1,
            )
        }
    }
    val mushafChapterLabel = remember(mushafUi) {
        label@{ idx: Int ->
            val surah = mushafUi?.surahsById?.get(idx + 1) ?: return@label null
            MushafDialLabel(
                number = idx + 1,
                chapter = surah.nameTransliteration,
                fromAyah = 1,
                toAyah = surah.ayahCount,
            )
        }
    }
    val mushafLeafSurahId = remember(mushafCatalog, englishBook) {
        derivedStateOf {
            mushafCatalog?.page(leafPage(mushafPagerState.currentPage))?.primarySurahId
        }
    }

    fun mushafScrolledAyah(): Int? {
        if (!mushafMode) return null
        val catalog = mushafCatalog ?: return null
        val page = catalog.page(leafPage(mushafPagerState.currentPage)) ?: return null
        return page.ayahKeys
            .filter { it.first == renderedSurahId }
            .minOfOrNull { it.second }
    }

    // Every chapter remembers the verse it was left on (ChapterPlace). The
    // list reports the verse under its reading line once the opening settle
    // has placed it. A leaf reports only when a page is really turned: its
    // first verse is not the exact verse it opened on, and writing it at open
    // would walk the remembered verse back to the top of its page.
    val chapterPlaceSettled = rememberUpdatedState(initialFocusSettled)
    LaunchedEffect(mushafMode, renderedSurahId) {
        if (mushafMode) return@LaunchedEffect
        val sid = renderedSurahId
        var pending: Int? = null
        try {
            snapshotFlow { scrolledAyah.value.takeIf { chapterPlaceSettled.value } }
                .collectLatest { ayah ->
                    if (ayah == null || !ChapterPlace.shouldRemember(sid, ayah, settled = true)) {
                        return@collectLatest
                    }
                    pending = ayah
                    // Readable at once, so a quick leave-and-reopen still lands
                    // here; written to disk only once the scroll rests.
                    viewModel.settings.draftChapterPlace(sid, ayah)
                    delay(CHAPTER_PLACE_SETTLE_MS)
                    viewModel.settings.updateChapterPlace(sid, ayah)
                    pending = null
                }
        } finally {
            // Leaving mid-scroll still keeps the verse the reader stopped on.
            pending?.let { viewModel.settings.updateChapterPlace(sid, it) }
        }
    }
    // While reciting, follow turns the leaves and every heard verse is
    // already remembered exactly; a turn would only pull it back to the
    // leaf's first verse.
    val chapterPlaceReciting = rememberUpdatedState(recitingActive)
    // Keyed on the English book too: a re-pagination (font size, leaf text)
    // renumbers the leaves, and the old book would name the wrong verses.
    LaunchedEffect(mushafMode, mushafPagerState, mushafCatalog, englishBook, renderedSurahId) {
        if (!mushafMode) return@LaunchedEffect
        val catalog = mushafCatalog ?: return@LaunchedEffect
        val book = englishBook
        val sid = renderedSurahId
        snapshotFlow { mushafPagerState.settledPage }
            .drop(1)
            .collect { leaf ->
                if (chapterPlaceReciting.value) return@collect
                // An English leaf is a slice of its Madinah page: remember the
                // verses it sets, not the page's first.
                val keys = if (book != null) {
                    book.leaf(leaf)?.verses
                } else {
                    catalog.page(leaf + 1)?.ayahKeys
                } ?: return@collect
                // The chapter being read when the leaf carries it, else the
                // chapter the leaf has turned into.
                val key = keys.filter { it.first == sid }.minByOrNull { it.second }
                    ?: keys.firstOrNull()
                    ?: return@collect
                if (ChapterPlace.shouldRemember(key.first, key.second, settled = true)) {
                    viewModel.settings.updateChapterPlace(key.first, key.second)
                }
            }
    }

    // Offer the way back to the top once per open, when this reader came back
    // to the chapter's remembered verse. The clock starts with the reader on
    // screen, not while the sheet is still turning in.
    val chapterPlaceSheetSettled = rememberUpdatedState(readerSheetSettled)
    LaunchedEffect(uiState.content?.surah?.id) {
        val content = uiState.content ?: return@LaunchedEffect
        if (backToStartConsidered || content.surah.id != surahId) return@LaunchedEffect
        if (ChapterPlace.backToStartAyah(startAyahRestored, startAyah, content.surah.ayahCount) == null) {
            backToStartConsidered = true
            return@LaunchedEffect
        }
        snapshotFlow { chapterPlaceSheetSettled.value() }.first { it }
        // Marked only once made: content swapping while the sheet turns in
        // cancels this wait, and the next run must still be free to offer.
        backToStartConsidered = true
        backToStartSurah = surahId
    }
    LaunchedEffect(backToStartSurah) {
        if (backToStartSurah == null) return@LaunchedEffect
        delay(ChapterPlace.BACK_TO_START_MS)
        backToStartSurah = null
    }
    LaunchedEffect(scrollBack) {
        if (scrollBack == null) return@LaunchedEffect
        delay(ChapterPlace.SCROLL_BACK_MS)
        scrollBack = null
    }
    // Recitation takes the page: the voice decides where the reader is now.
    LaunchedEffect(recitingActive) {
        if (recitingActive) {
            backToStartSurah = null
            scrollBack = null
        }
    }
    fun glideList(index: Int, offset: Int = 0) {
        listGlide[0]?.cancel()
        listGlide[0] = scope.launch { listState.glideToItem(index, offset) }
    }
    fun scrollBackDown() {
        val place = scrollBack?.takeIf { it.surahId == renderedSurahId } ?: return
        scrollBack = null
        glideList(place.index, place.offset)
    }
    // The saved place is item positions in this chapter at this type size;
    // another chapter or a pinch makes it meaningless, so the offer goes.
    LaunchedEffect(renderedSurahId, settings.fontScale) { scrollBack = null }
    fun goBackToStart() {
        backToStartSurah = null
        if (mushafMode) {
            val catalog = mushafCatalog ?: return
            val sid = renderedSurahId
            val page = catalog.readingPageOf(sid, 1, 1, wholeVerses = mushafWholeVerses)
            val leaves = englishBook?.leafCount ?: catalog.pageCount
            val leaf = englishBook?.leafOfVerse(sid, 1, page) ?: (page - 1)
            scope.launch { mushafPagerState.scrollToPage(mushafLeafIndex(leaf, leaves)) }
        } else {
            // The same way back as the bar's chapter name: the very top, so the
            // chapter's title and basmalah open the page again.
            glideList(0)
        }
    }

    /**
     * Where play should start for the leaf on screen, or null to resume.
     * The playhead is offered as the held verse only while this chapter is the
     * one loaded, since that is the only chapter whose verse numbers the leaf's
     * keys can be compared against.
     */
    fun mushafPlayTarget(): ReaderInteraction.MushafPlayTarget? {
        val catalog = mushafCatalog ?: return null
        val englishLeaf = englishBook?.leaf(mushafPagerState.currentPage)
        val leaf = catalog.page(leafPage(mushafPagerState.currentPage)) ?: return null
        // A scrub names a chapter, not a verse: a paused verse of that same
        // chapter on this leaf is still a resume, as on the English leaf.
        val heldHere = isThisSurahPlaying && activeAyah?.let { (renderedSurahId to it) in leaf.ayahKeys } == true
        val scrubbedSurah = mushafSeekSurahId?.takeIf { sid ->
            englishLeaf == null &&
                !(heldHere && sid == renderedSurahId) &&
                (leaf.surahStarts.any { it.surahId == sid } || leaf.ayahKeys.any { it.first == sid })
        }
        if (scrubbedSurah != null) {
            val firstOfScrubbed = leaf.lines
                .flatMap { it.tokens }
                .firstOrNull { it.surahId == scrubbedSurah }
            if (firstOfScrubbed != null) {
                // A scrub explicitly chose a surah whose opening leaf this is;
                // honour that choice instead of the page's overall first word,
                // which may belong to the previous surah on a shared leaf.
                return ReaderInteraction.MushafPlayTarget(
                    scrubbedSurah, firstOfScrubbed.ayah, firstOfScrubbed.word.position,
                )
            }
        }
        val first = leaf.lines.firstOrNull { it.tokens.isNotEmpty() }?.tokens?.firstOrNull()
        return ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = requestedJumpAyah,
            loadedSurahId = renderedSurahId,
            heldAyah = activeAyah.takeIf { isThisSurahPlaying },
            leafFirstWord = first?.let {
                ReaderInteraction.MushafPlayTarget(it.surahId, it.ayah, it.word.position)
            },
            leafAyahs = leaf.ayahKeys,
            englishAyahs = englishLeaf?.verses,
            scrubbedSurahId = mushafSeekSurahId,
        )
    }

    fun selectedPlaybackAyah(): Int {
        val ayahCount = uiState.content?.surah?.ayahCount ?: return startAyah ?: 1
        return ReaderInteraction.selectedPlaybackAyah(
            state = interaction,
            isThisSurahPlaying = isThisSurahPlaying,
            activeAyah = activeAyah,
            // Where the reader is looking. On a scrolling page that is the
            // focused verse of the list; on a leaf the list is never composed,
            // so its focus stays pinned at the first verse and pressing play on
            // page forty of al-Baqarah began the chapter again — and follow
            // then turned the leaf back to page two. A leaf answers with the
            // first verse it carries of the chapter being read.
            scrolledAyah = mushafScrolledAyah() ?: scrolledAyah.value,
            fallbackAyah = startAyah ?: 1,
            ayahCount = ayahCount,
        )
    }

    // The other-chapter pill's ×: make the verse on this page the selected one
    // in the loaded voice, keeping whether it was playing. Playback leaves the
    // other chapter and the pill goes with it.
    fun selectCurrentVerse() {
        val keepPlaying = playerState.playRequested
        dispatch(ReaderInteractionEvent.EnableFollow)
        viewModel.playFromAyah(selectedPlaybackAyah(), autoplay = keepPlaying)
    }


    // Lyric-style auto scroll: the focus engine keeps the active target
    // anchored — a verse's whole body if it fits, its top pinned if taller than
    // the screen, or the surah-header basmalah while the chapter-opening
    // lead-in plays. Word-level following then carries the eye through a tall
    // verse. The very first scroll after follow turns back on (return-to-verse,
    // or pressing play from a scrolled-away spot) is a deliberate jump, so it
    // gets the pre-roll slide; boundary-to-boundary tracking after that stays
    // smooth. Playback follow is gated by [ReaderInteraction.shouldFollowPlayback]
    // and by the Ink Lab's session-only [InkEngine.focusEngineEnabled] freeze.
    //
    // Do **not** key this effect on isPlaying: pause/play (and brief seek
    // buffering) would re-home a tall verse to its top anchor, then word-follow
    // would scroll back down to the active word — the up/down/up stutter.
    val labFocusEnabled = InkEngine.focusEngineEnabled
    val followPlayback =
        ReaderInteraction.shouldFollowPlayback(interaction) && labFocusEnabled
    // The chapter the voice is leaving, read before the content swaps: a
    // chapter that plays out hands on to the next while the reader follows it,
    // and that arrival is a page turn, not a jump.
    val leavingSurahId = rememberUpdatedState(renderedSurahId)
    // A chapter that has played out has no now-playing at all (the player
    // clears it on STATE_ENDED), so the voice that was following is named by
    // the chapter that just finished, remembered until the hand-off uses it.
    var finishedSurahSeen by remember { mutableIntStateOf(0) }
    LaunchedEffect(playerState.finishedSurahId, playerState.nowPlaying?.surahId) {
        val finished = playerState.finishedSurahId
        val playing = playerState.nowPlaying?.surahId
        when {
            // Only a hand-off turns for a finished voice; with Play on off a
            // finished chapter is just a chapter, and nothing is following it.
            finished != null && settings.autoplayNextChapter -> finishedSurahSeen = finished
            // New playback has begun: the finished voice is history.
            playing != null && playing != finishedSurahSeen -> finishedSurahSeen = 0
        }
    }
    val followingVoiceNow = rememberUpdatedState(
        followPlayback && (
            playerState.nowPlaying?.surahId.let { it == renderedSurahId || it == surahId } ||
                finishedSurahSeen == renderedSurahId
            ),
    )
    val followPlaybackNow = rememberUpdatedState(followPlayback)
    var mushafChapterTurnLeaf by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(mushafOpeningPage) {
        val page = mushafOpeningPage ?: return@LaunchedEffect
        if (mushafPagerState.currentPage == page) return@LaunchedEffect
        val catalog = mushafCatalog ?: return@LaunchedEffect
        // Whether this is a chapter change under a following reader is read
        // before the content can swap; whether the turn is still wanted is
        // asked again after the font wait, below.
        val chapterChanged = mushafMode && leavingSurahId.value != surahId
        // So is the chapter that played out: the next one may already be heard
        // by the time the fonts are in, and that forgets it.
        val handedOnFrom = finishedSurahSeen
        withContext(Dispatchers.Default) {
            MushafQcfFonts.preload(
                activityContext,
                mushafFontPreloadPages(page, catalog.pageCount),
                catalog.riwaya,
            )
        }
        val handOff = chapterChanged &&
            mushafPagerState.currentPage != page &&
            mushafChapterHandOffTurns(
                currentLeafIndex = mushafPagerState.currentPage,
                targetLeafIndex = page,
                followingVoice = followingVoiceNow.value,
            )
        val staysPut = chapterChanged && !handOff && mushafHandOffLeavesLeaf(
            finishedSurahId = handedOnFrom,
            openedSurahId = surahId,
            followingVoice = followPlaybackNow.value,
            leafSurahIds = (
                englishBook?.leaf(mushafPagerState.currentPage)?.verses
                    ?: catalog.page(leafPage(mushafPagerState.currentPage))?.ayahKeys
                ).orEmpty().mapTo(mutableSetOf()) { it.first },
        )
        finishedSurahSeen = 0
        if (staysPut) return@LaunchedEffect
        if (handOff) mushafChapterTurnLeaf = page else mushafPagerState.scrollToPage(page)
    }
    // Each layout hands the other the location under the reader. Without this,
    // switching to the mushaf reopened the route's original leaf, while
    // switching back exposed the hidden list's stale position.
    var lastScrollAyah by remember(renderedSurahId) {
        mutableIntStateOf(
            startAyah?.coerceAtLeast(1) ?: scrolledAyah.value.coerceAtLeast(1),
        )
    }
    LaunchedEffect(mushafMode, renderedSurahId) {
        if (!mushafMode) {
            snapshotFlow { scrolledAyah.value }
                .collect { ayah -> if (ayah >= 1) lastScrollAyah = ayah }
        }
    }
    var previousMushafMode by remember { mutableStateOf(mushafMode) }
    LaunchedEffect(mushafMode, mushafCatalog, renderedSurahId) {
        if (previousMushafMode == mushafMode) return@LaunchedEffect
        val catalog = mushafCatalog
        if (mushafMode && catalog == null) return@LaunchedEffect
        previousMushafMode = mushafMode
        if (mushafMode) {
            catalog ?: return@LaunchedEffect
            val word = activeWordState.value.takeIf {
                followPlayback && isThisSurahPlaying
            }
            val targetPage = when {
                word != null -> catalog.readingPageOf(
                    renderedSurahId,
                    word.ayah,
                    word.wordPosition,
                    wholeVerses = mushafWholeVerses,
                )
                followPlayback && isThisSurahPlaying && activeBasmalah == true ->
                    catalog.firstPageOf(renderedSurahId)
                followPlayback && isThisSurahPlaying && activeAyah != null ->
                    catalog.pageOf(renderedSurahId, activeAyah, 1)
                else -> catalog.pageOf(renderedSurahId, lastScrollAyah, 1)
            }
            val leaves = englishBook?.leafCount ?: catalog.pageCount
            val targetAyah = word?.ayah ?: activeAyah ?: lastScrollAyah
            val page = mushafLeafIndex(
                englishBook?.leafOfVerse(renderedSurahId, targetAyah, targetPage)
                    ?: (targetPage - 1),
                leaves,
            )
            withContext(Dispatchers.Default) {
                MushafQcfFonts.preload(
                    activityContext,
                    mushafFontPreloadPages(page, catalog.pageCount),
                    catalog.riwaya,
                )
            }
            mushafPagerState.scrollToPage(page)
        } else {
            val target = if (followPlayback && isThisSurahPlaying) {
                playbackFocusTarget
            } else {
                catalog?.page(mushafPagerState.currentPage + 1)
                    ?.ayahKeys
                    ?.filter { it.first == renderedSurahId }
                    ?.minOfOrNull { it.second }
            }
            target?.let { focusController.focus(it, animate = false) }
        }
    }
    var followWasEnabled by remember { mutableStateOf(followEnabled) }
    /** Last target we already homed onto while follow stayed on. Skips
     * re-focus when activeAyah flickers null→same during seeks. */
    var lastFollowFocusTarget by remember { mutableStateOf<Int?>(null) }
    /** Word tap whose Media3 seek has not yet named this ayah. */
    var pendingWordTapAyah by remember { mutableStateOf<Int?>(null) }

    // Continue Listening tracks recited ayahs without driving scroll.
    //
    // Keyed on the *playing media item*, never [playbackFocusTarget]: that
    // target is fade-led, so it names the next verse up to InkEngine.fadeLeadMs
    // before a note of it is heard. Persisting it meant pausing inside the lead
    // recorded a verse the listener never reached — breaking the repository's
    // "only verses actually recited" contract. Ayah 0 is the basmalah lead-in
    // and is filtered by the >= 1 guard.
    LaunchedEffect(listeningAyah, isThisSurahPlaying, playerState.isPlaying) {
        if (listeningAyah != null && listeningAyah >= 1 &&
            isThisSurahPlaying && playerState.isPlaying
        ) {
            viewModel.onListenedAyah(listeningAyah)
        }
    }

    LaunchedEffect(
        playbackFocusTarget,
        followPlayback,
        isThisSurahPlaying,
        mushafMode,
        pendingWordTapAyah,
    ) {
        if (mushafMode) return@LaunchedEffect
        if (!followPlayback) {
            followWasEnabled = false
            lastFollowFocusTarget = null
            pendingWordTapAyah = null
            return@LaunchedEffect
        }
        // Playlist finished (nowPlaying cleared at STATE_ENDED): leave the page
        // on the last word — re-homing the final verse pins its top and feels
        // like a random scroll-up at the end of the surah.
        if (!isThisSurahPlaying) return@LaunchedEffect
        val target = playbackFocusTarget ?: return@LaunchedEffect
        if (ReaderInteraction.wordTapAwaitingSeek(target, pendingWordTapAyah)) {
            return@LaunchedEffect
        }
        if (pendingWordTapAyah == target) {
            pendingWordTapAyah = null
            lastFollowFocusTarget = target
            followWasEnabled = true
            return@LaunchedEffect
        }
        val justEnabled = !followWasEnabled
        followWasEnabled = true
        if (ReaderInteraction.shouldRestoreWordBeforeVerseHome(
                verseHomeRequested = justEnabled,
                playingAyahHasLiveTallGeometry =
                    listeningAyah?.let(focusController::exceedsViewport) == true,
            )
        ) {
            // Play / return-follow inside a long ayah: the active word is the
            // destination. Never glide backward to line one before going there.
            lastFollowFocusTarget = target
            restoreFocusGeneration++
            return@LaunchedEffect
        }
        // Same verse still following: word-band keep-in-view owns the camera.
        // Re-homing here fights mid-verse position after pause/play/FF/back.
        if (!ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = target,
                justEnabledFollow = justEnabled,
                lastHomedTarget = lastFollowFocusTarget,
            )
        ) {
            return@LaunchedEffect
        }
        lastFollowFocusTarget = target
        focusController.focus(target, animate = true, preRoll = justEnabled)
    }

    // A reciter can restart the whole ayah inside one audio item. The ayah key
    // does not change, so observe the sparse word state without making the
    // screen recompose on every word and restore the verse's top anchor once.
    LaunchedEffect(isThisSurahPlaying, interaction, labFocusEnabled) {
        if (!isThisSurahPlaying || !followPlayback) {
            return@LaunchedEffect
        }
        var wasAtRepeatStart = false
        snapshotFlow { activeWordState.value }.collect { word ->
            if (!followPlayback) return@collect
            val repeatAyah = word?.takeIf {
                FocusEngine.startsFullAyahRepeat(
                    wordPosition = it.wordPosition,
                    isRepeat = it.isRepeat,
                    repeatStart = it.repeatStart,
                )
            }?.ayah
            if (repeatAyah != null && !wasAtRepeatStart) {
                focusController.focus(repeatAyah, animate = true)
            }
            wasAtRepeatStart = repeatAyah != null
        }
    }

    // Opening from "Continue listening": settle on the saved ayah once. The
    // scrolling list does not exist in Mushaf mode; treating it as the focus
    // authority there left this coroutine waiting on a viewport forever.
    LaunchedEffect(uiState.content, mushafMode) {
        initialFocusSettled = false
        val content = uiState.content
        if (content != null) {
            if (mushafMode) {
                initialFocusSettled = true
                return@LaunchedEffect
            }
            if (!didInitialScroll) {
                didInitialScroll = true
                // A different verse in this paused playlist was seeded into
                // pendingJump above; that path both focuses it and moves the
                // held media item without starting playback.
                if (requestedJumpAyah == 0 &&
                    startAyah != null && startAyah in 1..content.ayahs.size
                ) {
                    focusController.focus(startAyah, animate = false)
                }
            }
            initialFocusSettled = true
        }
    }

    // Offer the rail lesson only as a chapter settles. Enabling the developer
    // gate over an already-open reader waits for the next chapter opening.
    // Still restarted by every move of the rail — the lesson waits for it to
    // sit still — but the centre is followed here, not as a composition key.
    LaunchedEffect(
        uiState.content?.surah?.id,
        initialFocusSettled,
        chapterAdvancing,
        verseRevealForSurah,
    ) {
        snapshotFlow { ayahRailTipCenterY }.collectLatest { centerY ->
            if (!initialFocusSettled || !centerY.isFinite() ||
                chapterAdvancing || verseRevealForSurah != 0 || recitingActive
            ) {
                return@collectLatest
            }
            delay(320)
            if (viewModel.shouldShowAyahRailTip() && !bookmarkNoteTipOpen) {
                ayahRailTipOpen = true
            }
        }
    }

    // Verse focus alone is not enough for a paused long ayah: its adaptive
    // anchor deliberately shows line one, while the held word may be many
    // screens lower. On initial open, foreground resume, and display reflow,
    // restore the exact active word once. Continuous tracking remains play-only
    // so an ended playlist cannot snap from the final word back to word one.
    LaunchedEffect(
        restoreFocusGeneration,
        initialFocusSettled,
        uiState.content?.surah?.id,
        isThisSurahPlaying,
        followPlayback,
        mushafMode,
    ) {
        val content = uiState.content
        if (mushafMode || !initialFocusSettled || content == null ||
            !isThisSurahPlaying || !followPlayback
        ) {
            return@LaunchedEffect
        }
        val playlistAyah = playerState.nowPlaying?.ayah?.takeIf { it >= 1 }
            ?: return@LaunchedEffect
        // An explicit word-search open owns its requested orange hit on the
        // first pass; a later app resume may restore playback normally.
        if (restoreFocusGeneration == 1 && startWordPosition != null) return@LaunchedEffect
        // The highlight StateFlow retains its last value while the lifecycle is
        // stopped. If playback was paused from outside the app, wait through one
        // 250 ms paused poll so a same-ayah stale word cannot win this restore.
        if (!playerState.isPlaying) delay(HELD_WORD_REFRESH_MS)
        val word = snapshotFlow { activeWordState.value }
            .first { it?.ayah == playlistAyah }
            ?: return@LaunchedEffect
        if (word.ayah !in 1..content.surah.ayahCount) return@LaunchedEffect
        // If the ayah is wholly offscreen, materialize it first. When a tall
        // ayah is already attached, skip the top-anchor pass to avoid the old
        // up/down stutter and let the word correction move directly.
        if (!focusController.isLaidOut(word.ayah)) {
            focusController.focus(word.ayah, animate = false)
            withFrameNanos { }
        }
        wordFocusRequest = WordFocusRequest(
            generation = restoreFocusGeneration,
            ayah = word.ayah,
            wordPosition = word.wordPosition,
            activation = word.activation,
        )
    }

    // Home word-search hit: repeated full-word orange breaths on the
    // matched word once the verse is on screen. The wash itself lives in the
    // word unit / Hafs bloom; this effect only gates which word is active.
    var searchFlashAyah by remember { mutableStateOf<Int?>(null) }
    var searchFlashWord by remember { mutableStateOf<Int?>(null) }
    var searchFlashWords by remember { mutableStateOf(emptySet<Int>()) }
    var searchFocusActive by remember { mutableStateOf(false) }
    val readerSheetSettledNow = rememberUpdatedState(readerSheetSettled)
    LaunchedEffect(
        uiState.content?.surah?.id,
        mushafMode,
        mushafOpeningPage,
        startAyah,
        startWordPosition,
        startWordPositions,
        startSearchText,
    ) {
        searchFlashAyah = null
        searchFlashWord = null
        searchFlashWords = emptySet()
        searchFocusActive = false
        val ayah = startAyah
        val word = startWordPosition
        val content = uiState.content
        if (ayah == null || word == null || content == null) {
            return@LaunchedEffect
        }
        if (content.surah.id != surahId) return@LaunchedEffect
        if (ayah !in 1..content.ayahs.size) return@LaunchedEffect
        val ayahWords = content.ayahs[ayah - 1].words
        if (word > 0 && ayahWords.none { it.position == word }) return@LaunchedEffect
        val words = SearchHitFlash.wordTargets(
            primary = word,
            requested = startWordPositions,
            available = ayahWords.mapTo(linkedSetOf()) { it.position },
            mushafMode = mushafMode,
        )
        if (word == 0 && startSearchText.isNullOrBlank()) return@LaunchedEffect
        val targetPage = mushafOpeningPage
        if (mushafMode && targetPage == null) return@LaunchedEffect
        snapshotFlow {
            SearchHitFlash.isTargetSettled(
                mushafMode = mushafMode,
                scrollingVerseSettled = initialFocusSettled,
                mushafLeafSettled = targetPage != null &&
                    !mushafPagerState.isScrollInProgress &&
                    mushafPagerState.layoutInfo.visiblePagesInfo.any { it.index == targetPage },
            )
        }.first { it }
        snapshotFlow { readerSheetSettledNow.value() }.first { it }
        withFrameNanos { }
        delay(SearchHitFlash.START_DELAY_MS)
        searchFlashAyah = ayah
        searchFlashWord = word
        searchFlashWords = words
        searchFocusActive = true
        delay(SearchHitFlash.totalMs())
        searchFocusActive = false
        delay(SearchHitFlash.FOCUS_FADE_MS.toLong())
        searchFlashAyah = null
        searchFlashWord = null
        searchFlashWords = emptySet()
    }

    // Reading-mode / display toggles reflow every ayah's height. LazyList keeps
    // the same *item index* at the top while the pinned verse drifts away under
    // the reading line — so re-home onto whichever ayah the reader was looking
    // at (or following) once the new layout has measured.
    //
    // [stickyAyah] is only updated while the layout signature is stable, so the
    // reflow composition that fires this effect still carries the pre-change
    // verse rather than the already-drifted read-out.
    val layoutSignature = listOf(
        settings.readingMode,
        settings.readingLayout,
        settings.verseNumberScript,
        settings.pageNumberScript,
        settings.showWordGloss,
        settings.showTransliteration,
        settings.showTranslation,
        settings.fontScale,
    )
    var lastLayoutSignature by remember { mutableStateOf(layoutSignature) }
    var lastReadingLayout by remember { mutableStateOf(settings.readingLayout) }
    var stickyAyah by remember { mutableIntStateOf(1) }
    var layoutFocusSeeded by remember { mutableStateOf(false) }
    val playbackOwnsReflow = followPlayback && isThisSurahPlaying
    val latestListeningAyah = rememberUpdatedState(listeningAyah)
    SideEffect {
        if (layoutSignature == lastLayoutSignature) {
            stickyAyah = ReaderInteraction.layoutStickyAyah(
                playbackOwnsFocus = playbackOwnsReflow,
                playingAyah = listeningAyah,
                scrolledAyah = scrolledAyah.value,
            ).coerceIn(1, lastAyahNumber)
        }
    }
    LaunchedEffect(layoutSignature, playbackOwnsReflow) {
        if (!layoutFocusSeeded) {
            // First composition matches the initial settle above; don't fight it.
            layoutFocusSeeded = true
            lastLayoutSignature = layoutSignature
            lastReadingLayout = settings.readingLayout
            return@LaunchedEffect
        }
        // Layout-to-layout location transfer above owns this change. Running
        // the LazyList reflow recovery as well would restore its hidden stale
        // ayah a beat later and undo the leaf-to-scroll handoff.
        if (lastReadingLayout != settings.readingLayout) {
            lastReadingLayout = settings.readingLayout
            lastLayoutSignature = layoutSignature
            return@LaunchedEffect
        }
        // A playback-ownership change restarts an in-flight reflow recovery so
        // its older manual-reading target cannot scroll after Play. If no
        // layout change is pending, playback follow already owns the move.
        // Two frames + a short beat so sibling ayahs finish remasuring before
        // we glide against the final geometry (otherwise the home lands on a
        // height that is still shifting).
        withFrameNanos { }
        withFrameNanos { }
        delay(48)
        val playingAyah = latestListeningAyah.value
        val recovery = ReaderInteraction.layoutReflowRecovery(
            layoutChanged = layoutSignature != lastLayoutSignature,
            playbackOwnsFocus = playbackOwnsReflow,
            playingAyah = playingAyah,
            stickyAyah = stickyAyah.coerceIn(1, lastAyahNumber),
            playingAyahHasLiveTallGeometry =
                playingAyah?.let(focusController::exceedsViewport) == true,
        ) ?: return@LaunchedEffect
        if (!recovery.restoreWordDirectly) {
            focusController.focus(recovery.focusAyah, animate = true, preRoll = false)
        }
        // Tall playback ayahs go straight to their current word; other reflows
        // restore it after the verse-level anchor settles.
        restoreFocusGeneration++
        lastLayoutSignature = layoutSignature
    }

    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(search.active) {
        if (search.active) searchFocus.requestFocus() else keyboard?.hide()
    }
    LaunchedEffect(recitingActive, search.active) {
        if (recitingActive && search.active) {
            focusManager.clearFocus()
            keyboard?.hide()
            // Keep the field on the page until the header's ink has faded.
            delay(ChromeRecedeMs.toLong())
            search.close()
        }
    }
    val bookmarkTipSide = if (settings.ayahSelectorSide == AyahSelectorSide.RIGHT) {
        AyahSelectorSide.LEFT
    } else {
        AyahSelectorSide.RIGHT
    }
    val bookmarkTipHasTarget = bookmarkNoteTipRibbonCenterY.isFinite()
    val bookmarkGuidePresent = (bookmarkNoteTipVisible || bookmarkNoteTipRendered) &&
        bookmarkTipHasTarget
    val railGuidePresent = (ayahRailTipVisible || ayahRailTipRendered) &&
        ayahRailTipHasTarget
    val contextualGuideVisible =
        (bookmarkNoteTipVisible && bookmarkTipHasTarget) || ayahRailTipVisible
    val contextualGuideRendered = bookmarkGuidePresent || railGuidePresent
    val contextualGuideTargetSide = if (bookmarkGuidePresent) {
        bookmarkTipSide
    } else {
        settings.ayahSelectorSide
    }
    // The bar is always the playing chapter's. From any other page it acts on
    // that voice and leaves the page alone; a tap on a word starts this one.
    fun playFromBar() {
        if (backToPlayingSurah != null) {
            viewModel.player.togglePlayPause()
        } else if (isThisSurahPlaying) {
            if (playerState.offersPause) {
                viewModel.player.togglePlayPause()
            } else {
                dispatch(ReaderInteractionEvent.EnableFollow)
                if (requestedJumpAyah > 0) {
                    viewModel.playLoadedFromAyah(selectedPlaybackAyah())
                } else {
                    viewModel.player.togglePlayPause()
                }
            }
        } else {
            dispatch(ReaderInteractionEvent.EnableFollow)
            viewModel.playFromAyah(selectedPlaybackAyah())
        }
    }
    fun stepBackwardFromBar() {
        if (backToPlayingSurah != null) return viewModel.fastBackwardElsewhere()
        val target = viewModel.fastBackward() ?: return
        if (mushafMode) mushafTransportTarget = target
    }
    fun stepForwardFromBar() {
        if (backToPlayingSurah != null) return viewModel.player.next()
        val target = viewModel.fastForward() ?: return
        if (mushafMode) mushafTransportTarget = target
    }
    fun repeatFromBar() {
        if (backToPlayingSurah != null) viewModel.cycleRepeatElsewhere() else showRepeatDialog = true
    }
    val voiceLoaded = playerState.nowPlaying != null || backToPlayingSurah != null
    val host = playbackHost
    if (host != null) {
        val pinHere = playbackPinned && !mushafMode && !gathering
        if (!pinHere) {
            if (host.player != null) host.player = null
        } else {
            if (host.player != playerState) host.player = playerState
            if (host.reciterName != uiState.currentReciter?.name.orEmpty()) {
                host.reciterName = uiState.currentReciter?.name.orEmpty()
            }
            if (host.enabled != !contextualGuideOpen) host.enabled = !contextualGuideOpen
            if (host.voiceLoaded != voiceLoaded) host.voiceLoaded = voiceLoaded
            if (host.backToPlaying != offersBackToPlaying) host.backToPlaying = offersBackToPlaying
            SideEffect {
                // The float is read when the bar draws, not while this sheet composes.
                host.chromeAlpha = { chromeAlpha.value }
                host.onPlayPause = ::playFromBar
                host.onFastBackward = ::stepBackwardFromBar
                host.onFastForward = ::stepForwardFromBar
                host.onRepeatClick = ::repeatFromBar
                host.onSpeed = viewModel::cycleSpeed
                host.onReciterClick = onOpenSettings
                host.onDismissError = viewModel.player::clearError
                host.onBackToPlaying = ::returnToPlaying
                host.onSelectCurrentVerse = ::selectCurrentVerse
            }
        }
    }
    // Hoisted out of the Scaffold content so a tap on the bars, which the
    // content slot does not reach, can close the open wheel too.
    var ayahSelectorExpanded by remember { mutableStateOf(false) }
    var ayahSelectorDismissRequests by remember { mutableIntStateOf(0) }
    // Back closes the wheel before it leaves the reader. Registered after the
    // root's stack handlers, so it wins while the wheel is open.
    BackHandler(enabled = ayahSelectorExpanded) { ayahSelectorDismissRequests += 1 }
    // The rail is composed only with content, outside the Mushaf and outside a
    // note being written. Whenever it cannot be, the wheel is closed too, or the
    // hoisted flag would leave the bars dimmed with no rail to clear it.
    val railComposable = uiState.content != null && !mushafMode && editingAnnotationAyah == 0
    LaunchedEffect(railComposable) {
        if (!railComposable) ayahSelectorExpanded = false
    }
    // Outside the content slot, so a reset while content is away (above) still
    // reaches the root.
    LaunchedEffect(ayahSelectorExpanded) {
        onAyahSelectorExpandedChange(ayahSelectorExpanded)
    }
    LaunchedEffect(ayahWheelDismissSignal) {
        if (ayahWheelDismissSignal > 0 && ayahSelectorExpanded) ayahSelectorDismissRequests += 1
    }
    val header = remember { ReaderHeaderState() }
    // Mushaf has no header: there the same panel rises from the transport.
    val panelFrom = if (mushafMode) PaperPanelFrom.PLAYER_BAR else PaperPanelFrom.HEADER
    // Playback and search both take the header's chrome, so its panel goes too;
    // and a layout changed from elsewhere takes away the bar it came from. The
    // repeat sheet covers it, and must have Back to itself.
    LaunchedEffect(recitingActive, search.active, gathering, mushafMode, showRepeatDialog) {
        header.close()
        playbackHost?.quickSettings?.close()
    }
    // The Mushaf cannot gather, so the mode must not go on there unseen.
    LaunchedEffect(mushafMode, gathering) { if (mushafMode && gathering) onShareCancel() }
    // Turned away from, the reader folds it, or its Back would answer on the
    // sheet turned to.
    val sheetSettled by rememberUpdatedState(readerSheetSettled)
    LaunchedEffect(header) { snapshotFlow { sheetSettled() }.collect { if (!it) header.close() } }
    // One raised panel at a time, over the Mushaf's transport.
    playbackHost?.reciterPicker?.let { picker ->
        LaunchedEffect(picker.open) { if (picker.open) header.close() }
        LaunchedEffect(header.isOpen) { if (header.isOpen) picker.open = false }
    }
    BackHandler(enabled = header.isOpen) { header.back() }
    val readerPanels: @Composable (ClosedRange<Dp>, Modifier) -> Unit = { room, panelModifier ->
        ReaderHeaderPanels(
            state = header,
            from = panelFrom,
            room = room,
            settings = settings,
            chapter = {
                (if (mushafMode) mushafLeafSurahId.value else null) ?: uiState.content?.surah?.id
            },
            onUpdate = viewModel.settings::update,
            // The Mushaf's leaf has no way to gather verses.
            onShare = onStartGather.takeUnless { mushafMode || gathering },
            onOpenSettings = onOpenSettings,
            modifier = panelModifier,
        )
    }
    playbackHost?.let { host ->
        val quickPanels: @Composable (ClosedRange<Dp>, Modifier) -> Unit = { room, panelModifier ->
            ReaderHeaderPanels(
                state = host.quickSettings,
                from = PaperPanelFrom.PLAYER_BAR,
                room = room,
                settings = settings,
                chapter = {
                    (if (mushafMode) mushafLeafSurahId.value else null) ?: uiState.content?.surah?.id
                },
                onUpdate = viewModel.settings::update,
                onShare = onStartGather.takeUnless { mushafMode || gathering },
                onOpenSettings = onOpenSettings,
                reciterPicks = host.reciterPicks,
                onSelectReciter = { reciter ->
                    host.onSelectReciter(reciter)
                    scope.launch {
                        delay(ReciterPickerSettleMs)
                        host.quickSettings.close()
                    }
                },
                onViewAllReciters = {
                    host.quickSettings.close()
                    host.onViewAllReciters()
                },
                showReciter = true,
                modifier = panelModifier,
            )
        }
        val quickPanelsNow = rememberUpdatedState(quickPanels)
        val stableQuickPanels = remember(host) {
            @Composable { room: ClosedRange<Dp>, panelModifier: Modifier ->
                quickPanelsNow.value(room, panelModifier)
            }
        }
        SideEffect {
            host.quickSettingsEnabled = settings.useQuickSettings
            host.quickSettingsPanel = stableQuickPanels
        }
        LaunchedEffect(host.quickSettings.isOpen) {
            if (host.quickSettings.isOpen) {
                header.close()
                host.reciterPicker.open = false
            }
        }
        LaunchedEffect(header.isOpen) {
            if (header.isOpen) host.quickSettings.close()
        }
    }
    val readerTopBar: @Composable () -> Unit = topBar@{
            if (mushafMode) return@topBar
            if (editingAnnotationAyah != 0) {
                // Reclaim the app bar while writing, but keep ink below a
                // visible system status bar. Recitation already hides it.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (recitingActive) 0.dp else statusBarTop),
                )
                return@topBar
            }
            // Unread-style chrome: quiet marks that recede behind the text.
            // As the opening header scrolls off, its medallion and name
            // reappear here in miniature, arriving with the scroll. In search,
            // the bar becomes the search field with match navigation.
            // In Scroll, the icons' ink stands on the text rules (ScrollGrid);
            // the mushaf leaf keeps its own margins.
            val topBarStartShift =
                if (mushafMode) 0.dp else ScrollGrid.MARGIN - ScrollGrid.TOP_BAR_START_INK
            val topBarEndShift =
                if (mushafMode) 0.dp else ScrollGrid.MARGIN - ScrollGrid.TOP_BAR_END_INK
            Box(Modifier.graphicsLayer { alpha = topBarAlpha.value }) {
            CenterAlignedTopAppBar(
                title = {
                    // 0 → 1 as the header's medallion and name scroll under
                    // the bar, so the bar's own copy arrives in step with
                    // the one leaving instead of switching on at a threshold.
                    val headerExit = remember(density) {
                        derivedStateOf {
                            if (listState.firstVisibleItemIndex > 0) {
                                1f
                            } else {
                                val start = with(density) { ScrollGrid.OPENING_HEAD.toPx() }
                                val span = with(density) {
                                    (ScrollGrid.ROSETTE + ScrollGrid.ROSETTE_TO_TITLE + 40.dp)
                                        .toPx()
                                }
                                ((listState.firstVisibleItemScrollOffset - start) / span)
                                    .coerceIn(0f, 1f)
                            }
                        }
                    }
                    val scrolledPastHeader by remember {
                        derivedStateOf { headerExit.value > 0f }
                    }
                    val live = uiState.content?.surah
                    val pinned = pinnedTopNavTitle
                    val mushafSurah = if (mushafMode) {
                        mushafLeafSurahId.value?.let { mushafUi?.surahsById?.get(it) } ?: live
                    } else {
                        null
                    }
                    // While advancing, keep painting the pinned previous
                    // chapter so its fade-out has something to fade.
                    val shown = pinned
                        ?: mushafSurah
                        ?: live?.takeIf { scrolledPastHeader && !chapterAdvancing }
                    val topTitleAlpha by animateFloatAsState(
                        targetValue = when {
                            // Next-chapter advance: always fade the top name away.
                            chapterAdvancing -> 0f
                            mushafMode && (mushafSurah != null || live != null) -> 1f
                            live != null -> 1f
                            else -> 0f
                        },
                        animationSpec = tween(
                            durationMillis = if (chapterAdvancing) 300 else 350,
                            easing = FastOutSlowInEasing,
                        ),
                        label = "topNavTitleAlpha",
                    )
                    // Clear of the field before it slides across.
                    val outOfSearch by animateFloatAsState(
                        targetValue = if (search.active) 0f else 1f,
                        animationSpec = if (search.active) PaperPhysics.inkOut() else PaperPhysics.ink(),
                        label = "topNavTitleOutOfSearch",
                    )
                    if (shown != null) {
                        // Pinned and mushaf titles are already in place; only
                        // the scrolling chapter's follows the header.
                        val followsHeader = pinned == null && !mushafMode
                        val arrivalLift = with(density) { 6.dp.toPx() }
                        OrnateSurahTitle(
                            chapterNumber = shown.id,
                            nameArabic = shown.nameArabic,
                            nameTransliteration = shown.nameTransliteration,
                            ayahCount = shown.ayahCount,
                            sheen = sheen,
                            modifier = Modifier
                                // The bar's name is a way back to the top of the chapter.
                                .quietClickable(
                                    enabled = !mushafMode && !search.active && topTitleAlpha > 0.5f &&
                                        scrolledPastHeader,
                                    role = Role.Button,
                                    onClick = {
                                        backToStartSurah = null
                                        // A second tap mid-glide keeps the place
                                        // the first one left, not a point on the way.
                                        scrollBack = scrollBack ?: ChapterPlace.scrollBackPlace(
                                            surahId = renderedSurahId,
                                            index = listState.firstVisibleItemIndex,
                                            offset = listState.firstVisibleItemScrollOffset,
                                        )
                                        glideList(0)
                                    },
                                )
                                .graphicsLayer {
                                    val t = if (followsHeader) {
                                        FastOutSlowInEasing.transform(headerExit.value)
                                    } else {
                                        1f
                                    }
                                    alpha = topTitleAlpha * outOfSearch * t
                                    translationY = (1f - t) * arrivalLift
                                    val scale = 0.9f + 0.1f * t
                                    scaleX = scale
                                    scaleY = scale
                                },
                        )
                    }
                },
                navigationIcon = {
                    // The arrow rides this sheet through a turn; only recitation
                    // and search change its ink or action.
                    val cross = markProgress(search.active)
                    QuietButton(
                        onClick = { if (search.active) search.close() else onBack() },
                        enabled = search.active || !recitingActive,
                        // Ink on the left text rule. Offset, not padding: the
                        // title slot stays on the centre line.
                        modifier = Modifier
                            .offset(x = topBarStartShift)
                            .semantics {
                                contentDescription = if (search.active) "Close search" else "Back"
                            },
                    ) {
                        BackCloseGlyph(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            cross = { cross.value },
                        )
                    }
                },
                actions = {
                    fun step(by: Int) {
                        if (searchMatches.isEmpty()) return
                        keyboard?.hide()
                        search.index = (currentMatch + by).mod(searchMatches.size)
                    }
                    ReaderHeaderButtons(
                        state = header,
                        enabled = !recitingActive,
                        offersMore = !gathering,
                        arrows = SearchArrows(
                            enabled = searchMatches.isNotEmpty(),
                            onPrevious = { step(-1) },
                            onNext = { step(1) },
                        ).takeIf { search.active },
                        onSearch = {
                            header.close()
                            search.open()
                        },
                        // Ink on the right text rule.
                        modifier = Modifier.offset(x = -topBarEndShift),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
            // Beside the title, not in its slot: the slot is centred on the
            // screen, and the two could not cross there without a jump.
            AnimatedVisibility(
                visible = search.active,
                enter = fadeIn(PaperPhysics.ink()),
                exit = fadeOut(PaperPhysics.inkOut()),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    // Between the cross and the arrows, with the query's own air.
                    .padding(start = 70.dp, end = 96.dp + topBarEndShift),
            ) {
                // The last count, like the last query, fades with the field.
                var tally by remember { mutableStateOf("") }
                if (search.active) {
                    tally = when {
                        searchMatches.isNotEmpty() -> "${currentMatch + 1}/${searchMatches.size}"
                        activeQuery != null -> "0/0"
                        else -> ""
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(TopAppBarDefaults.TopAppBarExpandedHeight),
                ) {
                    BasicTextField(
                        state = search.queryField,
                        // While it leaves, the last query fades with it.
                        enabled = search.active,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { keyboard?.hide() },
                        decorator = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (search.queryField.text.isEmpty()) {
                                    Text(
                                        text = "Find a word…",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                            .copy(alpha = 0.5f),
                                        maxLines = 1,
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            // Only the query travels; the tally fades where it
                            // stands, clear of the arrows.
                            .animateEnterExit(
                                enter = slideInHorizontally(PaperPhysics.sheet()) { it / 4 },
                                exit = slideOutHorizontally(PaperPhysics.sheet()) { it / 4 },
                            )
                            // The marks are centred on the query's cap height,
                            // not its line box: the descender pulls the box's
                            // middle ~2 dp below the line the eye reads.
                            .offset(y = 2.dp)
                            .focusRequester(searchFocus),
                    )
                    Text(
                        text = tally,
                        style = MaterialTheme.typography.labelMedium,
                        color = QuranTheme.ink.muted,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        // Its slot is kept, so the field never jumps as it changes.
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                }
            }
            }
        }
    val readerBottomBar: @Composable () -> Unit = bottomBar@{
            if (mushafMode) return@bottomBar
            // Gather empties the selection as it closes; the bar slides away
            // still showing what it held.
            val shownShareCount = remember { intArrayOf(0) }
            if (gathering) shownShareCount[0] = shareCount
            val gatherBar = remember { MutableTransitionState(gathering) }
            gatherBar.targetState = gathering
            val gatherBarOnPage = gatherBar.currentState || gatherBar.targetState
            val reportGatherBar by rememberUpdatedState(onGatherBarChange)
            DisposableEffect(gatherBarOnPage) {
                reportGatherBar(gatherBarOnPage)
                onDispose { reportGatherBar(false) }
            }
            Box(contentAlignment = Alignment.BottomCenter) {
                // Errors take the reciter name's place in the bar (see
                // ReciterNameButton), so they never add a row above it.
                // Return-to-ayah / Back-to float above the bar (see content).
                if (gathering) {
                    // Play leaves at once; the gather bar rises into its place.
                } else if (playbackPinned) {
                    // The bar is hosted beside the paper stack. Its
                    // measured body includes the return pill, so the last
                    // lines stay clear while that pill opens.
                    val barBody = playbackBarBodyHeight()
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .height(
                                if (barBody > 0.dp) barBody else ChapterPlaybackBodyHeight,
                            ),
                    )
                } else {
                    PlayerBar(
                        state = playerState,
                        voiceLoaded = voiceLoaded,
                        enabled = !contextualGuideOpen,
                        chromeAlpha = { chromeAlpha.value },
                        reciterName = uiState.currentReciter?.name.orEmpty(),
                        onPlayPause = ::playFromBar,
                        onFastBackward = ::stepBackwardFromBar,
                        onFastForward = ::stepForwardFromBar,
                        onRepeatClick = ::repeatFromBar,
                        onSpeed = viewModel::cycleSpeed,
                        onReciterClick = onOpenSettings,
                        onDismissError = viewModel.player::clearError,
                        quickSettingsState = playbackHost?.quickSettings,
                        quickSettingsPanel = if (playbackHost?.quickSettingsEnabled == true) {
                            playbackHost.quickSettingsPanel
                        } else {
                            null
                        },
                        belowReciter = {
                            BackToPlayingRow(
                                visible = offersBackToPlaying && playbackHost != null,
                                chapterLabel = playbackHost?.chapterLabel.orEmpty(),
                                ayahLabel = playbackHost?.ayahLabel.orEmpty(),
                                onClick = { if (!contextualGuideOpen) returnToPlaying() },
                                onDismiss = { if (!contextualGuideOpen) selectCurrentVerse() },
                            )
                        },
                    )
                }
                // Last, so it leaves over the returning player.
                AnimatedVisibility(
                    visibleState = gatherBar,
                    enter = slideInVertically(
                        PaperPhysics.sheet(IntOffset.VisibilityThreshold),
                    ) { it },
                    exit = slideOutVertically(
                        PaperPhysics.mark(IntOffset.VisibilityThreshold),
                    ) { it },
                ) {
                    ShareRibbon(
                        count = shownShareCount[0],
                        preparingText = preparingShareText,
                        preparingImage = preparingShareImage,
                        error = shareError,
                        onCancel = onShareCancel,
                        onShareText = onShareText,
                        onShareImage = onShareImage,
                    )
                }
            }
        }
    ProvideHighlightTimeline(viewModel.highlightSyncState) {
    Box(Modifier.fillMaxSize()) {
    if (!mushafMode) InkFrameRateVote(high = settings.highFrameRateInk || !settings.developerModeEnabled)
    val panelFromNow by rememberUpdatedState(panelFrom)
    Scaffold(
        modifier = Modifier.then(
            if (playbackHost != null) {
                Modifier.foldQuickSettingsOnOutsideTouch(playbackHost.quickSettings)
            } else {
                Modifier
            },
        ).foldOnOutsideTouch(
            key = header,
            onRootTop = { header.rootTopInWindow = it },
            isOutside = { y ->
                header.isOutside(header.rootTopInWindow + y, panelFromNow)
            },
            fold = header::close,
        ),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Box(Modifier.onSizeChanged { header.barHeightPx = it.height }) {
                AyahWheelDismissHost(
                    expanded = ayahSelectorExpanded,
                    onDismiss = { ayahSelectorDismissRequests += 1 },
                    content = readerTopBar,
                )
            }
        },
        bottomBar = {
            // The Mushaf sets its own transport on the paper, so this slot
            // must stay *empty* there, not hold an empty host: Scaffold takes
            // any bottom bar it is given — even a zero-height one — as the
            // thing that clears the navigation bar, and drops the inset. The
            // reading sheet then ran under the gesture pill (or the three
            // buttons), and the leaf was a navigation bar taller than the one
            // MainActivity paginates the English book for.
            if (!mushafMode) {
                AyahWheelDismissHost(
                    // A pinned bar is hosted (and its taps caught) by the root;
                    // this slot only holds its height.
                    expanded = ayahSelectorExpanded && !playbackPinned,
                    onDismiss = { ayahSelectorDismissRequests += 1 },
                    content = readerBottomBar,
                )
            }
        },
    ) { padding ->
        val content = uiState.content
        // Not keyed on surahId: next-chapter handoff updates the sheet id while
        // the flyer is still dissolving — recreating Animatable(0) blanked the
        // whole page (including the flyer) for a frame.
        val readerContentAlpha = remember { Animatable(0f) }
        // Only fade in on cold open / external nav — never when finishing a
        // next-chapter handoff (that used to snap the settled header), and
        // never across a playback-driven chapter swap (hitting play on
        // another chapter's leaf swapped the ink under a composed page; a
        // fade there read as the whole screen flashing out and back).
        LaunchedEffect(content?.surah?.id, startAyah) {
            if (chapterAdvancing || verseRevealForSurah != 0) {
                readerContentAlpha.snapTo(1f)
                DevProfiling.mark("entranceHold s${content?.surah?.id}")
                return@LaunchedEffect
            }
            if (uiState.keepsContentThroughLoad) {
                readerContentAlpha.snapTo(1f)
                viewModel.onKeptContentCommitted()
                DevProfiling.mark("entranceHold s${content?.surah?.id}")
                return@LaunchedEffect
            }
            if (content == null) {
                DevProfiling.mark("contentNull")
                DevProfiling.mark("readerContentAlpha0")
                readerContentAlpha.snapTo(0f)
            } else {
                DevProfiling.mark("entranceFade s${content.surah.id} a$startAyah")
                readerContentAlpha.snapTo(0f)
                readerContentAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = ReaderEntranceFadeMs,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        }
        // Hold full opacity while the continuous advance is in flight.
        LaunchedEffect(chapterAdvancing) {
            if (chapterAdvancing) readerContentAlpha.snapTo(1f)
        }
        if (content == null) {
            // Blank paper, not a spinner. A chapter takes a moment to come off
            // the disk, and a Material wheel spinning on the leaf is exactly the
            // chrome this reader does not have — and the wheel is what made the
            // page seem to appear out of nowhere, because the eye was fixed on
            // a moving thing that vanished the instant the text arrived. Empty
            // paper waits quietly, and the text settles onto it.
            DevProfiling.mark("blankPaper s$surahId")
            Box(Modifier.fillMaxSize())
            return@Scaffold
        }

        LaunchedEffect(editingAnnotationAyah) {
            if (editingAnnotationAyah != 0) ayahSelectorExpanded = false
            dispatch(ReaderInteractionEvent.SetAnnotating(editingAnnotationAyah != 0))
        }
        // Shared with settle / list rubber-band (defined before advance uses it).
        val pullRubberMaxPx = with(density) { 56.dp.toPx() }
        // Previous pull shoves the list down by this much at full fill — matches
        // the previous-chrome band height so the invitation is fully exposed.
        val previousPullRubberMaxPx = with(density) { 156.dp.toPx() }
        val previousExitScrollPx = with(density) { 360.dp.toPx() }
        // Header travel into place — enough to read as a settle, not a leap.
        val previousEnterScrollPx = with(density) { 48.dp.toPx() }

        fun advanceToPreviousChapter(prevId: Int) {
            if (chapterAdvancing) return
            if (uiState.previousSurah?.id != prevId) return
            chapterAdvancing = true
            scope.launch {
                val pullAtRelease = previousChapterPull.coerceIn(0f, 1f)
                val rubberAtRelease =
                    previousChapterPullOffset(pullAtRelease, previousPullRubberMaxPx)

                previousChapterPullArmed = false
                dispatch(ReaderInteractionEvent.ChapterAdvanceStarted)
                previousExitStartRubberPx = rubberAtRelease
                previousPageExit.snapTo(0f)
                previousPageEnter.snapTo(1f)
                // The exit owns the held pose even before its first animation frame.
                previousExiting = true
                previousChapterPull = 0f

                val prepared = viewModel.materialize(prevId)
                if (prepared == null) {
                    previousExiting = false
                    chapterAdvancing = false
                    return@launch
                }

                // 1) Current page continues down from the rubber pose and fades.
                previousPageExit.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = chapterAdvanceEasing,
                    ),
                )

                // Install under the fully faded exit before starting the arrival.
                previousPageEnter.snapTo(0f)
                verseEnterFromAbove = true
                verseRevealForSurah = prevId
                verseReveal.snapTo(0f)
                viewModel.installPrepared(prepared)
                listState.scrollToItem(0)
                withFrameNanos { }
                withFrameNanos { }

                previousExiting = false
                previousPageExit.snapTo(0f)
                // Header and verses arrive together, with a small verse offset.
                val revealJob = launch {
                    if (verseRevealForSurah == prevId) {
                        verseReveal.animateTo(1f, tween(360, easing = chapterAdvanceEasing))
                    }
                }
                // 3) Previous header fades and eases downward into place.
                previousPageEnter.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 360,
                        easing = chapterAdvanceEasing,
                    ),
                )

                revealJob.join()
                if (verseRevealForSurah == prevId) {
                    verseRevealForSurah = 0
                }
                verseEnterFromAbove = false
                onOpenPreviousChapter(prevId)
                withFrameNanos { }
                withFrameNanos { }
                chapterAdvancing = false
            }
        }

        fun advanceToNextChapter(nextId: Int, playOnArrival: Boolean = false) {
            if (chapterAdvancing) {
                if (playOnArrival) onChapterHandOffDeclined(nextId)
                return
            }
            val next = uiState.nextSurah?.takeIf { it.id == nextId } ?: run {
                if (playOnArrival) onChapterHandOffDeclined(nextId)
                return
            }
            // Pointer release and pre-fling may arrive before the next frame.
            chapterAdvancing = true
            scope.launch {
                // Autoplay's hand-off owes the next chapter its start; if this
                // coroutine ends before it has been given (the reader closed
                // mid-flight), the caller loads it instead.
                var handedOn = false
                try {
                // Pin the top-nav title while we still have the previous surah
                // (user is usually past the header at the chapter end).
                val prev = uiState.content?.surah
                if (prev != null && listState.firstVisibleItemIndex > 0) {
                    pinnedTopNavTitle = prev
                }
                // Capture rubber-band lift BEFORE clearing pull so the fly can
                // continue upward from the finger's release point.
                val pullAtRelease = nextChapterPull.coerceIn(0f, 1f)
                val rubberAtRelease =
                    pullRubberMaxPx * sin(pullAtRelease * PI.toFloat() * 0.5f)
                val morphAtRelease =
                    headerMorph.value.coerceAtLeast(pullAtRelease * 0.4f)

                // One frame so onGloballyPositioned still reflects the rubbered
                // layout (do not zero pull yet).
                withFrameNanos { }
                val startY = footerOpeningRootY
                val endY = readerRootY +
                    with(density) {
                        (padding.calculateTopPadding() + 32.dp).toPx()
                    }

                // Keep pull at release for one more frame so the list doesn't
                // drop; fly takes over translation via startLiftPx.
                nextChapterPullArmed = false
                dispatch(ReaderInteractionEvent.ChapterAdvanceStarted)
                headerMorph.snapTo(morphAtRelease)

                val prepared = viewModel.materialize(nextId)
                if (prepared == null) {
                    nextChapterPull = 0f
                    headerMorph.snapTo(0f)
                    chapterAdvancing = false
                    if (playOnArrival) { handedOn = true; onChapterHandOffDeclined(nextId) }
                    return@launch
                }

                if (!startY.isNaN()) {
                    // Continue from the rubber-band pose — never snap back down.
                    flyingHeader = FlyingChapterHeader(
                        surah = next,
                        startYInRoot = startY,
                        endYInRoot = endY,
                        startLiftPx = rubberAtRelease,
                    )
                    flyProgress.snapTo(0f)
                    // Now safe to clear pull: advance lift owns list translation.
                    nextChapterPull = 0f
                    // The overlay takes sole ownership in this composition.
                    launch {
                        headerMorph.animateTo(
                            1f,
                            tween(280, easing = chapterAdvanceEasing),
                        )
                    }
                    // Flyer carries the opening to the header slot; list
                    // graphicsLayer (exitingPreviousPage) scrolls/fades the
                    // previous verses out on the same flyProgress.
                    flyProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 480,
                            easing = chapterAdvanceEasing,
                        ),
                    )
                } else {
                    nextChapterPull = 0f
                    // No position — still fade invitation chrome before swap.
                    headerMorph.animateTo(
                        1f,
                        tween(220, easing = chapterAdvanceEasing),
                    )
                }

                // Keep the entire opening on the overlay until the real header
                // has laid out at the same position. Crossfading identical ink
                // dips its opacity (two half-alpha layers only cover 75%).
                verseEnterFromAbove = false
                verseRevealForSurah = nextId
                verseReveal.snapTo(0f)
                viewModel.installPrepared(prepared)
                listState.scrollToItem(0)
                // Two frames so the new LazyColumn lays out at scroll 0 under
                // the still-visible flyer before transferring ownership.
                withFrameNanos { }
                withFrameNanos { }
                flyingHeader = null
                // Reset flyer animatables only after the overlay has left the tree.
                withFrameNanos { }
                flyProgress.snapTo(0f)
                headerMorph.snapTo(0f)
                // Sync the sheet id under the entrance hold so surahId/startAyah
                // prop changes cannot interrupt the handoff composition.
                onOpenNextChapter(nextId)
                withFrameNanos { }
                withFrameNanos { }
                chapterAdvancing = false
                // Top-nav pin has finished fading (or was never set).
                pinnedTopNavTitle = null
                // Autoplay's hand-off: the chapter has arrived, so it starts —
                // with its basmalah, following the voice from the first word.
                if (playOnArrival) {
                    handedOn = true
                    dispatch(ReaderInteractionEvent.EnableFollow)
                    viewModel.playFromAyahWord(1, null)
                }

                // Verses fade and rise in as soon as the header has landed.
                if (verseRevealForSurah != nextId) return@launch
                verseReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 360,
                        easing = chapterAdvanceEasing,
                    ),
                )
                if (verseRevealForSurah == nextId) {
                    verseRevealForSurah = 0
                }
                } finally {
                    if (playOnArrival && !handedOn) {
                        chapterAdvancing = false
                        onChapterHandOffDeclined(nextId)
                    }
                }
            }
        }

        // Autoplay reached the end of this chapter: take the same transition
        // a pull takes, and start the next chapter once it has landed.
        LaunchedEffect(chapterHandOffNext) {
            val nextId = chapterHandOffNext.takeIf { it != 0 } ?: return@LaunchedEffect
            if (content.surah.id == nextId || uiState.nextSurah?.id != nextId || chapterAdvancing) {
                onChapterHandOffDeclined(nextId)
                return@LaunchedEffect
            }
            // Claiming clears the request, which is this effect's own key and
            // cancels it: the transition runs in the screen's scope instead.
            onChapterHandOffClaimed()
            scope.launch {
                // Once claimed, the chapter is owed its start however this
                // ends: a hand that stops the scroll must not strand playback,
                // and neither may the reader leaving before the flight begins.
                var started = false
                try {
                    // The footer's opening is what the header flies up from, so
                    // it has to be on the glass: bring the list's end into view.
                    if (listState.canScrollForward) {
                        try {
                            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1)
                        } catch (e: CancellationException) {
                            // A touch took the list; only the scope ending stops us.
                            coroutineContext.ensureActive()
                        }
                        withFrameNanos { }
                        withFrameNanos { }
                    }
                    started = true
                    advanceToNextChapter(nextId, playOnArrival = true)
                } finally {
                    if (!started) onChapterHandOffDeclined(nextId)
                }
            }
        }

        // If navigation leaves the handoff surah, drop any parked verse state.
        LaunchedEffect(content.surah.id) {
            if (verseRevealForSurah != 0 && verseRevealForSurah != content.surah.id) {
                verseRevealForSurah = 0
                verseEnterFromAbove = false
                verseReveal.snapTo(1f)
            }
        }

        // Bottom/top overscroll → pill progress + elastic rubber-band.
        // Release while fully filled continues into the chapter transition
        // from the finger's pose (never snaps back first). Retract / release
        // below full animates the bar empty (unfills).
        val pullFillThresholdPx = with(density) { 104.dp.toPx() }
        // Previous needs a longer pull than next — small nubs should not fill.
        val previousPullFillThresholdPx = with(density) { 220.dp.toPx() }
        val nextSurahLatest = rememberUpdatedState(uiState.nextSurah)
        val previousSurahLatest = rememberUpdatedState(uiState.previousSurah)
        val advancingLatest = rememberUpdatedState(chapterAdvancing)
        val beganAtTopLatest = rememberUpdatedState(gestureBeganAtChapterTop)
        val beganAtBottomLatest = rememberUpdatedState(gestureBeganAtChapterBottom)
        var pullSettling by remember { mutableStateOf(false) }
        fun animatePullUnfill(isNext: Boolean, from: Float) {
            pullSettling = true
            scope.launch {
                val anim = Animatable(from)
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = PaperPhysics.sheetFraction,
                ) {
                    if (isNext) nextChapterPull = value else previousChapterPull = value
                }
                if (isNext) nextChapterPullArmed = false else previousChapterPullArmed = false
                pullSettling = false
            }
        }
        val settleChapterPull: () -> Unit = settle@{
            if (pullSettling || advancingLatest.value) return@settle
            val next = nextSurahLatest.value
            val previous = previousSurahLatest.value
            val nextProgress = nextChapterPull
            val prevProgress = previousChapterPull
            // Commit only while still completely filled — retracting then releasing
            // unfills the bar instead of advancing (armed is haptic-only).
            when {
                next != null && nextProgress >= 1f -> {
                    advanceToNextChapter(next.id)
                }
                previous != null && prevProgress >= 1f -> {
                    advanceToPreviousChapter(previous.id)
                }
                nextProgress > 0f -> animatePullUnfill(isNext = true, from = nextProgress)
                prevProgress > 0f -> animatePullUnfill(isNext = false, from = prevProgress)
            }
        }
        val settlePullLatest = rememberUpdatedState(settleChapterPull)
        val chapterPullConnection = remember(
            listState,
            pullFillThresholdPx,
            previousPullFillThresholdPx,
        ) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    // Opposite motion drains the pull before the list can move,
                    // so even a completely filled invitation can be cancelled.
                    if (nextChapterPull > 0f && available.y > 0f) {
                        val previous = nextChapterPull
                        nextChapterPull =
                            (previous - available.y / pullFillThresholdPx).coerceIn(0f, 1f)
                        if (nextChapterPull < 1f) nextChapterPullArmed = false
                        return Offset(
                            x = 0f,
                            y = (previous - nextChapterPull) * pullFillThresholdPx,
                        )
                    }
                    if (previousChapterPull > 0f && available.y < 0f) {
                        val previous = previousChapterPull
                        previousChapterPull =
                            (previous + available.y / previousPullFillThresholdPx)
                                .coerceIn(0f, 1f)
                        if (previousChapterPull < 1f) previousChapterPullArmed = false
                        return Offset(
                            x = 0f,
                            y = -(previous - previousChapterPull) * previousPullFillThresholdPx,
                        )
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (advancingLatest.value) return Offset.Zero
                    // Bottom: next chapter (content wants up / finger up).
                    if (
                        nextSurahLatest.value != null &&
                        previousChapterPull <= 0f &&
                        beganAtBottomLatest.value &&
                        !listState.canScrollForward &&
                        available.y < 0f
                    ) {
                        val add = -available.y / pullFillThresholdPx
                        val next = (nextChapterPull + add).coerceIn(0f, 1f)
                        if (next >= 1f && !nextChapterPullArmed) {
                            nextChapterPullArmed = true
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        nextChapterPull = next
                        return Offset(0f, available.y)
                    }
                    // Top: previous chapter — only if this gesture *began* already
                    // at the header top. A fling from mid-chapter stops on the
                    // header and must not turn residual velocity into a pull.
                    // Longer threshold than next so a small tug does not fill.
                    // (beganAtTop is set on pointer-down; no UserInput-only gate —
                    // some devices never report that source for nested overscroll.)
                    if (
                        previousSurahLatest.value != null &&
                        nextChapterPull <= 0f &&
                        beganAtTopLatest.value &&
                        !listState.canScrollBackward &&
                        available.y > 0f
                    ) {
                        val add = available.y / previousPullFillThresholdPx
                        val next = (previousChapterPull + add).coerceIn(0f, 1f)
                        if (next >= 1f && !previousChapterPullArmed) {
                            previousChapterPullArmed = true
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        previousChapterPull = next
                        return Offset(0f, available.y)
                    }
                    // Soft guard: absorb leftover fling overscroll at the top so
                    // it never jiggles into a previous pull when the gesture
                    // didn't start docked on the header.
                    if (
                        previousSurahLatest.value != null &&
                        !beganAtTopLatest.value &&
                        !listState.canScrollBackward &&
                        available.y > 0f
                    ) {
                        return Offset(0f, available.y)
                    }
                    // Symmetric bottom guard: arriving at the footer ends this
                    // gesture. A fresh pull from the footer is required to open.
                    if (
                        nextSurahLatest.value != null &&
                        !beganAtBottomLatest.value &&
                        !listState.canScrollForward &&
                        available.y < 0f
                    ) {
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    // Kill residual fling at the top when the gesture didn't
                    // begin there — soft stop on the header.
                    if (
                        !beganAtTopLatest.value &&
                        !listState.canScrollBackward &&
                        available.y > 0f
                    ) {
                        if (previousChapterPull > 0f) {
                            // Shouldn't happen, but never commit from fling junk.
                            previousChapterPull = 0f
                            previousChapterPullArmed = false
                        }
                        return available
                    }
                    // Kill residual fling at the footer unless this gesture
                    // began there, matching the header's soft stop.
                    if (
                        !beganAtBottomLatest.value &&
                        !listState.canScrollForward &&
                        available.y < 0f
                    ) {
                        if (nextChapterPull > 0f) {
                            nextChapterPull = 0f
                            nextChapterPullArmed = false
                        }
                        return available
                    }
                    if (nextChapterPull > 0f || previousChapterPull > 0f) {
                        settlePullLatest.value()
                    }
                    return Velocity.Zero
                }
            }
        }
        LaunchedEffect(content.surah.id) {
            nextChapterPull = 0f
            nextChapterPullArmed = false
            previousChapterPull = 0f
            previousChapterPullArmed = false
            gestureBeganAtChapterTop = false
            gestureBeganAtChapterBottom = false
            previousPageExit.snapTo(0f)
            previousPageEnter.snapTo(1f)
        }

        // One column of text at a book-like measure: full-bleed on phones,
        // centered with air on tablets and in landscape.
        Box(
            Modifier
                .padding(bottom = padding.calculateBottomPadding())
                .fillMaxSize()
                .clipToBounds()
                // Cached while it fades in: as plain alpha the whole page was
                // a fresh offscreen render pass every frame of the entrance —
                // and those frames are the sheet's own turn, so the turn's
                // cached sheet re-rendered the page each frame as well.
                // No softer for it: while the sheet turns, its whole content is
                // already one texture under the turn's scale and slide
                // (MainActivity's cachedWhileMoving), and this layer is drawn
                // into that texture 1:1; at rest the sheet has no transform.
                .graphicsLayer { cachedAlpha(readerContentAlpha.value) }
                .onGloballyPositioned { readerRootY = it.positionInRoot().y },
        ) {
            val selectorSide = settings.ayahSelectorSide
            // Bookmark ribbon lives inside each verse block, on the edge opposite
            // the ayah selector — same chrome rules (hidden while reciting).
            val bookmarkSide = if (selectorSide == AyahSelectorSide.RIGHT) {
                AyahSelectorSide.LEFT
            } else {
                AyahSelectorSide.RIGHT
            }
            val bookmarkChromeAlpha: () -> Float = { topBarAlpha.value }
            // Soft dissolve heights — list padding matches so content sits
            // clear of the edge at rest; scrolling draws under it.
            // Bottom pad is the active-word reading band (≥ fade) so word-follow
            // can lift the last lines clear of the dissolve above the player bar.
            val listFadeTop = 32.dp
            val listFadeBottom = 64.dp
            // The sheet is edge-to-edge, so the window never resizes for the
            // keyboard — the reader would be writing on the last visible line
            // with the IME right under the caret. While a note is open, clear
            // the keyboard's own height plus a hand's-width of paper so the
            // line being written sits well above it.
            val imeBottom =
                WindowInsets.imeAnimationTarget.asPaddingValues().calculateBottomPadding()
            val listBottomPad = if (editingAnnotationAyah != 0) {
                132.dp + imeBottom + 96.dp
            } else {
                132.dp // matches ActiveWordBottomMargin in ReaderComponents
            }
            // Read Animatable in this composition so morph frames recompose the list.
            val headerMorphNow = headerMorph.value
            val footerMorph = maxOf(headerMorphNow, nextChapterPull * 0.4f)
            val flying = flyingHeader
            val verseRisePx = with(density) { 40.dp.toPx() }
            val verseFromAbove = verseEnterFromAbove
            // Deferred reads keep verse motion out of composition/layout.
            val verseFadeAlpha = { chapterVerseAlpha(verseReveal.value) }
            val verseRevealY = {
                (if (verseFromAbove) -1f else 1f) *
                    (1f - verseReveal.value) * verseRisePx
            }
            // Elastic overscroll rubber-band (bottom next / top previous).
            val nextPullRubberPx = run {
                val t = nextChapterPull.coerceIn(0f, 1f)
                val eased = sin(t * PI.toFloat() * 0.5f)
                pullRubberMaxPx * eased
            }
            val previousPullRubberPx =
                previousChapterPullOffset(previousChapterPull, previousPullRubberMaxPx)
            val previousPageExitNow = previousPageExit.value
            val previousPageEnterNow = previousPageEnter.value
            // Enough travel to clear a full phone page of verse ink (next-fly).
            val nextExitScrollPx = with(density) { 420.dp.toPx() }
            val paper = MaterialTheme.colorScheme.background
            // Below the top app bar. Previous chrome is a real layout slot that
            // grows with pull (Column height) — not a graphicsLayer sibling that
            // can be covered by the full-size LazyColumn layer. (Drawing at y=0
            // of the scaffold body put the chrome under the TopAppBar.)
            val topInset = if (mushafMode) {
                statusBarTop
            } else {
                padding.calculateTopPadding()
            }
            val previous = uiState.previousSurah
            val revealPx = when {
                previousExiting ->
                    previousExitStartRubberPx +
                        (previousExitScrollPx - previousExitStartRubberPx) *
                        previousPageExitNow.coerceIn(0f, 1f)
                previousPullRubberPx > 0.5f -> previousPullRubberPx
                else -> 0f
            }
            val revealDp = with(density) { revealPx.toDp() }
            val pullT = previousChapterPull.coerceIn(0f, 1f)
            // Ornamented return-to-ayah. Yields while MainActivity's concordance
            // Back-to pill is showing so the two never compete. Lab freeze
            // already parks the page; suppress the return roundel so it does
            // not fight the deliberate "leave me alone" state.
            val showReturnToAyah =
                playerState.error == null &&
                    !rootReturnVisible &&
                    !followEnabled &&
                    labFocusEnabled &&
                    recitingActive
            val showBackToStart = ChapterPlace.backToStartVisible(
                offerSurahId = backToStartSurah,
                renderedSurahId = renderedSurahId,
                recitingActive = recitingActive,
                slotTaken = showReturnToAyah || rootReturnVisible || ayahSelectorExpanded ||
                    editingAnnotationAyah != 0 || gathering,
            )
            val scrollBackSlotTaken = mushafMode || showReturnToAyah || rootReturnVisible ||
                ayahSelectorExpanded || editingAnnotationAyah != 0 || gathering || showBackToStart
            val showScrollBack = ChapterPlace.backToStartVisible(
                offerSurahId = scrollBack?.surahId,
                renderedSurahId = renderedSurahId,
                recitingActive = recitingActive,
                slotTaken = scrollBackSlotTaken,
            )
            // Unlike Back to start it does not wait out what took the foot:
            // the reader has gone somewhere else (the wheel, a concordance
            // jump, the Mushaf), and coming back to the offer would undo it.
            LaunchedEffect(scrollBackSlotTaken) {
                if (scrollBackSlotTaken) scrollBack = null
            }
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxSize()
                    .padding(top = topInset)
                    .clipToBounds(),
            ) {
                // Layout-owned reveal: height grows with pull, list is weight(1)
                // below it. Chrome cannot be obscured by a translated list layer.
                if (previous != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(revealDp)
                            .clipToBounds()
                            .background(paper),
                    ) {
                        if (revealPx > 1f) {
                            PreviousChapterPullChrome(
                                nameTransliteration = previous.nameTransliteration,
                                pullProgress = if (previousExiting) 1f else pullT,
                                onOpen = { advanceToPreviousChapter(previous.id) },
                                enabled = !chapterAdvancing && pullT > 0.35f,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = if (previousExiting) 1f - previousPageExit.value else 1f
                                    },
                            )
                        }
                    }
                }
                val mushafReady = mushafUi
                // The leaf opens as a leaf. Falling through to the scroll
                // layout while the catalog builds meant a chapter opened in the
                // wrong mode and changed under the reader a moment later; the
                // sheet is up immediately and its paper is simply blank until
                // the pages arrive.
                if (mushafMode) {
                    MushafReadingSheet(
                        reciterName = uiState.currentReciter?.name.orEmpty(),
                        inkLabAvailable = settings.developerModeEnabled,
                        inkLabOpen = inkLabOpen,
                        onInkLabClick = {
                            playbackHost?.let { it.inkLabOpen = !it.inkLabOpen }
                        },
                        playerState = playerState,
                        onDismissError = viewModel.player::clearError,
                        isThisSurahLoaded = isThisSurahPlaying,
                        voiceLoaded = voiceLoaded,
                        enabled = !contextualGuideOpen,
                        onOpenChapters = onBack,
                        onOpenSettings = onOpenSettings,
                        morePanel = header,
                        morePanelContent = readerPanels,
                        reciterPicker = playbackHost?.reciterPicker,
                        reciterPicks = playbackHost?.reciterPicks,
                        onSelectReciter = { playbackHost?.onSelectReciter?.invoke(it) },
                        onViewAllReciters = { playbackHost?.onViewAllReciters?.invoke() },
                        // The leaf on screen is the request. Pressing play on a
                        // page recites that page, from the first word standing
                        // on it — including when the page belongs to a chapter
                        // the reader only scrubbed past and never loaded, which
                        // used to resume the old chapter and turn the leaf away
                        // underneath them. A paused verse the leaf itself
                        // carries still resumes, so pause and play in place
                        // stay a pair.
                        onPlayPause = {
                            // The button's own test. A voice in another
                            // chapter than the one opened is the bar's to
                            // pause and resume; the pill goes to it.
                            if (backToPlayingSurah != null ||
                                (isThisSurahPlaying && playerState.offersPause)
                            ) {
                                viewModel.player.togglePlayPause()
                            } else {
                                dispatch(ReaderInteractionEvent.EnableFollow)
                                val target = mushafPlayTarget()
                                // A scrub's chapter choice is spent by the play
                                // it chose. Kept, it outlived the reading that
                                // followed and threw a later pause-then-play
                                // back to that chapter's first verse.
                                mushafSeekSurahId = null
                                when {
                                    target == null -> if (isThisSurahPlaying) {
                                        viewModel.player.togglePlayPause()
                                    } else {
                                        viewModel.playFromAyah(selectedPlaybackAyah())
                                    }
                                    target.surahId != renderedSurahId -> viewModel.load(
                                        surahId = target.surahId,
                                        startPlaybackAtAyah = target.ayah,
                                        startPlaybackAtWord = target.word,
                                        keepContent = true,
                                    )
                                    else -> viewModel.playFromAyahWord(target.ayah, target.word)
                                }
                            }
                        },
                        onFastBackward = ::stepBackwardFromBar,
                        onFastForward = ::stepForwardFromBar,
                        onRepeatClick = ::repeatFromBar,
                        onSpeed = viewModel::cycleSpeed,
                        // Where the reader is in the book, by leaf — so the
                        // rule answers while pages are turned as well as while
                        // they are recited, and the thumb has something to mark
                        // and something to be dragged along.
                        pageAt = mushafLeafPage,
                        // The same answer the pager turns on: which hand this
                        // leaf is set in, not whether an English book exists —
                        // it exists in both settings.
                        english = settings.readingMode == ReadingMode.ENGLISH_ONLY,
                        // Whatever the rule is counting: leaves on the English
                        // book, Madinah pages on the Arabic one.
                        pageCount = mushafBookLength(
                            englishBook,
                            mushafCatalog?.pageCount ?: 1,
                        ),
                        chapterPages = mushafChapterFirstPages,
                        pageLabel = mushafPageLabel,
                        chapterLabel = mushafChapterLabel,
                        onSeekPage = { mushafSeekPage = it },
                        onSeekSurah = { mushafSeekSurahId = it },
                        onWarmPage = { page ->
                            mushafCatalog?.let { catalog ->
                                val face = MushafQcfFonts.face(activityContext.applicationContext, page, catalog.riwaya)
                                warmMushafInkProfiles(catalog.page(page), face?.typeface)
                            }
                        },
                        onScrubbing = { mushafScrubbing.value = it },
                        onLanding = { mushafDialLanding.value = it },
                        modifier = Modifier.weight(1f),
                        backToPlaying = offersBackToPlaying && playbackHost != null,
                        playingChapterLabel = playbackHost?.chapterLabel.orEmpty(),
                        playingAyahLabel = playbackHost?.ayahLabel.orEmpty(),
                        onBackToPlaying = ::returnToPlaying,
                        onSelectCurrentVerse = ::selectCurrentVerse,
                        leafFooter = {
                            val catalog = mushafCatalog
                            val word = activeWordState.value
                            val playbackPage = when {
                                catalog == null -> null
                                word != null && isThisSurahPlaying -> {
                                    val on = catalog.readingPageOf(
                                        renderedSurahId,
                                        word.ayah,
                                        word.wordPosition,
                                        wholeVerses = mushafWholeVerses,
                                    )
                                    englishBook?.leafOfVerse(renderedSurahId, word.ayah, on)
                                        ?: (on - 1)
                                }
                                activeBasmalah == true && isThisSurahPlaying ->
                                    pageLeaf(catalog.firstPageOf(renderedSurahId))
                                activeAyah != null && isThisSurahPlaying -> {
                                    val on = catalog.pageOf(renderedSurahId, activeAyah, 1)
                                    englishBook?.leafOfVerse(renderedSurahId, activeAyah, on)
                                        ?: (on - 1)
                                }
                                else -> null
                            }
                            val way = playbackPage?.let {
                                mushafReturnWay(
                                    mushafPagerState.currentPage,
                                    it,
                                    mushafTurnsRightToLeft(
                                        settings.readingMode == ReadingMode.ENGLISH_ONLY,
                                    ),
                                )
                            }
                            FloatingPaperControl(visible = showReturnToAyah && way != null) {
                                IslamicReturnToAyahButton(
                                    heading = when (way) {
                                        MushafReturnWay.Left -> ReturnArrowHeading.Left
                                        MushafReturnWay.Right -> ReturnArrowHeading.Right
                                        null -> ReturnArrowHeading.Down
                                    },
                                    onClick = {
                                        dispatch(ReaderInteractionEvent.EnableFollow)
                                    },
                                )
                            }
                            FloatingPaperControl(visible = showBackToStart) {
                                BackToStartPill(
                                    onClick = ::goBackToStart,
                                    onDismiss = { backToStartSurah = null },
                                )
                            }
                        },
                    ) {
                    if (mushafReady == null) {
                        Box(Modifier.fillMaxSize())
                    } else {
                    val mushafSurahId = content.surah.id
                    // Deferred: the leaf reads playback where it uses it, so a
                    // play or a pause never recomposes the pages themselves.
                    val mushafPlayback = remember { mutableStateOf(MushafPlayback(null, false, false)) }
                    SideEffect {
                        mushafPlayback.value = MushafPlayback(
                            activeAyah = activeAyah,
                            reciting = recessingAyahs,
                            playingHere = isThisSurahPlaying,
                            basmalahActive = isThisSurahPlaying && activeBasmalah == true,
                            isPlaying = isThisSurahPlaying && playerState.isPlaying,
                            playingAyah = playerState.nowPlaying?.ayah
                                ?.takeIf { isThisSurahPlaying },
                            inkId = playerState.positionEvents.inkId,
                        )
                    }
                    val mushafDispatch = rememberUpdatedState(
                        { event: ReaderInteractionEvent -> dispatch(event) },
                    )
                    val mushafRootMoved = rememberUpdatedState(onRootReturnUserMoved)
                    val mushafOpenRoot = rememberUpdatedState(onOpenRootViewer)
                    val leafTextSource = settings.englishLeafText
                    val seekAlignments = remember(content, leafTextSource, settings.useAiEnglishAlignment) {
                        EnglishVerseAlignments(content, leafTextSource == EnglishLeafText.GLOSS, settings.useAiEnglishAlignment)
                    }
                    // The leaf the reader tapped on. The active word carries no
                    // page of its own and the position poll can still be
                    // reporting the word from before the seek, which used to
                    // turn the page back and then forward again under the
                    // finger. Hold the pager here until the clock names this
                    // leaf — a timer let a slow seek yank it away.
                    var mushafTappedPage by remember { mutableStateOf<Int?>(null) }
                    LaunchedEffect(
                        mushafTappedPage,
                        mushafReady.catalog,
                        mushafSurahId,
                        mushafWholeVerses,
                        englishBook,
                        seekAlignments,
                    ) {
                        val held = mushafTappedPage ?: return@LaunchedEffect
                        val catalog = mushafReady.catalog
                        snapshotFlow { activeWordState.value }.collect { active ->
                            if (active == null || active.fromTap) return@collect
                            val word = mushafTapLandingWord(active)
                            val on = catalog.readingPageOf(
                                mushafSurahId,
                                word.ayah,
                                word.wordPosition,
                                wholeVerses = mushafWholeVerses,
                            )
                            val leaf = mushafWordLeafNumber(
                                englishBook, mushafSurahId, word, on,
                                wordCount = content.ayahs.firstOrNull { it.number == word.ayah }
                                    ?.words?.size ?: 0,
                                alignment = if (mushafWholeVerses) seekAlignments.alignment(word.ayah) else null,
                            )
                            if (mushafWaitingLeafReleased(held, leaf, word.fromTap)) {
                                mushafTappedPage = null
                            }
                        }
                    }
                    val onMushafTurnedPage = remember {
                        {
                            mushafTappedPage = null
                            backToStartSurah = null
                            mushafDispatch.value(ReaderInteractionEvent.UserMovedPage)
                            mushafRootMoved.value()
                        }
                    }
                    val onMushafWordClick = remember(mushafSurahId, viewModel) {
                        { token: MushafToken ->
                            mushafDispatch.value(ReaderInteractionEvent.WordPlayRequested)
                            if (token.surahId == mushafSurahId) {
                                viewModel.playFromAyahWord(token.ayah, token.word.position)
                            } else {
                                // The reader turned past a surah boundary: the
                                // leaf is another surah's, whose timings are not
                                // loaded. Load it and open on the tapped word
                                // rather than swallowing the tap.
                                viewModel.load(
                                    surahId = token.surahId,
                                    startPlaybackAtAyah = token.ayah,
                                    startPlaybackAtWord = token.word.position,
                                    keepContent = true,
                                )
                            }
                        }
                    }
                    val onMushafWordLongClick = remember(haptics) {
                        { token: MushafToken ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            mushafOpenRoot.value(token.surahId, token.ayah, token.word.position)
                        }
                    }
                    val onMushafAyahClick = remember(mushafSurahId, viewModel) {
                        { token: MushafToken ->
                        mushafDispatch.value(ReaderInteractionEvent.EnableFollow)
                        if (token.surahId == mushafSurahId) {
                            viewModel.playFromAyah(token.ayah)
                        } else {
                            viewModel.load(
                                surahId = token.surahId,
                                startPlaybackAtAyah = token.ayah,
                                keepContent = true,
                            )
                        }
                        }
                    }
                    // The English leaf has no word to aim at, so its tap says
                    // which verse and how far into it. Resolving that to a word
                    // needs the verse itself, which lives here: its word count,
                    // and where each of those words lands in its English.
                    val onMushafVerseSeek = remember(mushafSurahId, viewModel, content, seekAlignments) {
                        { surahId: Int, ayah: Int, through: Float ->
                            mushafDispatch.value(ReaderInteractionEvent.WordPlayRequested)
                            val verse = content.ayahs
                                .firstOrNull { it.number == ayah }
                                ?.takeIf { surahId == mushafSurahId }
                            val words = verse?.words?.size ?: 0
                            val alignment = verse?.let { seekAlignments.alignment(it.number) }
                            val position = alignment?.positionAt(through)
                                ?: englishSeekWordPosition(through, words)
                            if (surahId == mushafSurahId) {
                                viewModel.playFromAyahWord(ayah, position)
                            } else {
                                viewModel.load(
                                    surahId = surahId,
                                    startPlaybackAtAyah = ayah,
                                    keepContent = true,
                                )
                            }
                        }
                    }
                    // A hold opens the Root Word Viewer on the Arabic word
                    // under the English, as a hold on a word does everywhere
                    // else. The loaded chapter resolves it through the same
                    // alignment as a tap; a verse of a chapter that is not
                    // loaded has no alignment here, so the share is split
                    // evenly over the words the mushaf sets for it.
                    val onMushafVerseLongPress = remember(
                        mushafSurahId,
                        content,
                        seekAlignments,
                        mushafReady.catalog,
                        haptics,
                    ) {
                        { surahId: Int, ayah: Int, through: Float ->
                            val verse = content.ayahs
                                .firstOrNull { it.number == ayah }
                                ?.takeIf { surahId == mushafSurahId }
                            val position = if (verse != null) {
                                seekAlignments.alignment(verse.number)?.positionAt(through)
                                    ?: englishSeekWordPosition(through, verse.words.size)
                            } else {
                                englishSeekWordPosition(
                                    through,
                                    mushafReady.catalog.wordCountOf(surahId, ayah),
                                )
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            mushafOpenRoot.value(surahId, ayah, position)
                        }
                    }
                    val onMushafBasmalahClick = remember(mushafSurahId, viewModel) {
                        { surahId: Int ->
                            mushafDispatch.value(ReaderInteractionEvent.EnableFollow)
                            if (surahId == mushafSurahId) {
                                viewModel.playFromAyah(1)
                            } else {
                                viewModel.load(
                                    surahId = surahId,
                                    startPlaybackAtAyah = 1,
                                    keepContent = true,
                                )
                            }
                        }
                    }
                    MushafPager(
                        catalog = mushafReady.catalog,
                        content = content,
                        basmalahWash = viewModel.basmalahWashProgress,
                        proseBasmalahWash = viewModel.englishBasmalahWashProgress,
                        surahsById = mushafReady.surahsById,
                        pagerState = mushafPagerState,
                        activeWordState = activeWordState,
                        englishWashClock = viewModel.englishWashClock,
                        playback = mushafPlayback,
                        playbackSpeed = playerState.speed,
                        pausesAtVerseEnd = settings.pausesBetweenVerses,
                        followEnabled = followPlayback,
                        loadedSurahId = mushafSurahId,
                        flashAyah = searchFlashAyah,
                        flashWordPosition = searchFlashWord,
                        flashWordPositions = searchFlashWords,
                        searchFocusActive = searchFocusActive,
                        heldPage = mushafTappedPage,
                        onTappedLeaf = { mushafTappedPage = it },
                        chapterTurnLeaf = mushafChapterTurnLeaf,
                        onChapterTurnShown = { shown ->
                            if (mushafChapterTurnLeaf == shown) mushafChapterTurnLeaf = null
                        },
                        transportTarget = mushafTransportTarget,
                        onTransportTargetShown = { target ->
                            if (mushafTransportTarget == target) mushafTransportTarget = null
                        },
                        bookMeasured = mushafUi?.measured != false,
                        onLeafMetrics = { well, measure ->
                            val was = mushafLeafMetrics.value
                            if (was == null || was[0] != well || was[1] != measure) {
                                mushafLeafMetrics.value = floatArrayOf(well, measure)
                            }
                            leafMetricsFromOpenInkLab.value = inkLabOpen
                        },
                        parkNeighbours = { mushafDialLanding.value },
                        onUserTurnedPage = onMushafTurnedPage,
                        onWordClick = onMushafWordClick,
                        onWordLongClick = onMushafWordLongClick,
                        onAyahClick = onMushafAyahClick,
                        onVerseSeek = onMushafVerseSeek,
                        onVerseLongPress = onMushafVerseLongPress,
                        onBasmalahClick = onMushafBasmalahClick,
                        english = settings.readingMode == ReadingMode.ENGLISH_ONLY,
                        wordByWord = leafTextSource == EnglishLeafText.GLOSS,
                        useAiReviewedAlignment = settings.useAiEnglishAlignment,
                        verseNumberScript = settings.verseNumberScript,
                        pageNumberScript = settings.pageNumberScript,
                        leafText = mushafReady.englishText,
                        book = englishBook,
                        modifier = Modifier.fillMaxSize(),
                    )
                    }
                    }
                } else CompositionLocalProvider(
                    LocalMarkHoldHost provides markHoldHost,
                    LocalContentSyncing provides contentSyncing,
                    LocalScrollArabicType provides LocalScrollArabicType.current.writing(content.riwaya),
                ) { LazyColumn(
                    state = listState,
                    userScrollEnabled = !chapterAdvancing,
                    contentPadding = PaddingValues(
                        top = listFadeTop,
                        bottom = listBottomPad,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .background(paper)
                        .graphicsLayer {
                            alpha = 1f
                            translationY = 0f
                            val fly = flying
                            when {
                                fly != null && content.surah.id != fly.surah.id -> {
                                    // Let the outgoing ink travel with the opening
                                    // before giving the incoming chapter its space.
                                    val exitT = (flyProgress.value / 0.65f).coerceIn(0f, 1f)
                                    val e = 1f - (1f - exitT) * (1f - exitT)
                                    alpha = 1f - e
                                    val lift = fly.startLiftPx +
                                        (nextExitScrollPx - fly.startLiftPx) * e
                                    translationY = -lift
                                }
                                previousExiting -> {
                                    // Slot already grew via revealPx; only fade out.
                                    val e = previousPageExitNow.coerceIn(0f, 1f)
                                    val u = e * e * (3f - 2f * e)
                                    alpha = 1f - u
                                }
                                previousPageEnterNow < 0.999f -> {
                                    // Previous header eases downward into place with a
                                    // soft fade (verses still parked via verseReveal).
                                    val e = previousPageEnterNow.coerceIn(0f, 1f)
                                    val u = e * e * (3f - 2f * e)
                                    alpha = u
                                    translationY = -previousEnterScrollPx * (1f - u)
                                }
                                nextPullRubberPx > 0.5f -> {
                                    translationY = -nextPullRubberPx
                                }
                                // previous pull: no translationY — Column slot owns it
                            }
                        }
                        .nestedScroll(chapterPullConnection)
                        .onGloballyPositioned { listCoordinates = it }
                        .readerFontScalePinch(
                            currentScale = { viewModel.settings.settings.value.fontScale },
                            onScale = onPinchFontScale,
                        )
                        .pointerInput(Unit) {
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                // A finger on the page stops a glide where it is.
                                listGlide[0]?.cancel()
                                // Capture dock state for this gesture only. A fling that
                                // later reaches either edge must stop there, not pull.
                                gestureBeganAtChapterTop = !listState.canScrollBackward
                                gestureBeganAtChapterBottom = !listState.canScrollForward
                                var dragStarted = false
                                var multiTouch = false
                                try {
                                    do {
                                        val event = awaitPointerEvent()
                                        if (event.changes.count { it.pressed } >= 2) {
                                            multiTouch = true
                                        }
                                        if (!dragStarted && !multiTouch) {
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change != null) {
                                                val distance =
                                                    (change.position - down.position).getDistance()
                                                if (distance > touchSlop) {
                                                    dragStarted = true
                                                    backToStartSurah = null
                                                    scrollBack = null
                                                    if (rootReturnVisible) {
                                                        onRootReturnUserMovedLatest.value()
                                                    }
                                                    val dx = change.position.x - down.position.x
                                                    val dy = change.position.y - down.position.y
                                                    if (abs(dy) > abs(dx)) {
                                                        dispatch(ReaderInteractionEvent.UserMovedPage)
                                                    }
                                                }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                } finally {
                                    // Release after top/bottom pull: full → open, else unfill.
                                    if (nextChapterPull > 0f || previousChapterPull > 0f) {
                                        settlePullLatest.value()
                                    }
                                    gestureBeganAtChapterTop = false
                                    gestureBeganAtChapterBottom = false
                                }
                            }
                        }
                        .verticalFadingEdges(
                            color = paper,
                            top = listFadeTop,
                            bottom = listFadeBottom,
                            // List is already below the top bar — no status-bar inset.
                            topInset = 0.dp,
                        )
                        // The hold-to-gather shamsa, over every verse's layers
                        // and under the list's own paper fades.
                        .markHoldOverlay(markHoldHost),
                ) {
                items(
                    count = readerItems.size,
                    key = { readerItems[it].key },
                ) { index ->
                    when (val item = readerItems[index]) {
                        LazyItem.Header -> {
                            // One owner for all opening ink, including the weave.
                            val handoffUnderFlyer =
                                flying != null && content.surah.id == flying.surah.id
                            ChapterOpening(
                                chapterNumber = content.surah.id,
                                nameArabic = content.surah.nameArabic,
                                nameTransliteration = content.surah.nameTransliteration,
                                nameTranslation = content.surah.nameTranslation,
                                revelationPlace = content.surah.revelationPlace,
                                ayahCount = content.surah.ayahCount,
                                sheen = sheen,
                                modifier = Modifier.graphicsLayer {
                                    alpha = if (handoffUnderFlyer) 0f else 1f
                                },
                            )
                        }
                        LazyItem.Basmalah -> {
                            Box(
                                Modifier.graphicsLayer {
                                    translationY = verseRevealY()
                                    alpha = verseFadeAlpha()
                                },
                            ) {
                                BasmalahBlock(
                                    active = isThisSurahPlaying && activeBasmalah == true,
                                    // The stream wait covers the opening
                                    // clip too: until the audio speaks, the
                                    // basmalah waits under Upcoming paper.
                                    dimmed = if (streamWait) {
                                        true
                                    } else {
                                        recessingAyahs && (wordTapAwaitingVoice || activeBasmalah != true)
                                    },
                                    fontScale = settings.fontScale,
                                    washProgress = viewModel.basmalahWashProgress,
                                    onClick = {
                                        dispatch(ReaderInteractionEvent.EnableFollow)
                                        viewModel.playFromAyah(1)
                                    },
                                )
                            }
                        }
                        is LazyItem.AyahItem -> {
                            val ayah = content.ayahs[item.ayahIndex]
                            // Per-ayah derived reads so an ayah/word boundary
                            // recomposes exactly the blocks whose bit flips —
                            // never every visible AyahBlock (docs/PERFORMANCE.md).
                            val activeWord by remember(ayah.number) {
                                derivedStateOf {
                                    streamWaitActiveWord(activeWordState.value, streamWait)
                                        ?.takeIf { it.ayah == ayah.number }
                                }
                            }
                            // The verse before runs into this one: its closing word
                            // lends this verse's first letter its bloom.
                            val closingWord by remember(ayah.number) {
                                derivedStateOf {
                                    streamWaitActiveWord(activeWordState.value, streamWait)
                                        ?.takeIf { it.runsOnFrom != null && it.ayah == ayah.number - 1 }
                                }
                            }
                            // Ink policy matches web readerAyahInkPolicyActive: the
                            // karaoke owner *and* the fade-lead target both stay
                            // undimmed, so a waqf hold is not recessed early and the
                            // next verse can lift its recess before handoff.
                            val policyActive by remember(ayah.number, isThisSurahPlaying) {
                                derivedStateOf {
                                    val inkAyah = activeWordState.value?.ayah
                                    if (!isThisSurahPlaying && !wordTapAwaitingVoice) return@derivedStateOf false
                                    val leadAyah = activeAyahState.value
                                    readerAyahInkPolicyActive(
                                        ayah.number, inkAyah, leadAyah, wordTapAwaitingVoice, openingAyahState.value,
                                    )
                                }
                            }
                            val bookmarked = ayah.number in bookmarkedAyahs
                            val bookmarkLessonTarget = bookmarkNoteTipOpen &&
                                bookmarkNoteTipSurah == ayah.surahId &&
                                bookmarkNoteTipAyah == ayah.number
                            val ribbonBookmarked = bookmarked || bookmarkLessonTarget
                            val gatheredHere = if (gathering) {
                                gatherOrdinal(ayah.surahId, ayah.number)
                            } else {
                                null
                            }
                            Box(
                                Modifier.contextualGuideProgressiveBlur(
                                    enabled = settings.developerModeEnabled &&
                                        settings.educationGuidesEnabled &&
                                        contextualGuideRendered,
                                    visible = contextualGuideVisible,
                                    rendered = contextualGuideRendered,
                                    flow = if (
                                        contextualGuideTargetSide == AyahSelectorSide.LEFT
                                    ) {
                                        Offset(-1f, 0f)
                                    } else {
                                        Offset(1f, 0f)
                                    },
                                ) {
                                    translationY = verseRevealY()
                                    alpha = verseFadeAlpha()
                                },
                            ) {
                            AyahBlock(
                                ayah = ayah,
                                readingMode = settings.readingMode,
                                activeWord = activeWord,
                                closingWord = closingWord,
                                playbackSpeed = playerState.speed,
                                isActiveAyah = policyActive,
                                dimmed = if (streamWait) {
                                    activeWord == null
                                } else {
                                    recessingAyahs && !policyActive
                                },
                                fontScale = settings.fontScale,
                                showGloss = settings.showWordGloss,
                                showTransliteration = settings.showTransliteration,
                                showTranslation = settings.showTranslation,
                                verseNumberScript = settings.verseNumberScript,
                                searchQuery = activeQuery,
                                searchMarks = searchMarks[ayah.number].orEmpty(),
                                flashWordPosition = searchFlashWord
                                    ?.takeIf { searchFlashAyah == ayah.number },
                                flashWordPositions = searchFlashWords
                                    .takeIf { searchFlashAyah == ayah.number }
                                    .orEmpty(),
                                searchFocusActive = searchFocusActive,
                                searchFlashText = startSearchText
                                    ?.takeIf {
                                        searchFlashAyah == ayah.number && searchFlashWord == 0
                                    },
                                // Word-level following tracks the karaoke owner,
                                // not the fade-led focus target — otherwise the
                                // last word is abandoned during the lead window.
                                // Use [playingNow] (not debounced recitingActive):
                                // after the last ayah ends, position can snap
                                // toward the item start while chrome is still
                                // recessed — word-follow would scroll back up.
                                keepActiveWordInView = ReaderInteraction.shouldKeepWordInView(
                                    followPlayback = followPlayback,
                                    isPlaying = playingNow,
                                    hasActiveWord = activeWord != null,
                                    restoreRequested =
                                        wordFocusRequest?.matches(activeWord) == true,
                                ),
                                listCoordinates = { listCoordinates },
                                onKeepWordInView = onKeepWordInView,
                                onKeepAnnotationInView = onKeepAnnotationInView,
                                bookmarkSide = bookmarkSide,
                                // The repository update is synchronous, but the
                                // collected projection can arrive one frame after
                                // the lesson. Keep its live anchor ruby meanwhile.
                                bookmarked = ribbonBookmarked,
                                placeMarked = ayah.number == parkedPlaceAyah,
                                placeUnfurlSignal = if (ayah.number == placeUnfurlAyah) {
                                    placeUnfurlToken
                                } else {
                                    0
                                },
                                onPlaceUnfurlConsumed = { consumed ->
                                    placeUnfurlToken = remainingUnfurlSignal(
                                        current = placeUnfurlToken,
                                        consumed = consumed,
                                    )
                                },
                                bookmarkChromeAlpha = bookmarkChromeAlpha,
                                // Keep the lesson target live so its taught hold
                                // can be completed without leaving the paper.
                                bookmarkInteractive = !recitingActive &&
                                    !gathering &&
                                    editingAnnotationAyah == 0,
                                onToggleBookmark = bookmarkToggle@{
                                    if (bookmarkLessonTarget) return@bookmarkToggle true
                                    val result = viewModel.toggleBookmark(ayah.number)
                                    if (result.showNoteTip) {
                                        if (ayahRailTipOpen) {
                                            viewModel.dismissAyahRailTip()
                                            ayahRailTipOpen = false
                                        }
                                        bookmarkNoteTipRibbonCenterY = Float.NaN
                                        bookmarkNoteTipSurah = ayah.surahId
                                        bookmarkNoteTipAyah = ayah.number
                                        scope.launch {
                                            focusController.focus(ayah.number, animate = true)
                                            bookmarkNoteTipOpen = true
                                        }
                                    }
                                    result.bookmarked
                                },
                                onBookmarkRibbonPositioned = if (
                                    bookmarkNoteTipSurah == ayah.surahId &&
                                    bookmarkNoteTipAyah == ayah.number
                                ) {
                                    { coordinates ->
                                        bookmarkNoteTipRibbonCenterY =
                                            coordinates.positionInRoot().y +
                                            coordinates.size.height / 2f
                                    }
                                } else {
                                    null
                                },
                                gatherOrdinal = gatheredHere,
                                gathering = gathering,
                                // Gather is entered by holding ﴿N﴾ (its shamsa fills,
                                // then pops). Once gathering, a tap on the mark adds
                                // or drops the verse like a tap anywhere on it; idle,
                                // a tap only flickers the shamsa — a hint to hold.
                                onAyahMarkClick = {
                                    if (gathering) {
                                        view.paperToggleHaptic(
                                            turningOn = gatheredHere == null,
                                        )
                                        onShareMarkTap(ayah.surahId, ayah.number)
                                    }
                                },
                                // The hold plays its own haptic at the pop.
                                onAyahMarkHold = if (gathering) {
                                    null
                                } else {
                                    { onShareMarkTap(ayah.surahId, ayah.number) }
                                },
                                onWordClick = if (gathering) {
                                    {
                                        view.paperToggleHaptic(
                                            turningOn = gatheredHere == null,
                                        )
                                        onToggleGatheredAyah(ayah.surahId, ayah.number)
                                    }
                                } else {
                                    wordClick@{ word ->
                                        if (editingAnnotationAyah != 0) return@wordClick
                                        // Mid-verse word play must not verse-home: for tall
                                        // ayahs that pins the top, un-lays-out the bottom
                                        // line the reader tapped, and word-band follow cannot
                                        // measure it — so the page jumps up. Seed follow as
                                        // already on this ayah so shouldHomeOnto skips once
                                        // the seek lands. Until then the playback target is
                                        // still the previous item — do not home onto it.
                                        lastFollowFocusTarget = ayah.number
                                        followWasEnabled = true
                                        pendingWordTapAyah = ayah.number
                                        dispatch(ReaderInteractionEvent.WordPlayRequested)
                                        viewModel.playFromAyahWord(ayah.number, word.position)
                                    }
                                },
                                onAyahClick = if (gathering) {
                                    {
                                        view.paperToggleHaptic(
                                            turningOn = gatheredHere == null,
                                        )
                                        onToggleGatheredAyah(ayah.surahId, ayah.number)
                                    }
                                } else {
                                    ayahClick@{
                                        if (editingAnnotationAyah != 0) return@ayahClick
                                        dispatch(ReaderInteractionEvent.EnableFollow)
                                        viewModel.playFromAyah(ayah.number)
                                    }
                                },
                                onWordLongClick = if (gathering) {
                                    null
                                } else {
                                    { word ->
                                        // Hold opens the Root Word Viewer (or, in
                                        // developer mode, a chooser that can also
                                        // open the Timings Lab). MainActivity owns
                                        // the branch — see docs/ROOT_VIEWER.md.
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onOpenRootViewer(ayah.surahId, ayah.number, word.position)
                                    }
                                },
                                // Switched off, annotations are simply not part
                                // of the page. Notes are currently also bound to
                                // saved ribbons, so unmarking hides (but does not
                                // delete) the stored writing.
                                annotationText = when {
                                    !bookmarked || !settings.annotationsEnabled -> null
                                    editingAnnotationAyah == ayah.number -> editingAnnotationText
                                    else -> annotationsForSurah.value[ayah.number]
                                },
                                isEditingAnnotation = !gathering &&
                                    bookmarked &&
                                    settings.annotationsEnabled &&
                                    editingAnnotationAyah == ayah.number,
                                // Both guarded by identity: switching verses makes
                                // the old field lose focus *after* the new one
                                // opened, and its stale callbacks — the final-text
                                // handover, then the commit — must not write the
                                // old note into the new draft or close the new
                                // editor.
                                onAnnotationChange = {
                                    if (editingAnnotationAyah == ayah.number) editingAnnotationText = it
                                },
                                onAnnotationEditDone = {
                                    if (editingAnnotationAyah == ayah.number) commitOpenAnnotation()
                                },
                                onEditAnnotation = if (
                                    gathering || !ribbonBookmarked || !settings.annotationsEnabled
                                ) {
                                    null
                                } else {
                                    {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (bookmarkLessonTarget) {
                                            viewModel.dismissBookmarkNoteTip()
                                            bookmarkNoteTipOpen = false
                                        }
                                        commitOpenAnnotation()
                                        editingAnnotationText =
                                            annotationsForSurah.value[ayah.number] ?: ""
                                        editingAnnotationSurah = ayah.surahId
                                        editingAnnotationAyah = ayah.number
                                    }
                                },
                                // A chapter change lands a moment before its own commentary.
                                tafsir = tafsirForSurah.value.passages[ayah.number]
                                    ?.takeIf { it.surahId == ayah.surahId },
                                onOpenTafsir = { from ->
                                    tafsirOrigin = from
                                    tafsirAyah = ayah.number
                                    showTafsir = true
                                },
                                annotationsHidden = recitingActive,
                                reciting = recitingActive,
                                onAnnotationDelete = {
                                    editingAnnotationText = ""
                                    commitOpenAnnotation()
                                    focusManager.clearFocus()
                                },
                                // Writing on one verse quiets every other verse
                                // on the sheet.
                                recededForAnnotationEdit = editingAnnotationAyah != 0 &&
                                    editingAnnotationAyah != ayah.number,
                            )
                            }
                        }
                        is LazyItem.PageDivider -> {
                            Box(
                                Modifier.graphicsLayer {
                                    translationY = verseRevealY()
                                    alpha = verseFadeAlpha()
                                },
                            ) {
                                PageBreak(
                                    page = item.page,
                                    script = settings.pageNumberScript,
                                    // The folio's figures stand on the text rules.
                                    contentPadding = ScrollGrid.column(
                                        top = if (
                                            settings.readingMode == ReadingMode.ENGLISH_ONLY
                                        ) {
                                            ScrollGrid.FOLIO_HEAD_ENGLISH
                                        } else {
                                            ScrollGrid.FOLIO_HEAD
                                        },
                                        bottom = ScrollGrid.FOLIO_FOOT,
                                    ),
                                )
                            }
                        }
                        LazyItem.NextChapter -> {
                            val next = uiState.nextSurah
                            if (next != null) {
                                NextChapterFooter(
                                    chapterNumber = next.id,
                                    nameArabic = next.nameArabic,
                                    nameTransliteration = next.nameTransliteration,
                                    nameTranslation = next.nameTranslation,
                                    revelationPlace = next.revelationPlace,
                                    ayahCount = next.ayahCount,
                                    sheen = sheen,
                                    onOpen = { advanceToNextChapter(next.id) },
                                    modifier = Modifier.graphicsLayer {
                                        translationY = verseRevealY()
                                        alpha = verseFadeAlpha()
                                    },
                                    enabled = !chapterAdvancing,
                                    pullProgress = nextChapterPull,
                                    headerMorph = footerMorph,
                                    openingAlpha = if (flying != null) 0f else 1f,
                                    onOpeningPositioned = { coords ->
                                        footerOpeningRootY = coords.positionInRoot().y
                                    },
                                )
                            }
                        }
                    }
                }
                } // LazyColumn
                } // LocalMarkHoldHost
            } // Column pull viewport (below top bar)
            // Flying next-chapter opening: continuous slide from footer → header.
            if (flying != null) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .zIndex(2f)
                        .graphicsLayer {
                            translationY = flying.startYInRoot +
                                (flying.endYInRoot - flying.startYInRoot) * flyProgress.value -
                                readerRootY
                        },
                ) {
                    ChapterOpening(
                        chapterNumber = flying.surah.id,
                        nameArabic = flying.surah.nameArabic,
                        nameTransliteration = flying.surah.nameTransliteration,
                        nameTranslation = flying.surah.nameTranslation,
                        revelationPlace = flying.surah.revelationPlace,
                        ayahCount = flying.surah.ayahCount,
                        sheen = sheen,
                        // Match the settled SurahHeader so the dissolve doesn't
                        // pop padding when the flyer unmounts.
                        compactBottom = surahOpensWithBasmalahPreface(flying.surah.id),
                        rosetteScale = 1f,
                        rosetteAlpha = 1f,
                    )
                }
            }
            // While the wheel is open a tap anywhere off it closes the wheel
            // (committing the verse under the finger) instead of reaching the
            // page. Nothing is drawn: only the rail's own edge fades to paper.
            // Each Scaffold bar catches its taps itself (AyahWheelDismissHost),
            // and the root catches a pinned player bar's.
            if (ayahSelectorExpanded) {
                Box(
                    Modifier
                        .matchParentSize()
                        .zIndex(0.5f)
                        .absorbPointerEvents { ayahSelectorDismissRequests += 1 },
                )
            }
            val latestActiveAyahForRail by rememberUpdatedState(activeAyah)
            // The rail follows the recitation only while it is actively playing.
            // A paused surah keeps a (frozen) active ayah, so following it would
            // pin the rail to that ayah and stop it tracking the reader's own
            // scrolling — the rail is visible only when not reciting, and while
            // visible it should always mirror where the reader is looking.
            val railCurrentAyah = remember(content.surah.ayahCount) {
                derivedStateOf {
                    (latestActiveAyahForRail?.takeIf { recitingActive } ?: scrolledAyah.value)
                        .coerceIn(1, content.surah.ayahCount)
                }
            }
            val railCurrentPosition = remember(content.surah.ayahCount) {
                derivedStateOf {
                    (latestActiveAyahForRail?.takeIf { recitingActive }?.toFloat() ?: scrolledAyahPosition.value)
                        .coerceIn(1f, content.surah.ayahCount.toFloat())
                }
            }
            // Page-boundary marks for the expanded selector wheel.
            val railPageStarts = remember(content.surah.id) { pageStartByAyah(content.ayahs) }
            val railHizbAyahs = remember(content.surah.id) { hizbAyahs(content.ayahs) }
            val railJuzStarts = remember(content.surah.id) { juzStartByAyah(content.ayahs) }
            val railSajdaAyahs = remember(content.surah.id) { sajdaAyahs(content.ayahs) }
            if (!mushafMode && editingAnnotationAyah == 0) {
                AyahSelectorRail(
                    ayahCount = content.surah.ayahCount,
                    side = selectorSide,
                    currentAyah = railCurrentAyah,
                    currentPosition = railCurrentPosition,
                    placeAyah = parkedPlaceAyah,
                    bookmarkedAyahs = bookmarkedAyahs,
                    pageStarts = railPageStarts,
                    hizbAyahs = railHizbAyahs,
                    juzStarts = railJuzStarts,
                    sajdaAyahs = railSajdaAyahs,
                    chromeAlpha = { topBarAlpha.value },
                    interactive = !recitingActive,
                    collapsedHitWidth = if (gathering) AyahRailGatherHitWidth else 44.dp,
                    onJumpToAyah = { ayah ->
                        backToStartSurah = null
                        scrollBack = null
                        dispatch(
                            ReaderInteractionEvent.JumpRequested(
                                ayah = ayah,
                                resumeFollowIfPlaying = isThisSurahPlaying,
                            ),
                        )
                        // No leaf to turn here: the rail is composed only when
                        // the reader is *not* in mushaf mode (see the gate on
                        // this whole block), so a branch turning the pager from
                        // it was unreachable. Should the rail ever be shown over
                        // a leaf, it will need turning again.
                    },
                    onExpandedChange = { expanded ->
                        ayahSelectorExpanded = expanded
                        // Told now, not on the next LaunchedEffect pass, so the
                        // root's dim over a pinned bar starts on the same frame.
                        onAyahSelectorExpandedChange(expanded)
                        if (expanded && ayahRailTipOpen) {
                            viewModel.dismissAyahRailTip()
                            ayahRailTipOpen = false
                        }
                    },
                    onCollapsedCenterY = { centerY -> ayahRailTipCenterY = centerY },
                    dismissRequests = ayahSelectorDismissRequests,
                    modifier = Modifier
                        .align(
                            if (selectorSide == AyahSelectorSide.RIGHT) {
                                AbsoluteAlignment.CenterRight
                            } else {
                                AbsoluteAlignment.CenterLeft
                            },
                        )
                        .fillMaxHeight()
                        .padding(top = padding.calculateTopPadding())
                        .zIndex(1f),
                )
            }

            // Scroll layout: above the scaffold PlayerBar. Mushaf hosts its
            // own roundel on the leaf's foot, above the dial and play row.
            if (!mushafMode) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .matchParentSize()
                        .zIndex(1.2f),
                ) {
                    FloatingPaperControl(visible = showReturnToAyah) {
                        IslamicReturnToAyahButton(
                            heading = if (activeAyahPlacement.value.pointUp) {
                                ReturnArrowHeading.Up
                            } else {
                                ReturnArrowHeading.Down
                            },
                            onClick = {
                                dispatch(ReaderInteractionEvent.EnableFollow)
                            },
                        )
                    }
                    FloatingPaperControl(visible = showBackToStart) {
                        BackToStartPill(
                            onClick = ::goBackToStart,
                            onDismiss = { backToStartSurah = null },
                        )
                    }
                    FloatingPaperControl(visible = showScrollBack) {
                        ScrollBackPill(onClick = ::scrollBackDown)
                    }
                }
            }

        }
    }

        // Opaque bar over the status-bar strip while reciting, so the verse
        // scrolling up never shows beneath the notch/camera. Held steady
        // across loop restarts via recitingActive.
        if (recitingActive && statusBarTop > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop)
                    .background(MaterialTheme.colorScheme.background)
                    .zIndex(1.5f),
            )
        }

        // Read only while the lesson shows; see ayahRailTipCenterY. Otherwise
        // the last centre it showed at: the tip starts drawing a frame before
        // onRenderedChange reports it, and a NaN target (Dp.Unspecified) would
        // reach its lane's offset and fail to round in layout.
        val railTipTargetY = remember { FloatArray(1) }
        if ((ayahRailTipVisible || ayahRailTipRendered) && ayahRailTipCenterY.isFinite()) {
            railTipTargetY[0] = ayahRailTipCenterY
        }
        AyahRailTip(
            visible = ayahRailTipVisible && !mushafMode,
            railSide = settings.ayahSelectorSide,
            targetCenterY = with(density) { railTipTargetY[0].toDp() },
            onDismiss = {
                viewModel.dismissAyahRailTip()
                ayahRailTipOpen = false
            },
            onRenderedChange = { ayahRailTipRendered = it },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1.7f),
        )

        BookmarkNoteTip(
            visible = bookmarkNoteTipVisible && bookmarkNoteTipRibbonCenterY.isFinite(),
            ribbonSide = bookmarkTipSide,
            targetCenterY = with(density) { bookmarkNoteTipRibbonCenterY.toDp() },
            onDismiss = {
                viewModel.dismissBookmarkNoteTip()
                bookmarkNoteTipOpen = false
            },
            onRenderedChange = { rendered ->
                bookmarkNoteTipRendered = rendered
                if (!rendered && !bookmarkNoteTipOpen) {
                    bookmarkNoteTipSurah = 0
                    bookmarkNoteTipAyah = 0
                    bookmarkNoteTipRibbonCenterY = Float.NaN
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1.7f),
        )

        if (!mushafMode) {
            HeaderPanelSlot(header, playbackBarBodyHeight, Modifier.zIndex(1.75f)) { room ->
                readerPanels(room, Modifier)
            }
        }

        val tafsirChapter = uiState.content?.takeIf { it.surah.id == renderedSurahId }
        InkRevealOverlay(
            visible = showTafsir && tafsirChapter != null,
            backgroundColor = contrastingOverlayColorScheme(LocalThemeMode.current).background,
            modifier = Modifier.zIndex(1.8f),
            originX = tafsirOrigin.x,
            originY = tafsirOrigin.y,
            onRenderedChange = { tafsirRendered = it },
        ) {
            if (tafsirChapter != null) {
                TafsirPage(
                    chapter = tafsirChapter,
                    ayah = tafsirAyah,
                    main = settings.tafsirEdition,
                    // The reader's own is already here; the others follow in a moment.
                    tafsirs = tafsirsOf(
                        tafsirChapter.surah.id, tafsirForSurah.value,
                        viewModel.allTafsirsForSurah.collectAsStateWithLifecycle().value,
                    ),
                    downloads = viewModel.tafsirs,
                    translations = viewModel.translationsForSurah.collectAsStateWithLifecycle().value
                        .takeIf { it.first == tafsirChapter.surah.id }?.second.orEmpty(),
                    fontScale = settings.fontScale,
                    useArabicIndicDigits = settings.verseNumberScript == VerseNumberScript.ARABIC,
                    onAyahChange = { ayah ->
                        tafsirAyah = ayah
                        // The reader keeps up beneath, so closing uncovers the verse just read about.
                        scope.launch { focusController.focus(ayah, animate = false) }
                    },
                    onOpenEdition = viewModel::openTafsir,
                    onClose = { showTafsir = false },
                )
            }
        }

        // The repeat question is an ink bleed on this sheet, not a dialog: the
        // shared InkRevealOverlay soaks the reader paper from the player bar's
        // repeat control, exactly as the Root Word Viewer opens. It must live
        // inside this Box so the bleed has the sheet to spread across.
        val repeatContent = uiState.content
        val repeatOverlayColors = contrastingOverlayColorScheme(LocalThemeMode.current)
        // Read outside the `let`, and into locals.
        //
        // These four were unboxed inside the lambda, and in a debug build that
        // NPEd on `Integer.intValue()` after a page turn — reliably, twice out
        // of two. The null is not observable: logging the four values at that
        // same spot makes the crash go away, every time, and prints four
        // non-null numbers. So this does not claim to name which read came back
        // null; it stops the unboxing happening inside a nested lambda inside a
        // conditional, which is the shape the fault needs. Semantics are
        // unchanged for every case that has a defined answer, and the last
        // resort is the first verse rather than a crash.
        val activeNow = activeAyah
        val jumpNow = requestedJumpAyah.takeIf { n -> n > 0 }
        val scrolledNow: Int? = scrolledAyah.value
        val repeatStartAyah = repeatContent?.let {
            val chosen = activeNow ?: jumpNow ?: startAyah ?: scrolledNow ?: 1
            chosen.coerceIn(1, it.surah.ayahCount.coerceAtLeast(1))
        }
        InkRevealOverlay(
            visible = showRepeatDialog && repeatContent != null,
            backgroundColor = repeatOverlayColors.background,
            modifier = Modifier.zIndex(1.8f),
            originX = REPEAT_BLEED_ORIGIN_X,
            originY = REPEAT_BLEED_ORIGIN_Y,
            onRenderedChange = { repeatRendered = it },
        ) {
            // The overlay swaps the sheet out from under its content, so it
            // has to swap the ink ladder and accents too.
            CompositionLocalProvider(
                LocalQuranAccents provides contrastingOverlayAccents(),
                LocalQuranInk provides contrastingOverlayInk(LocalThemeMode.current),
            ) {
    MaterialTheme(
                    colorScheme = repeatOverlayColors,
                    typography = MaterialTheme.typography,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        // Nothing beneath the bleed may be touched through it.
                        Box(Modifier.matchParentSize().absorbPointerEvents())
                        if (repeatContent != null && repeatStartAyah != null) {
                            RepeatSheet(
                                ayahCount = repeatContent.surah.ayahCount,
                                repeatMode = playerState.repeatMode,
                                repeatRange = playerState.repeatRange
                                    .takeIf { playerState.nowPlaying?.surahId == renderedSurahId },
                                currentAyah = repeatStartAyah,
                                retainedChoice = retainedRepeatChoice,
                                onDismiss = { showRepeatDialog = false },
                                onRepeatMode = viewModel::setRepeatMode,
                                onRepeatRange = { from, to ->
                                    dispatch(ReaderInteractionEvent.EnableFollow)
                                    viewModel.setRepeatRange(from, to)
                                },
                                onChoiceApplied = { retainedRepeatChoice = it },
                            )
                        }
                    }
                }
            }
        }
    }
}
}

/**
 * Where the repeat bleed starts, as a fraction of the reader sheet: low and
 * centred, on the player bar that carries the repeat control, so the ink reads
 * as spreading out of the thing that was touched.
 */
private const val REPEAT_BLEED_ORIGIN_X = 0.5f
private const val REPEAT_BLEED_ORIGIN_Y = 0.88f

/** Chrome / rail / bookmark fade while recitation starts or stops. */
private const val ChromeRecedeMs = InkEngine.CHROME_RECEDE_MS

/**
 * In-surah English search state: whether the top bar is in search mode, the
 * live query, and which match is current. Backed by rememberSaveable so an
 * open search survives rotation and process recreation.
 */
private class SurahSearchState(
    activeState: MutableState<Boolean>,
    /** The search field's own text state; typing edits it in place. */
    val queryField: TextFieldState,
    indexState: MutableState<Int>,
) {
    var active by activeState
    val query: String get() = queryField.text.toString()
    var index by indexState

    /** Non-null while a usable query is live (search open, ≥ 2 chars). */
    val activeQuery: String?
        get() = query.trim().takeIf { active && it.length >= 2 }

    fun open() {
        queryField.clearText()
        index = 0
        active = true
    }

    /** The query stays in the field while that fades; [open] clears it. */
    fun close() {
        active = false
        index = 0
    }
}

@Composable
private fun rememberSurahSearchState(): SurahSearchState {
    val active = rememberSaveable { mutableStateOf(false) }
    val query = rememberTextFieldState()
    val index = rememberSaveable { mutableIntStateOf(0) }
    return remember { SurahSearchState(active, query, index) }
}

/**
 * A Scaffold bar that, while the ayah wheel is open, closes the wheel on a tap
 * instead of passing it to the bar's controls.
 */
@Composable
private fun AyahWheelDismissHost(
    expanded: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box {
        content()
        if (expanded) {
            Box(Modifier.matchParentSize().absorbPointerEvents { onDismiss() })
        }
    }
}

/**
 * The high frame-rate vote that keeps the ink wash and glimmer at the panel's
 * top rate while the voice is being followed in the scrolling reader.
 *
 * Their motion is drawn every frame from the frame clock, but with no vote the
 * platform may hold a panel with an adaptive rate at its normal (60 Hz) tier
 * when nothing is being touched, and a wash sampled sixty times a second reads
 * as stutter next to one at 120. The vote is cast only while the clock
 * advances (audio playing), so a paused or idle reader still lets the panel
 * drop. The Mushaf keeps its own rule (it votes only while a leaf turns, see
 * TurningFrameRate), so listening there is unchanged.
 *
 * Its own composable, and an empty node, so that reading
 * [HighlightTimeline.advancing] (which flips on every play, pause and buffering
 * stall) restarts only this scope and never the reader around it.
 */
@Composable
private fun InkFrameRateVote(high: Boolean) {
    val advancing = LocalHighlightTimeline.current.advancing
    // [high] is only ever false from the developer "120 Hz ink" switch, which
    // casts an explicit normal-rate vote: merely withdrawing the high vote
    // leaves the platform free to hold 120 Hz anyway, so the A/B shows nothing.
    val category = if (high) FrameRateCategory.High else FrameRateCategory.Normal
    Box(
        Modifier
            .fillMaxSize()
            .then(if (advancing) Modifier.preferredFrameRate(category) else Modifier),
    )
}

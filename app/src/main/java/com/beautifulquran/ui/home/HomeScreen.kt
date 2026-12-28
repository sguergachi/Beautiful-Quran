package com.beautifulquran.ui.home

import com.beautifulquran.ui.theme.fitOneLine
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import android.os.SystemClock
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.withFrameMillis
import androidx.compose.foundation.focusable
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import android.view.HapticFeedbackConstants
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.res.stringResource
import com.beautifulquran.R
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.SurahWordSearchSection
import com.beautifulquran.data.model.WordSearchHit
import com.beautifulquran.data.AyahSelectorSide
import com.beautifulquran.domain.WORD_SEARCH_PREVIEW_LIMIT
import com.beautifulquran.domain.searchHitHighlightSpans
import com.beautifulquran.domain.spellingCorrection
import com.beautifulquran.ui.reader.VerseBookmarkRibbon
import com.beautifulquran.ui.reader.CAPS_TRACKING
import com.beautifulquran.ui.reader.remainingUnfurlSignal
import com.beautifulquran.ui.theme.quietSuppliedBrackets
import com.beautifulquran.ui.theme.ArabicTitleStyle
import com.beautifulquran.ui.theme.FloatingPaperControl
import com.beautifulquran.ui.theme.FloatingPaperEnter
import com.beautifulquran.ui.theme.FloatingPaperExit
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.typeScale
import com.beautifulquran.ui.theme.PaperSearchField
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.verticalFadingEdges
import com.beautifulquran.ui.theme.QuranTheme

/** The pin count before the chapters first arrive. */
internal const val PINS_NOT_LOADED = -1

/** A pin was made, rather than the saved ones loading in. */
internal fun pinsGrew(seen: Int, now: Int): Boolean = seen != PINS_NOT_LOADED && now > seen

/** The chapter list's first content item — focusing search returns here. */
private const val SEARCH_ITEM_INDEX = 0

/** How far (px) the list must move before a scroll counts as "dismiss". */
internal const val DISMISS_SCROLL_THRESHOLD_PX = 24

/**
 * Whether the Continue pill docks away into its chapter row once the row is
 * fully in view. OFF: the pill stays at the foot of Chapters whenever a place
 * exists, so the way back to listening is always within reach (PR #970).
 *
 * The whole dock/undock flight below (dwell, ghost flight, row-bounds morph)
 * is kept as dead code behind this flag in case we want it back later:
 * flip it to `true` to restore the earlier behaviour. With it off,
 * [continueRowVisible] is always false, so no flight ever arms.
 */
internal const val ContinueDocksIntoRow = false

/** The pill's flight up to its row: far enough to travel that it earns a
 * drawer-scale duration; the strong ease-in-out keeps both ends graceful. */
internal const val ContinueDockMs = 500

/** The return flight settles at the same graceful pace. */
internal const val ContinueUndockMs = 500

/**
 * Strong ease-in-out for on-screen movement: the flight leaves and lands
 * gently instead of snapping at either end.
 */
internal val ContinueFlightEase = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

/** Grace so fast scrolls never flap the pill: the row must sit fully in
 * view a beat before the dock flight runs. */
internal const val ContinueDockDwellMs = 500L

/** Raw flight progress where the docked pill starts fading into its row. */
internal const val ContinueDockFadeFrom = 0.5f

private val HomeRibbonLane = 28.dp
private val HomeRibbonWidth = 13.dp
private val HomeRibbonGutter = (HomeRibbonLane - HomeRibbonWidth) / 2f
private val HomeStartInset = HomeRibbonLane
private val HomeEndInset = 28.dp
private val HomeNumberColumn = 26.dp
private val HomeRowRibbonGutter = (HomeNumberColumn - HomeRibbonWidth) / 2f
private val HomeColumnGap = 4.dp
private val HomeArabicOpticalInset = 4.dp
private val TopBoundRibbonHeight = 96.dp
/** Paper above the PINNED flag: the first-label air the search list uses. */
private val PinnedBlockTop = 16.dp
/** Paper between the flag and the band it heads. */
private val PinnedFlagGap = 8.dp
/** Paper between the pinned band and the full list below it. */
private val PinnedGroupGap = 20.dp
/** Pinned rows are set compact: 10 dp bands against the list's 15 dp. */
private val PinnedRowVertical = 10.dp
/**
 * Paper margin between the field and where scrolled ink dies: the feather
 * finishes dissolving a row here, so fading rows never brush the bar. While
 * the field is focused the same margin sits under the receded masthead, so
 * both states put the bar in the same spot over the first ink.
 */
private val SearchBottomBreath = 10.dp
/**
 * The scroll feather. It must end where the list's first ink starts at
 * rest, so at-rest ink renders at full alpha and scrolling ink dissolves
 * exactly from there (see the content padding beside the list).
 */
private val SearchBottomFeather = 22.dp
/**
 * How far the first chapter row's ink rides below its own box top, measured
 * on paper: the 15 dp band under the row's edge plus the cap slack inside
 * titleMedium's line box. Re-measure if the row's title style changes.
 */
private val HomeRowInkLeading = 5.dp
/**
 * Top breath of a section label that is the list's first ink while
 * searching; it owns the same air as the first chapter row.
 */
private val SearchFirstLabelTop = 16.dp

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    /** Search hits carry a word position, or zero plus [searchText] when the
     * visible match is a translator addition with no Quran-word position. */
    onOpenSurah: (surahId: Int, ayah: Int?, wordPosition: Int?, searchText: String?) -> Unit,
    /** Opens where the listening is (play bar, Continue): with the voice if it
     *  is reciting, else at the verse it was last heard on. */
    onOpenListening: (surahId: Int, ayah: Int) -> Unit,
    onOpenSearchHit: (hit: WordSearchHit, query: String) -> Unit = { hit, query ->
        onOpenSurah(hit.surahId, hit.ayahNumber, hit.position, query)
    },
    onOpenSettings: () -> Unit,
    /** True while the paper stack is on (or near) the chapter list — drives
     *  the floating transport's enter/exit across page turns. */
    coverSheetVisible: Boolean = true,
    /** A reader turn has committed, so its parked place should be revealed on return. */
    readerVisitActive: Boolean = false,
    /** Actual chapter identity and unobscured, prepared reader visibility. */
    readingChapterId: Int = 0,
    readerReadingActive: Boolean = false,
    /** The returning chapter sheet is close enough to prepare its entering ribbon lane. */
    chapterRibbonReady: Boolean = true,
    /** Number of saved verses; zero removes the Home-page ribbon entirely. */
    bookmarkCount: Int = 0,
    onOpenBookmarks: () -> Unit = {},
    /** True while one of this sheet's ink surfaces (the pinning lesson) is
     * up or still closing, so the paper stack holds still beneath it. */
    onInkOverlayVisibilityChange: (Boolean) -> Unit = {},
    /**
     * The chapter bar is pinned above the paper stack, so this sheet does
     * not draw a second transport. [pinnedPlaybackHeight] is that bar's
     * body, already above the navigation inset. Read it here, not in the
     * activity, so the pill's expansion does not recompose the reader.
     */
    playbackPinned: Boolean = false,
    pinnedPlaybackHeight: () -> Dp = { 0.dp },
    playbackHost: com.beautifulquran.ui.reader.PinnedPlaybackHost? = null,
) {
    // Lazy content runs later: its pinned rows and the filtered list must
    // capture the same state, or a pin can emit the same chapter key twice.
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
    val focusManager = LocalFocusManager.current
    val floatingPlayback = uiState.floatingPlayback
    // ContentPadding matches each fade so the first and last ink sit clear of
    // them at rest; rows only dissolve once they scroll into one.
    val listFadeBottom = 48.dp
    // Measured height of the floating transport; falls back to the clearance
    // estimate until the first layout pass. Used as bottomInset so the soft
    // fade sits on the paper just above the bar, matching the reader.
    var floatingPlaybackHeight by remember { mutableStateOf(FloatingPlaybackListClearance) }

    // Focus + geometry that anchor the fading dials pane just under the search
    // field, floating over the surah list.
    var searchFocused by remember { mutableStateOf(false) }
    var boxTop by remember { mutableFloatStateOf(0f) }
    var boxLeft by remember { mutableFloatStateOf(0f) }
    var boxHeight by remember { mutableFloatStateOf(0f) }
    var searchBottom by remember { mutableFloatStateOf(0f) }
    var searchBounds by remember { mutableStateOf<Rect?>(null) }
    var searchPaneBounds by remember { mutableStateOf<Rect?>(null) }
    val listState = rememberLazyListState()
    // The list is the app's home: a restart — after a crash as much as a cold
    // launch — opens on the chapter that was last under the thumb, not the top.
    LaunchedEffect(listState) {
        val (index, offset) = viewModel.chapterListAnchor() ?: return@LaunchedEffect
        if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
            return@LaunchedEffect
        }
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        listState.scrollToItem(index.coerceIn(0, listState.layoutInfo.totalItemsCount - 1), offset)
    }
    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
            .filterNot { (scrolling, _, _) -> scrolling }
            .collect { (_, index, offset) -> viewModel.rememberChapterListAnchor(index, offset) }
    }
    val searchPaneVisible = searchFocused && uiState.query.isEmpty()
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density).toFloat()
    val searchPaneTopGap = 12.dp
    val searchPaneBottomGap = 10.dp
    val searchPaneTopGapPx = with(density) { searchPaneTopGap.toPx() }
    val searchPaneBottomGapPx = with(density) { searchPaneBottomGap.toPx() }
    // Read where the pane is measured, not here: the field's and the box's
    // window bounds move with the sheet on every frame of a page turn, and
    // read in composition they recomposed the whole of Chapters each time.
    val searchPaneHeight: Density.() -> Dp = {
        val paneTop = searchBottom - boxTop + searchPaneTopGapPx
        val paneBottom = boxHeight - imeBottom - searchPaneBottomGapPx
        (paneBottom - paneTop).coerceAtLeast(0f).toDp()
    }
    val searching = uiState.query.isNotBlank()
    // Search mode: field focused or a query still on the sheet (results stay
    // after the keyboard dismisses). Float stays gone for the whole stretch.
    val searchActive = searchFocused || searching
    val showFloatingPlayback = shouldShowFloatingPlayback(
        nowPlayingPresent = floatingPlayback != null,
        coverSheetVisible = coverSheetVisible,
        searchActive = searchActive,
    )
    // The list reaches the screen edge. A visible bar clears its own paper.
    // With no bar, the last row still sits above the gesture inset.
    val navigationBottom = with(density) {
        WindowInsets.navigationBars.getBottom(density).toDp()
    }
    // No staging on dismiss anywhere: Close clears the session in the
    // same frame the sweep starts, so the inset target falls at tap and
    // glides with the slide — bar, fade band, and rows travel as one.
    // (host.closing still stages the chrome layering above; just never
    // the paper: holding the inset through the slide reads as a second
    // bar sliding behind the first.)
    val pinnedSession = playbackPinned && !searchActive && floatingPlayback != null
    // The transport owns the bottom paper while it is up: the pill stands
    // down entirely instead of stacking above it.
    val transportOnScreen = !playbackPinned && showFloatingPlayback
    // The reading place lives in its chapter row. While that row is
    // scrolled out of view the pill floats at the bottom; once the row
    // itself is visible the pill docks away so the row owns the tap.
    val continueSurahId = uiState.continueTarget?.surah?.id
    // Pinned chapters lead the list (search owns the sheet while active);
    // a pinned chapter's copy up there owns the place.
    val showPinned = !searching && uiState.pinned.isNotEmpty()
    val pinnedOrder = if (showPinned) uiState.pinned.map { it.id } else emptyList()
    val placeKey = placeRowKey(continueSurahId)
    // The list must have measured before the pill may rise: on the sheet's
    // first composition the row-visibility rule cannot see any row yet, and
    // a pill that shows before then pops, dwells, and flies to a row that
    // was in view all along — instead of never appearing.
    val continueListLaidOut by remember(listState) {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }
    }
    // Dock only once the row is fully in view — flying to a sliver reads
    // as a miss. The row then owns the tap; the pill lands on its bounds.
    val continueRowVisible by remember(placeKey, searching) {
        derivedStateOf {
            if (!ContinueDocksIntoRow || continueSurahId == null || searching) {
                false
            } else {
                val info = listState.layoutInfo
                info.visibleItemsInfo.firstOrNull { it.key == placeKey }?.let { item ->
                    item.offset >= info.viewportStartOffset &&
                        item.offset + item.size <= info.viewportEndOffset
                } == true
            }
        }
    }
    val showContinuePill = shouldShowContinuePill(
        continuePresent = uiState.continueTarget != null,
        searchActive = searchActive,
        coverVisible = coverSheetVisible,
        continueRowVisible = continueRowVisible,
        transportVisible = transportOnScreen,
        listLaidOut = continueListLaidOut,
    )
    var continuePillHeight by remember { mutableStateOf(0.dp) }
    // Window bounds of the resting pill and its chapter row, for the dock
    // flight. The seat freezes while the pill is up: exit frames must not
    // shift the launch point. The row rect tracks live so the ghost homes
    // onto the row even while the list is still moving under it.
    var pillSeatRect by remember { mutableStateOf<Rect?>(null) }
    var continueRowRect by remember { mutableStateOf<Rect?>(null) }
    var pillWasShown by remember { mutableStateOf(false) }
    var dockStart by remember { mutableStateOf<Rect?>(null) }
    var docking by remember { mutableStateOf(false) }
    var dockProgress by remember { mutableFloatStateOf(0f) }
    var undockStart by remember { mutableStateOf<Rect?>(null) }
    var undocking by remember { mutableStateOf(false) }
    var undockProgress by remember { mutableFloatStateOf(0f) }
    var rowWasVisible by remember { mutableStateOf(false) }
    var dockReady by remember { mutableStateOf(false) }
    var undockArrived by remember { mutableStateOf(false) }
    /** True once a dock flight has landed and the row owns the place. */
    var docked by remember { mutableStateOf(false) }
    // The transport owns the bottom paper while it is up: stand the pill
    // down and forget its flight history so nothing launches from a stale
    // seat or lands on the transport's paper.
    if (transportOnScreen) {
        pillWasShown = false
        rowWasVisible = false
        docked = false
        docking = false
        dockStart = null
        undocking = false
        undockStart = null
    }
    // The pill holds its seat through the dwell so the flight launches
    // from the visible pill instead of chasing a half-second-old fade —
    // and keeps its list clearance, so arrival never shifts rows under
    // the waiting row and flaps the visibility guard.
    val dwellHolding = continueRowVisible && pillWasShown && !searchActive && coverSheetVisible
    // Dock flights run once the row has sat fully in view through the
    // dwell: fly the pill to the row — morphing onto its exact bounds —
    // instead of fading it away. Fast scrolls never arm the flight.
    if (showContinuePill) pillWasShown = true
    if (continueRowVisible && pillWasShown && !docking && !undocking && dockReady) {
        val start = pillSeatRect
        val end = if (!searching && coverSheetVisible) continueRowRect else null
        if (start != null && end != null) {
            dockStart = start
            docking = true
            pillWasShown = false
        }
    }
    if (continueRowVisible) rowWasVisible = true
    // The row left through the top while it owned the place: peel a copy
    // off the row and fly it back down to the pill's seat. A bottom exit
    // just lets the pill slide up on its own enter.
    val continueIndex = continueLazyIndex(
        uiState.surahs.map { it.id }.filterNot { it in pinnedOrder },
        continueSurahId,
        searching,
        pinnedOrder,
    )
    if (!continueRowVisible && rowWasVisible && !docking && !undocking) {
        val seat = pillSeatRect
        val start = continueRowRect
        if (seat != null && start != null && !searchActive && coverSheetVisible &&
            continueIndex >= 0 && listState.firstVisibleItemIndex >= continueIndex &&
            docked
        ) {
            undockStart = start
            undocking = true
        } else {
            // No landing owns the row, a bottom exit, or nowhere to fly
            // from: the pill returns on its plain enter, flightless.
            docked = false
        }
        rowWasVisible = false
    }
    LaunchedEffect(continueRowVisible, pillWasShown, searchActive, coverSheetVisible) {
        // showContinuePill is already false once the row is visible, so the
        // dwell watches pillWasShown (the pill was up when the row arrived).
        if (continueRowVisible && pillWasShown && !searchActive && coverSheetVisible) {
            delay(ContinueDockDwellMs)
            dockReady = true
        } else {
            dockReady = false
        }
    }
    LaunchedEffect(docking) {
        if (docking) {
            dockProgress = 0f
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(ContinueDockMs, easing = LinearEasing),
            ) { value, _ -> dockProgress = value }
            docked = true
            docking = false
            dockStart = null
        }
    }
    LaunchedEffect(undocking) {
        if (undocking) {
            undockProgress = 0f
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(ContinueUndockMs, easing = LinearEasing),
            ) { value, _ -> undockProgress = value }
            docked = false
            undocking = false
            undockStart = null
            undockArrived = true
        }
    }
    // The row came back, or search/cover took the sheet: abandon any
    // flight and let the floats' own enters bring them back.
    LaunchedEffect(continueRowVisible, searchActive, coverSheetVisible) {
        if (!continueRowVisible || searchActive || !coverSheetVisible) {
            docking = false
            dockStart = null
        }
        if (continueRowVisible || searchActive || !coverSheetVisible) {
            undocking = false
            undockStart = null
        }
        if (searchActive || !coverSheetVisible) {
            pillWasShown = false
            rowWasVisible = false
            docked = false
        }
    }
    // The undocked pill lands exactly on its seat: skip its enter so the
    // handoff from the ghost is seamless. Any later hide re-arms it.
    LaunchedEffect(showContinuePill) {
        if (!showContinuePill) undockArrived = false
    }
    val listBottomInsetTarget = homeListBottomInset(
        pinnedSession = pinnedSession,
        pinnedHeight = if (pinnedSession) pinnedPlaybackHeight() else 0.dp,
        floatingVisible = showFloatingPlayback,
        floatingHeight = floatingPlaybackHeight,
        navigationBottom = navigationBottom,
        continueVisible = showContinuePill || dwellHolding,
        continueHeight = continuePillHeight,
    )
    // One motion, not two: the sweep and the inset share duration and
    // easing, so bar, fade band, and rows travel down together. Staging
    // them (hold, then settle) reads as a second bar sliding behind.
    val listBottomInset by animateDpAsState(
        targetValue = listBottomInsetTarget,
        animationSpec = tween(260),
        label = "homeListBottomInset",
    )
    val host = playbackHost
    if (host != null) {
        if (!host.closing) {
            val session = floatingPlayback != null && !searchActive
            if (host.coverSession != session) host.coverSession = session
            if (host.chapterLabel != floatingPlayback?.surah?.nameTransliteration.orEmpty()) {
                host.chapterLabel = floatingPlayback?.surah?.nameTransliteration.orEmpty()
            }
            val ayah = floatingPlayback?.let { "${it.surah.id}:${it.ayah}" }.orEmpty()
            if (host.ayahLabel != ayah) host.ayahLabel = ayah
        }
        SideEffect {
            host.onOpenNowPlaying = open@{
                val target = floatingPlayback ?: return@open
                focusManager.clearFocus()
                onOpenListening(target.surah.id, target.ayah)
            }
            host.onClose = viewModel::dismissFloatingPlayback
        }
    }
    val listBottomPadding = listFadeBottom + listBottomInset
    val showSurahMatches = searching && uiState.surahs.isNotEmpty()
    val showWordSections = searching &&
        (uiState.wordSections.isNotEmpty() || uiState.wordSearchLoading)
    val showEmpty = searching &&
        uiState.surahs.isEmpty() &&
        uiState.wordSections.isEmpty() &&
        !uiState.wordSearchLoading
    val correctedQuery = spellingCorrection(uiState.wordSections.flatMap { it.hits })
    var previousBookmarkCount by remember { mutableIntStateOf(bookmarkCount) }
    var ribbonUnfurlPending by remember { mutableStateOf(false) }
    var ribbonUnfurlEpoch by remember { mutableIntStateOf(0) }
    var placeRibbonUnfurlPending by remember { mutableStateOf(false) }
    var placeRibbonUnfurlEpoch by remember { mutableIntStateOf(0) }

    // A mark is normally added on Reader while Home is covered. Remember that
    // event, then begin the long unfurl only once the page turn exposes Home.
    LaunchedEffect(bookmarkCount) {
        if (bookmarkCount > previousBookmarkCount) ribbonUnfurlPending = true
        previousBookmarkCount = bookmarkCount
    }
    LaunchedEffect(coverSheetVisible, ribbonUnfurlPending) {
        if (coverSheetVisible && ribbonUnfurlPending) {
            ribbonUnfurlEpoch++
            ribbonUnfurlPending = false
        }
    }
    LaunchedEffect(readerVisitActive) {
        if (readerVisitActive) placeRibbonUnfurlPending = true
    }
    LaunchedEffect(chapterRibbonReady, placeRibbonUnfurlPending, uiState.continueTarget) {
        if (
            shouldUnfurlReadingPlaceRibbon(
                pendingReturn = placeRibbonUnfurlPending,
                chapterRibbonReady = chapterRibbonReady,
                currentPlacePresent = uiState.continueTarget != null,
            )
        ) {
            placeRibbonUnfurlEpoch++
            placeRibbonUnfurlPending = false
        }
    }

    // Lift the results to the top on focus, then dismiss the keyboard
    // on a deliberate scroll. Results stay: searchActive covers a query
    // without focus, so the field keeps its fixed seat while the keyboard
    // and dials go away. Back still dismisses without scrolling.
    LaunchedEffect(searchFocused) {
        if (!searchFocused) return@LaunchedEffect
        listState.animateScrollToItem(SEARCH_ITEM_INDEX)
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
            .drop(1)
            .collect { (isScrolling, index, offset) ->
                if (shouldDismissSearchOnScroll(isScrolling, index, offset)) {
                    focusManager.clearFocus()
                }
            }
    }

    BackHandler(enabled = searchFocused) { focusManager.clearFocus() }

    // Only a qualifying long read reached by hand-scrolling the chapter list
    // can offer pinning. Visibility boundaries account for time without a ticker.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val readingForPinTip = readerReadingActive && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    DisposableEffect(readingChapterId, readingForPinTip, chapterRibbonReady) {
        viewModel.observePinTipVisit(readingChapterId, readingForPinTip, chapterRibbonReady, SystemClock.elapsedRealtime())
        onDispose {
            viewModel.pausePinTipReading(SystemClock.elapsedRealtime())
        }
    }
    val titleScope = rememberCoroutineScope()
    val pinTipChapter by viewModel.pinTipChapter.collectAsStateWithLifecycle()
    val pinTipDiagnostic by viewModel.pinTipDiagnostic.collectAsStateWithLifecycle()
    val diagnosticContext = LocalContext.current
    LaunchedEffect(pinTipDiagnostic) {
        pinTipDiagnostic?.let {
            android.widget.Toast.makeText(diagnosticContext, it, android.widget.Toast.LENGTH_LONG).show()
            viewModel.pinTipDiagnosticShown()
        }
    }
    // The lesson points at the chapter that was read, wherever the reading
    // place is: dwell in the reader never moves Continue (only listening does).
    val pinTipRowKey = pinTipChapter?.let(::chapterKey)
    // The row is placed from the list's own layout info, not captured from the
    // row: the target can be any visible row, and a row cannot be asked to
    // report once the guide is already up.
    var pinListBounds by remember { mutableStateOf<Rect?>(null) }
    fun pinTipRowRectNow(): Rect? {
        val key = pinTipRowKey ?: return null
        val bounds = pinListBounds ?: return null
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
        return Rect(bounds.left, bounds.top + item.offset, bounds.right, bounds.top + item.offset + item.size)
    }
    val pinTipRowVisible by remember(pinTipRowKey) {
        derivedStateOf {
            val info = listState.layoutInfo
            pinTipRowKey != null && info.visibleItemsInfo.firstOrNull { it.key == pinTipRowKey }?.let { item ->
                item.offset >= info.viewportStartOffset &&
                    item.offset + item.size <= info.viewportEndOffset
            } == true
        }
    }
    var pinTipOpen by remember { mutableStateOf(false) }
    var pinTipRendered by remember { mutableStateOf(false) }
    fun closePinTip() {
        viewModel.dismissPinTip()
        pinTipOpen = false
    }
    // One set of pinned ids and one pin handler for every place a chapter
    // can be held: the rows and the Continue pill pin the same way.
    val pinnedIds = remember(uiState.pinned) { uiState.pinned.mapTo(HashSet()) { it.id } }
    // Pinning a chapter from the top of the sheet would grow the group above
    // the viewport, out of sight (the list holds its place by key). Bring the
    // group down into view instead, whether the pin was made here or in the
    // reader; a reader deep in the list keeps their place. The place is read as
    // the pins change, before the list is measured with the grown group.
    val pinnedCount = uiState.pinned.size
    val chaptersLoaded = uiState.allSurahs.isNotEmpty()
    val listWasAtTop = remember(pinnedCount) {
        Snapshot.withoutReadObservation { !listState.canScrollBackward }
    }
    val seenPins = remember { intArrayOf(if (chaptersLoaded) pinnedCount else PINS_NOT_LOADED) }
    LaunchedEffect(pinnedCount, chaptersLoaded) {
        if (!chaptersLoaded) return@LaunchedEffect
        val grew = pinsGrew(seenPins[0], pinnedCount)
        seenPins[0] = pinnedCount
        if (grew && listWasAtTop) listState.animateScrollToItem(0)
    }
    // The chapter just pinned or unpinned travels to its new seat above the
    // others, still wet, and dries off over the glide. Held here, not in the
    // row: the row restarts in its new seat.
    val reflowScope = rememberCoroutineScope()
    var movedChapter by remember { mutableStateOf<Int?>(null) }
    val movedWet = remember { Animatable(0f) }
    val wetInk = MaterialTheme.colorScheme.primary.copy(alpha = WetInkAlpha)
    fun toggleChapterPinned(id: Int) {
        // The lesson completes on a real pin, not on the hold.
        if (pinTipOpen && id !in pinnedIds) closePinTip()
        movedChapter = id
        reflowScope.launch {
            movedWet.snapTo(1f)
            movedWet.animateTo(0f, tween(HoldDryMs, easing = LinearOutSlowInEasing))
            movedChapter = null
        }
        viewModel.togglePinned(id)
    }
    // Layout facts read through derivedStateOf: the place row's bounds move
    // on every scroll frame and must not recompose the sheet (PERFORMANCE.md).
    val placeRowMeasured by remember { derivedStateOf { pinListBounds != null } }
    val listScrolling by remember { derivedStateOf { listState.isScrollInProgress } }
    // Never during a scroll: it would open and be put away by that same
    // scroll, spent without being seen.
    val pinTipEligible = coverSheetVisible && chapterRibbonReady && !searchActive &&
        pinTipChapter != null && uiState.pinned.isEmpty() && pinTipRowVisible &&
        !docking && !undocking &&
        !transportOnScreen && placeRowMeasured && !listScrolling
    // The chapter that earned the lesson may be nowhere near the list's last
    // position (Continue and search open it from anywhere): bring its row into
    // view, in the upper part of the screen, so the lesson has a row to point at.
    // Not keyed on the row's visibility: it turns true as the scroll brings the row
    // into view, which would cancel the scroll before it reaches its resting place.
    LaunchedEffect(pinTipChapter, coverSheetVisible, chapterRibbonReady, searchActive) {
        val chapter = pinTipChapter ?: return@LaunchedEffect
        if (pinTipRowVisible || !coverSheetVisible || !chapterRibbonReady || searchActive) return@LaunchedEffect
        if (uiState.pinned.isNotEmpty() || !viewModel.shouldShowPinTip()) return@LaunchedEffect
        val index = uiState.surahs.indexOfFirst { it.id == chapter }
        if (index < 0) return@LaunchedEffect
        delay(500)
        // The row's top lands about a quarter of the way down the list, in the
        // upper part of the screen, where the vellum and its copy have room.
        val inset = (listState.layoutInfo.viewportSize.height * 0.22f).toInt()
        listState.animateScrollToItem(index, scrollOffset = -inset)
    }
    // Developer-only: a qualified visit that the Chapters sheet then refuses to show.
    LaunchedEffect(pinTipChapter, pinTipEligible) {
        if (pinTipChapter == null || pinTipEligible || !viewModel.shouldShowPinTip()) return@LaunchedEffect
        delay(1500)
        android.widget.Toast.makeText(
            diagnosticContext,
            "Pin guide qualified but blocked: pinned=${uiState.pinned.size} rowVisible=$pinTipRowVisible " +
                "search=$searchActive transport=$transportOnScreen scrolling=$listScrolling",
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }
    LaunchedEffect(pinTipEligible) {
        if (!pinTipEligible) return@LaunchedEffect
        delay(600)
        if (viewModel.shouldShowPinTip()) pinTipOpen = true
    }
    // Ordinary page scrolling puts the lesson away, as in the reader.
    LaunchedEffect(pinTipOpen) {
        if (!pinTipOpen) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.first { it }
        closePinTip()
    }
    // Leaving Chapters by any route (a row, the rosette, the ribbon, a swipe)
    // puts the lesson away, so it never holds the stack or Back from behind
    // the reader.
    LaunchedEffect(coverSheetVisible, searchActive) {
        if (!coverSheetVisible && pinTipOpen) closePinTip()
    }
    LaunchedEffect(pinTipOpen, pinTipRendered) {
        onInkOverlayVisibilityChange(pinTipOpen || pinTipRendered)
    }
    DisposableEffect(Unit) { onDispose { onInkOverlayVisibilityChange(false) } }
    BackHandler(enabled = pinTipOpen) { closePinTip() }

    val layoutDirection = LocalLayoutDirection.current
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(
            Modifier
                // Bottom stays open so the playback bar can meet the screen edge.
                // The list pads itself for the bar, or for the gesture inset.
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                )
                .fillMaxSize()
                // Keyed on the two gates only. The bounds are read inside the
                // gesture, which always sees their latest value: as keys they
                // were read here in composition, and a page turn moves them on
                // every frame — Chapters and every visible row recomposed for
                // each frame of every turn.
                .pointerInput(searchFocused, searchPaneVisible) {
                    // Empty-query dials only: an outside tap dismisses without
                    // activating the list under the pane. Once a query is up,
                    // result rows must receive the gesture (they clear focus
                    // themselves on open). Scroll dismissal lives in the
                    // snapshotFlow watcher above, for both states.
                    if (!searchFocused || !searchPaneVisible) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                            ?: return@awaitEachGesture
                        val tappedSearch = searchBounds?.contains(up.position) == true
                        val tappedPane = searchPaneBounds?.contains(up.position) == true
                        if (!tappedSearch && !tappedPane) {
                            up.consume()
                            focusManager.clearFocus()
                        }
                    }
                }
                .onGloballyPositioned {
                    boxTop = it.boundsInWindow().top
                    boxLeft = it.boundsInWindow().left
                    boxHeight = it.size.height.toFloat()
                },
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
            ) {
                // Single fixed top bar: masthead + search + feather never
                // scroll, so the field can never be caught half-cut mid-list.
                // Focused search claims the top of the sheet: the masthead
                // recedes so the field sits higher above the keyboard.
                val paper = MaterialTheme.colorScheme.background
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(paper),
                ) {
                    AnimatedVisibility(
                        visible = !searchFocused,
                        enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
                    ) {
                        HomeHeader(
                            onOpenSettings = onOpenSettings,
                            onTitleClick = { titleScope.launch { listState.animateScrollToItem(0) } },
                        )
                    }
                    // The same breath stands in for the receded masthead so
                    // the bar keeps its spot over the list's first ink.
                    if (searchFocused) {
                        Spacer(Modifier.height(SearchBottomBreath))
                    }
                    PaperSearchField(
                        state = viewModel.queryField,
                        placeholder = "Concept, “exact phrase”, or 2:255",
                        contentDescription = "Search",
                        onFocusChanged = { focused ->
                            searchFocused = focused
                            if (focused) viewModel.onSearchFocused()
                        },
                        modifier = Modifier
                            .padding(start = HomeStartInset, end = HomeEndInset)
                            .fillMaxWidth()
                            .onGloballyPositioned {
                                searchBottom = it.boundsInWindow().bottom
                                searchBounds = it.boundsInRoot()
                            },
                    )
                    Spacer(Modifier.height(SearchBottomBreath))
                }
                // Every chapter row, in order or pinned atop the list, is the
                // same row; only the place ribbon follows [placeKey]. One set
                // decides both the band and the list below it, so neither can
                // keep a copy of the other's chapter.
                // The band is the head of the chapter list, not a second list;
                // see [chapterRows].
                val bandCount = if (showPinned) uiState.pinned.size else 0
                val sheetPaper = MaterialTheme.colorScheme.background
                // Holding a pinned row lifts it; carried, the band reorders
                // around it as a draft and the order is kept when it lets go.
                val pinReorder = remember { PinReorderState() }
                // The grips stick out of the band, so they stay put away
                // until the band's own reorder button asks for them; the check —
                // or a band too small to reorder — puts them away again.
                var reorderMode by remember { mutableStateOf(false) }
                LaunchedEffect(bandCount) {
                    if (bandCount < 2) reorderMode = false
                }
                val gripsShown = reorderMode && showReorderControl(bandCount)
                val carryView = LocalView.current
                val carryDensity = LocalDensity.current
                val bandSurahs = pinReorder.draft
                    ?.takeIf { it.toSet() == pinnedIds }
                    ?.mapNotNull { id -> uiState.pinned.firstOrNull { it.id == id } }
                    ?: uiState.pinned
                val itemOf = { id: Int ->
                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == chapterKey(id) }
                }
                fun liftChapter(id: Int) {
                    val info = itemOf(id)
                    if (info != null && pinReorder.liftedId == null) {
                        pinReorder.draft = uiState.pinned.map { it.id }
                        pinReorder.center = info.offset + info.size / 2f
                        pinReorder.liftedId = id
                    }
                }
                fun carryChapter(id: Int, dy: Float) {
                    val draft = pinReorder.draft
                    if (pinReorder.liftedId == id && draft != null) {
                        pinReorder.center += dy
                        // Seats come from the list as laid out, so the seat a
                        // finger reaches and the row it displaces always agree.
                        val seats = listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                            (info.index - BandFirstItem).takeIf { it in draft.indices }
                                ?.let { PinSeat(it, info.offset, info.size) }
                        }
                        val seat = seatAt(pinReorder.center, seats)
                        if (seat != null) {
                            val moved = movePinned(draft, id, seat)
                            if (moved != draft) {
                                pinReorder.draft = moved
                                carryView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                    }
                }
                fun dropChapter(id: Int) {
                    if (pinReorder.liftedId == id) {
                        val kept = pinReorder.draft
                        reflowScope.launch {
                            itemOf(id)?.let { info ->
                                animate(
                                    pinReorder.center,
                                    info.offset + info.size / 2f,
                                    animationSpec = tween(DropSettleMs, easing = FastOutSlowInEasing),
                                ) { v, _ -> pinReorder.center = v }
                            }
                            // Set down, the row dries off as a moved row does.
                            movedChapter = id
                            pinReorder.liftedId = null
                            if (kept != null) {
                                viewModel.setPinnedOrder(kept)
                                // Keep the carried order until the stored one has
                                // caught up, so the rows never flick back a frame.
                                withTimeoutOrNull(800) {
                                    snapshotFlow { uiState.pinned.map { it.id } }.first { it == kept }
                                }
                                pinReorder.draft = null
                            }
                            movedWet.snapTo(1f)
                            movedWet.animateTo(0f, tween(HoldDryMs, easing = LinearOutSlowInEasing))
                            if (movedChapter == id) movedChapter = null
                        }
                    }
                }
                // Carried to the top or foot of the list, the list scrolls on.
                LaunchedEffect(pinReorder.liftedId) {
                    val id = pinReorder.liftedId ?: return@LaunchedEffect
                    val zone = with(carryDensity) { LiftScrollZone.toPx() }
                    val topSpeed = with(carryDensity) { LiftScrollSpeed.toPx() }
                    while (pinReorder.liftedId == id) {
                        withFrameNanos { }
                        val info = listState.layoutInfo
                        val nearTop = pinReorder.center - info.viewportStartOffset
                        val nearFoot = info.viewportEndOffset - pinReorder.center
                        val push = when {
                            nearTop < zone -> -topSpeed * ((zone - nearTop) / zone).coerceIn(0f, 1f)
                            nearFoot < zone -> topSpeed * ((zone - nearFoot) / zone).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (push != 0f) {
                            listState.scrollBy(push)
                            carryChapter(id, 0f)
                        }
                    }
                }
                val chapterRow: @Composable (Surah, String, Modifier, Dp) -> Unit = { surah, key, modifier, vertical ->
                    val moving = surah.id == movedChapter
                    val inBand = showPinned && surah.id in pinnedIds
                    SurahRow(
                        vertical = vertical,
                        pinned = surah.id in pinnedIds,
                        holdable = !searching,
                        reorder = if (inBand && gripsShown) {
                            RowReorder(
                                lifted = pinReorder.liftedId == surah.id,
                                offset = {
                                    if (pinReorder.liftedId == surah.id) {
                                        itemOf(surah.id)?.let { pinReorder.center - (it.offset + it.size / 2f) } ?: 0f
                                    } else {
                                        0f
                                    }
                                },
                                onLift = { liftChapter(surah.id) },
                                onDrag = { carryChapter(surah.id, it) },
                                onDrop = { dropChapter(surah.id) },
                                onNudge = { by ->
                                    val order = uiState.pinned.map { it.id }
                                    viewModel.setPinnedOrder(movePinned(order, surah.id, order.indexOf(surah.id) + by))
                                },
                            )
                        } else {
                            null
                        },
                        surah = surah,
                        // One place marker: only the row owning the place
                        // carries the green cloth (the pinned copy, when pinned).
                        currentAyah = uiState.continueTarget?.ayah?.takeIf { key == placeKey },
                        onTogglePinned = { toggleChapterPinned(surah.id) },
                        placeUnfurlSignal = placeRibbonUnfurlEpoch,
                        onPlaceUnfurlConsumed = { consumed ->
                            placeRibbonUnfurlEpoch = remainingUnfurlSignal(
                                current = placeRibbonUnfurlEpoch,
                                consumed = consumed,
                            )
                        },
                        onClick = {
                            focusManager.clearFocus()
                            // Leaving for the reader puts the lesson away with it.
                            if (pinTipOpen) closePinTip()
                            // Without a typed verse the root opens the chapter
                            // where it was last left (ui/reader/ChapterPlace).
                            onOpenSurah(surah.id, uiState.ayahTarget, null, null)
                        },
                        modifier = (
                            if (!searching && key == placeKey) {
                                modifier.onGloballyPositioned {
                                    continueRowRect = it.boundsInWindow()
                                }
                            } else {
                                modifier
                            }
                            ).then(
                            if (moving) {
                                Modifier
                                    .zIndex(1f)
                                    // Over the band, under the type: as the hold drew it.
                                    // A row leaving the band has no band under it, so
                                    // it carries its own paper and never shows the
                                    // rows it passes through its type.
                                    .drawBehind {
                                        if (surah.id !in pinnedIds) drawRect(sheetPaper)
                                        drawRect(wetInk.copy(alpha = wetInk.alpha * movedWet.value))
                                    }
                            } else {
                                Modifier
                            },
                        ),
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { pinListBounds = it.boundsInWindow() }
                    .verticalFadingEdges(
                        color = MaterialTheme.colorScheme.background,
                        // The feather under the search field. It is the list's
                        // own top edge, not a strip above the list: a strip
                        // has nothing passing under it, so once the field
                        // left the list (#853) it faded paper into paper and
                        // the rows met the bar on a hard line.
                        top = SearchBottomFeather,
                        bottom = listFadeBottom,
                        // Opaque band over the float's footprint so the soft
                        // edge dissolves just above the player, not through it.
                        bottomInset = listBottomInset,
                    ),
                    contentPadding = PaddingValues(
                        // The feather's physics: first ink starts at rest
                        // exactly at the fade's end (full alpha), by giving
                        // the list exactly SearchBottomFeather of air above
                        // that ink. The ink rides the row's own band plus
                        // its line-box cap slack (~20 dp measured), so the
                        // list padding is the feather minus that.
                        top = SearchBottomFeather - ContinueRowVertical - HomeRowInkLeading,
                        bottom = listBottomPadding,
                    ),
                ) {
                    // The reading place no longer gets a persistent top band:
                    // its chapter row carries the place ribbon in situ, and
                    // the floating pill below stands in only while that row
                    // is scrolled out of view.
                    if (showSurahMatches) {
                        item(key = "surahs-label") {
                            SearchSectionLabel(text = "Surahs", topPadding = SearchFirstLabelTop)
                        }
                    }
                    if (showPinned) {
                        item(key = "pinned-air") {
                            Spacer(Modifier.height(PinnedBlockTop).animateItem())
                        }
                        // Over the band, on the paper: a small-caps flag on the
                        // names' rail, the Continue pill's CONTINUE flag in kind.
                        // At its right end, in line with the names below, the
                        // button that brings out the rows' grips — its check
                        // puts them away again.
                        item(key = "pinned-flag") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .padding(
                                        start = HomeStartInset + HomeNumberColumn + HomeColumnGap,
                                        end = HomeEndInset,
                                        bottom = PinnedFlagGap,
                                    ),
                            ) {
                                Text(
                                    text = "PINNED",
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = CAPS_TRACKING),
                                    fontSize = 10.sp,
                                    color = QuranTheme.accents.greenQuiet,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.weight(1f))
                                if (showReorderControl(bandCount)) {
                                    PinnedReorderControl(
                                        reordering = reorderMode,
                                        onToggle = { reorderMode = !reorderMode },
                                    )
                                }
                            }
                        }
                    }
                    // One key per chapter wherever it sits: the pinned head and
                    // the list are the same interval, so pinning moves the very
                    // row up into the band (and unpinning back down) and the
                    // rows around it close or open.
                    itemsIndexed(
                        chapterRows(bandSurahs, uiState.surahs, showPinned),
                        key = { _, surah -> chapterKey(surah.id) },
                    ) { index, surah ->
                        val pinned = index < bandCount
                        chapterRow(
                            surah,
                            chapterKey(surah.id),
                            Modifier
                                // The carried row follows the finger, not the list.
                                .then(
                                    if (pinReorder.liftedId == surah.id) {
                                        Modifier.zIndex(1f)
                                    } else {
                                        Modifier.animateItem(
                                            placementSpec = if (pinReorder.liftedId != null) {
                                                ChapterReorderSpec
                                            } else {
                                                ChapterReflowSpec
                                            },
                                        )
                                    },
                                )
                                .then(if (pinned) Modifier.pinnedBand(QuranTheme.accents.greenWash) else Modifier)
                                // The band closes with its own air before the
                                // full list resumes.
                                .then(
                                    if (bandCount > 0 && index == bandCount) {
                                        Modifier.padding(top = PinnedGroupGap)
                                    } else {
                                        Modifier
                                    },
                                ),
                            if (pinned) PinnedRowVertical else ContinueRowVertical,
                        )
                    }

                    if (showWordSections) {
                        // One lazy item per row, not one item holding them all:
                        // as a single Column, the first results composed and
                        // measured every hit of every section in one frame
                        // (~35–43 ms on the emulator), however few were on
                        // screen. The rows stack exactly as the Column did —
                        // the list has no item spacing of its own.
                        item(key = "word-results", contentType = "word-results-label") {
                            Column(Modifier.fillMaxWidth()) {
                                if (correctedQuery != null) {
                                    SearchCorrectionLabel(
                                        correctedQuery,
                                        // When no surah matches ride in front of
                                        // it, its ink opens the list and owns
                                        // the field's air.
                                        first = !showSurahMatches,
                                    )
                                }
                                SearchSectionLabel(
                                    text = if (uiState.wordSearchLoading && uiState.wordSections.isEmpty()) {
                                        "Searching ayahs…"
                                    } else {
                                        val count = uiState.wordSections.sumOf { it.totalCount }
                                        "In the Quran · $count relevant ${if (count == 1) "ayah" else "ayahs"}" +
                                            if (uiState.wordSearchLoading) " · refining…" else ""
                                    },
                                    // First ink when the surah section is
                                    // absent and no correction rides above.
                                    topPadding = if (!showSurahMatches && correctedQuery == null) {
                                        SearchFirstLabelTop
                                    } else {
                                        8.dp
                                    },
                                )
                            }
                        }
                        uiState.wordSections.forEachIndexed { sectionIndex, section ->
                            item(
                                key = wordSearchRowKey(WordSearchRow.Header, sectionIndex, section.surahId),
                                contentType = "word-search-header",
                            ) {
                                WordSearchSurahHeader(section = section)
                            }
                            itemsIndexed(
                                section.hits,
                                key = { hitIndex, _ ->
                                    wordSearchRowKey(WordSearchRow.Hit, sectionIndex, section.surahId, hitIndex)
                                },
                                contentType = { _, _ -> "word-search-hit" },
                            ) { _, hit ->
                                WordSearchHitRow(
                                    hit = hit,
                                    query = uiState.query,
                                    onClick = {
                                        focusManager.clearFocus()
                                        onOpenSearchHit(hit, uiState.query)
                                    },
                                )
                            }
                            if (section.hiddenCount > 0) {
                                item(
                                    key = wordSearchRowKey(WordSearchRow.Expand, sectionIndex, section.surahId),
                                    contentType = "word-search-toggle",
                                ) {
                                    WordSearchExpandRow(
                                        section = section,
                                        onClick = { viewModel.toggleWordSearchSection(section.surahId) },
                                    )
                                }
                            } else if (
                                section.expanded &&
                                section.totalCount > WORD_SEARCH_PREVIEW_LIMIT
                            ) {
                                item(
                                    key = wordSearchRowKey(WordSearchRow.Collapse, sectionIndex, section.surahId),
                                    contentType = "word-search-toggle",
                                ) {
                                    WordSearchCollapseRow(
                                        onClick = { viewModel.toggleWordSearchSection(section.surahId) },
                                    )
                                }
                            }
                        }
                    }

                    if (showEmpty) {
                        item(key = "empty") {
                        Text(
                            text = "No relevant ayahs found",
                            style = MaterialTheme.typography.bodyLarge,
                            color = QuranTheme.ink.quiet,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = HomeStartInset,
                                    end = HomeEndInset,
                                    top = 24.dp,
                                    bottom = 24.dp,
                                ),
                        )
                        }
                    }
                }
            }

            // The ribbon is the bookmarks entry; search owns the sheet while
            // active (dials or results), so it steps aside until the query
            // clears and focus leaves.
            if (!searchActive && bookmarkCount > 0) {
                HomeBookmarkOverlay(
                    height = TopBoundRibbonHeight + padding.calculateTopPadding(),
                    unfurlSignal = ribbonUnfurlEpoch,
                    onClick = onOpenBookmarks,
                    modifier = Modifier
                        .matchParentSize()
                        .offset(y = -padding.calculateTopPadding()),
                )
            }

            SearchDialsPane(
                surahs = uiState.allSurahs,
                visible = searchPaneVisible,
                onOpen = { surahId, ayah ->
                    focusManager.clearFocus()
                    onOpenSurah(surahId, ayah, null, null)
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .offset {
                        IntOffset(0, (searchBottom - boxTop + searchPaneTopGapPx).roundToInt())
                    }
                    .padding(start = HomeStartInset, end = HomeEndInset)
                    // As .height(searchPaneHeight) did, measured in layout.
                    .layout { measurable, constraints ->
                        val height = searchPaneHeight().roundToPx()
                            .coerceIn(constraints.minHeight, constraints.maxHeight)
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = height, maxHeight = height),
                        )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .onGloballyPositioned { searchPaneBounds = it.boundsInRoot() },
            )

            // Bottom stack: the pill stands down entirely while the
            // transport is up (no stacking). While the reader sheet is open
            // the chapter bar is pinned above the stack and carries the
            // transport itself; the continue pill is cover-gated, so it is
            // already gone there and needs no pinned copy.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
            ) {
                uiState.continueTarget?.let { target ->
                    FloatingPaperControl(
                        visible = (showContinuePill || dwellHolding) && !docking && !undocking,
                        enter = if (undockArrived) EnterTransition.None else FloatingPaperEnter,
                        // The dock ghost replaces the resting pill at its exact
                        // seat on the same frame docking starts; a retirement
                        // fade would read as a second animation under it.
                        exit = if (docking) ExitTransition.None else FloatingPaperExit,
                        modifier = Modifier
                            .fillMaxWidth()
                            // The pill only ever shows while the transport is
                            // off, so it always carries its own gesture pad.
                            .navigationBarsPadding()
                            .onGloballyPositioned { coords ->
                                continuePillHeight = with(density) {
                                    coords.size.height.toDp()
                                }
                            },
                    ) {
                        // Seat on the ink, not the host: the AnimatedVisibility
                        // wrapper carries the bottom clearance and nav pad,
                        // which would launch every flight tall and drift it.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    if (showContinuePill || dwellHolding) {
                                        pillSeatRect = coords.boundsInWindow()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            ContinuePill(
                                target = target,
                                onClick = {
                                    focusManager.clearFocus()
                                    onOpenListening(target.surah.id, target.ayah)
                                },
                                pinned = target.surah.id in pinnedIds,
                                // The pill is no row to carry the wet ink to a
                                // new seat, so it dries the ink itself.
                                wet = { if (movedChapter == target.surah.id) movedWet.value else 0f },
                                onHeld = { toggleChapterPinned(target.surah.id) },
                            )
                        }
                    }
                }
                if (!playbackPinned) FloatingPlaybackControl(
                    visible = showFloatingPlayback,
                    state = uiState.playerState,
                    chapterLabel = floatingPlayback?.surah?.nameTransliteration.orEmpty(),
                    ayahLabel = floatingPlayback?.let { "${it.surah.id}:${it.ayah}" }.orEmpty(),
                    reciterName = uiState.reciterName,
                    onOpenNowPlaying = {
                        val target = floatingPlayback ?: return@FloatingPlaybackControl
                        focusManager.clearFocus()
                        onOpenListening(target.surah.id, target.ayah)
                    },
                    onReciterClick = onOpenSettings,
                    onDismissError = viewModel::clearPlaybackError,
                    onPlayPause = viewModel::togglePlayPause,
                    onFastBackward = viewModel::fastBackward,
                    onFastForward = viewModel::fastForward,
                    onRepeatClick = viewModel::cycleRepeatMode,
                    onSpeed = viewModel::cycleSpeed,
                    onClose = viewModel::dismissFloatingPlayback,
                    inkLabAvailable = host?.inkLabAvailable == true,
                    inkLabOpen = host?.inkLabOpen == true,
                    onInkLabClick = { host?.let { it.inkLabOpen = !it.inkLabOpen } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            floatingPlaybackHeight = with(density) {
                                coords.size.height.toDp()
                            }
                        },
                )
            }
            // Dock flights: a live copy of the pill travels between its
            // resting seat and the chapter row — resizing, squaring its
            // corners, settling every inset onto the row, then fading to
            // reveal it (or landing back on its seat, seamless, on the way
            // out). Sizing runs on layout because only a full morph lands
            // exactly; the tree is tiny and the flight is half a second.
            // The landing end tracks live bounds so flights still connect
            // while the list moves. Undock reverses the morph instead of
            // fading.
            if (docking || undocking) {
                val start = if (docking) dockStart else undockStart
                val end = if (docking) continueRowRect else pillSeatRect
                val target = uiState.continueTarget
                val raw = if (docking) dockProgress else undockProgress
                if (start != null && end != null && target != null &&
                    start.width > 0f && start.height > 0f
                ) {
                    val flight = ContinueFlightEase.transform(raw.coerceIn(0f, 1f))
                    val settled = if (docking) flight else 1f - flight
                    // The Box origin is already the content origin: the
                    // onGloballyPositioned feeding boxLeft/boxTop sits after
                    // the Scaffold padding in the chain, so no padding math
                    // belongs here (subtracting it lands every flight high).
                    val left = lerp(start.left, end.left, flight) - boxLeft
                    val top = lerp(start.top, end.top, flight) - boxTop
                    val width = with(density) { lerp(start.width, end.width, flight).toDp() }
                    val height = with(density) { lerp(start.height, end.height, flight).toDp() }
                    Box(
                        modifier = Modifier
                            .absoluteOffset { IntOffset(left.roundToInt(), top.roundToInt()) }
                            .width(width)
                            .height(height)
                            .graphicsLayer {
                                shape = RoundedCornerShape(continueDockRadius(settled))
                                clip = true
                                alpha = if (docking) continueDockAlpha(raw) else 1f
                            }
                            .clearAndSetSemantics {},
                    ) {
                        ContinuePill(
                            target = target,
                            onClick = {
                                focusManager.clearFocus()
                                onOpenListening(target.surah.id, target.ayah)
                            },
                            docked = settled,
                        )
                    }
                }
            }
            // The pinning lesson is the sheet's topmost layer: composed
            // last, above the dock flight, the bottom stack, the search
            // pane and the bookmarks ribbon, so nothing on the sheet can
            // draw over its vellum, copy or Got it pill. Composed only
            // while it shows: the place row's bounds change every scroll
            // frame and are read here only then.
            if (pinTipOpen || pinTipRendered) pinTipRowRectNow()?.let { row ->
                PinChapterTip(
                    visible = pinTipOpen,
                    target = with(density) {
                        DpOffset(
                            (row.left - boxLeft).toDp() + HomeRibbonLane + HomeNumberColumn / 2,
                            (row.center.y - boxTop).toDp() + padding.calculateTopPadding(),
                        )
                    },
                    onDismiss = ::closePinTip,
                    onRenderedChange = { pinTipRendered = it },
                    modifier = Modifier
                        .zIndex(10f)
                        .reachUpThroughTopInset(padding.calculateTopPadding()),
                )
            }
        }
    }
}

@Composable
private fun HomeHeader(
    onOpenSettings: () -> Unit,
    onTitleClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HomeStartInset, end = HomeEndInset),
    ) {
        Column(Modifier.weight(1f)) {
            Spacer(Modifier.height(38.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Beautiful Quran",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = typeScale(34.sp),
                        lineHeight = 40.sp,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    // The masthead is the way back to the top of the list.
                    modifier = Modifier.quietClickable(role = Role.Button, onClick = onTitleClick),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                // The title sits 7 dp below the masthead's overall center.
                .offset(y = 7.dp)
                .quietClickable(role = Role.Button, onClick = onOpenSettings)
                .semantics { contentDescription = "Open settings" },
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = QuranTheme.ink.quiet,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/** The top-bound cloth and navigation remain separate so opening Bookmarks
 * never borrows the ribbon's retract interaction. */
@Composable
private fun HomeBookmarkOverlay(
    height: Dp,
    unfurlSignal: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        val placement = Modifier
            .align(Alignment.TopStart)
            .width(HomeRibbonLane)
            .height(height)

        VerseBookmarkRibbon(
            bookmarked = true,
            placeMarked = false,
            side = AyahSelectorSide.LEFT,
            chromeAlpha = { 1f },
            interactive = false,
            onToggle = { true },
            animateOnTap = false,
            unfurlSignal = unfurlSignal,
            edgeInset = HomeRibbonGutter,
            ribbonWidth = HomeRibbonWidth,
            topInset = 0.dp,
            bottomGap = 0.dp,
            modifier = placement,
        )
        Box(
            modifier = placement
                .quietClickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "Open bookmarks" },
        )
    }
}

/** The pill's wash: a calm fixed radius the ribbon's straight-cut ends sit inside. */
internal val ContinuePillRadius: Dp = 28.dp
internal val ContinuePillShape = RoundedCornerShape(ContinuePillRadius)

/** Resting pill geometry. */
internal val ContinuePillMargin: Dp = 16.dp
internal val ContinuePillStartInset: Dp = 8.dp
internal val ContinuePillEndInset: Dp = 16.dp
internal val ContinuePillVertical: Dp = 12.dp
internal val ContinuePillRibbonHeight: Dp = 40.dp
internal val ContinuePillArabicSize: TextUnit = 20.sp

/** The chapter row geometry the flight lands on. */
internal val ContinueRowVertical: Dp = 15.dp
internal val ContinueRowRibbonHeight: Dp = 44.dp
internal val ContinueRowEndInset: Dp = HomeEndInset + HomeArabicOpticalInset

/** Wash-to-row corner collapse over the dock flight (pill radius → rectangle). */
internal fun continueDockRadius(flight: Float): Dp =
    ContinuePillRadius * (1f - flight.coerceIn(0f, 1f))

/** The docked pill holds opaque through the flight, then fades into its row. */
internal fun continueDockAlpha(progress: Float): Float =
    1f - ((progress - ContinueDockFadeFrom) / (1f - ContinueDockFadeFrom)).coerceIn(0f, 1f)

/** Outer margin melts so the wash lands full-bleed on the row's width. */
internal fun continueDockMargin(docked: Float): Dp =
    ContinuePillMargin * (1f - docked.coerceIn(0f, 1f))

/** Ribbon lane slides to the row's lane so the cloths coincide on landing. */
internal fun continueDockStartInset(docked: Float): Dp =
    ContinuePillStartInset * (1f - docked.coerceIn(0f, 1f))

/** Trailing inset glides out so the Arabic lands on the row's Arabic rail. */
internal fun continueDockEndInset(docked: Float): Dp =
    ContinuePillEndInset + (ContinueRowEndInset - ContinuePillEndInset) * docked.coerceIn(0f, 1f)

/** The CONTINUE flag dissolves across the flight; the row has none. */
internal fun continueDockCapsAlpha(docked: Float): Float = 1f - docked.coerceIn(0f, 1f)

/**
 * Lazy-column index of the reading-place row: the surahs lead the list in
 * order (no section label outside search, no spacer above them). Negative when the row
 * is not on the sheet — searching, or no reading place at all.
 */
internal fun continueLazyIndex(
    surahIds: List<Int>,
    continueId: Int?,
    searching: Boolean,
    /** The pinned block leads the list: air, then its flag, then its rows. */
    pinnedOrder: List<Int> = emptyList(),
): Int {
    if (searching || continueId == null) return -1
    val pinned = pinnedOrder.indexOf(continueId)
    if (pinned >= 0) return 2 + pinned
    val position = surahIds.indexOf(continueId)
    val lead = if (pinnedOrder.isEmpty()) 0 else pinnedOrder.size + 2
    return if (position < 0) -1 else lead + position
}

/**
 * The pinned band: the Continue pill's green wash laid edge to edge across
 * the sheet behind every pinned row (the flag stands on the paper above),
 * square-cut like a strip of
 * tinted paper. Adjacent rows' washes meet, so the stack reads as one band
 * however many chapters are pinned. The place ribbon hangs in the sheet-edge
 * lane on top of it.
 */
private fun Modifier.pinnedBand(greenWash: Color): Modifier = background(greenWash)

/** A chapter row's one key, on the band or in the list: a pinned chapter
 * moves rather than showing twice, so the row itself can travel. */
internal fun chapterKey(surahId: Int): String = "chapter-$surahId"

/**
 * The sheet's chapter rows: the pinned band leads, then every other chapter
 * in order. One row per chapter, always.
 *
 * The band is the head of the list, not a list of its own. Pinning therefore
 * *reorders* a chapter to the top instead of handing its key from one lazy
 * interval to another — a hand-over that could emit the same key twice in a
 * frame and crash the list as the filled row moved.
 */
internal fun chapterRows(
    pinned: List<Surah>,
    surahs: List<Surah>,
    showPinned: Boolean,
): List<Surah> {
    if (!showPinned) return surahs
    val pinnedIds = pinned.mapTo(HashSet()) { it.id }
    return pinned + surahs.filterNot { it.id in pinnedIds }
}

/** Key of the chapter row that owns the reading place. */
internal fun placeRowKey(continueId: Int?): String? = continueId?.let(::chapterKey)

/** The kinds of row a word-search section lays out, each its own lazy item. */
internal enum class WordSearchRow { Header, Hit, Expand, Collapse }

/**
 * A word-search row's lazy key. Positional within the results (section, then
 * hit) so two hits on one verse can never collide, and prefixed so no result
 * row can share a key with a chapter row or a label.
 */
internal fun wordSearchRowKey(
    row: WordSearchRow,
    sectionIndex: Int,
    surahId: Int,
    hitIndex: Int = 0,
): String = when (row) {
    WordSearchRow.Hit -> "word-hit-$sectionIndex-$surahId-$hitIndex"
    else -> "word-${row.name.lowercase()}-$sectionIndex-$surahId"
}

/** The reflow when a chapter is pinned or unpinned: the row glides to its
 * new seat and the list closes or opens around it. */
private val ChapterReflowSpec = tween<IntOffset>(420, easing = FastOutSlowInEasing)

/** The rows making room for a carried one: quicker, so they keep up with the hand. */
private val ChapterReorderSpec = tween<IntOffset>(200, easing = FastOutSlowInEasing)

/** Items ahead of the first chapter row once the band is up: its air and its flag. */
private const val BandFirstItem = 2

/** A carried row settles into its seat over this on letting go. */
private const val DropSettleMs = 140

/** How near the list's top or foot a carried row must be to scroll it on. */
private val LiftScrollZone = 72.dp

/** The list's fastest scroll under a carried row, per frame. */
private val LiftScrollSpeed = 14.dp

/**
 * The reading place floats only while its chapter row is scrolled out of
 * view. Search owns the sheet while active, and the pill is cover-gated
 * like the transport, so it never stacks on the pinned chapter session.
 * [listLaidOut] holds the pill back until the chapter list has measured:
 * on the first composition the row-visibility rule sees no rows, and a
 * pill that showed would dwell and fly to a row that was already in view.
 */
internal fun shouldShowContinuePill(
    continuePresent: Boolean,
    searchActive: Boolean = false,
    coverVisible: Boolean = true,
    continueRowVisible: Boolean = false,
    /** The transport owns the bottom paper while it is up: no stacking. */
    transportVisible: Boolean = false,
    listLaidOut: Boolean = true,
): Boolean = listLaidOut &&
    continuePresent &&
    !searchActive &&
    coverVisible &&
    !continueRowVisible &&
    !transportVisible

/**
 * Pill-shaped stand-in for the chapter row: the green place ribbon and a
 * small-caps CONTINUE flag over the same bilingual identity
 * (transliterated name, ayah place, Arabic name) on the same quiet green wash
 * as [ReturnToAyahPill], floating over the paper until its row scrolls into
 * view and the pill docks away. No card, elevation, or border — the wash
 * is the container. The ribbon is the shared
 * [VerseBookmarkRibbon] place cloth, not a bespoke mark. Ribbon, gold
 * number, and bilingual name keep the chapter row's order; Arabic ends
 * where chapter Arabic ends.
 */
@Composable
private fun ContinuePill(
    target: ContinueTarget,
    onClick: () -> Unit,
    /** Dock flight progress: 0 resting, 1 settled exactly onto the chapter row. */
    docked: Float = 0f,
    pinned: Boolean = false,
    /** Holding the pill pins its chapter, or unpins it; null leaves it a tap (the dock ghost). */
    onHeld: (() -> Unit)? = null,
    /** Wet ink left on the pill after a hold, 1 → 0 as it dries; read at draw time. */
    wet: () -> Float = { 0f },
) {
    val colors = MaterialTheme.colorScheme
    val settled = docked.coerceIn(0f, 1f)
    val wetInkColor = colors.primary.copy(alpha = WetInkAlpha)
    val vertical = ContinuePillVertical + (ContinueRowVertical - ContinuePillVertical) * settled
    val shape = RoundedCornerShape(continueDockRadius(settled))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = continueDockMargin(settled))
            .background(QuranTheme.accents.greenWash, shape)
            // Clip the cloth to the wash so the ribbon's straight-cut ends
            // can never poke past the curve.
            .clip(shape)
            .holdToPin(
                pinned = pinned,
                holdable = onHeld != null,
                label = target.surah.nameTransliteration,
                wetInk = wetInkColor,
                onTap = onClick,
                onHeld = { onHeld?.invoke() },
            )
            .drawBehind {
                val ink = wet()
                if (ink > 0f) drawRect(wetInkColor.copy(alpha = wetInkColor.alpha * ink))
            }
            .padding(
                start = continueDockStartInset(settled),
                end = continueDockEndInset(settled),
                top = vertical,
                bottom = vertical,
            )
            .semantics {
                contentDescription =
                    "Continue listening: ${target.surah.nameTransliteration}, ayah ${target.ayah}"
                role = Role.Button
            },
    ) {
        VerseBookmarkRibbon(
            bookmarked = false,
            placeMarked = true,
            side = AyahSelectorSide.LEFT,
            chromeAlpha = { 1f },
            interactive = false,
            onToggle = { false },
            bookmarkTipVisible = false,
            edgeInset = HomeRibbonGutter,
            ribbonWidth = HomeRibbonWidth,
            topInset = 0.dp,
            bottomGap = 0.dp,
            modifier = Modifier
                .width(HomeRibbonLane)
                .height(
                    ContinuePillRibbonHeight +
                        (ContinueRowRibbonHeight - ContinuePillRibbonHeight) * settled,
                ),
        )
        // Row order, compacted: ribbon, gold number, then the name —
        // the pill keeps the chapter row's structure, not its rails.
        Box(Modifier.width(HomeNumberColumn)) {
            Text(
                text = target.surah.id.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = LocalQuranAccents.current.goldInk,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(HomeColumnGap))
        Column(Modifier.weight(1f)) {
            Text(
                text = "CONTINUE",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = CAPS_TRACKING),
                fontSize = 10.sp,
                color = QuranTheme.accents.greenQuiet.copy(alpha = continueDockCapsAlpha(settled)),
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = target.surah.nameTransliteration,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primary,
                    maxLines = 1,
                    autoSize = fitOneLine(MaterialTheme.typography.titleMedium.fontSize),
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = " · Ayah ${target.ayah}",
                    style = MaterialTheme.typography.titleMedium,
                    color = QuranTheme.accents.greenInk,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        // At rest 16 margin + 16 inset = 32, the rows' Arabic rail (28 + 4
        // optical); docked the wash is full-bleed with the rail's own 32.
        Text(
            text = target.surah.nameArabic,
            style = ArabicTitleStyle,
            fontSize = (
                ContinuePillArabicSize.value +
                    (ArabicTitleStyle.fontSize.value - ContinuePillArabicSize.value) * settled
                ).sp,
            color = QuranTheme.accents.greenInk,
            maxLines = 1,
        )
    }
}

@Composable
private fun SurahRow(
    surah: Surah,
    currentAyah: Int?,
    placeUnfurlSignal: Int,
    onPlaceUnfurlConsumed: (Int) -> Unit,
    pinned: Boolean,
    /** Off while searching; see [holdToPin]. */
    holdable: Boolean,
    /** Set on a pinned row of the band: its grip carries it to another seat. */
    reorder: RowReorder? = null,
    onTogglePinned: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    vertical: Dp = ContinueRowVertical,
) {
    val accents = LocalQuranAccents.current
    val wetInk = MaterialTheme.colorScheme.primary.copy(alpha = WetInkAlpha)
    val paper = MaterialTheme.colorScheme.background
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            // A tap opens the chapter; holding fills the row with its
            // answer — the band's green to pin, paper over the band to unpin —
            // and holding it full is the confirmation.
            .holdToPin(
                pinned = pinned,
                holdable = holdable,
                label = surah.nameTransliteration,
                wetInk = wetInk,
                onTap = onClick,
                onHeld = onTogglePinned,
                moreActions = if (reorder != null) {
                    listOf(
                        CustomAccessibilityAction("Move ${surah.nameTransliteration} up") { reorder.onNudge(-1); true },
                        CustomAccessibilityAction("Move ${surah.nameTransliteration} down") { reorder.onNudge(1); true },
                    )
                } else {
                    emptyList()
                },
            )
            // Carried by its grip, the row follows the finger over the band,
            // a sheet of its own: paper under it so the rows it passes stay
            // hidden, soaked with the wet ink.
            .offset { IntOffset(0, reorder?.offset?.invoke()?.roundToInt() ?: 0) }
            .drawBehind {
                if (reorder?.lifted == true) {
                    drawRect(paper)
                    drawRect(wetInk)
                }
            }
            .padding(
                end = HomeEndInset,
                // The grip is a full touch target tall; the padding gives back
                // what it adds so a pinned row stands as tall as any other.
                top = if (reorder != null) (vertical - GripOverhang).coerceAtLeast(0.dp) else vertical,
                bottom = if (reorder != null) (vertical - GripOverhang).coerceAtLeast(0.dp) else vertical,
            ),
    ) {
        if (currentAyah != null) {
            VerseBookmarkRibbon(
                bookmarked = false,
                placeMarked = true,
                side = AyahSelectorSide.LEFT,
                chromeAlpha = { 1f },
                interactive = false,
                onToggle = { false },
                bookmarkTipVisible = false,
                placeUnfurlSignal = placeUnfurlSignal,
                onPlaceUnfurlConsumed = onPlaceUnfurlConsumed,
                edgeInset = HomeRibbonGutter,
                ribbonWidth = HomeRibbonWidth,
                topInset = 0.dp,
                bottomGap = 0.dp,
                modifier = Modifier
                    .width(HomeRibbonLane)
                    .height(ContinueRowRibbonHeight)
                    .semantics {
                        contentDescription = "Current place, ayah $currentAyah"
                    },
            )
        } else {
            Spacer(Modifier.width(HomeRibbonLane))
        }
        Box(Modifier.width(HomeNumberColumn)) {
            Text(
                text = surah.id.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = accents.goldInk,
            )
        }
        Spacer(Modifier.width(HomeColumnGap))
        Column(Modifier.weight(1f)) {
            Text(
                text = surah.nameTransliteration,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = typeScale(17.sp),
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                autoSize = fitOneLine(typeScale(17.sp)),
                overflow = TextOverflow.Ellipsis,
            )
            // The ayah count is the end of this line, so a narrow phone at a
            // large text size sets it down rather than cutting it to "7 a…".
            Text(
                text = "${surah.nameTranslation} · ${surah.ayahCount} ayahs",
                style = MaterialTheme.typography.labelMedium,
                color = QuranTheme.ink.quiet,
                maxLines = 1,
                autoSize = fitOneLine(MaterialTheme.typography.labelMedium.fontSize),
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = surah.nameArabic,
            style = ArabicTitleStyle,
            color = QuranTheme.accents.greenInk,
            modifier = Modifier.padding(end = HomeArabicOpticalInset),
        )
        if (reorder != null) {
            // The grip ends where the names do; a pinned row's name stands that much in.
            ReorderHandle(reorder, surah.nameTransliteration)
        }
    }
}

/**
 * What a pinned row of the band hands the list: [lifted] says this row is the
 * one in the hand, [offset] is how far (px) the hand has carried it from its
 * seat, and the rest report the carrying. [onNudge] is the same move for a
 * screen reader, one seat at a time.
 */
internal class RowReorder(
    val lifted: Boolean,
    val offset: () -> Float,
    val onLift: () -> Unit,
    val onDrag: (Float) -> Unit,
    val onDrop: () -> Unit,
    val onNudge: (Int) -> Unit,
)

/**
 * The button at the right of the PINNED flag, icon alone: up and down
 * arrows, so it reads as reordering without a word. Tapping it brings
 * every pinned row's grip out; the button then shows a check, and tapping
 * it puts the grips away. At rest the band is plain paper — nothing
 * sticks out of the rows. Its ink is [QuranTheme.ink.quiet], the rung
 * secondary buttons on this sheet carry (the settings gear is the other).
 */
@Composable
private fun PinnedReorderControl(reordering: Boolean, onToggle: () -> Unit) {
    Box(
        // The arrows end on the content edge, over the grips they bring out.
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier
            // A full touch target that takes no height from the flag's line:
            // the band must not drop when a second chapter is pinned.
            .layout { measurable, constraints ->
                val box = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                layout(box.width, 0) { box.place(0, -box.height / 2) }
            }
            .size(40.dp)
            .quietClickable(role = Role.Button, onClick = onToggle)
            .semantics {
                contentDescription = if (reordering) {
                    "Done reordering pinned chapters"
                } else {
                    "Reorder pinned chapters"
                }
            },
    ) {
        Icon(
            imageVector = if (reordering) Icons.Rounded.Check else Icons.Rounded.SwapVert,
            contentDescription = null,
            tint = QuranTheme.ink.quiet,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * The grip at the end of a pinned row: three rules ending on the content edge, shown only while the band is reordering. Touching it lifts the row at once, in wet ink, and the finger
 * carries it up or down the band; the others make room and the order is kept
 * when it is set down. Everything else about the row, holding included, keeps
 * its meaning, so the grip is the only place a row is moved.
 */
@Composable
private fun ReorderHandle(reorder: RowReorder, label: String, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val hands by rememberUpdatedState(reorder)
    val ink = QuranTheme.ink.quiet
    Box(
        modifier = modifier
            .width(ReorderGripWidth)
            .height(48.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // The grip owns this touch: not a tap on the row, not the list's scroll.
                    down.consume()
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    hands.onLift()
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            // Read the move before consuming: a consumed change reports none.
                            val dy = change.positionChange().y
                            change.consume()
                            if (!change.pressed) break
                            hands.onDrag(dy)
                        }
                    } finally {
                        hands.onDrop()
                    }
                }
            }
            .drawBehind {
                val width = 14.dp.toPx()
                val gap = 4.dp.toPx()
                val stroke = 1.dp.toPx()
                // The rules end on the content edge, where the names and the
                // search field end; the rest of the box is touch room.
                for (i in -1..1) {
                    val y = size.height / 2f + i * gap
                    drawLine(
                        color = ink.copy(alpha = 0.7f),
                        start = Offset(size.width - width, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                    )
                }
            }
            .semantics { contentDescription = "Reorder $label" },
    ) {}
}

/**
 * Hold-to-pin: the hold is the confirmation. A quick tap opens the chapter.
 * Held, the row soaks evenly with [wetInk] — no shape spreading across a
 * strip this thin — a soft tick as the hold takes, deepening in step with
 * the finger; at full a firm tick and [onHeld]. The row then travels to its
 * new seat (see ChapterReflowSpec) and the wet ink dries off it, down to the
 * band's pale wash when pinned or to bare paper when unpinned. Lifting early,
 * or the list taking the drag, drains it and changes nothing.
 *
 * The hold is timed on the frame clock, not by an animation: the system's
 * animator scale must neither make every tap a pin (animations off) nor
 * stretch a hold to seconds. Keyboards and D-pads open with Enter and pin
 * with Shift+Enter; TalkBack gets Pin / Unpin as an action. With [holdable]
 * off (search lists pinned chapters in place, off the band, where a hold
 * could show nothing of what it would do) the row is only a tap.
 */
@Composable
private fun Modifier.holdToPin(
    pinned: Boolean,
    holdable: Boolean,
    label: String,
    wetInk: androidx.compose.ui.graphics.Color,
    onTap: () -> Unit,
    onHeld: () -> Unit,
    moreActions: List<CustomAccessibilityAction> = emptyList(),
): Modifier {
    val fill = remember { Animatable(0f) }
    val view = LocalView.current
    val tap by rememberUpdatedState(onTap)
    val held by rememberUpdatedState(onHeld)
    val canHold by rememberUpdatedState(holdable)
    return pointerInput(Unit) {
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown()
                // Readers who set a longer system touch & hold delay get a
                // proportionally slower hold, and a longer tap.
                val pace = holdPace(viewConfiguration.longPressTimeoutMillis)
                var full = false
                val filling = if (!canHold) null else launch {
                    val start = withFrameMillis { it }
                    var engaged = false
                    while (!full) {
                        val elapsed = withFrameMillis { it } - start
                        val progress = holdFillProgress(elapsed, pace)
                        fill.snapTo(progress)
                        // The hold has taken: a soft tick, so the finger knows
                        // to stay before any ink is easy to see under it.
                        if (!engaged && progress > 0f) {
                            engaged = true
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        full = elapsed >= (HoldStartMs + HoldFillMs) * pace
                    }
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    held()
                }
                var up: PointerInputChange? = null
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (full) {
                        // Pinned: the rest of the gesture is spent, not a tap.
                        change.consume()
                        if (!change.pressed) break else continue
                    }
                    if (!change.pressed) {
                        // A cancelled or consumed release (a system back swipe, the
                        // search dials' dismissing tap) is not a tap.
                        if (!change.isConsumed) up = change
                        break
                    }
                    // A drag belongs to the list: let it scroll, drain the fill.
                    if (change.isConsumed ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    ) {
                        break
                    }
                }
                if (!full) {
                    filling?.cancel()
                    val opens = up != null &&
                        (!canHold || holdOutcome(up.uptimeMillis - down.uptimeMillis, pace) == HoldOutcome.Tap)
                    if (opens) {
                        up.consume()
                        tap()
                    }
                }
                // Done, the sheet carries the wet ink with the moving row and
                // dries it there; let go early, it drains back quickly.
                launch { fill.animateTo(0f, tween(if (full) 0 else HoldDrainMs)) }
            }
        }
    }.onKeyEvent { event ->
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.DirectionCenter
        if (!enter || event.type != KeyEventType.KeyUp) return@onKeyEvent enter
        if (event.isShiftPressed) { if (canHold) held() } else tap()
        true
    }.focusable().semantics(mergeDescendants = true) {
        role = Role.Button
        if (pinned) stateDescription = "Pinned"
        onClick(label = "Open $label") { tap(); true }
        if (holdable) {
            customActions = listOf(
                CustomAccessibilityAction(if (pinned) "Unpin $label" else "Pin $label") { held(); true },
            ) + moreActions
        }
    }.drawBehind {
        val alpha = fill.value
        if (alpha > 0f) drawRect(wetInk.copy(alpha = wetInk.alpha * alpha))
    }
}

/** How full the row is [elapsedMs] into a hold: nothing for an ordinary
 * tap's worth, then deepening evenly to full. [pace] stretches it. */
internal fun holdFillProgress(elapsedMs: Long, pace: Float = 1f): Float =
    ((elapsedMs - HoldStartMs * pace) / (HoldFillMs * pace)).coerceIn(0f, 1f)

/** The hold's timings stretched to the system touch & hold delay; the
 * default (400 ms) and anything quicker keep them as designed. */
internal fun holdPace(longPressTimeoutMs: Long): Float =
    (longPressTimeoutMs / DefaultLongPressMs.toFloat()).coerceAtLeast(1f)

private const val DefaultLongPressMs = 400L

internal enum class HoldOutcome { Tap, Cancel }

/** What lifting the finger [heldMs] into a hold means, before the fill is
 * full: a quick release is the ordinary tap that opens the chapter; a
 * longer one was a hold let go early, and changes nothing. */
internal fun holdOutcome(heldMs: Long, pace: Float = 1f): HoldOutcome =
    if (heldMs < HoldTapMaxMs * pace) HoldOutcome.Tap else HoldOutcome.Cancel

/** The grip's box: its rules and the touch room to their left. */
private val ReorderGripWidth = 32.dp
/** How much taller a 48 dp grip stands than the two-line row it sits in, per side. */
private val GripOverhang = 3.dp
/** No tint for an ordinary tap: the fill waits this long to begin. */
private const val HoldStartMs = 150
/** Then deepens to the full band slice over this, in step with the finger. */
private const val HoldFillMs = 550
private const val HoldDrainMs = 180
/** The wet ink drying off a row that has moved, over its glide and past it. */
private const val HoldDryMs = 650
/** How dark the ink is at full: plainly wetter than the band's pale wash it
 * dries down to, so the hold reads under a finger from its first frames. */
private const val WetInkAlpha = 0.30f
internal const val HoldTapMaxMs = 300L

internal fun shouldUnfurlReadingPlaceRibbon(
    pendingReturn: Boolean,
    chapterRibbonReady: Boolean,
    currentPlacePresent: Boolean,
): Boolean = pendingReturn && chapterRibbonReady && currentPlacePresent

/** A deliberate list scroll under the fixed search dismisses the keyboard. */
internal fun shouldDismissSearchOnScroll(
    isScrolling: Boolean,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): Boolean = isScrolling &&
    (
        firstVisibleItemIndex != SEARCH_ITEM_INDEX ||
            firstVisibleItemScrollOffset > DISMISS_SCROLL_THRESHOLD_PX
        )

@Composable
private fun SearchSectionLabel(text: String, topPadding: Dp = 8.dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = QuranTheme.ink.quiet,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = HomeStartInset,
                end = HomeEndInset,
                top = topPadding,
                bottom = 4.dp,
            ),
    )
}

/** The correction line; when it opens the search list it owns the same air. */
@Composable
private fun SearchCorrectionLabel(correctedQuery: String, first: Boolean = false) {
    val accents = LocalQuranAccents.current
    Text(
        text = buildAnnotatedString {
            append("Searching instead for ")
            withStyle(SpanStyle(color = accents.goldInk)) {
                append(correctedQuery)
            }
        },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Normal,
        color = QuranTheme.ink.quiet,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = HomeStartInset,
                end = HomeEndInset,
                top = if (first) SearchFirstLabelTop else 8.dp,
            ),
    )
}

@Composable
private fun WordSearchSurahHeader(section: SurahWordSearchSection) {
    val accents = LocalQuranAccents.current
    val rule = QuranTheme.ink.wash
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = HomeStartInset,
                end = HomeEndInset,
                top = 18.dp,
                bottom = 8.dp,
            )
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(
                    color = rule,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(bottom = 10.dp),
    ) {
        Text(
            text = section.surahNameTransliteration,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = typeScale(16.sp),
            ),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${section.totalCount}",
            style = MaterialTheme.typography.labelMedium,
            color = accents.goldInk,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = section.surahNameArabic,
            style = ArabicTitleStyle,
            fontSize = 20.sp,
            color = QuranTheme.accents.greenInk,
        )
    }
}

@Composable
private fun WordSearchHitRow(
    hit: WordSearchHit,
    query: String,
    onClick: () -> Unit,
) {
    val accents = LocalQuranAccents.current
    val highlightColor = accents.gold
    val translationInk = QuranTheme.ink.strong
    val translation = remember(
        hit.displayText,
        hit.translation,
        hit.matchTerms,
        hit.matchLabel,
        hit.matchReason,
        query,
        highlightColor,
        translationInk,
    ) {
        buildAnnotatedString {
            for (span in searchHitHighlightSpans(hit, query)) {
                if (span.highlighted) {
                    withStyle(
                        SpanStyle(
                            color = highlightColor,
                            fontWeight = FontWeight.Medium,
                        ),
                    ) {
                        append(span.text)
                    }
                } else {
                    append(span.text)
                }
            }
            quietSuppliedBrackets(toAnnotatedString().text, 0, translationInk)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onClick)
            .padding(
                start = HomeStartInset,
                end = HomeEndInset,
                top = 10.dp,
                bottom = 10.dp,
            ),
    ) {
        Text(
            text = buildString {
                append("${hit.surahId}:${hit.ayahNumber}")
                append(" · ${hit.matchReason}")
            },
            style = MaterialTheme.typography.labelMedium,
            color = QuranTheme.ink.quiet,
        )
        if (translation.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = translation,
                style = MaterialTheme.typography.bodyLarge,
                color = QuranTheme.ink.strong,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WordSearchExpandRow(
    section: SurahWordSearchSection,
    onClick: () -> Unit,
) {
    Text(
        text = "Show ${section.hiddenCount} more in ${section.surahNameTransliteration}",
        style = MaterialTheme.typography.labelLarge,
        color = QuranTheme.accents.greenInk,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(
                start = HomeStartInset,
                end = HomeEndInset,
                top = 12.dp,
                bottom = 12.dp,
            ),
    )
}

@Composable
private fun WordSearchCollapseRow(onClick: () -> Unit) {
    Text(
        text = "Show less",
        style = MaterialTheme.typography.labelLarge,
        color = QuranTheme.ink.quiet,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(
                start = HomeStartInset,
                end = HomeEndInset,
                top = 12.dp,
                bottom = 12.dp,
            ),
    )
}

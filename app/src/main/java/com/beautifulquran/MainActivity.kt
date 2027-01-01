package com.beautifulquran

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.beautifulquran.assistant.AssistantAction
import com.beautifulquran.assistant.AssistantIntents
import com.beautifulquran.assistant.ForegroundAppFunctions
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.RuntimeCachePhase
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.data.runtimeMushafEntranceReady
import com.beautifulquran.ui.AppViewModelFactory
import com.beautifulquran.ui.reader.mushafBookReady
import com.beautifulquran.ui.PageTurnSounds
import com.beautifulquran.ornamentslab.OrnamentsLabScreen
import com.beautifulquran.ornamentslab.OrnamentsLabViewModel
import com.beautifulquran.ui.bookmarks.BookmarksScreen
import com.beautifulquran.ui.bookmarks.BookmarksViewModel
import com.beautifulquran.ui.entrance.EntranceCover
import com.beautifulquran.ui.entrance.readCoverWindowChrome
import com.beautifulquran.ui.theme.ThemeDissolvePicture
import com.beautifulquran.ui.theme.rememberThemeDissolve
import com.beautifulquran.ui.theme.ornament.generateCoverOrnament
import kotlin.random.Random
import com.beautifulquran.ui.home.FloatingPlaybackCoverVisibleMaxPage
import com.beautifulquran.ui.home.FloatingPlaybackListClearance
import com.beautifulquran.ui.home.HomeScreen
import com.beautifulquran.ui.home.HomeViewModel
import com.beautifulquran.ui.reader.BackToOriginPill
import com.beautifulquran.ui.reader.ChapterPlace
import com.beautifulquran.playback.chapterAfter
import com.beautifulquran.ui.reader.PinnedChapterPlayback
import com.beautifulquran.ui.reader.PinnedPlaybackHost
import com.beautifulquran.ui.reader.reciterQuickPicks
import com.beautifulquran.ui.reader.foldQuickSettingsOnOutsideTouch
import com.beautifulquran.ui.reader.foldReciterPickerOnOutsideTouch
import com.beautifulquran.ui.reader.ReaderPlaybackSnapshot
import com.beautifulquran.ui.reader.ReaderRehearsal
import com.beautifulquran.ui.reader.ReaderRehearsalState
import com.beautifulquran.ui.reader.ReaderScreen
import com.beautifulquran.ui.reader.pinnedBarTurn
import com.beautifulquran.ui.reader.pinnedBarReveal
import com.beautifulquran.ui.reader.pinnedChapterBarZIndex
import com.beautifulquran.ui.reader.showPinnedChapterBar
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import com.beautifulquran.ui.reader.MushafBelowLeaf
import com.beautifulquran.ui.reader.LocalMushafBannerStyle
import com.beautifulquran.ui.reader.MushafPageMargin
import com.beautifulquran.ui.reader.englishJustifyAudit
import com.beautifulquran.ui.reader.englishLeafSlotPx
import com.beautifulquran.ui.reader.englishLeafRuler
import com.beautifulquran.data.QuranDatabase
import com.beautifulquran.ui.reader.ReaderViewModel
import com.beautifulquran.ui.reader.RootReturnTarget
import com.beautifulquran.ui.rootviewer.RootViewerScreen
import com.beautifulquran.ui.rootviewer.RootViewerViewModel
import com.beautifulquran.ui.rootviewer.WordHoldChooser
import com.beautifulquran.ui.settings.AcknowledgementsPage
import com.beautifulquran.ui.settings.CustomizeScreen
import com.beautifulquran.ui.settings.StyleKitScreen
import com.beautifulquran.ui.settings.PlaybackPage
import com.beautifulquran.ui.settings.RecitersPage
import com.beautifulquran.ui.settings.SettingsDetail
import com.beautifulquran.ui.settings.SettingsInkPreviewState
import com.beautifulquran.ui.settings.SettingsScreen
import com.beautifulquran.ui.settings.TextsPage
import com.beautifulquran.ui.settings.SettingsViewModel
import com.beautifulquran.ui.share.ShareHost
import com.beautifulquran.ui.share.ShareViewModel
import com.beautifulquran.share.AyahRef
import com.beautifulquran.timingslab.TimingsLabScreen
import com.beautifulquran.timingslab.TimingsLabViewModel
import com.beautifulquran.tarjilab.TarjiLabScreen
import com.beautifulquran.tarjilab.TarjiLabViewModel
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import com.beautifulquran.ui.theme.bookCacheSuffix
import com.beautifulquran.ui.theme.FloatingPaperControl
import com.beautifulquran.ui.theme.LocalGildingTilt
import com.beautifulquran.ui.theme.rememberGildingTilt
import com.beautifulquran.ui.theme.InkRevealOverlay
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.SettingsPaper
import com.beautifulquran.ui.theme.TimingsLabAccents
import com.beautifulquran.ui.theme.absorbPointerEvents
import com.beautifulquran.ui.theme.contrastingOverlayColorScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.beautifulquran.ui.theme.LocalQuranInk
import com.beautifulquran.ui.theme.LocalQuranTypePalette
import com.beautifulquran.ui.theme.contrastingOverlayInk
import com.beautifulquran.ui.dev.FpsOverlay
import com.beautifulquran.ui.theme.applyWideGamutIfFree
import com.beautifulquran.ui.theme.contrastingOverlayAccents
import com.beautifulquran.ui.theme.oneSpace

/** Grace after a concordance jump so the programmatic settle / page turn
 *  that lands the jump does not arm the "Back to …" dismiss timer. */
private const val ROOT_RETURN_SETTLE_GRACE_MS = 1_200L

/** How long the "Back to …" line stays after the first hand scroll or
 *  paper-stack move. */
private const val ROOT_RETURN_DISMISS_MS = 30_000L

class MainActivity : ComponentActivity() {

    /** Assistant / deep-link / Routine actions waiting for the paper stack. */
    private val pendingAssistantAction = MutableStateFlow<AssistantAction?>(null)
    private var foregroundAppFunctions: ForegroundAppFunctions? = null

    /**
     * Whether this window draws the Display P3 accents (ui/theme/WideGamut.kt).
     * State, not a launch-time constant: it is asked again on every
     * configuration change, so a window that lands on an sRGB display falls
     * back to the sRGB accents instead of drawing P3 ones clipped.
     */
    private var wideGamut by mutableStateOf(false)

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        wideGamut = applyWideGamutIfFree(this)
    }

    override fun onStart() {
        super.onStart()
        if (android.os.Build.VERSION.SDK_INT >= 37) {
            foregroundAppFunctions = ForegroundAppFunctions(this).also { it.register() }
        }
    }

    override fun onStop() {
        foregroundAppFunctions?.unregister()
        foregroundAppFunctions = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Hold the leather splash until the closed mushaf paints, or until a
        // deep-link launch has both drawn its sheets and warmed the Quran DB.
        var splashPending = true
        installSplashScreen().setKeepOnScreenCondition { splashPending }
        // 3-button navigation: the default (auto) style lets Android lay a grey
        // contrast scrim over the bar. A fixed-dark style with a transparent
        // scrim turns contrast enforcement off, so the theme's paper
        // (colorScheme.background) shows straight through. Icons start light
        // for the dark entrance cover; the sheet theme sets them afterwards.
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Frame timings for the log export: the launch window, and any recording.
        FrameLog.attach(window)
        // Display P3 accents on a panel that composes P3 at 8 bits (free);
        // sRGB everywhere else. See ui/theme/WideGamut.kt.
        wideGamut = applyWideGamutIfFree(this)
        // The entrance cover is always dark. The sheet theme sets its own icon
        // appearance once Compose has its persisted settings.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        // Pre-read safe insets + corner radii, and grow this launch's ornament,
        // before Compose so the first cover frame is only layout + paint.
        val coverChrome = DevProfiling.trace("coverChrome") { readCoverWindowChrome() }
        val coverOrnament = DevProfiling.trace("coverOrnament") {
            generateCoverOrnament(Random.nextInt())
        }
        DevProfiling.mark("preComposeReady")
        pendingAssistantAction.value = AssistantIntents.parse(intent)

        val app = application as QuranApp

        setContent {
            LaunchedEffect(Unit) {
                app.assistantActions.collect { pendingAssistantAction.value = it }
            }
            LaunchedEffect(Unit) {
                app.runtimeMushaf!!.refreshes.collect {
                    Toast.makeText(
                        this@MainActivity,
                        "Quran cache refreshed",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            val settings by app.settings.settings.collectAsStateWithLifecycle()
            val mushafDiagnostics by app.runtimeMushaf!!.diagnostics.collectAsStateWithLifecycle()
            val mushafStatus = remember(mushafDiagnostics) { app.runtimeMushaf!!.status() }
            val mushafReady = runtimeMushafEntranceReady(mushafStatus, System.currentTimeMillis())
            val mushafProgress = mushafDiagnostics.syncProgress
            LaunchedEffect(mushafReady, mushafStatus.updatedAtMs) {
                if (mushafReady) {
                    app.repository.warmRuntimeMushaf()
                }
            }
            var databaseReady by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                app.repository.warmDatabase()
                databaseReady = true
            }
            // A mushaf layout opens only onto a finished book — set catalog,
            // set leaves — so the leaf never paints blank paper waiting for
            // work the root could have finished first. Scroll layouts skip.
            // Same activity-owned instance the paper stack reads below.
            val readerViewModel: ReaderViewModel = viewModel(factory = AppViewModelFactory)
            val rootMushafUi by readerViewModel.mushaf.collectAsStateWithLifecycle()
            val mushafBookReady = remember(
                settings.readingLayout,
                settings.readingMode,
                rootMushafUi,
            ) {
                settings.readingLayout != ReadingLayout.MUSHAF ||
                    mushafBookReady(
                        rootMushafUi,
                        englishOnly = settings.readingMode == ReadingMode.ENGLISH_ONLY,
                    )
            }
            // Only the local database holds the cover, with one exception: a mushaf layout that has never held content has
            // no leaf to show until the first fill lands, so the cover holds
            // through that single download with live progress, then never
            // again. A failed first fill releases (ERROR): the app stays
            // usable and the leaf fills when the retry lands.
            val mushafFirstFill = settings.readingLayout == ReadingLayout.MUSHAF &&
                mushafStatus.updatedAtMs == null &&
                (mushafStatus.phase == RuntimeCachePhase.EMPTY ||
                    mushafStatus.phase == RuntimeCachePhase.REFRESHING) &&
                !mushafBookReady
            val contentReady = databaseReady && !mushafFirstFill
            val contentLoadLabel = when {
                !databaseReady -> "Caching Quran database"
                else -> when (mushafStatus.phase) {
                    RuntimeCachePhase.REFRESHING -> when {
                        mushafDiagnostics.requestsSettled && mushafStatus.apiCalls > 0 ->
                            "Saving Quran pages · ${mushafStatus.apiCalls} requests complete"
                        mushafProgress != null && mushafProgress.completed == mushafProgress.total ->
                            "Checking Quran pages"
                        mushafProgress != null ->
                            "Downloading Quran pages · ${mushafProgress.completed} of ${mushafProgress.total} requests"
                        mushafStatus.apiCalls > 0 ->
                            "Downloading Quran pages · ${mushafStatus.apiCalls} API requests"
                        else -> "Preparing Quran pages"
                    }
                    RuntimeCachePhase.ERROR -> "Retrying Quran pages"
                    else -> "Preparing Quran pages"
                }
            }
            val assistantAction by pendingAssistantAction.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            // Everything below wears the dissolve's theme, never the setting's:
            // read early, a part would change before the rest of the screen.
            val themeDissolve = rememberThemeDissolve(settings.themeMode, systemDark, window)
            val shownTheme = themeDissolve.shown
            val barsTheme = themeDissolve.bars
            val usesNightfall = barsTheme.mode == ThemeMode.DARK ||
                (barsTheme.mode == ThemeMode.SYSTEM && barsTheme.systemDark)
            val lightSystemBarIcons = !(usesNightfall || barsTheme.mode == ThemeMode.ROYAL_GREEN)
            val view = LocalView.current
            // The entrance ceremony plays once per cold start; saveable so a
            // rotation or process-restore never replays it mid-session. Deep
            // links / Routines skip it so the user lands on the target.
            var entranceDone by rememberSaveable {
                mutableStateOf(AssistantIntents.parse(intent) != null)
            }
            LaunchedEffect(assistantAction) {
                if (assistantAction != null) entranceDone = true
            }
            // Deep links skip the cover, but the OS splash still owns launch
            // until the bundled DB is warm and a required first fill settles.
            if (entranceDone && contentReady) {
                SideEffect { splashPending = false }
            }

            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = lightSystemBarIcons
                    isAppearanceLightNavigationBars = lightSystemBarIcons
                }
            }

            CompositionLocalProvider(
                LocalGildingTilt provides rememberGildingTilt(),
                LocalMushafBannerStyle provides settings.mushafBannerStyle,
            ) {
                BeautifulQuranTheme(
                    themeMode = shownTheme.mode,
                    systemDark = shownTheme.systemDark,
                    typeface = settings.activeBookTypeface,
                    scrollArabicFace = settings.activeScrollArabicFace,
                    wideGamut = wideGamut,
                ) {
                    // Cold start paints the closed mushaf first; the paper stack
                    // mounts under it after two board frames (onWarmStack),
                    // before the title wash starts, so startup cannot interrupt it.
                    var stackMounted by remember { mutableStateOf(entranceDone) }
                    var coverSounds by remember { mutableStateOf<PageTurnSounds?>(null) }
                    DisposableEffect(Unit) {
                        onDispose { coverSounds?.release() }
                    }
                    // Test tags surface as resource ids, so the :baselineprofile
                    // journeys can find controls that carry no text of their
                    // own (the mushaf dial) without inventing a spoken label.
                    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                        if (stackMounted) {
                            PaperStackApp(
                                themeMode = shownTheme.mode,
                                developerModeEnabled = settings.developerModeEnabled,
                                entranceVisible = !entranceDone,
                                pendingAssistantAction = assistantAction,
                                onAssistantActionConsumed = {
                                    pendingAssistantAction.value = null
                                },
                                onLogExport = {
                                    LogExport.toggle(this@MainActivity)
                                },
                                onShareLogExport = { LogExport.shareLatest(this@MainActivity) },
                            )
                        }
                        if (!entranceDone) {
                            EntranceCover(
                                chrome = coverChrome,
                                ornament = coverOrnament,
                                contentReady = contentReady,
                                loadLabel = contentLoadLabel,
                                loadProgress = when {
                                    mushafDiagnostics.requestsSettled -> 1f
                                    else -> mushafProgress?.fraction
                                },
                                onOpenBegan = {
                                    val sounds = coverSounds
                                        ?: PageTurnSounds(this@MainActivity).also { coverSounds = it }
                                    sounds.enabled = settings.soundEffectsEnabled
                                    sounds.playCoverOpen()
                                },
                                onReady = {
                                    splashPending = false
                                    DevProfiling.mark("coverReady")
                                },
                                onWarmStack = {
                                    DevProfiling.mark("warmStack")
                                    stackMounted = true
                                    if (coverSounds == null) {
                                        coverSounds = DevProfiling.trace("coverSounds") {
                                            PageTurnSounds(this@MainActivity)
                                        }
                                    }
                                },
                                onFinished = {
                                    entranceDone = true
                                    DevProfiling.reportFullyDrawn(this@MainActivity)
                                },
                                modifier = Modifier.zIndex(1f),
                            )
                        }
                        if (settings.developerModeEnabled && settings.fpsOverlayEnabled) {
                            FpsOverlay(Modifier.align(Alignment.TopEnd).zIndex(2f))
                        }
                        ThemeDissolvePicture(themeDissolve, Modifier.zIndex(3f))
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        FrameLog.detach(window)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAssistantAction.value = AssistantIntents.parse(intent)
    }
}

private const val BOOKMARKS_LAYER = -1
private const val COVER_LAYER = 0
private const val AYAH_LAYER = 1
private const val SETTINGS_LAYER = 2
/** Al-Baqarah: a chapter opening, a basmalah preface and ordinary verses. */
private const val REHEARSAL_SURAH_ID = 2
/** The verses it sets: enough to fill a phone's first screen. */
private const val REHEARSAL_AYAHS = 3
/** Settled and untouched this long before it starts: past a fling, past Home's arrival. */
private const val REHEARSAL_QUIET_MS = 1_500L
private const val REHEARSAL_POLL_MS = 250L
private const val STACK_PAGE_DURATION_MS = 460
private const val STACK_PAGE_PULL_RESISTANCE_DP = 14
private const val STACK_OFFSCREEN_OVERSCAN_DP = 36f
private val StackMotionEasing = CubicBezierEasing(0.24f, 0.02f, 0.12f, 1f)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PaperStackApp(
    themeMode: ThemeMode,
    developerModeEnabled: Boolean,
    entranceVisible: Boolean,
    pendingAssistantAction: AssistantAction? = null,
    onAssistantActionConsumed: () -> Unit = {},
    onLogExport: () -> Unit,
    onShareLogExport: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as QuranApp
    val activity = LocalContext.current as? android.app.Activity
    val homeViewModel: HomeViewModel = viewModel(factory = AppViewModelFactory)
    val bookmarksViewModel: BookmarksViewModel = viewModel(factory = AppViewModelFactory)
    val readerViewModel: ReaderViewModel = viewModel(factory = AppViewModelFactory)
    val readableChapter by remember(readerViewModel) {
        readerViewModel.uiState.map { state ->
            state.content?.surah?.id.takeUnless { state.isLoading }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val settingsViewModel: SettingsViewModel = viewModel(factory = AppViewModelFactory)
    val timingsLabViewModel: TimingsLabViewModel = viewModel(factory = AppViewModelFactory)
    val ornamentsLabViewModel: OrnamentsLabViewModel = viewModel(factory = AppViewModelFactory)
    val tarjiLabViewModel: TarjiLabViewModel = viewModel(factory = AppViewModelFactory)
    val rootViewerViewModel: RootViewerViewModel = viewModel(factory = AppViewModelFactory)
    val shareViewModel: ShareViewModel = viewModel(factory = AppViewModelFactory)
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val bookTypeface = settings.activeBookTypeface
    val typePalette = LocalQuranTypePalette.current
    val settingsInkPreview = remember {
        SettingsInkPreviewState(settings.brushCircleStyle)
    }
    // Paginate the English book before anything is opened.
    //
    // It is paginated by *measuring* a leaf, and a leaf has no size until it has
    // been composed — so the first time this app is ever run it has to open on
    // the character estimate and repaginate a frame later. Only the first time:
    // the leaf remembers its well and measure, and every launch after that has
    // them here, at the root, before the reader exists. A thousand text layouts
    // on a background thread while the chapter list is being read.
    //
    // These figures are remembered against this exact window size and this
    // build's LEAF_METRICS_VERSION, and the leaf slot is the same size every
    // time both of those hold — so they are the figures the leaf is about to
    // measure, and the book is paginated from them rather than merely looked up
    // under them. Reading only, which is what this did, meant that any launch
    // the written book did not survive — a new format, a setting changed, a
    // fresh install — put the whole pagination back on the door of the mushaf,
    // where it is a wait the reader watches instead of one nobody sees.
    val leafDensity = LocalDensity.current
    val leafMeasurer = rememberTextMeasurer()
    val windowSize = LocalWindowInfo.current.containerSize
    // The paper the system bars take out of the window. The reader's body pads
    // by the status bar itself (ReaderScreen's topInset) and the scaffold holds
    // the navigation bar off the bottom; between them the leaf never sees this
    // paper, so neither does the figure worked out from it. Both are taken
    // ignoring visibility — immersive reading hides the status bar, and a leaf
    // that changed size when it did would repaginate the book mid-recitation.
    val statusBarTop = WindowInsets.statusBarsIgnoringVisibility
        .asPaddingValues()
        .calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBarsIgnoringVisibility
        .asPaddingValues()
        .calculateBottomPadding()
    LaunchedEffect(
        statusBarTop,
        navigationBarBottom,
        windowSize,
        settings.englishLeafText,
        settings.verseNumberScript,
        bookTypeface,
        typePalette.bookCacheSuffix,
    ) {
        // Preview immediately; wait for the typography slider to settle before paginating.
        if (settings.developerModeEnabled) delay(250)
        // Nothing remembered — a first launch, or a window this app has not
        // been this size in. Work the leaf's size out instead of waiting for a
        // leaf: MushafBelowLeaf is everything the reading sheet sets under the
        // paper and the leaf is what is left, so the window and the status bar
        // are the whole of what is needed. See englishLeafSlotPx, which the
        // pager calls with the same figures when it finally draws one.
        val predicted = with(leafDensity) {
            val paperW = windowSize.width - MushafPageMargin.roundToPx() * 2
            val leafH = windowSize.height -
                statusBarTop.roundToPx() -
                navigationBarBottom.roundToPx() -
                MushafBelowLeaf.roundToPx()
            if (paperW > 0 && leafH > 0) {
                englishLeafSlotPx(paperW, leafH, leafDensity)
            } else {
                null
            }
        }
        val metrics = app.settings.leafMetrics(windowSize.width, windowSize.height)
            ?: predicted
            ?: return@LaunchedEffect
        readerViewModel.ensureMushaf(
            text = settings.englishLeafText,
            retainMeasuredBook = settings.developerModeEnabled,
            rulerFor = { translation ->
                englishLeafRuler(
                    wellPx = metrics[0],
                    measurePx = metrics[1],
                    density = leafDensity,
                    measurer = leafMeasurer,
                    typePalette = typePalette,
                    verseNumberScript = settings.verseNumberScript,
                    translation = translation,
                )
            },
            rulerKey = listOf(
                metrics[0],
                metrics[1],
                settings.verseNumberScript,
                bookTypeface,
                typePalette.bookCacheSuffix,
            ),
            cacheKey = app.englishBookCache.key(
                wellPx = metrics[0],
                measurePx = metrics[1],
                verseNumberScript = settings.verseNumberScript.ordinal,
                leafText = settings.englishLeafText.ordinal,
                database = QuranDatabase.DB_FILE_NAME,
            ) + typePalette.bookCacheSuffix,
        )
    }
    // Debug only: `run-as … touch files/justify_audit` and the measured book
    // is audited once for how evenly the leaf justifies (englishJustifyAudit).
    if (BuildConfig.DEBUG) {
        val auditUi by readerViewModel.mushaf.collectAsStateWithLifecycle()
        LaunchedEffect(auditUi?.measured, bookTypeface) {
            val ui = auditUi ?: return@LaunchedEffect
            val flag = java.io.File(app.filesDir, "justify_audit")
            if (!ui.measured || !flag.exists()) return@LaunchedEffect
            val metrics = app.settings.leafMetrics(windowSize.width, windowSize.height)
                ?: return@LaunchedEffect
            val words = app.repository.englishVerseText(settings.englishLeafText)
            flag.delete()
            val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                englishJustifyAudit(
                    book = ui.englishBook,
                    surahsById = ui.surahsById,
                    wellPx = metrics[0],
                    measurePx = metrics[1],
                    density = leafDensity,
                    measurer = leafMeasurer,
                    typePalette = typePalette,
                    verseNumberScript = settings.verseNumberScript,
                    translation = { s, a -> words[com.beautifulquran.domain.quranWordKey(s, a, 1)].orEmpty() },
                )
            }
            java.io.File(app.filesDir, "justify_audit.txt").writeText(report)
            report.lines().forEach { android.util.Log.i("BQJustify", it) }
        }
    }
    val bookmarkCount by bookmarksViewModel.bookmarkCount.collectAsStateWithLifecycle()
    val shareUi by shareViewModel.ui.collectAsStateWithLifecycle()

    var selectedSurahId by rememberSaveable { mutableIntStateOf(0) }
    var selectedStartAyah by rememberSaveable { mutableIntStateOf(0) }
    var selectedStartPlayback by rememberSaveable { mutableStateOf(false) }
    /** Search target: positive = Quran word, zero = exact translator text, negative = none. */
    var selectedStartWord by rememberSaveable { mutableIntStateOf(-1) }
    var selectedStartWords by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    var selectedSearchText by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsDetail by rememberSaveable(
        stateSaver = Saver<SettingsDetail?, String>(
            save = { it?.name },
            restore = SettingsDetail::valueOf,
        ),
    ) { mutableStateOf<SettingsDetail?>(null) }
    /**
     * Remount key for the reader. Bumped on home/bookmarks/concordance/voice
     * opens so scroll state resets; **not** bumped on next-chapter advance so
     * the continuous scroll transition can keep the same composition.
     */
    var readerSession by rememberSaveable { mutableIntStateOf(0) }
    /**
     * The [readerSession] whose open returned to the chapter's remembered
     * verse, so that reader offers "Back to start". Not saveable: a recreated
     * activity reopens where it was, with nothing to offer.
     */
    var restoredOpenSession by remember { mutableIntStateOf(-1) }
    /** The [readerSession] whose open asked for the recitation, not a verse:
     *  that reader goes with the voice (ReaderInteraction.initialState). */
    var voiceOpenSession by remember { mutableIntStateOf(-1) }
    var settledLayer by rememberSaveable { mutableIntStateOf(COVER_LAYER) }
    var ayahSelectorExpanded by remember { mutableStateOf(false) }
    // A tap on dim the root owns (over the pinned player bar) asks the reader to
    // close its wheel, as a tap anywhere else on the dimmed screen does.
    var ayahWheelDismissSignal by remember { mutableIntStateOf(0) }
    /** True while a verse annotation editor is open in the reader sheet. */
    var readerAnnotationEditing by remember { mutableStateOf(false) }
    /** True while a verse annotation editor is open in the bookmarks index. */
    var bookmarksAnnotationEditing by remember { mutableStateOf(false) }
    /** The Timings Lab is not a page in the stack: it is a work sheet that
     * rises in place over whatever is open (usually the reader) and lowers
     * back onto it, so a long-pressed word is fixed exactly where it was
     * noticed and back returns exactly there. */
    var labVisible by remember { mutableStateOf(false) }
    /** Root Word Viewer — same ink-bleed overlay pattern as the Lab. */
    var rootVisible by remember { mutableStateOf(false) }
    /** Developer-mode chooser after a word hold (Root Viewer vs Timings Lab). */
    var chooserVisible by remember { mutableStateOf(false) }
    /** The Ornaments Lab — same stack-level ink-bleed pattern as the Timings
     *  Lab; it only ever opens from Settings, never from a word hold. */
    var ornamentsLabVisible by remember { mutableStateOf(false) }
    /** The Tarjīʿ Lab — same ink-bleed overlay, reachable from a word hold
     *  (with the Timings Lab) or Settings; owns its own audio while open. */
    var tarjiLabVisible by remember { mutableStateOf(false) }
    var chooserRendered by remember { mutableStateOf(false) }
    var rootRendered by remember { mutableStateOf(false) }
    var labRendered by remember { mutableStateOf(false) }
    var ornamentsLabRendered by remember { mutableStateOf(false) }
    var tarjiLabRendered by remember { mutableStateOf(false) }
    var readerInkOverlayVisible by remember { mutableStateOf(false) }
    /** Chapters' own ink surfaces (the pinning lesson), visible or closing. */
    var homeInkOverlayVisible by remember { mutableStateOf(false) }
    /** Send page (share) rendered lifetime — ShareHost reports this. */
    var shareSendRendered by remember { mutableStateOf(false) }
    var rootPlaybackSnapshot by remember { mutableStateOf<ReaderPlaybackSnapshot?>(null) }
    var pendingWord by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    /** Bumped on every concordance jump so the reader remounts even when the
     * target surah/ayah pair is unchanged. */
    var jumpEpoch by remember { mutableIntStateOf(0) }
    /** Origin verse for the "Back to …" line after a concordance jump.
     *  Owned here (not in the reader) so the line survives closing the
     *  reader sheet / returning to chapter selection. */
    var rootReturnTarget by remember { mutableStateOf<RootReturnTarget?>(null) }
    /** First hand scroll or paper-stack move after the jump settle arms a
     *  30s countdown that clears [rootReturnTarget]. */
    var rootReturnDismissArmed by remember { mutableStateOf(false) }
    val stackPosition = remember { Animatable(settledLayer.toFloat()) }
    val stackPositionProvider = remember(stackPosition) { { stackPosition.value } }
    val stackPastCover by remember {
        derivedStateOf { stackPosition.value > COVER_LAYER + 0.01f }
    }
    // A threshold, not the live page: read bare in the bookmarks BackHandler,
    // the position recomposed this whole stack on every frame of every turn.
    val stackBeforeCover by remember {
        derivedStateOf { stackPosition.value < COVER_LAYER - 0.01f }
    }
    val coverSheetVisible by remember {
        derivedStateOf { stackPosition.value <= FloatingPlaybackCoverVisibleMaxPage }
    }
    val chapterRibbonReady by remember {
        derivedStateOf {
            settledLayer == COVER_LAYER && stackPosition.value <= 0.04f
        }
    }
    val stackAboveReaderPlayer by remember {
        derivedStateOf { stackPosition.value in 0.5f..1.5f }
    }
    val scope = rememberCoroutineScope()
    val settingsLayer = if (selectedSurahId == 0) AYAH_LAYER else SETTINGS_LAYER
    // A settings leaf stays composed under Settings once opened; work that
    // only it shows (the Reciters page's storage scan) runs while it shows.
    val settingsDetailShowing by remember(settingsLayer) {
        derivedStateOf { stackPosition.value > settingsLayer + 0.01f }
    }
    // The stack's top sheet, read live: a detail page (Customize, Downloads)
    // raises the ceiling the moment it is asked for — a captured value would
    // still hold the old bound when settleTo runs, clamping the turn to
    // Settings and the new sheet would never arrive.
    fun maxStackLayer(): Int = if (settingsDetail != null) settingsLayer + 1 else settingsLayer
    val overlayBlocking = labVisible || rootVisible || chooserVisible || ornamentsLabVisible ||
        tarjiLabVisible ||
        labRendered || rootRendered || chooserRendered || ornamentsLabRendered || tarjiLabRendered ||
        readerInkOverlayVisible || homeInkOverlayVisible || shareUi.sendOpen || shareSendRendered
    val pinnedPlayback = remember { PinnedPlaybackHost() }
    SideEffect {
        val available = settings.developerModeEnabled
        if (!available) {
            com.beautifulquran.ui.reader.InkEngine.tarjiDetectorMode = com.beautifulquran.playback.TarjiDetectorMode.DEFAULT
            com.beautifulquran.ui.reader.InkEngine.tarjiMarkCandidates = false
        }
        if (pinnedPlayback.inkLabAvailable != available) {
            pinnedPlayback.inkLabAvailable = available
            if (!available) pinnedPlayback.inkLabOpen = false
        }
    }
    var pinnedPlaybackHeight by remember { mutableStateOf(0.dp) }
    val reciterCatalog by settingsViewModel.reciters.collectAsStateWithLifecycle()
    val reciterPicks = remember(reciterCatalog, settings.favoriteReciterIds, settings.reciterId) {
        reciterQuickPicks(reciterCatalog, settings.favoriteReciterIds, settings.reciterId)
            .takeIf { reciterCatalog.isNotEmpty() }
    }
    if (pinnedPlayback.reciterPicks != reciterPicks) pinnedPlayback.reciterPicks = reciterPicks
    // The gather bar slides away over the reader's own player; the pinned
    // one would cover it, so it waits until the slide is done.
    var gatherBarOnPage by remember { mutableStateOf(false) }
    // Booleans, not the live page: the bar must not recompose on every
    // frame of the turn. It only changes when it appears, or when the
    // cover pill and close take their place. The scrolling bar has no
    // back arrow.
    val playbackPinned by remember {
        derivedStateOf {
            val blocked = labVisible || rootVisible || chooserVisible || ornamentsLabVisible ||
                tarjiLabVisible || labRendered || rootRendered || chooserRendered ||
                ornamentsLabRendered || tarjiLabRendered || readerInkOverlayVisible ||
                shareUi.sendOpen || shareSendRendered
            showPinnedChapterBar(
                readerOpen = selectedSurahId != 0,
                mushaf = settings.readingLayout == ReadingLayout.MUSHAF,
                gathering = shareUi.gathering || gatherBarOnPage,
                overlayBlocking = blocked,
            )
        }
    }
    val playbackOnCover by remember {
        derivedStateOf { stackPosition.value < 0.55f }
    }
    // Reader entry policy consumes a threshold, never the animated position.
    val scrollSheetSettled by remember {
        derivedStateOf { abs(stackPosition.value - AYAH_LAYER) <= 0.01f }
    }
    val readerVisitHeld by remember {
        derivedStateOf { stackPosition.value >= AYAH_LAYER - 0.01f }
    }
    val readerSheetOpen = selectedSurahId != 0 && settledLayer == AYAH_LAYER
    LaunchedEffect(readerSheetOpen) {
        if (!readerSheetOpen) shareViewModel.onLeaveReaderSheet()
    }
    val mushafPageTurns = settings.readingLayout == ReadingLayout.MUSHAF &&
        selectedSurahId != 0 &&
        settledLayer == AYAH_LAYER
    // The component kit swipes between components itself; the page turn
    // would fight it, so the kit leaves by its Back chevron or system Back.
    val componentKitOpen = settingsDetail == SettingsDetail.COMPONENT_KIT &&
        settledLayer == settingsLayer + 1
    val stackGesturesBlocked = rememberUpdatedState(
        ayahSelectorExpanded || overlayBlocking || entranceVisible || mushafPageTurns ||
            componentKitOpen || readerAnnotationEditing || bookmarksAnnotationEditing,
    )
    val rootReturnVisible = rootReturnTarget != null && !overlayBlocking
    val onRootReturnUserMovedLatest = rememberUpdatedState {
        if (rootReturnTarget != null) rootReturnDismissArmed = true
    }

    val context = LocalContext.current
    val pageTurnSounds = remember { PageTurnSounds(context) }
    pageTurnSounds.enabled = settings.soundEffectsEnabled
    DisposableEffect(pageTurnSounds) {
        onDispose { pageTurnSounds.release() }
    }
    // Feed the live stack position to the page-turn audio every frame, so the
    // flip stems track the swipe (or settle animation) rather than firing once.
    LaunchedEffect(pageTurnSounds) {
        snapshotFlow { stackPosition.value }.collect { pageTurnSounds.onPosition(it) }
    }

    suspend fun settleTo(layer: Int) {
        val minimumLayer = if (bookmarkCount > 0) BOOKMARKS_LAYER else COVER_LAYER
        val boundedLayer = layer.coerceIn(minimumLayer, maxStackLayer())
        DevProfiling.mark("stackSettleStart ${stackPosition.value} to $boundedLayer")
        val distance = abs(boundedLayer - stackPosition.value)
        settledLayer = boundedLayer
        try {
            stackPosition.animateTo(
                targetValue = boundedLayer.toFloat(),
                animationSpec = tween(
                    durationMillis = (STACK_PAGE_DURATION_MS * distance).roundToInt()
                        .coerceAtLeast(STACK_PAGE_DURATION_MS / 2),
                    easing = StackMotionEasing,
                ),
            )
        } finally {
            DevProfiling.mark("stackSettleEnd ${stackPosition.value}")
        }
    }

    fun animateTo(layer: Int) {
        scope.launch { settleTo(layer) }
    }

    LaunchedEffect(bookmarkCount) {
        if (bookmarkCount == 0 && stackPosition.value < COVER_LAYER) {
            settleTo(COVER_LAYER)
        }
    }

    fun openTimingsLab(surahId: Int? = null, ayah: Int? = null, wordPosition: Int? = null) {
        if (!developerModeEnabled) return
        chooserVisible = false
        rootVisible = false
        if (surahId != null && ayah != null) {
            timingsLabViewModel.changeTarget(surahId, ayah, wordPosition)
        } else {
            timingsLabViewModel.initFromLastOpened()
        }
        labVisible = true
    }

    fun closeTimingsLab() {
        if (!labVisible) return
        timingsLabViewModel.onExit()
        labVisible = false
    }

    fun openOrnamentsLab() {
        if (!developerModeEnabled) return
        ornamentsLabVisible = true
    }

    fun closeOrnamentsLab() {
        ornamentsLabVisible = false
    }

    fun openTarjiLab(surahId: Int? = null, ayah: Int? = null, wordPosition: Int? = null) {
        if (!developerModeEnabled) return
        chooserVisible = false
        rootVisible = false
        labVisible = false
        if (surahId != null && ayah != null) {
            tarjiLabViewModel.changeTarget(surahId, ayah, wordPosition)
        } else {
            tarjiLabViewModel.initFromLastOpened()
        }
        tarjiLabVisible = true
    }

    fun closeTarjiLab() {
        if (!tarjiLabVisible) return
        tarjiLabViewModel.onExit()
        tarjiLabVisible = false
    }

    fun openRootViewer(surahId: Int, ayah: Int, wordPosition: Int) {
        chooserVisible = false
        labVisible = false
        rootPlaybackSnapshot = readerViewModel.pauseForRootViewer()
        rootViewerViewModel.open(surahId, ayah, wordPosition)
        rootVisible = true
    }

    fun closeRootViewer(resumeReading: Boolean = true) {
        if (!rootVisible) return
        rootVisible = false
        rootViewerViewModel.clear()
        val snapshot = rootPlaybackSnapshot
        rootPlaybackSnapshot = null
        if (resumeReading && snapshot != null) {
            readerViewModel.resumeAfterRootViewer(snapshot)
        }
    }

    fun openVerseFromAssistant(
        surahId: Int,
        ayah: Int,
        play: Boolean = false,
        followVoice: Boolean = false,
    ) {
        if (surahId !in 1..114) return
        val startAyah = ayah.coerceAtLeast(1)
        // load() is a no-op when this surah is already open — still pass play
        // so "play chapter 2" restarts recitation in place.
        readerViewModel.load(surahId, startPlaybackAtAyah = startAyah.takeIf { play })
        selectedSurahId = surahId
        selectedStartAyah = startAyah
        selectedStartPlayback = play
        selectedStartWord = -1
        selectedStartWords = emptyList()
        selectedSearchText = null
        jumpEpoch++
        readerSession++
        if (followVoice) voiceOpenSession = readerSession
        animateTo(AYAH_LAYER)
    }

    fun fulfillAssistantAction(action: AssistantAction) {
        // A voice command answers on the page itself — any ink surface riding
        // over the stack (labs, root lexicon, chooser) would swallow the
        // response, so lower them before the stack moves.
        chooserVisible = false
        pendingWord = null
        closeTimingsLab()
        closeOrnamentsLab()
        closeTarjiLab()
        closeRootViewer(resumeReading = false)
        when (action) {
            is AssistantAction.OpenVerse -> {
                openVerseFromAssistant(action.surahId, action.ayah, play = action.play)
            }
            AssistantAction.OpenBookmarks -> {
                if (bookmarkCount > 0) {
                    animateTo(BOOKMARKS_LAYER)
                } else {
                    animateTo(COVER_LAYER)
                }
            }
            AssistantAction.OpenChapters -> animateTo(COVER_LAYER)
            AssistantAction.OpenSettings -> animateTo(settingsLayer)
            is AssistantAction.Search -> {
                homeViewModel.onQueryChange(action.query)
                animateTo(COVER_LAYER)
            }
            is AssistantAction.ContinueReading -> {
                val surah = settings.lastSurah
                if (surah in 1..114) {
                    openVerseFromAssistant(
                        surah,
                        settings.lastAyah.coerceAtLeast(1),
                        play = action.play,
                        followVoice = true,
                    )
                } else {
                    // No saved position yet — open Al-Fatiha rather than looking broken.
                    openVerseFromAssistant(1, 1, play = action.play)
                }
            }
            AssistantAction.SaveBookmark -> {
                // Prefer the verse currently focused in the reader (last active
                // ayah), not the open-start ayah — that was bookmarking the
                // wrong place after the user scrolled.
                val fromReader = readerViewModel.currentVerseForBookmark()
                val surah = fromReader?.first
                    ?: selectedSurahId.takeIf { it in 1..114 }
                    ?: settings.lastSurah.takeIf { it in 1..114 }
                    ?: return
                val ayah = fromReader?.second
                    ?: if (settings.lastSurah == surah) {
                        settings.lastAyah.coerceAtLeast(1)
                    } else {
                        selectedStartAyah.coerceAtLeast(1)
                    }
                app.bookmarks.ensure(surah, ayah)
                // Stay put when already on this chapter so the ribbon appears
                // in place; only jump when we need to open the reader.
                if (selectedSurahId != surah) {
                    openVerseFromAssistant(surah, ayah)
                } else {
                    animateTo(AYAH_LAYER)
                }
            }
        }
    }

    // Deep links, pinned shortcuts, and App Actions land here once the stack is up.
    LaunchedEffect(pendingAssistantAction) {
        val action = pendingAssistantAction ?: return@LaunchedEffect
        fulfillAssistantAction(action)
        onAssistantActionConsumed()
    }

    // Autoplay: a chapter that has played out hands on to the next chapter in
    // book order.
    //
    // A scroll reader that is on screen showing the finished chapter takes the
    // hand-off itself: the NEXT footer's header flies up, the new chapter
    // lands, and only then does it start. Everything else — mushaf (which
    // turns its own page), a reader that is closed, an app in the
    // background where no frame would ever run the animation — loads at once.
    var chapterHandOffNext by remember { mutableIntStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    fun handOffByLoad(next: Int) {
        readerViewModel.load(next, startPlaybackAtAyah = 1, keepContent = true)
        if (selectedSurahId != 0) {
            selectedSurahId = next
            selectedStartAyah = 0
            selectedStartPlayback = false
            selectedStartWord = -1
            selectedStartWords = emptyList()
            selectedSearchText = null
        }
    }
    LaunchedEffect(Unit) {
        app.player.state.map { it.finishedSurahId }.distinctUntilChanged().filterNotNull()
            .collect { finished ->
                val prefs = app.settings.settings.value
                if (!prefs.autoplayNextChapter) return@collect
                val next = chapterAfter(finished, app.repository.surahs().map { it.id })
                    ?: return@collect
                // A reader left on another chapter keeps its page: only the
                // voice moves on, and the bar's pill follows it.
                if (selectedSurahId != 0 && readerViewModel.pageSurahId != finished) {
                    readerViewModel.playOnElsewhere(finished, next)
                    return@collect
                }
                // Only a reader that is the layer on screen runs the transition:
                // under Settings or the cover it would play out unseen and hold
                // the next chapter's start behind it.
                val readerOnFinished = selectedSurahId == finished &&
                    kotlin.math.abs(stackPosition.value - AYAH_LAYER) < 0.01f &&
                    prefs.readingLayout == ReadingLayout.SCROLL &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                if (readerOnFinished) chapterHandOffNext = next else handOffByLoad(next)
            }
    }
    // The reader answers in a frame or two (it claims the hand-off, or
    // declines it); a reader that is not composed answers never, and the
    // chapter must not wait on it.
    LaunchedEffect(chapterHandOffNext) {
        val next = chapterHandOffNext.takeIf { it != 0 } ?: return@LaunchedEffect
        delay(1_000)
        if (chapterHandOffNext == next) {
            chapterHandOffNext = 0
            handOffByLoad(next)
        }
    }

    fun onWordLongPress(surahId: Int, ayah: Int, wordPosition: Int) {
        if (developerModeEnabled) {
            pendingWord = Triple(surahId, ayah, wordPosition)
            chooserVisible = true
        } else {
            openRootViewer(surahId, ayah, wordPosition)
        }
    }

    fun jumpFromConcordance(surahId: Int, ayah: Int) {
        val origin = rootViewerViewModel.ui.value
        // Remember where the hold started so the reader can offer a way back.
        if (origin.surahId > 0 && origin.ayah > 0 &&
            (origin.surahId != surahId || origin.ayah != ayah)
        ) {
            rootReturnTarget = RootReturnTarget(
                surahId = origin.surahId,
                ayah = origin.ayah,
                surahNameTransliteration = origin.surahNameTransliteration,
            )
        }
        closeRootViewer(resumeReading = false)
        if (surahId != selectedSurahId) {
            readerViewModel.load(surahId)
        }
        selectedSurahId = surahId
        selectedStartAyah = ayah
        selectedStartPlayback = false
        selectedStartWord = -1
        selectedStartWords = emptyList()
        selectedSearchText = null
        jumpEpoch++
        readerSession++
        animateTo(AYAH_LAYER)
    }

    fun returnFromConcordanceJump() {
        val target = rootReturnTarget ?: return
        rootReturnTarget = null
        rootReturnDismissArmed = false
        if (target.surahId != selectedSurahId) {
            readerViewModel.load(target.surahId)
        }
        selectedSurahId = target.surahId
        selectedStartAyah = target.ayah
        selectedStartPlayback = false
        selectedStartWord = -1
        selectedStartWords = emptyList()
        selectedSearchText = null
        jumpEpoch++
        readerSession++
        animateTo(AYAH_LAYER)
    }

    // Concordance "Back to …" line: stay across the paper stack (including
    // chapter selection) until the reader moves by hand or turns a page,
    // then clear it 30s after that first move. Ignore the programmatic
    // settle that lands the jump itself.
    LaunchedEffect(rootReturnTarget) {
        rootReturnDismissArmed = false
        if (rootReturnTarget == null) return@LaunchedEffect
        delay(ROOT_RETURN_SETTLE_GRACE_MS)
        val baseline = stackPosition.value
        snapshotFlow { stackPosition.value }.collect { pos ->
            if (!rootReturnDismissArmed && abs(pos - baseline) > 0.05f) {
                rootReturnDismissArmed = true
            }
        }
    }
    LaunchedEffect(rootReturnDismissArmed, rootReturnTarget) {
        if (!rootReturnDismissArmed || rootReturnTarget == null) return@LaunchedEffect
        delay(ROOT_RETURN_DISMISS_MS)
        rootReturnTarget = null
    }

    BackHandler(enabled = settledLayer > COVER_LAYER || stackPastCover) {
        animateTo((stackPosition.value.roundToInt() - 1).coerceAtLeast(COVER_LAYER))
    }
    BackHandler(enabled = settledLayer < COVER_LAYER || stackBeforeCover) {
        animateTo(COVER_LAYER)
    }
    BackHandler(enabled = settingsDetail != null && settledLayer > settingsLayer) {
        // Component kit is nested inside Style Kit. Other detail pages
        // return to Settings, but the page itself
        // stays where it is — the leaf you turned back from is still the
        // one under your thumb, so swiping forward from Settings re-opens
        // exactly that sheet.
        if (settingsDetail == SettingsDetail.COMPONENT_KIT) {
            settingsDetail = SettingsDetail.STYLE_KIT
        } else {
            animateTo(settingsLayer)
        }
    }
    // Composed after the stack handler so overlay backs dismiss the bleed
    // instead of turning the page beneath it.
    BackHandler(enabled = chooserVisible) {
        chooserVisible = false
        pendingWord = null
    }
    BackHandler(enabled = rootVisible) { closeRootViewer() }
    BackHandler(enabled = labVisible) { closeTimingsLab() }
    BackHandler(enabled = ornamentsLabVisible) { closeOrnamentsLab() }
    BackHandler(enabled = tarjiLabVisible) { closeTarjiLab() }

    LaunchedEffect(selectedSurahId) {
        ayahSelectorExpanded = false
        if (selectedSurahId == 0) settleTo(COVER_LAYER)
    }

    var dragStartPosition by remember { mutableFloatStateOf(0f) }
    // Read where the pinned bar draws, never in composition.
    val stackHeightPx = remember { mutableIntStateOf(0) }
    var dragSnapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val touchQuiet = remember { TouchQuiet() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .watchTouches(touchQuiet)
            // A touch above the raised reciter picker folds it; the page still gets the drag.
            .foldReciterPickerOnOutsideTouch(pinnedPlayback.reciterPicker)
            .foldQuickSettingsOnOutsideTouch(pinnedPlayback.quickSettings)
            .onSizeChanged { stackHeightPx.intValue = it.height }
            .paperStackDrag(
                gestureKey = selectedSurahId,
                position = { stackPosition.value },
                minLayer = {
                    if (bookmarkCount > 0) BOOKMARKS_LAYER else COVER_LAYER
                },
                // When no surah is open, Settings occupies layer 1 and is
                // reachable by swiping from Chapters. With a reader open,
                // Settings sits at layer 2 (Cover → Reader → Settings).
                // Detail sheets (Customize, Downloads) sit one layer beyond.
                maxLayer = { maxStackLayer() },
                pull = { startLayer, pulled ->
                    StackPull.forPull(
                        fromChapter = selectedSurahId != 0 && startLayer == AYAH_LAYER,
                        pull = pulled,
                    )
                },
                // The pointerInput coroutine is intentionally keyed only by
                // navigation identity. Read a stable state holder here so the
                // long-lived detector sees overlays that open after it starts.
                gesturesBlocked = { stackGesturesBlocked.value },
                onDragStart = {
                    dragStartPosition = stackPosition.value
                    DevProfiling.mark("stackDragStart $dragStartPosition")
                },
                onDrag = { deltaPages ->
                    // A single gesture may advance at most one layer, so a hard swipe
                    // from the cover lands on the next sheet instead of overshooting.
                    val startLayer = dragStartPosition.roundToInt()
                    val minimumLayer = if (bookmarkCount > 0) {
                        BOOKMARKS_LAYER
                    } else {
                        COVER_LAYER
                    }
                    val lower = (startLayer - 1).coerceAtLeast(minimumLayer).toFloat()
                    val upper = (startLayer + 1).coerceAtMost(maxStackLayer()).toFloat()
                    dragSnapJob?.cancel()
                    dragSnapJob = scope.launch {
                        stackPosition.snapTo(
                            (dragStartPosition + deltaPages).coerceIn(lower, upper),
                        )
                    }
                },
                onSettle = { target ->
                    dragSnapJob?.cancel()
                    animateTo(target)
                },
            ),
    ) {
        PaperPage(
            layer = PaperLayer.Bookmarks,
            stackPosition = stackPositionProvider,
            settingsLayer = settingsLayer,
            // The left index is a top sheet: it slides over Chapters rather
            // than exposing another copy of the cover underneath it.
            modifier = Modifier.zIndex(4f),
        ) {
            BookmarksScreen(
                viewModel = bookmarksViewModel,
                sheetVisible = { stackPosition.value <= BOOKMARKS_LAYER + 0.02f },
                onClose = { animateTo(COVER_LAYER) },
                onEditingAnnotationChange = { bookmarksAnnotationEditing = it },
                onOpenAyah = { surahId, ayah ->
                    if (surahId != selectedSurahId) readerViewModel.load(surahId)
                    selectedSurahId = surahId
                    selectedStartAyah = ayah
                    selectedStartPlayback = false
                    selectedStartWord = -1
                    selectedStartWords = emptyList()
                    selectedSearchText = null
                    jumpEpoch++
                    readerSession++
                    animateTo(AYAH_LAYER)
                },
            )
        }

        PaperPage(
            layer = PaperLayer.Settings,
            stackPosition = stackPositionProvider,
            settingsLayer = settingsLayer,
            modifier = Modifier.zIndex(0f),
        ) {
            SettingsPaper {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    inkPreview = settingsInkPreview,
                    onBack = {
                        animateTo(if (selectedSurahId == 0) COVER_LAYER else AYAH_LAYER)
                    },
                    onOpenReciters = {
                        settingsDetail = SettingsDetail.RECITERS
                        animateTo(settingsLayer + 1)
                    },
                    onOpenTexts = {
                        settingsDetail = SettingsDetail.TEXTS
                        animateTo(settingsLayer + 1)
                    },
                    onOpenPlayback = {
                        settingsDetail = SettingsDetail.PLAYBACK
                        animateTo(settingsLayer + 1)
                    },
                    onOpenCustomize = {
                        settingsDetail = SettingsDetail.CUSTOMIZE
                        animateTo(settingsLayer + 1)
                    },
                    onOpenAcknowledgements = {
                        settingsDetail = SettingsDetail.ACKNOWLEDGEMENTS
                        animateTo(settingsLayer + 1)
                    },
                    onOpenStyleKit = {
                        settingsDetail = SettingsDetail.STYLE_KIT
                        animateTo(settingsLayer + 1)
                    },
                    onOpenTimingsLab = { openTimingsLab() },
                    onOpenTarjiLab = { openTarjiLab() },
                    onLogExport = onLogExport,
                    onShareLogExport = onShareLogExport,
                )
            }
        }

        if (settingsDetail != null) {
            PaperPage(
                layer = PaperLayer.Detail,
                stackPosition = stackPositionProvider,
                settingsLayer = settingsLayer,
                // Beneath Settings: the detail page is what the settings
                // sheet turns away to reveal, so it must draw under it.
                modifier = Modifier.zIndex(-0.5f),
            ) {
                SettingsPaper {
                    when (settingsDetail) {
                        SettingsDetail.PLAYBACK -> PlaybackSheet(
                            viewModel = settingsViewModel,
                            inkPreview = settingsInkPreview,
                            onBack = { animateTo(settingsLayer) },
                        )
                        SettingsDetail.RECITERS -> RecitersSheet(
                            viewModel = settingsViewModel,
                            showing = settingsDetailShowing,
                            onBack = { animateTo(settingsLayer) },
                        )
                        SettingsDetail.TEXTS -> CompositionLocalProvider(LocalNuqtaParams provides settingsInkPreview.nuqtaParams) {
                            TextsPage(
                                viewModel = settingsViewModel,
                                onBack = { animateTo(settingsLayer) },
                                checkParams = settingsInkPreview.checkParams,
                                checkPaintToken = settingsInkPreview.checkPaintToken,
                            )
                        }
                        SettingsDetail.CUSTOMIZE -> CustomizeSheet(
                            viewModel = settingsViewModel,
                            inkPreview = settingsInkPreview,
                            // Back keeps the page where it is: the leaf you turned
                            // back from stays under your thumb, so swiping forward
                            // from Settings re-opens exactly that sheet.
                            onBack = { animateTo(settingsLayer) },
                        )
                        SettingsDetail.ACKNOWLEDGEMENTS -> AcknowledgementsSheet(
                            onBack = { animateTo(settingsLayer) },
                        )
                        SettingsDetail.STYLE_KIT, SettingsDetail.COMPONENT_KIT -> StyleKitScreen(
                            viewModel = settingsViewModel,
                            inkPreview = settingsInkPreview,
                            showComponents = settingsDetail == SettingsDetail.COMPONENT_KIT,
                            onOpenComponents = { settingsDetail = SettingsDetail.COMPONENT_KIT },
                            onCloseComponents = { settingsDetail = SettingsDetail.STYLE_KIT },
                            onOpenOrnaments = { openOrnamentsLab() },
                            onBack = { animateTo(settingsLayer) },
                        )
                        null -> {}
                    }
                }
            }
        }

        // The first open of a chapter after launch hitched where every later
        // open, of any chapter, did not: it was the first time this process
        // drew a reader page. Draw one once, out of sight, so the real open is
        // not the first — see ReaderRehearsal. Scroll only: the mushaf leaf
        // draws other things.
        //
        // It must never cost a visible frame, so it only exists while Home lies
        // settled on top of the stack — the one place the reader's slot is
        // hidden (with no chapter open, Settings takes that slot as soon as the
        // stack moves) — with no overlay or keyboard up and the screen
        // untouched for REHEARSAL_QUIET_MS. A touch, a turn, an overlay or
        // the keyboard takes it away at once; it tries again at the next
        // quiet moment.
        //
        // Typing in Home's search happens in the keyboard's window, out of
        // the touch watcher's sight: an open keyboard is not quiet either.
        val imeInsets = WindowInsets.ime
        val rehearsalDensity = LocalDensity.current
        val rehearsalWindow by remember {
            derivedStateOf {
                settledLayer == COVER_LAYER &&
                    abs(stackPosition.value - COVER_LAYER) < 0.001f &&
                    imeInsets.getBottom(rehearsalDensity) == 0
            }
        }
        val rehearsalWanted = selectedSurahId == 0 && !entranceVisible && rehearsalWindow &&
            !overlayBlocking && settings.readingLayout == ReadingLayout.SCROLL
        var rehearsalSource by remember { mutableStateOf<SurahContent?>(null) }
        var rehearsing by remember { mutableStateOf(false) }
        var rehearsalRetry by remember { mutableIntStateOf(0) }
        LaunchedEffect(selectedSurahId, settings.readingLayout) {
            // A real scroll open has done the rehearsal's work, or is about to.
            if (selectedSurahId != 0 && settings.readingLayout == ReadingLayout.SCROLL) {
                ReaderRehearsalState.done = true
            }
        }
        LaunchedEffect(rehearsalWanted, rehearsalRetry) {
            if (!rehearsalWanted || ReaderRehearsalState.done) {
                rehearsing = false
                return@LaunchedEffect
            }
            if (rehearsalSource == null) {
                rehearsalSource = try {
                    app.repository.surahContent(REHEARSAL_SURAH_ID, throughAyah = REHEARSAL_AYAHS)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    // Nothing breaks without it; the first open is only slower.
                    Log.w("ReaderRehearsal", "could not load the rehearsal page", failure)
                    ReaderRehearsalState.done = true
                    return@LaunchedEffect
                }
            }
            // Quiet means Home itself has come to rest too, not only that
            // nobody touched it: right after the cover the screen has had no
            // touch at all, yet Home is still settling and drawing.
            delay(REHEARSAL_QUIET_MS)
            while (!touchQuiet.quietFor(REHEARSAL_QUIET_MS)) delay(REHEARSAL_POLL_MS)
            rehearsing = true
        }
        val rehearsal = rehearsalSource
        if (rehearsing && rehearsalWanted && rehearsal != null && !ReaderRehearsalState.done) {
            PaperPage(
                layer = PaperLayer.Ayah,
                stackPosition = stackPositionProvider,
                settingsLayer = settingsLayer,
                modifier = Modifier.zIndex(1f),
            ) {
                ReaderRehearsal(
                    content = rehearsal,
                    settings = settings,
                    shouldYield = { !touchQuiet.quietFor(REHEARSAL_QUIET_MS) },
                    onYield = {
                        // Back to waiting for quiet: re-key the effect above.
                        rehearsing = false
                        rehearsalRetry++
                    },
                    onDone = {
                        ReaderRehearsalState.done = true
                        rehearsing = false
                        rehearsalSource = null
                    },
                )
            }
        }

        if (selectedSurahId != 0) {
            // While the root lexicon (or hold chooser) is open, lift this sheet
            // above the cover so the ink wash stays on the paper it soaks —
            // not trapped under the off-screen cover's higher stack z-index.
            val readerBleedOpen = rootVisible || chooserVisible || shareUi.sendOpen || shareSendRendered
            PaperPage(
                layer = PaperLayer.Ayah,
                stackPosition = stackPositionProvider,
                settingsLayer = settingsLayer,
                modifier = Modifier.zIndex(if (readerBleedOpen) 3f else 1f),
            ) {
                key(readerSession) {
                    ReaderScreen(
                        surahId = selectedSurahId,
                        startAyah = selectedStartAyah.takeIf { it > 0 },
                        startAyahRestored = restoredOpenSession == readerSession,
                        startFollowsVoice = voiceOpenSession == readerSession,
                        startPlaybackRequested = selectedStartPlayback,
                        startWordPosition = selectedStartWord.takeIf { it >= 0 },
                        startWordPositions = selectedStartWords,
                        startSearchText = selectedSearchText,
                        readerSheetSettled = { scrollSheetSettled },
                        playbackBarBodyHeight = { pinnedPlaybackHeight },
                        viewModel = readerViewModel,
                        onBack = { animateTo(COVER_LAYER) },
                        onOpenSettings = { animateTo(SETTINGS_LAYER) },
                        chapterHandOffNext = chapterHandOffNext,
                        onChapterHandOffClaimed = { chapterHandOffNext = 0 },
                        // Also after a claim: a transition that fails part-way
                        // still owes the chapter its start.
                        onChapterHandOffDeclined = { nextId ->
                            chapterHandOffNext = 0
                            handOffByLoad(nextId)
                        },
                        onOpenNextChapter = { nextId ->
                            // Content is already installed by the reader's
                            // continuous-scroll advance — only sync the sheet id.
                            selectedSurahId = nextId
                            selectedStartAyah = 0
                            selectedStartPlayback = false
                            selectedStartWord = -1
                            selectedStartWords = emptyList()
                            selectedSearchText = null
                        },
                        onOpenPreviousChapter = { prevId ->
                            selectedSurahId = prevId
                            selectedStartAyah = 0
                            selectedStartPlayback = false
                            selectedStartWord = -1
                            selectedStartWords = emptyList()
                            selectedSearchText = null
                        },
                        onReturnToPlaying = { surahId, ayah ->
                            // A fresh session on the voice: it opens at the
                            // playing verse and follows it, as from Home's
                            // return pill. Playback is not touched.
                            readerViewModel.load(surahId)
                            selectedSurahId = surahId
                            selectedStartAyah = ayah
                            selectedStartPlayback = false
                            selectedStartWord = -1
                            selectedStartWords = emptyList()
                            selectedSearchText = null
                            readerSession++
                            voiceOpenSession = readerSession
                        },
                        onAyahSelectorExpandedChange = { ayahSelectorExpanded = it },
                        ayahWheelDismissSignal = ayahWheelDismissSignal,
                        onEditingAnnotationChange = { readerAnnotationEditing = it },
                        onOpenRootViewer = { sid, a, word -> onWordLongPress(sid, a, word) },
                        onRootReturnUserMoved = { onRootReturnUserMovedLatest.value() },
                        rootReturnVisible = rootReturnVisible,
                        keepStatusBarVisible = overlayBlocking,
                        onInkOverlayVisibilityChange = { readerInkOverlayVisible = it },
                        gathering = shareUi.gathering,
                        gatherOrdinal = { sid, a -> shareUi.ordinals[AyahRef(sid, a)] },
                        onToggleGatheredAyah = shareViewModel::toggle,
                        shareCount = shareUi.selection.size,
                        preparingShareText = shareUi.preparingText,
                        preparingShareImage = shareUi.preparingImage,
                        shareError = shareUi.error,
                        onShareMarkTap = shareViewModel::onMarkTap,
                        onStartGather = shareViewModel::startGather,
                        onShareCancel = shareViewModel::onChromeCancel,
                        onShareText = { shareViewModel.shareAsText() },
                        onShareImage = {
                            if (activity != null) {
                                shareViewModel.shareAsImage(
                                    activity, typeface = bookTypeface,
                                )
                            }
                        },
                        onGatherBarChange = { gatherBarOnPage = it },
                        playbackHost = pinnedPlayback,
                        playbackPinned = playbackPinned,
                    )
                }

                // Gather/Send: back handling + Send ink-bleed (text share PR1).
                ShareHost(
                    viewModel = shareViewModel,
                    themeMode = themeMode,
                    onOverlayRenderedChange = { shareSendRendered = it },
                )

                // Root lexicon + hold chooser live ON this sheet — ink soaks
                // the reader paper, not a full-screen layer above the stack.
                // (Timings Lab stays stack-level: it can also open from Settings.)
                ContrastingOverlay(
                    visible = chooserVisible,
                    themeMode = themeMode,
                    zIndex = 3f,
                    onRenderedChange = { chooserRendered = it },
                ) {
                    WordHoldChooser(
                        onOpenRootViewer = {
                            val target = pendingWord ?: return@WordHoldChooser
                            pendingWord = null
                            openRootViewer(target.first, target.second, target.third)
                        },
                        onOpenTimingsLab = {
                            val target = pendingWord ?: return@WordHoldChooser
                            pendingWord = null
                            openTimingsLab(target.first, target.second, target.third)
                        },
                        onOpenTarjiLab = {
                            val target = pendingWord ?: return@WordHoldChooser
                            pendingWord = null
                            openTarjiLab(target.first, target.second, target.third)
                        },
                        onDismiss = {
                            chooserVisible = false
                            pendingWord = null
                        },
                    )
                }
                ContrastingOverlay(
                    visible = rootVisible,
                    themeMode = themeMode,
                    zIndex = 4f,
                    onRenderedChange = { rootRendered = it },
                ) {
                    RootViewerScreen(
                        viewModel = rootViewerViewModel,
                        onBack = ::closeRootViewer,
                        onJumpToOccurrence = ::jumpFromConcordance,
                    )
                }
            }
        }

        PaperPage(
            layer = PaperLayer.Cover,
            stackPosition = stackPositionProvider,
            settingsLayer = settingsLayer,
            modifier = Modifier.zIndex(2f),
        ) {
            HomeScreen(
                viewModel = homeViewModel,
                onOpenSurah = { surahId, ayah, wordPosition, searchText ->
                    readerViewModel.load(surahId)
                    // No verse asked for: the chapter opens where it was left.
                    val open = ChapterPlace.open(
                        surahId = surahId,
                        explicitAyah = ayah,
                        rememberedAyah = app.settings.chapterPlace(surahId),
                        lastHeardSurah = settings.lastSurah,
                        lastHeardAyah = settings.lastAyah,
                    )
                    selectedSurahId = surahId
                    selectedStartAyah = open.ayah ?: 0
                    selectedStartPlayback = false
                    selectedStartWord = wordPosition ?: -1
                    selectedStartWords = listOfNotNull(wordPosition?.takeIf { it > 0 })
                    selectedSearchText = searchText
                    readerSession++
                    restoredOpenSession = if (open.restored) readerSession else -1
                    animateTo(AYAH_LAYER)
                },
                onOpenListening = { surahId, ayah ->
                    readerViewModel.load(surahId)
                    selectedSurahId = surahId
                    selectedStartAyah = ayah
                    selectedStartPlayback = false
                    selectedStartWord = -1
                    selectedStartWords = emptyList()
                    selectedSearchText = null
                    readerSession++
                    voiceOpenSession = readerSession
                    animateTo(AYAH_LAYER)
                },
                onOpenSearchHit = { hit, query ->
                    readerViewModel.load(hit.surahId)
                    selectedSurahId = hit.surahId
                    selectedStartAyah = hit.ayahNumber
                    selectedStartPlayback = false
                    selectedStartWord = hit.position
                    selectedStartWords = hit.targetPositions
                    selectedSearchText = query
                    readerSession++
                    animateTo(AYAH_LAYER)
                },
                onOpenSettings = { animateTo(SETTINGS_LAYER) },
                // Drive the float's enter/exit from the live page turn so it
                // slides in when returning to chapter selection and out when
                // leaving for the reader — not only when nowPlaying flips.
                coverSheetVisible = coverSheetVisible,
                readerVisitActive = settledLayer == AYAH_LAYER,
                readingChapterId = selectedSurahId,
                // The visit runs from the reader settling until the way back to
                // Chapters: Settings, overlays and editing over the reader are
                // still the reader visit and keep the clock running.
                readerReadingActive = readerVisitHeld && readableChapter == selectedSurahId &&
                    !entranceVisible,
                chapterRibbonReady = chapterRibbonReady,
                bookmarkCount = bookmarkCount,
                onOpenBookmarks = { animateTo(BOOKMARKS_LAYER) },
                onInkOverlayVisibilityChange = { homeInkOverlayVisible = it },
                playbackPinned = playbackPinned,
                pinnedPlaybackHeight = { pinnedPlaybackHeight },
                playbackHost = pinnedPlayback,
            )
        }

        SideEffect {
            pinnedPlayback.onSelectReciter = settingsViewModel::selectReciter
            // The same Reciters leaf main Settings' Reciters row turns to.
            pinnedPlayback.onViewAllReciters = {
                settingsDetail = SettingsDetail.RECITERS
                animateTo(settingsLayer + 1)
            }
        }
        if (playbackPinned) {
            PinnedChapterPlayback(
                host = pinnedPlayback,
                onCover = playbackOnCover,
                onHeight = { pinnedPlaybackHeight = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(pinnedChapterBarZIndex(pinnedPlayback.coverSession))
                    .pinnedBarRidesReader(
                        stackPosition = stackPositionProvider,
                        coverSession = pinnedPlayback.coverSession,
                        stackHeightPx = { stackHeightPx.intValue },
                    ),
            )
        }

        // The pinned player bar sits above the reader stack, outside the
        // reader's own tap catcher; while the ayah wheel is open a tap on it
        // closes the wheel instead of reaching the transport.
        // Only while the reader is the settled sheet: a wheel left open as the
        // stack moves away must never leave Home's transport dead.
        val wheelCoversPinnedBar = ayahSelectorExpanded && settledLayer == AYAH_LAYER
        if (playbackPinned && wheelCoversPinnedBar) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(pinnedPlaybackHeight)
                    .zIndex(pinnedChapterBarZIndex(pinnedPlayback.coverSession) + 0.01f)
                    // Rides with the bar it covers, or the two part company
                    // whenever the stack moves.
                    .pinnedBarRidesReader(
                        stackPosition = stackPositionProvider,
                        coverSession = pinnedPlayback.coverSession,
                        stackHeightPx = { stackHeightPx.intValue },
                    )
                    .absorbPointerEvents { ayahWheelDismissSignal += 1 },
            )
        }

        // Concordance "Back to …" — floating return pill above the paper
        // stack so it survives closing the reader / returning to chapter
        // selection. Same FloatingPaperControl host (enter/exit + bottom
        // inset) as the return-to-ayah roundel. On the cover it clears the
        // floating playback transport; on the reader it clears the embedded
        // player bar.
        val abovePlayer = stackAboveReaderPlayer && selectedSurahId != 0
        FloatingPaperControl(
            visible = rootReturnVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    bottom = if (abovePlayer) {
                        100.dp
                    } else {
                        FloatingPlaybackListClearance
                    },
                )
                .zIndex(2.5f),
        ) {
            val target = rootReturnTarget
            if (target != null) {
                BackToOriginPill(
                    target = target,
                    onClick = ::returnFromConcordanceJump,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
            }
        }

        // The Lab blooms in as a contrasting ink spot over the stack — the
        // same ink-bleed language as the notification prompt — and closes by
        // opening a hole back to the exact page it came from. Hosted above
        // the sheets because Settings can open it too (not only the reader).
        ContrastingOverlay(
            visible = labVisible,
            themeMode = themeMode,
            zIndex = 5f,
            onRenderedChange = { labRendered = it },
        ) {
            TimingsLabScreen(
                viewModel = timingsLabViewModel,
                onBack = ::closeTimingsLab,
            )
        }

        // The Ornaments Lab — same ink-bleed language, its own overlay slot
        // since it can rise independently of the Timings Lab (both are
        // Settings-only entry points, never simultaneous, but kept distinct
        // so each closes back to exactly the page it bloomed from).
        ContrastingOverlay(
            visible = ornamentsLabVisible,
            themeMode = themeMode,
            zIndex = 5f,
            onRenderedChange = { ornamentsLabRendered = it },
        ) {
            OrnamentsLabScreen(
                viewModel = ornamentsLabViewModel,
                onBack = ::closeOrnamentsLab,
            )
        }

        // The Tarjīʿ Lab — the same ink-bleed language, its own slot: it can
        // rise from a word hold or Settings and owns its audio while open
        // (the captured word loops on its own track), so it must be able to
        // close back to exactly the page it bloomed from.
        ContrastingOverlay(
            visible = tarjiLabVisible,
            themeMode = themeMode,
            zIndex = 5f,
            onRenderedChange = { tarjiLabRendered = it },
        ) {
            TarjiLabScreen(
                viewModel = tarjiLabViewModel,
                onBack = ::closeTarjiLab,
            )
        }
    }

}

/**
 * A full-screen sheet that blooms in as a contrasting ink spot over the paper
 * stack (the ink-bleed language of the labs, the root viewer and the word-hold
 * chooser) and closes by opening a hole back to the page beneath. It wears the
 * theme's contrasting overlay palette and swallows touches so nothing reaches
 * the sheets under it.
 */
@Composable
private fun ContrastingOverlay(
    visible: Boolean,
    themeMode: ThemeMode,
    zIndex: Float,
    onRenderedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val overlayColors = contrastingOverlayColorScheme(themeMode)
    InkRevealOverlay(
        visible = visible,
        backgroundColor = overlayColors.background,
        modifier = Modifier.zIndex(zIndex),
        onRenderedChange = onRenderedChange,
    ) {
        MaterialTheme(colorScheme = overlayColors, typography = MaterialTheme.typography) {
            CompositionLocalProvider(
                LocalQuranAccents provides contrastingOverlayAccents(),
                LocalQuranInk provides contrastingOverlayInk(themeMode),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.matchParentSize().absorbPointerEvents())
                    content()
                }
            }
        }
    }
}

@Composable
private fun PlaybackSheet(
    viewModel: com.beautifulquran.ui.settings.SettingsViewModel,
    inkPreview: SettingsInkPreviewState,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    PlaybackPage(
        settings = settings,
        onToggleAutoplay = { on ->
            viewModel.settings.update { it.copy(autoplayNextChapter = on) }
        },
        onToggleSkipRepeatedBasmalah = { on ->
            viewModel.settings.update { it.copy(skipRepeatedBasmalah = on) }
        },
        onSetVerseGap = { seconds ->
            viewModel.settings.update { it.copy(verseGapSeconds = seconds) }
        },
        checkParams = inkPreview.checkParams,
        checkPaintToken = inkPreview.checkPaintToken,
        brushParams = inkPreview.brushParams,
        paintToken = inkPreview.paintToken,
        onBack = onBack,
    )
}

@Composable
private fun RecitersSheet(
    viewModel: com.beautifulquran.ui.settings.SettingsViewModel,
    showing: Boolean,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    val reciters by viewModel.reciters.collectAsStateWithLifecycle()
    val surahs by viewModel.surahs.collectAsStateWithLifecycle()
    RecitersPage(
        reciters = reciters,
        surahs = surahs,
        selectedReciterId = settings.reciterId,
        favoriteReciterIds = settings.favoriteReciterIds,
        onSelect = viewModel::selectReciter,
        onToggleFavorite = viewModel::toggleFavorite,
        showing = showing,
        onBack = onBack,
    )
}

@Composable
private fun CustomizeSheet(
    viewModel: com.beautifulquran.ui.settings.SettingsViewModel,
    inkPreview: SettingsInkPreviewState,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    // The developer nuqta lab reaches Customize's choice rows too.
    CompositionLocalProvider(LocalNuqtaParams provides inkPreview.nuqtaParams) {
        CustomizeScreen(
            settings = settings,
            brushParams = inkPreview.brushParams,
            paintToken = inkPreview.paintToken,
            checkParams = inkPreview.checkParams,
            checkPaintToken = inkPreview.checkPaintToken,
            onBack = onBack,
            onUpdate = { transform -> viewModel.settings.update(transform) },
        )
    }
}

@Composable
private fun AcknowledgementsSheet(onBack: () -> Unit) {
    AcknowledgementsPage(onBack = onBack)
}

private enum class PaperLayer {
    Bookmarks,
    Settings,
    Ayah,
    Cover,
    Detail,
}

@Composable
private fun PaperPage(
    layer: PaperLayer,
    stackPosition: () -> Float,
    settingsLayer: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .paperLayerTransform(layer, stackPosition, settingsLayer),
    ) {
        Box(Modifier.fillMaxSize().cachedWhileMoving(layer, stackPosition, settingsLayer)) {
            content()
        }
        // The cast is its own layer beside the sheet's content. Drawn on the
        // sheet itself, its read of the live position re-recorded every word
        // and ornament on the page for each frame of a turn.
        if (layer != PaperLayer.Detail) {
            Box(Modifier.matchParentSize().paperDropShadow(layer, stackPosition, settingsLayer))
        }
    }
}

private fun Modifier.paperLayerTransform(
    layer: PaperLayer,
    stackPosition: () -> Float,
    settingsLayer: Int,
): Modifier = graphicsLayer {
    val position = stackPosition()
    val width = size.width
    cameraDistance = 18f * density
    when (layer) {
        PaperLayer.Bookmarks -> {
            val reveal = (-position).coerceIn(0f, 1f)
            // A genuine top sheet entering from the left. At Chapters it is
            // parked wholly beyond the edge; pulling right lays it over Home.
            translationX = -(width + STACK_OFFSCREEN_OVERSCAN_DP * density) *
                (1f - reveal)
            rotationY = -4f * (1f - reveal)
            shadowElevation = 22f * reveal
            alpha = if (position <= 0f) 1f else 0f
        }
        PaperLayer.Cover -> {
            val forwardTurn = position.coerceIn(0f, 1f)
            translationX = -(width + STACK_OFFSCREEN_OVERSCAN_DP * density) * forwardTurn
            rotationY = -5f * forwardTurn
            shadowElevation = 22f * (1f - forwardTurn)
        }
        PaperLayer.Ayah -> {
            val reveal = position.coerceIn(0f, 1f)
            val turn = (position - 1f).coerceIn(0f, 1f)
            // Overscan past full width so rotationY foreshortening cannot leave
            // the ayah rail peeking over Settings once this sheet has turned.
            translationX = width * 0.055f * (1f - reveal) -
                (width + STACK_OFFSCREEN_OVERSCAN_DP * density) * turn
            scaleX = 0.985f + 0.015f * reveal
            scaleY = 0.985f + 0.015f * reveal
            rotationY = -4f * turn
            shadowElevation = 18f * (1f - turn)
        }
        PaperLayer.Settings -> {
            // Under the sheets above, no lateral shift — until a detail sheet
            // (Customize, Downloads) is asked for: then Settings itself turns
            // away like the Cover does, revealing the detail page beneath it.
            val reveal = (position / settingsLayer.toFloat()).coerceIn(0f, 1f)
            val turn = (position - settingsLayer.toFloat()).coerceIn(0f, 1f)
            translationX = -(width + STACK_OFFSCREEN_OVERSCAN_DP * density) * turn
            rotationY = -4f * turn
            shadowElevation = 18f * (1f - turn)
            scaleX = 0.985f + 0.015f * reveal
            scaleY = 0.985f + 0.015f * reveal
        }
        PaperLayer.Detail -> {
            // The detail sheet is revealed from under Settings as Settings
            // turns away — the same underneath-page the reader is to the
            // cover. It sits a touch small and shifted right at rest-past,
            // settling up into place as the turn completes.
            val reveal = (position - settingsLayer.toFloat()).coerceIn(0f, 1f)
            translationX = width * 0.055f * (1f - reveal)
            scaleX = 0.985f + 0.015f * reveal
            scaleY = 0.985f + 0.015f * reveal
        }
    }
}

/**
 * While a sheet moves — swinging away on its hinge, or settling up from
 * beneath the sheet that swings — its content is drawn flat into a texture
 * and only that texture is tilted or scaled, instead of every word and
 * ornament on it being redrawn through the moving transform on each frame.
 *
 * Why: drawing through the turn's `rotationY` is a different GPU program for
 * every kind of draw on the sheet (text, rects, path atlas, meshes, bitmaps),
 * none of which the flat sheet at rest ever needed, and every scale the sheet
 * beneath passes through re-rasterises each glyph on it. A release trace of a
 * cold launch (emulator, 2026-11-07) put ~90 ms of shader compiles and ~50 ms
 * of glyph uploads into the first frame of the first chapter open — Chapters
 * swinging away over the reader rising beneath — on top of a glyph upload in
 * most frames of every turn. A later open in the same process found the
 * programs warm and ran smooth. Flat into a texture, a sheet reuses what
 * drawing it at rest already compiled and rasterised, and each frame of a
 * turn is one quad per sheet until something on that sheet changes.
 *
 * Only the content is cached. The sheet's own layer keeps its transform and
 * shadow, and the cast beside it ([paperDropShadow]) spills past the sheet's
 * edge, where an offscreen layer on the sheet itself would clip it. At rest,
 * parked fully turned away, or lying under a sheet that is not moving, the
 * content draws directly as before. Mirrors [paperLayerTransform].
 */
private fun Modifier.cachedWhileMoving(
    layer: PaperLayer,
    stackPosition: () -> Float,
    settingsLayer: Int,
): Modifier = graphicsLayer {
    val p = stackPosition()
    val s = settingsLayer.toFloat()
    fun within(from: Float, to: Float) = p > from && p < to
    val moving = when (layer) {
        PaperLayer.Bookmarks -> within(-1f, 0f)
        PaperLayer.Cover -> within(0f, 1f)
        // Rises from under Chapters, then swings away to Settings.
        PaperLayer.Ayah -> within(0f, 1f) || within(1f, 2f)
        // Rises from under whichever sheet lies directly on it, then swings
        // away to a detail sheet.
        PaperLayer.Settings -> within(s - 1f, s) || within(s, s + 1f)
        PaperLayer.Detail -> within(s, s + 1f)
    }
    compositingStrategy = if (moving) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}

// An unplayed bar is a strip of the reader sheet and shares its reveal.
// After playback it stays fixed over Home; Settings still takes it away with
// the reader. Both transforms pivot on the sheet's centre, not the bar's.
private fun Modifier.pinnedBarRidesReader(
    stackPosition: () -> Float,
    coverSession: Boolean,
    stackHeightPx: () -> Int,
): Modifier = graphicsLayer {
    val position = stackPosition()
    val reveal = pinnedBarReveal(position, coverSession)
    val turn = pinnedBarTurn(position)
    val sheetHeight = stackHeightPx()
    // The bar sits on the sheet's foot: its top is sheetHeight - barHeight.
    transformOrigin = TransformOrigin(
        pivotFractionX = 0.5f,
        pivotFractionY = if (size.height > 0f) 1f - sheetHeight / (2f * size.height) else 0.5f,
    )
    cameraDistance = 18f * density
    translationX = size.width * 0.055f * (1f - reveal) -
        (size.width + STACK_OFFSCREEN_OVERSCAN_DP * density) * turn
    scaleX = 0.985f + 0.015f * reveal
    scaleY = scaleX
    rotationY = -4f * turn
}

// A lifted sheet casts a soft shadow onto the page beneath it, spilling just
// past its leading edge rather than darkening the sheet's own edge. The cast
// is strongest mid-swipe and fades to nothing once either sheet settles.
private fun Modifier.paperDropShadow(
    layer: PaperLayer,
    stackPosition: () -> Float,
    settingsLayer: Int,
): Modifier = graphicsLayer {
    val position = stackPosition()
    val turning = when (layer) {
        PaperLayer.Bookmarks -> (-position).coerceIn(0f, 1f)
        PaperLayer.Cover -> position.coerceIn(0f, 1f)
        PaperLayer.Ayah -> (position - 1f).coerceIn(0f, 1f)
        // Settings casts onto the detail sheet while it turns away to it.
        PaperLayer.Settings -> (position - settingsLayer.toFloat()).coerceIn(0f, 1f)
        PaperLayer.Detail -> 0f
    }
    val depth = (4f * turning * (1f - turning)).coerceIn(0f, 1f)
    // The cast is recorded once at full strength; the turn only changes how
    // much of it shows. One rectangle, so alpha goes on the draw itself and
    // the spill past the sheet's edge needs no offscreen buffer to clip it.
    alpha = if (depth > 0.01f) depth else 0f
    compositingStrategy = CompositingStrategy.ModulateAlpha
}.drawWithCache {
    val shadowWidth = 24.dp.toPx()
    val cast = Brush.horizontalGradient(
        colors = oneSpace(listOf(
            ComposeColor.Black.copy(alpha = 0.26f),
            ComposeColor.Black.copy(alpha = 0.09f),
            ComposeColor.Transparent,
        )),
        startX = size.width,
        endX = size.width + shadowWidth,
    )
    onDrawBehind {
        drawRect(
            brush = cast,
            topLeft = Offset(size.width, 0f),
            size = Size(shadowWidth, size.height),
        )
    }
}

/**
 * When the screen was last touched — read by background work that must only run
 * while nobody is using the app (the reader rehearsal). Plain fields, not
 * Compose state: written on every pointer event, read only by polling, so it
 * never recomposes anything.
 */
private class TouchQuiet {
    @Volatile var pressed: Boolean = false
    @Volatile var lastEventNanos: Long = System.nanoTime()

    /** Nothing down, and no pointer event for [millis] (a fling has time to end). */
    fun quietFor(millis: Long): Boolean =
        !pressed && System.nanoTime() - lastEventNanos >= millis * 1_000_000L
}

/** Notes every pointer event for [quiet]; consumes nothing, so no gesture changes. */
private fun Modifier.watchTouches(quiet: TouchQuiet): Modifier = pointerInput(quiet) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            quiet.pressed = event.changes.any { it.pressed }
            quiet.lastEventNanos = System.nanoTime()
        }
    }
}

private fun Modifier.paperStackDrag(
    gestureKey: Any,
    position: () -> Float,
    minLayer: () -> Int,
    maxLayer: () -> Int,
    pull: (startLayer: Int, pulledPages: Float) -> StackPull,
    gesturesBlocked: () -> Boolean,
    onDragStart: () -> Unit,
    onDrag: (deltaPages: Float) -> Unit,
    onSettle: (targetLayer: Int) -> Unit,
): Modifier = pointerInput(gestureKey) {
    awaitEachGesture {
        val down = awaitFirstDown(
            requireUnconsumed = false,
            pass = PointerEventPass.Main,
        )
        if (gesturesBlocked()) {
            do {
                val event = awaitPointerEvent(PointerEventPass.Main)
            } while (event.changes.any { it.pressed })
            return@awaitEachGesture
        }
        val velocityTracker = VelocityTracker()
        val touchSlop = viewConfiguration.touchSlop
        val width = size.width.toFloat().coerceAtLeast(1f)
        val pullResistance = maxOf(
            touchSlop,
            minOf(STACK_PAGE_PULL_RESISTANCE_DP.dp.toPx(), width * 0.04f),
        )
        var horizontalDrag = false
        var axisDecided = false
        var startLayer = position().roundToInt()
        var totalDx = 0f
        var totalDy = 0f
        var dragInterrupted = false
        velocityTracker.addPosition(down.uptimeMillis, down.position)

        while (true) {
            if (gesturesBlocked()) break
            // Watch the Main pass so child controls get first claim. This keeps
            // controls such as the text-size slider from becoming page swipes.
            // The sheet only claims a gesture after a clear horizontal pull.
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val pressedPointers = event.changes.count { it.pressed }
            if (stackDragInterrupted(pressedPointers, change.isConsumed)) {
                dragInterrupted = horizontalDrag
                break
            }
            val delta = change.positionChange()
            totalDx += delta.x
            totalDy += delta.y
            velocityTracker.addPosition(change.uptimeMillis, change.position)

            if (!horizontalDrag) {
                if (!axisDecided) {
                    // Decide the axis at touch-slop scale — the same distance
                    // at which child scrollables lock — so the dominant
                    // direction wins a diagonal. Waiting longer means the
                    // reader's vertical scroll claims nearly every swipe.
                    if (maxOf(abs(totalDx), abs(totalDy)) > touchSlop) {
                        axisDecided = true
                        if (abs(totalDx) > abs(totalDy) * 1.1f) {
                            horizontalDrag = true
                            startLayer = position().roundToInt()
                            onDragStart()
                        }
                    }
                } else {
                    // A gesture that opened vertical over a static area can
                    // still become a page turn on a clear horizontal pull.
                    val mostlyHorizontal = abs(totalDx) > abs(totalDy) * 1.35f
                    if (abs(totalDx) > pullResistance && mostlyHorizontal) {
                        horizontalDrag = true
                        startLayer = position().roundToInt()
                        onDragStart()
                    }
                }
            }

            if (horizontalDrag) {
                val pulledPages = -resistedSwipeDistance(totalDx, pullResistance) / width
                onDrag(pull(startLayer, pulledPages).sheetTravel(pulledPages))
                change.consume()
            }

            if (!change.pressed) break
        }

        if (horizontalDrag) {
            if (dragInterrupted) {
                onSettle(startLayer)
                return@awaitEachGesture
            }
            val pulledPages = -resistedSwipeDistance(totalDx, pullResistance) / width
            val sheetPull = pull(startLayer, pulledPages)
            val velocityPages = -velocityTracker.calculateVelocity().x / width
            val turnDirection = sheetPull.turnDirection(pulledPages, velocityPages)
            // Clamp the fling to one layer per gesture so a hard swipe settles on the
            // adjacent page rather than overshooting past it.
            val lower = (startLayer - 1).coerceAtLeast(minLayer())
            val upper = (startLayer + 1).coerceAtMost(maxLayer())
            onSettle((startLayer + turnDirection).coerceIn(lower, upper))
        }
    }
}

/** A second contact or a child claim turns an in-flight page pull into a cancellation. */
internal fun stackDragInterrupted(pressedPointers: Int, primaryConsumed: Boolean): Boolean =
    pressedPointers > 1 || primaryConsumed

private fun resistedSwipeDistance(distance: Float, resistance: Float): Float = when {
    distance > resistance -> distance - resistance
    distance < -resistance -> distance + resistance
    else -> 0f
}

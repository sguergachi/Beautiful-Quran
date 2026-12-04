package com.beautifulquran.ui.settings

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import com.beautifulquran.ui.theme.rememberMirroredSliderState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beautifulquran.BuildConfig
import com.beautifulquran.QuranApp
import com.beautifulquran.R
import com.beautifulquran.data.BookTypeface
import com.beautifulquran.data.ScrollArabicFace
import com.beautifulquran.data.BrushCircleStyle
import com.beautifulquran.data.MushafBannerStyle
import com.beautifulquran.data.RuntimeCachePhase
import com.beautifulquran.data.RuntimeMushafCache
import com.beautifulquran.data.RuntimeTimingCache
import com.beautifulquran.data.Settings
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.playback.RecitationCache
import com.beautifulquran.playback.RecitationUsage
import com.beautifulquran.playback.formatUsage
import com.beautifulquran.ui.theme.forCaps
import com.beautifulquran.ui.theme.AlphaTag
import com.beautifulquran.ui.theme.BrushCheckParams
import com.beautifulquran.ui.theme.BrushCircleParams
import com.beautifulquran.ui.theme.DisclosureChevron
import com.beautifulquran.ui.theme.InkCheck
import com.beautifulquran.ui.theme.InkNuqta
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.ui.theme.SHIPPED_NUQTA_REVISION
import com.beautifulquran.ui.theme.ShippedNuqtaParams
import com.beautifulquran.ui.theme.SHIPPED_BRUSH_REVISION
import com.beautifulquran.ui.theme.SHIPPED_CHECK_REVISION
import com.beautifulquran.ui.theme.brushCircleParams
import com.beautifulquran.ui.theme.inkBrushCheckPath
import com.beautifulquran.ui.theme.inkBrushCirclePath
import com.beautifulquran.ui.theme.paperSelectHaptic
import com.beautifulquran.ui.theme.paperToggleHaptic
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.shippedCheckParams
import com.beautifulquran.ui.theme.themePreviewAccents
import com.beautifulquran.ui.theme.themePreviewColors
import com.beautifulquran.ui.theme.verticalFadingEdges
import com.beautifulquran.ui.theme.typeScale
import kotlin.math.roundToInt
import com.beautifulquran.ui.theme.QuranTheme

// Text size runs the same discrete stops the reader honours: 0.8× … 1.6×.
private const val FONT_SCALE_MIN = 0.8f
private const val FONT_SCALE_MAX = 1.6f
private const val FONT_SCALE_STOPS = 8 // intervals; nine tappable stops
private val FONT_SCALE_STEP = (FONT_SCALE_MAX - FONT_SCALE_MIN) / FONT_SCALE_STOPS
private val PINCH_SCALE_THRESHOLD = FONT_SCALE_STEP * 0.6f

internal enum class SettingsDetail { PLAYBACK, RECITERS, CUSTOMIZE, DOWNLOADS, COMPONENT_KIT, ACKNOWLEDGEMENTS }

/** Session-only brush lab state shared by Settings and its Customize leaf. */
internal class SettingsInkPreviewState(initialStyle: BrushCircleStyle) {
    var brushParams by mutableStateOf(brushCircleParams(initialStyle))
    var checkParams by mutableStateOf(shippedCheckParams())
    var paintToken by mutableIntStateOf(0)
    var checkPaintToken by mutableIntStateOf(0)
    var nuqtaParams by mutableStateOf(ShippedNuqtaParams)
}

/**
 * Snap [scale] to the nearest stop, then move [deltaStops] (±1 for the A glyphs).
 * Clamped to [FONT_SCALE_MIN]…[FONT_SCALE_MAX].
 */
internal fun nudgeFontScale(scale: Float, deltaStops: Int): Float {
    val current = ((scale - FONT_SCALE_MIN) / FONT_SCALE_STEP)
        .roundToInt()
        .coerceIn(0, FONT_SCALE_STOPS)
    val next = (current + deltaStops).coerceIn(0, FONT_SCALE_STOPS)
    return FONT_SCALE_MIN + next * FONT_SCALE_STEP
}

/** Maps a relative pinch to Customize stops with a quiet deadband around each boundary. */
internal fun pinchFontScale(openingScale: Float, zoom: Float, acceptedScale: Float): Float {
    if (!zoom.isFinite() || zoom <= 0f) return acceptedScale
    val pinchedScale = openingScale * zoom
    var next = acceptedScale
    while (pinchedScale >= next + PINCH_SCALE_THRESHOLD && next < FONT_SCALE_MAX) {
        next = nudgeFontScale(next, 1)
    }
    while (pinchedScale <= next - PINCH_SCALE_THRESHOLD && next > FONT_SCALE_MIN) {
        next = nudgeFontScale(next, -1)
    }
    return next
}

/** Settings as its own sheet of paper — a full page, nothing floating, no
 * cards, no dividers. Hierarchy is spacing, size, and ink alone (docs/DESIGN.md). */
@Composable
internal fun SettingsScreen(
    viewModel: SettingsViewModel,
    inkPreview: SettingsInkPreviewState,
    onBack: () -> Unit,
    onOpenReciters: () -> Unit = {},
    onOpenPlayback: () -> Unit = {},
    onOpenCustomize: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenAcknowledgements: () -> Unit = {},
    onOpenComponentKit: () -> Unit = {},
    onOpenTimingsLab: () -> Unit = {},
    onOpenTarjiLab: () -> Unit = {},
    onOpenOrnamentsLab: () -> Unit = {},
    onLogExport: () -> Unit = {},
    onShareLogExport: () -> Unit = {},
    downloadsRefreshKey: Int = 0,
) {
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    val reciters by viewModel.reciters.collectAsStateWithLifecycle()
    val favoriteReciters = reciters.filter { it.id in settings.favoriteReciterIds }
    val context = LocalContext.current
    var usage by remember { mutableStateOf<RecitationUsage?>(null) }
    LaunchedEffect(downloadsRefreshKey) {
        usage = withContext(Dispatchers.IO) {
            RecitationCache.usage(context)
        }
    }

    var developerTapCount by remember { mutableStateOf(0) }
    val checkParams = inkPreview.checkParams
    val checkPaintToken = inkPreview.checkPaintToken
    // Only reseed when the preset or shipped BASE revision actually changes —
    // never wipe a live paste / slider edit on unrelated recomposition.
    // Ship bumps always load baseline (not Hairline's bodyAmp 0.12, etc.).
    var lastBrushStyle by remember { mutableStateOf(settings.brushCircleStyle) }
    var lastShipRev by remember { mutableIntStateOf(SHIPPED_BRUSH_REVISION) }
    var lastCheckShipRev by remember { mutableIntStateOf(SHIPPED_CHECK_REVISION) }
    var lastNuqtaShipRev by remember { mutableIntStateOf(SHIPPED_NUQTA_REVISION) }

    LaunchedEffect(settings.brushCircleStyle, SHIPPED_BRUSH_REVISION) {
        val styleChanged = lastBrushStyle != settings.brushCircleStyle
        val shipChanged = lastShipRev != SHIPPED_BRUSH_REVISION
        lastBrushStyle = settings.brushCircleStyle
        lastShipRev = SHIPPED_BRUSH_REVISION
        if (shipChanged) {
            if (settings.brushCircleStyle != BrushCircleStyle.BASELINE) {
                viewModel.settings.update { it.copy(brushCircleStyle = BrushCircleStyle.BASELINE) }
            }
            lastBrushStyle = BrushCircleStyle.BASELINE
            inkPreview.brushParams = brushCircleParams(BrushCircleStyle.BASELINE)
            inkPreview.paintToken++
        } else if (styleChanged) {
            inkPreview.brushParams = brushCircleParams(settings.brushCircleStyle)
            inkPreview.paintToken++
        }
    }

    LaunchedEffect(SHIPPED_CHECK_REVISION) {
        if (lastCheckShipRev == SHIPPED_CHECK_REVISION) return@LaunchedEffect
        lastCheckShipRev = SHIPPED_CHECK_REVISION
        inkPreview.checkParams = shippedCheckParams()
        inkPreview.checkPaintToken++
    }

    LaunchedEffect(SHIPPED_NUQTA_REVISION) {
        if (lastNuqtaShipRev == SHIPPED_NUQTA_REVISION) return@LaunchedEffect
        lastNuqtaShipRev = SHIPPED_NUQTA_REVISION
        inkPreview.nuqtaParams = ShippedNuqtaParams
    }

    if (developerTapCount > 0) {
        LaunchedEffect(developerTapCount) {
            delay(1500L)
            developerTapCount = 0
        }
    }

    CompositionLocalProvider(LocalNuqtaParams provides inkPreview.nuqtaParams) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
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
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
        ) {
            // Match the top dissolve so the chevron/title sit clear at rest.
            Spacer(Modifier.height(20.dp))
            BackChevron(onBack)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(36.dp))

            SectionLabel("Reciter")
            Spacer(Modifier.height(10.dp))
            favoriteReciters.forEach { reciter ->
                ReciterChoiceRow(
                    reciter = reciter,
                    selected = reciter.id == settings.reciterId,
                    onSelect = { viewModel.selectReciter(reciter) },
                )
            }
            if (favoriteReciters.isEmpty()) {
                Caption("No favorites yet — keep them from the full list.")
            }
            ShowAllRecitersLink(total = reciters.size, onClick = onOpenReciters)

            // The reciter section stands apart from the page rows by the same
            // visible air as the colophon below Acknowledgements (76 dp ink to
            // ink on screen), so the sheet has one large break, used twice.
            Spacer(Modifier.height(48.dp))
            NavigateRow(
                label = "Playback",
                note = playbackSummary(
                    autoplayNextChapter = settings.autoplayNextChapter,
                    verseGapSeconds = settings.verseGapSeconds,
                ),
                onClick = { onOpenPlayback() },
            )

            Spacer(Modifier.height(20.dp))
            NavigateRow(
                label = "Customize",
                note = customizeSummary(settings),
                onClick = { onOpenCustomize() },
            )

            Spacer(Modifier.height(20.dp))
            NavigateRow(
                label = "Download manager",
                note = usage?.let(::formatUsage) ?: "…",
                onClick = { onOpenDownloads() },
            )

            Spacer(Modifier.height(20.dp))
            NavigateRow(
                label = "Acknowledgements",
                note = "Quran text, timings, audio, typeface",
                onClick = { onOpenAcknowledgements() },
            )

            if (settings.developerModeEnabled) {
                Spacer(Modifier.height(44.dp))
                DeveloperSection(
                    viewModel = viewModel,
                    settings = settings,
                    checkParams = checkParams,
                    checkPaintToken = checkPaintToken,
                    onOpenComponentKit = onOpenComponentKit,
                    onOpenTimingsLab = onOpenTimingsLab,
                    onOpenTarjiLab = onOpenTarjiLab,
                    onOpenOrnamentsLab = onOpenOrnamentsLab,
                    onLogExport = onLogExport,
                    onShareLogExport = onShareLogExport,
                )
            }

            Spacer(Modifier.height(56.dp))
            Colophon(
                developerModeEnabled = settings.developerModeEnabled,
                onLogoClick = {
                    developerTapCount++
                    if (developerTapCount >= 3) {
                        viewModel.settings.update {
                            it.copy(developerModeEnabled = !it.developerModeEnabled)
                        }
                        developerTapCount = 0
                    }
                },
                onLogoLongClick = {
                    if (settings.developerModeEnabled) onOpenTimingsLab()
                },
            )

            Spacer(Modifier.height(48.dp))
        }
    }
    }
}

/** Testing tools for development builds; controls here may change or vanish. */
@Composable
private fun DeveloperSection(
    viewModel: SettingsViewModel,
    settings: Settings,
    checkParams: BrushCheckParams,
    checkPaintToken: Int,
    onOpenComponentKit: () -> Unit,
    onOpenTimingsLab: () -> Unit,
    onOpenTarjiLab: () -> Unit,
    onOpenOrnamentsLab: () -> Unit,
    onLogExport: () -> Unit,
    onShareLogExport: () -> Unit,
) {
    val context = LocalContext.current
    val logExport by com.beautifulquran.LogExport.state.collectAsStateWithLifecycle()
    var educationRearmed by remember { mutableStateOf(false) }

    SectionLabel("Developer")
    Spacer(Modifier.height(4.dp))
    Caption("Tools for testing work in progress.")

    if (Build.VERSION.SDK_INT >= 33) {
        Spacer(Modifier.height(20.dp))
        Text(
            "Paper ink study",
            Modifier.fillMaxWidth().quietClickable {
                context.startActivity(android.content.Intent(context, com.beautifulquran.ui.reader.PaperInkStudyActivity::class.java))
            }.padding(vertical = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
        )
        Caption("Al-Fatihah 1:1–3 with a repeat. Compare inside-out and bottom-up ink filling.")
    }

    Section("English type")
    BookTypeface.entries.forEach { face ->
        SelectRow(
            label = face.label,
            selected = settings.bookTypeface == face,
            onClick = { viewModel.settings.update { it.copy(bookTypeface = face) } },
        )
    }
    Caption("Readers get Junicode, set to Garamond's size, measure and colour. The earlier EB Garamond stays for comparison.")

    Section("Scroll Arabic")
    ScrollArabicFace.entries.forEach { face ->
        SelectRow(
            label = face.label,
            selected = settings.scrollArabicFace == face,
            onClick = { viewModel.settings.update { it.copy(scrollArabicFace = face) } },
        )
    }
    Caption("Readers get Hafs. The others are set to Hafs's letter height; verse marks stay in Hafs, and Mushaf leaves keep their own faces.")

    Section("Chapter banner")
    MushafBannerStyle.entries.forEach { style ->
        SelectRow(
            label = style.label,
            selected = settings.mushafBannerStyle == style,
            onClick = { viewModel.settings.update { it.copy(mushafBannerStyle = style) } },
        )
    }
    Caption("Shared by Arabic and English Mushaf.")

    Spacer(Modifier.height(20.dp))
    val app = context.applicationContext as QuranApp
    MushafRuntimeCacheStatus(app.runtimeMushaf, app.runtimeTimings)

    Spacer(Modifier.height(20.dp))
    ToggleRow(
        label = "Frame rate overlay",
        checked = settings.fpsOverlayEnabled,
        onChange = { enabled -> viewModel.settings.update { it.copy(fpsOverlayEnabled = enabled) } },
        checkParams = checkParams,
        checkPaintToken = checkPaintToken,
    )
    Caption("Frames per second the app presents, the panel's rate, and frames that missed it, in the top corner.")

    Spacer(Modifier.height(20.dp))
    ToggleRow(
        label = "120 Hz ink",
        checked = settings.highFrameRateInk,
        onChange = { enabled -> viewModel.settings.update { it.copy(highFrameRateInk = enabled) } },
        checkParams = checkParams,
        checkPaintToken = checkPaintToken,
    )
    Caption("On asks the panel for its top rate while the scrolling reader follows the voice. Off asks for the normal rate, so the overlay shows the difference.")

    Spacer(Modifier.height(20.dp))
    ToggleRow(
        label = "Smooth ink clock",
        checked = settings.smoothInkClock,
        onChange = { enabled -> viewModel.settings.update { it.copy(smoothInkClock = enabled) } },
        checkParams = checkParams,
        checkPaintToken = checkPaintToken,
    )
    Caption("On absorbs small audio-clock corrections by running the ink a little fast or slow. Off snaps to every poll, which can hold then jump.")

    Spacer(Modifier.height(20.dp))
    ToggleRow(
        label = "Contextual feature guides",
        checked = settings.educationGuidesEnabled,
        onChange = { enabled ->
            if (enabled) {
                viewModel.settings.rearmEducation()
                educationRearmed = true
            } else {
                educationRearmed = false
            }
            viewModel.settings.update { it.copy(educationGuidesEnabled = enabled) }
        },
        checkParams = checkParams,
        checkPaintToken = checkPaintToken,
    )
    Caption("Off by default. Guides appear only after their matching gesture.")

    Spacer(Modifier.height(12.dp))
    Text(
        text = "Replay feature guides",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable {
                viewModel.settings.rearmEducation()
                viewModel.settings.update { it.copy(educationGuidesEnabled = true) }
                educationRearmed = true
            }
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary,
    )
    Caption(
        if (educationRearmed) {
            "Ready — open a chapter or add a new bookmark."
        } else {
            "Rearms each lesson for its next matching moment."
        },
    )

    Spacer(Modifier.height(20.dp))
    Text(
        text = when {
            logExport.recording -> "Stop and share log"
            logExport.preparing -> "Preparing log…"
            else -> "Log export"
        },
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(enabled = !logExport.preparing, onClick = onLogExport)
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary,
    )
    Caption(
        logExport.error ?: when {
            logExport.recording -> "Recording. Return to the reader, reproduce the issue, then stop and share here."
            logExport.preparing -> "Preparing your playback and highlighting log."
            else -> "Record playback and highlighting, then share the log. Stops automatically after three minutes."
        },
    )
    if (logExport.hasLog && !logExport.recording && !logExport.preparing) {
        Text(
            text = "Share latest log",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth().quietClickable(onClick = onShareLogExport).padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.primary,
        )
    }
    // A crash restarts the app, so its trace is the only evidence left.
    if (remember(context) { com.beautifulquran.CrashTrace.hasTrace(context) }) {
        Text(
            text = "Share last crash",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable { com.beautifulquran.CrashTrace.share(context) }
                .padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        Caption("The app stopped unexpectedly. Share what killed it.")
    }

    Spacer(Modifier.height(20.dp))
    Text(
        text = "Timings Lab",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onOpenTimingsLab)
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary,
    )
    Caption("Edit word-level timing marks; also opens from a word long-press.")

    Spacer(Modifier.height(20.dp))
    Text(
        text = "Tarjīʿ Lab",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onOpenTarjiLab)
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary,
    )
    Caption(
        "Capture a word, see its waveform and tarjīʿ sine on a loop, and tune " +
            "the detector. Also opens from a word long-press.",
    )

    Spacer(Modifier.height(20.dp))
    Text(
        text = "Ornaments Lab",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onOpenOrnamentsLab)
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary,
    )
    Caption("Explore, design, and save seeds for the procedural star-and-cross ornament generator.")

    Spacer(Modifier.height(20.dp))
    Text(
        text = "Component kit",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onOpenComponentKit)
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary,
    )
    Caption("Tune the nuqta, ink check and brush circle live, one component per page.")
}

// ── Header / footer ────────────────────────────────────────────────────────

@Composable
internal fun BackChevron(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .quietClickable(onClick = onBack),
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            tint = QuranTheme.ink.body,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** The book's colophon: the app's own mark at the foot of the sheet. The
 * quiet triple-tap on the mark toggles developer mode. */
@Composable
private fun Colophon(
    developerModeEnabled: Boolean,
    onLogoClick: () -> Unit,
    onLogoLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .size(48.dp)
                .quietClickable(onClick = onLogoClick, onLongClick = onLogoLongClick),
        )
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = QuranTheme.ink.strong,
            )
            AlphaTag()
        }
        Text(
            text = buildString {
                append("Version ${BuildConfig.VERSION_NAME}")
                if (developerModeEnabled) append(" · developer mode")
            },
            style = MaterialTheme.typography.labelSmall,
            color = QuranTheme.ink.quiet,
        )
    }
}

// ── Selection vocabulary ───────────────────────────────────────────────────

/** Under the favourites: a link, not another option. Sans labelLarge (Home
 * search's "Show N more" voice) started in the names' column, so it belongs to
 * the list without posing as a voice. Quiet ink with the page rows' green
 * chevron right after the words: green text would compete with the selected
 * voice's nuqta, the one thing in this section that should hold the eye. */
@Composable
internal fun ShowAllRecitersLink(total: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(
                start = LocalNuqtaParams.current.sizeDp.dp + 16.dp,
                top = 12.dp,
                bottom = 12.dp,
            ),
    ) {
        Text(
            text = "Show all $total reciters",
            style = MaterialTheme.typography.labelLarge,
            color = QuranTheme.ink.muted,
        )
        DisclosureChevron(expanded = false)
    }
}

/** Opens a sub-page on this same sheet — label, quiet summary, chevron. */
@Composable
private fun NavigateRow(
    label: String,
    note: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = QuranTheme.ink.muted,
            )
        }
        DisclosureChevron(expanded = false)
    }
}

/** A single-choice row: a calligraphic nuqta leads the label, ink strength
 * carries the selection, and an optional trailing ornament (theme swatches)
 * sits at the edge. No radio, no ripple. */
@Composable
internal fun SelectRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    note: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val view = LocalView.current
    val textAlpha by animateFloatAsState(if (selected) 1f else 0.55f, label = "selectInk")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable {
                if (!selected) view.paperSelectHaptic()
                onClick()
            }
            .padding(vertical = 8.dp),
    ) {
        InkNuqta(selected = selected)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
            )
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = QuranTheme.ink.quiet,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.size(12.dp))
            trailing()
        }
    }
}

/** On/off row: the label carries the weight; a green tick inks itself in at the
 * trailing edge when on, and settles to a faint empty ring when off. */
@Composable
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    checkParams: BrushCheckParams = shippedCheckParams(),
    checkPaintToken: Int = 0,
) {
    val view = LocalView.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable {
                val next = !checked
                view.paperToggleHaptic(turningOn = next)
                onChange(next)
            }
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        InkCheck(checked = checked, params = checkParams, paintToken = checkPaintToken)
    }
}




@Composable
internal fun CheckLabSliders(
    params: BrushCheckParams,
    onChange: (BrushCheckParams) -> Unit,
) {
    data class Spec(
        val label: String,
        val value: Float,
        val range: ClosedFloatingPointRange<Float>,
        val integer: Boolean = false,
        val formatValue: ((Float) -> String)? = null,
        val set: (Float) -> BrushCheckParams,
    )
    val specs = listOf(
        Spec("Stem X", params.p0x, 0.05f..0.45f, formatValue = { "%.2f".format(it) }) {
            params.copy(p0x = it)
        },
        Spec("Stem Y", params.p0y, 0.2f..0.8f, formatValue = { "%.2f".format(it) }) {
            params.copy(p0y = it)
        },
        Spec("Valley X", params.p1x, 0.2f..0.6f, formatValue = { "%.2f".format(it) }) {
            params.copy(p1x = it)
        },
        Spec("Valley Y", params.p1y, 0.5f..0.95f, formatValue = { "%.2f".format(it) }) {
            params.copy(p1y = it)
        },
        Spec("Tip X", params.p2x, 0.55f..0.98f, formatValue = { "%.2f".format(it) }) {
            params.copy(p2x = it)
        },
        Spec("Tip Y", params.p2y, 0.05f..0.5f, formatValue = { "%.2f".format(it) }) {
            params.copy(p2y = it)
        },
        Spec("Size", params.sizeDp, 14f..36f, integer = true) {
            params.copy(sizeDp = it)
        },
        Spec("Stroke half", params.peakHalfDp, 0.6f..4.5f, formatValue = { "%.2f".format(it) }) {
            params.copy(peakHalfDp = it)
        },
        Spec("Nib bias", params.nibBias, 0f..0.8f, formatValue = { "%.2f".format(it) }) {
            params.copy(nibBias = it)
        },
        Spec("Attack", params.attack, 0.02f..0.4f, formatValue = { "%.3f".format(it) }) {
            params.copy(attack = it)
        },
        Spec("Release start", params.releaseStart, 0.4f..0.98f, formatValue = { "%.2f".format(it) }) {
            params.copy(releaseStart = it)
        },
        Spec(
            "Body amp",
            params.bodyAmp,
            0f..0.6f,
            formatValue = { "%.2f".format(it).trimEnd('0').trimEnd('.') },
        ) {
            params.copy(bodyAmp = it)
        },
        Spec("Body freq", params.bodyFreq, 0.5f..12f, formatValue = { "%.1f".format(it) }) {
            params.copy(bodyFreq = it)
        },
        Spec("Paint ms", params.paintMs.toFloat(), 200f..1200f, integer = true) {
            params.copy(paintMs = it.roundToInt())
        },
        Spec(
            "Alpha",
            params.alpha,
            0.3f..1f,
            formatValue = { "%.2f".format(it).trimEnd('0').trimEnd('.') },
        ) {
            params.copy(alpha = it)
        },
    )
    specs.forEach { spec ->
        BrushTuningSlider(
            label = spec.label,
            value = spec.value,
            range = spec.range,
            integer = spec.integer,
            formatValue = spec.formatValue,
            onChange = { onChange(spec.set(it)) },
        )
    }
}

@Composable
internal fun BrushLabSliders(
    params: BrushCircleParams,
    onChange: (BrushCircleParams) -> Unit,
) {
    data class Spec(
        val label: String,
        val value: Float,
        val range: ClosedFloatingPointRange<Float>,
        val integer: Boolean = false,
        val formatValue: ((Float) -> String)? = null,
        val set: (Float) -> BrushCircleParams,
    )
    // Readout precision must match the real knob (not blanket %.2f) so paste
    // of 0.025 / 0.195 does not look like it became 0.03 / 0.20.
    val specs = listOf(
        Spec("Pad X", params.padXDp, 2f..24f, formatValue = { "%.1f".format(it) }) {
            params.copy(label = "Custom", padXDp = it)
        },
        Spec("Pad Y", params.padYDp, 0f..12f, formatValue = { "%.1f".format(it) }) {
            params.copy(label = "Custom", padYDp = it)
        },
        Spec("Stroke half", params.peakHalfDp, 0.6f..4.5f, formatValue = { "%.2f".format(it) }) {
            params.copy(label = "Custom", peakHalfDp = it)
        },
        Spec("Join °", params.startDeg, 0f..360f, integer = true) {
            params.copy(label = "Custom", startDeg = it)
        },
        Spec(
            label = "Start overshoot",
            value = params.startOvershoot,
            range = 0f..80f,
            integer = true,
            formatValue = { v ->
                val o = v.roundToInt()
                if (o > 0) "+$o°" else "$o°"
            },
            set = { params.copy(label = "Custom", startOvershoot = it) },
        ),
        Spec(
            label = "End overshoot",
            value = params.endOvershoot,
            range = 0f..80f,
            integer = true,
            formatValue = { v ->
                val o = v.roundToInt()
                if (o > 0) "+$o°" else "$o°"
            },
            set = { params.copy(label = "Custom", endOvershoot = it) },
        ),
        Spec("Bow / cross", params.bow, 0f..14f, formatValue = { "%.2f".format(it) }) {
            params.copy(label = "Custom", bow = it)
        },
        Spec("Bow span", params.bowSpan, 0.06f..0.4f, formatValue = { "%.2f".format(it) }) {
            params.copy(label = "Custom", bowSpan = it)
        },
        Spec("Breath", params.breath, 0f..0.08f, formatValue = { "%.3f".format(it) }) {
            params.copy(label = "Custom", breath = it)
        },
        Spec("Nib bias", params.nibBias, 0f..0.6f, formatValue = { "%.2f".format(it) }) {
            params.copy(label = "Custom", nibBias = it)
        },
        Spec("Attack", params.attack, 0.02f..0.3f, formatValue = { "%.3f".format(it) }) {
            params.copy(label = "Custom", attack = it)
        },
        Spec("Release start", params.releaseStart, 0.6f..0.98f, formatValue = { "%.2f".format(it) }) {
            params.copy(label = "Custom", releaseStart = it)
        },
        // Format without forced trailing zeros so 0.34 / 0.9 match paste text.
        Spec(
            "Body amp",
            params.bodyAmp,
            0f..0.6f,
            formatValue = { "%.2f".format(it).trimEnd('0').trimEnd('.') },
        ) {
            params.copy(label = "Custom", bodyAmp = it)
        },
        Spec("Body freq", params.bodyFreq, 0.5f..12f, formatValue = { "%.1f".format(it) }) {
            params.copy(label = "Custom", bodyFreq = it)
        },
        Spec("Paint ms", params.paintMs.toFloat(), 200f..1200f, integer = true) {
            params.copy(label = "Custom", paintMs = it.roundToInt())
        },
        Spec(
            "Alpha",
            params.alpha,
            0.3f..1f,
            formatValue = { "%.2f".format(it).trimEnd('0').trimEnd('.') },
        ) {
            params.copy(label = "Custom", alpha = it)
        },
    )
    specs.forEach { spec ->
        BrushTuningSlider(
            label = spec.label,
            value = spec.value,
            range = spec.range,
            integer = spec.integer,
            formatValue = spec.formatValue,
            onChange = { onChange(spec.set(it)) },
        )
    }
}

@Composable
internal fun BrushTuningSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    integer: Boolean = false,
    formatValue: ((Float) -> String)? = null,
    onChange: (Float) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(104.dp),
        )
        Slider(
            state = rememberMirroredSliderState(value, range),
            onValueChange = onChange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatValue?.invoke(value)
                ?: if (integer) value.roundToInt().toString() else "%.2f".format(value),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp),
        )
    }
}

internal fun formatBrushCheckCopy(p: BrushCheckParams): String {
    fun f(v: Float, digits: Int): String {
        val s = "%.${digits}f".format(v).trimEnd('0').trimEnd('.')
        return s.ifEmpty { "0" }
    }
    return """
// Ink check — paste into the check lab or brushCheck.ts SHIPPED_CHECK_PARAMS
// TypeScript
{
  p0x: ${f(p.p0x, 2)},
  p0y: ${f(p.p0y, 2)},
  p1x: ${f(p.p1x, 2)},
  p1y: ${f(p.p1y, 2)},
  p2x: ${f(p.p2x, 2)},
  p2y: ${f(p.p2y, 2)},
  size: ${p.sizeDp.roundToInt()},
  peakHalf: ${f(p.peakHalfDp, 2)},
  nibBias: ${f(p.nibBias, 2)},
  attack: ${f(p.attack, 3)},
  releaseStart: ${f(p.releaseStart, 2)},
  bodyAmp: ${f(p.bodyAmp, 2)},
  bodyFreq: ${f(p.bodyFreq, 1)},
  paintMs: ${p.paintMs},
  alpha: ${f(p.alpha, 2)},
}

// Kotlin
BrushCheckParams(
    p0x = ${f(p.p0x, 2)}f,
    p0y = ${f(p.p0y, 2)}f,
    p1x = ${f(p.p1x, 2)}f,
    p1y = ${f(p.p1y, 2)}f,
    p2x = ${f(p.p2x, 2)}f,
    p2y = ${f(p.p2y, 2)}f,
    sizeDp = ${f(p.sizeDp, 1)}f,
    peakHalfDp = ${f(p.peakHalfDp, 2)}f,
    nibBias = ${f(p.nibBias, 2)}f,
    attack = ${f(p.attack, 3)}f,
    releaseStart = ${f(p.releaseStart, 2)}f,
    bodyAmp = ${f(p.bodyAmp, 2)}f,
    bodyFreq = ${f(p.bodyFreq, 1)}f,
    paintMs = ${p.paintMs},
    alpha = ${f(p.alpha, 2)}f,
)
""".trimIndent()
}

internal fun parseBrushCheckFromText(text: String, base: BrushCheckParams): BrushCheckParams? {
    val ts = Regex("""\{[\s\S]*?\}""").find(text)?.value
    val kotlin = Regex("""BrushCheckParams\s*\([\s\S]*?\)""").find(text)?.value
    val source = ts ?: kotlin ?: text
    val re = Regex("""([A-Za-z_][A-Za-z0-9_]*)\s*[=:]\s*(-?\d+(?:\.\d+)?)f?\b""")
    var next = base
    var hits = 0
    for (m in re.findAll(source)) {
        val key = m.groupValues[1]
        val n = m.groupValues[2].toFloatOrNull() ?: continue
        val updated = when (key) {
            "p0x" -> next.copy(p0x = n)
            "p0y" -> next.copy(p0y = n)
            "p1x" -> next.copy(p1x = n)
            "p1y" -> next.copy(p1y = n)
            "p2x" -> next.copy(p2x = n)
            "p2y" -> next.copy(p2y = n)
            "size", "sizeDp" -> next.copy(sizeDp = n)
            "peakHalf", "peakHalfDp" -> next.copy(peakHalfDp = n)
            "nibBias" -> next.copy(nibBias = n)
            "attack" -> next.copy(attack = n)
            "releaseStart" -> next.copy(releaseStart = n)
            "bodyAmp" -> next.copy(bodyAmp = n)
            "bodyFreq" -> next.copy(bodyFreq = n)
            "paintMs" -> next.copy(paintMs = n.roundToInt())
            "alpha" -> next.copy(alpha = n)
            else -> null
        }
        if (updated != null) {
            next = updated
            hits++
        }
    }
    return if (hits > 0) next else null
}

internal fun formatBrushParamsCopy(p: BrushCircleParams): String {
    fun f(v: Float, digits: Int): String {
        val s = "%.${digits}f".format(v).trimEnd('0').trimEnd('.')
        return s.ifEmpty { "0" }
    }
    return """
// Brush circle — paste into the lab or into brushMark.ts BASE
// TypeScript  (startDeg = Join °)
{
  padX: ${f(p.padXDp, 2)},
  padY: ${f(p.padYDp, 2)},
  peakHalf: ${f(p.peakHalfDp, 2)},
  startDeg: ${f(p.startDeg, 1)}, // Join °
  startOvershoot: ${f(p.startOvershoot, 1)},
  endOvershoot: ${f(p.endOvershoot, 1)},
  bow: ${f(p.bow, 2)},
  bowSpan: ${f(p.bowSpan, 2)},
  breath: ${f(p.breath, 3)},
  nibBias: ${f(p.nibBias, 2)},
  attack: ${f(p.attack, 3)},
  releaseStart: ${f(p.releaseStart, 2)},
  bodyAmp: ${f(p.bodyAmp, 2)},
  bodyFreq: ${f(p.bodyFreq, 1)},
  paintMs: ${p.paintMs},
  alpha: ${f(p.alpha, 2)},
}

// Kotlin  (startDeg = Join °)
BrushCircleParams(
    label = "Custom",
    padXDp = ${f(p.padXDp, 2)}f,
    padYDp = ${f(p.padYDp, 2)}f,
    peakHalfDp = ${f(p.peakHalfDp, 2)}f,
    startDeg = ${f(p.startDeg, 1)}f, // Join °
    startOvershoot = ${f(p.startOvershoot, 1)}f,
    endOvershoot = ${f(p.endOvershoot, 1)}f,
    bow = ${f(p.bow, 2)}f,
    bowSpan = ${f(p.bowSpan, 2)}f,
    breath = ${f(p.breath, 3)}f,
    nibBias = ${f(p.nibBias, 2)}f,
    attack = ${f(p.attack, 3)}f,
    releaseStart = ${f(p.releaseStart, 2)}f,
    bodyAmp = ${f(p.bodyAmp, 2)}f,
    bodyFreq = ${f(p.bodyFreq, 1)}f,
    paintMs = ${p.paintMs},
    alpha = ${f(p.alpha, 2)}f,
)
""".trimIndent()
}

/**
 * Parse a copied brush-lab snippet (TS object and/or Kotlin BrushCircleParams).
 * Prefers the TypeScript `{ ... }` block when both are present. Starts from
 * shipped baseline then overlays found knobs so paste is not tainted by stale
 * lab state. Returns null if nothing numeric was found.
 */
internal fun parseBrushParamsFromText(text: String, base: BrushCircleParams): BrushCircleParams? {
    // Prefer TS object; fall back to Kotlin constructor; else whole text.
    val ts = Regex("""\{[\s\S]*?\}""").find(text)?.value
    val kotlin = Regex("""BrushCircleParams\s*\([\s\S]*?\)""").find(text)?.value
    val source = ts ?: kotlin ?: text
    val re = Regex("""([A-Za-z_][A-Za-z0-9_]*)\s*[=:]\s*(-?\d+(?:\.\d+)?)f?\b""")
    // Ignore [base] — start from shipped baseline so partial pastes are clean.
    var next = brushCircleParams(BrushCircleStyle.BASELINE).copy(label = "Custom")
    var hits = 0
    for (m in re.findAll(source)) {
        val key = m.groupValues[1]
        val n = m.groupValues[2].toFloatOrNull() ?: continue
        val updated = when (key) {
            "padX", "padXDp" -> next.copy(padXDp = n)
            "padY", "padYDp" -> next.copy(padYDp = n)
            "peakHalf", "peakHalfDp" -> next.copy(peakHalfDp = n)
            "startDeg", "join", "joinDeg" -> next.copy(startDeg = n)
            "startOvershoot" -> next.copy(startOvershoot = n)
            "endOvershoot" -> next.copy(endOvershoot = n)
            "bow" -> next.copy(bow = n)
            "bowSpan" -> next.copy(bowSpan = n)
            "breath" -> next.copy(breath = n)
            "nibBias" -> next.copy(nibBias = n)
            "attack" -> next.copy(attack = n)
            "releaseStart" -> next.copy(releaseStart = n)
            "bodyAmp" -> next.copy(bodyAmp = n)
            "bodyFreq" -> next.copy(bodyFreq = n)
            "paintMs" -> next.copy(paintMs = n.roundToInt())
            "alpha" -> next.copy(alpha = n)
            else -> null
        }
        if (updated != null) {
            next = updated
            hits++
        }
    }
    return if (hits > 0) next else null
}


/** Text size as ink, not a Material slider: an "A" at each size flanks a thin
 * paper track with a green dot; tap or drag the track to choose, or tap the
 * small/large "A" to nudge one stop. The letters show the effect the setting
 * has. */
@Composable
internal fun TextSizeControl(scale: Float, onScale: (Float) -> Unit) {
    var widthPx by remember { mutableStateOf(1) }
    val fraction = ((scale - FONT_SCALE_MIN) / (FONT_SCALE_MAX - FONT_SCALE_MIN)).coerceIn(0f, 1f)
    val animFraction by animateFloatAsState(fraction, label = "sizeDot")
    val trackInk = QuranTheme.ink.furniture
    val accent = MaterialTheme.colorScheme.primary
    val glyphInk = QuranTheme.ink.muted

    fun setFromX(x: Float) {
        val f = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        val stop = (f * FONT_SCALE_STOPS).roundToInt()
        onScale(FONT_SCALE_MIN + stop.toFloat() / FONT_SCALE_STOPS * (FONT_SCALE_MAX - FONT_SCALE_MIN))
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "A",
            fontSize = typeScale(15.sp),
            fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
            color = glyphInk,
            modifier = Modifier
                .quietClickable(role = Role.Button) { onScale(nudgeFontScale(scale, -1)) }
                .padding(horizontal = 6.dp, vertical = 10.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .padding(horizontal = 8.dp)
                .onSizeChanged { widthPx = it.width }
                .pointerInput(Unit) { detectTapGestures { setFromX(it.x) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> setFromX(change.position.x) }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                drawLine(
                    color = trackInk,
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = 1.5.dp.toPx(),
                )
                drawCircle(
                    color = accent,
                    radius = 7.dp.toPx(),
                    center = Offset(size.width * animFraction, cy),
                )
            }
        }
        Text(
            text = "A",
            fontSize = typeScale(26.sp),
            fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
            color = glyphInk,
            modifier = Modifier
                .quietClickable(role = Role.Button) { onScale(nudgeFontScale(scale, +1)) }
                .padding(horizontal = 6.dp, vertical = 10.dp),
        )
    }
}

/**
 * Theme preview: a slip of the theme's paper edged with the same gold hairline
 * as the Customize preview leaf (0.5dp, gold at 0.28) — in the theme's own
 * gold (`Theme.kt`), so each slip carries the paper and gilt it will draw.
 */
@Composable
internal fun ThemeColorPreview(mode: ThemeMode) {
    val fill = themePreviewColors(mode).first()
    val gold = themePreviewAccents(mode).gold
    Canvas(Modifier.size(width = 64.dp, height = 22.dp)) {
        val corner = CornerRadius(6.dp.toPx())
        drawRoundRect(fill, cornerRadius = corner)
        val hairline = 0.5.dp.toPx()
        val inset = hairline / 2f
        drawRoundRect(
            color = gold.copy(alpha = ThemeSwatchHairlineAlpha),
            topLeft = Offset(inset, inset),
            size = Size(size.width - hairline, size.height - hairline),
            cornerRadius = CornerRadius(corner.x - inset),
            style = Stroke(width = hairline),
        )
    }
}

/** The Customize preview leaf's hairline weight (CustomizeScreen `ReadingPreview`). */
private const val ThemeSwatchHairlineAlpha = 0.28f

internal val ThemeMode.label: String
    get() = themeLabel(this)

// ── Quiet typographic helpers ──────────────────────────────────────────────

@Composable
private fun MushafRuntimeCacheStatus(cache: RuntimeMushafCache?, timings: RuntimeTimingCache) {
    Text(
        text = "Quran Foundation word & QCF cache",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    if (cache == null) {
        Caption("Unavailable · QF-provided fields withheld")
        return
    }
    val diagnostics by cache.diagnostics.collectAsStateWithLifecycle()
    val timingStatus by timings.status.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = System.currentTimeMillis()
        }
    }
    // A refresh can commit after the minute ticker was sampled. Read the cache's
    // current clock so a brand-new snapshot is never labelled expired.
    val status = remember(diagnostics, now) { cache.status() }
    val state = when (status.phase) {
        RuntimeCachePhase.EMPTY -> "Empty · downloading when online"
        RuntimeCachePhase.FRESH -> "Fresh · refresh ${cacheCountdown(status.refreshAtMs, now)}"
        RuntimeCachePhase.REFRESH_DUE -> "Refresh due · retrying in the background"
        RuntimeCachePhase.EXPIRED -> "Expired · QF-provided fields withheld"
        RuntimeCachePhase.REFRESHING -> "Refreshing in the background"
        RuntimeCachePhase.ERROR -> "Refresh failed · retrying when internet returns"
    }
    Caption("$state · ${cache.cachedWordCount()} words cached in memory")
    val lastRefreshUsage = status.lastRefreshApiCalls?.let { "$it calls" } ?: "not recorded"
    Caption("API usage · last refresh $lastRefreshUsage · this launch ${status.apiCalls} calls")
    status.updatedAtMs?.let {
        Caption("Updated ${cacheAge(it, now)} · seven-day limit ${cacheCountdown(status.expiresAtMs, now)}")
    }
    status.lastError?.let { Caption("Last error · $it") }
    Caption("Recitation timings · ${timingStatus.settledReciters} of ${timingStatus.totalReciters} providers checked")
    timingStatus.lastError?.let { Caption("Timing refresh · $it") }
    Text(
        text = if (status.phase == RuntimeCachePhase.REFRESHING) {
            "Updating Quran cache…"
        } else {
            "Force Quran cache update"
        },
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(
                enabled = status.phase != RuntimeCachePhase.REFRESHING,
                role = Role.Button,
                onClick = {
                    cache.refresh()
                    timings.refresh()
                },
            )
            .padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.primary.copy(
            alpha = if (status.phase == RuntimeCachePhase.REFRESHING) 0.4f else 1f,
        ),
    )
    Caption(
        "Refreshes authenticated Content Sync and reviewed recitation timings.",
    )
}

private fun cacheAge(atMs: Long, nowMs: Long): String {
    val minutes = ((nowMs - atMs).coerceAtLeast(0L)) / 60_000L
    val days = minutes / (24 * 60)
    val hours = minutes % (24 * 60) / 60
    return when {
        days > 0 -> "${days}d ${hours}h ago"
        hours > 0 -> "${hours}h ago"
        else -> "${minutes}m ago"
    }
}

private fun cacheCountdown(atMs: Long?, nowMs: Long): String {
    if (atMs == null) return "when online"
    val remainingMinutes = ((atMs - nowMs).coerceAtLeast(0L) + 59_999L) / 60_000L
    val days = remainingMinutes / (24 * 60)
    val hours = remainingMinutes % (24 * 60) / 60
    return when {
        atMs <= nowMs -> "now"
        days > 0 -> "in ${days}d ${hours}h"
        hours > 0 -> "in ${hours}h"
        else -> "in ${remainingMinutes}m"
    }
}

/** A section opening: generous air above, then the quiet label. */
@Composable
internal fun Section(text: String) {
    Spacer(Modifier.height(32.dp))
    SectionLabel(text)
    Spacer(Modifier.height(10.dp))
}

/** Letterspaced small-caps label. SemiBold on the secondary ink rung so the
 * sections can be found at a glance (#897) — still below row names and never
 * competing with the reading (docs/DESIGN.md). */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.forCaps(),
        letterSpacing = 2.sp,
        fontWeight = FontWeight.SemiBold,
        color = QuranTheme.ink.secondary,
    )
}

/** A leaf's opening sentence, under its title. It is read, not scanned, so it
 * takes the reading size (bodyMedium 15 / 22, as Acknowledgements' prose)
 * rather than a 12 sp caption. */
@Composable
internal fun LeafIntro(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = QuranTheme.ink.muted,
    )
}

@Composable
internal fun Caption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = QuranTheme.ink.quiet,
    )
}

package com.beautifulquran.ui.reader

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.Settings
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.data.togglePinned
import com.beautifulquran.domain.MUSHAF_VIEW_MODES
import com.beautifulquran.domain.applyReadingLayout
import com.beautifulquran.domain.applyReadingMode
import com.beautifulquran.domain.showsScrollChrome
import com.beautifulquran.ui.settings.CustomizeDetails
import com.beautifulquran.ui.settings.PlaybackOptions
import com.beautifulquran.ui.settings.SectionLabel
import com.beautifulquran.ui.settings.TextSizeControl
import com.beautifulquran.ui.settings.ThemeColorPreview
import com.beautifulquran.ui.settings.VIEW_MODES
import com.beautifulquran.ui.settings.label
import com.beautifulquran.ui.theme.ForwardChevron
import com.beautifulquran.ui.theme.InkCircledChoiceRow
import com.beautifulquran.ui.theme.LocalThemeMode
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.paperSelectHaptic
import com.beautifulquran.ui.theme.quietClickable

/** What the panel shows: More's list, or a page opened from it. */
internal enum class HeaderPanel { MORE, CUSTOMIZE, PLAYBACK }

/**
 * The reader's one More panel, hoisted for Back and outside touches. In Scroll
 * it hangs from the header; in Mushaf, which has none, it rises from the
 * transport.
 */
@Stable
internal class ReaderHeaderState {
    /** The page the panel shows, kept while it folds away. */
    var page by mutableStateOf(HeaderPanel.MORE)
        private set
    var isOpen by mutableStateOf(false)
        private set

    /** The header's height, where the panel hangs from. */
    var barHeightPx by mutableIntStateOf(0)

    /** The lowered or raised panel's extent in the window. Read on touch only. */
    var topInWindow: Float = Float.NEGATIVE_INFINITY
    var bottomInWindow: Float = Float.POSITIVE_INFINITY

    /** Window y of the element that watches for outside touches. */
    var rootTopInWindow: Float = 0f

    private var afterFold: (() -> Unit)? = null

    /** Opens at More's list, or folds. */
    fun toggle() {
        if (isOpen) return close()
        // Raised again before it was home: what was waiting on that waits no more.
        onFolded()
        page = HeaderPanel.MORE
        isOpen = true
    }

    /** Turns More to one of its own pages. */
    fun enter(panel: HeaderPanel) {
        page = panel
    }

    /** One step out: from a page to More's list, and from there away. */
    fun back() {
        if (page != HeaderPanel.MORE) page = HeaderPanel.MORE else close()
    }

    fun close() {
        isOpen = false
    }

    /** Closes, then runs [action] once the paper is wholly behind its bar. */
    fun closeThen(action: () -> Unit) {
        afterFold = action
        close()
    }

    fun onFolded() {
        val action = afterFold
        afterFold = null
        action?.invoke()
    }

    /**
     * Whether a touch at window [y] falls on the page beside the panel. The
     * bar the panel came from is never outside: its own buttons answer.
     */
    fun isOutside(y: Float, from: PaperPanelFrom): Boolean = isOpen && when (from) {
        PaperPanelFrom.HEADER -> y > bottomInWindow
        PaperPanelFrom.PLAYER_BAR -> y < topInWindow
    }
}

/** The share of the window a bar and its panel take at rest. */
internal const val PANEL_HALF = 0.5f

/** And the most of it a page inside More may open to: a strip of the leaf always shows. */
internal const val PANEL_TALL = 0.8f

/**
 * How tall a panel may be for it and its bar to take [share] of the window,
 * though a short split-screen window still shows a row or two. It ends above
 * the bar at the window's [footPx], which is drawn over it.
 */
internal fun headerPanelHeightPx(
    windowPx: Int,
    barPx: Int,
    minPx: Int,
    share: Float = PANEL_HALF,
    footPx: Int = 0,
): Int = minOf((windowPx * share).toInt(), windowPx - footPx).minus(barPx).coerceAtLeast(minPx)

/** Search's two arrows, which the magnifier and More turn into while it is open. */
internal class SearchArrows(
    val enabled: Boolean,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
)

/** The header's **Search** and **More**, or search's [arrows]. */
@Composable
internal fun ReaderHeaderButtons(
    state: ReaderHeaderState,
    enabled: Boolean,
    arrows: SearchArrows?,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    /** Not while gathering: the gather bar owns the page, and Back. */
    offersMore: Boolean = true,
) {
    val up = markProgress(arrows != null)
    Row(modifier) {
        QuietButton(
            onClick = arrows?.onPrevious ?: onSearch,
            enabled = arrows?.enabled ?: enabled,
            modifier = Modifier.semantics {
                contentDescription = if (arrows != null) "Previous match" else "Search in surah"
            },
        ) {
            SearchUpGlyph(
                color = headerInk(open = false, rest = arrowInk(arrows)),
                up = { up.value },
                modifier = Modifier.offset(x = 10.dp),
            )
        }
        MoreCloseButton(
            state = state,
            enabled = enabled && offersMore,
            arrows = arrows,
            rest = if (offersMore || arrows != null) QuranTheme.ink.quiet else Color.Transparent,
            iconModifier = Modifier.offset(x = 3.dp),
        )
    }
}

/** 0 at rest, 1 turned: a mark's own motion. */
@Composable
internal fun markProgress(turned: Boolean): State<Float> = animateFloatAsState(
    targetValue = if (turned) 1f else 0f,
    animationSpec = PaperPhysics.mark(),
    label = "headerMark",
)

/** The arrows darken once there is a match to go to. */
@Composable
private fun arrowInk(arrows: SearchArrows?, rest: Color = QuranTheme.ink.quiet): Color =
    if (arrows?.enabled == true) QuranTheme.ink.body else rest

/** Quiet at rest, green while open. */
@Composable
private fun headerInk(open: Boolean, rest: Color): Color =
    animateColorAsState(
        targetValue = if (open) MaterialTheme.colorScheme.primary else rest,
        animationSpec = PaperPhysics.ink(),
        label = "headerInk",
    ).value

/**
 * The header's last button, and the Mushaf transport's. While the panel is
 * open it is **Close**, the dots drawn out into the cross; while search is
 * open, the arrow to the next match.
 */
@Composable
internal fun MoreCloseButton(
    state: ReaderHeaderState,
    enabled: Boolean,
    iconModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    arrows: SearchArrows? = null,
    rest: Color = QuranTheme.ink.quiet,
    size: Dp = HeaderGlyphSize,
) {
    val open = state.isOpen
    val cross = markProgress(open)
    val down = markProgress(arrows != null)
    QuietButton(
        onClick = arrows?.onNext ?: state::toggle,
        enabled = arrows?.enabled ?: enabled,
        modifier = modifier.semantics {
            contentDescription = when {
                arrows != null -> "Next match"
                open -> "Close"
                else -> "More"
            }
        },
    ) {
        MoreGlyph(
            color = headerInk(open, arrowInk(arrows, rest)),
            cross = { cross.value },
            down = { down.value },
            size = size,
            // The dots stand on the text rule, and the wider marks turn on
            // their centre: a mark never slides aside as it changes.
            modifier = iconModifier,
        )
    }
}

/**
 * How tall [page] may stand in [room]. More's list is only as tall as its rows,
 * and the panel grows for the pages inside it. Customize never passes the half:
 * the page left showing is the preview of what is being changed.
 */
internal fun panelRoom(page: HeaderPanel, room: ClosedRange<Dp>): ClosedRange<Dp> = when (page) {
    HeaderPanel.MORE -> minOf(ReciterPickerMinHeight, room.start)..room.start
    HeaderPanel.CUSTOMIZE -> room.start..room.start
    HeaderPanel.PLAYBACK -> room
}

/**
 * The panel, sliding out [from] its bar. [room] runs from the half window that
 * its pages open to, to the most one of them may take.
 */
@Composable
internal fun ReaderHeaderPanels(
    state: ReaderHeaderState,
    from: PaperPanelFrom,
    room: ClosedRange<Dp>,
    settings: Settings,
    chapter: () -> Int?,
    onUpdate: ((Settings) -> Settings) -> Unit,
    /** Null where verses cannot be gathered. */
    onShare: (() -> Unit)?,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    fun leave(open: () -> Unit) {
        state.close()
        open()
    }
    PaperPanelSlide(
        shown = state.isOpen,
        from = from,
        onFolded = state::onFolded,
        modifier = modifier.onGloballyPositioned {
            val bounds = it.boundsInWindow()
            state.topInWindow = bounds.top
            state.bottomInWindow = bounds.bottom
        },
    ) { fold ->
        PaperPanel(
            page = state.page,
            heading = { page ->
                PanelHeading(page = page, onBack = state::back)
            },
            shown = state.isOpen,
            from = from,
            fold = fold,
            height = { page -> panelRoom(page, room) },
            onPulledClosed = state::close,
            turn = { was, now -> (now != HeaderPanel.MORE).compareTo(was != HeaderPanel.MORE) },
        ) { page ->
            when (page) {
                HeaderPanel.MORE -> MoreOptions(
                    settings = settings,
                    chapter = chapter(),
                    onUpdate = onUpdate,
                    onShare = onShare?.let { share -> { leave(share) } },
                    onAllSettings = { leave(onOpenSettings) },
                    onEnter = state::enter,
                )
                HeaderPanel.PLAYBACK -> {
                    PlaybackOptions(
                        settings = settings,
                        onToggleAutoplay = { on -> onUpdate { it.copy(autoplayNextChapter = on) } },
                        onToggleSkipRepeatedBasmalah = { on ->
                            onUpdate { it.copy(skipRepeatedBasmalah = on) }
                        },
                        onSetVerseGap = { seconds -> onUpdate { it.copy(verseGapSeconds = seconds) } },
                        between = 20.dp,
                    )
                    // Air under the last line, before the page shows through.
                    Spacer(Modifier.height(12.dp))
                }
                HeaderPanel.CUSTOMIZE -> CustomizeOptions(
                    settings = settings,
                    onUpdate = onUpdate,
                    onLayout = { layout ->
                        // The two layouts keep this panel on different bars, so
                        // it goes home before the page changes under it.
                        state.closeThen { onUpdate { applyReadingLayout(it, layout) } }
                    },
                )
            }
        }
    }
}

/**
 * Where the Scroll reader's panel hangs: clipped at the header's foot, so it
 * slides out from behind it. Apart from the reader, because both bars' heights
 * move as they come and go and only this should follow them.
 */
@Composable
internal fun HeaderPanelSlot(
    state: ReaderHeaderState,
    footHeight: () -> Dp,
    modifier: Modifier = Modifier,
    panel: @Composable (ClosedRange<Dp>) -> Unit,
) {
    // The window, not the configuration: the header's height includes the
    // status bar, so the half must too.
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val density = LocalDensity.current
    fun height(share: Float): Dp = with(density) {
        headerPanelHeightPx(
            windowPx = windowHeight,
            barPx = state.barHeightPx,
            minPx = ReciterPickerMinHeight.roundToPx(),
            footPx = footHeight().roundToPx(),
            share = share,
        ).toDp()
    }
    Box(
        modifier
            .padding(top = with(density) { state.barHeightPx.toDp() })
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        panel(height(PANEL_HALF)..height(PANEL_TALL))
    }
}

/** The page's name; inside More, also the way back to its list. */
@Composable
private fun PanelHeading(page: HeaderPanel, onBack: () -> Unit) {
    val inside = page != HeaderPanel.MORE
    val title = when (page) {
        HeaderPanel.MORE -> "More"
        HeaderPanel.CUSTOMIZE -> "Customize"
        HeaderPanel.PLAYBACK -> "Playback"
    }
    // One height for every page, so the name never moves up or down as the
    // pages turn. The way back takes its finger room without taking paper.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = if (inside) {
            Modifier
                .touchBeyond(HeadingTouchRoom)
                .semantics { contentDescription = "Back from $title" }
                .quietClickable(role = Role.Button, onClick = onBack)
                .padding(end = 16.dp, top = HeadingTouchRoom, bottom = HeadingTouchRoom)
                .heightIn(min = HeadingHeight)
                // The chevron's ink, not its box, stands on the text rule.
                .offset(x = -ChevronBearing)
        } else {
            Modifier.heightIn(min = HeadingHeight)
        },
    ) {
        if (inside) {
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        SectionLabel(title)
    }
}

private val HeadingHeight = 20.dp

/** Above and below the heading: 40 dp for the finger. */
private val HeadingTouchRoom = 10.dp

/** Paper between a 20 dp chevron's point or tail and the edge of its box. */
private val ChevronBearing = 7.dp

/** Reaches [room] above and below the paper it is given, for the finger only. */
private fun Modifier.touchBeyond(room: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val reach = room.roundToPx()
    layout(placeable.width, placeable.height - reach * 2) { placeable.place(0, -reach) }
}

/**
 * What can be done here, then, under a hairline, the settings worth changing
 * without leaving the page, and last the way to all of them. The reciter has its own button below.
 */
@Composable
private fun MoreOptions(
    settings: Settings,
    /** Null until it is known. */
    chapter: Int?,
    onUpdate: ((Settings) -> Settings) -> Unit,
    onShare: (() -> Unit)?,
    onAllSettings: () -> Unit,
    onEnter: (HeaderPanel) -> Unit,
) {
    val view = LocalView.current
    if (chapter != null) {
        val pinned = chapter in settings.pinnedSurahIds
        PanelRow(
            label = if (pinned) "Unpin chapter" else "Pin chapter",
            icon = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            tint = if (pinned) MaterialTheme.colorScheme.primary else QuranTheme.ink.quiet,
        ) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onUpdate { it.togglePinned(chapter) }
        }
    }
    if (onShare != null) PanelRow("Share verses", Icons.Outlined.Share, onClick = onShare)
    if (chapter != null || onShare != null) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            thickness = 1.dp,
            color = QuranTheme.ink.hairline,
        )
    }
    PanelRow("Customize", AaGlyph, opens = true) { onEnter(HeaderPanel.CUSTOMIZE) }
    PanelRow("Playback", Icons.Outlined.PlayCircle, opens = true) { onEnter(HeaderPanel.PLAYBACK) }
    PanelRow("All settings", Icons.Outlined.Settings, opens = true, onClick = onAllSettings)
}

@Composable
private fun CustomizeOptions(
    settings: Settings,
    onUpdate: ((Settings) -> Settings) -> Unit,
    onLayout: (ReadingLayout) -> Unit,
) {
    val scroll = showsScrollChrome(settings.readingLayout)
    // Size, theme and view all stand in the half without scrolling. The slider
    // runs from a small A to a large one, so it needs no heading.
    if (scroll) {
        TextSizeControl(
            scale = settings.fontScale,
            onScale = { value -> onUpdate { it.copy(fontScale = value) } },
        )
    }
    PanelSection("Theme", top = if (scroll) 8.dp else 0.dp)
    ThemeSlips(
        // What the screen wears, so the halo crosses in the same dissolve.
        selected = LocalThemeMode.current,
        onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } },
    )
    PanelSection("View", top = 10.dp)
    InkCircledChoiceRow(
        entries = if (scroll) VIEW_MODES else MUSHAF_VIEW_MODES,
        selected = settings.readingMode,
        label = { mode ->
            when (mode) {
                ReadingMode.ARABIC_ONLY -> "Arabic"
                ReadingMode.ENGLISH_ONLY -> "English"
                ReadingMode.ARABIC_ENGLISH -> "Both"
            }
        },
        onSelect = { mode -> onUpdate { applyReadingMode(it, mode) } },
    )
    if (settings.developerModeEnabled) {
        PanelSection("Layout", top = 10.dp)
        InkCircledChoiceRow(
            entries = ReadingLayout.entries,
            selected = settings.readingLayout,
            label = { if (it == ReadingLayout.SCROLL) "Scroll" else "Mushaf (experimental)" },
            onSelect = { layout -> if (layout != settings.readingLayout) onLayout(layout) },
        )
    }
    CustomizeDetails(
        settings = settings,
        onUpdate = onUpdate,
        section = { PanelSection(it, top = 14.dp) },
        toggleLead = 16.dp,
        toggleGap = 4.dp,
    )
    // Air under the last row, before the page shows through.
    Spacer(Modifier.height(12.dp))
}

/** Customize's four themes on one line: each slip of paper over its name. */
@Composable
private fun ThemeSlips(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val view = LocalView.current
    val gold = QuranTheme.accents.gold
    Row(Modifier.fillMaxWidth().edgeToEdge(ThemeMode.entries.size, SlipWidth).selectableGroup()) {
        ThemeMode.entries.forEach { mode ->
            val chosen = mode == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .semantics { this.selected = chosen }
                    .quietClickable(role = Role.RadioButton) {
                        if (!chosen) view.paperSelectHaptic()
                        onSelect(mode)
                    }
                    .padding(vertical = 6.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = SlipWidth + SlipHaloRoom * 2, height = 22.dp + SlipHaloRoom * 2)
                        .drawBehind { if (chosen) drawSlipHalo(gold) },
                ) {
                    ThemeColorPreview(mode = mode)
                }
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (chosen) QuranTheme.ink.strong else QuranTheme.ink.quiet,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Widens a row of [count] equal cells until the marks centred in the first and
 * last, each [mark] wide, stand on the text rules.
 */
private fun Modifier.edgeToEdge(count: Int, mark: Dp) = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val step = (width - mark.roundToPx()) / (count - 1)
    val beyond = ((step - mark.roundToPx()) / 2).coerceAtLeast(0)
    val placeable = measurable.measure(Constraints.fixedWidth(width + beyond * 2))
    layout(width, placeable.height) { placeable.place(-beyond, 0) }
}

/** [ThemeColorPreview]'s own width. */
private val SlipWidth = 64.dp

/** Air kept round every slip for the halo, so choosing never moves the row. */
private val SlipHaloRoom = 5.dp

/** The chosen slip's gilt: a gold line standing off the paper, in a soft halo. */
private fun DrawScope.drawSlipHalo(gold: Color) {
    fun ring(width: Dp, alpha: Float) {
        // Every ring is centred 3 dp off the slip, on its own corner.
        val inset = (SlipHaloRoom - 3.dp).toPx()
        drawRoundRect(
            color = gold.copy(alpha = alpha),
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            cornerRadius = CornerRadius(9.dp.toPx()),
            style = Stroke(width.toPx()),
        )
    }
    ring(width = 4.dp, alpha = 0.22f)
    ring(width = 1.5.dp, alpha = 1f)
}

@Composable
private fun PanelSection(text: String, top: Dp) {
    Spacer(Modifier.height(top))
    SectionLabel(text)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun PanelRow(
    label: String,
    icon: ImageVector? = null,
    tint: Color = QuranTheme.ink.quiet,
    /** Leads to another page, and says so with a chevron. */
    opens: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        if (icon != null) {
            // Its ink, not its box, stands on the text rule.
            Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.offset(x = (-2).dp).size(22.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (opens) ForwardChevron(modifier = Modifier.offset(x = ChevronBearing))
    }
}

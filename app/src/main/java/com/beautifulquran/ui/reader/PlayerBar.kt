package com.beautifulquran.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.rememberTextMeasurer
import com.beautifulquran.ui.settings.SectionLabel
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.Job
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.playback.PlayerUiState
import com.beautifulquran.ui.settings.ReciterChoiceRow
import com.beautifulquran.ui.settings.ShowAllRecitersLink
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.cachedAlpha
import com.beautifulquran.ui.theme.DisclosureChevron
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.oneSpace
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.typeScale
import com.beautifulquran.ui.theme.verticalFadingEdges

/** Gap before the disclosure chevron, matched by [ReciterNameButton]'s centering offset. */
private val ReciterChevronGap = 2.dp

/** Chevron box. [DisclosureChevron] also asks for 20dp; the outer size here wins. */
private val ReciterChevronSize = 16.dp

/** How far the label window's edges soften at the middle of a swap. */
private val LabelFeather = 14.dp

/** Air either side of a label at rest, so the window never grazes a glyph. */
private val LabelSlack = 2.dp

/**
 * Reciter row plus the transport, without the navigation inset.
 * The live bar adds the phone's navigation inset under the 4 dp foot.
 * The verse list clears the measured height, which includes that inset.
 */
internal val ChapterPlaybackBodyHeight = 108.dp

/**
 * Flat playback controls that sit on the same sheet of paper as the text —
 * no elevation, no card. The reading column fades out just above it.
 *
 * The reciter name gets its own centered line above the transport row, so the
 * row itself stays symmetric — two controls either side of play — and the
 * play button lands exactly on the page's center line.
 */
@Composable
fun PlayerBar(
    state: PlayerUiState,
    isThisSurahLoaded: Boolean,
    /**
     * When false, transport stays visible but does not compete with a
     * contextual guide's **Got it** action drawn over the same corner.
     */
    enabled: Boolean = true,
    chromeAlpha: () -> Float,
    reciterName: String,
    onPlayPause: () -> Unit,
    onFastBackward: () -> Unit,
    onFastForward: () -> Unit,
    onRepeatClick: () -> Unit,
    onSpeed: () -> Unit,
    onReciterClick: () -> Unit,
    onDismissError: () -> Unit,
    inkLabAvailable: Boolean = false,
    inkLabOpen: Boolean = false,
    onInkLabClick: () -> Unit = {},
    /**
     * Cover controls in the reciter row, such as Close. The scrolling play
     * bar puts no back-to-chapters arrow here (the reader's top bar has one).
     * Its only arrow is [BackToPlayingArrow], back to the playing chapter.
     * The caller aligns them. The transport underneath does not move.
     */
    edgeChrome: @Composable BoxScope.() -> Unit = {},
    /** Cover context between the reciter and the transport. */
    belowReciter: @Composable () -> Unit = {},
    /** Insets the name so [edgeChrome] does not paint through it. */
    edgePad: Dp = 0.dp,
    /**
     * Puts the phone's navigation inset inside the paper, under the 4 dp
     * foot, so the transport stays above the home gesture bar. The paper
     * still meets the screen edge.
     */
    includeNavigationPadding: Boolean = true,
    /**
     * Favourite voices for the reciter button. When set, the button raises
     * them above the bar instead of calling [onReciterClick].
     */
    reciterPicks: ReciterQuickPicks? = null,
    onSelectReciter: (Reciter) -> Unit = {},
    onViewAllReciters: () -> Unit = {},
    /**
     * The bar's own paper: reciter row and transport, without the raised
     * picker. Callers that clear the bar measure this, so opening the picker
     * lays it over the page instead of reflowing the verses every frame.
     */
    bodyModifier: Modifier = Modifier,
    /** Hoisted so the screen root can fold the picker on an outside touch. */
    pickerState: ReciterPickerState = remember { ReciterPickerState() },
) {
    val compact = LocalConfiguration.current.screenWidthDp < 340
    val pickerShown = rememberReciterPickerShown(
        state = pickerState,
        available = reciterPicks != null && enabled && state.error == null && !inkLabOpen,
    )
    // The body as laid out (insets, the cover's return pill and all), so the
    // open bar's half-screen cap counts what is really under the picker.
    var bodyHeightPx by remember { mutableIntStateOf(0) }
    val bodyHeight = if (bodyHeightPx > 0) {
        with(LocalDensity.current) { bodyHeightPx.toDp() }
    } else {
        ChapterPlaybackBodyHeight
    }
    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { pickerState.topInWindow = it.boundsInWindow().top },
    ) {
        ReciterPickerRise(
            state = pickerState,
            shown = pickerShown,
            picks = reciterPicks,
            maxHeight = reciterPickerMaxHeight(LocalConfiguration.current.screenHeightDp, bodyHeight),
            onSelectReciter = onSelectReciter,
            onViewAllReciters = onViewAllReciters,
        )
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = bodyModifier.onSizeChanged { bodyHeightPx = it.height },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (includeNavigationPadding) Modifier.navigationBarsPadding() else Modifier,
                    ),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    if (inkLabOpen && state.error == null) {
                        InkLabPanel(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(start = if (inkLabAvailable) 40.dp else 0.dp, end = edgePad),
                        )
                    } else {
                        val centeredInset = maxOf(edgePad, if (inkLabAvailable) 48.dp else 0.dp)
                        ReciterNameButton(
                            name = reciterName,
                            notice = state.error,
                            onDismissNotice = onDismissError,
                            noticeDismissAtStart = edgePad > 0.dp,
                            onClick = if (reciterPicks != null) {
                                { pickerState.open = !pickerState.open }
                            } else {
                                onReciterClick
                            },
                            enabled = enabled,
                            disclosure = true,
                            expanded = if (reciterPicks != null) pickerShown else null,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = if (state.error != null) 0.dp else centeredInset)
                                // An open picker's Close never recedes with the chrome.
                                .graphicsLayer {
                                    cachedAlpha(if (state.error != null || pickerShown) 1f else chromeAlpha())
                                },
                        )
                    }
                    if (inkLabAvailable && state.error == null) {
                        InkLabToggleButton(
                            expanded = inkLabOpen,
                            onClick = onInkLabClick,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .graphicsLayer { cachedAlpha(chromeAlpha()) },
                        )
                    }
                    edgeChrome()
                }
                belowReciter()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(
                        if (compact) 4.dp else 12.dp,
                        Alignment.CenterHorizontally,
                    ),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(
                            start = if (compact) 8.dp else 12.dp,
                            end = if (compact) 8.dp else 12.dp,
                            bottom = 4.dp,
                        ),
                ) {
                    val repeatActive = state.repeatActive
                    val speedActive = state.speedActive
                    QuietButton(
                        onClick = onRepeatClick,
                        enabled = enabled,
                        modifier = Modifier
                            .size(48.dp)
                            .graphicsLayer { cachedAlpha(if (repeatActive) 1f else chromeAlpha()) },
                    ) {
                        Icon(
                            imageVector = state.repeatIcon,
                            contentDescription = "Repeat",
                            tint = if (repeatActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                QuranTheme.ink.furniture
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    QuietButton(
                        onClick = onFastBackward,
                        enabled = enabled && isThisSurahLoaded,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.FastRewind,
                            contentDescription = "Fast backward",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    QuietButton(
                        onClick = onPlayPause,
                        enabled = enabled,
                        modifier = Modifier.size(56.dp),
                    ) {
                        PlayPauseGlyph(
                            playing = state.isPlaying && isThisSurahLoaded,
                            buffering = state.isBuffering && isThisSurahLoaded,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    QuietButton(
                        onClick = onFastForward,
                        enabled = enabled && isThisSurahLoaded,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.FastForward,
                            contentDescription = "Fast forward",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    QuietButton(
                        onClick = onSpeed,
                        enabled = enabled,
                        modifier = Modifier
                            .size(48.dp)
                            .graphicsLayer { cachedAlpha(if (speedActive) 1f else chromeAlpha()) },
                    ) {
                        Text(
                            text = state.speedLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = typeScale(15.sp),
                            ),
                            color = if (speedActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                QuranTheme.ink.furniture
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InkLabToggleButton(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    QuietButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = if (expanded) "Close Ink Lab" else "Open Ink Lab",
            tint = if (expanded) MaterialTheme.colorScheme.primary else QuranTheme.ink.furniture,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Opens reciter settings, or — when [expanded] is set — raises and folds the
 * bar's favourite reciters. The press wash hugs the name and, when
 * [disclosure] is set, the chevron. The hit target stays 48dp. The name stays
 * on the page center; the chevron hangs to its right.
 *
 * A playback [notice] takes the name's place until dismissed or recovered,
 * using the same band so it never shifts the page.
 */
@Composable
internal fun ReciterNameButton(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disclosure: Boolean = false,
    notice: String? = null,
    onDismissNotice: () -> Unit = {},
    /** Cover bars keep error dismissal opposite their session Close control. */
    noticeDismissAtStart: Boolean = false,
    /**
     * Non-null when the button raises a picker above it: the chevron points
     * up toward it, and while it is open the name reads "Close" over a
     * chevron pointing back down.
     */
    expanded: Boolean? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val press = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    val chevronFootprint = ReciterChevronGap + ReciterChevronSize
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset(x = if (disclosure) chevronFootprint / 2 else 0.dp)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .then(if (notice == null) Modifier.quietClickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactions,
                onClick = onClick,
            ) else Modifier)
            .then(
                if (expanded != null) {
                    Modifier.semantics {
                        // The one label in view; ReciterToggleRow keeps both
                        // composed for its cross, but hides them from TalkBack.
                        contentDescription = if (expanded) CloseLabel else name
                        stateDescription = if (expanded) "Favourite reciters shown" else "Choose reciter"
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        AnimatedContent(
            targetState = notice,
            // Centred, so the name never slides while the two cross.
            contentAlignment = Alignment.Center,
            transitionSpec = { fadeIn() togetherWith fadeOut() using null },
            label = "reciterNotice",
        ) { shown ->
            if (shown != null) {
                PlaybackErrorNotice(
                    message = shown,
                    onDismiss = onDismissNotice,
                    enabled = enabled,
                    dismissAtStart = noticeDismissAtStart,
                    // Undo the chevron offset so the notice sits on the page centre.
                    modifier = Modifier
                        .offset(x = if (disclosure) -chevronFootprint / 2 else 0.dp),
                )
                return@AnimatedContent
            }
            if (expanded != null) {
                ReciterToggleRow(name = name, expanded = expanded, pressed = pressed, pressColor = press)
                return@AnimatedContent
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .drawBehind {
                        if (!pressed) return@drawBehind
                        drawRoundRect(
                            color = press,
                            cornerRadius = CornerRadius(size.minDimension / 2f),
                        )
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    color = QuranTheme.ink.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (disclosure) {
                    DisclosureChevron(
                        expanded = false,
                        // A pixel above the name's optical centre; the arrow's
                        // mass sits low in its box.
                        modifier = Modifier
                            .padding(start = ReciterChevronGap)
                            .size(ReciterChevronSize)
                            .offset(y = (-1).dp),
                        // Chrome furniture grey, like the tune/speed controls;
                        // primary would stand out as a second accent.
                        tint = QuranTheme.ink.furniture,
                    )
                }
            }
        }
    }
}

/** An error in the reciter band; only its close control is actionable. */
@Composable
internal fun PlaybackErrorNotice(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dismissAtStart: Boolean = false,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp,
            ),
            color = QuranTheme.ink.muted,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(
                minFontSize = typeScale(11.sp),
                maxFontSize = typeScale(13.sp),
                stepSize = 0.5.sp,
            ),
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(if (dismissAtStart) Alignment.CenterStart else Alignment.CenterEnd)
                .size(48.dp).quietClickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onDismiss,
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss playback error",
                tint = QuranTheme.ink.muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Fade from the page into the picker's paper: the bar rises, it does not cut. */
private val ReciterPickerDissolve = 24.dp

/** The furthest the panel can be pulled down; the band stiffens toward it. */
private val ReciterPickerMaxPull = 220.dp

/** Released past this, a pull closes the picker. */
private val ReciterPickerCloseAt = 72.dp

/** Downward flick speed (per second) that closes from any pull. */
private val ReciterPickerCloseFling = 1100.dp

/** Paper drawn under the panel's foot, behind the bar, to cover spring overshoot. */
private val ReciterPickerUnderlap = 32.dp

/** Paper-coloured fade at the list's top and bottom edges. */
private val ReciterPickerEdgeFade = 18.dp

/**
 * Favourite voices raised above the player bar, on the bar's own paper: the
 * same nuqta rows as main Settings, then the link to the whole catalog.
 * Capped by [maxHeight]; longer lists scroll inside it.
 */
@Composable
private fun ReciterQuickPicker(
    picks: ReciterQuickPicks,
    shown: Boolean,
    maxHeight: Dp,
    onSelect: (Reciter) -> Unit,
    onViewAll: () -> Unit,
    onPulledClosed: () -> Unit,
) {
    val paper = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val view = LocalView.current
    val pull = remember(density, view) {
        with(density) {
            ReciterPickerPull(
                maxPullPx = ReciterPickerMaxPull.toPx(),
                closeAtPx = ReciterPickerCloseAt.toPx(),
                flingPx = ReciterPickerCloseFling.toPx(),
                view = view,
                onClose = onPulledClosed,
            )
        }
    }
    // The rows as the picker opened. Choosing a voice that drops the playing,
    // non-favourite one from the picks must not pull its row out from under
    // the finger while the nuqta settles and the panel folds.
    var opened by remember { mutableStateOf(picks.favorites) }
    LaunchedEffect(shown) {
        if (shown) {
            // Raised again (perhaps mid-fold after a pull): fresh rows, panel back at rest.
            opened = picks.favorites
            pull.settle()
        }
    }
    val rows = reciterPickerRows(opened = opened, current = picks.favorites)
    Column(
        Modifier
            .fillMaxWidth()
            // Capped as a whole: dissolve, heading and list together.
            .heightIn(max = maxHeight)
            // Solid paper to the touch as well as the eye: a tap on the
            // heading, the dissolve or the margins never reaches the page below.
            .pointerInput(Unit) {}
            // The whole panel rides the pull and slides behind the bar's body,
            // fully opaque: it moves, it never fades. Drawn translated only,
            // so the list keeps measuring the finger in still coordinates.
            .drawWithContent {
                translate(top = pull.offset) {
                    // Paper continues below the panel, hidden behind the bar's body,
                    // so the spring-back's small overshoot never opens a gap above the bar.
                    drawRect(
                        color = paper,
                        topLeft = Offset(0f, size.height),
                        size = Size(size.width, ReciterPickerUnderlap.toPx()),
                    )
                    this@drawWithContent.drawContent()
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(ReciterPickerDissolve)
                .background(Brush.verticalGradient(oneSpace(listOf(paper.copy(alpha = 0f), paper)))),
        )
        // A small heading marks where the panel begins: the same section
        // label main Settings sets over its favourites.
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .background(paper),
        ) {
            Box(
                Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(start = 28.dp, end = 28.dp, bottom = 2.dp),
            ) {
                SectionLabel("Reciter")
            }
        }
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .background(paper)
                // Rows dissolve into the paper at both edges as they scroll.
                .verticalFadingEdges(
                    color = paper,
                    top = ReciterPickerEdgeFade,
                    bottom = ReciterPickerEdgeFade,
                )
                .nestedScroll(pull),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // At rest the first and last rows' ink sits clear of the
                    // edge fades; only rows scrolling past them dissolve.
                    .padding(horizontal = 28.dp, vertical = ReciterPickerEdgeFade - 8.dp),
            ) {
                rows.forEach { reciter ->
                    ReciterChoiceRow(
                        reciter = reciter,
                        selected = reciter.id == picks.selectedId,
                        onSelect = { onSelect(reciter) },
                    )
                }
                ShowAllRecitersLink(total = picks.total, onClick = onViewAll)
            }
        }
    }
}

/**
 * The reciter button while it raises the picker: the name (or **Close**)
 * then an arrow that turns over.
 *
 * Everything moves in the draw phase on one clock, never in layout. The row
 * keeps the width of the wider label throughout, so nothing re-measures or
 * re-centres per frame (that rounding is what made the swap stutter). What
 * animates is a window over the two stacked labels: it eases from one
 * label's width to the other's, its edges feather mid-swap so a long name
 * reveals from the middle out rather than being sheared, the labels cross
 * with overlap so ink never leaves the band, and the arrow slides with the
 * window's edge as it turns.
 */
@Composable
private fun ReciterToggleRow(
    name: String,
    expanded: Boolean,
    pressed: Boolean,
    pressColor: Color,
) {
    val style = MaterialTheme.typography.labelMedium
    val ink = QuranTheme.ink.muted
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val nameWidth = remember(name, style, density) {
        measurer.measure(name, style, maxLines = 1).size.width.toFloat()
    }
    val closeWidth = remember(style, density) {
        measurer.measure(CloseLabel, style, maxLines = 1).size.width.toFloat()
    }
    val slack = with(density) { LabelSlack.toPx() }
    val boxDp = with(density) { (maxOf(nameWidth, closeWidth) + 2 * slack).toDp() }
    // Read only inside draw/layer lambdas: a swap never recomposes.
    val swap = animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(ReciterPickerOpenMs, easing = FastOutSlowInEasing),
        label = "reciterToggle",
    )
    val boxWidth = remember { mutableFloatStateOf(0f) }
    fun window(): Float {
        val box = boxWidth.floatValue
        val from = minOf(nameWidth + 2 * slack, box)
        val to = minOf(closeWidth + 2 * slack, box)
        return from + (to - from) * swap.value
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .drawBehind {
                if (!pressed) return@drawBehind
                // The wash hugs the visible label and arrow, not the reserved width.
                val inset = (boxWidth.floatValue - window()) / 2f
                drawRoundRect(
                    color = pressColor,
                    topLeft = Offset(inset, 0f),
                    size = Size(size.width - 2f * inset, size.height),
                    cornerRadius = CornerRadius(size.height / 2f),
                )
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(boxDp)
                .onSizeChanged { boxWidth.floatValue = it.width.toFloat() }
                // Always its own small layer: switching compositing on and
                // off at a swap's ends would cost a frame each time.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    if (w <= 0f) return@drawWithContent
                    val win = window()
                    val left = ((w - win) / 2f).coerceAtLeast(0f)
                    val right = w - left
                    val f = (LabelFeather.toPx() * sin(PI.toFloat() * swap.value))
                        .coerceAtMost(win / 2f)
                    if (left < 0.5f && f < 0.5f) return@drawWithContent
                    drawRect(
                        brush = Brush.horizontalGradient(
                            *oneSpace(
                                0f to Color.Transparent,
                                left / w to Color.Transparent,
                                (left + f) / w to Color.Black,
                                (right - f) / w to Color.Black,
                                right / w to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            Text(
                text = name,
                style = style,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .graphicsLayer { alpha = 1f - swapEase(swap.value / 0.7f) },
            )
            Text(
                text = CloseLabel,
                style = style,
                color = ink,
                maxLines = 1,
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .graphicsLayer { alpha = swapEase((swap.value - 0.3f) / 0.7f) },
            )
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowUp,
            contentDescription = null,
            tint = QuranTheme.ink.furniture,
            modifier = Modifier
                .padding(start = ReciterChevronGap)
                .size(ReciterChevronSize)
                .offset(y = (-1).dp)
                .graphicsLayer {
                    rotationZ = 180f * swap.value
                    // Rides the window's right edge, so it sits beside the label.
                    translationX = -(boxWidth.floatValue - window()) / 2f
                },
        )
    }
}

private const val CloseLabel = "Close"

/** Smoothstep on 0..1, clamped: the labels' overlapping cross. */
private fun swapEase(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * Whether the reciter picker is showing: [state] asks for it and the bar can
 * take it ([available]: its band is not an error or the Ink Lab, and the bar
 * takes taps). When it can't, the picker folds rather than waiting hidden
 * open. Back folds it too.
 */
@Composable
internal fun rememberReciterPickerShown(state: ReciterPickerState, available: Boolean): Boolean {
    LaunchedEffect(available) { if (!available) state.open = false }
    val shown = state.open && available
    BackHandler(enabled = shown) { state.open = false }
    return shown
}

/**
 * The favourite-reciter panel rising out of a player bar: solid paper that
 * slides up from behind the bar and back down behind it (never a fade). The
 * caller draws its bar after this, so the panel retracts underneath it.
 */
@Composable
internal fun ReciterPickerRise(
    state: ReciterPickerState,
    shown: Boolean,
    picks: ReciterQuickPicks?,
    maxHeight: Dp,
    onSelectReciter: (Reciter) -> Unit,
    onViewAllReciters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    // A choice folds the picker after a beat; any other close or reopen
    // cancels that pending fold so it never shuts a picker raised again.
    var settleJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(shown) {
        settleJob?.cancel()
        settleJob = null
    }
    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = expandVertically(
            animationSpec = tween(ReciterPickerOpenMs, easing = FastOutSlowInEasing),
            expandFrom = Alignment.Bottom,
        ) + slideInVertically(
            animationSpec = tween(ReciterPickerOpenMs, easing = FastOutSlowInEasing),
        ) { it },
        exit = shrinkVertically(
            animationSpec = tween(ReciterPickerCloseMs, easing = FastOutSlowInEasing),
            shrinkTowards = Alignment.Bottom,
        ) + slideOutVertically(
            animationSpec = tween(ReciterPickerCloseMs, easing = FastOutSlowInEasing),
        ) { it },
    ) {
        if (picks != null) {
            ReciterQuickPicker(
                picks = picks,
                shown = shown,
                maxHeight = maxHeight,
                onSelect = { reciter ->
                    onSelectReciter(reciter)
                    // Let the nuqta move to the new voice before the list folds.
                    settleJob?.cancel()
                    settleJob = scope.launch {
                        delay(ReciterPickerSettleMs)
                        state.open = false
                    }
                },
                onViewAll = {
                    state.open = false
                    onViewAllReciters()
                },
                onPulledClosed = { state.open = false },
            )
        }
    }
}


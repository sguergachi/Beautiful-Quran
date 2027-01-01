package com.beautifulquran.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.dp
import com.beautifulquran.playback.PlayerUiState
import com.beautifulquran.ui.reader.InkLabPanel
import com.beautifulquran.ui.reader.PlayPauseGlyph
import com.beautifulquran.ui.reader.RepeatGlyph
import com.beautifulquran.ui.reader.SkipButton
import com.beautifulquran.ui.reader.SkipOutwardTap
import com.beautifulquran.ui.reader.SpeedGlyph
import com.beautifulquran.ui.reader.repeatShown
import com.beautifulquran.ui.reader.speedActive
import com.beautifulquran.ui.reader.speedLabel
import com.beautifulquran.ui.reader.InkLabToggleButton
import com.beautifulquran.ui.reader.ReciterNameButton
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.FloatingPaperEnter
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.lining

/** Extra list padding so the last surah rows clear the floating transport. */
val FloatingPlaybackListClearance: Dp = 96.dp

/** Fallback paper kept clear for the continue pill before its first measure. */
val ContinuePillListClearance: Dp = 64.dp

/** Air between the continue pill and the transport (or gesture inset) below it. */
val ContinuePillGap: Dp = 8.dp

/**
 * Dismissal sweep, matching the shared enter's full travel. The transport
 * leaves as one opaque sheet instead of dissolving in place, so it uncovers
 * the rows beneath rather than smearing over them. The list inset eases
 * over exactly this long with the same easing, so the whole assembly
 * travels as one.
 */
internal const val HomeFloatExitMs = 260

/**
 * How far the paper stack may leave the cover before the float starts its
 * exit (and how close it must return before the enter). Tuned so the slide
 * plays while the chapter sheet is still mostly on screen.
 */
const val FloatingPlaybackCoverVisibleMaxPage = 0.45f

/**
 * Paper-native floating transport for the chapter list. Same controls as the
 * reader's embedded [com.beautifulquran.ui.reader.PlayerBar], but it lives as
 * quiet ink over the cover sheet — no card, elevation, or border — and slides
 * up only while a verse is loaded (playing or paused mid-session) and the
 * chapter-selection page is in view. Its now-playing reference is a quiet
 * green return pill under the reciter, then the transport, with the same
 * 4 dp foot as the reader bar. The home scaffold already keeps this paper
 * above the navigation bar, so the bar does not add that inset again, and
 * it does not take the ornaments' 10 dp foot. An opaque paper [Surface]
 * masks the list beneath, matching the embedded bar. Enter shares
 * [com.beautifulquran.ui.theme.FloatingPaperEnter]; exit sweeps the whole
 * sheet down ([HomeFloatExitMs]) to uncover the rows instead of dissolving
 * over them. A quiet Close dismisses
 * the session so the bar leaves with that sweep.
 */
@Composable
fun FloatingPlaybackControl(
    visible: Boolean,
    state: PlayerUiState,
    chapterLabel: String,
    ayahLabel: String,
    reciterName: String,
    onOpenNowPlaying: () -> Unit,
    onReciterClick: () -> Unit,
    onDismissError: () -> Unit,
    onPlayPause: () -> Unit,
    onFastBackward: () -> Unit,
    onFastForward: () -> Unit,
    onRepeatClick: () -> Unit,
    onSpeed: () -> Unit,
    onClose: () -> Unit,
    inkLabAvailable: Boolean = false,
    inkLabOpen: Boolean = false,
    onInkLabClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = FloatingPaperEnter,
        exit = slideOutVertically(animationSpec = tween(HomeFloatExitMs)) { it },
        modifier = modifier,
    ) {
        Surface(color = MaterialTheme.colorScheme.background) {
            // Paper runs to the screen edge. The navigation inset sits inside
            // it, under the 4 dp foot, so the transport stays above the
            // home gesture bar.
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    Box(Modifier.fillMaxWidth()) {
                        if (inkLabOpen && state.error == null) {
                            InkLabPanel(
                                modifier = Modifier.padding(start = 40.dp, end = 44.dp),
                            )
                        } else {
                            ReciterNameButton(
                                name = reciterName,
                                notice = state.error,
                                onDismissNotice = onDismissError,
                                noticeDismissAtStart = true,
                                onClick = onReciterClick,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = if (state.error != null) 0.dp else 48.dp),
                            )
                        }
                        if (inkLabAvailable && state.error == null) {
                            InkLabToggleButton(
                                expanded = inkLabOpen,
                                onClick = onInkLabClick,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        }
                    }
                    ReturnToAyahPill(
                        chapterLabel = chapterLabel,
                        ayahLabel = ayahLabel,
                        onClick = onOpenNowPlaying,
                    )
                    // As in PlayerBar: the skips' outward reach is absorbed by
                    // the outer gaps, so the row's width stays as it was.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 4.dp),
                    ) {
                        QuietButton(onClick = onRepeatClick, modifier = Modifier.size(48.dp)) {
                            RepeatGlyph(
                                shown = state.repeatShown,
                                rest = QuranTheme.ink.furniture,
                                lit = MaterialTheme.colorScheme.primary,
                                size = 24.dp,
                            )
                        }
                        SkipButton(
                            forward = false,
                            label = "Fast backward",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = onFastBackward,
                            modifier = Modifier.height(48.dp),
                            outwardTap = SkipOutwardTap,
                        )
                        Spacer(Modifier.width(12.dp))
                        QuietButton(onClick = onPlayPause, modifier = Modifier.size(56.dp)) {
                            PlayPauseGlyph(
                                playing = state.offersPause,
                                buffering = state.awaitingSound,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        SkipButton(
                            forward = true,
                            label = "Fast forward",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = onFastForward,
                            modifier = Modifier.height(48.dp),
                            outwardTap = SkipOutwardTap,
                        )
                        QuietButton(
                            onClick = onSpeed,
                            modifier = Modifier.size(48.dp),
                        ) {
                            SpeedGlyph(
                                speed = state.speed,
                                label = state.speedLabel,
                                active = state.speedActive,
                                rest = QuranTheme.ink.furniture,
                                lit = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
                QuietButton(
                    onClick = onClose,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 4.dp, top = 2.dp)
                        .size(40.dp),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close playback",
                        tint = QuranTheme.ink.furniture,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Cover-sheet float is shown only while a verse is loaded **and** the paper
 * stack is still on (or returning to) chapter selection. [coverSheetVisible]
 * is driven from the stack page so enter/exit play across open/close.
 * [searchActive] (field focused or a query on the sheet) keeps the transport
 * off the paper until search mode is dismissed.
 */
/** Quiet green stadium: chapter · ayah, returning to that verse. */
@Composable
internal fun ReturnToAyahPill(
    chapterLabel: String,
    ayahLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** A quiet × left of the pill, for a pill that can be put away. */
    onDismiss: (() -> Unit)? = null,
    dismissDescription: String = "Dismiss",
) {
    val labelStyle = MaterialTheme.typography.titleMedium
    // The capitals' midline, above the baseline. The wash centres on it and
    // the arrow hangs on it: the line box carries the face's deep descender
    // room, so centring the box rode the words high and hung the arrow low.
    val capMiddle = with(LocalDensity.current) { (labelStyle.fontSize * CAP_MIDDLE_EM).roundToPx() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        // Uneven on purpose: the reciter's name is small and quiet, so
        // equal air above reads as more than the air over the transport.
        modifier = modifier
            .padding(top = 2.dp, bottom = 6.dp)
            .background(
                QuranTheme.accents.greenWash,
                RoundedCornerShape(50),
            ),
    ) {
        if (onDismiss != null) {
            val mark = QuranTheme.ink.quiet
            Canvas(
                Modifier
                    .size(44.dp)
                    .quietClickable(role = Role.Button, onClick = onDismiss)
                    .semantics { this.contentDescription = dismissDescription },
            ) {
                val arm = 4.dp.toPx()
                val stroke = 1.6.dp.toPx()
                val c = center
                drawLine(mark, c + Offset(-arm, -arm), c + Offset(arm, arm), stroke, StrokeCap.Round)
                drawLine(mark, c + Offset(-arm, arm), c + Offset(arm, -arm), stroke, StrokeCap.Round)
            }
            Box(
                Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(QuranTheme.accents.greenQuiet.copy(alpha = 0.55f)),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .quietClickable(onClick = onClick)
                .padding(horizontal = 18.dp)
                .centreCapsVertically(padding = 8.dp, capMiddle = capMiddle)
                .semantics {
                    contentDescription = "Return to $chapterLabel · $ayahLabel"
                    role = Role.Button
                },
        ) {
            Text(
                text = chapterLabel,
                style = labelStyle,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline().widthIn(max = 200.dp),
            )
            Text(
                text = "  ·  ",
                style = labelStyle,
                color = QuranTheme.accents.greenQuiet,
                modifier = Modifier.alignByBaseline(),
            )
            // A reference like 7:35 stands on the name's baseline at cap height;
            // the book's old-style 3, 5 and 7 sank below it.
            Text(
                text = ayahLabel,
                style = labelStyle.lining(),
                color = QuranTheme.accents.greenInk,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .alignBy { it.measuredHeight / 2 + capMiddle }
                    .padding(start = 8.dp)
                    .size(18.dp),
            )
        }
    }
}

/** Half the book face's cap height (Junicode 0.663 em, EB Garamond 0.650 em). */
private const val CAP_MIDDLE_EM = 0.33f

/**
 * [padding] above and below, with the content nudged inside that height so the
 * capitals' midline — [capMiddle] px above its first baseline — sits at the
 * centre. Without a baseline it is plain vertical padding.
 */
private fun Modifier.centreCapsVertically(padding: Dp, capMiddle: Int): Modifier =
    layout { measurable, constraints ->
        val pad = padding.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = -2 * pad))
        val height = constraints.constrainHeight(placeable.height + 2 * pad)
        val baseline = placeable[FirstBaseline]
        val y = if (baseline == AlignmentLine.Unspecified) {
            pad
        } else {
            (height / 2 + capMiddle - baseline).coerceIn(0, (height - placeable.height).coerceAtLeast(0))
        }
        layout(placeable.width, height) { placeable.place(0, y) }
    }

internal fun shouldShowFloatingPlayback(
    nowPlayingPresent: Boolean,
    coverSheetVisible: Boolean,
    searchActive: Boolean = false,
): Boolean = nowPlayingPresent && coverSheetVisible && !searchActive

/**
 * Bottom paper the chapter list keeps clear of the transport. The pinned
 * chapter session wins while it owns a verse (or is sliding away); else
 * the continue pill while it floats (it only ever shows with the bar
 * down); else the floating bar while it is up; else just the gesture
 * inset. The caller animates
 * toward this target over the sweep length, so bar, fade band, and rows
 * travel as one instead of popping.
 *
 * The continue pill never stacks on the bar or the pinned session: it
 * stands down while either owns the paper.
 */
internal fun homeListBottomInset(
    pinnedSession: Boolean,
    pinnedHeight: Dp,
    floatingVisible: Boolean,
    floatingHeight: Dp,
    navigationBottom: Dp,
    continueVisible: Boolean = false,
    continueHeight: Dp = 0.dp,
): Dp {
    if (pinnedSession) {
        return pinnedHeight.takeIf { it > 0.dp } ?: FloatingPlaybackListClearance
    }
    if (!continueVisible) {
        return if (floatingVisible) floatingHeight else navigationBottom
    }
    // The pill only shows with the transport off, so it carries its own
    // navigation-bars pad: its measured height already clears the gesture
    // inset.
    val pill = continueHeight.takeIf { it > 0.dp }
        ?: (ContinuePillListClearance + navigationBottom)
    return pill + ContinuePillGap
}

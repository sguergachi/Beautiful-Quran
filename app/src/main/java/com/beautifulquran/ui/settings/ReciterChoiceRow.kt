package com.beautifulquran.ui.settings

import com.beautifulquran.ui.theme.fitOneLine
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.beautifulquran.ui.theme.QuranTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import com.beautifulquran.ui.theme.RowChoiceMs
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.ui.theme.InkNuqta
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.ui.theme.sized
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.PaperPhysics
import com.beautifulquran.ui.theme.paperSelectHaptic
import com.beautifulquran.ui.theme.paperToggleHaptic
import com.beautifulquran.ui.theme.quietClickable
import kotlin.math.roundToInt

internal enum class ReciterRowKind {
    /** A reciter with one recording; the row chooses it. */
    Voice,

    /** A reciter with several; the row unfolds them as it chooses one. */
    Group,

    /** One of a group's recordings, named by its style. */
    Style,
}

/** One voice line: a calligraphic nuqta selects; optional gilding keeps it close. */
@Composable
internal fun ReciterChoiceRow(
    reciter: Reciter,
    selected: Boolean,
    onSelect: () -> Unit,
    favorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null,
    /** The voice's facts on a second line, so all rows share one height. */
    detail: AnnotatedString? = null,
    /** Where in [detail] the chosen voice's own style begins: the play mark stands
     * right before it, so of two styles it is clear which one plays. */
    playsAt: Int = 0,
    /** Off on a chosen reciter whose styles stand open: the style in use has the mark. */
    plays: Boolean = selected,
    /** While [detail] asks, in red, whether to delete: what a tap on it does. */
    onDetail: (() -> Unit)? = null,
    /** What the row is called, when that is not the reciter: a style, under a
     * reciter's name that already stands above it. */
    title: AnnotatedString = AnnotatedString(reciter.name),
    /** What TalkBack calls the voice where [title] or the name alone would not say which. */
    spokenName: String = reciter.name,
    kind: ReciterRowKind = ReciterRowKind.Voice,
    /** The full Reciters list's portrait, standing where the nuqta would; the
     * page then marks the chosen voice, with a wash (`inkBlockWash`). */
    portrait: (@Composable () -> Unit)? = null,
    /** Said by TalkBack with the row: what its portrait shows and no line spells out. */
    note: String? = null,
    /** How large the nuqta is cut; the player's picker sets a smaller one. */
    nuqtaDp: Float = LocalNuqtaParams.current.sizeDp,
    /** With a [portrait]: the page's margin on either side, which
     * the row's own tap runs out over to the edges of the sheet. */
    pageMargin: Dp = 0.dp,
    /** When set, [trailing] is a button that opens the voice's chapters (the
     * Reciters page), named [openLabel] for TalkBack. A tap anywhere else on
     * the row still chooses the voice. */
    onOpen: (() -> Unit)? = null,
    openLabel: String? = null,
    /** At the right edge, centred on the whole voice, in a column of its
     * own that every line keeps clear of: the Reciters page's disclosure
     * chevron, the same mark on every voice. */
    trailing: (@Composable () -> Unit)? = null,
) {
    val view = LocalView.current
    val choose = {
        // A group's row may only be folding; the page says when it chooses.
        if (!selected && kind != ReciterRowKind.Group) view.paperSelectHaptic()
        onSelect()
    }
    // Unselected voices sit on the secondary rung, not a 55 % fade: they are
    // live choices and must not read as disabled (#897).
    val nameInk by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSurface else QuranTheme.ink.secondary,
        animationSpec = tween(RowChoiceMs),
        label = "reciterInk",
    )
    // Rows keep one height (#897): every voice carries its facts on a second
    // line, so no row is taller than another.
    // Nuqta and star centre on the measured text block.
    // A style stands a rung under the reciter's name it belongs to.
    val nameStyle = if (kind == ReciterRowKind.Style) {
        MaterialTheme.typography.bodyMedium
    } else {
        MaterialTheme.typography.bodyLarge
    }
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            // The tap runs out over the sheet's margins to its edges and half
            // the gap to its neighbours, as far as the page's wash does.
            .then(
                if (portrait != null) {
                    Modifier
                        .bleed(pageMargin, RowBleedYDp.dp)
                        .semantics {
                            this.selected = selected
                            if (note != null) stateDescription = note
                        }
                        .quietClickable(
                            role = if (kind == ReciterRowKind.Group) Role.Button else Role.RadioButton,
                            onClick = choose,
                        )
                        .padding(horizontal = pageMargin, vertical = RowBleedYDp.dp)
                } else {
                    Modifier
                        .semantics { this.selected = selected }
                        .quietClickable(role = Role.RadioButton, onClick = choose)
                },
            )
            // A style's ring brings its own 48 dp of air.
            .padding(vertical = if (kind == ReciterRowKind.Style) 2.dp else 8.dp),
        content = {
            if (portrait != null) {
                Box(
                    Modifier
                        .layoutId(PortraitSlot)
                        .padding(end = ReciterPortraitGapDp.dp),
                ) { portrait() }
            } else {
                Box(Modifier.layoutId(NuqtaSlot)) { InkNuqta(selected = selected, params = LocalNuqtaParams.current.sized(nuqtaDp)) }
            }
            // The play mark stands right before the word that names the chosen
            // recording's style: in the facts under a reciter, or, where the row
            // is a style, its title.
            val there = animateFloatAsState(
                if (portrait != null && plays) 1f else 0f,
                tween(RowChoiceMs),
                label = "plays",
            )
            val marked by remember { derivedStateOf { there.value > 0f } }
            Row(Modifier.layoutId(NameSlot)) {
                if (marked && kind == ReciterRowKind.Style) PlaysMark(there, nameStyle.fontSize)
                Text(
                    text = title,
                    style = nameStyle,
                    fontWeight = FontWeight.Medium,
                    color = nameInk,
                    maxLines = 1,
                    // One height per row (#897), so a long name at a large text
                    // size is set down to fit instead of losing its surname.
                    autoSize = fitOneLine(nameStyle.fontSize),
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignBy(FirstBaseline),
                )
            }
            if (detail != null) {
                val style = MaterialTheme.typography.labelSmall
                val inFacts = marked && kind != ReciterRowKind.Style
                // The line is only cut while the mark stands in it, and the mark
                // leaves from where it stood.
                val held = remember { intArrayOf(0) }
                if (plays) held[0] = playsAt
                val cut = if (inFacts) held[0].coerceIn(0, detail.length) else 0
                Row(Modifier.layoutId(StyleSlot)) {
                    @Composable
                    fun fact(text: AnnotatedString) = Text(
                        text = text,
                        style = style,
                        // A fact under a name: the same rung as Settings' row notes.
                        color = if (onDetail != null) lettingGoInk() else QuranTheme.ink.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alignBy(FirstBaseline).then(
                            if (onDetail == null) {
                                Modifier
                            } else {
                                Modifier.pointerInput(Unit) { detectTapGestures { onDetail() } }
                            },
                        ),
                    )
                    if (cut > 0) fact(detail.subSequence(0, cut))
                    if (inFacts) PlaysMark(there, style.fontSize, midLine = cut > 0)
                    fact(detail.subSequence(cut, detail.length))
                }
            }
            if (trailing != null) {
                Box(
                    if (onOpen == null) {
                        Modifier.layoutId(TrailingSlot)
                    } else {
                        // Its own wide target, running past the mark without
                        // taking room from the name.
                        Modifier
                            .layoutId(TrailingSlot)
                            .bleed(OpenBleedXDp.dp, OpenBleedYDp.dp)
                            .semantics { contentDescription = "$openLabel of $spokenName" }
                            .quietClickable(role = Role.Button, onClick = onOpen)
                            .padding(horizontal = OpenBleedXDp.dp, vertical = OpenBleedYDp.dp)
                    },
                ) { trailing() }
            }
            if (favorite != null && onToggleFavorite == null) {
                // Only told, not asked: one of the group's styles is starred,
                // and the star to press is on the style itself. It fades as the
                // group unfolds and that one comes into view.
                val told by animateFloatAsState(
                    if (favorite) 1f else 0f,
                    if (favorite) PaperPhysics.ink() else PaperPhysics.inkOut(),
                    label = "told star",
                )
                if (told > 0f) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Starred",
                        tint = LocalQuranAccents.current.gold,
                        modifier = Modifier
                            .layoutId(StarSlot)
                            .padding(start = StarGapDp.dp)
                            .size(StarGlyphDp.dp)
                            .graphicsLayer { alpha = told },
                    )
                }
            } else if (favorite != null && onToggleFavorite != null) {
                val gold = LocalQuranAccents.current.gold
                Box(
                    modifier = Modifier
                        .layoutId(StarSlot)
                        .size(48.dp)
                        .semantics {
                            contentDescription = if (favorite) {
                                "Remove $spokenName from favorites"
                            } else {
                                "Add $spokenName to favorites"
                            }
                            toggleableState = if (favorite) {
                                ToggleableState.On
                            } else {
                                ToggleableState.Off
                            }
                        }
                        .quietClickable(role = Role.Checkbox) {
                            view.paperToggleHaptic(!favorite)
                            onToggleFavorite()
                        },
                    // A mark set right after the name, as a bookmark on a
                    // title; its target runs on past the glyph.
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Icon(
                        imageVector = if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = null,
                        tint = if (favorite) {
                            gold
                        } else {
                            // Always there and one tap away, but fainter on the
                            // rows not chosen: seventeen at full strength hid
                            // which one was.
                            MaterialTheme.colorScheme.onSurfaceVariant
                                .copy(alpha = if (selected) 0.35f else 0.22f)
                        },
                        modifier = Modifier
                            .padding(start = StarGapDp.dp)
                            .size(StarGlyphDp.dp),
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        // The portrait carries its own gap to the name in its padding.
        val gap = if (portrait == null) 16.dp.roundToPx() else 0
        // One leading mark: the portrait (with its own gap) or the nuqta.
        val mark = measurables.first { it.layoutId == NuqtaSlot || it.layoutId == PortraitSlot }
            .measure(loose)
        val starMeasurable = measurables.firstOrNull { it.layoutId == StarSlot }
        val trailingPlaceable = measurables.firstOrNull { it.layoutId == TrailingSlot }?.measure(loose)
        val textX = mark.width + gap
        val fullWidth = (constraints.maxWidth - textX).coerceAtLeast(0)
        // The trailing column is its own: every line keeps 12 dp clear of it.
        val trailingReserve = trailingPlaceable?.let { it.width + 12.dp.roundToPx() } ?: 0
        val textWidth = (fullWidth - trailingReserve).coerceAtLeast(0)
        // The star follows the name; the name gives up the glyph's room.
        val starReserve = if (starMeasurable != null) (StarGapDp + StarGlyphDp).dp.roundToPx() else 0
        val name = measurables.first { it.layoutId == NameSlot }
            .measure(Constraints(maxWidth = (textWidth - starReserve).coerceAtLeast(0)))
        // Its 48 dp target runs on past the glyph, but never into the
        // trailing column: a long name's star must not take the chevron's taps.
        val star = starMeasurable?.measure(
            if (trailingPlaceable == null) {
                loose
            } else {
                loose.copy(maxWidth = (textWidth - name.width).coerceAtLeast(starReserve))
            },
        )
        val style = measurables.firstOrNull { it.layoutId == StyleSlot }
            ?.measure(Constraints(maxWidth = textWidth))
        // The row is its text block; the star's 48 dp target may overhang it
        // into the row padding rather than set the pitch.
        val block = name.height + (style?.height ?: 0)
        // A wide nuqta target may overhang the row padding; the mark sets no pitch.
        val height = maxOf(block, mark.height)
        layout(constraints.maxWidth, height) {
            val textY = (height - block) / 2
            mark.place(0, (height - mark.height) / 2)
            name.place(textX, textY)
            style?.place(textX, textY + name.height)
            trailingPlaceable?.place(
                constraints.maxWidth - trailingPlaceable.width,
                (height - trailingPlaceable.height) / 2,
            )
            star?.place(textX + name.width, textY + (name.height - star.height) / 2)
        }
    }
}

/**
 * The play triangle before the chosen voice's style: this is the one you will
 * hear. A mark and not a button, so it stands on the line like a capital, as
 * tall as one and level with it (the line's own box hangs lower than its
 * letters), and the row around it takes the tap. It makes its own room as it
 * inks in.
 */
@Composable
private fun RowScope.PlaysMark(there: State<Float>, textSize: TextUnit, midLine: Boolean = false) {
    val ink = MaterialTheme.colorScheme.primary
    val capital = with(LocalDensity.current) { (textSize * CapitalEm).toPx() }
    Canvas(
        Modifier
            .alignBy { it.measuredHeight }
            .layout { measurable, _ ->
                val mark = capital.roundToInt()
                val placeable = measurable.measure(Constraints.fixed(mark, mark))
                // After a word it stands off that word's space as well.
                val lead = if (midLine) mark * PlaysMarkLead * there.value else 0f
                layout((lead + mark * PlaysMarkRoom * there.value).roundToInt(), mark) {
                    placeable.place(lead.roundToInt(), 0)
                }
            }
            .graphicsLayer { alpha = there.value },
    ) {
        // Its corners are rounded by a pen, as the rings' own marks are.
        val pen = 1.5.dp.toPx()
        val edge = pen / 2f
        val triangle = Path().apply {
            moveTo(edge, edge)
            lineTo(size.width - edge, size.height / 2f)
            lineTo(edge, size.height - edge)
            close()
        }
        drawPath(triangle, ink)
        drawPath(triangle, ink, style = Stroke(pen, join = StrokeJoin.Round))
    }
}

/** Draws [this] that much larger on every side without taking the room. */
internal fun Modifier.bleed(x: Dp, y: Dp): Modifier = layout { measurable, constraints ->
    val dx = x.roundToPx()
    val dy = y.roundToPx()
    val placeable = measurable.measure(constraints.offset(dx * 2, dy * 2))
    layout(placeable.width - 2 * dx, placeable.height - 2 * dy) { placeable.place(-dx, -dy) }
}

private const val OpenBleedXDp = 28
private const val OpenBleedYDp = 21
private const val RowBleedYDp = 3
/** The height of a capital in the app's serifs, in ems. */
private const val CapitalEm = 0.66f

/** The play mark and the space after it, in marks. */
private const val PlaysMarkRoom = 1.6f
private const val PlaysMarkLead = 0.25f
private const val StarGapDp = 6
private const val StarGlyphDp = 18
internal const val ReciterPortraitSizeDp = 46
internal const val ReciterPortraitGapDp = 16
private const val NuqtaSlot = "nuqta"
private const val PortraitSlot = "portrait"
private const val NameSlot = "name"
private const val StyleSlot = "style"
private const val StarSlot = "star"
private const val TrailingSlot = "trailing"

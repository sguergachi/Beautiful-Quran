package com.beautifulquran.ui.settings

import com.beautifulquran.ui.theme.fitOneLine
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import com.beautifulquran.ui.theme.QuranTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import com.beautifulquran.ui.theme.RowChoiceMs
import com.beautifulquran.ui.theme.inkRowWash
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.ui.theme.InkNuqta
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.paperSelectHaptic
import com.beautifulquran.ui.theme.paperToggleHaptic
import com.beautifulquran.ui.theme.quietClickable

/** One voice line: a calligraphic nuqta selects; optional gilding keeps it close. */
@Composable
internal fun ReciterChoiceRow(
    reciter: Reciter,
    selected: Boolean,
    onSelect: () -> Unit,
    favorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null,
    /** The full list sets every voice's facts on a second line (style, audio
     * quality, source) so all rows share one height; the player's picker
     * stays one line. */
    detail: String? = null,
    /** The full Reciters list's portrait, standing where the nuqta would; a
     * band ruled across the page then marks the chosen voice. */
    portrait: (@Composable () -> Unit)? = null,
    /** Said by TalkBack with the row: what its portrait shows and no line spells out. */
    note: String? = null,
    /** With a [portrait]: the page's margin on either side, which the band and
     * the row's own tap run out over to the edges of the sheet. */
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
        if (!selected) view.paperSelectHaptic()
        onSelect()
    }
    // Unselected voices sit on the secondary rung, not a 55 % fade: they are
    // live choices and must not read as disabled (#897).
    val nameInk by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSurface else QuranTheme.ink.secondary,
        animationSpec = tween(RowChoiceMs),
        label = "reciterInk",
    )
    // Rows keep one height (#897): on the full list every voice carries its
    // facts on a second line, so no row is taller than another; on Settings
    // and the player's picker no facts are shown and rows are one line.
    // Nuqta and star centre on the measured text block.
    val washInk = MaterialTheme.colorScheme.primary
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            // The chosen voice is ruled across the page in green, out over the
            // sheet's margins to its edges and half the gap to its neighbours.
            .then(
                if (portrait != null) {
                    Modifier
                        .bleed(pageMargin, WashBleedYDp.dp)
                        .semantics {
                            this.selected = selected
                            if (note != null) stateDescription = note
                        }
                        .quietClickable(role = Role.RadioButton, onClick = choose)
                        .inkRowWash(selected = selected, color = washInk)
                        .padding(horizontal = pageMargin, vertical = WashBleedYDp.dp)
                } else {
                    Modifier
                        .semantics { this.selected = selected }
                        .quietClickable(role = Role.RadioButton, onClick = choose)
                },
            )
            .padding(vertical = 8.dp),
        content = {
            if (portrait != null) {
                Box(
                    Modifier
                        .layoutId(PortraitSlot)
                        .padding(end = ReciterPortraitGapDp.dp),
                ) { portrait() }
            } else {
                Box(Modifier.layoutId(NuqtaSlot)) { InkNuqta(selected = selected) }
            }
            Text(
                text = reciter.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = nameInk,
                maxLines = 1,
                // One height per row (#897), so a long name at a large text
                // size is set down to fit instead of losing its surname.
                autoSize = fitOneLine(MaterialTheme.typography.bodyLarge.fontSize),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.layoutId(NameSlot),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    // A fact under a name: the same rung as Settings' row notes.
                    color = QuranTheme.ink.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.layoutId(StyleSlot),
                )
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
                            .semantics { contentDescription = "$openLabel of ${reciter.name}" }
                            .quietClickable(role = Role.Button, onClick = onOpen)
                            .padding(horizontal = OpenBleedXDp.dp, vertical = OpenBleedYDp.dp)
                    },
                ) { trailing() }
            }
            if (favorite != null && onToggleFavorite != null) {
                val gold = LocalQuranAccents.current.gold
                Box(
                    modifier = Modifier
                        .layoutId(StarSlot)
                        .size(48.dp)
                        .semantics {
                            contentDescription = if (favorite) {
                                "Remove ${reciter.name} from favorites"
                            } else {
                                "Add ${reciter.name} to favorites"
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
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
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

/** Draws [this] that much larger on every side without taking the room. */
private fun Modifier.bleed(x: Dp, y: Dp): Modifier = layout { measurable, constraints ->
    val dx = x.roundToPx()
    val dy = y.roundToPx()
    val placeable = measurable.measure(constraints.offset(dx * 2, dy * 2))
    layout(placeable.width - 2 * dx, placeable.height - 2 * dy) { placeable.place(-dx, -dy) }
}

private const val OpenBleedXDp = 28
private const val OpenBleedYDp = 21
private const val WashBleedYDp = 3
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

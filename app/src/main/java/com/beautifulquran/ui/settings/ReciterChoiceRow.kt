package com.beautifulquran.ui.settings

import com.beautifulquran.ui.theme.fitOneLine
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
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
     * quality, source) so all rows share one height; favourites stay one line. */
    detail: String? = null,
    /** Set under the facts in the names' column, running to the right edge:
     * the Reciters page's download line for this voice. */
    footer: (@Composable () -> Unit)? = null,
    /** When set, a tap on the voice opens its chapters (the Reciters page)
     * and only the nuqta chooses it; [openLabel] names that tap for TalkBack. */
    onOpen: (() -> Unit)? = null,
    openLabel: String? = null,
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
        label = "reciterInk",
    )
    // Rows keep one height (#897): on the full list every voice carries its
    // facts on a second line, so no row is taller than another; on Settings
    // and the player's picker no facts are shown and rows are one line.
    // Nuqta and star centre on the measured text block.
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onOpen == null) {
                    Modifier
                        .semantics { this.selected = selected }
                        .quietClickable(onClick = choose)
                } else {
                    Modifier
                        .quietClickable(onClick = onOpen)
                        .semantics { onClick(label = openLabel) { onOpen(); true } }
                },
            )
            .padding(vertical = 8.dp),
        content = {
            if (onOpen == null) {
                Box(Modifier.layoutId(NuqtaSlot)) { InkNuqta(selected = selected) }
            } else {
                // The nuqta is the choice: its own target runs over the gap
                // to the name and a touch height, set wider than its mark.
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .layoutId(NuqtaSlot)
                        .heightIn(min = 48.dp)
                        .semantics {
                            this.selected = selected
                            contentDescription = "Choose ${reciter.name}"
                        }
                        .quietClickable(role = Role.RadioButton, onClick = choose)
                        .padding(end = 16.dp),
                ) { InkNuqta(selected = selected) }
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
            if (footer != null) {
                Box(Modifier.layoutId(FooterSlot)) { footer() }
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
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        imageVector = if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = null,
                        tint = if (favorite) {
                            gold
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        // An own-target nuqta carries the gap to the name in its padding.
        val gap = if (onOpen == null) 16.dp.roundToPx() else 0
        val nuqta = measurables.first { it.layoutId == NuqtaSlot }.measure(loose)
        val star = measurables.firstOrNull { it.layoutId == StarSlot }?.measure(loose)
        // The star's 48 dp target draws its 22 dp glyph at the right edge; text
        // may run into the empty left of that target (12 dp clear of the glyph).
        val starReserve = if (star != null) (22 + 12).dp.roundToPx() else 0
        val textWidth = (constraints.maxWidth - nuqta.width - gap - starReserve).coerceAtLeast(0)
        val textConstraints = Constraints(maxWidth = textWidth)
        val name = measurables.first { it.layoutId == NameSlot }.measure(textConstraints)
        val style = measurables.firstOrNull { it.layoutId == StyleSlot }?.measure(textConstraints)
        // The row is its text block; the star's 48 dp target may overhang it
        // into the row padding rather than set the pitch.
        val block = name.height + (style?.height ?: 0)
        // A wide nuqta target may overhang the row padding; the mark sets no pitch.
        val height = if (onOpen == null) maxOf(block, nuqta.height) else block
        val textX = nuqta.width + gap
        val footer = measurables.firstOrNull { it.layoutId == FooterSlot }
            ?.measure(Constraints(maxWidth = (constraints.maxWidth - textX).coerceAtLeast(0)))
        layout(constraints.maxWidth, height + (footer?.height ?: 0)) {
            val textY = (height - block) / 2
            nuqta.place(0, (height - nuqta.height) / 2)
            name.place(textX, textY)
            style?.place(textX, textY + name.height)
            footer?.place(textX, height)
            // Placed last so the star, not the footer's verb, takes a touch
            // where their targets meet at the right edge.
            star?.place(constraints.maxWidth - star.width, (height - star.height) / 2)
        }
    }
}

private const val NuqtaSlot = "nuqta"
private const val NameSlot = "name"
private const val StyleSlot = "style"
private const val StarSlot = "star"
private const val FooterSlot = "footer"

package com.beautifulquran.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beautifulquran.domain.TafsirKind
import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.tafsirBlocksShown
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.ScheherazadeFontFamily
import com.beautifulquran.ui.theme.TranslationFontFamily
import com.beautifulquran.ui.theme.forCaps
import com.beautifulquran.ui.theme.quietClickable

/**
 * A scholar's ḥāshiya under the verse (docs/ANNOTATIONS.md): upright book type, where the
 * reader's own note is maroon italic. Folded it is three lines; a tap unfolds it where it
 * stands, a page's worth at a time ([tafsirBlocksShown]), and a tap anywhere on it folds it.
 */
@Composable
internal fun VerseTafsir(
    passage: TafsirPassage,
    /** Taps so far: 0 is folded. */
    unfolds: Int,
    onUnfoldsChange: (Int) -> Unit,
    fontScale: Float,
    recess: () -> Float,
    /** While gathering, every tap chooses the verse instead. */
    onGatherTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val damped = 0.9f + 0.1f * fontScale
    val prose = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = TranslationFontFamily,
        fontSize = 15.sp * damped,
        lineHeight = 22.sp * damped,
        textDirection = TextDirection.Content,
    )
    val ink = QuranTheme.ink
    val step = onGatherTap ?: { onUnfoldsChange(unfolds + 1) }
    val fold = onGatherTap ?: { onUnfoldsChange(0) }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth().graphicsLayer { alpha = recess() },
    ) {
        Text(
            text = tafsirLabel(passage).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = TranslationFontFamily, letterSpacing = 1.2.sp,
            ).forCaps(),
            color = ink.muted,
            modifier = Modifier.fillMaxWidth().quietClickable(
                role = Role.Button,
                onClick = if (unfolds == 0) step else fold,
            ).padding(vertical = 4.dp),
        )
        if (unfolds == 0) {
            Text(
                text = passage.excerpt,
                style = prose,
                color = ink.secondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().quietClickable(onClick = step),
            )
            return@Column
        }
        val shown = tafsirBlocksShown(passage.blocks, unfolds)
        passage.blocks.take(shown).forEach { block ->
            Text(
                text = block.text,
                style = when (block.kind) {
                    TafsirKind.HEADING -> prose.copy(fontWeight = FontWeight.SemiBold)
                    TafsirKind.PARAGRAPH -> prose
                    TafsirKind.ARABIC -> prose.copy(
                        fontFamily = ScheherazadeFontFamily,
                        fontSize = 20.sp * damped,
                        lineHeight = 36.sp * damped,
                    )
                },
                color = if (block.kind == TafsirKind.HEADING) ink.body else ink.secondary,
                modifier = Modifier.fillMaxWidth().quietClickable(onClick = fold),
            )
        }
        Row {
            if (shown < passage.blocks.size) TafsirAction("Read on", step)
            TafsirAction("Fold", fold)
        }
    }
}

@Composable
private fun TafsirAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .quietClickable(role = Role.Button, onClick = onClick)
            .padding(top = 12.dp, bottom = 12.dp, end = 28.dp),
    )
}

/** Whose words these are, and which verses they explain when that is more than this one. */
internal fun tafsirLabel(passage: TafsirPassage): String =
    if (passage.fromAyah == passage.toAyah) "Ibn Kathir"
    else "Ibn Kathir · verses ${passage.fromAyah}–${passage.toAyah}"

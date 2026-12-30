package com.beautifulquran.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.source
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.TranslationFontFamily
import com.beautifulquran.ui.theme.forCaps
import com.beautifulquran.ui.theme.quietClickable

/**
 * A scholar's ḥāshiya under the verse (docs/ANNOTATIONS.md): its opening three lines, in upright
 * book type where the reader's own note is maroon italic. A tap opens the whole on [TafsirPage].
 */
@Composable
internal fun VerseTafsir(
    passage: TafsirPassage,
    fontScale: Float,
    recess: () -> Float,
    /** Given where in the window it stands, as fractions of it. */
    onTap: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val damped = 0.9f + 0.1f * fontScale
    val ink = QuranTheme.ink
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = recess() }
            .onGloballyPositioned { place[0] = it }
            .quietClickable(role = Role.Button) {
                val here = place[0]?.takeIf { it.isAttached }
                val window = here?.findRootCoordinates()?.size
                val center = here?.boundsInRoot()?.center
                onTap(
                    if (center == null || window == null) Offset(0.5f, 0.5f)
                    else Offset(center.x / window.width, center.y / window.height),
                )
            },
    ) {
        Text(
            text = tafsirLabel(passage).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = TranslationFontFamily, letterSpacing = 1.2.sp,
            ).forCaps(),
            color = ink.muted,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Text(
            text = passage.excerpt,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = TranslationFontFamily,
                fontSize = 15.sp * damped,
                lineHeight = 22.sp * damped,
                textDirection = TextDirection.Content,
            ),
            color = ink.secondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Whose words these are, and which verses they explain when that is more than this one. */
private fun tafsirLabel(passage: TafsirPassage): String =
    if (passage.fromAyah == passage.toAyah) passage.edition.source.scholar
    else "${passage.edition.source.scholar} · verses ${passage.fromAyah}–${passage.toAyah}"

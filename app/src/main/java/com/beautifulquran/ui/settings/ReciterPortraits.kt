package com.beautifulquran.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beautifulquran.R
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.RowChoiceMs

/**
 * A bust printed straight onto the sheet in the active theme's ink: no frame,
 * no backdrop. The [chosen] voice's is in full ink and every other is printed
 * pale, so one face on the page stands out before a word is read.
 *
 * The files are already cut out, set to one face size and exposure, and faded
 * at the shoulders by `tools/artwork/reciter_portraits.py`; add a voice there
 * rather than correcting its crop here.
 */
@Composable
internal fun ReciterPortrait(
    reciter: Reciter,
    kept: Float,
    chosen: Boolean,
    modifier: Modifier = Modifier,
    /** Its ring, which fades as the wheels below come out from under the portrait. */
    ringEnd: RingCarry.End? = null,
) {
    val strength = animateFloatAsState(
        if (chosen) 1f else UnchosenPrintAlpha,
        tween(RowChoiceMs),
        label = "portrait ink",
    )
    Box(
        modifier = modifier
            .size(ReciterPortraitSizeDp.dp)
            .ringEnd(ringEnd)
            .keptRing(
                kept,
                diameter = PortraitRingDp.dp,
                stroke = KeptRingStrokeDp.dp,
                whenEmpty = false,
                strength = { ringEnd?.ink() ?: 1f },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val portrait = reciterPortraitResource(reciter)
        if (portrait == null) {
            val style = MaterialTheme.typography.bodyLarge
            Text(
                text = reciterPortraitInitials(reciter.name),
                style = style,
                fontWeight = FontWeight.SemiBold,
                color = QuranTheme.ink.muted,
                // Capitals hang nothing under the line, so the line's middle
                // is below theirs: they come down to stand centred.
                modifier = Modifier
                    .graphicsLayer {
                        translationY = style.fontSize.toPx() * InitialsDropEm
                        alpha = strength.value
                    }
                    .clearAndSetSemantics { },
            )
        } else {
            PrintedPortrait(portrait, Modifier.graphicsLayer { alpha = strength.value })
        }
    }
}

@Composable
private fun PrintedPortrait(@DrawableRes portrait: Int, modifier: Modifier) {
    val paper = MaterialTheme.colorScheme.background
    val ink = QuranTheme.ink.body.compositeOver(paper)
    val lightPaper = paper.luminance() > DarkPaperLuminanceThreshold
    val shadowTone = if (lightPaper) ink else lerp(paper, ink, DarkPaperPortraitShadowLift)
    val highlightTone = if (lightPaper) paper else lerp(paper, ink, DarkPaperPortraitContrast)
    val print = remember(shadowTone, highlightTone) {
        ColorFilter.colorMatrix(reciterPortraitInkMatrix(shadowTone, highlightTone))
    }
    Image(
        painter = painterResource(portrait),
        contentDescription = null,
        colorFilter = print,
        // The faded shoulders overhang the slot, so the face can be larger
        // without setting the row's height or pushing the names along.
        modifier = modifier.requiredSize(PortraitPrintDp.dp),
    )
}

/** Maps image luminance onto a theme-matched print, preserving photo polarity. */
private fun reciterPortraitInkMatrix(shadow: Color, highlight: Color): ColorMatrix {
    val red = highlight.red - shadow.red
    val green = highlight.green - shadow.green
    val blue = highlight.blue - shadow.blue
    return ColorMatrix(
        floatArrayOf(
            red * LuminanceRed,
            red * LuminanceGreen,
            red * LuminanceBlue,
            0f,
            shadow.red * ChannelMaximum,
            green * LuminanceRed,
            green * LuminanceGreen,
            green * LuminanceBlue,
            0f,
            shadow.green * ChannelMaximum,
            blue * LuminanceRed,
            blue * LuminanceGreen,
            blue * LuminanceBlue,
            0f,
            shadow.blue * ChannelMaximum,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

private const val PortraitPrintDp = 56

/** Pale enough to stand back, strong enough to know the face by. */
private const val UnchosenPrintAlpha = 0.55f
internal const val PortraitRingDp = 60
private const val InitialsDropEm = 0.13f
private const val LuminanceRed = 0.2126f
private const val LuminanceGreen = 0.7152f
private const val LuminanceBlue = 0.0722f
private const val ChannelMaximum = 255f
private const val DarkPaperLuminanceThreshold = 0.5f
private const val DarkPaperPortraitShadowLift = 0.07f
private const val DarkPaperPortraitContrast = 0.86f

@DrawableRes
private fun reciterPortraitResource(reciter: Reciter): Int? = when (reciter.slug) {
    "Alafasy_128kbps" -> R.drawable.reciter_alafasy
    "Husary_64kbps", "Husary_Muallim_128kbps" -> R.drawable.reciter_husary
    "Abdul_Basit_Murattal_64kbps", "Abdul_Basit_Mujawwad_128kbps" ->
        R.drawable.reciter_abdul_basit
    "Minshawy_Murattal_128kbps", "Minshawy_Mujawwad_192kbps" -> R.drawable.reciter_minshawi
    "Abdurrahmaan_As-Sudais_192kbps" -> R.drawable.reciter_sudais
    "Saood_ash-Shuraym_128kbps" -> R.drawable.reciter_shuraim
    "Yasser_Ad-Dussary_128kbps" -> R.drawable.reciter_yasser
    "Saad_Al-Ghamdi_256kbps" -> R.drawable.reciter_saad
    "MaherAlMuaiqly128kbps" -> R.drawable.reciter_maher
    "Ahmed_Al-Ajmi_160kbps" -> R.drawable.reciter_ajmi
    "Ali_Al-Hudhaify_192kbps" -> R.drawable.reciter_hudhaify
    "Abu_Bakr_Ash-Shaatree_128kbps" -> R.drawable.reciter_shatri
    "Noreen_Siddiq_128kbps" -> R.drawable.reciter_siddique
    "Tawfeek_As-Sawaigh_128kbps" -> R.drawable.reciter_sawaigh
    "Mohammad_al_Tablaway_128kbps" -> R.drawable.reciter_tablawi
    "Fares_Abbad_192kbps" -> R.drawable.reciter_abbad
    "Hani_Rifai_192kbps" -> R.drawable.reciter_rifai
    else -> null
}

/** Uses the first and last name initials, ignoring Arabic name particles. */
private fun reciterPortraitInitials(name: String): String {
    val particles = Regex("^(?:ash|al|as|ar|ad|at|az|el)-", RegexOption.IGNORE_CASE)
    val words = name.split(Regex("\\s+"))
        .map { particles.replace(it, "") }
        .filter(String::isNotBlank)
    if (words.isEmpty()) return "?"
    val first = words.first().first().uppercaseChar()
    val last = words.last().first().uppercaseChar()
    return if (first == last) "$first" else "$first$last"
}

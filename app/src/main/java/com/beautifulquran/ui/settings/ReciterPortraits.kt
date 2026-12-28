package com.beautifulquran.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beautifulquran.R
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.ui.theme.QuranTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A small dodecagonal portrait printed in the active theme's ink on its paper. */
@Composable
internal fun ReciterPortrait(reciter: Reciter, modifier: Modifier = Modifier) {
    val portrait = reciterPortraitResource(reciter)
    if (portrait != null) {
        val paper = MaterialTheme.colorScheme.background
        val ink = QuranTheme.ink.body.compositeOver(paper)
        val lightPaper = paper.luminance() > DarkPaperLuminanceThreshold
        val shadowTone = if (lightPaper) ink else lerp(paper, ink, DarkPaperPortraitShadowLift)
        val highlightTone = if (lightPaper) paper else lerp(paper, ink, DarkPaperPortraitContrast)
        val crop = reciterPortraitCrop(reciter.slug)
        Box(
            modifier = modifier
                .size(ReciterPortraitSizeDp.dp)
                .clip(DodecagonalPortraitShape)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = DodecagonalPortraitShape,
                ),
        ) {
            Image(
                painter = painterResource(portrait),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.colorMatrix(
                    reciterPortraitInkMatrix(shadowTone, highlightTone),
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = crop.scale
                        scaleY = crop.scale
                        translationX = (0.5f - crop.focalX) * size.width * crop.scale
                        translationY = (0.5f - crop.focalY) * size.height * crop.scale
                    },
            )
        }
    } else {
        Box(
            modifier = modifier.size(ReciterPortraitSizeDp.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = reciterPortraitInitials(reciter.name),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = QuranTheme.ink.muted,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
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

private const val LuminanceRed = 0.2126f
private const val LuminanceGreen = 0.7152f
private const val LuminanceBlue = 0.0722f
private const val ChannelMaximum = 255f
private const val DarkPaperLuminanceThreshold = 0.5f
private const val DarkPaperPortraitShadowLift = 0.05f
private const val DarkPaperPortraitContrast = 0.64f

/** Zoom and focal point keep faces similarly sized and centered inside the mask. */
private fun reciterPortraitCrop(slug: String): PortraitCrop = when (slug) {
    "Abdul_Basit_Murattal_64kbps", "Abdul_Basit_Mujawwad_128kbps" ->
        PortraitCrop(scale = 1f, focalX = 0.52f, focalY = 0.52f)
    "Ahmed_Al-Ajmi_160kbps" -> PortraitCrop(scale = 1.08f, focalX = 0.58f, focalY = 0.45f)
    "Alafasy_128kbps" -> PortraitCrop(scale = 1.28f, focalX = 0.50f, focalY = 0.42f)
    "Ali_Al-Hudhaify_192kbps" -> PortraitCrop(scale = 1.18f, focalX = 0.50f, focalY = 0.49f)
    "Husary_64kbps", "Husary_Muallim_128kbps" ->
        PortraitCrop(scale = 1.02f, focalX = 0.50f, focalY = 0.49f)
    "MaherAlMuaiqly128kbps" -> PortraitCrop(scale = 1.25f, focalX = 0.49f, focalY = 0.46f)
    "Minshawy_Murattal_128kbps", "Minshawy_Mujawwad_192kbps" ->
        PortraitCrop(scale = 1.42f, focalX = 0.57f, focalY = 0.40f)
    "Saad_Al-Ghamdi_256kbps" -> PortraitCrop(scale = 1.12f, focalX = 0.51f, focalY = 0.52f)
    "Saood_ash-Shuraym_128kbps" -> PortraitCrop(scale = 1.95f, focalX = 0.51f, focalY = 0.34f)
    "Abdurrahmaan_As-Sudais_192kbps" ->
        PortraitCrop(scale = 1.18f, focalX = 0.51f, focalY = 0.47f)
    "Yasser_Ad-Dussary_128kbps" -> PortraitCrop(scale = 1.12f, focalX = 0.51f, focalY = 0.69f)
    else -> PortraitCrop(scale = 1f, focalX = 0.5f, focalY = 0.5f)
}

/** Normalized face center in the source image and its framing scale. */
private data class PortraitCrop(val scale: Float, val focalX: Float, val focalY: Float)

/** A regular dodecagon with twelve equal sides and a flat top edge. */
private val DodecagonalPortraitShape = GenericShape { size, _ ->
    val centerX = size.width / 2f
    val centerY = size.height / 2f
    val radius = size.minDimension / 2f
    val vertexCount = 12
    val angleStep = 2.0 * PI / vertexCount
    val firstAngle = -PI / 2.0 - angleStep / 2.0

    for (index in 0 until vertexCount) {
        val angle = firstAngle + angleStep * index
        val x = centerX + radius * cos(angle).toFloat()
        val y = centerY + radius * sin(angle).toFloat()
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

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

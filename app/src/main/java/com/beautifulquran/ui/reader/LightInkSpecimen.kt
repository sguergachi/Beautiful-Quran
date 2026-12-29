package com.beautifulquran.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.QuranTextFontFamily
import com.beautifulquran.ui.theme.ShapedWordBloom
import com.beautifulquran.ui.theme.glintLightColor
import com.beautifulquran.ui.theme.glintVeilColor
import com.beautifulquran.ui.theme.lightink.lightInkColor
import com.beautifulquran.ui.theme.lightink.lightInkRepeat
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.shapedWordBloom

/** An-Nūr 24:35, "light upon light", as the database prints it. */
private val SpecimenWords = listOf("نُّورٌ", "عَلَىٰ", "نُورٖ")

/** One word of the specimen at one instant; see [lightInkSpecimenAt]. */
internal data class SpecimenLight(val progress: Float, val layer: Float, val repeat: Boolean)

/** Time each specimen word is recited, and the rest between passes. */
internal const val SPECIMEN_WORD_MS = 900L
internal const val SPECIMEN_REST_MS = 700L

/**
 * The specimen's recitation: a first pass in gold, then the same words again
 * in the repeat's orange, each drying over [dryMs] once the next begins. Null
 * is a word this pass has not reached.
 */
internal fun lightInkSpecimenAt(timeMs: Long, word: Int, words: Int, dryMs: Int): SpecimenLight? {
    val pass = words * SPECIMEN_WORD_MS + dryMs + SPECIMEN_REST_MS
    val at = timeMs.mod(pass * 2)
    val since = at % pass - word * SPECIMEN_WORD_MS
    if (since < 0) return null
    return SpecimenLight(
        progress = (since.toFloat() / SPECIMEN_WORD_MS).coerceAtMost(1f),
        layer = (1f - (since - SPECIMEN_WORD_MS).toFloat() / dryMs.coerceAtLeast(1)).coerceIn(0f, 1f),
        repeat = at >= pass,
    )
}

/**
 * Both glow themes side by side, whatever theme the app wears, lit by the
 * reader's own draw path on a loop. It answers the dials without a recitation;
 * holding it keeps every word lit so an edge can be looked at.
 */
@Composable
internal fun LightInkSpecimen(modifier: Modifier = Modifier) {
    val clock = remember { mutableLongStateOf(0L) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(held) {
        if (held) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (true) withFrameMillis { clock.longValue = it - start }
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (theme in listOf(ThemeMode.DARK, ThemeMode.ROYAL_GREEN)) {
                BeautifulQuranTheme(themeMode = theme) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(112.dp)
                            .clipToBounds()
                            .background(MaterialTheme.colorScheme.background),
                    ) { SpecimenLine { if (held) null else clock.longValue } }
                }
            }
        }
        Text(
            text = if (held) "Loop" else "Hold the light",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.quietClickable { held = !held }.padding(vertical = 8.dp),
        )
    }
}

/** [timeMs] is read while drawing; null holds every word fully lit. */
@Composable
private fun SpecimenLine(timeMs: () -> Long?) {
    val accents = LocalQuranAccents.current
    val gold = accents.glintInk ?: return
    val orange = accents.repeatInk
    val paper = MaterialTheme.colorScheme.background
    val text = remember { SpecimenWords.joinToString(" ") }
    val ranges = remember {
        var start = 0
        SpecimenWords.map { word -> (start until start + word.length).also { start += word.length + 1 } }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        maxLines = 1,
        style = TextStyle(
            fontFamily = QuranTextFontFamily,
            fontSize = 30.sp,
            color = MaterialTheme.colorScheme.onBackground,
            textDirection = TextDirection.Rtl,
        ),
        onTextLayout = { layout = it },
        modifier = Modifier.shapedWordBloom(
            blooms = {
                val t = InkEngine.tuning
                val at = timeMs()
                buildList {
                    ranges.forEachIndexed { i, range ->
                        val word = if (at == null) SpecimenLight(1f, 1f, false)
                            else lightInkSpecimenAt(at, i, ranges.size, t.glintFadeMs)
                        val unread = InkEngine.State.Upcoming.inkAlpha()
                        if (word == null) {
                            // The second pass finds its words already read.
                            val pass = ranges.size * SPECIMEN_WORD_MS + t.glintFadeMs + SPECIMEN_REST_MS
                            if ((at ?: 0L).mod(pass * 2) < pass) {
                                add(ShapedWordBloom.UpcomingDim(range, paper, 1f - unread))
                            }
                            return@forEachIndexed
                        }
                        if (!word.repeat) add(ShapedWordBloom.InkReveal(range, word.progress, paper, unread))
                        if (word.layer <= 0f) return@forEachIndexed
                        val base = if (word.repeat) lightInkRepeat(orange, t.activeLightInk) else lightInkColor(gold, t.activeLightInk)
                        val lit = glintLightColor(base, 1f, if (word.repeat && t.activeLightInk != null) 1f else t.glintRestLight)
                        add(
                            ShapedWordBloom.ColorReveal(
                                range = range,
                                progress = word.progress,
                                color = lit,
                                layerAlpha = word.layer,
                                colorAlpha = InkEngine.glintRestAlpha(
                                    if (word.repeat) t.repeatInkAlpha else t.glintTintAlpha),
                                glowAlpha = InkEngine.glintRestAlpha(t.glintGlowAlpha),
                                glowRadius = t.glintGlowRadius,
                                bloomAlpha = InkEngine.glintRestAlpha(t.glintBloomAlpha),
                                veilAlpha = InkEngine.glintRestAlpha(t.glintVeilAlpha),
                                veilColor = glintVeilColor(lit, t.glintVeilWarmth *
                                    (t.activeLightInk?.let { if (word.repeat) 0f else it.warmth } ?: 1f)),
                                light = t.activeLightInk,
                                under = if (word.repeat) 1f else 0f,
                                flame = word.repeat,
                            ),
                        )
                    }
                }
            },
            layout = { layout },
            rtl = true,
            feather = InkEngine.tuning.washFeather,
        ),
    )
}

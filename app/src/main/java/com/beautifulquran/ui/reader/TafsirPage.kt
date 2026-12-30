package com.beautifulquran.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.domain.TafsirBlock
import com.beautifulquran.domain.TafsirKind
import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.tafsirExplaining
import com.beautifulquran.ui.rootviewer.ProseMeasure
import com.beautifulquran.ui.rootviewer.RootSectionTitle
import com.beautifulquran.ui.theme.DisplayFontFamily
import com.beautifulquran.ui.theme.LightStatusBarIconsWhileShown
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.LocalQuranInk
import com.beautifulquran.ui.theme.LocalThemeMode
import com.beautifulquran.ui.theme.QuietButton
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.ScheherazadeFontFamily
import com.beautifulquran.ui.theme.TitleFeatures
import com.beautifulquran.ui.theme.TranslationFontFamily
import com.beautifulquran.ui.theme.absorbPointerEvents
import com.beautifulquran.ui.theme.contrastingOverlayAccents
import com.beautifulquran.ui.theme.contrastingOverlayColorScheme
import com.beautifulquran.ui.theme.contrastingOverlayInk
import com.beautifulquran.ui.theme.lining
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.quranTextFontFamily
import com.beautifulquran.ui.theme.typeScale
import com.beautifulquran.ui.theme.verticalFadingEdges
import kotlinx.coroutines.launch

private const val IBN_KATHIR_HELP =
    "Ismail ibn Kathir of Damascus (d. 1373) explains the Quran by the Quran first, then by the " +
        "Prophet's words and those of the first generations. This is the abridged English edition, " +
        "from Quran Foundation."

/**
 * One verse and all that Ibn Kathir says of it, revealed by the reader's ink bleed and laid out as
 * the Root Word Viewer is: the verse stands where the held word does. See docs/ANNOTATIONS.md.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TafsirPage(
    chapter: SurahContent,
    ayah: Int,
    /** The chapter's, by the last verse each explains. */
    passages: Map<Int, TafsirPassage>,
    fontScale: Float,
    useArabicIndicDigits: Boolean,
    onAyahChange: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val list = remember(ayah) { LazyListState() }
    val pastOpening by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val scope = rememberCoroutineScope()
    LightStatusBarIconsWhileShown()
    ContrastingSheet {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        AnimatedVisibility(pastOpening, enter = fadeIn(tween(350)), exit = fadeOut(tween(350))) {
                            Text(
                                text = "${chapter.surah.nameTransliteration} ${chapter.surah.id}:$ayah",
                                style = MaterialTheme.typography.titleMedium.lining(),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .quietClickable(role = Role.Button) { scope.launch { list.animateScrollToItem(0) } }
                                    .semantics { contentDescription = "Scroll to top" },
                            )
                        }
                    },
                    actions = {
                        QuietButton(onClick = onClose) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = QuranTheme.ink.secondary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            bottomBar = { VerseSteps(ayah, chapter.ayahs.size, onAyahChange) },
        ) { padding ->
            AnimatedContent(
                targetState = ayah to list,
                transitionSpec = { fadeIn(tween(260, delayMillis = 90)) togetherWith fadeOut(tween(110)) },
                contentAlignment = Alignment.TopCenter,
                label = "tafsir verse",
                modifier = Modifier.fillMaxSize().padding(padding),
            ) { (shown, shownList) ->
                val passage = remember(shown, passages) { tafsirExplaining(passages, shown) }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        state = shownList,
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 48.dp),
                        modifier = Modifier
                            .widthIn(max = 592.dp)
                            .fillMaxSize()
                            .verticalFadingEdges(MaterialTheme.colorScheme.background, top = 16.dp, bottom = 32.dp),
                    ) {
                        item(key = "verse") {
                            chapter.ayahs.getOrNull(shown - 1)?.let { verse ->
                                ProseMeasure { VerseOpening(verse, chapter, fontScale, useArabicIndicDigits) }
                            }
                        }
                        item(key = "title") {
                            ProseMeasure(Modifier.padding(top = 40.dp, bottom = 6.dp)) { CommentaryTitle(passage) }
                        }
                        items(passage?.blocks.orEmpty()) { block -> ProseMeasure { CommentaryBlock(block, fontScale) } }
                    }
                }
            }
        }
    }
}

/** The overlay swaps the sheet out from under its content, so it swaps the ink ladder and accents too. */
@Composable
private fun ContrastingSheet(content: @Composable () -> Unit) {
    val theme = LocalThemeMode.current
    CompositionLocalProvider(
        LocalQuranAccents provides contrastingOverlayAccents(),
        LocalQuranInk provides contrastingOverlayInk(theme),
    ) {
        MaterialTheme(contrastingOverlayColorScheme(theme), typography = MaterialTheme.typography) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.matchParentSize().absorbPointerEvents())
                content()
            }
        }
    }
}

@Composable
private fun VerseOpening(verse: Ayah, chapter: SurahContent, fontScale: Float, useArabicIndicDigits: Boolean) {
    val damped = 0.9f + 0.1f * fontScale
    val gold = LocalQuranAccents.current.gold
    val bookFace = TranslationFontFamily
    Text(
        text = "${chapter.surah.nameTransliteration} ${chapter.surah.id}:${verse.number}",
        style = MaterialTheme.typography.bodyMedium.lining(),
        color = gold,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    )
    Text(
        text = remember(verse, useArabicIndicDigits, gold) {
            buildAnnotatedString {
                append(verse.text)
                append(" ")
                appendAyahNumberMark(verse.number, useArabicIndicDigits, SpanStyle(color = gold), bookFace, ltr = false)
            }
        },
        style = TextStyle(
            fontFamily = quranTextFontFamily(chapter.riwaya),
            fontSize = 30.sp * damped,
            lineHeight = 58.sp * damped,
            textDirection = TextDirection.Rtl,
            textAlign = TextAlign.Center,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = verse.translation,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = TranslationFontFamily,
            fontSize = typeScale(18.sp) * damped,
            lineHeight = 27.sp * damped,
            textAlign = TextAlign.Center,
        ),
        color = QuranTheme.ink.body,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
}

@Composable
private fun CommentaryTitle(passage: TafsirPassage?) {
    RootSectionTitle("Ibn Kathir", IBN_KATHIR_HELP)
    val note = when {
        passage == null -> "He has no separate comment on this verse."
        passage.fromAyah == passage.toAyah -> return
        else -> "On verses ${passage.fromAyah}–${passage.toAyah}"
    }
    Text(
        text = note,
        style = MaterialTheme.typography.bodyMedium.lining(),
        color = QuranTheme.ink.secondary,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/** Each run of the commentary; what it quotes in Arabic hangs on the right rule, its English close beneath. */
@Composable
private fun CommentaryBlock(block: TafsirBlock, fontScale: Float) {
    val damped = 0.9f + 0.1f * fontScale
    val ink = QuranTheme.ink
    val prose = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    when (block.kind) {
        TafsirKind.HEADING -> Text(
            text = block.text,
            style = prose.copy(
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = typeScale(20.sp) * damped,
                lineHeight = 26.sp * damped,
                fontFeatureSettings = TitleFeatures,
            ),
            color = ink.strong,
            modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
        )
        TafsirKind.PARAGRAPH -> Text(
            text = block.text,
            style = prose.copy(
                fontFamily = TranslationFontFamily,
                fontSize = typeScale(17.sp) * damped,
                lineHeight = 28.sp * damped,
            ),
            color = ink.body,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        TafsirKind.ARABIC -> Text(
            text = block.text,
            style = prose.copy(
                fontFamily = ScheherazadeFontFamily,
                fontSize = 24.sp * damped,
                lineHeight = 44.sp * damped,
                textDirection = TextDirection.Rtl,
            ),
            color = ink.strong,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        )
    }
}

/** The verses either side, always within the thumb's reach. */
@Composable
private fun VerseSteps(ayah: Int, last: Int, onStep: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.widthIn(max = 592.dp).fillMaxWidth().height(56.dp).padding(horizontal = 24.dp),
        ) {
            if (ayah > 1) VerseStep("Verse ${ayah - 1}", forward = false) { onStep(ayah - 1) } else Spacer(Modifier)
            if (ayah < last) VerseStep("Verse ${ayah + 1}", forward = true) { onStep(ayah + 1) }
        }
    }
}

@Composable
private fun VerseStep(label: String, forward: Boolean, onClick: () -> Unit) {
    val green = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .height(56.dp)
            .quietClickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = (if (forward) "Next, " else "Previous, ") + label },
    ) {
        if (!forward) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null, tint = green)
        Text(label, style = MaterialTheme.typography.bodyLarge.lining(), color = green)
        if (forward) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = green)
    }
}

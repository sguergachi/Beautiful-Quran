package com.beautifulquran.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beautifulquran.data.ChapterTafsir
import com.beautifulquran.data.QfTextRepository
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.TextStatus
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.TafsirBlock
import com.beautifulquran.domain.TafsirKind
import com.beautifulquran.domain.TafsirPassage
import com.beautifulquran.domain.source
import com.beautifulquran.domain.tafsirExplaining
import com.beautifulquran.domain.TEXT_WITHDRAWN
import com.beautifulquran.domain.textProgress
import com.beautifulquran.ui.rootviewer.ProseMeasure
import com.beautifulquran.ui.rootviewer.RootSectionTitle
import com.beautifulquran.ui.settings.KeptRingStrokeDp
import com.beautifulquran.ui.settings.WheelDp
import com.beautifulquran.ui.settings.keptRing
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
import com.beautifulquran.ui.theme.forCaps
import com.beautifulquran.ui.theme.lining
import com.beautifulquran.ui.theme.oneSpace
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.quranTextFontFamily
import com.beautifulquran.ui.theme.typeScale
import com.beautifulquran.ui.theme.verticalFadingEdges
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * One verse and what each scholar says of it, revealed by the reader's ink bleed and laid out as
 * the Root Word Viewer is: the verse stands where the held word does. See docs/ANNOTATIONS.md.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TafsirPage(
    chapter: SurahContent,
    ayah: Int,
    /** The scholar read under the verses: first, and open. The others wait folded beneath. */
    main: TafsirEdition,
    tafsirs: Map<TafsirEdition, ChapterTafsir>,
    /** Where each one's download stands. */
    downloads: Map<TafsirEdition, QfTextRepository>,
    /** The downloaded ones, by verse: they fold out under the one being read. */
    translations: Map<TranslationEdition, Map<Int, String>>,
    fontScale: Float,
    useArabicIndicDigits: Boolean,
    onAyahChange: (Int) -> Unit,
    onOpenEdition: (TafsirEdition) -> Unit,
    onClose: () -> Unit,
) {
    val list = remember(ayah) { LazyListState() }
    // Kept from verse to verse, so the scholars being compared stay open.
    var open by remember { mutableStateOf(setOf(main)) }
    var comparing by remember { mutableStateOf(false) }
    val order = remember(main) { listOf(main) + (TafsirEdition.entries - main) }
    val pastOpening by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val scope = rememberCoroutineScope()
    LightStatusBarIconsWhileShown()
    ContrastingSheet {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CenterAlignedTopAppBar(
                    expandedHeight = BarHeight,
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
                        // Over the chevrons beneath it.
                        QuietButton(onClick = onClose, modifier = Modifier.padding(end = 8.dp)) {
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
                val sections = remember(shown, chapter, order, tafsirs, downloads, open) {
                    order.map { edition ->
                        val tafsir = tafsirs[edition]
                        val passage = tafsir?.let { tafsirExplaining(it.passages, shown) }
                        Section(edition, shown, passage, tafsir?.downloaded, downloads.getValue(edition), open = edition in open)
                    }
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        state = shownList,
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 48.dp),
                        modifier = Modifier
                            .widthIn(max = 592.dp)
                            .fillMaxSize()
                            .verticalFadingEdges(MaterialTheme.colorScheme.background, top = HeadAir, bottom = 32.dp),
                    ) {
                        item(key = "verse") {
                            chapter.ayahs.getOrNull(shown - 1)?.let { verse ->
                                ProseMeasure { VerseOpening(verse, chapter, fontScale, useArabicIndicDigits) }
                            }
                        }
                        val others = TranslationEdition.entries.filter {
                            it != chapter.renderedBy && (it == TranslationEdition.SAHEEH || it in translations)
                        }
                        if (others.isNotEmpty()) item(key = "translations") {
                            ProseMeasure {
                                FoldHead("Other translations", null, comparing, Modifier.padding(top = 40.dp, bottom = if (comparing) 0.dp else HeadFade), onToggle = { comparing = !comparing })
                                if (comparing) others.forEach { edition ->
                                    val text = if (edition == TranslationEdition.SAHEEH) chapter.ayahs.getOrNull(shown - 1)?.translation
                                        else translations[edition]?.get(shown)
                                    if (text != null) OtherTranslation(edition.source.name, text, fontScale)
                                }
                            }
                        }
                        val before = if (others.isEmpty()) 1 else 2
                        sections.forEachIndexed { at, section ->
                            val edition = section.edition
                            // Apart from the title, which holds under the bar without it.
                            item(key = "before $edition") { Spacer(Modifier.height(if (at == 0 && others.isEmpty()) 32.dp else 20.dp)) }
                            // Stays in reach however long the passage, so folding it is one tap.
                            stickyHeader(key = edition) {
                                ProseMeasure(Modifier.thinningBelow(MaterialTheme.colorScheme.background, HeadFade)) {
                                    SectionHead(section) {
                                        if (section.open) {
                                            open = open - edition
                                            // From deep inside, the page would land in whatever comes after.
                                            val head = before + sections.take(at).sumOf { it.items } + 1
                                            if (shownList.firstVisibleItemIndex >= head) {
                                                scope.launch { shownList.scrollToItem(head) }
                                            }
                                        } else {
                                            open = open + edition
                                            onOpenEdition(edition)
                                        }
                                    }
                                }
                            }
                            if (section.open) {
                                item(key = "about $edition") { ProseMeasure { SectionNote(section) } }
                                itemsIndexed(section.blocks, key = { index, _ -> "$edition $index" }) { index, block ->
                                    // Soaks in when it arrives under a page already open.
                                    ProseMeasure(Modifier.animateItem(fadeInSpec = tween(520), placementSpec = null, fadeOutSpec = null)) { CommentaryBlock(block, after = section.blocks.getOrNull(index - 1)?.kind, fontScale) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One scholar on the verse: a title, and when [open] a line about the work and then his [blocks]. */
private class Section(
    val edition: TafsirEdition,
    val ayah: Int,
    val passage: TafsirPassage?,
    /** Null for the moment before the device has been asked. */
    val downloaded: Boolean?,
    val download: QfTextRepository,
    val open: Boolean,
) {
    val blocks: List<TafsirBlock> = if (open) passage?.blocks.orEmpty() else emptyList()
    val items: Int get() = if (open) 3 + blocks.size else 2
}

private val BarHeight = 48.dp
/** Above a title held under the bar. */
private val HeadAir = 8.dp
/** What passes beneath a held title thins out over this much, before the title's edge. */
private val HeadFade = 12.dp

private fun Modifier.thinningBelow(color: Color, fade: Dp) = drawWithCache {
    val edge = size.height - fade.toPx()
    val brush = Brush.verticalGradient(oneSpace(listOf(color, color.copy(alpha = 0f))), startY = edge, endY = size.height)
    onDrawBehind { drawRect(brush) }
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
    // The reader's own proportion of mark to verse.
    val markStyle = SpanStyle(color = gold, fontSize = 25.sp * damped * 20f / 30f)
    Text(
        text = chapter.surah.nameTransliteration,
        style = MaterialTheme.typography.bodyMedium.lining(),
        color = gold,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    Text(
        text = remember(verse, useArabicIndicDigits, markStyle) {
            buildAnnotatedString {
                appendAyahNumberMark(
                    verse.number, useArabicIndicDigits, markStyle, bookFace,
                    ltr = true, chapter = chapter.surah.id,
                )
            }
        },
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
    )
    Text(
        text = verse.text,
        style = TextStyle(
            fontFamily = quranTextFontFamily(chapter.riwaya),
            fontSize = 25.sp * damped,
            lineHeight = 48.sp * damped,
            textDirection = TextDirection.Rtl,
            textAlign = TextAlign.Center,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = chapter.renderedBy.source.name.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = TranslationFontFamily, letterSpacing = 1.2.sp, textAlign = TextAlign.Center,
        ).forCaps(),
        color = QuranTheme.ink.muted,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
    Text(
        text = verse.rendering,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = TranslationFontFamily,
            // The Arabic's equal: the reader's own proportion of English lyric to verse.
            fontSize = typeScale(25.sp * 22f / 30f) * damped,
            lineHeight = 27.sp * damped,
            textAlign = TextAlign.Center,
        ),
        color = QuranTheme.ink.body,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
}

@Composable
private fun SectionHead(section: Section, onToggle: () -> Unit) {
    val source = section.edition.source
    FoldHead(source.scholar, source.about, section.open, Modifier.padding(top = HeadAir, bottom = HeadFade), onToggle) {
        if (!section.open) WorkLine(section)
    }
}

@Composable
private fun FoldHead(
    title: String,
    about: String?,
    open: Boolean,
    modifier: Modifier,
    onToggle: () -> Unit,
    beneath: @Composable () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .quietClickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .then(modifier),
    ) {
        RootSectionTitle(title, about) {
            Icon(
                if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        beneath()
    }
}

@Composable
private fun OtherTranslation(name: String, text: String, fontScale: Float) {
    val damped = 0.9f + 0.1f * fontScale
    Text(
        text = name.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = TranslationFontFamily, letterSpacing = 1.2.sp).forCaps(),
        color = QuranTheme.ink.muted,
        modifier = Modifier.padding(top = 14.dp),
    )
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = TranslationFontFamily, fontSize = typeScale(17.sp) * damped, lineHeight = 26.sp * damped,
        ),
        color = QuranTheme.ink.body,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/**
 * Which book this is, and which verses this part of it explains when that is more than one. While
 * it is on its way its ring stands beside it, in one place whether folded, waited for or already
 * being read, so nothing moves when the passage arrives. Once whole, the ring closes and lifts.
 */
@Composable
private fun WorkLine(section: Section) {
    val status by section.download.status.collectAsStateWithLifecycle()
    val share by section.download.share.collectAsStateWithLifecycle()
    val waiting = status == TextStatus.WAITING
    // An open one has been asked for, even while the reader's own words download ahead of it.
    val coming = waiting || status == TextStatus.DOWNLOADING || (section.open && section.downloaded == false && share < 1f && status != TextStatus.WITHDRAWN)
    val lift = tween<Float>(LiftMs, delayMillis = ClosedMs)
    val close = tween<IntSize>(LiftMs, delayMillis = ClosedMs)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        AnimatedVisibility(coming, exit = fadeOut(lift) + shrinkHorizontally(close)) {
            Box(Modifier.padding(top = 6.dp, end = 12.dp, bottom = 6.dp).size(WheelDp.dp).keptRing(share, WheelDp.dp, KeptRingStrokeDp.dp))
        }
        Column {
            WorkName(section)
            AnimatedVisibility(coming, exit = fadeOut(lift) + shrinkVertically(close)) {
                Text(
                    text = textProgress(share, waiting, section.ayah.takeIf { section.open && section.passage == null }),
                    style = MaterialTheme.typography.labelSmall.lining(),
                    color = QuranTheme.ink.muted,
                )
            }
        }
    }
}

/** How long the closed ring stands before it lifts. */
private const val ClosedMs = 1_400
private const val LiftMs = 350

@Composable
private fun WorkName(section: Section) {
    val work = section.edition.source.work
    val passage = section.passage
    Text(
        text = if (passage == null || passage.fromAyah == passage.toAyah) work
            else "$work · on verses ${passage.fromAyah}–${passage.toAyah}",
        style = MaterialTheme.typography.bodyMedium.lining(),
        color = QuranTheme.ink.secondary,
    )
}

@Composable
private fun SectionNote(section: Section) {
    WorkLine(section)
    val withdrawn = section.download.status.collectAsStateWithLifecycle().value == TextStatus.WITHDRAWN
    if (section.passage != null || section.downloaded != true && !withdrawn) return
    Text(
        text = if (withdrawn) TEXT_WITHDRAWN else "He has no separate comment on this verse.",
        style = MaterialTheme.typography.bodyLarge,
        color = QuranTheme.ink.secondary,
        modifier = Modifier.padding(top = 10.dp),
    )
}

/** Each run of the commentary; what it quotes in Arabic hangs on the right rule, its English close beneath. */
@Composable
private fun CommentaryBlock(block: TafsirBlock, after: TafsirKind?, fontScale: Float) {
    val before = Modifier.fillMaxWidth().padding(top = airBefore(block.kind, after))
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
            modifier = before,
        )
        TafsirKind.PARAGRAPH -> Text(
            text = block.text,
            style = prose.copy(
                fontFamily = TranslationFontFamily,
                fontSize = typeScale(17.sp) * damped,
                lineHeight = 27.sp * damped,
            ),
            color = ink.body,
            modifier = before,
        )
        TafsirKind.ARABIC -> Text(
            text = block.text,
            style = prose.copy(
                fontFamily = ScheherazadeFontFamily,
                fontSize = 24.sp * damped,
                lineHeight = 42.sp * damped,
                textDirection = TextDirection.Rtl,
            ),
            color = ink.strong,
            modifier = before,
        )
    }
}

/**
 * Things that belong together stand together: a heading with what it opens, a quotation with the
 * English of it. The air goes between those groups. Web: `tafsirPage.css`.
 */
private fun airBefore(kind: TafsirKind, after: TafsirKind?): Dp = when (kind) {
    TafsirKind.HEADING -> if (after == null) 20.dp else 36.dp
    TafsirKind.ARABIC -> when (after) {
        TafsirKind.HEADING -> 8.dp
        TafsirKind.ARABIC -> 0.dp
        else -> 18.dp
    }
    TafsirKind.PARAGRAPH -> when (after) {
        TafsirKind.HEADING -> 12.dp
        TafsirKind.ARABIC -> 2.dp
        else -> 14.dp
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

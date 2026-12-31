package com.beautifulquran.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.beautifulquran.QuranApp
import com.beautifulquran.data.AyahSelectorSide
import com.beautifulquran.data.EnglishLeafText
import com.beautifulquran.data.PageNumberScript
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.Settings
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.VerseNumberScript
import com.beautifulquran.domain.source
import com.beautifulquran.domain.translationsKept
import com.beautifulquran.domain.withTafsir
import com.beautifulquran.domain.withTranslation
import com.beautifulquran.domain.ENGLISH_LEAF_TEXTS
import com.beautifulquran.domain.MUSHAF_LINE_PITCH_EM
import com.beautifulquran.domain.MUSHAF_VIEW_MODES
import com.beautifulquran.domain.MUSHAF_WORD_GAP_EM
import com.beautifulquran.domain.MushafLine
import com.beautifulquran.domain.MushafPage
import com.beautifulquran.domain.applyReadingLayout
import com.beautifulquran.domain.applyReadingMode
import com.beautifulquran.domain.mushafLineFit
import com.beautifulquran.domain.previewFitScale
import com.beautifulquran.domain.qcfTrailingMark
import com.beautifulquran.domain.qcfWordGlyphs
import com.beautifulquran.domain.showsPreviewAnnotation
import com.beautifulquran.domain.showsPreviewAyahRail
import com.beautifulquran.domain.showsPreviewWordGloss
import com.beautifulquran.domain.showsScrollChrome
import com.beautifulquran.domain.showsVerseNumberChrome
import com.beautifulquran.domain.showsWordGlossChrome
import com.beautifulquran.ui.reader.AyahNumberMark
import com.beautifulquran.ui.reader.MushafRunningHead
import com.beautifulquran.ui.reader.mushafHeadStyle
import com.beautifulquran.ui.reader.MushafCell
import com.beautifulquran.ui.reader.MushafQcfFonts
import com.beautifulquran.ui.reader.PageBreak
import com.beautifulquran.ui.reader.ThemeSlips
import com.beautifulquran.ui.reader.englishProseStyle
import com.beautifulquran.ui.reader.englishSetProse
import com.beautifulquran.ui.reader.englishSoftWrap
import com.beautifulquran.ui.reader.VERSE_ANNOTATION_INK_ALPHA
import com.beautifulquran.ui.reader.collapsedStackSpanDp
import com.beautifulquran.ui.reader.appendAyahNumberMark
import com.beautifulquran.ui.reader.mushafCellOrigins
import com.beautifulquran.ui.reader.mushafLineCells
import com.beautifulquran.ui.reader.symbolicAyahBarCount
import com.beautifulquran.ui.reader.verseAnnotationStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import com.beautifulquran.ui.theme.LocalThemeMode
import com.beautifulquran.ui.theme.leafLeadingEm
import com.beautifulquran.ui.theme.mixedCaseTrackingEm
import com.beautifulquran.ui.theme.BrushCheckParams
import com.beautifulquran.ui.theme.BrushCircleParams
import com.beautifulquran.ui.theme.brushCircleParams
import com.beautifulquran.data.BrushCircleStyle
import androidx.compose.ui.unit.Dp
import com.beautifulquran.ui.theme.LocalScrollArabicType
import com.beautifulquran.ui.theme.InkCircledChoiceRow
import com.beautifulquran.ui.theme.InkExpandEasing
import com.beautifulquran.ui.theme.LocalQuranAccents
import com.beautifulquran.ui.theme.LocalReadingPaper
import com.beautifulquran.ui.theme.TranslationFontFamily
import com.beautifulquran.ui.theme.typeScale
import com.beautifulquran.ui.theme.LocalQuranTypePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.beautifulquran.ui.theme.shippedCheckParams
import com.beautifulquran.ui.theme.verticalFadingEdges
import com.beautifulquran.ui.theme.QuranTheme

// A control joining or leaving the sheet. The paper opens the room first and
// the ink arrives into it; on the way out the ink goes first and the paper
// closes after, so nothing is ever seen being crushed. Fade and slide only,
// inside the 400 ms the sheet allows (docs/DESIGN.md "Motion") — the rows
// below ride the same expansion, which is what shows where the field came
// from.
private const val CustomizePaperMs = 300
private const val CustomizeInkMs = 200
private const val CustomizeInkOutMs = 110

@Composable
private fun CustomizeReveal(
    visible: Boolean,
    // The reveal has to carry its parent's rhythm, because the rows it wraps
    // become children of the Column below rather than of the group they were
    // written into: a bare Column here silently flattened the 12 dp between
    // Transliteration and Ayah translation, which is the very gap b6a7f944
    // added the group to fix.
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(
            animationSpec = tween(CustomizePaperMs, easing = InkExpandEasing),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(CustomizeInkMs, delayMillis = CustomizePaperMs - CustomizeInkMs)),
        exit = fadeOut(tween(CustomizeInkOutMs)) + shrinkVertically(
            animationSpec = tween(
                CustomizePaperMs - CustomizeInkOutMs,
                delayMillis = CustomizeInkOutMs,
                easing = FastOutSlowInEasing,
            ),
            shrinkTowards = Alignment.Top,
        ),
    ) {
        Column(verticalArrangement = verticalArrangement) { content() }
    }
}

internal val VIEW_MODES = listOf(
    ReadingMode.ARABIC_ONLY,
    ReadingMode.ENGLISH_ONLY,
    ReadingMode.ARABIC_ENGLISH,
)

private val PAGE_SCRIPTS = listOf(
    PageNumberScript.ARABIC,
    PageNumberScript.ENGLISH,
    PageNumberScript.BOTH,
)

// 56:76 ends page 536; 56:77 opens 537 — a real printed-page turn.
private const val SAMPLE_ARABIC_1 = "وَإِنَّهُۥ لَقَسَمٞ لَّوۡ تَعۡلَمُونَ عَظِيمٌ"
private const val SAMPLE_ARABIC_2 = "إِنَّهُۥ لَقُرۡءَانٞ كَرِيمٞ"
private const val SAMPLE_TRANSLIT = "Wa-innahu la-qasam law taʿlamūna ʿaẓīm"
private const val SAMPLE_ENGLISH =
    "And indeed, it is an oath - if you could know - [most] great."
private const val SAMPLE_ENGLISH_2 = "Indeed, it is a noble Qur'an."
private const val SAMPLE_NOTE = "The oath is the setting of the stars."
private const val SAMPLE_PAGE = 536
private const val SAMPLE_AYAH_1 = 76
private const val SAMPLE_AYAH_2 = 77
private val SAMPLE_WORDS = listOf(
    "وَإِنَّهُۥ" to "indeed",
    "لَقَسَمٞ" to "an oath",
    "عَظِيمٌ" to "great",
)

@Composable
internal fun CustomizeScreen(
    settings: Settings,
    brushParams: BrushCircleParams,
    paintToken: Int,
    checkParams: BrushCheckParams = shippedCheckParams(),
    checkPaintToken: Int = 0,
    onBack: () -> Unit,
    onUpdate: ((Settings) -> Settings) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
            Spacer(Modifier.height(20.dp))
            BackChevron(onBack)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Customize",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Section("Preview")
            ReadingPreview(
                readingMode = settings.readingMode,
                readingLayout = settings.readingLayout,
                verseNumberScript = settings.verseNumberScript,
                pageNumberScript = settings.pageNumberScript,
                ayahSelectorSide = settings.ayahSelectorSide,
                annotationsEnabled = settings.annotationsEnabled,
                showWordGloss = settings.showWordGloss,
                fontScale = settings.fontScale,
                showTranslation = settings.showTranslation,
                showTransliteration = settings.showTransliteration,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalFadingEdges(
                    color = MaterialTheme.colorScheme.background,
                    top = 36.dp,
                    bottom = 40.dp,
                ),
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
        ) {
        Section("Theme")
        ThemeSlips(
            selected = LocalThemeMode.current,
            onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } },
        )

        Section("Reading")
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            // The mushaf leaf's hand comes from its fixed page grid.
            CustomizeReveal(showsScrollChrome(settings.readingLayout)) {
                CustomizeField("Text size") {
                    TextSizeControl(
                        scale = settings.fontScale,
                        onScale = { value -> onUpdate { it.copy(fontScale = value) } },
                    )
                }
            }

            // A leaf may be set in either language, but never in both.
            CustomizeField("View") {
                InkCircledChoiceRow(
                    entries = if (settings.readingLayout == ReadingLayout.MUSHAF) {
                        MUSHAF_VIEW_MODES
                    } else {
                        VIEW_MODES
                    },
                    selected = settings.readingMode,
                    params = brushParams,
                    paintToken = paintToken,
                    label = { mode ->
                        when (mode) {
                            ReadingMode.ARABIC_ONLY -> "Arabic"
                            ReadingMode.ENGLISH_ONLY -> "English"
                            ReadingMode.ARABIC_ENGLISH -> "Both"
                        }
                    },
                    onSelect = { mode -> onUpdate { applyReadingMode(it, mode) } },
                )
            }
        }

        CustomizeDetails(
            settings = settings,
            onUpdate = onUpdate,
            section = { Section(it) },
            toggleGap = 4.dp,
            brushParams = brushParams,
            paintToken = paintToken,
            checkParams = checkParams,
            checkPaintToken = checkPaintToken,
        )

        Spacer(Modifier.height(48.dp))
        }
        }
    }
}

/** A named control inside a section, quieter than the section's own heading. */
@Composable
internal fun CustomizeField(label: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = QuranTheme.ink.secondary,
        )
        Spacer(Modifier.height(6.dp))
        content()
    }
}

/**
 * Every Customize option after theme, text size and view. The leaf and the
 * reader's More panel both draw it, each with its own [section] headings and
 * row spacing, so an option added here is in both.
 */
@Composable
internal fun CustomizeDetails(
    settings: Settings,
    onUpdate: ((Settings) -> Settings) -> Unit,
    section: @Composable (String) -> Unit,
    /** Paper between the page-content switches. */
    toggleGap: Dp,
    brushParams: BrushCircleParams = brushCircleParams(BrushCircleStyle.BASELINE),
    paintToken: Int = 0,
    checkParams: BrushCheckParams = shippedCheckParams(),
    checkPaintToken: Int = 0,
) {
    // Which English the leaf is set from. Only the English leaf has the
    // question to answer: the scrolling reader has always set the gloss,
    // and the Arabic leaf sets no English at all.
    CustomizeReveal(
        settings.readingLayout == ReadingLayout.MUSHAF &&
            settings.readingMode == ReadingMode.ENGLISH_ONLY,
    ) {
        Spacer(Modifier.height(18.dp))
        CustomizeField("English") {
            InkCircledChoiceRow(
                entries = ENGLISH_LEAF_TEXTS,
                selected = settings.englishLeafText,
                params = brushParams,
                paintToken = paintToken,
                label = { text ->
                    when (text) {
                        EnglishLeafText.TRANSLATION -> "Translation"
                        EnglishLeafText.GLOSS -> "Word by word"
                    }
                },
                onSelect = { text -> onUpdate { it.copy(englishLeafText = text) } },
            )
        }
    }

    CustomizeReveal(showsScrollChrome(settings.readingLayout)) {
        section("Page content")
        Column(verticalArrangement = Arrangement.spacedBy(toggleGap)) {
            CustomizeReveal(
                settings.readingLayout == ReadingLayout.SCROLL &&
                    settings.readingMode == ReadingMode.ARABIC_ENGLISH,
            ) {
                ToggleRow(
                    label = "Transliteration",
                    checked = settings.showTransliteration,
                    onChange = { value -> onUpdate { it.copy(showTransliteration = value) } },
                    checkParams = checkParams,
                    checkPaintToken = checkPaintToken,
                )
            }
            ToggleRow(
                label = "Ayah translation",
                checked = settings.showTranslation,
                onChange = { value -> onUpdate { it.copy(showTranslation = value) } },
                checkParams = checkParams,
                checkPaintToken = checkPaintToken,
            )
            // More are downloaded in Settings, under Translations & tafsir.
            val translations = settings.translationsKept()
            CustomizeReveal(settings.showTranslation && translations.size > 1) {
                InkCircledChoiceRow(
                    entries = translations,
                    selected = settings.translationEdition,
                    modifier = Modifier.padding(start = 16.dp),
                    params = brushParams,
                    paintToken = paintToken,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { it.source.name },
                    onSelect = { edition -> onUpdate { it.withTranslation(edition) } },
                )
            }
            CustomizeReveal(
                showsWordGlossChrome(settings.readingLayout, settings.readingMode),
            ) {
                ToggleRow(
                    label = "Word-by-word translation",
                    checked = settings.showWordGloss,
                    onChange = { v -> onUpdate { it.copy(showWordGloss = v) } },
                    checkParams = checkParams,
                    checkPaintToken = checkPaintToken,
                )
            }
            ToggleRow(
                label = "Verse annotations",
                checked = settings.annotationsEnabled,
                onChange = { v -> onUpdate { it.copy(annotationsEnabled = v) } },
                checkParams = checkParams,
                checkPaintToken = checkPaintToken,
            )
            ToggleRow(
                label = "Tafsir",
                checked = settings.tafsirEnabled,
                onChange = { v -> onUpdate { it.copy(tafsirEnabled = v) } },
                checkParams = checkParams,
                checkPaintToken = checkPaintToken,
            )
            CustomizeReveal(settings.tafsirEnabled) {
                InkCircledChoiceRow(
                    entries = TafsirEdition.entries,
                    selected = settings.tafsirEdition,
                    modifier = Modifier.padding(start = 16.dp),
                    params = brushParams,
                    paintToken = paintToken,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { it.source.scholar },
                    onSelect = { edition -> onUpdate { it.withTafsir(edition) } },
                )
            }
        }
    }

    section("Page details")
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CustomizeReveal(
            showsVerseNumberChrome(settings.readingLayout, settings.readingMode),
        ) {
            CustomizeField("Verse numbers") {
                InkCircledChoiceRow(
                    entries = VerseNumberScript.entries,
                    selected = settings.verseNumberScript,
                    params = brushParams,
                    paintToken = paintToken,
                    label = { script ->
                        when (script) {
                            VerseNumberScript.ARABIC -> "Arabic"
                            VerseNumberScript.ENGLISH -> "English"
                        }
                    },
                    onSelect = { script -> onUpdate { it.copy(verseNumberScript = script) } },
                )
            }
        }

        CustomizeField("Page numbers") {
            InkCircledChoiceRow(
                entries = PAGE_SCRIPTS,
                selected = settings.pageNumberScript,
                params = brushParams,
                paintToken = paintToken,
                label = { script ->
                    when (script) {
                        PageNumberScript.BOTH -> "Both"
                        PageNumberScript.ARABIC -> "Arabic"
                        PageNumberScript.ENGLISH -> "English"
                    }
                },
                onSelect = { script -> onUpdate { it.copy(pageNumberScript = script) } },
            )
        }

        CustomizeReveal(showsScrollChrome(settings.readingLayout)) {
            CustomizeField("Ayah selector") {
                InkCircledChoiceRow(
                    entries = AyahSelectorSide.entries,
                    selected = settings.ayahSelectorSide,
                    params = brushParams,
                    paintToken = paintToken,
                    label = { side ->
                        when (side) {
                            AyahSelectorSide.LEFT -> "Left side"
                            AyahSelectorSide.RIGHT -> "Right side"
                        }
                    },
                    onSelect = { side -> onUpdate { it.copy(ayahSelectorSide = side) } },
                )
            }
        }
    }

    section("Sound")
    ToggleRow(
        label = "Sound effects",
        checked = settings.soundEffectsEnabled,
        onChange = { value -> onUpdate { it.copy(soundEffectsEnabled = value) } },
        checkParams = checkParams,
        checkPaintToken = checkPaintToken,
    )
}

private val PreviewLeaf = RoundedCornerShape(3.dp)
// Miniature of the reader: ~0.8 of the live sizes, same ratios.
private val PreviewArabicSize = 24.sp
private val PreviewLyricSize: TextUnit
    @Composable get() = typeScale(18.sp)
private val PreviewTranslationSize: TextUnit
    @Composable get() = typeScale(13.sp)
private val PreviewGlossSize: TextUnit
    @Composable get() = typeScale(10.sp)
private val PreviewFolioPad = PaddingValues(horizontal = 0.dp, vertical = 6.dp)

/**
 * A live miniature of the reader: a faded leaf with a gold hairline, carrying
 * the same Hafs, Junicode, gold marks, and folio the sheet itself will use.
 */
@Composable
internal fun ReadingPreview(
    readingMode: ReadingMode,
    readingLayout: ReadingLayout,
    verseNumberScript: VerseNumberScript,
    pageNumberScript: PageNumberScript,
    ayahSelectorSide: AyahSelectorSide = AyahSelectorSide.LEFT,
    annotationsEnabled: Boolean = false,
    showWordGloss: Boolean = false,
    /** The reader's text-size stop, so the miniature grows and shrinks with
     *  the same dial — every sp inside, marks and folio included. */
    fontScale: Float = 1f,
    /** Scroll-layout toggles, mirrored live like every other choice. */
    showTranslation: Boolean = true,
    showTransliteration: Boolean = false,
    /** Customize keeps its framed miniature; Style Kit studies the type at full ink. */
    showFrame: Boolean = true,
) {
    // Every sp inside the preview, marks and folio included, rides the
    // reader's text-size dial — the miniature is the reader at one glance.
    val previewFontScale = if (readingLayout == ReadingLayout.MUSHAF) {
        1f
    } else {
        LocalDensity.current.fontScale * fontScale
    }
    val previewDensity = Density(
        density = LocalDensity.current.density,
        fontScale = previewFontScale,
    )
    val arabicMarks = verseNumberScript == VerseNumberScript.ARABIC
    val showNote = showsPreviewAnnotation(readingLayout, annotationsEnabled)
    val showGloss = showsPreviewWordGloss(readingLayout, readingMode, showWordGloss)
    val showRail = showsPreviewAyahRail(readingLayout)
    val gold = LocalQuranAccents.current.gold
    // The reading paper itself, so the miniature is a piece of the sheet it
    // previews. It used to be a wash of `surface`, which on Royal green is
    // the Settings stock exactly and left the leaf with no ground at all.
    val leaf = LocalReadingPaper.current
    val railPad = if (showRail) 10.dp else 0.dp
    val contentPad = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp)
        .padding(
            start = if (showRail && ayahSelectorSide == AyahSelectorSide.LEFT) railPad else 0.dp,
            end = if (showRail && ayahSelectorSide == AyahSelectorSide.RIGHT) railPad else 0.dp,
        )

    // On a short phone at a large system text size the locked height can
    // outgrow the screen and leave the settings below no room to scroll
    // into; past this share of the window the leaf stops growing, and
    // [PreviewWholeLines] sets the type down to what is left.
    val maxPreviewHeight = LocalConfiguration.current.screenHeightDp.dp * PreviewMaxScreenShare
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxPreviewHeight)
            .clip(PreviewLeaf)
            .background(leaf, PreviewLeaf)
            .then(if (showFrame) {
                Modifier.border(0.5.dp, gold.copy(alpha = 0.28f), PreviewLeaf)
                    .graphicsLayer { alpha = 0.74f }
            } else Modifier),
    ) {
        // The height lock lives OUTSIDE the scaled density: the preview box
        // keeps one fixed height and the size dial grows the type inside it,
        // instead of resizing the preview and pushing the settings below.
        PreviewHeightLock(contentPad, mushafDensity = Density(LocalDensity.current.density, fontScale = 1f))
        CompositionLocalProvider(LocalDensity provides previewDensity) {
            PreviewWholeLines(Modifier.matchParentSize().clipToBounds().then(contentPad)) {
                if (readingLayout == ReadingLayout.MUSHAF) {
                    if (readingMode == ReadingMode.ENGLISH_ONLY) {
                        PreviewEnglishMushafLeaf(
                            pageNumberScript = pageNumberScript,
                            arabicMarks = arabicMarks,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        PreviewMushafLeaf(
                            pageNumberScript = pageNumberScript,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    PreviewScrollBody(
                        readingMode = readingMode,
                        arabicMarks = arabicMarks,
                        pageNumberScript = pageNumberScript,
                        showNote = showNote,
                        showGloss = showGloss,
                        showTranslation = showTranslation,
                        showTransliteration = showTransliteration,
                    )
                }
            }
            if (showRail) {
                PreviewAyahRail(
                    side = ayahSelectorSide,
                    modifier = Modifier.align(
                        if (ayahSelectorSide == AyahSelectorSide.RIGHT) {
                            Alignment.CenterEnd
                        } else {
                            Alignment.CenterStart
                        },
                    ),
                )
            }
        }
    }
}

private val PreviewQcfSize = 20.sp
/** The most of the window the preview leaf may take. */
private const val PreviewMaxScreenShare = 0.36f
/**
 * 21:91–93 occupy four exclusive Madinah lines (page 330, lines 1–4).
 *
 * Both miniatures must set the same paper — switching View is meant to show
 * one page in either language, not two different pages — so this range and
 * [PreviewMushafAyahFirst]..[PreviewMushafAyahLast] are one fact. Lines 1–3
 * stop inside 21:92, which is why the English leaf's third verse needed a
 * fourth line here rather than a shorter English sample.
 */
private const val PreviewMushafPage = 330
private const val PreviewMushafLineFirst = 1
private const val PreviewMushafLineLast = 4

/**
 * How many lines the miniature draws, and the count its reserved blank must
 * match. Derived, never written twice: a literal `3` here outlived the range
 * it described and silently emptied the leaf when the range grew.
 */
private const val PreviewMushafLineCount =
    PreviewMushafLineLast - PreviewMushafLineFirst + 1
private const val PreviewMushafSurahLatin = "Al-Anbya"
private const val PreviewMushafSurahId = 21
private const val PreviewMushafAyahFirst = 91
private const val PreviewMushafAyahLast = 93

/** The English leaf sets a smaller hand than the Arabic one — see EnglishLeafFit. */
// The miniature is a scale model, so its hand follows its measure. The preview
// card is ~0.9 of the reader's own measure, and the leaf sets ~53 characters to
// the line; at 11.sp of Garamond this block ran to ~75, which is not a page anyone is shown
// — it read as dense grey and, as reported, simply too small to see.
private val PreviewEnglishLeafSize: TextUnit
    @Composable get() = typeScale(15.sp)

/** The running head's label, a step under the prose as it is on the leaf. */
private val PreviewLeafHeadSize: TextUnit
    @Composable get() = typeScale(9.sp)

/**
 * 21:91–92 exactly as `data/quran.db` carries them — the same two verses the
 * QCF preview sets, so the two languages show the same paper.
 *
 * No full stop: the translation does not carry one, and on a printed page the
 * verse mark is what closes the sentence. The leaf sets the text as it stands.
 */
private const val SAMPLE_ENGLISH_LEAF_1 =
    "And [mention] the one who guarded her chastity, so We blew into her " +
        "[garment] through Our angel [Gabriel], and We made her and her son a " +
        "sign for the worlds"
private const val SAMPLE_ENGLISH_LEAF_2 =
    "Indeed this, your religion, is one religion, and I am your Lord, so " +
        "worship Me"
// A third verse so the miniature's well is full, as a leaf's is. Two verses
// left the folio floating under a hand's width of blank paper, which is the
// one thing a set page never looks like.
private const val SAMPLE_ENGLISH_LEAF_3 =
    "And [yet] they divided their affair among themselves, [but] all to Us " +
        "will return"

/**
 * Page 330's first four lines, under the same running head the English
 * miniature uses — never gap-stretched, scaled to the measure.
 */
@Composable
private fun PreviewMushafLeaf(
    pageNumberScript: PageNumberScript,
    modifier: Modifier,
) {
    val context = LocalContext.current
    var page by remember { mutableStateOf<MushafPage?>(null) }
    val residentFace = remember { MushafQcfFonts.cached(PreviewMushafPage) }
    var qcfFace by remember { mutableStateOf(residentFace) }
    LaunchedEffect(context) {
        val (loadedPage, loadedFace) = withContext(Dispatchers.Default) {
            val catalog = (context.applicationContext as QuranApp).repository.mushafCatalog()
            catalog.page(PreviewMushafPage) to
                (residentFace ?: MushafQcfFonts.face(context, PreviewMushafPage))
        }
        page = loadedPage
        qcfFace = loadedFace
    }
    val face = qcfFace?.family
    val typeface = qcfFace?.typeface
    val lines = remember(page) {
        page?.lines.orEmpty().filter {
            it.number in PreviewMushafLineFirst..PreviewMushafLineLast
        }
    }
    Column(modifier = modifier) {
        PreviewLeafRunningHead(pageNumberScript)
        Spacer(Modifier.height(8.dp))
        if (lines.size == PreviewMushafLineCount && face != null && typeface != null) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PreviewQcfLines(lines = lines, face = face, typeface = typeface)
            }
        } else {
            PreviewMushafReserve()
        }
    }
}

/** The leaf's four lines at full size: the room held before the page loads. */
@Composable
private fun PreviewMushafReserve() {
    val line = with(LocalDensity.current) {
        (PreviewQcfSize * MUSHAF_LINE_PITCH_EM).toDp()
    }
    Spacer(Modifier.height(line * PreviewMushafLineCount))
}

/**
 * The same leaf, in the reader's own language: the page's three verses set as
 * one ragged, whole-word paragraph in the book's hand, under the leaf's own
 * running head.
 *
 * It is the reader's rule in miniature — the sentence is the unit of the
 * English leaf as the word is of the Arabic one (`domain/EnglishLeaf.kt`) —
 * and it sets the same verses as [PreviewMushafLeaf], so switching View shows
 * one page in either language. Both are held in [PreviewHeightLock], so the
 * card does not change height when the language does.
 */
@Composable
private fun PreviewEnglishMushafLeaf(
    pageNumberScript: PageNumberScript,
    arabicMarks: Boolean,
    modifier: Modifier,
) {
    val gold = LocalQuranAccents.current.gold
    val ink = QuranTheme.ink.strong
    val leafSize = PreviewEnglishLeafSize
    val typePalette = com.beautifulquran.ui.theme.LocalQuranTypePalette.current
    val bookFontFamily = TranslationFontFamily
    val text = buildAnnotatedString {
        listOf(
            SAMPLE_ENGLISH_LEAF_1 to PreviewMushafAyahFirst,
            SAMPLE_ENGLISH_LEAF_2 to PreviewMushafAyahFirst + 1,
            SAMPLE_ENGLISH_LEAF_3 to PreviewMushafAyahLast,
        ).forEachIndexed { index, (verse, number) ->
            if (index > 0) append(" ")
            withStyle(SpanStyle(color = ink)) { append(verse) }
            // A narrow no-break space, as the leaf sets it: the mark belongs to
            // the verse it closes and must never open a line
            // (MushafEnglishSheet, "one atom").
            append("\u202F")
            appendAyahNumberMark(
                number = number,
                useArabicIndicDigits = arabicMarks,
                style = SpanStyle(
                    color = gold, fontSize = leafSize * 17f / 22f, letterSpacing = 0.em,
                ),
                bookFontFamily = bookFontFamily,
                // The leaf is set left to right whichever digits are chosen.
                ltr = true,
            )
        }
    }
    Column(modifier = modifier) {
        PreviewLeafRunningHead(pageNumberScript)
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val measurePx = with(density) { maxWidth.toPx() }
            val style = englishProseStyle(
                fontSize = leafSize,
                lineHeight = leafSize * typePalette.leafLeadingEm,
                typePalette = typePalette,
            )
            val set = remember(text, style, measurePx, density, measurer) {
                englishSetProse(text, style, measurePx, density, measurer)
            }
            Text(text = set, style = style, softWrap = set.englishSoftWrap)
        }
    }
}

/**
 * Both Mushaf hands number their leaf in the same running-head arrangement.
 */
@Composable
private fun PreviewLeafRunningHead(pageNumberScript: PageNumberScript) {
    val ink = QuranTheme.ink.muted
    val style = MaterialTheme.typography.labelSmall.copy(
        fontSize = PreviewLeafHeadSize,
        letterSpacing = mixedCaseTrackingEm(0.10f).em,
    )
    MushafRunningHead(
        page = PreviewMushafPage,
        pageNumberScript = pageNumberScript,
        chapter = PreviewMushafSurahLatin,
        modifier = Modifier.fillMaxWidth(),
    ) { text, align, labelModifier ->
        Text(
            text = text,
            style = mushafHeadStyle(style, text),
            color = ink,
            textAlign = align,
            maxLines = 1,
            modifier = labelModifier,
        )
    }
}

/** One drawn cell of a preview line — a word, or the circled mark after it. */
private data class PreviewQcfCell(val text: String, val mark: Boolean)

private fun previewQcfCells(line: MushafLine): List<PreviewQcfCell> = buildList {
    line.tokens.forEach { token ->
        val raw = token.word.qcfV2
        add(
            PreviewQcfCell(
                text = if (raw.isNotEmpty()) {
                    qcfWordGlyphs(raw, token.endsAyah)
                } else {
                    token.word.arabic
                },
                mark = false,
            ),
        )
        val mark = if (raw.isNotEmpty()) qcfTrailingMark(raw, token.endsAyah) else ""
        if (mark.isNotEmpty()) add(PreviewQcfCell(text = mark, mark = true))
    }
}

@Composable
private fun PreviewQcfLines(
    lines: List<MushafLine>,
    face: FontFamily,
    typeface: android.graphics.Typeface,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val gold = LocalQuranAccents.current.gold
    val density = LocalDensity.current
    val cells = remember(lines) { lines.map { previewQcfCells(it) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurePx = constraints.maxWidth.toFloat()
        val base = TextStyle(
            fontFamily = face,
            fontSize = PreviewQcfSize,
            lineHeight = MUSHAF_LINE_PITCH_EM.em,
            textDirection = TextDirection.Rtl,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        val fontPx = with(density) { PreviewQcfSize.toPx() }
        val rawCells = remember(cells, typeface, fontPx) {
            cells.map { line -> mushafLineCells(line.map { it.text }, typeface, fontPx, 1f) }
        }
        val needed = rawCells.map { line ->
            line.sumOf { it.inkWidth.toDouble() }.toFloat() +
                (line.size - 1).coerceAtLeast(0) * MUSHAF_WORD_GAP_EM * fontPx
        }
        val longest = needed.maxOrNull() ?: 0f
        val sizeScale = if (longest > measurePx && longest > 0f) measurePx / longest else 1f
        val fitted = base.copy(fontSize = PreviewQcfSize * sizeScale)
        val fittedPx = fontPx * sizeScale
        Column(Modifier.fillMaxWidth()) {
            cells.forEach { line ->
                val lineCells = mushafLineCells(line.map { it.text }, typeface, fittedPx, 1f)
                val inkWidth = lineCells.sumOf { it.inkWidth.toDouble() }.toFloat()
                val fit = mushafLineFit(
                    inkWidthPx = inkWidth,
                    gapCount = (line.size - 1).coerceAtLeast(0),
                    measureWidthPx = measurePx,
                    fontPx = fittedPx,
                )
                val style = if (fit.scale == 1f) {
                    fitted
                } else {
                    fitted.copy(textGeometricTransform = TextGeometricTransform(scaleX = fit.scale))
                }
                val placedCells = if (fit.scale == 1f) {
                    lineCells
                } else {
                    mushafLineCells(line.map { it.text }, typeface, fittedPx, fit.scale)
                }
                PreviewQcfLine(metrics = placedCells, fit = fit) {
                    line.forEach { cell ->
                        Text(
                            text = cell.text,
                            style = style.copy(color = if (cell.mark) gold else ink),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewQcfLine(
    metrics: List<MushafCell>,
    fit: com.beautifulquran.domain.MushafLineFit,
    content: @Composable () -> Unit,
) {
    Layout(modifier = Modifier.fillMaxWidth(), content = content) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val origins = mushafCellOrigins(
            cells = metrics,
            count = placeables.size,
            width = constraints.maxWidth.toFloat(),
            fit = fit,
        )
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { index, placeable ->
                placeable.place(
                    origins.getOrElse(index) { 0f }.roundToInt(),
                    (height - placeable.height) / 2,
                )
            }
        }
    }
}

@Composable
private fun PreviewArabicLine(
    text: String,
    number: Int,
    arabicMarks: Boolean,
    showGloss: Boolean = false,
    glossVisible: Boolean = showGloss,
    modifier: Modifier = Modifier,
) {
    val arabicType = LocalScrollArabicType.current
    val arabicSize = PreviewArabicSize * arabicType.sizeScale
    val gold = LocalQuranAccents.current.gold
    val ink = MaterialTheme.colorScheme.onSurface
    val bookFontFamily = TranslationFontFamily
    if (showGloss) {
        val markBox = with(LocalDensity.current) { (PreviewArabicSize * 1.9f).toDp() }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Row(
                modifier = modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                SAMPLE_WORDS.forEach { (arabic, gloss) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = arabic,
                            fontFamily = arabicType.fontFamily,
                            fontSize = arabicSize,
                            lineHeight = 1.4.em,
                            color = ink,
                        )
                        Text(
                            text = gloss,
                            fontSize = PreviewGlossSize,
                            lineHeight = 13.sp,
                            color = ink.copy(alpha = 0.62f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.alpha(if (glossVisible) 1f else 0f),
                        )
                    }
                }
                Box(
                    modifier = Modifier.requiredHeight(markBox),
                    contentAlignment = Alignment.Center,
                ) {
                    AyahNumberMark(
                        number = number,
                        fontScale = 0.8f,
                        useArabicIndicDigits = arabicMarks,
                    )
                }
            }
        }
        return
    }
    val run = buildAnnotatedString {
        withStyle(SpanStyle(color = ink, fontFamily = arabicType.fontFamily, fontSize = arabicSize)) {
            append(text)
        }
        append("\u00a0")
        appendAyahNumberMark(
            number = number,
            useArabicIndicDigits = arabicMarks,
            style = SpanStyle(
                color = gold,
                fontSize = PreviewArabicSize * 20f / 30f,
            ),
            bookFontFamily = bookFontFamily,
        )
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Text(
            text = run,
            fontFamily = arabicType.fontFamily,
            fontSize = arabicSize,
            lineHeight = 1.9.em,
            textAlign = TextAlign.Right,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/** English lyric: the verse is the prose, with ﴿N﴾ glued to the last word. */
@Composable
private fun PreviewEnglishLyric(
    verse: String,
    number: Int,
    arabicMarks: Boolean,
) {
    val gold = LocalQuranAccents.current.gold
    val ink = QuranTheme.ink.strong
    val lyricSize = PreviewLyricSize
    val markSize = lyricSize * 17f / typeScale(22.sp).value
    val bookFontFamily = TranslationFontFamily
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = ink)) { append(verse) }
        append(" ")
        appendAyahNumberMark(
            number = number,
            useArabicIndicDigits = arabicMarks,
            style = SpanStyle(
                color = gold,
                fontSize = markSize,
            ),
            bookFontFamily = bookFontFamily,
            ltr = true,
        )
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            fontFamily = TranslationFontFamily,
            fontSize = lyricSize,
            lineHeight = 1.5.em,
            style = MaterialTheme.typography.bodyLarge.copy(
                textDirection = TextDirection.Ltr,
            ),
        )
    }
}

/**
 * Sets [content] whole on the leaf, never sliced through a line.
 *
 * The leaf keeps one height ([PreviewHeightLock]), so a busy page at the top of
 * the size dial can need more than there is. It used to be cut wherever the
 * leaf ended, through the middle of a verse. Now the type is set down until the
 * last line stands clear; a page that fits is set at exactly the reader's size.
 */
@Composable
private fun PreviewWholeLines(modifier: Modifier, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    SubcomposeLayout(modifier) { constraints ->
        val open = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val pages = mutableMapOf<Float, Placeable>()
        fun set(scale: Float): Placeable = pages.getOrPut(scale) {
            subcompose(scale) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                    Column { content() }
                }
            }.single().measure(open)
        }

        val page = set(
            previewFitScale(density.fontScale) { set(it).height <= constraints.maxHeight },
        )
        layout(constraints.maxWidth, constraints.maxHeight) { page.place(0, 0) }
    }
}

/**
 * Invisible copies of the pages that decide the leaf's height: the bilingual
 * page at the base size, the Arabic page at the top of the size dial, and both
 * mushaf miniatures. The preview Box sizes to the tallest, so Layout / View /
 * gloss / notes / folio script / text size never resize it.
 */
@Composable
private fun PreviewHeightLock(contentPad: Modifier, mushafDensity: Density) {
    Column(Modifier.alpha(0f).then(contentPad)) {
        PreviewLockedScrollBody(ReadingMode.ARABIC_ENGLISH)
    }
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(base.density, base.fontScale * FONT_SCALE_MAX),
    ) {
        Column(Modifier.alpha(0f).then(contentPad)) {
            PreviewLockedScrollBody(ReadingMode.ARABIC_ONLY)
        }
    }
    // Both leaves are measured at the density they are drawn at: a Mushaf
    // preview ignores the system text size (see [ReadingPreview]), so locking
    // them at that size reserved a far taller box than either leaf fills —
    // at 2x text on a 360 dp phone, the whole screen.
    CompositionLocalProvider(LocalDensity provides mushafDensity) {
        // The reserve, never the loaded lines: those are scaled down to the
        // measure, so locking on them shrank the leaf as the page arrived.
        Column(Modifier.alpha(0f).then(contentPad)) {
            PreviewLeafRunningHead(PageNumberScript.BOTH)
            Spacer(Modifier.height(8.dp))
            PreviewMushafReserve()
        }
        // The English leaf has to be measured too, not assumed shorter than the
        // Arabic one: English prose wraps to more lines as the card narrows.
        Column(Modifier.alpha(0f).then(contentPad)) {
            PreviewEnglishMushafLeaf(
                pageNumberScript = PageNumberScript.BOTH,
                arabicMarks = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PreviewLockedScrollBody(readingMode: ReadingMode) = PreviewScrollBody(
    readingMode = readingMode,
    arabicMarks = true,
    pageNumberScript = PageNumberScript.BOTH,
    showNote = true,
    showGloss = readingMode == ReadingMode.ARABIC_ENGLISH,
    showTranslation = readingMode == ReadingMode.ARABIC_ENGLISH,
    showTransliteration = false,
)

/** The scroll page in miniature: what the leaf draws, and what its lock measures. */
@Composable
private fun PreviewScrollBody(
    readingMode: ReadingMode,
    arabicMarks: Boolean,
    pageNumberScript: PageNumberScript,
    showNote: Boolean,
    showGloss: Boolean,
    showTranslation: Boolean,
    showTransliteration: Boolean,
) {
    if (readingMode == ReadingMode.ENGLISH_ONLY) {
        PreviewEnglishLyric(
            // The lyric is the words' own English, so the translation under it says something else.
            if (showTranslation) SAMPLE_WORDS.joinToString(" ") { it.second } else SAMPLE_ENGLISH,
            number = SAMPLE_AYAH_1,
            arabicMarks = arabicMarks,
        )
        if (showTranslation) {
            Spacer(Modifier.height(12.dp))
            PreviewTranslation()
        }
        PageBreak(
            page = SAMPLE_PAGE,
            script = pageNumberScript,
            contentPadding = PreviewFolioPad,
        )
        PreviewEnglishLyric(
            SAMPLE_ENGLISH_2,
            number = SAMPLE_AYAH_2,
            arabicMarks = arabicMarks,
        )
        return
    }
    val arabicOnly = readingMode == ReadingMode.ARABIC_ONLY
    PreviewArabicLine(
        SAMPLE_ARABIC_1,
        number = SAMPLE_AYAH_1,
        arabicMarks = arabicMarks,
        showGloss = showGloss,
    )
    if (showTransliteration && !arabicOnly) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = SAMPLE_TRANSLIT,
            fontFamily = TranslationFontFamily,
            fontSize = PreviewLyricSize * 13f / 18f,
            lineHeight = 1.4.em,
            style = MaterialTheme.typography.bodyLarge,
            color = QuranTheme.ink.tertiary,
        )
    }
    if (showTranslation) {
        Spacer(Modifier.height(12.dp))
        PreviewTranslation()
    }
    if (showNote) {
        Spacer(Modifier.height(12.dp))
        PreviewAnnotation()
    }
    PageBreak(
        page = SAMPLE_PAGE,
        script = pageNumberScript,
        contentPadding = PreviewFolioPad,
    )
    if (arabicOnly && !showTranslation) {
        PreviewArabicLine(
            SAMPLE_ARABIC_2,
            number = SAMPLE_AYAH_2,
            arabicMarks = arabicMarks,
        )
    }
}

@Composable
private fun PreviewTranslation() {
    Text(
        text = SAMPLE_ENGLISH,
        fontFamily = TranslationFontFamily,
        fontSize = PreviewTranslationSize,
        lineHeight = 21.sp,
        color = QuranTheme.ink.secondary,
    )
}

private const val PREVIEW_RAIL_AYAHS = 7

/** Collapsed dash stack, flush to the leaf edge — same bars as the reader rail. */
@Composable
private fun PreviewAyahRail(
    side: AyahSelectorSide,
    modifier: Modifier = Modifier,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val mirrored = side == AyahSelectorSide.RIGHT
    Canvas(
        modifier
            .width(18.dp)
            .height(collapsedStackSpanDp(PREVIEW_RAIL_AYAHS).dp),
    ) {
        val count = symbolicAyahBarCount(PREVIEW_RAIL_AYAHS)
        val barH = 1.5.dp.toPx()
        val spacing = (72.dp.toPx() / count).coerceIn(4.dp.toPx(), 8.dp.toPx())
        val step = barH + spacing
        val centerY = size.height / 2f
        val barWidth = 10.dp.toPx()
        val corner = CornerRadius(barH, barH)
        fun rectLeft(x: Float, width: Float) =
            if (mirrored) size.width - x - width else x
        for (index in 0 until count) {
            val relative = index - (count - 1) / 2f
            val y = centerY + relative * step
            val focus = (1f - abs(index.toFloat())).coerceIn(0f, 1f)
            val width = barWidth * (0.7f + 0.45f * focus) + barH
            drawRoundRect(
                color = onSurface.copy(alpha = 0.18f + 0.72f * focus),
                topLeft = Offset(rectLeft(-barH, width), y - barH / 2f),
                size = Size(width, barH),
                cornerRadius = corner,
            )
        }
    }
}

/** Settled ḥāshiya: ruby rule + Cormorant italic, same hand as the reader. */
@Composable
private fun PreviewAnnotation() {
    val accents = LocalQuranAccents.current
    val rule = accents.bookmarkRibbon.copy(alpha = 0.92f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(Modifier.width(2.dp).fillMaxHeight()) {
            val x = size.width / 2f
            drawLine(
                color = rule,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = size.width,
                cap = StrokeCap.Round,
            )
        }
        Text(
            text = SAMPLE_NOTE,
            style = verseAnnotationStyle(fontSize = 14.sp, lineHeight = 20.sp, fontScale = 0.8f),
            color = accents.annotationInk.copy(alpha = VERSE_ANNOTATION_INK_ALPHA),
        )
    }
}

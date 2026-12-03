package com.beautifulquran.ui.settings

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beautifulquran.data.BookTypeface
import com.beautifulquran.data.MushafBannerStyle
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.ScrollArabicFace
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.ui.reader.InkLabPanel
import com.beautifulquran.ui.reader.MushafSurahTitleBand
import com.beautifulquran.ui.reader.PaperInkStudyActivity
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import com.beautifulquran.ui.theme.InkCircledChoiceRow
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.ui.theme.LocalWideGamut
import com.beautifulquran.ui.theme.verticalFadingEdges

/**
 * Developer appearance tools with the reader's own preview held above them.
 * Preview theme, layout and language are local auditions; font, banner and
 * lab edits still use their existing settings and session stores.
 */
@Composable
internal fun StyleKitScreen(
    viewModel: SettingsViewModel,
    inkPreview: SettingsInkPreviewState,
    showComponents: Boolean,
    onOpenComponents: () -> Unit,
    onCloseComponents: () -> Unit,
    onOpenOrnaments: () -> Unit,
    onBack: () -> Unit,
) {
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    val surahs by viewModel.surahs.collectAsStateWithLifecycle()
    var theme by rememberSaveable { mutableStateOf(settings.themeMode) }
    var layout by rememberSaveable { mutableStateOf(settings.readingLayout) }
    var mode by rememberSaveable { mutableStateOf(settings.readingMode) }
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val wideGamut = LocalWideGamut.current

    if (showComponents) {
        ComponentKitScreen(viewModel, inkPreview, onCloseComponents)
        return
    }

    CompositionLocalProvider(LocalNuqtaParams provides inkPreview.nuqtaParams) {
        Column(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.systemBars),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 28.dp)) {
                Spacer(Modifier.height(20.dp))
                BackChevron(onBack)
                Spacer(Modifier.height(6.dp))
                Text("Style Kit", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                BeautifulQuranTheme(
                    themeMode = theme,
                    typeface = settings.activeBookTypeface,
                    scrollArabicFace = settings.activeScrollArabicFace,
                    wideGamut = wideGamut,
                ) {
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
                        if (layout == ReadingLayout.MUSHAF) {
                            MushafSurahTitleBand(
                                surah = surahs.firstOrNull { it.id == 21 },
                                fontSize = 18.sp,
                                bandHeight = 40.dp,
                                latin = mode == ReadingMode.ENGLISH_ONLY,
                            )
                        }
                        ReadingPreview(
                            readingMode = mode,
                            readingLayout = layout,
                            verseNumberScript = settings.verseNumberScript,
                            pageNumberScript = settings.pageNumberScript,
                            ayahSelectorSide = settings.ayahSelectorSide,
                            annotationsEnabled = settings.annotationsEnabled,
                            showWordGloss = settings.showWordGloss,
                            fontScale = settings.fontScale,
                            showTranslation = true,
                            showTransliteration = settings.showTransliteration,
                        )
                    }
                }
            }
            Column(
                Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth()
                    .verticalFadingEdges(MaterialTheme.colorScheme.background, top = 16.dp, bottom = 40.dp)
                    .verticalScroll(scroll)
                    .padding(horizontal = 28.dp),
            ) {
                Section("Preview modes")
                Caption("Theme, layout and language here change only this preview.")
                InkCircledChoiceRow(
                    entries = ThemeMode.entries,
                    selected = theme,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    spacing = 16.dp,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = ::themeLabel,
                    onSelect = { theme = it },
                    params = inkPreview.brushParams,
                    paintToken = inkPreview.paintToken,
                )
                InkCircledChoiceRow(
                    entries = ReadingLayout.entries,
                    selected = layout,
                    label = { if (it == ReadingLayout.SCROLL) "Scroll" else "Mushaf" },
                    onSelect = {
                        val preview = applyReadingLayout(settings.copy(readingMode = mode), it)
                        layout = preview.readingLayout
                        mode = preview.readingMode
                    },
                    params = inkPreview.brushParams,
                    paintToken = inkPreview.paintToken,
                )
                InkCircledChoiceRow(
                    entries = if (layout == ReadingLayout.MUSHAF) MUSHAF_VIEW_MODES else listOf(
                        ReadingMode.ARABIC_ONLY, ReadingMode.ENGLISH_ONLY, ReadingMode.ARABIC_ENGLISH,
                    ),
                    selected = mode,
                    label = { if (it == ReadingMode.ARABIC_ENGLISH) "Both" else readingModeLabel(it) },
                    onSelect = { mode = it },
                    params = inkPreview.brushParams,
                    paintToken = inkPreview.paintToken,
                )

                Section("English type")
                BookTypeface.entries.forEach { face ->
                    SelectRow(
                        label = face.label,
                        selected = settings.bookTypeface == face,
                        onClick = {
                            viewModel.settings.update { it.copy(bookTypeface = face) }
                            mode = ReadingMode.ENGLISH_ONLY
                        },
                    )
                }
                Caption("Applied throughout the app. Junicode is the shipped face; EB Garamond stays for comparison.")

                Section("Scroll Arabic")
                ScrollArabicFace.entries.forEach { face ->
                    SelectRow(
                        label = face.label,
                        selected = settings.scrollArabicFace == face,
                        onClick = {
                            viewModel.settings.update { it.copy(scrollArabicFace = face) }
                            layout = ReadingLayout.SCROLL
                            mode = ReadingMode.ARABIC_ONLY
                        },
                    )
                }
                Caption("Applied to Scroll. Faces match Hafs’s letter height; verse marks stay in Hafs. Mushaf keeps its page faces.")

                Section("Chapter banner")
                MushafBannerStyle.entries.forEach { style ->
                    SelectRow(
                        label = style.label,
                        selected = settings.mushafBannerStyle == style,
                        onClick = {
                            viewModel.settings.update { it.copy(mushafBannerStyle = style) }
                            val preview = applyReadingLayout(settings.copy(readingMode = mode), ReadingLayout.MUSHAF)
                            layout = preview.readingLayout
                            mode = preview.readingMode
                        },
                    )
                }
                Caption("Applied to Arabic and English Mushaf.")

                Section("Ink tuning")
                Caption("Live reader controls, including sweep, repeats, glimmer and guides. Play a recitation in the reader to judge motion.")
                InkLabPanel()

                Section("Studies & components")
                NavigateRow(
                    label = "Component kit",
                    note = "Nuqta, ink check and brush circle",
                    onClick = onOpenComponents,
                )
                Spacer(Modifier.height(12.dp))
                NavigateRow(
                    label = "Ornaments Lab",
                    note = "Explore and save star-and-cross ornament seeds",
                    onClick = onOpenOrnaments,
                )
                if (Build.VERSION.SDK_INT >= 33) {
                    Spacer(Modifier.height(12.dp))
                    NavigateRow(
                        label = "Paper ink study",
                        note = "Compare inside-out and bottom-up ink filling",
                        onClick = { context.startActivity(Intent(context, PaperInkStudyActivity::class.java)) },
                    )
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

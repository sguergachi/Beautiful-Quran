package com.beautifulquran.ui.settings

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beautifulquran.data.BookTypeface
import com.beautifulquran.data.MushafBannerStyle
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.ScrollArabicFace
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.domain.MUSHAF_VIEW_MODES
import com.beautifulquran.domain.applyReadingLayout
import com.beautifulquran.domain.readingModeLabel
import com.beautifulquran.domain.themeLabel
import com.beautifulquran.ui.reader.InkLabPanel
import com.beautifulquran.ui.reader.MushafSurahTitleBand
import com.beautifulquran.ui.reader.PaperInkStudyActivity
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import com.beautifulquran.ui.theme.DisclosureChevron
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.ui.theme.LocalWideGamut
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.verticalFadingEdges

private enum class StyleKitTab(val label: String) {
    TYPE("Typography"), BANNERS("Banners"), INK("Ink"), TOOLS("Tools"),
}

/** Tabbed appearance tools; preview auditions never change the reader's mode. */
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
    var tab by rememberSaveable { mutableStateOf(StyleKitTab.TYPE) }
    var theme by rememberSaveable { mutableStateOf(settings.themeMode) }
    var layout by rememberSaveable { mutableStateOf(settings.readingLayout) }
    var mode by rememberSaveable { mutableStateOf(settings.readingMode) }
    var setupExpanded by rememberSaveable { mutableStateOf(false) }
    val typeScroll = rememberScrollState()
    val bannerScroll = rememberScrollState()
    val toolsScroll = rememberScrollState()
    val context = LocalContext.current
    val wideGamut = LocalWideGamut.current

    if (showComponents) {
        ComponentKitScreen(viewModel, inkPreview, onCloseComponents)
        return
    }

    CompositionLocalProvider(LocalNuqtaParams provides inkPreview.nuqtaParams) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.systemBars),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackChevron(onBack)
                    Text(
                        "Style Kit",
                        style = MaterialTheme.typography.headlineMedium,
                        color = QuranTheme.ink.strong,
                    )
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp).selectableGroup()) {
                    StyleKitTab.entries.forEach { entry ->
                        Column(
                            Modifier.weight(1f)
                                .semantics { selected = tab == entry }
                                .quietClickable(role = Role.Tab) { tab = entry }
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                entry.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (tab == entry) QuranTheme.ink.strong else QuranTheme.ink.muted,
                            )
                            Spacer(Modifier.height(8.dp))
                            Spacer(
                                Modifier.fillMaxWidth(0.5f).height(2.dp)
                                    .background(if (tab == entry) QuranTheme.accents.greenInk else androidx.compose.ui.graphics.Color.Transparent),
                            )
                        }
                    }
                }
            }
            if (tab == StyleKitTab.INK) {
                Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 28.dp)) {
                    Spacer(Modifier.height(16.dp))
                    Caption("Tune live ink. Use reader playback to judge the sweep and glow.")
                    Spacer(Modifier.height(16.dp))
                    InkLabPanel(modifier = Modifier.weight(1f), expanded = true)
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                Column(
                    Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth()
                        .verticalFadingEdges(MaterialTheme.colorScheme.background, top = 12.dp, bottom = 32.dp)
                        .verticalScroll(when (tab) {
                            StyleKitTab.TYPE -> typeScroll
                            StyleKitTab.BANNERS -> bannerScroll
                            else -> toolsScroll
                        })
                        .padding(horizontal = 28.dp),
                ) {
                    Spacer(Modifier.height(16.dp))
                    if (tab != StyleKitTab.TOOLS) {
                        val previewLayout = if (tab == StyleKitTab.BANNERS) ReadingLayout.MUSHAF else layout
                        val previewMode = applyReadingLayout(settings.copy(readingMode = mode), previewLayout).readingMode
                        Row(
                            Modifier.fillMaxWidth().quietClickable { setupExpanded = !setupExpanded }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Preview", style = MaterialTheme.typography.titleMedium, color = QuranTheme.ink.strong)
                                Caption("${themeLabel(theme)} · ${if (previewLayout == ReadingLayout.SCROLL) "Scroll" else "Mushaf"} · ${readingModeLabel(previewMode)}")
                            }
                            DisclosureChevron(expanded = setupExpanded)
                        }
                        if (setupExpanded) {
                            Caption("Changes here affect only this preview.")
                            PreviewChoices("Theme", ThemeMode.entries, theme, ::themeLabel) { theme = it }
                            if (tab == StyleKitTab.TYPE) {
                                PreviewChoices("Layout", ReadingLayout.entries, layout,
                                    { if (it == ReadingLayout.SCROLL) "Scroll" else "Mushaf" },
                                ) {
                                    mode = applyReadingLayout(settings.copy(readingMode = mode), it).readingMode
                                    layout = it
                                }
                            }
                            PreviewChoices(
                                "Language",
                                if (previewLayout == ReadingLayout.MUSHAF) MUSHAF_VIEW_MODES else ReadingMode.entries,
                                previewMode, ::readingModeLabel,
                            ) { mode = it }
                            Spacer(Modifier.height(16.dp))
                        }
                        BeautifulQuranTheme(
                            themeMode = theme,
                            typeface = settings.activeBookTypeface,
                            scrollArabicFace = settings.activeScrollArabicFace,
                            wideGamut = wideGamut,
                        ) {
                            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
                                if (tab == StyleKitTab.BANNERS) {
                                    MushafSurahTitleBand(
                                        surah = surahs.firstOrNull { it.id == 21 },
                                        fontSize = 18.sp,
                                        bandHeight = 56.dp,
                                        latin = previewMode == ReadingMode.ENGLISH_ONLY,
                                    )
                                }
                                ReadingPreview(
                                    readingMode = previewMode,
                                    readingLayout = previewLayout,
                                    verseNumberScript = settings.verseNumberScript,
                                    pageNumberScript = settings.pageNumberScript,
                                    fontScale = settings.fontScale,
                                    showFrame = false,
                                )
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                    when (tab) {
                        StyleKitTab.TYPE -> {
                            SectionLabel("English font")
                            Spacer(Modifier.height(8.dp))
                            BookTypeface.entries.forEach { face ->
                                SelectRow(face.label, settings.bookTypeface == face, {
                                    viewModel.settings.update { it.copy(bookTypeface = face) }
                                    mode = ReadingMode.ENGLISH_ONLY
                                })
                            }
                            Spacer(Modifier.height(28.dp))
                            SectionLabel("Arabic font · Scroll")
                            Spacer(Modifier.height(8.dp))
                            ScrollArabicFace.entries.forEach { face ->
                                SelectRow(face.label, settings.scrollArabicFace == face, {
                                    viewModel.settings.update { it.copy(scrollArabicFace = face) }
                                    layout = ReadingLayout.SCROLL
                                    mode = ReadingMode.ARABIC_ONLY
                                })
                            }
                            Spacer(Modifier.height(16.dp))
                            Caption("Font choices apply across the app. Mushaf keeps its own Arabic page faces.")
                        }
                        StyleKitTab.BANNERS -> {
                            SectionLabel("Chapter banner")
                            Spacer(Modifier.height(8.dp))
                            MushafBannerStyle.entries.forEach { style ->
                                SelectRow(style.label, settings.mushafBannerStyle == style, {
                                    viewModel.settings.update { it.copy(mushafBannerStyle = style) }
                                })
                            }
                            Spacer(Modifier.height(16.dp))
                            Caption("Shared by Arabic and English Mushaf.")
                        }
                        StyleKitTab.TOOLS -> {
                            NavigateRow("Component kit", "Nuqta, ink check and brush circle", onOpenComponents)
                            Spacer(Modifier.height(28.dp))
                            NavigateRow("Ornaments Lab", "Explore and save ornament seeds", onOpenOrnaments)
                            if (Build.VERSION.SDK_INT >= 33) {
                                Spacer(Modifier.height(28.dp))
                                NavigateRow("Paper ink study", "Compare two ways of filling the letters") {
                                    context.startActivity(Intent(context, PaperInkStudyActivity::class.java))
                                }
                            }
                        }
                        StyleKitTab.INK -> Unit
                    }
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}

/** Wrapping preview choices: no clipped brush circles or sideways scrolling. */
@Composable
private fun <T> ColumnScope.PreviewChoices(
    title: String,
    entries: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Spacer(Modifier.height(16.dp))
    SectionLabel(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.selectableGroup()) {
        entries.forEach { entry ->
            Text(
                label(entry),
                style = MaterialTheme.typography.bodyLarge,
                color = if (entry == selected) QuranTheme.accents.greenInk else QuranTheme.ink.muted,
                modifier = Modifier.semantics { this.selected = entry == selected }
                    .quietClickable(role = Role.RadioButton) { onSelect(entry) }
                    .padding(vertical = 12.dp),
            )
        }
    }
}

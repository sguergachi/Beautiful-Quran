package com.beautifulquran.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beautifulquran.data.QfTextRepository
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.TextStatus
import com.beautifulquran.domain.TEXT_WITHDRAWN
import com.beautifulquran.domain.textProgress
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.source
import com.beautifulquran.domain.wantsText
import com.beautifulquran.domain.withTafsir
import com.beautifulquran.domain.withTranslation
import com.beautifulquran.ui.theme.BrushCheckParams
import com.beautifulquran.ui.theme.InkNuqta
import com.beautifulquran.ui.theme.LocalNuqtaParams
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.RowChoiceMs
import com.beautifulquran.ui.theme.paperSelectHaptic
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.shippedCheckParams
import com.beautifulquran.ui.theme.verticalFadingEdges
import kotlinx.coroutines.delay

/** Every English translation and tafsir: switch each on, tap one to choose it, its wheel downloads or deletes it. */
@Composable
internal fun TextsPage(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    checkParams: BrushCheckParams = shippedCheckParams(),
    checkPaintToken: Int = 0,
) {
    val settings by viewModel.settings.settings.collectAsStateWithLifecycle()
    // The one whose red bin is asking, by Quran Foundation id.
    var asking by remember { mutableStateOf<Int?>(null) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(asking) {
        if (asking == null) return@LaunchedEffect
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                ArmedMs, containsIcons = true, containsText = true, containsControls = true,
            ) ?: ArmedMs,
        )
        asking = null
    }

    @Composable
    fun row(name: String, about: String, resourceId: Int, text: QfTextRepository?, selected: Boolean, onSelect: () -> Unit) =
        TextRow(
            name, about, text, selected,
            wanted = settings.wantsText(resourceId),
            asking = asking == resourceId,
            onSelect = { asking = null; onSelect() },
            onDownload = { text?.let { viewModel.keepText(resourceId, it) } },
            onStop = { viewModel.stopText(resourceId) },
            onAsk = { asking = resourceId },
            onDelete = { asking = null; text?.let { viewModel.deleteText(resourceId, it) } },
        )

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxHeight()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalFadingEdges(color = MaterialTheme.colorScheme.background, top = 20.dp, bottom = 40.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
        ) {
            Spacer(Modifier.height(20.dp))
            BackChevron(onBack)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Translations & tafsir",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            LeafIntro("Switch on what is read under the verses. Choose a work to read it; each downloads once, then opens offline.")

            Section("Translations")
            ToggleRow(
                label = "Ayah translation",
                checked = settings.showTranslation,
                onChange = { value -> viewModel.settings.update { it.copy(showTranslation = value) } },
                checkParams = checkParams,
                checkPaintToken = checkPaintToken,
            )
            TranslationEdition.entries.forEach { edition ->
                val source = edition.source
                row(
                    source.name, source.about, source.resourceId, viewModel.translations[edition],
                    settings.showTranslation && edition == settings.translationEdition,
                ) {
                    viewModel.settings.update { it.withTranslation(edition) }
                }
            }

            Section("Tafsir")
            ToggleRow(
                label = "Tafsir",
                checked = settings.tafsirEnabled,
                onChange = { value -> viewModel.settings.update { it.copy(tafsirEnabled = value) } },
                checkParams = checkParams,
                checkPaintToken = checkPaintToken,
            )
            TafsirEdition.entries.forEach { edition ->
                val source = edition.source
                row(
                    source.scholar, source.work, source.resourceId, viewModel.tafsirs[edition],
                    settings.tafsirEnabled && edition == settings.tafsirEdition,
                ) { viewModel.settings.update { it.withTafsir(edition) } }
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

@Composable
private fun TextRow(
    name: String,
    about: String,
    /** Null for the translation the app comes with. */
    text: QfTextRepository?,
    selected: Boolean,
    wanted: Boolean,
    asking: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onStop: () -> Unit,
    onAsk: () -> Unit,
    onDelete: () -> Unit,
) {
    val view = LocalView.current
    val nameInk by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSurface else QuranTheme.ink.secondary,
        animationSpec = tween(RowChoiceMs),
        label = "textSelectInk",
    )
    val status = text?.status?.collectAsStateWithLifecycle()?.value
    val share = text?.share?.collectAsStateWithLifecycle()?.value ?: 0f
    val kept = status == TextStatus.KEPT
    // Asked for, but the reader's own words are still downloading ahead of it.
    val withdrawn = wanted && status == TextStatus.WITHDRAWN
    val coming = text != null && wanted && !kept && !withdrawn
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .semantics { this.selected = selected }
                .quietClickable(role = Role.RadioButton) {
                    if (!selected) view.paperSelectHaptic()
                    onSelect()
                }
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
        ) {
            InkNuqta(selected = selected, params = LocalNuqtaParams.current)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = nameInk,
                )
                Text(
                    text = when {
                        asking -> "Tap again to delete"
                        withdrawn -> TEXT_WITHDRAWN
                        coming -> textProgress(share, waiting = status == TextStatus.WAITING, verse = null)
                        else -> about
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (asking) lettingGoInk() else QuranTheme.ink.muted,
                    // Red words that say what a tap does take the tap as well.
                    modifier = if (asking) Modifier.pointerInput(Unit) { detectTapGestures { onDelete() } } else Modifier,
                )
            }
        }
        if (text != null) {
            KeptWheel(
                share = share,
                action = if (kept) "Delete" else if (coming) "Pause" else "Download",
                description = when {
                    asking -> "Tap again to delete $name"
                    kept -> "Delete $name"
                    coming -> "Stop downloading $name"
                    else -> "Download $name"
                },
                enabled = true,
                armed = asking,
                onClick = when {
                    asking -> onDelete
                    kept -> onAsk
                    coming -> onStop
                    else -> onDownload
                },
                modifier = Modifier.width(48.dp),
            )
        }
    }
}

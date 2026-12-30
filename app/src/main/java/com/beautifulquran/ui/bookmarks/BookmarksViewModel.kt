package com.beautifulquran.ui.bookmarks

import com.beautifulquran.domain.EnglishTypography
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beautifulquran.data.BookmarkRepository
import com.beautifulquran.data.AnnotationRepository
import com.beautifulquran.data.QuranRepository
import com.beautifulquran.data.SettingsRepository
import com.beautifulquran.data.TranslationRepository
import com.beautifulquran.data.changes
import com.beautifulquran.data.model.BookmarkedAyah
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.normalizeArabicForSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class BookmarkSection(
    val surah: Surah,
    val ayahs: List<BookmarkedAyah>,
)

data class BookmarksUiState(
    val query: String = "",
    val totalCount: Int = 0,
    val sections: List<BookmarkSection> = emptyList(),
    /** Annotation text keyed by "surahId:ayah" for quick lookup in the index. */
    val annotations: Map<String, String> = emptyMap(),
    val annotationsEnabled: Boolean = true,
    val loading: Boolean = true,
)

internal const val BOOKMARK_SECTION_PREVIEW_LIMIT = 5

internal fun isBookmarkSectionCollapsed(
    surahId: Int,
    collapsedSurahs: Set<Int>,
    searching: Boolean,
): Boolean = !searching && surahId in collapsedSurahs

internal fun visibleBookmarkAyahs(
    ayahs: List<BookmarkedAyah>,
    expanded: Boolean,
    searching: Boolean,
): List<BookmarkedAyah> =
    if (expanded || searching) ayahs else ayahs.take(BOOKMARK_SECTION_PREVIEW_LIMIT)

internal fun hiddenBookmarkCount(
    ayahs: List<BookmarkedAyah>,
    expanded: Boolean,
    searching: Boolean,
): Int = if (expanded || searching) 0 else (ayahs.size - BOOKMARK_SECTION_PREVIEW_LIMIT).coerceAtLeast(0)

internal fun bookmarkDisclosureLabel(hiddenCount: Int, expanded: Boolean): String = when {
    expanded -> "Show fewer bookmarks"
    hiddenCount == 1 -> "Show 1 more bookmark"
    else -> "Show $hiddenCount more bookmarks"
}

/** Filters bookmark text and groups matches under their chapter heading. */
internal fun bookmarkSections(
    ayahs: List<BookmarkedAyah>,
    query: String,
): List<BookmarkSection> {
    val needle = query.trim()
    val normalizedArabic = normalizeArabicForSearch(needle)
    val matches = if (needle.isEmpty()) {
        ayahs
    } else {
        ayahs.filter { bookmark ->
            EnglishTypography.fold(bookmark.surah.nameTransliteration).contains(needle, ignoreCase = true) ||
                bookmark.surah.nameTranslation.contains(needle, ignoreCase = true) ||
                bookmark.surah.nameArabic.contains(needle) ||
                bookmark.surah.id.toString() == needle ||
                EnglishTypography.fold(bookmark.translation).contains(needle, ignoreCase = true) ||
                (normalizedArabic.isNotEmpty() &&
                    normalizeArabicForSearch(bookmark.text).contains(normalizedArabic)) ||
                "${bookmark.surah.id}:${bookmark.ayahNumber}" == needle
        }
    }
    return matches
        .groupBy { it.surah }
        .map { (surah, verses) -> BookmarkSection(surah, verses) }
}

class BookmarksViewModel(
    private val repository: QuranRepository,
    private val bookmarks: BookmarkRepository,
    private val annotations: AnnotationRepository,
    private val settings: SettingsRepository,
    translations: Map<TranslationEdition, TranslationRepository>,
) : ViewModel() {

    private val query = MutableStateFlow("")

    /** The search pill's text; the field edits it and [query] mirrors it. */
    val queryField = TextFieldState()
    private val resolved = combine(
        bookmarks.bookmarks,
        settings.settings.map { it.reciterId }.distinctUntilChanged(),
        // The list stays composed beneath the other sheets, so it is told rather than reopened.
        translations.changes(settings.settings.map { it.translationEdition }),
    ) { saved, reciterId, _ -> saved to repository.bookmarkedAyahs(saved, repository.riwayaOf(reciterId)) }

    /** Kept separate so typing in search never recomposes the whole paper stack. */
    val bookmarkCount = bookmarks.bookmarks
        .map { it.size }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            bookmarks.bookmarks.value.size,
        )

    val uiState = combine(
        query,
        resolved,
        annotations.annotations,
        settings.settings,
    ) { search, (saved, ayahs), written, preferences ->
        BookmarksUiState(
            query = search,
            totalCount = saved.size,
            sections = bookmarkSections(ayahs, search),
            annotations = if (preferences.annotationsEnabled) {
                written.associate { "${it.surahId}:${it.ayah}" to it.text }
            } else {
                emptyMap()
            },
            annotationsEnabled = preferences.annotationsEnabled,
            loading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookmarksUiState(),
    )

    init {
        viewModelScope.launch {
            snapshotFlow { queryField.text.toString() }.collect { query.value = it }
        }
    }

    fun removeBookmark(surahId: Int, ayah: Int) {
        if (bookmarks.isBookmarked(surahId, ayah)) bookmarks.toggle(surahId, ayah)
    }

    fun writeAnnotation(surahId: Int, ayah: Int, text: String) {
        if (settings.settings.value.annotationsEnabled) annotations.write(surahId, ayah, text)
    }
}

package com.beautifulquran.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beautifulquran.data.QuranRepository
import com.beautifulquran.data.QfTextRepository
import com.beautifulquran.data.SettingsRepository
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.TafsirRepository
import com.beautifulquran.data.TranslationRepository
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.data.withReciter
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Surah
import com.beautifulquran.domain.withoutText
import com.beautifulquran.tarjilab.ReciterTarjiProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(
    repository: QuranRepository,
    val settings: SettingsRepository,
    private val tarjiProfiles: ReciterTarjiProfiles? = null,
    val tafsirs: Map<TafsirEdition, TafsirRepository> = emptyMap(),
    val translations: Map<TranslationEdition, TranslationRepository> = emptyMap(),
) : ViewModel() {

    private val _reciters = MutableStateFlow<List<Reciter>>(emptyList())
    val reciters: StateFlow<List<Reciter>> = _reciters
    private val _surahs = MutableStateFlow<List<Surah>>(emptyList())
    val surahs: StateFlow<List<Surah>> = _surahs

    init {
        viewModelScope.launch {
            _reciters.value = repository.reciters()
            _surahs.value = repository.surahs()
        }
    }

    fun selectReciter(reciter: Reciter) {
        settings.update { it.withReciter(reciter.id) }
        tarjiProfiles?.applyToEngine(reciter.id)
    }

    /** Asks for a work without choosing it; the app's own hook downloads what is asked for. */
    fun keepText(resourceId: Int, text: QfTextRepository) {
        settings.update { it.copy(keptTexts = it.keptTexts + resourceId) }
        // One withdrawn is still asked for in the settings, which do not change.
        text.refreshIfNeeded()
    }

    /** What has come of it stays, so asking again goes on from there. */
    fun stopText(resourceId: Int) = settings.update { it.withoutText(resourceId) }

    fun deleteText(resourceId: Int, text: QfTextRepository) {
        settings.update { it.withoutText(resourceId) }
        viewModelScope.launch(Dispatchers.IO) { text.clear() }
    }

    fun toggleFavorite(reciter: Reciter) {
        settings.update { current ->
            val favorites = current.favoriteReciterIds
            current.copy(
                favoriteReciterIds = if (reciter.id in favorites) {
                    favorites - reciter.id
                } else {
                    favorites + reciter.id
                },
            )
        }
    }
}

package com.beautifulquran

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.net.ConnectivityManager
import android.net.Network
import com.beautifulquran.assistant.AssistantAction
import com.beautifulquran.assistant.VoiceShortcuts
import com.beautifulquran.data.BookmarkRepository
import com.beautifulquran.data.AnnotationRepository
import com.beautifulquran.data.ChapterRendering
import com.beautifulquran.data.DictionaryDatabase
import com.beautifulquran.data.DictionaryRepository
import com.beautifulquran.data.EnglishBookCache
import com.beautifulquran.data.LexiconDatabase
import com.beautifulquran.data.LexiconRepository
import com.beautifulquran.data.QfContentCacheDatabase
import com.beautifulquran.data.QfContentSyncHttpApi
import com.beautifulquran.data.QfResource
import com.beautifulquran.data.QfTextRepository
import com.beautifulquran.data.ReadingEnglishCache
import com.beautifulquran.data.QuranDatabase
import com.beautifulquran.data.QuranRepository
import com.beautifulquran.data.RuntimeMushafCache
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.data.readCanonicalWords
import com.beautifulquran.data.SearchConceptRepository
import com.beautifulquran.data.SettingsRepository
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.TafsirRepository
import com.beautifulquran.data.TranslationRepository
import com.beautifulquran.data.resource
import com.beautifulquran.domain.source
import com.beautifulquran.domain.wantsText
import com.beautifulquran.ornamentslab.OrnamentSeedStore
import com.beautifulquran.playback.AudioOutputRoutes
import com.beautifulquran.playback.PlayerController
import com.beautifulquran.playback.RecitationCache
import com.beautifulquran.timingslab.TimingOverrides
import com.beautifulquran.tarjilab.ReciterTarjiProfiles
import com.beautifulquran.ui.reader.InkEngine
import com.beautifulquran.ui.reader.InkLabStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class QuranApp : Application() {

    /** One-shot OS actions that should also move an already-open reader. */
    val assistantActions = MutableSharedFlow<AssistantAction>(extraBufferCapacity = 1)

    lateinit var repository: QuranRepository
        private set
    /** Lane's Lexicon — opened lazily, on the first root the reader unfolds. */
    lateinit var lexicon: LexiconRepository
        private set
    /** English Wiktionary Arabic — lazy, keyed by the open word's QAC lemma. */
    lateinit var dictionary: DictionaryRepository
        private set
    lateinit var settings: SettingsRepository

    /** The English book's leaves, kept on disk so they are measured once. */
    lateinit var englishBookCache: EnglishBookCache
        private set
    lateinit var bookmarks: BookmarkRepository
        private set
    lateinit var annotations: AnnotationRepository
        private set
    lateinit var player: PlayerController
        private set
    /** Route-based output delay for the karaoke clock (BT A2DP / LE presets). */
    lateinit var outputRoutes: AudioOutputRoutes
        private set
    lateinit var timingOverrides: TimingOverrides
        private set
    lateinit var ornamentSeeds: OrnamentSeedStore
        private set
    /** Developer Ink Lab numbers — attached to [InkEngine] on start. */
    lateinit var inkLab: InkLabStore
        private set
    /** Per-reciter tarjīʿ detector knobs — applied after the Ink Lab snapshot. */
    lateinit var tarjiProfiles: ReciterTarjiProfiles
        private set
    /** Authenticated QF word/QCF fields live here, never in the bundled database. */
    var runtimeMushaf: RuntimeMushafCache? = null
        private set

    /** Each downloaded once chosen, after the words, and kept on the device. */
    lateinit var tafsirs: Map<TafsirEdition, TafsirRepository>
        private set
    lateinit var translations: Map<TranslationEdition, TranslationRepository>
        private set
    private val texts: List<QfTextRepository> get() = tafsirs.values + translations.values

    override fun onCreate() {
        super.onCreate()
        CrashTrace.install(this)
        DevProfiling.install(this)
        val overrides = TimingOverrides(this)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val database = QuranDatabase(this)
        val store = QfContentCacheDatabase(this)
        val contentApi = QfContentSyncHttpApi(BuildConfig.QF_CONTENT_BASE_URL, cacheDir)
        val readingEnglish = ReadingEnglishCache(File(noBackupFilesDir, "qf-readings"), appScope, contentApi::readingEnglish)
        runtimeMushaf = RuntimeMushafCache(
            contentApi,
            store,
            appScope,
            canonicalWords = { readCanonicalWords(database) },
            onRevoked = {
                readingEnglish.clear()
                texts.forEach { it.clear() }
            },
        )
        val ayahCounts = suspend { repository.surahs().map { it.ayahCount } }
        fun api(resource: QfResource) = QfContentSyncHttpApi(
            BuildConfig.QF_CONTENT_BASE_URL, cacheDir, resources = setOf(resource), supplementVerses = emptyList(),
        )
        // A network callback can come before the settings are read; their own hook follows.
        fun wanted(resourceId: Int) = { ::settings.isInitialized && settings.settings.value.wantsText(resourceId) }
        tafsirs = TafsirEdition.entries.associateWith { edition ->
            val file = if (edition == TafsirEdition.IBN_KATHIR) "qf-tafsir-cache.db"
                else "qf-tafsir-${edition.resource.id}-cache.db"
            TafsirRepository(
                edition, api(edition.resource), QfContentCacheDatabase(this, file), appScope, ayahCounts,
                wanted(edition.source.resourceId),
                readPage = { surahId, page -> contentApi.tafsirPage(edition, surahId, page) },
            )
        }
        translations = (TranslationEdition.entries - TranslationEdition.SAHEEH).associateWith { edition ->
            TranslationRepository(
                edition, api(edition.resource),
                QfContentCacheDatabase(this, "qf-translation-${edition.resource.id}-cache.db"), appScope, ayahCounts,
                wanted(edition.source.resourceId),
            )
        }
        repository = QuranRepository(
            database,
            overrides,
            SearchConceptRepository(this),
            runtimeMushaf,
            readingEnglish,
            rendering = { surahId ->
                val edition = settings.settings.value.translationEdition
                translations[edition]?.verses(surahId)?.takeIf { it.isNotEmpty() }?.let { ChapterRendering(edition, it) }
            },
        )
        appScope.launch {
            runtimeMushaf?.refreshIfNeeded()
            // Word times are bundled for every voice; earlier versions kept six of them here.
            SQLiteDatabase.deleteDatabase(File(noBackupFilesDir, "qf-timing-cache.db"))
        }
        if (runtimeMushaf != null) {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        appScope.launch {
                            runtimeMushaf?.refreshIfNeeded()
                            readingEnglish.retry()
                            runtimeMushaf?.awaitSettled()
                            texts.forEach { it.refreshIfNeeded() }
                        }
                    }
                },
            )
        }
        lexicon = LexiconRepository(LexiconDatabase(this))
        dictionary = DictionaryRepository(DictionaryDatabase(this))
        settings = DevProfiling.trace("settingsInit") { SettingsRepository(this) }
        appScope.launch {
            // The words hold the entrance on a new install, so they download first.
            runtimeMushaf?.awaitSettled()
            settings.settings.map { Triple(it.tafsirEnabled to it.tafsirEdition, it.translationEdition, it.keptTexts) }.distinctUntilChanged()
                .collect { texts.forEach { it.refreshIfNeeded() } }
        }
        englishBookCache = EnglishBookCache(this)
        bookmarks = DevProfiling.trace("bookmarksInit") { BookmarkRepository(this) }
        annotations = AnnotationRepository(this)
        player = PlayerController(this)
        outputRoutes = AudioOutputRoutes()
        timingOverrides = overrides
        ornamentSeeds = OrnamentSeedStore(this)
        inkLab = InkLabStore(this)
        tarjiProfiles = ReciterTarjiProfiles(this)
        // Restore last lab audition before any reader opens.
        InkEngine.attachLabStore(inkLab)
        // The Paper theme's shared word ink (docs/PAPER_INK.md).
        com.beautifulquran.ui.theme.paperink.PaperInk.install(this)
        // Its counterpart on the glow themes (docs/LIGHT_INK.md).
        com.beautifulquran.ui.theme.lightink.LightInk.install(this)
        tarjiProfiles.applyToEngine(settings.settings.value.reciterId)
        // Long-press app icon → Continue / Bookmarks (works without App Actions review).
        VoiceShortcuts.publishDynamic(this)
        RecitationCache.prepare(this)
    }
}

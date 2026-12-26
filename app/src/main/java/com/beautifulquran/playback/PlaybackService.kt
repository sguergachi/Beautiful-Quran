package com.beautifulquran.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.AudioTrack
import android.net.ConnectivityManager
import androidx.core.content.getSystemService
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.beautifulquran.MainActivity
import com.beautifulquran.DevProfiling
import com.beautifulquran.LogExport
import com.beautifulquran.QuranApp
import com.beautifulquran.data.VERSE_GAP_AUTO
import com.beautifulquran.domain.quranWordKey
import com.beautifulquran.assistant.AssistantAction
import com.beautifulquran.assistant.AssistantIntents
import com.beautifulquran.data.model.Surah
import com.beautifulquran.domain.BASMALAH_PLAYLIST_AYAH
import com.beautifulquran.domain.hizbOpeningStartMs
import com.beautifulquran.domain.silenceSkipAllowed
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaLibrarySession? = null
    private var prefetcher: AudioPrefetcher? = null
    private var seamProcessor: VerseSeamAudioProcessor? = null
    private var assistantAudioResume: AssistantAudioResume? = null
    private val hizbStarts = mutableMapOf<String, Long>()

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        RecitationCache.prepare(this)
        val upstream = VerseClipDataSource.Factory(
            DefaultHttpDataSource.Factory()
                .setUserAgent("BeautifulQuran/1.0")
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(15_000)
                .setAllowCrossProtocolRedirects(true),
            (application as QuranApp).repository.verseClips,
        )
        val playerDataSource = RecitationCache.playbackDataSourceFactory(this, upstream)

        val prefetcher = AudioPrefetcher(
            RecitationCache.listen(this),
            upstream,
            getSystemService()!!,
            RecitationCache.keep(this),
        )
        this.prefetcher = prefetcher

        // Playlist preload covers the next ayah's join latency (Media3 1.10).
        // Surah-wide warming on unmetered networks stays in AudioPrefetcher —
        // PreloadConfiguration only looks ahead one item.
        @Suppress("UnstableApiUsage")
        val player = ExoPlayer.Builder(this, tarjiRenderersFactory(this))
            .setMediaSourceFactory(
                HizbMediaSource.Factory(
                    DefaultMediaSourceFactory(playerDataSource),
                    openingMs = { hizbStarts[it.mediaId] ?: 0L },
                    enabled = { (application as QuranApp).player.skipSilenceGaps },
                ),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .experimentalSetDynamicSchedulingEnabled(true)
            .build()
            .also { exo ->
                exo.preloadConfiguration = ExoPlayer.PreloadConfiguration(
                    /* targetPreloadDurationUs = */ PLAYLIST_PRELOAD_US,
                )
            }

        player.addListener(PrefetchListener(player, prefetcher))
        val seamListener = SeamBridgeListener(player) { seamProcessor?.sampleExactSeams = it }
        player.addListener(seamListener)
        // Observe the actual service player only during an explicit log capture.
        // The reader's MediaController samples and these samples share nanoTime.
        serviceScope.launch {
            LogExport.state.map { it.recording }.distinctUntilChanged().collectLatest { recording ->
                if (!recording) return@collectLatest
                var lastRoute: Int? = null
                var routeType: Int? = null
                while (isActive) {
                    val route = (application as QuranApp).outputRoutes.deviceId.value
                    if (route != lastRoute) {
                        routeType = LogExport.routeType(this@PlaybackService, route)
                        lastRoute = route
                    }
                    val positionMs = player.currentPosition
                    val sampledAtNanos = System.nanoTime()
                    DevProfiling.recordEvent(
                        "service sampledAtNanos=$sampledAtNanos item=${player.currentMediaItem?.mediaId} positionMs=$positionMs " +
                            "playing=${player.isPlaying} state=${player.playbackState} speed=${player.playbackParameters.speed} " +
                            "routeId=$route routeType=$routeType",
                    )
                    delay(100L)
                }
            }
        }
        player.addListener(BasmalahSkipListener(player))
        player.addListener(
            RepeatedBasmalahListener(player) {
                (application as QuranApp).settings.settings.value.skipRepeatedBasmalah
            },
        )
        assistantAudioResume = AssistantAudioResume(
            player,
            getSystemService(AudioManager::class.java),
        )
        serviceScope.launch {
            refreshAudioOutputOnRouteChange(player, (application as QuranApp).outputRoutes.deviceId)
        }

        // Notification / lock-screen content tap opens the app. Without this,
        // Media3 still shows transport controls but the body tap is a no-op.
        val sessionActivity = PendingIntent.getActivity(
            this,
            /* requestCode = */ 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The pause between verses: the player stops at each verse's end and
        // the session's player starts it again after the silence, reporting
        // play throughout. See VerseGap.kt.
        val app = application as QuranApp
        // Read only for the automatic pause, and before it is switched on.
        var translationWords = emptyMap<Long, Int>()
        serviceScope.launch {
            app.settings.settings.map { it.verseGapSeconds }.distinctUntilChanged().collect { seconds ->
                if (seconds == VERSE_GAP_AUTO && translationWords.isEmpty()) {
                    translationWords = app.repository.translationWordCounts()
                }
                val pauses = seconds != 0
                player.pauseAtEndOfMediaItems = pauses
                // A repeat now turns back after the silence, not before it.
                app.player.pausesBetweenVerses = pauses
                seamListener.update()
            }
        }
        val sessionPlayer = VerseGapPlayer(
            exo = player,
            context = this,
            gapMs = { p ->
                val words = p.currentMediaItem?.mediaId?.let(PlayerController::parseMediaId)
                    ?.let { translationWords[quranWordKey(it.surahId, it.ayah, 1)] }
                verseGapMs(app.settings.settings.value.verseGapSeconds, words ?: 0)
            },
            gapFollows = { p ->
                verseGapFollows(
                    endedAyah = p.currentMediaItem?.mediaId?.let(PlayerController::parseMediaId)?.ayah,
                    hasNextItem = p.hasNextMediaItem(),
                    repeating = p.repeatMode != Player.REPEAT_MODE_OFF ||
                        app.player.state.value.repeatRange != null,
                    playsOnToNextChapter = app.settings.settings.value.autoplayNextChapter,
                    listening = app.player.skipSilenceGaps,
                )
            },
            wrapFrom = app.player::wrapRepeatAfterPause,
            onSilence = { app.player.verseSilence = it },
        )
        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, LibraryCallback())
            .setSessionActivity(sessionActivity)
            .build()
    }

    /**
     * The player's renderers, with [VoiceTapAudioProcessor] tapped into the
     * audio sink so [VoiceEnergy] sees the PCM the listener hears — no mic or
     * Visualizer permission needed. The sink wrapper publishes both source
     * PTS and actual presentation time, without guessing an output delay.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Suppress("DEPRECATION") // Media3's public factory is the hook that exposes the actual AudioTrack.
    private fun tarjiRenderersFactory(context: Context): DefaultRenderersFactory =
        object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                val tap = VoiceTapAudioProcessor()
                val clips = (application as QuranApp).repository.verseClips
                val seams = VerseSeamAudioProcessor(seekTrimFrames = { uri ->
                    com.beautifulquran.data.parseVerseClipUrl(uri)?.let(clips::lookup)?.let(::verseClipEncoderDelay) ?: 0
                }).also { seamProcessor = it }
                val routes = (application as QuranApp).outputRoutes
                val sink = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(seams, tap))
                    .setAudioTrackProvider(object : DefaultAudioSink.AudioTrackProvider {
                        override fun getAudioTrack(config: AudioSink.AudioTrackConfig, attributes: AudioAttributes,
                            audioSessionId: Int, context: Context?): AudioTrack =
                            DefaultAudioSink.AudioTrackProvider.DEFAULT
                                .getAudioTrack(config, attributes, audioSessionId, context).also(routes::attach)
                    })
                    .build()
                return tap.attach(sink)
            }
        }

    /**
     * Tells the seam processor whether the seam at the end of the verse now
     * playing continues the recording sample-exact ([sampleExactSeam]). The
     * processor reads it at that verse's end of stream, which comes after this
     * transition into it unless the verse is shorter than the sink's buffer.
     */
    private class SeamBridgeListener(
        private val player: ExoPlayer,
        private val setSampleExact: (Boolean) -> Unit,
    ) : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = update()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = update()

        override fun onRepeatModeChanged(repeatMode: Int) = update()

        fun update() {
            val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }
                ?.let { player.getMediaItemAt(it) }
            setSampleExact(
                sampleExactSeam(
                    current = player.currentMediaItem?.localConfiguration?.uri?.toString(),
                    next = next?.localConfiguration?.uri?.toString(),
                    repeatOne = player.repeatMode == Player.REPEAT_MODE_ONE,
                    pausesAtEnd = player.pauseAtEndOfMediaItems,
                ),
            )
        }
    }

    /**
     * Turns playback events into cache-warming hints. Reads the player (main
     * thread) to collect ayah URIs, then hands them to [AudioPrefetcher], which
     * does the I/O off-thread.
     */
    private class PrefetchListener(
        private val player: Player,
        private val prefetcher: AudioPrefetcher,
    ) : Player.Listener {

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // A new playlist (new surah/reciter) — warm the whole thing.
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            val uris = playlistUris()
            prefetcher.warmSurah(uris)
            prefetcher.readAhead(uris, player.currentMediaItemIndex)
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            prefetcher.readAhead(playlistUris(), player.currentMediaItemIndex)
        }

        private fun playlistUris(): List<String> {
            val timeline = player.currentTimeline
            val window = Timeline.Window()
            return (0 until timeline.windowCount).mapNotNull { i ->
                timeline.getWindow(i, window).mediaItem.localConfiguration?.uri?.toString()
            }
        }
    }

    /**
     * The basmalah lead-in streams Al-Fatihah 1:1 (`001001.mp3`), which is
     * inside the guaranteed ayah-per-file layout. If that item still fails,
     * skip into ayah 1 and keep reciting rather than killing chapter-start
     * playback. The item stays in the playlist (indices keep their lead-in
     * layout); errors on ayah items keep the player's normal error behavior.
     */
    private class BasmalahSkipListener(private val player: Player) : Player.Listener {

        override fun onPlayerError(error: PlaybackException) {
            val mediaId = player.currentMediaItem?.mediaId ?: return
            val ayah = PlayerController.parseMediaId(mediaId)?.ayah ?: return
            if (ayah != BASMALAH_PLAYLIST_AYAH || !player.hasNextMediaItem()) return
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }
    }

    /**
     * Repeating a whole chapter heard its basmalah once already: on reaching
     * the last ayah, drop the lead-in from the queue so the wrap goes straight
     * to ayah 1, gapless. The queue is rebuilt by the next [playSurah], so any
     * other chapter (or this one, replayed) opens with it again.
     */
    private class RepeatedBasmalahListener(
        private val player: Player,
        private val enabled: () -> Boolean,
    ) : Player.Listener {
        private var heardInSurah: Int? = null

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = settle()

        override fun onRepeatModeChanged(repeatMode: Int) = settle()

        private fun settle() {
            val now = player.currentMediaItem?.mediaId?.let(PlayerController::parseMediaId) ?: return
            if (now.ayah == BASMALAH_PLAYLIST_AYAH) heardInSurah = now.surahId
            val opening = player.mediaItemCount > 1 &&
                PlayerController.parseMediaId(player.getMediaItemAt(0).mediaId)?.ayah == BASMALAH_PLAYLIST_AYAH
            if (dropsRepeatedBasmalah(
                    enabled = enabled(),
                    hasLeadIn = opening,
                    heardInSurah = heardInSurah,
                    surahId = now.surahId,
                    repeatsWholeChapter = player.repeatMode == Player.REPEAT_MODE_ALL,
                    onLastItem = player.currentMediaItemIndex == player.mediaItemCount - 1,
                )
            ) player.removeMediaItem(0)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    /** Quran chapters exposed to Assistant, Android Auto, and other media browsers. */
    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            if (parentId != LIBRARY_ROOT) return@future LibraryResult.ofError(
                LibraryResult.RESULT_ERROR_BAD_VALUE,
                params,
            )
            LibraryResult.ofItemList(chapters().paged(page, pageSize).map(::chapterItem), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            val chapter = mediaId.chapterNumber()?.let { id -> chapters().firstOrNull { it.id == id } }
                ?: return@future LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            LibraryResult.ofItem(chapterItem(chapter), null)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = serviceScope.future {
            val count = searchChapters(query, chapters()).size
            session.notifySearchResultChanged(browser, query, count, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            val items = searchChapters(query, chapters()).paged(page, pageSize).map(::chapterItem)
            LibraryResult.ofItemList(items, params)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> {
            return serviceScope.future {
                if (mediaItems.all { it.localConfiguration?.uri != null }) {
                    prepareHizbOpenings(mediaItems)
                    mediaItems
                } else requestedQueue(mediaItems.firstOrNull()).items
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future {
            val queue = requestedQueue(null)
            MediaSession.MediaItemsWithStartPosition(queue.items, queue.startIndex, C.TIME_UNSET)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            return serviceScope.future {
                if (mediaItems.isNotEmpty() && mediaItems.all { it.localConfiguration?.uri != null }) {
                    prepareHizbOpenings(mediaItems)
                    MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
                } else {
                    val queue = requestedQueue(mediaItems.firstOrNull())
                    MediaSession.MediaItemsWithStartPosition(queue.items, queue.startIndex, C.TIME_UNSET)
                }
            }
        }
    }

    private suspend fun chapters(): List<Surah> = (application as QuranApp).repository.surahs()

    private suspend fun requestedQueue(item: MediaItem?): RecitationQueue {
        val app = application as QuranApp
        val (surah, ayah) = requestedVerse(item, chapters())
        val reciters = app.repository.reciters()
        val reciter = reciters.firstOrNull { it.id == app.settings.settings.value.reciterId }
            ?: reciters.first()
        app.settings.updateListeningPosition(surah.id, ayah)
        return recitationQueue(surah, reciter, ayah, startWithBasmalah = ayah == 1).also {
            prepareHizbOpenings(it.items)
        }
    }

    /** Resolve openings before preparing audio, including notification/assistant queues. */
    private suspend fun prepareHizbOpenings(items: List<MediaItem>) {
        val app = application as QuranApp
        val reciters = app.repository.reciters().associateBy { it.id }
        val chapters = items.mapNotNull { PlayerController.parseMediaId(it.mediaId) }
            .distinctBy { it.reciterId to it.surahId }
        for (chapter in chapters) {
            if (!silenceSkipAllowed(reciters[chapter.reciterId]?.style.orEmpty())) continue
            val timings = app.repository.defaultTimings(chapter.reciterId, chapter.surahId)
            for (ayah in app.repository.hizbAyahs(chapter.surahId)) {
                val id = PlayerController.mediaId(chapter.surahId, ayah, chapter.reciterId)
                val start = hizbOpeningStartMs(
                    true, timings[ayah].orEmpty(),
                    app.player.audibleSilence(chapter.reciterId, chapter.surahId, ayah),
                )
                if (start == null) hizbStarts.remove(id) else hizbStarts[id] = start
            }
        }
    }

    private fun requestedVerse(item: MediaItem?, surahs: List<Surah>): Pair<Surah, Int> {
        val app = application as QuranApp
        val settings = app.settings.settings.value
        val mediaParts = item?.mediaId?.removePrefix(CHAPTER_PREFIX)?.split(':').orEmpty()
        val mediaSurah = mediaParts.getOrNull(0)?.toIntOrNull()
        val mediaAyah = mediaParts.getOrNull(1)?.toIntOrNull()
        val query = item?.requestMetadata?.searchQuery
        val spoken = query?.let(AssistantIntents::parseSpokenCommand) as? AssistantAction.OpenVerse
        val requestedSurah = mediaSurah ?: spoken?.surahId
        val surah = surahs.firstOrNull { it.id == requestedSurah }
            ?: query?.let { findNamedChapter(it, surahs) }
            ?: surahs.firstOrNull { it.id == settings.lastSurah }
            ?: surahs.first()
        val ayah = mediaAyah ?: spoken?.ayah ?: if (requestedSurah != null) 1 else settings.lastAyah
        return surah to ayah.coerceIn(1, surah.ayahCount)
    }

    private fun searchChapters(query: String, surahs: List<Surah>): List<Surah> {
        val spoken = AssistantIntents.parseSpokenCommand(query) as? AssistantAction.OpenVerse
        spoken?.let { action -> return surahs.filter { it.id == action.surahId } }
        val key = query.catalogKey()
        return surahs.filter { surah ->
            surah.id.toString() == key || listOf(
                surah.nameTransliteration,
                surah.nameTranslation,
                surah.nameArabic,
            ).any { it.catalogKey().contains(key) }
        }
    }

    private fun findNamedChapter(query: String, surahs: List<Surah>): Surah? =
        searchChapters(query, surahs).singleOrNull()

    private fun rootItem(): MediaItem = MediaItem.Builder()
        .setMediaId(LIBRARY_ROOT)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Beautiful Quran")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS)
                .build(),
        )
        .build()

    private fun chapterItem(surah: Surah): MediaItem = MediaItem.Builder()
        .setMediaId("$CHAPTER_PREFIX${surah.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Chapter ${surah.id} • ${surah.nameTransliteration}")
                .setSubtitle(surah.nameTranslation)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                .build(),
        )
        .build()

    private fun String.chapterNumber(): Int? =
        takeIf { it.startsWith(CHAPTER_PREFIX) }?.removePrefix(CHAPTER_PREFIX)?.substringBefore(':')?.toIntOrNull()

    private fun String.catalogKey(): String = lowercase()
        .replace(Regex("(?:play|recite|listen to|chapter|surah|sura|beautiful quran)"), " ")
        .filter(Char::isLetterOrDigit)

    private fun <T> List<T>.paged(page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0) return emptyList()
        return drop(page * pageSize).take(pageSize)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Dismissing the app from Recents ("force close") must stop the
        // recitation rather than leave it playing in the background. Stop the
        // player and tear the service (and its media notification) down;
        // onDestroy releases the player.
        mediaSession?.player?.run {
            stop()
            clearMediaItems()
        }
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        (application as QuranApp).outputRoutes.detach()
        prefetcher?.release()
        prefetcher = null
        assistantAudioResume?.release()
        assistantAudioResume = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        private const val LIBRARY_ROOT = "quran"
        private const val CHAPTER_PREFIX = "chapter:"
        /** How much of the *next* playlist item ExoPlayer should buffer ahead
         * of the current ayah. Ayah MP3s are short; ~5 s covers a typical
         * join without racing the player's own buffer. */
        private const val PLAYLIST_PRELOAD_US = 5_000_000L
    }
}

/** Whether the basmalah lead-in leaves the queue now: the setting is on, this
 * chapter's basmalah has been heard, and a whole-chapter repeat is about to
 * wrap from the last ayah. */
internal fun dropsRepeatedBasmalah(
    enabled: Boolean,
    hasLeadIn: Boolean,
    heardInSurah: Int?,
    surahId: Int,
    repeatsWholeChapter: Boolean,
    onLastItem: Boolean,
): Boolean = enabled && hasLeadIn && heardInSurah == surahId && repeatsWholeChapter && onLastItem

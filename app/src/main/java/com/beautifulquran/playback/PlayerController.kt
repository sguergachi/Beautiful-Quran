package com.beautifulquran.playback

import com.beautifulquran.domain.BASMALAH_PLAYLIST_AYAH
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.beautifulquran.DevProfiling
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Surah
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.VerseJoins
import com.beautifulquran.domain.parseAudibleSilence
import com.beautifulquran.domain.silenceKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

/** Which ayah the player is on, parsed from the current MediaItem.
 * [ayah] is 0 while the chapter-opening basmalah lead-in is playing. */
data class NowPlaying(
    val surahId: Int,
    val ayah: Int,
    val reciterId: Int,
)

/** Cumulative Media3 position events, plus the playlist fill Media3 leaves
 * unreported ([filledEmptyPlaylist]). Every jump advances [clockId], while
 * only a new ink performance advances [inkId]. [reason] is the latest
 * discontinuity. [itemChanged] is true when that jump landed on a different
 * playlist item. [positionMs] is where that jump landed, on the file clock. */
data class PlaybackPositionEvents(
    val clockId: Long = 0L,
    val inkId: Long = 0L,
    val reason: Int = Player.DISCONTINUITY_REASON_INTERNAL,
    val itemChanged: Boolean = false,
    val positionMs: Long = 0L,
    /** The [inkId] that began by the voice playing on from one file into the next,
     * not by a seek: a verse he joins keeps its ink across that change. */
    val playedOnInkId: Long? = null,
) {
    val playedOn: Boolean get() = playedOnInkId == inkId
}

data class PlayerUiState(
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** Asked to play, whether or not sound has arrived. */
    val playRequested: Boolean = false,
    val nowPlaying: NowPlaying? = null,
    /** The chapter whose last ayah has just played out; null while anything is loaded to play. */
    val finishedSurahId: Int? = null,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** Ayah numbers (inclusive) playback is confined to, or null. */
    val repeatRange: IntRange? = null,
    val speed: Float = 1f,
    val error: String? = null,
    val positionEvents: PlaybackPositionEvents = PlaybackPositionEvents(),
    /** Requested place, independent of MediaController's duplicate seek callbacks. */
    val positionIntentId: Long = 0L,
) {
    /** Playing, but the sound is still on its way. */
    val awaitingSound: Boolean get() = isBuffering && playRequested

    /** What Play/Pause shows, and so what a tap on it does. */
    val offersPause: Boolean get() = isPlaying || awaitingSound
}

/** Only a deliberate seek, automatic repeat, or playlist replacement starts
 * a new ink performance. Source corrections never do. */
internal fun discontinuityRestartsInk(reason: Int): Boolean =
    reason == Player.DISCONTINUITY_REASON_SEEK ||
        reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ||
        reason == Player.DISCONTINUITY_REASON_REMOVE

internal fun PlaybackPositionEvents.afterDiscontinuity(
    reason: Int,
    itemChanged: Boolean = false,
    positionMs: Long = 0L,
): PlaybackPositionEvents = copy(
    clockId = clockId + 1L,
    inkId = inkId + if (discontinuityRestartsInk(reason)) 1L else 0L,
    reason = reason,
    itemChanged = itemChanged,
    positionMs = positionMs,
    playedOnInkId = if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && itemChanged) inkId + 1L else playedOnInkId,
)

/**
 * Media3 reports a playlist replacement (REMOVE) only when an old timeline
 * existed. Filling an empty one — the first load after launch, or a media
 * button resuming a cleared session — is a new performance too; without it a
 * word tap waiting for inkId + 1 waits out its confirmation timeout and then
 * snaps its word full.
 */
internal fun filledEmptyPlaylist(wasEmpty: Boolean, isEmpty: Boolean, reason: Int): Boolean =
    wasEmpty && !isEmpty && reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED

internal fun PlaybackPositionEvents.afterFirstPlaylist(positionMs: Long): PlaybackPositionEvents =
    afterDiscontinuity(Player.DISCONTINUITY_REASON_REMOVE, itemChanged = true, positionMs = positionMs)

/**
 * UI-process handle on the playback session. Wraps a [MediaController]
 * connected to [PlaybackService] and mirrors its state into [state].
 *
 * All controller mutations run through [PlayerCommandGate]: they are
 * serialised, and [stop] (plus a new [playSurah]) bumps an epoch so a
 * pending connect/play abandoned by a later intent never mutates the player.
 */
class PlayerController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val connectMutex = Mutex()
    private val commands = PlayerCommandGate()
    private var controller: MediaController? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    /**
     * Live voice analysis of the reciter (PCM tapped in the player's audio
     * sink). Read from the glint draw path during holds — no composition.
     */
    val voiceEnergy = VoiceEnergy().also { VoiceEnergy.active = it }

    /** Set synchronously (not in the launch bodies) so callers can sequence
     * playSurah + setRepeatRange without the coroutines racing the field. */
    private var repeatRange: IntRange? = null
    private var repeatEndPositionMs: Long? = null
    private var endedLoopHandledIndex: Int? = null
    private var repeatBoundaryJob: Job? = null
    private val repeatBackGrace = RepeatBackGrace()

    /**
     * When the loaded playlist opens with a basmalah lead-in item, ayah N sits
     * at index N (basmalah at 0). Otherwise ayah N sits at index N - 1.
     */
    private var basmalahLeadIn: Boolean = false
    /** Last timeline emptiness this controller reported; see [filledEmptyPlaylist]. */
    private var timelineEmpty = true

    val positionMs: Long
        get() {
            FollowedPosition.player.read()
            return controller?.currentPosition ?: 0L
        }

    /** The loaded chapter restart: its basmalah clip when present, otherwise ayah 1. */
    val chapterOpeningAyah: Int
        get() = if (basmalahLeadIn) BASMALAH_PLAYLIST_AYAH else 1

    /**
     * Listening skips silence the word timings already mark. The timings lab
     * turns this off so a scrub can sit inside a gap.
     */
    @Volatile
    var skipSilenceGaps: Boolean = true
        private set

    fun setSkipSilenceGaps(enabled: Boolean) {
        skipSilenceGaps = enabled
    }

    /** Set by the service: each verse file is followed by a silence, so a
     * repeat must play it out and turn back afterwards. */
    var pausesBetweenVerses = false

    /** Set by the service: the pause between verses now running, or last run out. */
    internal var verseSilence: VerseSilence? = null

    private val openingPositionMs: Long
        get() = if (skipSilenceGaps) C.TIME_UNSET else 0L

    /**
     * Each Murattal reciter's quiet in its ۞ verses (Hani's: every verse), read
     * ahead of time by the native silence engine (tools/build_silence.py): the
     * player fixes a verse's entry when the queue is built, and the English
     * reading holds Hani's quiet before the live detection lands.
     */
    private val silenceByReciter = HashMap<Int, Map<Int, List<AudibleSilence>>>()

    /**
     * Silence spans for one ayah file. Playlist ayah 0 is not a file; the
     * caller passes the clip that is actually playing (Al-Fatihah 1:1).
     */
    internal fun audibleSilence(reciterId: Int, surahId: Int, ayah: Int): List<AudibleSilence> {
        val table = synchronized(silenceByReciter) {
            silenceByReciter.getOrPut(reciterId) { loadAudibleSilence(reciterId) }
        }
        return table[silenceKey(surahId, ayah)].orEmpty()
    }

    private fun loadAudibleSilence(reciterId: Int): Map<Int, List<AudibleSilence>> =
        runCatching {
            context.assets.open("silence/$reciterId.txt").bufferedReader().use { it.readText() }
        }.map(::parseAudibleSilence).getOrDefault(emptyMap())

    /** Each reciter's verse ends that run into the next verse ([VerseJoins]). */
    private val joinsByReciter = HashMap<Int, Map<Int, VerseJoins.Join>>()

    /** How [reciterId] runs this verse into the next, or null where he stops. */
    internal fun verseJoin(reciterId: Int, surahId: Int, ayah: Int): VerseJoins.Join? {
        val table = synchronized(joinsByReciter) {
            joinsByReciter.getOrPut(reciterId) {
                runCatching {
                    context.assets.open("joins/$reciterId.txt").bufferedReader().use { it.readText() }
                }.map(VerseJoins::parse).getOrDefault(emptyMap())
            }
        }
        return table[silenceKey(surahId, ayah)]
    }

    /**
     * [NowPlaying] parsed straight from the controller's current media item.
     *
     * [state] is fed by listener callbacks, so for a beat after an item
     * transition it can disagree with [positionMs], which already reads the
     * new item. Reading this together with [positionMs] gives the highlight
     * poll a coherent (item, position) pair.
     */
    val liveNowPlaying: NowPlaying?
        get() = controller?.currentMediaItem?.mediaId?.let(::parseMediaId)

    /** One main-thread position read with matching item, transport, speed, and event revisions. */
    internal fun highlightSample(expected: NowPlaying): com.beautifulquran.domain.HighlightPlaybackSample? {
        val before = state.value
        val liveBefore = liveNowPlaying
        val position = positionMs
        val sampledAt = System.nanoTime()
        return coherentHighlightSample(expected, before, state.value, liveBefore, liveNowPlaying, position, sampledAt)
    }

    /** Duration of the ayah currently loaded, or 0 while it is still unknown
     * (buffering / not prepared). Media3 reports an unset duration as a large
     * sentinel, so anything non-positive is treated as "not yet known". */
    val durationMs: Long
        get() = controller?.duration?.takeIf { it > 0L } ?: 0L

    private suspend fun ensureController(): MediaController = connectMutex.withLock {
        controller?.let { return it }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val c = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    // Service went away (e.g. task removed while paused).
                    // Drop the stale handle so the next command reconnects.
                    this@PlayerController.controller = null
                    repeatBackGrace.clear()
                    basmalahLeadIn = false
                    voiceEnergy.release()
                    _state.value = PlayerUiState(
                        positionEvents = _state.value.positionEvents,
                        positionIntentId = _state.value.positionIntentId,
                    )
                }
            })
            .buildAsync()
            .await()
        timelineEmpty = c.currentTimeline.isEmpty
        c.addListener(listener)
        controller = c
        _state.value = _state.value.copy(isConnected = true)
        syncFromController(c)
        c
    }

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val wasEmpty = timelineEmpty
            timelineEmpty = timeline.isEmpty
            // Another controller replaced the queue: the loop it wrapped is gone.
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) repeatBackGrace.clear()
            if (!filledEmptyPlaylist(wasEmpty, timeline.isEmpty, reason)) return
            val positionMs = controller?.currentPosition ?: 0L
            _state.value = _state.value.copy(
                positionEvents = _state.value.positionEvents.afterFirstPlaylist(positionMs),
            )
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val itemChanged = oldPosition.mediaItemIndex != newPosition.mediaItemIndex
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                repeatBackGrace.clear()
                if (repeatRange == null &&
                    controller?.repeatMode in listOf(Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL) &&
                    newPosition.mediaItemIndex <= oldPosition.mediaItemIndex
                ) {
                    val last = oldPosition.mediaItem?.mediaId?.let(::parseMediaId)
                    val first = newPosition.mediaItem?.mediaId?.let(::parseMediaId)
                    if (last != null && first != null) {
                        repeatBackGrace.record(last.ayah, first.ayah, SystemClock.elapsedRealtime())
                    }
                }
            } else if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            ) {
                val ayah = newPosition.mediaItem?.mediaId?.let(::parseMediaId)?.ayah
                if (ayah == null) repeatBackGrace.clear()
                else repeatBackGrace.afterSeek(ayah, SystemClock.elapsedRealtime())
            } else {
                repeatBackGrace.clear()
            }
            _state.value = _state.value.copy(
                positionIntentId = _state.value.positionIntentId +
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) 1L else 0L,
                nowPlaying = newPosition.mediaItem?.mediaId?.let(::parseMediaId),
                positionEvents = _state.value.positionEvents.afterDiscontinuity(
                    reason = reason,
                    itemChanged = itemChanged,
                    positionMs = newPosition.positionMs,
                ),
            )
            DevProfiling.recordEvent(
                "controller-discontinuity reason=$reason old=${oldPosition.mediaItem?.mediaId}@${oldPosition.positionMs} " +
                    "new=${newPosition.mediaItem?.mediaId}@${newPosition.positionMs} " +
                    "revisions=${_state.value.positionEvents}",
            )
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState != Player.STATE_ENDED) {
                endedLoopHandledIndex = null
            }
            val loopRestarted = loopSingleAyahIfNeeded(player) || loopRangeIfNeeded(player)
            syncFromController(
                player,
                forcePlaying = loopRestarted,
                newErrorCode = if (events.contains(Player.EVENT_PLAYER_ERROR)) {
                    player.playerError?.errorCode
                } else null,
            )
            if (DevProfiling.captureStart.get() != null) DevProfiling.recordEvent(
                "controller-state item=${player.currentMediaItem?.mediaId} playing=${player.isPlaying} " +
                    "state=${player.playbackState} speed=${player.playbackParameters.speed} intent=${_state.value.positionIntentId}",
            )
            if (repeatRange != null && (player.isPlaying || loopRestarted)) {
                startRepeatBoundaryMonitor()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            DevProfiling.recordEvent("player-error code=${error.errorCodeName}")
            Log.w(TAG, "Playback error ${error.errorCodeName}", error)
        }
    }

    private fun syncFromController(
        player: Player,
        forcePlaying: Boolean = false,
        newErrorCode: Int? = null,
    ) {
        basmalahLeadIn = player.mediaItemCount > 0 &&
            parseMediaId(player.getMediaItemAt(0).mediaId)?.ayah == 0
        val ended = player.playbackState == Player.STATE_ENDED
        val playing = player.isPlaying || forcePlaying
        _state.value = _state.value.copy(
            isPlaying = playing,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            playRequested = player.playWhenReady,
            nowPlaying = if (ended && !forcePlaying) {
                null
            } else {
                player.currentMediaItem?.mediaId?.let(::parseMediaId)
            },
            finishedSurahId = if (ended && !forcePlaying) {
                player.currentMediaItem?.mediaId?.let(::parseMediaId)?.surahId
            } else {
                null
            },
            repeatMode = player.repeatMode,
            repeatRange = repeatRange,
            speed = player.playbackParameters.speed,
            // onEvents sees the error and transport intent from the same batch.
            error = playbackErrorNotice(
                previousMessage = _state.value.error,
                playWhenReady = player.playWhenReady && !ended && player.mediaItemCount > 0,
                isPlaying = playing,
                newErrorCode = newErrorCode,
            ),
        )
        voiceEnergy.playbackSpeed = player.playbackParameters.speed
        // The sink owns PCM lifecycle; its play/pause snapshots close the
        // light while queued history remains available for resume.
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    /**
     * Media3 normally handles REPEAT_MODE_ONE itself, but remote per-ayah
     * streams can still surface STATE_ENDED through the session. In that case,
     * restart the current item explicitly so the UI does not sit at the ayah's
     * final timestamp.
     */
    private fun loopSingleAyahIfNeeded(player: Player): Boolean {
        if (repeatRange != null) return false
        if (player.repeatMode != Player.REPEAT_MODE_ONE) return false
        if (player.playbackState != Player.STATE_ENDED) return false
        if (player.mediaItemCount == 0) return false

        val idx = player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1)
        if (endedLoopHandledIndex == idx) return false
        endedLoopHandledIndex = idx
        beginPositionIntent()
        recordRepeatWrap(player, idx, idx)
        player.seekTo(idx, openingPositionMs)
        player.play()
        return true
    }

    /**
     * Keeps playback inside [repeatRange]: when the player crosses past the
     * range's last ayah (auto-advance, "next", or reaching the end of the
     * playlist) it wraps back to the range's first ayah.
     */
    private fun loopRangeIfNeeded(player: Player): Boolean {
        val range = repeatRange ?: return false
        if (player.mediaItemCount == 0) return false
        val (firstIdx, lastIdx) = repeatIndices(player, range)
        val idx = player.currentMediaItemIndex
        val endedAtRangeEnd = player.playbackState == Player.STATE_ENDED && idx >= lastIdx
        if (idx > lastIdx || endedAtRangeEnd) {
            if (endedAtRangeEnd) {
                if (endedLoopHandledIndex == idx) return false
                endedLoopHandledIndex = idx
            }
            beginPositionIntent()
            recordRepeatWrap(player, lastIdx, firstIdx)
            player.seekTo(firstIdx, openingPositionMs)
            player.play()
            return true
        }
        return false
    }

    /** Repeats ayahs [startAyah]..[endAyah] (inclusive) of the loaded surah. */
    fun setRepeatRange(startAyah: Int, endAyah: Int, endPositionMs: Long? = null) {
        repeatBackGrace.clear()
        repeatRange = startAyah..endAyah
        repeatEndPositionMs = endPositionMs
        _state.value = _state.value.copy(repeatRange = repeatRange, repeatMode = Player.REPEAT_MODE_OFF)
        withController { c ->
            c.repeatMode = Player.REPEAT_MODE_OFF
            val idx = c.currentMediaItemIndex
            val firstIdx = playlistIndex(startAyah)
            val lastIdx = playlistIndex(endAyah)
            if (c.mediaItemCount > 0 && (idx < firstIdx || idx > lastIdx)) {
                beginPositionIntent()
                c.seekTo(firstIdx.coerceIn(0, c.mediaItemCount - 1), 0L)
            }
            if (c.isPlaying) startRepeatBoundaryMonitor()
        }
    }

    fun clearRepeatRange() = resetRepeatState()

    /** Clears the range, its custom end position, and the boundary monitor. */
    private fun resetRepeatState() {
        repeatBackGrace.clear()
        repeatRange = null
        repeatEndPositionMs = null
        repeatBoundaryJob?.cancel()
        repeatBoundaryJob = null
        _state.value = _state.value.copy(repeatRange = null)
    }

    /**
     * Loads the whole surah as a playlist and starts from [startAyah].
     *
     * When [includeBasmalahLeadIn] is true (the default) and the surah opens
     * with a basmalah preface, a dedicated everyayah basmalah clip is prepended.
     * Pass [startWithBasmalah] = true to begin on that clip (chapter opening);
     * word taps and mid-ayah seeks leave it false so ayah 1 starts at the
     * requested position without re-hearing the basmalah.
     */
    fun playSurah(
        surahId: Int,
        ayahCount: Int,
        startAyah: Int,
        reciter: Reciter,
        surahName: String,
        startPositionMs: Long = 0L,
        preserveRepeatRange: Boolean = true,
        includeBasmalahLeadIn: Boolean = true,
        startWithBasmalah: Boolean = false,
        autoplay: Boolean = true,
    ) {
        DevProfiling.recordEvent(
            "playlist-request surah=$surahId ayah=$startAyah reciter=${reciter.id} positionMs=$startPositionMs autoplay=$autoplay",
        )
        val boundedRange = repeatRange
            ?.takeIf { preserveRepeatRange }
            ?.let { range ->
                val first = range.first.coerceIn(1, ayahCount)
                val last = range.last.coerceIn(first, ayahCount)
                first..last
            }
        repeatRange = boundedRange
        if (boundedRange == null) repeatEndPositionMs = null
        _state.value = _state.value.copy(repeatRange = boundedRange, error = null)

        val queue = recitationQueue(
            surah = Surah(surahId, "", surahName, "", "", ayahCount),
            reciter = reciter,
            startAyah = boundedRange?.let { startAyah.coerceIn(it.first, it.last) } ?: startAyah,
            includeBasmalahLeadIn = includeBasmalahLeadIn,
            startWithBasmalah = startWithBasmalah,
        )
        basmalahLeadIn = queue.hasBasmalahLeadIn

        // Latest load wins: abandon any in-flight connect/play from an earlier
        // chapter so rapid navigation cannot start the superseded surah first.
        val epoch = commands.invalidate()
        withController(epoch, positionIntent = true) { c ->
            val startPos = if (queue.startIndex == 0 && queue.hasBasmalahLeadIn) 0L
            else startPositionMs.takeUnless { it == 0L } ?: openingPositionMs
            c.setMediaItems(queue.items, queue.startIndex, startPos)
            // A quiet load must not inherit play intent from the old queue.
            c.playWhenReady = autoplay
            c.prepare()
            if (boundedRange != null) startRepeatBoundaryMonitor()
        }
    }

    /**
     * Runs [block] on the main scope with a connected controller, serialised
     * with every other command. [epoch] is the gate snapshot at issue time —
     * if [PlayerCommandGate.invalidate] ran since then, the body is skipped.
     * [positionIntent] names the requested place before callbacks arrive.
     */
    private fun withController(
        epoch: Long = commands.epoch,
        positionIntent: Boolean = false,
        block: suspend (MediaController) -> Unit,
    ) {
        if (positionIntent) {
            repeatBackGrace.clear()
            beginPositionIntent()
        }
        scope.launch {
            commands.runIfCurrent(epoch) {
                val c = ensureController()
                // Re-check after connect: stop/playSurah may have invalidated
                // while we were awaiting the MediaController.
                if (!commands.isCurrent(epoch)) return@runIfCurrent
                if (positionIntent) repeatBackGrace.clear()
                block(c)
            }
        }
    }

    private fun beginPositionIntent() {
        _state.value = _state.value.copy(positionIntentId = _state.value.positionIntentId + 1L)
    }

    fun togglePlayPause() = withController { c ->
        // A stall mid-verse still shows Pause ([PlayerUiState.offersPause]), so it must pause.
        val awaitingSound = c.playbackState == Player.STATE_BUFFERING && c.playWhenReady
        if (c.isPlaying || awaitingSound) c.pause() else c.play()
    }

    /** Clear play intent even while buffering, so one-shot clips cannot resume later. */
    fun pause() = withController { it.pause() }

    /** Resume the loaded queue without changing its current position. */
    fun resume() = withController { it.play() }

    /**
     * Seeks to [ayah] at [positionMs] within it (when the ayah is in the
     * loaded playlist) and optionally starts playback. The four public
     * variants below are the combinations the UI actually uses.
     */
    private fun seekTo(
        ayah: Int,
        positionMs: Long,
        play: Boolean,
        playIfOutOfRange: Boolean = play,
    ) = withController(positionIntent = true) { c ->
        val index = playlistIndex(ayah)
        val inRange = index in 0 until c.mediaItemCount
        if (inRange) {
            c.seekTo(index, positionMs)
        }
        if ((inRange && play) || (!inRange && playIfOutOfRange)) c.play()
    }

    fun seekToAyah(ayah: Int) = seekTo(ayah, openingPositionMs, play = false)

    /** Restart the chapter-opening basmalah clip (no-op when the playlist has none). */
    fun seekToBasmalah() = withController(positionIntent = true) { c ->
        if (!basmalahLeadIn || c.mediaItemCount == 0) return@withController
        c.seekTo(0, 0L)
    }

    /** Seek to [ayah] in the already-loaded playlist and play — also resumes
     * when the index is out of range (e.g. a stale jump request). When seeking
     * to ayah 1 of a basmalah-preface surah, restarts from the basmalah clip. */
    fun playLoadedFromAyah(ayah: Int) = withController(positionIntent = true) { c ->
        val startAtBasmalah = basmalahLeadIn && ayah == 1
        val index = if (startAtBasmalah) 0 else playlistIndex(ayah)
        if (index in 0 until c.mediaItemCount) c.seekTo(index, openingPositionMs)
        c.play()
    }

    fun seekToWord(ayah: Int, positionMs: Long) = seekTo(ayah, positionMs, play = false)

    fun seekToWordAndPlay(ayah: Int, positionMs: Long) = seekTo(ayah, positionMs, play = true, playIfOutOfRange = false)

    fun next() = withController(positionIntent = true) { it.seekToNextMediaItem() }

    fun previous() {
        val target = liveNowPlaying?.let { consumeRepeatBackAyah(it.ayah) }
        withController(positionIntent = true) { c ->
            if (target != null) c.seekTo(playlistIndex(target), openingPositionMs)
            else c.seekToPreviousMediaItem()
        }
    }

    /** Returns the loop end once, only just after playback actually wrapped. */
    fun consumeRepeatBackAyah(currentAyah: Int): Int? =
        repeatBackGrace.take(currentAyah, SystemClock.elapsedRealtime())

    fun setRepeatMode(mode: Int) = withController {
        repeatBackGrace.clear()
        it.repeatMode = mode
    }

    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    /** Player-local gain; unlike device media volume this can mute a dev-lab
     * capture without changing the listener's system setting. */
    fun setVolume(volume: Float) = withController { it.volume = volume.coerceIn(0f, 1f) }

    /**
     * Stops playback and clears the queue. Invalidates every in-flight command
     * first so a [playSurah] still awaiting [MediaController] connection cannot
     * start audio after this returns.
     */
    fun stop() {
        clearError()
        beginPositionIntent()
        resetRepeatState()
        basmalahLeadIn = false
        voiceEnergy.release()
        val epoch = commands.invalidate()
        scope.launch {
            commands.runIfCurrent(epoch) {
                // Do not connect solely to stop — only clear an existing session.
                controller?.let {
                    it.stop()
                    it.clearMediaItems()
                }
            }
        }
    }

    /** The item a repeat returns to after [endedIndex]'s pause, or null when
     * that item does not close the range. */
    internal fun wrapRepeatAfterPause(endedIndex: Int): Int? {
        val range = repeatRange ?: return null
        val c = controller ?: return null
        if (c.mediaItemCount == 0) return null
        val (firstIdx, lastIdx) = repeatIndices(c, range)
        if (endedIndex != lastIdx) return null
        beginPositionIntent()
        recordRepeatWrap(c, lastIdx, firstIdx)
        return firstIdx
    }

    private fun playlistIndex(ayah: Int): Int =
        if (basmalahLeadIn) ayah else ayah - 1

    /** The first and last playlist items of [range] in [player]'s queue, which
     * must not be empty. */
    private fun repeatIndices(player: Player, range: IntRange): Pair<Int, Int> =
        playlistIndex(range.first).coerceIn(0, player.mediaItemCount - 1) to
            playlistIndex(range.last).coerceAtMost(player.mediaItemCount - 1)

    private fun recordRepeatWrap(player: Player, lastIndex: Int, firstIndex: Int) {
        val last = parseMediaId(player.getMediaItemAt(lastIndex).mediaId) ?: return
        val first = parseMediaId(player.getMediaItemAt(firstIndex).mediaId) ?: return
        repeatBackGrace.record(last.ayah, first.ayah, SystemClock.elapsedRealtime(), ownSeek = true)
    }

    private fun startRepeatBoundaryMonitor() {
        if (repeatBoundaryJob?.isActive == true) return
        repeatBoundaryJob = scope.launch {
            while (true) {
                val c = controller ?: break
                val range = repeatRange ?: break
                if (c.mediaItemCount == 0) {
                    delay(REPEAT_BOUNDARY_POLL_MS)
                    continue
                }

                val (firstIdx, lastIdx) = repeatIndices(c, range)
                val idx = c.currentMediaItemIndex
                if (!c.isPlaying) {
                    delay(REPEAT_BOUNDARY_PAUSED_POLL_MS)
                    continue
                }

                if (idx > lastIdx) {
                    beginPositionIntent()
                    recordRepeatWrap(c, lastIdx, firstIdx)
                    c.seekTo(firstIdx, openingPositionMs)
                    c.play()
                    syncFromController(c, forcePlaying = true)
                    delay(REPEAT_SEEK_SETTLE_MS)
                    continue
                }

                // With a pause between verses the service turns back, after it.
                val turnsAfterSilence = repeatTurnsAfterSilence(pausesBetweenVerses, listening = skipSilenceGaps)
                if (idx == lastIdx && !turnsAfterSilence && positionMs >= repeatBoundary(c)) {
                    endedLoopHandledIndex = idx
                    beginPositionIntent()
                    recordRepeatWrap(c, lastIdx, firstIdx)
                    c.seekTo(firstIdx, openingPositionMs)
                    c.play()
                    syncFromController(c, forcePlaying = true)
                    delay(REPEAT_SEEK_SETTLE_MS)
                    continue
                }

                delay(REPEAT_BOUNDARY_POLL_MS)
            }
            repeatBoundaryJob = null
        }
    }

    private fun repeatBoundary(player: Player): Long {
        repeatEndPositionMs?.let { return it }
        val duration = player.duration.takeIf { it > 0L } ?: return Long.MAX_VALUE
        return (duration - REPEAT_DURATION_GUARD_MS).coerceAtLeast(0L)
    }

    companion object {
        private const val TAG = "PlayerController"
        private const val REPEAT_BOUNDARY_POLL_MS = 16L
        private const val REPEAT_BOUNDARY_PAUSED_POLL_MS = 250L
        private const val REPEAT_SEEK_SETTLE_MS = 120L
        private const val REPEAT_DURATION_GUARD_MS = 80L

        fun mediaId(surah: Int, ayah: Int, reciterId: Int) = "$surah:$ayah:$reciterId"

        fun parseMediaId(id: String): NowPlaying? {
            val parts = id.split(":")
            if (parts.size != 3) return null
            return NowPlaying(
                surahId = parts[0].toIntOrNull() ?: return null,
                ayah = parts[1].toIntOrNull() ?: return null,
                reciterId = parts[2].toIntOrNull() ?: return null,
            )
        }
    }
}

/**
 * Serialises player commands and lets a later [invalidate] abandon work that
 * was issued under an older epoch (play→stop during connect, rapid chapter
 * switches). Pure of Media3 so JVM tests can cover the contract without a
 * session service.
 */
internal class PlayerCommandGate {
    private val epochCounter = AtomicLong(0L)
    private val mutex = Mutex()

    /** Live epoch; safe to read from any thread. */
    val epoch: Long get() = epochCounter.get()

    /**
     * Bumps the epoch so every earlier snapshot becomes stale.
     * Atomic so concurrent UI + Assistant callers never share a generation.
     */
    fun invalidate(): Long = epochCounter.incrementAndGet()

    fun isCurrent(snapshot: Long): Boolean = snapshot == epochCounter.get()

    /**
     * Runs [block] only if [snapshot] is still the live epoch, holding the
     * mutex for the whole call so commands never interleave on the controller.
     * Returns whether the body ran.
     */
    suspend fun runIfCurrent(snapshot: Long, block: suspend () -> Unit): Boolean =
        mutex.withLock {
            if (snapshot != epochCounter.get()) return@withLock false
            block()
            true
        }
}

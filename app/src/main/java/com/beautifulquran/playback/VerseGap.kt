package com.beautifulquran.playback

import android.content.Context
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import com.beautifulquran.data.VERSE_GAP_AUTO
import com.beautifulquran.domain.BASMALAH_PLAYLIST_AYAH
import com.google.common.util.concurrent.ListenableFuture

/**
 * The pause between verses (Settings → Playback): a moment of silence after
 * each verse before the next begins.
 *
 * The player stops exactly at the end of each verse file
 * ([ExoPlayer.setPauseAtEndOfMediaItems]) and [VerseGapPlayer] starts it again
 * after the chosen silence. Nothing is spliced into the audio, so the files,
 * their clocks and the word timings stay exactly as they are.
 *
 * To everything that watches the session (the app's controller, the ink, the
 * notification and lock screen) the silence is still recitation: the player
 * reports itself playing throughout, the way a reciter's own pause is.
 */

/** Unhurried silent reading, about 200 words a minute. */
private const val AUTO_MS_PER_WORD = 300L
/** Even a two-word verse is given a breath. */
private const val AUTO_MIN_MS = 2_000L

/**
 * How long the silence lasts for [setting] (seconds, or [VERSE_GAP_AUTO]).
 * Auto has no ceiling: the longest verses take the longest to read, and a
 * skip or a tap goes on at once.
 */
internal fun verseGapMs(setting: Int, translationWords: Int): Long = when (setting) {
    VERSE_GAP_AUTO -> maxOf(AUTO_MIN_MS, translationWords * AUTO_MS_PER_WORD)
    else -> setting.coerceAtLeast(0) * 1_000L
}

/**
 * Whether a verse that has just ended is followed by the silence. Only a
 * chapter's verses take it: not the basmalah that opens a chapter, not the
 * labs (they listen with silence skipping off, on the file's own clock),
 * and not the very end of the queue unless the next chapter plays on.
 */
internal fun verseGapFollows(
    mediaId: String?,
    hasNextItem: Boolean,
    repeating: Boolean,
    playsOnToNextChapter: Boolean,
    listening: Boolean,
): Boolean {
    if (!listening) return false
    val ended = mediaId?.let(PlayerController::parseMediaId) ?: return false
    if (ended.ayah == BASMALAH_PLAYLIST_AYAH) return false
    return hasNextItem || repeating || playsOnToNextChapter
}

/** Whether a repeat turns back only once the silence is over. The labs take no
 * silence, whatever the setting: their loop turns at its own mark. */
internal fun repeatTurnsAfterSilence(pausesBetweenVerses: Boolean, listening: Boolean): Boolean =
    pausesBetweenVerses && listening

/** A player paused at an item's end by [ExoPlayer.setPauseAtEndOfMediaItems]
 * is in the verse gap, and reads as still playing. */
internal fun heldBetweenVerses(playWhenReady: Boolean, reason: Int): Boolean =
    !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM

/** The silence running after [mediaId], and when it is over ([SystemClock.elapsedRealtime]). */
internal data class VerseSilence(val mediaId: String, val endsAtMs: Long)

/**
 * The session's view of [exo] with the verse gap folded in. Every pause at a
 * verse's end is answered here: after [gapMs] when the gap applies, at once
 * when it does not. Anything else the listener does (pause, seek, a new
 * chapter, a phone call taking the audio) ends the gap first.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class VerseGapPlayer(
    private val exo: ExoPlayer,
    context: Context,
    private val gapMs: (Player) -> Long,
    private val gapFollows: (Player) -> Boolean,
    /** Where a repeat goes back to from the item that ended, or null to carry on. */
    private val wrapFrom: (endedIndex: Int) -> Int? = { null },
    /** The silence as it begins, or null once the listener has cut it short.
     * One that runs out is left standing: it names the verse it followed. */
    private val onSilence: (VerseSilence?) -> Unit = {},
) : ForwardingSimpleBasePlayer(exo) {

    private val handler = Handler(exo.applicationLooper)
    // The screen may be off: without a lock the CPU can sleep through the
    // silence, since the player lets its own go while paused.
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BeautifulQuran:verseGap")
        .apply { setReferenceCounted(false) }
    private val resume = Runnable { endGap(play = true) }
    /**
     * The item whose silence is not over, from its end until a play, a seek or
     * the silence running out. It outlives a pause there: [exo] then stands at
     * the verse's very end, where a play must still turn a repeat back, and
     * must not show the queue's last verse as ENDED, or the next chapter would
     * start at once and cut the silence short.
     */
    private var heldIndex: Int? = null
    /** How the play that the gap continues began, so holding it changes nothing. */
    private var playingReason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    /** Why [exo] last changed play intent; Player does not expose it. */
    private var exoReason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                exoReason = reason
                when {
                    heldBetweenVerses(playWhenReady, reason) -> beginGap()
                    // Played or paused by anyone else: the gap is over.
                    else -> {
                        if (playWhenReady) heldIndex = null else onSilence(null)
                        cancelTimer()
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE && inGap()) endGap(play = false)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // The verse itself again: the silence named it as just ended.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) onSilence(null)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                // The queue was emptied: there is no verse left to hold.
                if (timeline.isEmpty && (heldIndex != null || inGap())) abandonGap()
            }
        })
    }

    private fun inGap(): Boolean = heldBetweenVerses(exo.playWhenReady, exoReason)

    private fun beginGap() {
        val ms = if (gapFollows(exo)) gapMs(exo) else 0L
        Log.d(TAG, "gap ${ms}ms after ${exo.currentMediaItem?.mediaId}")
        if (ms <= 0L) {
            // Never left paused at an item's end: carry straight on, as if
            // the pause had not been asked for.
            handler.post(resume)
            return
        }
        heldIndex = exo.currentMediaItemIndex
        exo.currentMediaItem?.let { onSilence(VerseSilence(it.mediaId, SystemClock.elapsedRealtime() + ms)) }
        wakeLock.acquire(ms + WAKE_SLACK_MS)
        handler.removeCallbacks(resume)
        handler.postDelayed(resume, ms)
    }

    private fun cancelTimer() {
        handler.removeCallbacks(resume)
        if (wakeLock.isHeld) wakeLock.release()
    }

    /** Leaves the gap: on into the next verse, or (a pause, a stop) settled
     * as an ordinary pause so the session stops reporting play. */
    private fun endGap(play: Boolean) {
        cancelTimer()
        val ended = exo.currentMediaItemIndex
        val held = heldIndex == ended
        if (play) {
            heldIndex = null
            // Also from a pause in the silence, or the next verse is heard
            // before the repeat turns back.
            if (inGap() || held) wrapFrom(ended)?.let {
                onSilence(null)
                exo.seekToDefaultPosition(it)
            }
        }
        if (!inGap()) return
        if (play) exo.play() else exo.pause()
    }

    /** The queue or the place in it is the listener's now: no repeat wrap on the way. */
    private fun abandonGap() {
        cancelTimer()
        heldIndex = null
        onSilence(null)
        if (inGap()) exo.play()
    }

    override fun getState(): State {
        val exoState = super.getState()
        val exoPosition = exoState.contentPositionMsSupplier
        val state = exoState.buildUpon().setContentPositionMs { exoPosition.get() + staleMs() }.build()
        if (state.playWhenReady) playingReason = state.playWhenReadyChangeReason
        val inSilence = heldBetweenVerses(state.playWhenReady, state.playWhenReadyChangeReason)
        // An empty queue may only read as ended.
        val endHeld = heldIndex != null && state.playbackState == Player.STATE_ENDED && !state.timeline.isEmpty
        if (!inSilence && !endHeld) return state
        return state.buildUpon().apply {
            if (inSilence) setPlayWhenReady(true, playingReason)
            if (endHeld) setPlaybackState(Player.STATE_READY)
        }.build()
    }

    /** [FollowedPosition.staleMs], never past the verse's end. */
    private fun staleMs(): Long {
        if (!exo.isPlaying) return 0L
        val stale = FollowedPosition.player.staleMs(exo.playbackParameters.speed)
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: return stale
        return stale.coerceAtMost((duration - exo.currentPosition).coerceAtLeast(0L))
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        // Pause in the silence stays paused; play goes on at once.
        onSilence(null)
        endGap(play = playWhenReady)
        return super.handleSetPlayWhenReady(playWhenReady)
    }

    // A listener who moves while the silence holds is still listening: the
    // move plays on from where it lands.
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        abandonGap()
        return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        abandonGap()
        return super.handleSetMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun handleStop(): ListenableFuture<*> {
        heldIndex = null
        onSilence(null)
        endGap(play = false)
        return super.handleStop()
    }

    override fun handleRelease(): ListenableFuture<*> {
        cancelTimer()
        return super.handleRelease()
    }

    private companion object {
        const val TAG = "VerseGap"
        /** The lock outlives the silence by this much, then lets go by itself. */
        const val WAKE_SLACK_MS = 2_000L
    }
}

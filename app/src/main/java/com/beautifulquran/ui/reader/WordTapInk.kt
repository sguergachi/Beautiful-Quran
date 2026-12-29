package com.beautifulquran.ui.reader

import com.beautifulquran.domain.ActiveWord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A word-play intent, provisional until its own playback generation acknowledges it. */
internal data class WordTapInk(
    val seed: ActiveWord? = null,
    val pending: Boolean = seed != null,
    val positionIntentId: Long? = null,
    /** The furthest word this tap's own performance has been heard at, once acknowledged. */
    val latest: ActiveWord? = null,
) {
    /** Stale polls cannot release a tap; later words retain its prefix within this request. */
    fun onPoll(polled: ActiveWord?): WordTapInk {
        val target = seed ?: return this
        if (polled == null) return this
        val sameVerse = polled.ayah == target.ayah && polled.reciterId == target.reciterId
        if (pending) {
            return if (sameVerse && polled.playbackActivation >= target.playbackActivation &&
                (polled.wordPosition == target.wordPosition || landsFrom(target, polled))
            ) {
                copy(seed = target.copy(playbackActivation = polled.playbackActivation), pending = false, latest = polled)
            } else this
        }
        if (!sameVerse) return WordTapInk()
        if (polled.playbackActivation == target.playbackActivation) return copy(latest = polled)
        // MediaController can report both its immediate seek and the session's
        // acknowledgement. They share one requested place, but each advances
        // the media generation. Only the same landing may rebase this origin.
        return if (positionIntentId != null &&
            polled.playbackActivation > target.playbackActivation &&
            landsFrom(target, polled)
        ) copy(seed = target.copy(playbackActivation = polled.playbackActivation), latest = polled)
            else WordTapInk()
    }

    /** Pin only the tapped word's visual activation; the actual media generation stays authoritative. */
    fun resolve(polled: ActiveWord?): ActiveWord? {
        val current = onPoll(polled)
        val target = current.seed ?: return polled
        if (current.pending) return target
        // A temporarily missing timing anchor cannot erase the requested prefix
        // (f65deb8a4) — but it must not rewind either. Falling back to the seed
        // made the tapped word active again at a verse's end, so the words heard
        // after it faded a second before the prefix did. Keep the latest heard
        // word; once that was the verse's last, the verse is over and the tap
        // lets go like any verse, so the whole verse fades together.
        if (polled == null) {
            val heard = current.latest ?: return target
            if (heard.nextWordPosition == null && heard.wordPosition > target.wordPosition) return null
            return heard.copy(
                activation = if (heard.wordPosition == target.wordPosition) target.activation else heard.activation,
                tapStartPosition = target.wordPosition,
            )
        }
        return polled.copy(
            activation = if (polled.wordPosition == target.wordPosition) target.activation else polled.activation,
            tapStartPosition = target.wordPosition,
        )
    }
}

/**
 * Whether a seek to [target] can first be heard of as [polled]: that very
 * occurrence, or a word begun just after it. The ink runs ahead of the voice,
 * so a word shorter than the lead is over before any poll can name it; waiting
 * for its name held the ink on it until the confirmation timed out, and
 * skipped the words after it. A word further on is another place: the last
 * seek's late callback, still at the word before this tap.
 */
private fun landsFrom(target: ActiveWord, polled: ActiveWord): Boolean {
    val aheadMs = polled.startMs - target.startMs
    return if (polled.wordPosition == target.wordPosition) aheadMs == 0L else aheadMs in 1..TAP_LANDING_MS
}

/** Above every lead the ink clock adds up to (`readerHighlightCalibration`: 740 ms at most as shipped). */
private const val TAP_LANDING_MS = 1_000L

/**
 * Where playback enters for a word whose voice begins at [startMs].
 *
 * A seek does not sound at once. The MP3 decoder starts without the frames
 * before it: the first ~30 ms come out silent or ramping up (~60 ms at
 * 22 kHz), and the sample it starts on is up to another ~35 ms late. Entering
 * exactly at a word's start therefore cost it its first letter, and a short
 * joined word (Al-Dosari's 130 ms *mil-ladunka*, 19:5) half its sound.
 */
internal fun wordEntryMs(startMs: Long): Long = (startMs - WORD_ENTRY_LEAD_MS).coerceAtLeast(0L)

internal const val WORD_ENTRY_LEAD_MS = 80L

/**
 * Publishes a word tap synchronously, before its player command can enable page dimming.
 * Polls and taps share this publication so an asynchronous combine cannot expose a stale
 * word between the user's intent and the seek. Calls belong to the ViewModel's main thread.
 */
internal class WordInkPublication {
    private var tap = WordTapInk()
    private var polled: ActiveWord? = null
    private val shown = MutableStateFlow<ActiveWord?>(null)
    val activeWord: StateFlow<ActiveWord?> = shown.asStateFlow()

    fun seed(word: ActiveWord, positionIntentId: Long? = null) {
        tap = WordTapInk(word, positionIntentId = positionIntentId)
        shown.value = tap.resolve(polled)
    }

    fun onPoll(word: ActiveWord?) {
        polled = word
        tap = tap.onPoll(word)
        shown.value = tap.resolve(word)
    }

    /** A new command cancels the exception; repeated callbacks from its own seek do not. */
    fun onPositionIntent(id: Long) {
        val origin = tap.positionIntentId ?: return
        if (id <= origin) return
        tap = WordTapInk()
        shown.value = polled
    }

    fun clear() {
        tap = WordTapInk()
        polled = null
        shown.value = null
    }

    fun awaiting(word: ActiveWord): Boolean = tap.pending && tap.seed === word

    fun expire(word: ActiveWord) {
        if (!awaiting(word)) return
        tap = WordTapInk()
        shown.value = polled
    }
}

/** A deliberate word start keeps its continuous prefix while the stream waits. */
internal fun streamWaitActiveWord(word: ActiveWord?, streamWait: Boolean): ActiveWord? =
    word?.takeIf { !streamWait || it.tapStartPosition != null }

/** A download cannot spend the grace period reserved for confirming a word seek. */
internal class WordTapConfirmationTimeout(private val readyMs: Long) {
    private var readyAt: Long? = null

    fun expired(buffering: Boolean, nowMs: Long): Boolean {
        if (buffering) {
            readyAt = null
            return false
        }
        val start = readyAt ?: nowMs.also { readyAt = it }
        return nowMs - start >= readyMs
    }
}

/**
 * A word tap's own wait, from the tap until the sought word is heard.
 *
 * The stream-wait cover (the whole page under Upcoming paper while the
 * download spins) is for a wait the reader did not choose: play pressed on an
 * uncached item, or a stall mid-recitation. A tapped word is a place the
 * reader asked for, so while its own seek is still loading the page keeps the
 * ordinary recitation look — the tapped word lit, its prefix kept — rather
 * than going dark. The wait ends the first time playback carries the voice
 * after the seek has landed: [activation] reached, or a buffering spell seen
 * (a cold chapter start lands without a seek). Stalls after that are ordinary
 * stream waits again.
 */
internal class WordTapVoiceWait(private val activation: Long) {
    private var landed = false

    /** True once the tapped performance is audibly playing. */
    fun heard(inkId: Long, isPlaying: Boolean, isBuffering: Boolean): Boolean {
        if (inkId >= activation || isBuffering) landed = true
        return landed && isPlaying && !isBuffering
    }
}

/** Whether buffering puts the page under the stream-wait cover. */
internal fun streamWaitEngages(isBuffering: Boolean, wordTapAwaitingVoice: Boolean): Boolean =
    isBuffering && !wordTapAwaitingVoice

/**
 * How long the page stays under the stream-wait cover once the buffer carries
 * the voice again.
 *
 * The hold is for a starving stream, whose brief ready windows would strobe
 * the page between download bursts. It used to follow every buffering spell,
 * and every seek has one: Back, a replay and each lap of a repeated section
 * hid the ink for the voice's first 700 ms, so the opening word appeared late
 * and nearly full. Only a wait that comes straight after another is a stream
 * that keeps running dry; anything else wakes with the voice.
 */
internal class StreamWaitRelease {
    private var engagedAt: Long? = null
    private var lastStallEndedAt: Long? = null
    private var starving = false

    /** Buffering put the page under the cover. */
    fun engaged(nowMs: Long) {
        if (engagedAt != null) return
        engagedAt = nowMs
        starving = lastStallEndedAt?.let { nowMs - it < STARVING_WINDOW_MS } == true
    }

    /** A word tap took the cover off; its own download is no stall ([WordTapVoiceWait]). */
    fun dropped() {
        engagedAt = null
    }

    /** The buffer carries the voice again: the hold before the page wakes. */
    fun holdMs(nowMs: Long): Long {
        val from = engagedAt ?: return 0L
        engagedAt = null
        // A seek inside cached audio dips for a moment; that is no download.
        val stalled = nowMs - from >= SEEK_DIP_MS
        if (stalled) lastStallEndedAt = nowMs
        return if (stalled && starving) RELEASE_HOLD_MS else 0L
    }

    companion object {
        const val RELEASE_HOLD_MS = 700L
        /** A cached seek is ready again well inside this; a download is not. */
        const val SEEK_DIP_MS = 300L
        /** A stall this soon after the last one ended is the same stream running dry. */
        const val STARVING_WINDOW_MS = 10_000L
    }
}

package com.beautifulquran.playback

/**
 * Whether something is following the player's position closely right now.
 *
 * The player runs Media3's dynamic scheduling: once its audio buffer is full
 * it sleeps half a buffer at a time (about 250 ms on the emulator), and its
 * reported position only moves when it wakes. The session copies that stale
 * position to the reader every 3 s and after every seek, stamped as if it were
 * current, so the word ink ran a different, random amount late on each play.
 *
 * While a follower keeps reading ([read]), [VoiceTapAudioProcessor]'s sink
 * answers "unknown" for its buffer size, which is Media3's own cue to wake at
 * the ordinary 10 ms instead. With nobody reading (screen off, app away) the
 * long sleeps, and the battery they save, are untouched.
 *
 * [staleMs] covers what is left: a player thread held up for a moment, or a
 * page that has only just started following. [VerseGapPlayer] adds it, so what
 * the session copies is where the voice is, not where the player last looked.
 */
internal class FollowedPosition(private val nanoTime: () -> Long = System::nanoTime) {
    @Volatile private var lastReadNanos: Long? = null

    /** A follower read the position. Cheap: called on every poll. */
    fun read() {
        lastReadNanos = nanoTime()
    }

    /** True until [LINGER_NS] after the last [read]; read on the playback thread. */
    val followed: Boolean
        get() = lastReadNanos?.let { nanoTime() - it < LINGER_NS } == true

    private var lastPositionUs: Long? = null
    /** When the sink's position was last seen moving; null while it stands still. */
    @Volatile private var movedAtNanos: Long? = null

    /** The sink's position as the player reads it, on the playback thread. */
    fun sampled(positionUs: Long) {
        val last = lastPositionUs
        lastPositionUs = positionUs
        movedAtNanos = if (last != null && positionUs > last) nanoTime() else null
    }

    /** Paused or flushed: the voice is no longer moving on from the last sample. */
    fun stopped() {
        lastPositionUs = null
        movedAtNanos = null
    }

    /** Media ms the voice has run on since the player last looked. */
    fun staleMs(speed: Float): Long {
        val at = movedAtNanos ?: return 0L
        return ((nanoTime() - at).coerceIn(0L, MAX_STALE_NS) / 1_000_000.0 * speed).toLong()
    }

    companion object {
        /** Beyond the longest sleep the audio buffer allows, a silent sink is a stopped one. */
        private const val MAX_STALE_NS = 500_000_000L

        /** The slowest follower (a paused reader) polls every 250 ms. */
        const val LINGER_NS = 1_000_000_000L

        /** The one player's position; the app and its service share a process. */
        val player = FollowedPosition()
    }
}

package com.beautifulquran.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayPauseOfferTest {
    @Test
    fun aStallMidVerseStillOffersPause() {
        val stalled = PlayerUiState(isPlaying = false, isBuffering = true, playRequested = true)
        assertTrue(stalled.offersPause)
        assertTrue(stalled.awaitingSound)
    }

    @Test
    fun pausedWhileLoadingOffersPlayAndStopsTheRing() {
        val paused = PlayerUiState(isPlaying = false, isBuffering = true, playRequested = false)
        assertFalse(paused.offersPause)
        assertFalse(paused.awaitingSound)
    }

    @Test
    fun aFinishedQueueOffersPlayThoughPlayWasAskedFor() {
        assertFalse(PlayerUiState(playRequested = true).offersPause)
    }
}

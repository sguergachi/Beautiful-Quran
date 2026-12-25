package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackToPlayingTest {

    @Test
    fun turningAwayFromThePlayingChapterLeavesTheVoiceBehind() {
        assertTrue(BackToPlaying.leavesVoiceBehind(playingSurahId = 2, renderedSurahId = 2, playbackHandOff = false))
    }

    @Test
    fun turningWithNothingLoadedLeavesNothingBehind() {
        assertFalse(BackToPlaying.leavesVoiceBehind(playingSurahId = null, renderedSurahId = 2, playbackHandOff = false))
    }

    @Test
    fun turningFromAnotherChapterThanThePlayingOneLeavesNothingNew() {
        // Opened from Home while another chapter plays: Home's pill owns that way back.
        assertFalse(BackToPlaying.leavesVoiceBehind(playingSurahId = 5, renderedSurahId = 2, playbackHandOff = false))
    }

    @Test
    fun autoplaysHandOffCarriesTheVoiceAlong() {
        assertFalse(BackToPlaying.leavesVoiceBehind(playingSurahId = 2, renderedSurahId = 2, playbackHandOff = true))
    }

    @Test
    fun arrowReturnsToThePlayingChapter() {
        assertEquals(2, BackToPlaying.target(leftVoiceBehind = true, playingSurahId = 2, renderedSurahId = 1))
    }

    @Test
    fun arrowFollowsTheVoiceIntoItsNextChapter() {
        // Play on moved the voice from 2 to 3 while the page sat on 1.
        assertEquals(3, BackToPlaying.target(leftVoiceBehind = true, playingSurahId = 3, renderedSurahId = 1))
    }

    @Test
    fun arrowHidesBackOnThePlayingChapter() {
        assertNull(BackToPlaying.target(leftVoiceBehind = true, playingSurahId = 2, renderedSurahId = 2))
    }

    @Test
    fun arrowHidesOncePlaybackEnds() {
        assertNull(BackToPlaying.target(leftVoiceBehind = true, playingSurahId = null, renderedSurahId = 1))
    }

    @Test
    fun arrowNeverShowsWithoutATurnAwayFromTheVoice() {
        assertNull(BackToPlaying.target(leftVoiceBehind = false, playingSurahId = 2, renderedSurahId = 1))
    }
}

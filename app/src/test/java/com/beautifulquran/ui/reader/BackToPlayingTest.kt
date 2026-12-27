package com.beautifulquran.ui.reader

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackToPlayingTest {

    @Test
    fun anyOtherChapterOffersTheWayBack() {
        // A neighbour pulled into, or a chapter opened from Home: the same.
        assertEquals(2, BackToPlaying.target(playingSurahId = 2, renderedSurahId = 1))
        assertEquals(2, BackToPlaying.target(playingSurahId = 2, renderedSurahId = 67))
    }

    @Test
    fun thePillFollowsTheVoiceIntoItsNextChapter() {
        // Play on moved the voice from 2 to 3 while the page sat on 1.
        assertEquals(3, BackToPlaying.target(playingSurahId = 3, renderedSurahId = 1))
    }

    @Test
    fun thePlayingChapterHasNothingToGoBackTo() {
        assertNull(BackToPlaying.target(playingSurahId = 2, renderedSurahId = 2))
    }

    @Test
    fun nothingLoadedOffersNothing() {
        assertNull(BackToPlaying.target(playingSurahId = null, renderedSurahId = 3))
        // A chapter that played out with Play on off, or the book's last, is over.
        assertNull(BackToPlaying.voiceElsewhere(null, finishedSurahId = 2, playsOn = false, renderedSurahId = 67))
        assertNull(BackToPlaying.voiceElsewhere(null, finishedSurahId = 114, playsOn = true, renderedSurahId = 67))
    }

    @Test
    fun theBarHoldsThroughAutoplaysTurnOnAnotherChapter() {
        // Nothing is loaded between the last verse of 2 and the first of 3.
        assertEquals(2, BackToPlaying.voiceElsewhere(null, finishedSurahId = 2, playsOn = true, renderedSurahId = 67))
        assertEquals(3, BackToPlaying.voiceElsewhere(3, finishedSurahId = null, playsOn = true, renderedSurahId = 67))
        // The page the voice was on turns by its own transition, as before.
        assertNull(BackToPlaying.voiceElsewhere(null, finishedSurahId = 2, playsOn = true, renderedSurahId = 2))
    }

    @Test
    fun repeatStepsThroughItsModesForAVoiceElsewhere() {
        val off = Player.REPEAT_MODE_OFF
        assertEquals(Player.REPEAT_MODE_ONE, BackToPlaying.nextRepeatMode(off, ranged = false))
        assertEquals(Player.REPEAT_MODE_ALL, BackToPlaying.nextRepeatMode(Player.REPEAT_MODE_ONE, ranged = false))
        assertEquals(off, BackToPlaying.nextRepeatMode(Player.REPEAT_MODE_ALL, ranged = false))
        // A range set on the playing chapter ends, rather than turning into a verse.
        assertEquals(off, BackToPlaying.nextRepeatMode(off, ranged = true))
    }
}

package com.beautifulquran.ui.reader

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
        // Also autoplay's own turn: the finished chapter is no longer loaded.
        assertNull(BackToPlaying.target(playingSurahId = null, renderedSurahId = 3))
    }
}

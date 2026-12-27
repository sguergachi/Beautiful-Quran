package com.beautifulquran.playback

import androidx.media3.common.Player
import com.beautifulquran.data.VERSE_GAP_AUTO
import com.beautifulquran.data.wordCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerseGapTest {
    private fun follows(
        endedAyah: Int? = 5,
        hasNextItem: Boolean = true,
        repeating: Boolean = false,
        playsOn: Boolean = false,
        listening: Boolean = true,
    ) = verseGapFollows(endedAyah, hasNextItem, repeating, playsOn, listening)

    @Test
    fun aVerseWithAnotherAfterItTakesThePause() = assertTrue(follows())

    @Test
    fun theBasmalahLeadsStraightIntoTheFirstVerse() = assertFalse(follows(endedAyah = 0))

    @Test
    fun theChaptersLastVerseEndsAtOnceUnlessTheNextChapterPlaysOn() {
        assertFalse(follows(hasNextItem = false))
        assertTrue(follows(hasNextItem = false, playsOn = true))
    }

    @Test
    fun aRepeatedVersePausesBeforeEachRepeat() = assertTrue(follows(hasNextItem = false, repeating = true))

    @Test
    fun theLabsAndForeignItemsNeverPause() {
        assertFalse(follows(listening = false))
        assertFalse(follows(endedAyah = null))
    }

    @Test
    fun theLabsLoopAtTheirOwnMarkWhateverThePause() {
        assertTrue(repeatTurnsAfterSilence(pausesBetweenVerses = true, listening = true))
        assertFalse(repeatTurnsAfterSilence(pausesBetweenVerses = true, listening = false))
        assertFalse(repeatTurnsAfterSilence(pausesBetweenVerses = false, listening = true))
    }

    @Test
    fun aFixedPauseIsItsSecondsWhateverTheVerse() {
        assertEquals(0L, verseGapMs(0, translationWords = 40))
        assertEquals(3_000L, verseGapMs(3, translationWords = 40))
    }

    @Test
    fun theAutomaticPauseGrowsWithTheTranslation() {
        assertEquals(2_000L, verseGapMs(VERSE_GAP_AUTO, translationWords = 1))
        assertEquals(6_000L, verseGapMs(VERSE_GAP_AUTO, translationWords = 20))
        assertEquals(60_000L, verseGapMs(VERSE_GAP_AUTO, translationWords = 200))
        assertEquals(5, wordCount("Say, He is  God,\nOne"))
    }

    @Test
    fun onlyAPauseAtAnItemsEndIsTheGap() {
        assertTrue(heldBetweenVerses(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM))
        assertFalse(heldBetweenVerses(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST))
        assertFalse(heldBetweenVerses(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS))
        assertFalse(heldBetweenVerses(true, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM))
    }
}

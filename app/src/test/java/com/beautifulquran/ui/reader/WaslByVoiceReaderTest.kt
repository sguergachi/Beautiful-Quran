package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.AudibleSilence
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaslByVoiceReaderTest {
    // 2:2 … هُدٗى لِّلۡمُتَّقِينَ: tanwīn into lām, idghām when joined.
    private val verse = Ayah(2, 2, "", "", words = listOf(
        Word(1, "هُدٗى", "", ""),
        Word(2, "لِّلۡمُتَّقِينَ", "", ""),
    ))

    private fun pin(vararg pauses: AudibleSilence) {
        EnglishPauses.pinned.value = EnglishPauses.Pinned(4, 2, 2, 1L, pauses.toList(), locked = true)
    }

    @After
    fun reset() {
        EnglishPauses.pinned.value = null
        InkEngine.tuning = InkEngine.Tuning()
    }

    @Test
    fun `a join is drawn until a stop is heard`() {
        assertFalse(InkEngine.stoppedBefore(verse, "هُدٗى", 5_000, 4))
        pin(AudibleSilence(4_400, 5_050))
        assertTrue(InkEngine.stoppedBefore(verse, "هُدٗى", 5_000, 4))
        // Another reciter's or verse's pauses never decide this one.
        assertFalse(InkEngine.stoppedBefore(verse, "هُدٗى", 5_000, 1))
        assertFalse(InkEngine.stoppedBefore(verse.copy(number = 3), "هُدٗى", 5_000, 4))
    }

    @Test
    fun `turning it off follows the written text`() {
        pin(AudibleSilence(4_400, 5_050))
        InkEngine.tuning = InkEngine.tuning.copy(waslByVoice = false)
        assertFalse(InkEngine.stoppedBefore(verse, "هُدٗى", 5_000, 4))
        assertEquals("هُدٗى", InkEngine.heardPrev("هُدٗى", 5_000, listOf(AudibleSilence(4_400, 5_050))))
    }

    @Test
    fun `a stopped word loses its wasl entry hold`() {
        assertNull(InkEngine.heardPrev("هُدٗى", 5_000, listOf(AudibleSilence(4_400, 5_050))))
        assertEquals("هُدٗى", InkEngine.heardPrev("هُدٗى", 5_000, listOf(AudibleSilence(4_990, 5_180))))
    }

    @Test
    fun `a word started afresh paces without the wasl entry hold`() {
        val words = listOf(Word(1, "مَن", "", ""), Word(2, "يَقُولُ", "", ""))
        val word = ActiveWord(ayah = 8, wordPosition = 2, durationMs = 1200, spokenMs = 1200)
        val joined = activeWordPacing(words, word)
        val stopped = activeWordPacing(words, word, stoppedBefore = true)
        fun trace(curve: com.beautifulquran.domain.TajweedPacing.Curve?) =
            (0..10).map { curve?.atLetters(it / 10f) }
        assertEquals(trace(activeWordPacing(listOf(words[1]), word)), trace(stopped))
        assertTrue(trace(joined) != trace(stopped))
    }

    @Test
    fun `no short word leads in across a stop`() {
        val words = listOf(Word(1, "عَادٖ", "", ""), Word(2, "وَ", "", ""))
        val word = ActiveWord(ayah = 74, wordPosition = 1, durationMs = 900, spokenMs = 900,
            nextWordPosition = 2, nextDurationMs = 200)
        assertNull(outgoingShortWordLead(words, 0, word, sweepMs = 900, activePaced = false,
            connected = true, playbackSpeed = 1f, enabled = true))
    }
}

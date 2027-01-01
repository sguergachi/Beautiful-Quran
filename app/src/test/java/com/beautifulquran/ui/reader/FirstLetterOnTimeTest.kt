package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.ActiveWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** However long a word is, its first letter is inked as the reciter says it. */
class FirstLetterOnTimeTest {
    /** 19:5 as As-Sawaigh says it: the words up to the one reported late, عَاقِرٗا, and the one it hums into. */
    private val ayah = Ayah(
        surahId = 19, number = 5, text = "", translation = "",
        words = listOf("وَإِنِّي", "خِفۡتُ", "ٱلۡمَوَٰلِيَ", "مِن", "وَرَآءِي", "وَكَانَتِ", "ٱمۡرَأَتِي", "عَاقِرٗا", "فَهَبۡ")
            .mapIndexed { i, arabic -> Word(i + 1, arabic, "", "") },
    )
    private val aqiran = ActiveWord(ayah = 5, wordPosition = 8, startMs = 8_840, durationMs = 2_160, nextWordPosition = 9)

    /** Ms after the voice begins the word that its first letter is half inked. */
    private fun firstLetterMs(durationMs: Long, letters: Int, feather: Float, progress: (Float) -> Float): Float =
        (0..durationMs).first { ms ->
            progress(ms / durationMs.toFloat()) * (1f + feather) - 0.5f / letters >= 0.5f * feather
        }.toFloat() - InkEngine.highlightLeadMs

    @Test
    fun `the first letter of a word that hums into the next comes with the voice`() = withHighlightLead(240) {
        val plain = firstLetterMs(2_160, 5, InkEngine.tuning.washFeather) { InkEngine.sweepEasing.transform(it) }
        assertTrue("the plain sweep was late, $plain ms", plain > 800f)

        val next = nextJoined(ayah.words, 7, aqiran, stoppedAfter = false)
        assertEquals("فَهَبۡ", next)
        val curve = requireNotNull(activeWordPacing(ayah.words, aqiran, nextArabic = next,
            voice = com.beautifulquran.domain.TajweedPacing.Voice(voicedMs = 2_160f, beatMs = 200f)))
        val paced = firstLetterMs(2_160, 5, InkEngine.pacedFeather()) { curve.at(it) }
        assertTrue("the first letter comes with the voice, $paced ms", paced in -150f..200f)
    }

    @Test
    fun `nothing is hummed across a stop or into a repeat`() {
        assertNull(nextJoined(ayah.words, 7, aqiran, stoppedAfter = true))
        assertNull(nextJoined(ayah.words, 7, aqiran.copy(nextWordPosition = 6), stoppedAfter = false))
        assertNull(nextJoined(ayah.words, 8, aqiran.copy(wordPosition = 9, nextWordPosition = null), stoppedAfter = false))
        assertNull(activeWordPacing(ayah.words, aqiran))
    }

    @Test
    fun `a long plain word's ink is seen as its voice arrives, and ends where it did`() = withHighlightLead(240) {
        val unseen = InkEngine.unseenShare(paced = false)
        // Up to about 0.7 s the lead already covers the unseen toe: nothing changes.
        assertNull(InkEngine.washOpening(voicedMs = 650, start = 0f))
        for (ms in listOf(800L, 1_500L, 2_500L, 6_000L)) {
            val opening = requireNotNull(InkEngine.washOpening(ms, start = 0f))
            assertEquals("seen when the lead is spent", unseen, opening.at(240f / ms), 1e-3f)
            assertEquals(0f, opening.at(0f), 0f)
            assertEquals(1f, opening.at(1f), 1e-6f)
            var last = 0f
            for (i in 0..200) opening.at(i / 200f).let { assertTrue("monotone", it >= last); last = it }
        }
    }

    @Test
    fun `a word already led in spends only what is left of the toe`() = withHighlightLead(240) {
        val fresh = requireNotNull(InkEngine.washOpening(2_000, start = 0f))
        val led = requireNotNull(InkEngine.washOpening(2_000, start = 0.09f))
        assertTrue(led.at(0.12f) < fresh.at(0.12f))
        // A lead past the toe leaves nothing unseen.
        assertNull(InkEngine.washOpening(2_000, start = 0.3f))
        assertNull(InkEngine.washOpening(0, start = 0f))
    }

    @Test
    fun `with no lead the ink begins where it can be seen`() = withHighlightLead(0) {
        val opening = InkEngine.washOpening(1_000, start = 0f)
        assertNotNull(opening)
        assertEquals(InkEngine.unseenShare(paced = false), opening!!.at(0f), 1e-3f)
    }

    @Test
    fun `English text keeps an even pace, and so does a word with an opening of its own`() = withHighlightLead(240) {
        val window = com.beautifulquran.domain.HighlightWashWindow(19, 5, 1L, 8_840L, 2_160L, null)
        assertNotNull(firstLetterOpening(window, paced = false, prose = false, start = 0f))
        assertNull("no first letter to ink", firstLetterOpening(window, paced = false, prose = true, start = 0f))
        assertNull(firstLetterOpening(window, paced = true, prose = false, start = 0f))
        assertNull(firstLetterOpening(window.copy(holdUntilMs = 8_840L), paced = false, prose = false, start = 0f))
        assertNull(firstLetterOpening(null, paced = false, prose = false, start = 0f))
    }
}

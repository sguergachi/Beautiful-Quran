package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.AudibleSilence
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The English hears the same joins the Arabic draws: a word that hums into the next slows over the hum. */
class EnglishJoinTest {
    /** The end of 19:5 as As-Sawaigh says it. */
    private val words = listOf("وَكَانَتِ", "ٱمۡرَأَتِي", "عَاقِرٗا", "فَهَبۡ", "لِي")
        .mapIndexed { i, arabic -> Word(i + 1, arabic, "", "") }
    private val segments = listOf(
        Segment(1, 6_900, 7_700), Segment(2, 7_700, 8_840), Segment(3, 8_840, 11_000),
        Segment(4, 11_000, 11_600), Segment(5, 11_600, 12_200),
    )
    private val barren = segments[2]

    @After
    fun reset() { InkEngine.tuning = InkEngine.Tuning() }

    private fun tempo(
        segments: List<Segment> = this.segments,
        pauses: List<AudibleSilence> = emptyList(),
        words: List<Word> = this.words,
    ) = InkEngine.englishTempo(words, segments, pauses)(barren)

    @Test
    fun `the English keeps the beat through the letters and slows over the hum`() {
        val curve = requireNotNull(tempo())
        assertTrue("ahead of the steady clock while the letters are said, ${curve.at(0.5f)}", curve.at(0.5f) > 0.6f)
        // It slows, and never stands still: prose has no letter being held.
        val steps = (0..19).map { curve.at((it + 1) / 20f) - curve.at(it / 20f) }
        assertTrue("slower over the hum", steps.takeLast(6).average() < 0.7 * steps.take(8).average())
        assertTrue("never parked, $steps", steps.all { it > 0.3f / 20f })
        assertEquals(0f, curve.at(0f), 1e-4f)
        assertEquals(1f, curve.at(1f), 1e-4f)
    }

    @Test
    fun `nothing is joined across a heard stop or a jump back`() {
        assertNull(tempo(pauses = listOf(AudibleSilence(10_500, 11_050))))
        assertNull(tempo(segments = segments.take(3) + Segment(2, 11_000, 12_000)))
        assertNull(tempo(segments = segments.take(3)))
        // Into a letter the nūn is said plainly before, there is no hum.
        assertNull(tempo(words = words.toMutableList().also { it[3] = Word(4, "أَهَبۡ", "", "") }))
    }

    @Test
    fun `steady tempo turns it off, and the written join stands when the voice is not asked`() {
        InkEngine.tuning = InkEngine.Tuning().copy(englishTajweedTempo = 0f)
        assertNull(tempo())
        InkEngine.tuning = InkEngine.Tuning().copy(waslByVoice = false)
        assertNotNull(tempo(pauses = listOf(AudibleSilence(10_500, 11_050))))
    }
}

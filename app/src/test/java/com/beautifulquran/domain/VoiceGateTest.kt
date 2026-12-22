package com.beautifulquran.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Silence is not part of a word: the ink counts audible time only. */
class VoiceGateTest {
    private fun window(start: Long, duration: Long, vararg quiet: LongRange) =
        HighlightWashWindow(5, 2, 0, start, duration, 4, quiet.toList())

    @Test
    fun `without pauses the clock is the timed span`() {
        val w = window(0, 1000)
        assertEquals(0.4f, w.progressAt(400), 0f)
        assertEquals(1f, w.progressAt(1000), 0f)
    }

    @Test
    fun `ink stands still through a pause and finishes with the voice`() {
        // Voiced 0–400, a breath 400–800, voiced 800–1000.
        val w = window(0, 1000, 400L..800L)
        assertEquals(200f / 600f, w.progressAt(200), 1e-6f)
        assertEquals(400f / 600f, w.progressAt(400), 1e-6f)
        assertEquals(400f / 600f, w.progressAt(600), 1e-6f)
        assertEquals(400f / 600f, w.progressAt(800), 1e-6f)
        assertEquals(500f / 600f, w.progressAt(900), 1e-6f)
        assertEquals(1f, w.progressAt(1000), 0f)
    }

    @Test
    fun `a word whose voice stops before its timed end lands when the voice stops`() {
        val w = window(0, 1000, 700L..1000L)
        assertEquals(1f, w.progressAt(700), 1e-6f)
        assertEquals(1f, w.progressAt(950), 0f)
    }

    /**
     * Minshawi 5:2: إِنَّ (word 49) is timed from 74.36 s, but ٱللَّهَۖ's echo
     * decays until ~74.45 s and the reciter breathes until 75.48 s. The word
     * starts when its sound does, not on the echo.
     */
    @Test
    fun `the previous word's echo at the boundary is not this word's voice`() {
        val w = window(74_360, 2_170, 74_450L..75_480L)
        assertEquals(0f, w.progressAt(74_440), 0f)
        assertEquals(0f, w.progressAt(75_480), 0f)
        assertEquals(0.5f, w.progressAt(76_005), 1e-3f)
        assertEquals(1f, w.progressAt(76_530), 0f)
    }

    @Test
    fun `a real opening before a pause still counts`() {
        val w = window(0, 1000, 300L..600L)
        assertEquals(300f / 700f, w.progressAt(300), 1e-6f)
    }

    @Test
    fun `pauses outside the word and overlapping its edges are clipped`() {
        val w = window(1000, 1000, 0L..500L, 1800L..2600L)
        assertEquals(0.5f, w.progressAt(1400), 1e-6f)
        assertEquals(1f, w.progressAt(1800), 1e-6f)
    }

    @Test
    fun `a detection that leaves the word nearly silent is not trusted`() {
        val w = window(0, 1000, 0L..950L)
        assertEquals(0.5f, w.progressAt(500), 0f)
    }

    @Test
    fun `a late pause list cannot replace a running word's window`() {
        val plain = window(0, 1000)
        val wash = HighlightWash.transition(HighlightWashState(), true, false, 0, plain)
        assertSame(wash, HighlightWash.transition(wash, true, false, 0, window(0, 1000, 400L..800L)))
    }

    private fun voiced(start: Long, duration: Long, voicedEnd: Long, vararg quiet: LongRange) =
        HighlightWashWindow(5, 2, 0, start, duration, 4, quiet.toList(), voicedEndMs = voicedEnd)

    @Test
    fun `a short word's own voice is not taken for the last word's echo`() {
        // Timed 0–500: voice 0–200, breath 200–500. The tempo floor stretches the
        // wash to 700 ms, past the timing into the next word's voice.
        val w = voiced(0, 700, 500, 200L..500L)
        // It inks while it is sounding, not after the next word has begun.
        assertEquals(0.5f, w.progressAt(200), 1e-6f)
        assertEquals(0.5f, w.progressAt(450), 1e-6f)
        assertEquals(1f, w.progressAt(700), 0f)
    }

    @Test
    fun `a paced word's timed gap is left to its letter curve`() {
        // Hold 1000 ms, spoken 600: the curve already rests through 600–1000,
        // so the gate must not take that gap out a second time.
        val w = voiced(0, 1000, 600, 600L..1000L)
        assertEquals(0.6f, w.progressAt(600), 1e-6f)
        assertEquals(0.8f, w.progressAt(800), 1e-6f)
    }

    @Test
    fun `the echo rule still holds when the word's voice follows`() {
        val w = voiced(0, 1000, 1000, 0L..0L, 150L..400L)
        assertEquals(0f, w.progressAt(400), 0f)
        assertEquals(0.5f, w.progressAt(700), 1e-6f)
    }
}

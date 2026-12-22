package com.beautifulquran.ui.reader

import androidx.compose.runtime.mutableStateOf
import com.beautifulquran.domain.HighlightWashWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gloss under a word fades on its own gentle clock across the word's
 * voiced time (a short-word lead included), never in less than
 * [InkEngine.Tuning.glossFadeMinMs]. Riding the Arabic's ease-in instead held
 * the English back and then surged it dark: Minshawi 5:11 ٱللَّهِ went 36% → 100%
 * ink in its last 0.75 s.
 */
class GlossTailTest {

    @Test
    fun `the word's own part of the fade takes at least the minimum`() {
        // Fares Abbad 4:140 ٱللَّهِ, 720 ms, nothing led it in: 1 s of gloss.
        assertEquals(1000, InkEngine.glossMinWordMs(720, 0f))
        assertEquals(1000, InkEngine.glossMinWordMs(2400, 0f))
    }

    @Test
    fun `the lead it borrowed counts toward the minimum`() {
        // Minshawi 5:11 ٱللَّهِ: 1160 ms of its own after a 332 ms lead (share 0.2225).
        assertEquals(668, InkEngine.glossMinWordMs(1160, 0.2225f))
        // 600 ms after a third-share lead (300 ms): 700 ms to go.
        assertEquals(700, InkEngine.glossMinWordMs(600, 1f / 3f))
    }

    @Test
    fun `no timing, or a zero length, gets no minimum`() {
        assertEquals(0, InkEngine.glossMinWordMs(null, 0f))
        assertEquals(0, InkEngine.glossMinWordMs(0, 0f))
    }

    @Test
    fun `the gloss fade starts gently and never surges`() {
        assertEquals(0f, InkEngine.glossFade(0f), 0f)
        assertEquals(1f, InkEngine.glossFade(1f), 0f)
        assertEquals(0.5f, InkEngine.glossFade(0.5f), 1e-6f)
        // Visibly under way by a third of the word, where the Arabic ease-in is still near 10%.
        assertTrue(InkEngine.glossFade(0.3f) > 0.2f)
        var peak = 0f
        for (i in 0 until 1000) {
            val u = i / 1000f
            peak = maxOf(peak, (InkEngine.glossFade(u + 0.001f) - InkEngine.glossFade(u)) / 0.001f)
        }
        assertTrue("peak slope $peak", peak <= 1.501f)
    }

    @Test
    fun `a led word's gloss carries on from the lead without restarting`() {
        val share = 0.2225f
        val lead = WaslPrefix(mutableStateOf(1f), endProgress = 0.05f, feather = 1.8f,
            letterEndProgress = 0.05f, glossShare = share)
        // Where the lead leaves the gloss is where the word's own fade starts.
        assertEquals(InkEngine.glossFade(share + (1f - share) * 0f), lead.glossProgress(), 0f)
        val halfway = WaslPrefix(mutableStateOf(0.5f), 0.05f, 1.8f, 0.05f, glossShare = share)
        assertEquals(InkEngine.glossFade(share / 2f), halfway.glossProgress(), 1e-6f)
    }

    @Test
    fun `a wasl bloom's gloss still follows the bloom's edge`() {
        val wasl = WaslPrefix(mutableStateOf(0.5f), endProgress = 0.4f, feather = 1.8f)
        assertEquals(wasl.displayProgress(), wasl.glossProgress(), 0f)
    }

    private fun window(durationMs: Long, glossMinMs: Long, quiet: List<LongRange> = emptyList()) =
        HighlightWashWindow(5, 11, 1L, startMs = 0L, durationMs = durationMs, quiet = quiet, glossMinMs = glossMinMs)

    @Test
    fun `a short word's gloss settles on after its arabic`() {
        val w = window(720L, glossMinMs = 1000L)
        assertEquals(1f, w.progressAt(720L), 0f)
        assertEquals(0.72f, w.glossProgressAt(720L), 1e-6f)
        assertFalse(w.settledAt(720L))
        assertEquals(1f, w.glossProgressAt(1000L), 0f)
        assertTrue(w.settledAt(1000L))
    }

    @Test
    fun `a long word's gloss ends with its voice`() {
        val w = window(2000L, glossMinMs = 1000L)
        assertEquals(0.5f, w.glossProgressAt(1000L), 1e-6f)
        assertTrue(w.settledAt(2000L))
    }

    @Test
    fun `a pause holds the gloss and a breath after the word still lets it finish`() {
        // Voice 0..300 and 500..700, quiet 300..500 and from 700 to the 1000 ms end.
        val w = window(1000L, glossMinMs = 1000L, quiet = listOf(300L..500L, 700L..1000L))
        assertEquals(w.glossProgressAt(300L), w.glossProgressAt(450L), 0f)
        // Voice stopped at 700 after 500 ms audible: the Arabic is done, the gloss runs on in plain time.
        assertEquals(1f, w.progressAt(700L), 0f)
        assertEquals(0.5f, w.glossProgressAt(700L), 1e-6f)
        assertEquals(0.8f, w.glossProgressAt(1000L), 1e-6f)
        assertFalse(w.settledAt(1000L))
        assertEquals(1f, w.glossProgressAt(1200L), 0f)
        assertTrue(w.settledAt(1200L))
    }

    @Test
    fun `the gloss spends its fade in perceived ink`() {
        val rest = 0.2661f
        assertEquals(rest, glossFadeAlpha(0f, rest, 1f), 1e-6f)
        assertEquals(1f, glossFadeAlpha(1f, rest, 1f), 1e-6f)
        // Equal steps of progress are equal ratios of ink.
        val a = glossFadeAlpha(0.25f, rest, 1f) / glossFadeAlpha(0f, rest, 1f)
        val b = glossFadeAlpha(1f, rest, 1f) / glossFadeAlpha(0.75f, rest, 1f)
        assertEquals(a, b, 1e-5f)
        // Softer than a straight blend at the opening.
        assertTrue(glossFadeAlpha(0.2f, rest, 1f) < rest + (1f - rest) * 0.2f)
    }

    @Test
    fun `a higher ease-in power holds the opening back`() {
        val shipped = InkEngine.tuning
        try {
            InkEngine.tuning = shipped.copy(glossEaseIn = 2f)
            assertTrue(InkEngine.glossFade(0.3f) < 0.05f)
            assertEquals(1f, InkEngine.glossFade(1f), 0f)
        } finally {
            InkEngine.tuning = shipped
        }
    }

    @Test
    fun `after a wasl bloom the gloss carries on from the bloom's edge`() {
        val wasl = WaslPrefix(mutableStateOf(1f), endProgress = 0.3f, feather = 1.8f)
        val entry = wasl.glossEntry()
        assertEquals(0.3f, InkEngine.glossFade(entry), 1e-4f)
        // A lead's entry is its share.
        val lead = WaslPrefix(mutableStateOf(1f), 0.05f, 1.8f, 0.05f, glossShare = 0.22f)
        assertEquals(0.22f, lead.glossEntry(), 0f)
    }

    @Test
    fun `the inverse fade round-trips`() {
        for (v in listOf(0f, 0.05f, 0.3f, 0.5f, 0.9f, 1f)) {
            assertEquals(v, InkEngine.glossFade(InkEngine.glossFadeInverse(v)), 1e-4f)
        }
    }
}

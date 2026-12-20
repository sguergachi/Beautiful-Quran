package com.beautifulquran.ui.reader

import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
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
    fun `a short word's gloss keeps fading to the minimum length`() {
        // Fares Abbad 4:140 ٱللَّهِ, 720 ms, nothing led it in.
        assertEquals(280, InkEngine.glossTailMs(720, 0f))
        assertEquals(860, InkEngine.glossTailMs(140, 0f))
        assertEquals(0, InkEngine.glossTailMs(1000, 0f))
        assertEquals(0, InkEngine.glossTailMs(2400, 0f))
    }

    @Test
    fun `the lead it borrowed counts toward the fade`() {
        // Minshawi 5:11 ٱللَّهِ: 1160 ms of its own after a 332 ms lead (share 0.2225).
        assertEquals(0, InkEngine.glossTailMs(1160, 0.2225f))
        // 600 ms after a third-share lead is 900 ms of fade: 100 ms to go.
        assertEquals(100, InkEngine.glossTailMs(600, 1f / 3f))
    }

    @Test
    fun `no timing, or a zero length, gets no tail`() {
        assertEquals(0, InkEngine.glossTailMs(null, 0f))
        assertEquals(0, InkEngine.glossTailMs(0, 0f))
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

    @Test
    fun `the arabic wash still finishes at its original end`() {
        // 720 ms word, 100 ms tail: the stretched window is 820 ms.
        val windowMs = 820L
        assertEquals(1f, arabicWashProgress(720f / 820f, windowMs, 100L), 1e-6f)
        assertEquals(0.5f, arabicWashProgress(360f / 820f, windowMs, 100L), 1e-6f)
        // The gloss keeps going to the end of the stretched window.
        assertEquals(1f, arabicWashProgress(1f, windowMs, 100L), 0f)
    }

    @Test
    fun `no tail leaves the wash untouched`() {
        assertEquals(0.37f, arabicWashProgress(0.37f, 720L, 0L), 0f)
    }
}

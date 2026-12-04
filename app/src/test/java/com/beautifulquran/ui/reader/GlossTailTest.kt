package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

/** A short word's English keeps fading 100 ms after its Arabic wash ends. */
class GlossTailTest {

    @Test
    fun `the word Allah in 4-140 is the longest short word`() {
        assertEquals(100, InkEngine.glossTailMs(720L))
        assertEquals(100, InkEngine.glossTailMs(140L))
        assertEquals(0, InkEngine.glossTailMs(721L))
        assertEquals(0, InkEngine.glossTailMs(1020L))
    }

    @Test
    fun `no timing, or a zero length, gets no tail`() {
        assertEquals(0, InkEngine.glossTailMs(null))
        assertEquals(0, InkEngine.glossTailMs(0L))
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

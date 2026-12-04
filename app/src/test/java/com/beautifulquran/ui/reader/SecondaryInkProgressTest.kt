package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

/** The gloss under a word fades over the Arabic's whole fade, lead-in bloom included. */
class SecondaryInkProgressTest {

    @Test
    fun `gloss starts fading with the bloom, before the word's own wash`() {
        assertEquals(0.1f, secondaryInkProgress(sweepProgress = 0f, bloomProgress = 0.1f), 0f)
    }

    @Test
    fun `the wash continues from where the bloom reached without a jump`() {
        val reached = 0.27f
        assertEquals(reached, secondaryInkProgress(0f, reached), 0f)
        assertEquals(reached, secondaryInkProgress(reached, reached), 0f)
        assertEquals(0.6f, secondaryInkProgress(0.6f, reached), 0f)
    }

    @Test
    fun `no bloom leaves the wash alone and the result stays in range`() {
        assertEquals(0.4f, secondaryInkProgress(0.4f, 0f), 0f)
        assertEquals(1f, secondaryInkProgress(1.2f, 0.3f), 0f)
    }
}

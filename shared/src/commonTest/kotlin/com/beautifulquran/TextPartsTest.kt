package com.beautifulquran

import com.beautifulquran.domain.partsNearest
import com.beautifulquran.domain.textProgress
import kotlin.test.Test
import kotlin.test.assertEquals

class TextPartsTest {
    @Test
    fun startsWhereTheReaderIsAndGoesOutwardAheadFirst() {
        val firsts = listOf(1, 100, 200, 300, 400)
        assertEquals(listOf(2, 3, 1, 4, 0), partsNearest(firsts, 299))
        assertEquals(listOf(0, 1, 2, 3, 4), partsNearest(firsts, 1))
        assertEquals(listOf(4, 3, 2, 1, 0), partsNearest(firsts, 6_236))
        assertEquals(emptyList(), partsNearest(emptyList(), 5))
    }

    @Test
    fun saysHowFarADownloadHasCome() {
        assertEquals("Verse 92 is coming first", textProgress(0f, waiting = false, verse = 92))
        assertEquals("Verse 92 is coming first · 38%", textProgress(0.389f, waiting = false, verse = 92))
        assertEquals("38% downloaded", textProgress(0.389f, waiting = false, verse = null))
        assertEquals("Downloading", textProgress(0f, waiting = false, verse = null))
        assertEquals("Interrupted, trying again · 38%", textProgress(0.389f, waiting = true, verse = 92))
        assertEquals("99% downloaded", textProgress(0.999f, waiting = false, verse = null))
        assertEquals("Kept on this device", textProgress(1f, waiting = false, verse = null))
    }
}

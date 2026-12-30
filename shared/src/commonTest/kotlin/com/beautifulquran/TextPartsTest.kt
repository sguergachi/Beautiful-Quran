package com.beautifulquran

import com.beautifulquran.domain.partsNearest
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
}

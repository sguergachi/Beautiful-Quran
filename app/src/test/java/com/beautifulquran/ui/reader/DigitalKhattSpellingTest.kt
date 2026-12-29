package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class DigitalKhattSpellingTest {
    @Test
    fun `marks the fallback face lacks take its own code points`() {
        assertEquals("هُد\u08F0ى", digitalKhattSpelling("هُد\u0657ى"))
        assertEquals("عَظِيم\u08F1", digitalKhattSpelling("عَظِيم\u065E"))
        assertEquals("ظُلُمَٰت\u08F2", digitalKhattSpelling("ظُلُمَٰت\u0656"))
        assertEquals("مَجۡر\u065Cىٰهَا", digitalKhattSpelling("مَجۡر\u06EAىٰهَا"))
        assertEquals("يَسۡجُدُونَ۩", digitalKhattSpelling("يَسۡجُدُونَ\u06E4۩"))
    }

    @Test
    fun `every other word is untouched`() {
        assertEquals("ٱلرَّحۡمَٰنِ", digitalKhattSpelling("ٱلرَّحۡمَٰنِ"))
    }
}

package com.beautifulquran

import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.domain.TafsirStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TafsirStreamTest {
    /** Passages at these verses of a 45-verse chapter; the last runs to its end. */
    private val texts = setOf(1, 8, 9, 12, 38)
    private val stream = TafsirStream(TafsirEdition.IBN_KATHIR, surahId = 2, ayahCount = 45)

    private fun read(page: Int) = stream.add(
        page, ((page - 1) * 10 + 1..minOf(page * 10, 45)).map { it to if (it in texts) "<p>On $it</p>" else "" },
    )

    private fun spans() = stream.passages.values.map { it.fromAyah to it.toAyah }.sortedBy { it.first }

    @Test
    fun theVersesOwnPageIsFirstThenThoseBesideIt() {
        assertEquals(1, stream.next(3))
        read(1)
        assertEquals(2, stream.next(3))
        read(2)
        assertNull(stream.next(3))
        assertEquals(listOf(1 to 7, 8 to 8, 9 to 11), spans())
        assertEquals("On 9", stream.passages.getValue(11).blocks.single().text)
    }

    @Test
    fun aLongPassageIsReadToBothItsEnds() {
        val asked = generateSequence { stream.next(25)?.also(::read) }.toList()
        assertEquals(listOf(3, 2, 4), asked)
        assertEquals(listOf(12 to 37), spans())
    }

    @Test
    fun aPassageRunningToTheChaptersEndIsClosedThere() {
        generateSequence { stream.next(45)?.also(::read) }.toList()
        assertEquals(38 to 45, spans().last())
        assertNull(stream.next(45))
    }

    @Test
    fun movingOnReadsOnlyWhatIsNew() {
        generateSequence { stream.next(3)?.also(::read) }.toList()
        assertEquals(3, stream.next(14))
    }
}

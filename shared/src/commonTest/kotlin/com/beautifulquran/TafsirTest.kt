package com.beautifulquran

import com.beautifulquran.domain.TafsirBlock
import com.beautifulquran.domain.TafsirKind
import com.beautifulquran.domain.tafsirBlocks
import com.beautifulquran.domain.OpenTafsir
import com.beautifulquran.domain.tafsirBlocksShown
import com.beautifulquran.domain.tafsirToFold
import com.beautifulquran.domain.tafsirPassage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TafsirTest {
    private val html = "<h2>The Meaning of <strong>Iman</strong></h2><p>He said,&nbsp;&quot;Faith &amp; trust&quot;</p>" +
        "<div class=\"arabic uthmani\">وَالضُّحَى </div><p></p><p>(By the forenoon.)</p>"

    @Test
    fun htmlBecomesTheRunsItIsSetIn() {
        assertEquals(
            listOf(
                TafsirBlock(TafsirKind.HEADING, "The Meaning of Iman"),
                TafsirBlock(TafsirKind.PARAGRAPH, "He said, \"Faith & trust\""),
                TafsirBlock(TafsirKind.ARABIC, "وَالضُّحَى"),
                TafsirBlock(TafsirKind.PARAGRAPH, "(By the forenoon.)"),
            ),
            tafsirBlocks(html).toList(),
        )
    }

    @Test
    fun textOutsideAnyTagAndBareAnglesAreKept() {
        assertEquals(listOf(TafsirBlock(TafsirKind.PARAGRAPH, "3 < 4 and 5 > 4")), tafsirBlocks("3 < 4 and 5 &gt; 4").toList())
    }

    @Test
    fun excerptReadsAsProseWithoutTheArabic() {
        assertEquals("The Meaning of Iman. He said, \"Faith & trust\" (By the forenoon.)", tafsirPassage("2:3", 10, 10, 10, html)!!.excerpt)
    }

    @Test
    fun passageSpansItsVersesWhicheverOneItIsFiledUnder() {
        // 108:1-3 are verses 6205-6207 of the book.
        val first = tafsirPassage("108:1", 6205, 6205, 6207, html)!!
        val last = tafsirPassage("108:3", 6207, 6205, 6207, html)!!
        assertEquals(listOf(108, 1, 3), listOf(first.surahId, first.fromAyah, first.toAyah))
        assertEquals(first, last)
    }

    @Test
    fun rowWithoutTextIsNoPassage() {
        assertNull(tafsirPassage("108:2", 6206, 6206, 6206, ""))
        assertNull(tafsirPassage("108:2", 6206, 6206, 6206, "<p>&nbsp;</p>"))
    }

    @Test
    fun longPassageUnfoldsInStepsAndAlwaysMoves() {
        val blocks = List(10) { TafsirBlock(TafsirKind.PARAGRAPH, "a".repeat(2_000)) }
        val steps = generateSequence(1) { it + 1 }.map { tafsirBlocksShown(blocks, it) }.takeWhile { it < 10 }.toList()
        assertEquals(listOf(3, 5, 8), steps)
        assertEquals(1, tafsirBlocksShown(blocks.take(1), 1))
        assertEquals(1, tafsirBlocksShown(listOf(TafsirBlock(TafsirKind.PARAGRAPH, "a".repeat(20_000))), 1))
    }

    @Test
    fun floatingFoldClosesThePassageBeingRead() {
        fun fold(vararg open: OpenTafsir) = tafsirToFold(open.toList(), 0f, 1_000f)
        assertNull(fold())
        // Deep inside a long one, and at its start.
        assertEquals(3, fold(OpenTafsir(3, -9_000f, 9_000f)))
        assertEquals(3, fold(OpenTafsir(3, 600f, 9_000f)))
        // Only its last lines are leaving, or its first arriving.
        assertNull(fold(OpenTafsir(3, -9_000f, 100f)))
        assertNull(fold(OpenTafsir(3, 900f, 9_000f)))
        // A short one, whole on the page and then not.
        assertEquals(4, fold(OpenTafsir(4, 500f, 650f)))
        assertNull(fold(OpenTafsir(4, 950f, 1_100f)))
        // Two open: the one with more of the page.
        assertEquals(5, fold(OpenTafsir(4, -900f, 300f), OpenTafsir(5, 400f, 9_000f)))
        assertNull(fold(OpenTafsir(4, -500f, -10f)))
    }
}

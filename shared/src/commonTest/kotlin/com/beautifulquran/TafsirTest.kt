package com.beautifulquran

import com.beautifulquran.domain.TafsirBlock
import com.beautifulquran.domain.TafsirKind
import com.beautifulquran.domain.tafsirBlocks
import com.beautifulquran.domain.tafsirExplaining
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
    fun everyVerseOfAPassageFindsIt() {
        val three = tafsirPassage("108:1", 6205, 6205, 6207, html)!!
        val after = tafsirPassage("108:5", 6209, 6209, 6209, html)!!
        val chapter = listOf(three, after).associateBy { it.toAyah }
        assertEquals(listOf(three, three, three, null, after), (1..5).map { tafsirExplaining(chapter, it) })
    }
}

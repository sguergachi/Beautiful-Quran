package com.beautifulquran

import com.beautifulquran.data.TafsirEdition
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
        assertEquals("The Meaning of Iman. He said, \"Faith & trust\" (By the forenoon.)", tafsirPassage(TafsirEdition.IBN_KATHIR, "2:3", 10, 10, 10, html)!!.excerpt)
    }

    @Test
    fun passageSpansItsVersesWhicheverOneItIsFiledUnder() {
        // 108:1-3 are verses 6205-6207 of the book.
        val first = tafsirPassage(TafsirEdition.IBN_KATHIR, "108:1", 6205, 6205, 6207, html)!!
        val last = tafsirPassage(TafsirEdition.IBN_KATHIR, "108:3", 6207, 6205, 6207, html)!!
        assertEquals(listOf(108, 1, 3), listOf(first.surahId, first.fromAyah, first.toAyah))
        assertEquals(first, last)
    }

    @Test
    fun rowWithoutTextIsNoPassage() {
        assertNull(tafsirPassage(TafsirEdition.IBN_KATHIR, "108:2", 6206, 6206, 6206, ""))
        assertNull(tafsirPassage(TafsirEdition.IBN_KATHIR, "108:2", 6206, 6206, 6206, "<p>&nbsp;</p>"))
    }

    @Test
    fun everyVerseOfAPassageFindsIt() {
        val three = tafsirPassage(TafsirEdition.IBN_KATHIR, "108:1", 6205, 6205, 6207, html)!!
        val after = tafsirPassage(TafsirEdition.IBN_KATHIR, "108:5", 6209, 6209, 6209, html)!!
        val chapter = listOf(three, after).associateBy { it.toAyah }
        assertEquals(listOf(three, three, three, null, after), (1..5).map { tafsirExplaining(chapter, it) })
    }

    @Test
    fun aWorkWithoutHeadingTagsHasItsHeadingsFound() {
        val kinds = tafsirBlocks(
            "<p>Commentary</p><p>Sequence of Verses</p><p>So Allah said,</p><p>He knows best.</p>" +
                "<p>(and by those that blow)</p><p>The word kufuwan, as used in the original, means an example, " +
                "a similar thing, one equal in rank and position</p>",
        ).map { it.kind }.toList()
        assertEquals(listOf(TafsirKind.HEADING, TafsirKind.HEADING) + List(4) { TafsirKind.PARAGRAPH }, kinds)
        // Tagged, only the tags count.
        assertEquals(TafsirKind.PARAGRAPH, tafsirBlocks("<h2>Mercy</h2><p>He said</p>").last().kind)
        assertEquals("A river.", tafsirPassage(TafsirEdition.MUFTI_SHAFI, "1:1", 1, 1, 1, "<p>Commentary</p><p>A river.</p>")!!.excerpt)
    }

    @Test
    fun theTypesettersPrivateCodesAreRead() {
        assertEquals("water—dry ablution (tayammum)", tafsirBlocks("<p lang=\"en\">water\uE097dry ablution \uE028tayammum\uE029</p>").single().text)
    }
}

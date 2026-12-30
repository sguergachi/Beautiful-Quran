package com.beautifulquran.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TafsirsOfTest {
    private val main = TafsirEdition.IBN_KATHIR
    private val other = TafsirEdition.entries.first { it != main }
    private fun chapter(edition: TafsirEdition, surahId: Int) = ChapterTafsir(edition, surahId, downloaded = true)

    @Test
    fun `the last chapter's commentary never stands in for this one's`() {
        val stale = mapOf(main to chapter(main, 2), other to chapter(other, 2))
        val now = tafsirsOf(3, chapter(main, 3), stale)
        assertEquals(3, now[main]?.surahId)
        assertNull(now[other])
        assertEquals(emptyMap<TafsirEdition, ChapterTafsir>(), tafsirsOf(3, chapter(main, 2), stale))
    }

    @Test
    fun `every scholar on this chapter is there`() {
        val all = mapOf(main to chapter(main, 3), other to chapter(other, 3))
        assertEquals(all, tafsirsOf(3, chapter(main, 3), all))
    }
}

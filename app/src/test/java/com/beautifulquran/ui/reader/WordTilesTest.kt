package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WordTilesTest {
    private fun word(position: Int, arabic: String, gloss: String) =
        Word(position, arabic, translation = gloss, transliteration = "t$position")

    @Test
    fun `a word that covers two slots carries the English of both`() {
        // Ad-Duri 40:26, slots 12 to 15.
        val words = listOf(
            word(12, "دِينَكُمۡ", "your religion"), word(13, "وَأَن", "or"), word(14, "", "that"), word(15, "يُظۡهِرَ", "he may cause to appear"),
        )
        val tiles = wordTiles(words)
        assertEquals(listOf(0..0, 1..2, 3..3), tiles.map { it.slots })
        assertEquals("or that", tiles[1].word.translation)
        assertEquals("t13 t14", tiles[1].word.transliteration)
        assertEquals(13, tiles[1].word.position)
    }

    @Test
    fun `every other word is its own tile, and a gloss still loading stays blank`() {
        val words = listOf(word(1, "قُلۡ", "Say"), word(2, "هُوَ", ""))
        wordTiles(words).forEachIndexed { index, tile -> assertSame(words[index], tile.word) }
        assertEquals("", wordTiles(listOf(word(1, "وَأَن", ""), word(2, "", "")))[0].word.translation)
    }
}

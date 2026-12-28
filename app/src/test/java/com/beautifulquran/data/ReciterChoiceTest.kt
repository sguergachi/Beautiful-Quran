package com.beautifulquran.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ReciterChoiceTest {

    @Test
    fun `choosing a voice never changes the favourites`() {
        val before = Settings(reciterId = 1, favoriteReciterIds = setOf(1, 7))
        assertEquals(before.copy(reciterId = 6), before.withReciter(6))
        assertEquals(before.copy(reciterId = 7), before.withReciter(7))
    }
}

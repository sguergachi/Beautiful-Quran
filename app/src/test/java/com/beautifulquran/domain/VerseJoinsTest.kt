package com.beautifulquran.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerseJoinsTest {
    private fun runsOn(
        joined: Boolean = true,
        ayah: Int = 5,
        pauses: Boolean = false,
        repeatsVerse: Boolean = false,
        rangeLast: Int? = null,
    ) = VerseJoins.runsOn(joined, ayah, ayahCount = 98, pausesBetweenVerses = pauses, repeatsVerse = repeatsVerse, repeatRangeLast = rangeLast)

    @Test
    fun `a table is one verse per line`() {
        assertEquals(
            mapOf(silenceKey(19, 5) to VerseJoins.Join(17_110L..18_129L), silenceKey(51, 3) to VerseJoins.Join(null)),
            VerseJoins.parse("# As-Sawaigh. surah ayah\n19 5 17110 18129\n\n51 3\n51 x\n4 5 6\n4 5 x 6\n"),
        )
    }

    @Test
    fun `only a verse he joins runs on`() {
        assertTrue(runsOn())
        assertFalse(runsOn(joined = false))
    }

    @Test
    fun `nothing runs on that the next verse does not follow at once`() {
        assertFalse("the chapter's last verse", runsOn(ayah = 98))
        assertFalse("a pause between verses", runsOn(pauses = true))
        assertFalse("the verse on repeat", runsOn(repeatsVerse = true))
        assertFalse("a range that turns back here", runsOn(rangeLast = 5))
        assertTrue("a range that goes on", runsOn(rangeLast = 6))
    }
}

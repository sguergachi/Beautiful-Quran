package com.beautifulquran.timingslab

import com.beautifulquran.data.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimingOverridesTest {

    @Test
    fun `only legacy or unversioned rows need whole row clock migration`() {
        assertTrue(needsTimingClockMigration(null))
        assertTrue(needsTimingClockMigration(1))
        assertFalse(needsTimingClockMigration(2))
    }

    @Test
    fun `a correction of 2 72 saved on eleven words moves onto its ten`() {
        val key = OverrideKey(5, 2, 72)
        val saved = listOf(1, 2, 3, 4, 5, 3, 4, 5, 6, 7, 8, 9, 10, 11)
            .mapIndexed { i, position -> Segment(position, i * 10L, i * 10L + 10) }

        val moved = onOneWord272(key, saved)

        assertEquals(listOf(1, 2, 3, 4, 3, 4, 5, 6, 7, 8, 9, 10), moved.map { it.position })
        assertEquals(Segment(4, 30, 50), moved[3])
        assertEquals(Segment(10, 130, 140), moved.last())
        assertEquals(moved, onOneWord272(key, moved))
        assertEquals(saved, onOneWord272(key.copy(ayah = 73), saved))
    }
}

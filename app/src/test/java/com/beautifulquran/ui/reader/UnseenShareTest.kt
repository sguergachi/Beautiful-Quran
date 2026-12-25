package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnseenShareTest {
    @Test
    fun `the unseen start of a wash is a third of its time but little of its ink`() {
        val share = InkEngine.unseenShare(paced = false)
        assertEquals(0.35f, share, 0.03f)
        assertTrue(InkEngine.sweepEasing.transform(share) < 0.16f)
        // A paced wash is not eased: only its ink counts.
        assertTrue(InkEngine.unseenShare(paced = true) < 0.16f)
    }
}

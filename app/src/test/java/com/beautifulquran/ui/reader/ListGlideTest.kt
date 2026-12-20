package com.beautifulquran.ui.reader

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListGlideTest {

    private class Item(
        override val index: Int,
        override val offset: Int,
        override val size: Int,
    ) : LazyListItemInfo {
        override val key: Any = index
    }

    private class Info(
        override val visibleItemsInfo: List<LazyListItemInfo>,
        override val mainAxisItemSpacing: Int = 0,
    ) : LazyListLayoutInfo {
        override val viewportStartOffset = 0
        override val viewportEndOffset = 1000
        override val totalItemsCount = 300
    }

    /** Items 40..42 on screen, item 40 scrolled 100 px under the top. */
    private val screen = Info(
        listOf(Item(40, -100, 400), Item(41, 300, 500), Item(42, 800, 300)),
    )

    @Test
    fun `distance is exact when the target is on screen`() {
        assertEquals(350f, ListGlide.remainingPx(screen, 40, 100, 41, 50), 0f)
        assertEquals(-100f, ListGlide.remainingPx(screen, 40, 100, 40, 0), 0f)
    }

    @Test
    fun `distance off screen is estimated from the visible mean height`() {
        // Mean 400 px; the top is 40 items up, minus the 100 px already in.
        assertEquals(-16_100f, ListGlide.remainingPx(screen, 40, 100, 0, 0), 0f)
        val spaced = Info(screen.visibleItemsInfo, mainAxisItemSpacing = 10)
        assertEquals(-16_500f, ListGlide.remainingPx(spaced, 40, 100, 0, 0), 0f)
    }

    @Test
    fun `step shares walk the remainder down the curve and finish it`() {
        assertEquals(0.5f, ListGlide.stepShare(0f, 0.5f), 1e-6f)
        // Half left, a quarter of the whole to go: half the remainder.
        assertEquals(0.5f, ListGlide.stepShare(0.5f, 0.75f), 1e-6f)
        assertEquals(1f, ListGlide.stepShare(0.9f, 1f), 0f)
        assertEquals(1f, ListGlide.stepShare(1f, 1f), 0f)
    }

    @Test
    fun `long trips glide eight screens and leap the rest`() {
        assertEquals(3_000f, ListGlide.tripPx(-3_000f, 1_000f), 0f)
        assertEquals(8_000f, ListGlide.tripPx(-160_000f, 1_000f), 0f)
    }

    @Test
    fun `the leap lands short of the target by what the curve has left`() {
        // Mean 400 px: 2 000 px left is five verses short, on the near side.
        assertEquals(5, ListGlide.leapLanding(screen, firstIndex = 40, index = 0, leftPx = 2_000f))
        assertEquals(195, ListGlide.leapLanding(screen, firstIndex = 40, index = 200, leftPx = 2_000f))
        // Already within that reach: no leap, which would go backwards.
        assertNull(ListGlide.leapLanding(screen, firstIndex = 40, index = 43, leftPx = 2_000f))
        assertNull(ListGlide.leapLanding(screen, firstIndex = 40, index = 38, leftPx = 2_000f))
    }

    @Test
    fun `longer trips take longer but never drag`() {
        val near = ListGlide.durationMs(0.5f)
        val far = ListGlide.durationMs(20f)
        assertTrue(near in 380..900)
        assertTrue(far > near)
        assertEquals(900, ListGlide.durationMs(10_000f))
        assertEquals(380, ListGlide.durationMs(0f))
    }
}

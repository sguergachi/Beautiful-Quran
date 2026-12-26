package com.beautifulquran.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.beautifulquran.data.Settings
import com.beautifulquran.data.togglePinned
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderHeaderPanelTest {
    private var ticks = 0
    private var closes = 0

    private fun pull(direction: Float) = ReciterPickerPull(
        maxPullPx = 400f,
        closeAtPx = 72f,
        flingPx = 1000f,
        tick = { ticks++ },
        onClose = { closes++ },
        direction = direction,
    )

    private fun ReciterPickerPull.drag(y: Float) =
        onPostScroll(Offset.Zero, Offset(0f, y), NestedScrollSource.UserInput)

    @Test
    fun aHeaderPanelIsPulledUpAndIgnoresAPullDown() {
        val pull = pull(direction = -1f)
        assertEquals(Offset.Zero, pull.drag(100f))
        assertEquals(0f, pull.offset, 0f)
        assertEquals(Offset(0f, -100f), pull.drag(-100f))
        assertTrue(pull.offset > 0f)
    }

    @Test
    fun aBarPanelIsPulledDownAndIgnoresAPullUp() {
        val pull = pull(direction = 1f)
        assertEquals(Offset.Zero, pull.drag(-100f))
        assertEquals(Offset(0f, 100f), pull.drag(100f))
        assertTrue(pull.offset > 0f)
    }

    @Test
    fun pushingAHeaderPanelBackDownTakesOnlyWhatItNeeds() {
        val pull = pull(direction = -1f)
        pull.drag(-100f)
        val pulled = pull.offset
        val taken = pull.onPreScroll(Offset(0f, 500f), NestedScrollSource.UserInput)
        assertEquals(pulled, taken.y, 0.001f)
        assertEquals(0f, pull.offset, 0f)
    }

    @Test
    fun anUpwardPullTicksOnceAtTheLineAndClosesOnRelease() = runBlocking {
        val pull = pull(direction = -1f)
        repeat(4) { pull.drag(-80f) }
        assertEquals(1, ticks)
        pull.onPreFling(Velocity.Zero)
        assertEquals(1, closes)
    }

    @Test
    fun anUpwardFlickClosesAShortPull() = runBlocking {
        val pull = pull(direction = -1f)
        pull.drag(-20f)
        pull.onPreFling(Velocity(0f, -1500f))
        assertEquals(1, closes)
    }

    @Test
    fun morePutsItsPageAwayAndOpensAtItsListAgain() {
        val state = ReaderHeaderState()
        state.toggle()
        state.enter(HeaderPanel.CUSTOMIZE)
        state.toggle()
        assertFalse(state.isOpen)
        // Kept while the paper slides away.
        assertEquals(HeaderPanel.CUSTOMIZE, state.page)
        state.toggle()
        assertTrue(state.isOpen)
        assertEquals(HeaderPanel.MORE, state.page)
    }

    @Test
    fun aPageInsideMoreStepsBackToItsListBeforeThePanelCloses() {
        val state = ReaderHeaderState()
        state.toggle()
        state.enter(HeaderPanel.PLAYBACK)
        state.back()
        assertTrue(state.isOpen)
        assertEquals(HeaderPanel.MORE, state.page)
        state.back()
        assertFalse(state.isOpen)
    }

    @Test
    fun aLayoutChangeWaitsForThePanelToBeHomeAndRunsOnce() {
        val state = ReaderHeaderState()
        var changes = 0
        state.toggle()
        state.closeThen { changes++ }
        assertFalse(state.isOpen)
        assertEquals(0, changes)
        state.onFolded()
        state.onFolded()
        assertEquals(1, changes)
        // Raised again before it was home: the choice is not lost.
        state.toggle()
        state.closeThen { changes++ }
        state.toggle()
        assertEquals(2, changes)
        assertTrue(state.isOpen)
    }

    @Test
    fun aFlickHandsItsSpeedToTheFoldAndAPushBackHandsNone() = runBlocking {
        val speeds = mutableListOf<Float>()
        fun pull() = ReciterPickerPull(400f, 72f, 1000f, {}, { speeds += it }, direction = -1f)
        pull().apply { drag(-20f); onPreFling(Velocity(0f, -1500f)) }
        pull().apply { repeat(4) { drag(-80f) }; onPreFling(Velocity(0f, 5f)) }
        assertEquals(listOf(1500f, 0f), speeds)
    }

    @Test
    fun aPageInsideMoreMayOpenPastHalf() {
        assertEquals(1300, headerPanelHeightPx(windowPx = 2000, barPx = 300, minPx = 240, share = PANEL_TALL))
    }

    @Test
    fun moreIsAsTallAsItsListAndGrowsForItsPages() {
        val room = 330.dp..600.dp
        assertTrue(panelRoom(HeaderPanel.MORE, room).start < 200.dp)
        assertEquals(330.dp, panelRoom(HeaderPanel.MORE, room).endInclusive)
        assertEquals(330.dp, panelRoom(HeaderPanel.PLAYBACK, room).start)
        assertEquals(600.dp, panelRoom(HeaderPanel.PLAYBACK, room).endInclusive)
        // Customize stops at half, so the page can be seen changing.
        assertEquals(330.dp, panelRoom(HeaderPanel.CUSTOMIZE, room).start)
        assertEquals(330.dp, panelRoom(HeaderPanel.CUSTOMIZE, room).endInclusive)
        // A short split-screen window: still ranges that can be measured.
        HeaderPanel.entries.forEach { assertFalse(panelRoom(it, 40.dp..90.dp).isEmpty()) }
    }

    @Test
    fun outsideIsBelowALoweredPanelAndAboveARaisedOne() {
        val state = ReaderHeaderState().apply {
            topInWindow = 100f
            bottomInWindow = 400f
        }
        assertFalse(state.isOutside(500f, PaperPanelFrom.HEADER))
        state.toggle()
        assertTrue(state.isOutside(500f, PaperPanelFrom.HEADER))
        assertFalse(state.isOutside(50f, PaperPanelFrom.HEADER))
        assertTrue(state.isOutside(50f, PaperPanelFrom.PLAYER_BAR))
        assertFalse(state.isOutside(500f, PaperPanelFrom.PLAYER_BAR))
    }

    @Test
    fun headerAndPanelTakeHalfTheWindowButNeverVanish() {
        assertEquals(1000, 300 + headerPanelHeightPx(windowPx = 2000, barPx = 300, minPx = 240))
        assertEquals(240, headerPanelHeightPx(windowPx = 700, barPx = 300, minPx = 240))
        // Never behind the bar at the window's foot, which is drawn over it.
        assertEquals(
            400,
            headerPanelHeightPx(windowPx = 1000, barPx = 300, minPx = 240, share = PANEL_TALL, footPx = 300),
        )
    }

    @Test
    fun pinningAddsAtTheFootAndPinningAgainRemoves() {
        val pinned = Settings(pinnedSurahIds = listOf(36)).togglePinned(2)
        assertEquals(listOf(36, 2), pinned.pinnedSurahIds)
        assertEquals(listOf(2), pinned.togglePinned(36).pinnedSurahIds)
    }
}

package com.beautifulquran.ui.reader

import androidx.compose.ui.unit.dp
import com.beautifulquran.data.model.Reciter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReciterQuickPicksTest {

    private fun reciter(id: Int) = Reciter(
        id = id,
        slug = "r$id",
        name = "Reciter $id",
        style = "Murattal",
        hasTimings = true,
    )

    private val catalog = (1..10).map(::reciter)

    @Test
    fun favouritesAreListedByNameWithMurattalFirst() {
        val voices = listOf(
            reciter(1).copy(name = "Mishary"),
            reciter(2).copy(name = "Husary", style = "Muallim"),
            reciter(3).copy(name = "Husary"),
            reciter(4).copy(name = "Abdurrahman"),
        )
        // The playing voice takes its place in the order too, starred or not.
        val picks = reciterQuickPicks(voices, favoriteIds = setOf(1, 2, 3), selectedId = 4)
        assertEquals(listOf(4, 3, 2, 1), picks.favorites.map { it.id })
    }

    @Test
    fun onlyFavouritesAreListedButTheWholeCatalogIsCounted() {
        val picks = reciterQuickPicks(catalog, favoriteIds = setOf(7, 2, 5), selectedId = 2)
        assertEquals(listOf(2, 5, 7), picks.favorites.map { it.id })
        assertEquals(2, picks.selectedId)
        assertEquals(10, picks.total)
    }

    @Test
    fun thePlayingVoiceIsOfferedEvenWhenNotAFavourite() {
        val picks = reciterQuickPicks(catalog, favoriteIds = setOf(3), selectedId = 9)
        assertEquals(listOf(3, 9), picks.favorites.map { it.id })
    }

    @Test
    fun aRowSaysItsStyleOnlyBesideTheSameNameAgain() {
        val mujawwad = reciter(11).copy(name = "Reciter 3", style = "Mujawwad")
        assertEquals(setOf(3, 11), reciterPickerNeedsStyle(listOf(reciter(1), reciter(3), mujawwad)))
        assertEquals(emptySet<Int>(), reciterPickerNeedsStyle(listOf(reciter(1), mujawwad)))
        // The link counts people, as the leaf it opens lists them.
        assertEquals(10, reciterQuickPicks(catalog + mujawwad, setOf(1), selectedId = 1).total)
    }

    @Test
    fun anEmptyFavouriteSetStillShowsTheCurrentVoice() {
        val picks = reciterQuickPicks(catalog, favoriteIds = emptySet(), selectedId = 4)
        assertEquals(listOf(4), picks.favorites.map { it.id })
    }

    @Test
    fun openBarReachesHalfTheScreenNotFullHeight() {
        // 800 dp tall: the bar's body is already 108 dp, so the picker gets the
        // rest of the lower half.
        assertEquals(400.dp - ChapterPlaybackBodyHeight, reciterPickerMaxHeight(800))
        assertEquals(1000.dp - ChapterPlaybackBodyHeight, reciterPickerMaxHeight(2000))
    }

    @Test
    fun theCapCountsTheMeasuredBodyNotTheNominalOne() {
        // A cover bar with the return pill and a gesture inset stands taller.
        assertEquals(400.dp - 160.dp, reciterPickerMaxHeight(800, barBody = 160.dp))
    }

    @Test
    fun aChosenVoiceKeepsTheDroppedPlayingRowUntilThePanelFolds() {
        // Playing 9 (not a favourite), favourites {3, 7}; choosing 7 drops 9 from the picks.
        val opened = reciterQuickPicks(catalog, favoriteIds = setOf(3, 7), selectedId = 9).favorites
        val after = reciterQuickPicks(catalog, favoriteIds = setOf(3, 7), selectedId = 7).favorites
        assertEquals(listOf(3, 7, 9), reciterPickerRows(opened, after).map { it.id })
    }

    @Test
    fun aRowThePickerNeverHadTakesTheLiveList() {
        val opened = listOf(reciter(3))
        val current = listOf(reciter(3), reciter(5))
        assertEquals(listOf(3, 5), reciterPickerRows(opened, current).map { it.id })
    }

    @Test
    fun shortWindowsStillShowARowOrTwo() {
        assertEquals(ReciterPickerMinHeight, reciterPickerMaxHeight(300))
    }

    @Test
    fun pullingDownIsARubberBandThatStiffensTowardItsLimit() {
        val first = reciterPickerPullStep(offsetPx = 0f, deltaPx = 100f, maxPullPx = 400f)
        assertEquals(100f * ReciterPickerPullFriction, first, 0.001f)
        // The same finger travel moves the panel less once it is already pulled.
        val later = reciterPickerPullStep(offsetPx = 200f, deltaPx = 100f, maxPullPx = 400f) - 200f
        assertTrue(later < first)
        // Never past the limit.
        assertEquals(400f, reciterPickerPullStep(399f, 10_000f, 400f), 0.001f)
        assertEquals(400f, reciterPickerPullStep(400f, 50f, 400f), 0.001f)
    }

    @Test
    fun pushingBackUpReturnsOneToOneAndStopsAtRest() {
        assertEquals(30f, reciterPickerPullStep(offsetPx = 50f, deltaPx = -20f, maxPullPx = 400f), 0.001f)
        assertEquals(0f, reciterPickerPullStep(offsetPx = 10f, deltaPx = -80f, maxPullPx = 400f), 0.001f)
    }

    @Test
    fun releasePastTheLineOrAFlickClosesOtherwiseItSpringsBack() {
        assertTrue(reciterPickerPullCloses(offsetPx = 80f, velocityPx = 0f, closeAtPx = 72f, flingPx = 1000f))
        assertTrue(reciterPickerPullCloses(offsetPx = 12f, velocityPx = 1500f, closeAtPx = 72f, flingPx = 1000f))
        assertFalse(reciterPickerPullCloses(offsetPx = 40f, velocityPx = 200f, closeAtPx = 72f, flingPx = 1000f))
        // A fast flick in the list that never pulled the panel is just a scroll.
        assertFalse(reciterPickerPullCloses(offsetPx = 0f, velocityPx = 5000f, closeAtPx = 72f, flingPx = 1000f))
    }
}

package com.beautifulquran.ui.reader

import androidx.compose.ui.unit.dp
import com.beautifulquran.data.model.Reciter
import org.junit.Assert.assertEquals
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
    fun favouritesKeepCatalogOrderAndCountTheWholeCatalog() {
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
    fun shortWindowsStillShowARowOrTwo() {
        assertEquals(ReciterPickerMinHeight, reciterPickerMaxHeight(300))
    }
}

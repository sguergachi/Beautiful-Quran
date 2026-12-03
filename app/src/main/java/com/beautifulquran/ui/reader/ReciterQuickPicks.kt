package com.beautifulquran.ui.reader

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.data.model.Reciter

/** Grow time for the player bar's favourite-reciter picker. */
internal const val ReciterPickerOpenMs = 340

/** Fold time; a little quicker than opening, as paper settles. */
internal const val ReciterPickerCloseMs = 280

/** How long a freshly chosen voice's nuqta shows before the picker folds. */
internal const val ReciterPickerSettleMs = 260L

/** Below this the list would show barely one voice; it scrolls instead. */
internal val ReciterPickerMinHeight = 120.dp

/**
 * The favourite voices the player bar's reciter button raises, in catalog
 * order (as on main Settings), plus the catalog size for "Show all N".
 */
@Immutable
data class ReciterQuickPicks(
    val favorites: List<Reciter>,
    val selectedId: Int,
    val total: Int,
)

/**
 * The bar's picker list: favourites in catalog order. The playing voice is
 * always offered even if an older preference set left it out of favourites,
 * so the picker never hides the reciter you are hearing.
 */
internal fun reciterQuickPicks(
    catalog: List<Reciter>,
    favoriteIds: Set<Int>,
    selectedId: Int,
): ReciterQuickPicks = ReciterQuickPicks(
    favorites = catalog.filter { it.id in favoriteIds || it.id == selectedId },
    selectedId = selectedId,
    total = catalog.size,
)

/**
 * The tallest the picker may grow: the open bar (picker plus its own body)
 * reaches at most half the screen, never full height. Its list scrolls past that.
 */
internal fun reciterPickerMaxHeight(screenHeightDp: Int): Dp =
    ((screenHeightDp / 2f).dp - ChapterPlaybackBodyHeight).coerceAtLeast(ReciterPickerMinHeight)

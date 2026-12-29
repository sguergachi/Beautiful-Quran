package com.beautifulquran.ui.reader

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.ReciterNameOrder

/** How long a freshly chosen voice's nuqta shows before the picker folds. */
internal const val ReciterPickerSettleMs = 260L

/** Below this the list would show barely one voice; it scrolls instead. */
internal val ReciterPickerMinHeight = 120.dp

/**
 * The favourite voices the player bar's reciter button raises, in catalog
 * order (as on main Settings), plus how many reciters "Show all N" leads to:
 * people, as the Reciters leaf lists them, not their recordings.
 */
@Immutable
data class ReciterQuickPicks(
    val favorites: List<Reciter>,
    val selectedId: Int,
    val total: Int,
)

/**
 * The bar's picker list: favourites by name, as the Reciters page lists them. The playing voice is
 * always offered even if an older preference set left it out of favourites,
 * so the picker never hides the reciter you are hearing.
 */
internal fun reciterQuickPicks(
    catalog: List<Reciter>,
    favoriteIds: Set<Int>,
    selectedId: Int,
): ReciterQuickPicks = ReciterQuickPicks(
    favorites = catalog.filter { it.id in favoriteIds || it.id == selectedId }.sortedWith(ReciterNameOrder),
    selectedId = selectedId,
    total = catalog.distinctBy { it.name }.size,
)

/**
 * The tallest the picker panel may grow, heading and all: the open bar (panel
 * plus the [barBody] it rises from, as measured) reaches at most half the
 * screen, never full height. Its list scrolls past that.
 */
internal fun reciterPickerMaxHeight(
    screenHeightDp: Int,
    barBody: Dp = ChapterPlaybackBodyHeight,
): Dp = ((screenHeightDp / 2f).dp - barBody).coerceAtLeast(ReciterPickerMinHeight)

/**
 * The rows a raised picker shows: those it opened with, while the live picks
 * only lose rows (choosing a new voice drops the playing non-favourite one,
 * which must stay put until the panel folds). Any row it never had, and the
 * live list wins.
 */
internal fun reciterPickerRows(opened: List<Reciter>, current: List<Reciter>): List<Reciter> {
    val openedIds = opened.mapTo(HashSet()) { it.id }
    return if (current.all { it.id in openedIds }) opened else current
}

/**
 * The voices among [rows] whose name alone would not say which they are: both
 * of a reciter's styles are listed. Everyone else stays a bare name.
 */
internal fun reciterPickerNeedsStyle(rows: List<Reciter>): Set<Int> =
    rows.groupBy { it.name }.values
        .filter { it.size > 1 }
        .flatMapTo(HashSet()) { same -> same.map { it.id } }

/**
 * Whether the bar's favourite-reciter picker is raised, hoisted so the screen
 * root can fold it when a touch lands outside it.
 */
@Stable
class ReciterPickerState {
    var open by mutableStateOf(false)

    /** Window y of the bar's top edge (the picker's, while raised). Read on touch only. */
    internal var topInWindow: Float = Float.POSITIVE_INFINITY

    /** Window y of the screen root that watches for outside touches. */
    internal var rootTopInWindow: Float = 0f
}

/** Share of finger travel the panel follows when first pulled down. */
internal const val ReciterPickerPullFriction = 0.55f

/**
 * The panel's next pull-down offset. Pulling down is a rubber band: the
 * further it has gone, the less each pixel of finger travel moves it, up to
 * [maxPullPx]. Pushing back up returns it one to one, never above rest.
 */
internal fun reciterPickerPullStep(offsetPx: Float, deltaPx: Float, maxPullPx: Float): Float {
    if (deltaPx <= 0f) return (offsetPx + deltaPx).coerceAtLeast(0f)
    val give = (1f - offsetPx / maxPullPx).coerceIn(0f, 1f)
    return (offsetPx + deltaPx * ReciterPickerPullFriction * give).coerceAtMost(maxPullPx)
}

/**
 * On release: a pull past [closeAtPx], or any pull flicked downward at
 * [flingPx] per second or faster, pops the picker closed. Anything less eases back.
 */
internal fun reciterPickerPullCloses(
    offsetPx: Float,
    velocityPx: Float,
    closeAtPx: Float,
    flingPx: Float,
): Boolean = offsetPx >= closeAtPx || (offsetPx > 0f && velocityPx >= flingPx)

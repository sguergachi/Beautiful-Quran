package com.beautifulquran.ui.settings

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperFoldTest {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock + Job())
    private var now = 0L

    @After fun done() = scope.cancel()

    private fun frame() {
        now += 8_000_000L
        clock.sendFrame(now)
    }

    /** Runs to the end, calling [each] after every frame; returns how many it took. */
    private fun PaperFold.run(each: () -> Unit = {}): Int {
        var frames = 0
        while (moving && frames < 500) {
            frame()
            frames++
            each()
        }
        return frames
    }

    private fun fold(rows: Int, inner: List<PaperFold?> = emptyList(), room: Int = 1000) =
        PaperFold(rows, guess = 50, soft = 80, inner = inner) { room }

    private fun PaperFold.shown(row: Int) = left(before(row)).coerceIn(0, height(row))

    @Test
    fun `rows open top down, ink behind the paper, and land whole`() {
        val fold = fold(4)
        repeat(4) { fold.measured(it, 60) }
        scope.launch { fold.toggle() }
        var last = 0
        var at400ms = 0
        fold.run {
            assertTrue("the edge never turns back", fold.edge() >= last)
            last = fold.edge()
            if (now <= 400_000_000L) at400ms = last
            if (!fold.moving) return@run
            for (row in 0..3) {
                if (fold.shown(row) < 60 / 4) assertEquals(0f, fold.ink(fold.before(row), 60), 0f)
            }
        }
        assertEquals(240, last)
        assertTrue("only $at400ms of 240 open after 400 ms", at400ms >= 238)
        assertEquals(1f, fold.ink(fold.before(3), 60), 0f)
    }

    @Test
    fun `the last rows' ink is up when the paper lands`() {
        val fold = fold(3)
        repeat(3) { fold.measured(it, 60) }
        scope.launch { fold.toggle() }
        var ink = 0f
        fold.run { if (fold.moving) ink = fold.ink(fold.before(2), 60) }
        assertTrue("ink stood at $ink a frame before rest", ink > 0.99f)
    }

    @Test
    fun `a long fold travels only as far as the screen, then has no limit`() {
        val fold = fold(114, room = 700)
        scope.launch { fold.toggle() }
        var most = 0
        fold.run { if (fold.moving) most = maxOf(most, fold.edge()) }
        assertEquals(700, most)
        assertEquals(Int.MAX_VALUE, fold.left(fold.before(113)))
    }

    @Test
    fun `touched half way it turns round without a jump`() {
        val fold = fold(10)
        scope.launch { fold.toggle() }
        repeat(8) { frame() }
        val at = fold.edge()
        assertTrue(at in 50..450)
        scope.launch { fold.toggle() }
        assertEquals(at, fold.edge())
        fold.run()
        assertFalse(fold.present)
        assertEquals(0, fold.edge())
    }

    @Test
    fun `an open style folds with its reciter, and is folded when the reciter opens again`() {
        val chapters = fold(114, room = 800)
        val styles = fold(3, inner = listOf(null, chapters, null), room = 900)
        val head = FoldPlace(styles, 1)
        val chapter = FoldPlace(chapters, 0, head)
        val second = FoldPlace(styles, 2)
        scope.launch { styles.toggle() }
        styles.run()
        scope.launch { chapters.toggle() }
        chapters.run()
        assertEquals("the next style stands under every chapter", 100 + 114 * 50, styles.before(2))

        scope.launch { styles.toggle() }
        assertTrue(chapter.moving)
        var last = Int.MAX_VALUE
        styles.run {
            if (!styles.moving) return@run
            val room = chapter.left()
            assertTrue(room <= last)
            last = room
            assertTrue("past the edge", second.left() <= 0)
        }
        assertFalse(styles.present)
        assertFalse("its chapters fold with it", chapters.present)
    }

    @Test
    fun `one row carries the edge`() {
        val fold = fold(6)
        repeat(6) { fold.measured(it, 40) }
        scope.launch { fold.toggle() }
        fold.run {
            if (!fold.moving || fold.edge() == 0) return@run
            val carrying = (0..5).filter { FoldPlace(fold, it).atEdge() && fold.shown(it) > 0 }
            assertEquals("at ${fold.edge()}", 1, carrying.size)
        }
    }
}

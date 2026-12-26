package com.beautifulquran.ui.theme

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.beautifulquran.data.ThemeMode
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeDissolveTest {
    private val paper = ShownTheme(ThemeMode.LIGHT, systemDark = false)
    private val night = ShownTheme(ThemeMode.DARK, systemDark = false)
    private val royal = ShownTheme(ThemeMode.ROYAL_GREEN, systemDark = false)

    private class Picture : ImageBitmap {
        override val width = 1
        override val height = 1
        override val colorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(
            buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int,
            bufferOffset: Int, stride: Int,
        ) = Unit
        override fun prepareToDraw() = Unit
    }

    /** 60 fps, reporting each frame before it runs; optionally stopping for good at [stopAt]. */
    private class Clock(val stopAt: Int = Int.MAX_VALUE, val onFrame: () -> Unit = {}) : MonotonicFrameClock {
        var frames = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            if (frames >= stopAt) awaitCancellation()
            this.onFrame()
            yield()
            return onFrame(frames++ * 16_666_667L)
        }
    }

    @Test
    fun theOldPictureStandsWholeWhileTheNewThemeSettlesThenOnlyFades() = runBlocking {
        val dissolve = ThemeDissolve(paper)
        val picture = Picture()
        val alphas = mutableListOf<Float>()
        withContext(
            Clock {
                alphas += dissolve.pictureAlpha
                assertEquals(night, dissolve.shown)
                // The clock and battery never go pale on paper that is still cream.
                assertEquals(if (dissolve.pictureAlpha > 0.6f) paper else night, dissolve.bars)
            },
        ) {
            dissolve.changeTo(night) {
                // Nothing changes until the screen has been pictured.
                assertEquals(paper, dissolve.shown)
                picture
            }
        }
        assertTrue(alphas.take(3).all { it == 1f })
        assertEquals(alphas.sortedDescending(), alphas)
        assertTrue(alphas.any { it in 0.2f..0.8f })
        assertNull(dissolve.picture)
    }

    @Test
    fun aScreenThatCannotBePicturedChangesAtOnce() = runBlocking {
        val dissolve = ThemeDissolve(paper)
        val clock = Clock()
        withContext(clock) { dissolve.changeTo(night) { null } }
        assertEquals(night, dissolve.shown)
        assertEquals(night, dissolve.bars)
        assertNull(dissolve.picture)
        assertEquals(0, clock.frames)
    }

    @Test
    fun aSecondChoiceMidwayPicturesTheHalfFinishedDissolve() = runBlocking {
        val dissolve = ThemeDissolve(paper)
        val first = launch(Clock(stopAt = 14)) { dissolve.changeTo(night) { Picture() } }
        while (dissolve.pictureAlpha == 0f || dissolve.pictureAlpha == 1f) yield()
        first.cancel()
        first.join()
        val second = Picture()
        val next = launch(Clock(stopAt = 0)) {
            dissolve.changeTo(royal) {
                // Still on screen to be copied.
                assertTrue(dissolve.picture != null && dissolve.pictureAlpha in 0f..1f)
                second
            }
        }
        while (dissolve.shown != royal) yield()
        assertSame(second, dissolve.picture)
        assertEquals(1f, dissolve.pictureAlpha, 0f)
        next.cancel()
    }
}

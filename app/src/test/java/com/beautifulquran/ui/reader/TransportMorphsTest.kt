package com.beautifulquran.ui.reader

import androidx.media3.common.Player
import com.beautifulquran.playback.PlayerUiState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransportMorphsTest {
    private fun List<List<Corner>>.flat() = flatten().flatMap { listOf(it.x, it.y, it.radius) }.toFloatArray()

    private fun signedArea(corners: List<Corner>) = corners.indices.sumOf { i ->
        val a = corners[i]
        val b = corners[(i + 1) % corners.size]
        (a.x * b.y - b.x * a.y).toDouble()
    } / 2

    @Test
    fun skip_landsOnThePictureItLeft() {
        assertArrayEquals(skipShapes(0f).flat(), skipShapes(1f).flat(), 0f)
        assertArrayEquals(skipShapes(0f).flat(), skipShapes(7f).flat(), 0f)
        assertEquals(2, skipShapes(0f).size)
    }

    @Test
    fun skip_neverJumpsOrLeavesItsBox_evenAcrossTheSeam() {
        // The same ink a hair either side of a whole turn.
        fun ink(p: Float) = skipShapes(p).sumOf { signedArea(it) }
        assertEquals(ink(0.999f), ink(1.001f), 0.3)
        for (i in 0..100) {
            for (corner in skipShapes(i / 100f).flatten()) assertTrue(corner.x in 3.9f..22.1f)
        }
    }

    @Test
    fun play_pointsRight_andPauseStandsAsTwoBars() {
        val play = playPauseShapes(1f).flatten()
        assertEquals(8f, play.minOf { it.x }, 0.01f)
        assertEquals(18.2f, play.maxOf { it.x }, 0.01f)
        val (left, right) = playPauseShapes(0f)
        assertEquals(6f, left.minOf { it.x }, 0f)
        assertEquals(10f, left.maxOf { it.x }, 0f)
        assertEquals(14f, right.minOf { it.x }, 0f)
        assertEquals(18f, right.maxOf { it.x }, 0f)
    }

    @Test
    fun playPause_neverTurns_itStaysLevelAllTheWay() {
        for (i in 0..20) for (shape in playPauseShapes(i / 20f)) {
            val (topLeft, topRight, footRight, footLeft) = shape
            assertEquals(topLeft.x, footLeft.x, 0f)
            assertEquals(topRight.x, footRight.x, 0f)
            assertEquals(24f, topLeft.y + footLeft.y, 0.001f)
            assertEquals(24f, topRight.y + footRight.y, 0.001f)
        }
    }

    @Test
    fun playHalves_areWoundTheSameWay_soTheirSharedEdgeIsSolid() {
        for (i in 0..20) {
            val (a, b) = playPauseShapes(i / 20f)
            assertTrue(signedArea(a) * signedArea(b) > 0)
        }
    }

    @Test
    fun repeatTrack_isOneClosedLoop() {
        assertEquals(0f, (repeatTrack(0f) - repeatTrack(RepeatLap)).getDistance(), 0.001f)
        var s = 0f
        while (s < RepeatLap) {
            assertEquals(0.1f, (repeatTrack(s + 0.1f) - repeatTrack(s)).getDistance(), 0.003f)
            s += 0.1f
        }
    }

    @Test
    fun speed_keepsTheFiguresBothLabelsShare() {
        assertArrayEquals(intArrayOf(0, -1, -1, -1, 1), carriedFrom("1×", "1.25×"))
        assertArrayEquals(intArrayOf(0, 1, 3, 4), carriedFrom("1.25×", "1.5×"))
        assertArrayEquals(intArrayOf(-1, 1, -1, 2, 3), carriedFrom("1.5×", "0.75×"))
        assertArrayEquals(intArrayOf(-1, 4), carriedFrom("0.75×", "1×"))
    }

    @Test
    fun repeat_showsOneForASingleVerse_howeverItWasSet() {
        assertEquals(RepeatShown.OFF, PlayerUiState().repeatShown)
        assertEquals(RepeatShown.MANY, PlayerUiState(repeatMode = Player.REPEAT_MODE_ALL).repeatShown)
        assertEquals(RepeatShown.ONE, PlayerUiState(repeatMode = Player.REPEAT_MODE_ONE).repeatShown)
        assertEquals(RepeatShown.MANY, PlayerUiState(repeatRange = 2..5).repeatShown)
        assertEquals(RepeatShown.ONE, PlayerUiState(repeatRange = 3..3).repeatShown)
    }
}

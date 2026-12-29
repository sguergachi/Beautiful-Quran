package com.beautifulquran

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StackPullTest {
    @Test
    fun `light sheets follow the finger and turn on a short pull or flick`() {
        assertEquals(0.1f, StackPull.Light.sheetTravel(0.1f), 0f)
        assertEquals(1, StackPull.Light.turnDirection(0.16f, 0f))
        assertEquals(-1, StackPull.Light.turnDirection(-0.01f, -0.31f))
        assertEquals(0, StackPull.Light.turnDirection(0.14f, 0.29f))
    }

    @Test
    fun `the reader springs back from pulls and flicks that turn a light sheet`() {
        assertEquals(0, StackPull.Reader.turnDirection(0.16f, 0f))
        assertEquals(0, StackPull.Reader.turnDirection(0.05f, 3f))
        assertEquals(0, StackPull.Reader.turnDirection(0.2f, 0.5f))
        assertEquals(0, StackPull.Reader.turnDirection(0.2f, -3f))
    }

    @Test
    fun `flinging a sheet back against its pull cancels the turn`() {
        for (side in listOf(-1, 1)) {
            assertEquals(0, StackPull.Reader.turnDirection(side * 0.45f, side * -2f))
            assertEquals(0, StackPull.Light.turnDirection(side * 0.1f, side * -0.5f))
            assertEquals(0, StackPull.Light.turnDirection(side * 0.3f, side * -0.5f))
        }
        // A flick too short to beat the pull resistance still turns a light sheet.
        assertEquals(1, StackPull.Light.turnDirection(0f, 0.5f))
    }

    @Test
    fun `a deliberate pull or swipe leaves the reader either way`() {
        for (side in listOf(-1, 1)) {
            assertEquals(side, StackPull.Reader.turnDirection(side * 0.3f, 0f))
            assertEquals(side, StackPull.Reader.turnDirection(side * 0.15f, side * 2f))
        }
    }

    @Test
    fun `settings gives way a little sooner than leaving for chapters`() {
        val settings = StackPull.ReaderToSettings
        assertEquals(1, settings.turnDirection(0.24f, 0f))
        assertEquals(0, StackPull.Reader.turnDirection(0.24f, 0f))
        assertEquals(1, settings.turnDirection(0.11f, 1.1f))
        assertEquals(0, settings.turnDirection(0.16f, 0f))
        assertEquals(0, settings.turnDirection(0.05f, 3f))
        assertTrue(settings.sheetTravel(0.1f) > StackPull.Reader.sheetTravel(0.1f))
    }

    @Test
    fun `only an open chapter holds on, and less toward settings`() {
        assertSame(StackPull.ReaderToSettings, StackPull.forPull(fromChapter = true, pull = 0.2f))
        assertSame(StackPull.Reader, StackPull.forPull(fromChapter = true, pull = -0.2f))
        assertSame(StackPull.Light, StackPull.forPull(fromChapter = false, pull = 0.2f))
        assertSame(StackPull.Light, StackPull.forPull(fromChapter = false, pull = -0.2f))
    }

    @Test
    fun `the reader sheet lags then catches the finger without ever reversing`() {
        assertTrue(StackPull.Reader.sheetTravel(0.05f) < 0.05f * 0.35f)
        assertEquals(0.4f, StackPull.Reader.sheetTravel(0.4f), 1e-6f)
        assertEquals(0.7f, StackPull.Reader.sheetTravel(0.7f), 1e-6f)
        assertEquals(-StackPull.Reader.sheetTravel(0.2f), StackPull.Reader.sheetTravel(-0.2f), 0f)
        val travel = (0..100).map { StackPull.Reader.sheetTravel(it / 100f) }
        assertTrue(travel.zipWithNext().all { (a, b) -> b > a })
    }
}

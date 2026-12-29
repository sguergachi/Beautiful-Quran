package com.beautifulquran.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sin

class VoiceContourTest {
    private val loud = FloatArray(200) { .2f }
    private fun hz(semitones: Float) = 200f * 2f.pow(semitones / 12f)
    private fun VoiceContour.climb(fromMs: Float, toMs: Float) = heightAt(toMs) - heightAt(fromMs)

    @Test
    fun aRisingPitchAndASwellingVoiceBothClimb() {
        val pitch = VoiceContour.of(FloatArray(200) { hz(it * 3f / 200f) }, loud, 20.0)!!
        assertEquals(.75f, pitch.climb(500f, 3500f), .03f)
        val swell = VoiceContour.of(FloatArray(200) { 200f }, FloatArray(200) { .05f * 4f.pow(it / 200f) }, 20.0)!!
        assertEquals(.75f, swell.climb(500f, 3500f), .04f)
    }

    @Test
    fun anOctaveFoldOrAStrayReadingIsNotALeap() {
        val folded = FloatArray(200) { if (it in 60..90 || it in 140..150) 100f else 200f }
        val stray = FloatArray(200) { if (it in 97..99) 290f else 200f }
        for (pitch in listOf(folded, stray)) {
            val c = VoiceContour.of(pitch, loud, 20.0)!!
            for (ms in 0..4000 step 50) assertEquals(c.heightAt(0f), c.heightAt(ms.toFloat()), .05f)
        }
    }

    @Test
    fun aTremblingNoteStandsStill() {
        // A 6 Hz tarjīʿ of a semitone either side has its own light.
        val c = VoiceContour.of(FloatArray(200) { hz(sin(it * .02f * 6f * 6.2832f)) }, loud, 20.0)!!
        for (ms in 500..3500 step 20) assertEquals(c.heightAt(500f), c.heightAt(ms.toFloat()), .03f)
    }

    @Test
    fun silenceMakesNoContour() {
        assertNull(VoiceContour.of(FloatArray(50), FloatArray(50), 20.0))
        assertTrue(VoiceContour.of(FloatArray(50), FloatArray(50) { .1f }, 20.0)!!.heightAt(1e6f).isFinite())
    }
}

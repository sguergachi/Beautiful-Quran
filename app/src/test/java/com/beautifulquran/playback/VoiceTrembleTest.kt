package com.beautifulquran.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class VoiceTrembleTest {
    private val hopMs = 20.0
    private val n = 300

    private fun find(level: (Double) -> Double = { 0.0 }, cents: (Double) -> Double = { 0.0 },
                     known: (Double) -> Boolean = { true }, shiftMs: Double = 0.0): Trembling {
        val noise = Random(3)
        fun at(i: Int) = (i * hopMs + shiftMs) / 1000
        return VoiceTremble.of(
            FloatArray(n) { (level(at(it)) + .01 * noise.nextDouble()).toFloat() },
            FloatArray(n) { (cents(at(it)) + 2 * noise.nextDouble()).toFloat() },
            BooleanArray(n) { known(at(it)) }, hopMs, 1.5f, 10f, .035f, 9f)
    }

    private fun Trembling.spans() = onset.filter { it >= 0 }.distinct().map { first ->
        first to onset.indexOfLast { it == first }
    }

    private fun wave(t: Double, from: Double, to: Double, hz: Double) =
        if (t in from..to) sin(2 * PI * hz * (t - from)) else 0.0

    @Test
    fun `a tremble is found where it is and as fast as it is, on a gliding note too`() {
        for (hz in listOf(3.0, 5.5, 8.0)) for (glide in listOf(0.0, 150.0)) {
            val found = find(cents = { glide * it + 25 * wave(it, 2.0, 3.5, hz) })
            val (first, last) = found.spans().single()
            assertEquals("$hz Hz, glide $glide: from", 2.0, first * hopMs / 1000, .2)
            assertEquals("$hz Hz, glide $glide: to", 3.5, last * hopMs / 1000, .2)
            assertEquals(hz, found.rateHz[(first + last) / 2].toDouble(), hz * .12)
            assertTrue("in pitch", !found.amplitude[first])
        }
        assertTrue("in strength", find(level = { .1 * wave(it, 2.0, 3.5, 5.0) }).let { it.amplitude[it.spans().single().first] })
    }

    @Test
    fun `where the hops fall changes nothing`() {
        val spans = (0 until 8).map { step ->
            find(cents = { 18 * wave(it, 2.0, 3.0, 5.7) }, shiftMs = step * 2.5).spans().single()
                .let { (a, b) -> a * hopMs + step * 2.5 to b * hopMs + step * 2.5 }
        }
        assertTrue("$spans", spans.maxOf { it.first } - spans.minOf { it.first } <= 45)
        assertTrue("$spans", spans.maxOf { it.second } - spans.minOf { it.second } <= 45)
    }

    @Test
    fun `syllables come and go as fast and are not one`() {
        // Five a second, each 8 dB down to its consonant.
        assertEquals("consonants between vowels", emptyList<Any>(),
            find(level = { t -> if (t * 5 % 1.0 < .3) -1.0 else 0.0 }).spans())
        assertEquals("a melody's own steps", emptyList<Any>(),
            find(cents = { t -> if ((t * 5).toInt() % 2 == 0) 0.0 else 300.0 }).spans())
    }

    @Test
    fun `one turn of the melody is not one, nor is what cannot be heard`() {
        assertEquals(emptyList<Any>(), find(cents = { 60 * wave(it, 2.0, 2.2, 5.0) }).spans())
        assertEquals(emptyList<Any>(), find(cents = { 25 * sin(2 * PI * 5 * it) }, known = { false }).spans())
    }

    @Test
    fun `a consonant ends it`() {
        val found = find(cents = { 25 * sin(2 * PI * 6 * it) }, level = { if (abs(it - 3.0) < .15) -3.0 else 0.0 })
        assertEquals(2, found.spans().size)
        assertTrue(found.onset[(3000 / hopMs).toInt()] < 0)
    }
}

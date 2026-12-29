package com.beautifulquran.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TarjiDramaTest {

    @Test
    fun `a long lifted hold is dramatic and a syllable's ripple is not`() {
        // A verse's closing hold: a second and a half of pulse on a three
        // second note, a little louder and higher than the verse.
        val closing = TarjiDrama.score(eventMs = 1_500.0, holdMs = 3_000.0, loudness = 1.5f, pitchRatio = 1.12f)
        assertEquals(1f, closing, 1e-4f)
        // An ordinary ripple: under half a second on a short note, at the
        // verse's own level.
        val ripple = TarjiDrama.score(eventMs = 400.0, holdMs = 700.0, loudness = 1f, pitchRatio = 1f)
        assertTrue("ripple $ripple", ripple < 0.2f)
        assertTrue(ripple < Tarji.MIN_DRAMA && closing >= Tarji.MIN_DRAMA)
    }

    @Test
    fun `lift is the voice raised in loudness or pitch, whichever is more`() {
        fun lift(loudness: Float, pitch: Float) =
            TarjiDrama.score(eventMs = 0.0, holdMs = 0.0, loudness = loudness, pitchRatio = pitch) / 0.25f
        assertEquals(1f, lift(1.42f, 1f), 0.02f) // +3 dB
        assertEquals(1f, lift(0.5f, 1.19f), 0.02f) // +3 semitones while quieter
        assertEquals(0f, lift(0.79f, 0.94f), 0.02f) // −2 dB and −1 semitone
        // An octave error of the pitch tracker is not a lift.
        assertEquals(lift(1f, 1f), lift(1f, 2f), 1e-4f)
    }

    @Test
    fun `the recording method hears Hani's closing hold whole, and the bar decides if it lights`() {
        val voice = EngineVoice.of("hani_2_14_from_12270_8820", Hani214.HOP_MS)
        /** Where each lit tremble is, in ms of the verse. */
        fun events(minDrama: Float): List<ClosedFloatingPointRange<Double>> {
            val detector = Tarji()
            detector.hopContentDurationMs = Hani214.HOP_MS
            Hani214.knobs.applyTo(detector)
            detector.minDrama = minDrama
            val frames = List(voice.size) { hop -> detector.onHop(voice, hop); detector.measurements.copy() }
            val result = TarjiRecordingDetector.analyze(frames, detector)
            return result.eventStart.filter { it >= 0 }.distinct().map { start ->
                val hops = result.eventStart.indices.filter { result.eventStart[it] == start }
                assertTrue("lit at full strength", hops.maxOf { result.gain[it] } > 0.9f)
                Hani214.START_MS + hops.first() * Hani214.HOP_MS..Hani214.START_MS + hops.last() * Hani214.HOP_MS
            }
        }
        // Six turns of his voice, from 18.5 s to 19.6: once found in pieces, as the hops fell.
        val closing = events(0f).single()
        assertEquals(18_530.0, closing.start, 80.0)
        assertEquals(19_590.0, closing.endInclusive, 80.0)
        assertEquals("kept by a bar it clears", 1, events(0.3f).size)
        assertEquals("and dark under one it does not", 0, events(0.5f).size)
    }

    @Test
    fun `Hani's drama is a held pulse on a louder voice, and his cadences are not`() {
        val hani = TarjiDramaWeights.forReciter(7)
        fun score(ms: Double, loudDb: Float, st: Float) = TarjiDrama.score(
            eventMs = ms, holdMs = 4_000.0,
            loudness = Math.pow(10.0, loudDb / 20.0).toFloat(),
            pitchRatio = Math.pow(2.0, st / 12.0).toFloat(),
            weights = hani,
        )
        // 33:4 — a second of pulse, his voice 10 dB above the verse.
        assertEquals(1f, score(1_037.0, 10.5f, 0f), 1e-4f)
        // 17:16's close: a long pulse on a quieter voice that the pitch tracker
        // reads as +5 st. His verses fall at their end; that is not a lift.
        assertEquals(0f, score(1_636.0, -0.4f, 5f), 1e-4f)
        // Pitch helps only a voice that is also louder…
        assertTrue(score(1_000.0, 1.5f, 3f) > score(1_000.0, 1.5f, 0f))
        // …and never on its own.
        assertEquals(0f, score(1_000.0, 0f, 3f), 1e-4f)
        // Loud but brief is not held.
        assertTrue(score(300.0, 6f, 0f) < Tarji.MIN_DRAMA)
        // Every other reciter keeps the generic ranges.
        assertEquals(TarjiDramaWeights.GENERIC, TarjiDramaWeights.forReciter(1))
    }

    @Test
    fun `part of a verse is judged against the whole verse, as the reader judges it`() {
        // The Tarji Lab holds only a capture around one word. Judged against
        // itself, a quiet closing cadence looks ordinary and passes while the
        // reader, judging the whole verse, keeps it dark.
        val stream = Hani214.pcm()
        val detector = Tarji()
        detector.hopSamples = Hani214.HOP_SAMPLES
        detector.hopContentDurationMs = Hani214.HOP_MS
        Hani214.knobs.applyTo(detector)
        detector.minDrama = Tarji.MIN_DRAMA
        detector.dramaWeights = TarjiDramaWeights.forReciter(7)
        val frames = ArrayList<TarjiFrame>()
        val scratch = FloatArray(Hani214.HOP_SAMPLES)
        for (hop in 0 until stream.size / Hani214.HOP_SAMPLES) {
            stream.copyInto(scratch, 0, hop * scratch.size, (hop + 1) * scratch.size)
            detector.onSamples8k(scratch)
            frames += detector.measurements.copy()
        }
        val whole = TarjiRecordingDetector.analyze(frames, detector)
        val word = ((Hani214.FINAL_WORD_START_MS - Hani214.START_MS) / Hani214.HOP_MS).toInt()
        val from = word - (2_000 / Hani214.HOP_MS).toInt()
        val part = frames.subList(from, frames.size)
        val alone = TarjiRecordingDetector.analyze(part, detector)
        val judged = TarjiRecordingDetector.analyze(part, detector, verse = whole.reference)
        fun lit(gain: FloatArray, offset: Int) = (word - offset until word - offset + 100).any { gain.getOrElse(it) { 0f } > 0.05f }
        val reader = lit(whole.gain, 0)
        assertEquals("the lab agrees with the reader", reader, lit(judged.gain, from))
        // This is the case that disagreed: 2:14's closing word is a falling
        // cadence, dark in the reader, yet it passed against the capture alone.
        assertTrue("the reader keeps the cadence dark", !reader)
        assertTrue("judged against itself, the capture lit it", lit(alone.gain, from))
    }
}

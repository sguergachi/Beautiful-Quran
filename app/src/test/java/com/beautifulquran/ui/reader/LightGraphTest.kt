package com.beautifulquran.ui.reader

import com.beautifulquran.playback.TarjiDetectorMode
import com.beautifulquran.playback.VerseVoice
import com.beautifulquran.playback.VoiceJudge
import com.beautifulquran.playback.VoiceTrack
import com.beautifulquran.tarjilab.TarjiLabKnobs
import com.beautifulquran.tarjilab.fromTuning
import com.beautifulquran.ui.theme.glintLightLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/** One word's brightness, from the voice ([lightGraph]). */
class LightGraphTest {
    private val t = InkEngine.Tuning()
    private val hopMs = 20.0

    /** A 4 s voice whose pitch stands [semitones] high at each ms, trembling [depth] deep at 5 Hz from [from] to [to] ms. */
    private fun voice(depth: Float = 0f, from: Int = 0, to: Int = 4000, semitones: (Float) -> Float = { 0f }): VerseVoice {
        val n = 200
        fun ms(hop: Int) = (hop + .5f) * 20f
        fun trembles(hop: Int) = depth > 0f && ms(hop) >= from && ms(hop) < to
        return VerseVoice(VoiceTrack(hopMs, 0.0,
            rms = FloatArray(n) { if (trembles(it)) .1f * (1f + depth * ripple(ms(it))) else .1f },
            pitchHz = FloatArray(n) { 200f * 2f.pow(semitones(ms(it)) / 12f) },
            pitchLeadHops = FloatArray(n), voiced = BooleanArray(n) { true },
            rateHz = FloatArray(n) { 5f }, usesAmplitude = BooleanArray(n) { true },
            gain = FloatArray(n) { if (trembles(it)) 1f else 0f },
            eventStart = IntArray(n) { if (trembles(it)) from / 20 else -1 }))
    }

    private fun ripple(ms: Float) = sin(2f * PI.toFloat() * 5f * ms / 1000f)

    private fun climb(held: Float = 1f, semitones: (Float) -> Float) =
        lightGraph(voice(semitones = semitones), 0f, 3000f, emptyList(), 1000f, held, t)

    @Test
    fun `the light climbs with the voice and dims only a little as it falls`() {
        val up = climb { it / 1000f * 3f }!!
        val down = climb { it / -1000f * 3f }!!
        assertEquals(1f, up.levelAt(900f), .01f) // Nothing before the hold, though the voice was already climbing.
        val lift = up.levelAt(2900f) - 1f
        val dip = 1f - down.levelAt(2900f)
        assertTrue("$lift", lift > .02f)
        assertTrue("a fall dims, but less than a climb brightens ($dip of $lift)", dip > 0f && dip < .6f * lift)
        for (graph in listOf(up, down)) {
            // Let go, it settles; nowhere does it jump.
            assertTrue(abs(graph.levelAt(5000f) - 1f) < .3f * abs(graph.levelAt(2900f) - 1f))
            for (i in 1..graph.level.lastIndex) assertEquals(graph.level[i - 1], graph.level[i], .02f)
        }
    }

    @Test
    fun `a level voice, however long it holds, draws nothing`() {
        assertNull(climb { 5f })
        assertNull(climb(held = 0f) { it / 1000f * 3f })
        assertNull(lightGraph(voice(), 0f, 3000f, emptyList(), null, 1f, t))
    }

    @Test
    fun `the light is brightest exactly where the voice stands highest`() {
        for (crest in listOf(1500f, 2000f, 2600f)) {
            val graph = climb { 6f - abs(it - crest) / 250f }!!
            val at = graph.startMs + graph.level.indices.maxBy { graph.level[it] } * graph.stepMs
            assertEquals(crest, at, 20f)
        }
    }

    @Test
    fun `every crest of a tremble is a crest of light, as strong as the shipped glimmer's`() {
        for (smooth in listOf(0f, t.tarjiLightSmoothMs)) for (speed in listOf(.75f, 1f, 1.5f)) {
            val v = voice(depth = .2f, from = 1000, to = 3000)
            val graph = lightGraph(v, 0f, 4000f, v.events, null, 0f, t.copy(tarjiLightSmoothMs = smooth), speed)!!
            fun match(lag: Float): Float {
                var dot = 0f
                var ms = 1300f
                while (ms < 2700f) { dot += (graph.levelAt(ms) - 1f) * ripple(ms - lag); ms += 5f }
                return dot
            }
            val best = (-60..60 step 5).maxBy { match(it.toFloat()) }
            assertTrue("smoothing $smooth ms at $speed×: $best ms off", abs(best) <= 10)
        }
        // The dial's one-way smoothing left this much of a 5 Hz swing; so must smoothing both ways, near its own rate.
        val v = voice(depth = .2f, from = 1000, to = 3000)
        fun swing(ms: Float) = lightGraph(v, 0f, 4000f, v.events, null, 0f, t.copy(tarjiLightSmoothMs = ms))!!
            .let { g -> (1500..2500 step 5).maxOf { g.levelAt(it.toFloat()) } } - 1f
        val omega = 2f * PI.toFloat() * 5f / 1000f
        for (ms in listOf(20f, 40f, 80f)) {
            assertEquals(1f / kotlin.math.sqrt(1f + (omega * ms) * (omega * ms)), swing(ms) / swing(0f), .12f)
        }
        assertTrue(swing(0f) <= 1.5f * (glintLightLevel(1f, t.glintBrightness, t.tarjiLightRise, t.tarjiLightFall) - 1f))
    }

    @Test
    fun `a tremble rides a climb with the same swing, and only its own word's`() {
        val climbing = voice(depth = .2f, from = 1600, to = 2800) { it / 1000f * 3f }
        val both = lightGraph(climbing, 0f, 3000f, climbing.events, 1000f, 1f, t)!!
        val climb = lightGraph(climbing, 0f, 3000f, emptyList(), 1000f, 1f, t)!!
        val tremble = lightGraph(climbing, 0f, 3000f, climbing.events, null, 0f, t)!!
        for (ms in 1700..2700 step 10) {
            val at = ms.toFloat()
            assertEquals(climb.levelAt(at) + tremble.levelAt(at) - 1f, both.levelAt(at), 1e-4f)
        }
    }

    @Test
    fun `a tremble lights the word it is said in, and one word one real tremble`() {
        val words = listOf(0f..1000f, 1000f..3000f, 3000f..4000f)
        /** How many of these trembles, each from, to (ms) and how strong, are each word's. */
        fun owners(vararg events: Triple<Int, Int, Float>): List<Int> {
            val gain = FloatArray(220)
            val start = IntArray(220) { -1 }
            for ((from, to, strong) in events) for (hop in from / 20 until to / 20) { gain[hop] = strong; start[hop] = from / 20 }
            val voice = VerseVoice(VoiceTrack(hopMs, 0.0, FloatArray(220) { .1f }, FloatArray(220) { 200f }, FloatArray(220),
                BooleanArray(220) { true }, FloatArray(220) { 5f }, BooleanArray(220) { true }, gain, start))
            assertEquals(events.size, voice.events.size)
            return eventsOf(voice, words).map { it.size }
        }
        // Caught a little before its word's mark; well under way in the word before; then in the word it is mostly in.
        assertEquals(listOf(0, 1, 0), owners(Triple(800, 2800, 1f)))
        assertEquals(listOf(1, 0, 0), owners(Triple(300, 1500, 1f)))
        assertEquals(listOf(0, 1, 0), owners(Triple(1200, 3300, 1f)))
        // One that runs on through the next word lights that too, once it is more than the last word's ringing.
        assertEquals(listOf(1, 1, 0), owners(Triple(300, 1900, 1f)))
        assertEquals(listOf(1, 1, 1), owners(Triple(200, 3900, 1f)))
        // And does not use up that word's own.
        assertEquals(listOf(1, 2, 0), owners(Triple(300, 1700, 1f), Triple(2000, 2900, 1f)))
        // A second, or the room's echo, cannot light a spent word again.
        assertEquals(listOf(0, 1, 0), owners(Triple(1100, 1800, 1f), Triple(2000, 2900, 1f)))
        // Unless it follows straight on: the voice never settled between them.
        assertEquals(listOf(0, 2, 0), owners(Triple(1100, 1800, 1f), Triple(1800, 2900, 1f)))
        // A slight one before it does not spend it.
        assertEquals(listOf(0, 2, 0), owners(Triple(1100, 1300, .1f), Triple(1500, 2900, 1f)))
    }

    /** Minshawi's closing word of the Fatihah, whose mark is 2 s into the clip, at 8820 Hz. */
    private val minshawi: FloatArray by lazy {
        val wav = javaClass.getResourceAsStream("/tarji/minshawi_1_7_w9_from_6240_8820.wav")!!.readBytes()
        val samples = ByteBuffer.wrap(wav, 44, wav.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(samples.remaining()) { samples.get(it) / 32768f }
    }

    @Test
    fun `a closing hold's reverberation lights its word wherever the hops fall`() {
        val knobs = TarjiLabKnobs.fromTuning(t)
        val peaks = (0 until 20).map { phase ->
            val dropped = phase * 9
            val audio = Decoded(minshawi.copyOfRange(dropped, minshawi.size), 176, 176 * 1000.0 / 8820)
            val voice = VoiceJudge.judge(audio, knobs, TarjiDetectorMode.Current).voice
            val start = 2000f - dropped / 8.82f
            eventsOf(voice, listOf(start..voice.msAt(voice.size - 1))).single()
                .flatMap { it.first..it.last }.filter { voice.msAt(it) >= start }.maxOfOrNull { voice.gain[it] } ?: 0f
        }
        assertTrue("the word must light strongly on nearly every phase ($peaks)", peaks.count { it >= .5f } >= 18)
        assertTrue("and on every phase at all ($peaks)", peaks.all { it >= .3f })
    }
}

package com.beautifulquran.playback

import com.beautifulquran.tarjilab.TarjiLabKnobs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Loudness and pitch alone cannot tell a tremble from one syllable after
 * another; the sound's colour can ([VoiceHops.CHANGE]).
 */
class TarjiOneVowelTest {
    /** A note trembling in strength five times a second for two seconds, its colour changing by [change] dB at each hop. */
    private fun note(change: (Int) -> Float): VoiceHops {
        val rows = FloatArray(150 * VoiceHops.FIELDS)
        for (hop in 0 until 150) {
            val at = hop * VoiceHops.FIELDS
            val sung = hop in 25 until 125
            val rms = if (sung) (0.2 * (1 + 0.2 * sin(2 * PI * 5 * hop * 0.02))).toFloat() else 0.001f
            rows[at + VoiceHops.RMS] = rms
            rows[at + VoiceHops.RMS_FRAME] = rms
            rows[at + VoiceHops.PITCH_HZ] = if (sung) 200f else 0f
            rows[at + VoiceHops.CLARITY] = if (sung) 0.9f else 0f
            rows[at + VoiceHops.CHANGE] = change(hop)
        }
        return VoiceHops(rows, 20.0, 0.0)
    }

    private fun judged(voice: VoiceHops) =
        VoiceJudge.judge(VoiceJudge.Measured(voice), TarjiLabKnobs(minDrama = 0f), TarjiDetectorMode.Recording).track

    private fun lit(voice: VoiceHops): List<Int> {
        val track = judged(voice)
        return track.gain.indices.filter { track.gain[it] > 0.2f && track.rateHz[it] > 0f }
    }

    private fun VoiceHops.strength(hop: Int, rms: Double) {
        rows[hop * VoiceHops.FIELDS + VoiceHops.RMS] = rms.toFloat()
        rows[hop * VoiceHops.FIELDS + VoiceHops.RMS_FRAME] = rms.toFloat()
    }

    @Test
    fun `a tremble on one vowel lights, and a catch in the voice does not end it`() {
        val held = lit(note { 1f })
        assertTrue("$held", held.size > 80)
        assertEquals(held, lit(note { if (it % 20 < 2) 8f else 1f }))
    }

    @Test
    fun `the same beat from one syllable to the next does not`() {
        // A new sound every 240 ms.
        assertEquals(emptyList<Int>(), lit(note { if (it % 12 < 4) 8f else 1f }))
    }

    @Test
    fun `it does not die away into the sound that follows`() {
        val after = lit(note { if (it in 80 until 84) 8f else 1f }.also { voice ->
            // Past the change the note goes on, steady: nothing there trembles.
            for (hop in 84 until 125) voice.rows[hop * VoiceHops.FIELDS + VoiceHops.RMS] = 0.2f
        })
        assertTrue("$after", after.isNotEmpty() && after.max() < 80)
    }

    @Test
    fun `a longer catch is dark but does not make one tremble two`() {
        val voice = note { if (it in 70 until 76) 8f else 1f }
        val shown = lit(voice)
        assertTrue("$shown", shown.none { it in 70 until 76 } && shown.any { it < 70 } && shown.any { it > 80 })
        assertEquals(1, VerseVoice(judged(voice)).events.size)
    }

    @Test
    fun `a long break off the vowel does`() {
        assertEquals(2, VerseVoice(judged(note { if (it in 65 until 85) 8f else 1f })).events.size)
    }

    @Test
    fun `what comes after a catch is measured against the voice before it`() {
        val voice = note { if (it in 92 until 97) 8f else 1f }
        // The note sinks to under half its height, then the voice catches.
        for (hop in 55 until 125) {
            val height = 0.2 - 0.12 * ((hop - 55) / 30.0).coerceAtMost(1.0)
            voice.strength(hop, height * (1 + 0.2 * sin(2 * PI * 5 * hop * 0.02)))
        }
        assertTrue("${lit(voice)}", lit(voice).none { it >= 97 })
    }

    @Test
    fun `it fades into silence`() {
        // The sound changes as the voice stops, and nothing follows.
        val gain = judged(note { if (it in 122 until 128) 8f else 1f }).gain
        assertTrue("${gain.slice(120..135)}", gain[132] > 0.5f)
    }

    @Test
    fun `the returns are counted at the rate of each hop`() {
        // 40 hops, 0.8 s: under two returns at the first hop's rate, nearly four in all.
        val rate = FloatArray(40) { if (it < 5) 2f else 5f }
        val returns = BooleanArray(40)
        TarjiRecordingDetector.onOneVowel(BooleanArray(40) { true }, rate, 20.0, 0, 40, returns)
        assertTrue(returns.all { it })
    }

    @Test
    fun `AbdulBaset 2-88 - the syllables of la'anahum are not a tarji`() {
        // بَل لَّعَنَهُمُ ٱللَّهُ, in the verse as far as 14 s: lām, ʿayn, nūn and hā
        // came and went 3.7 times a second, and the word flickered.
        val voice = EngineVoice.of("abdulbaset_2_88_to_14000_8k", 20.0)
        val syllables = 400..475 // 8.0 to 9.5 s
        val deaf = VoiceHops(voice.rows.copyOf(), voice.hopMs, voice.originMs)
        for (hop in 0 until deaf.size) deaf.rows[hop * VoiceHops.FIELDS + VoiceHops.CHANGE] = 0f
        // Drama off: whether this cleared that bar was a matter of 0.004.
        fun shown(of: VoiceHops) = VoiceJudge.judge(VoiceJudge.Measured(of), TarjiLabKnobs(minDrama = 0f), TarjiDetectorMode.Recording, 3)
            .track.let { track -> syllables.count { track.gain[it] > 0.2f && track.rateHz[it] > 0f } }
        assertTrue("by loudness and pitch alone it trembles", shown(deaf) > 30)
        assertEquals(0, shown(voice))
    }
}

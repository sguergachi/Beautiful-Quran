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

    private fun lit(voice: VoiceHops): List<Int> {
        val track = VoiceJudge.judge(VoiceJudge.Measured(voice), TarjiLabKnobs(minDrama = 0f), TarjiDetectorMode.Recording).track
        return track.gain.indices.filter { track.gain[it] > 0.2f && track.rateHz[it] > 0f }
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

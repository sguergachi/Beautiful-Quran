package com.beautifulquran.ui.reader

import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.playback.QuietLevels
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The ۞ tables (assets/silence) are built offline by tools/build_silence.py,
 * which carries its own copy of [EnglishPauses]' rules. The two must find the
 * same pauses in the same engine levels, or a verse's opening and its English
 * pauses would disagree. Regenerate the fixture with the tool if the rules move.
 */
class EnglishPausesParityTest {
    @Test
    fun `the offline tool finds the pauses the app finds`() {
        val lines = javaClass.getResourceAsStream("/silence-parity.txt")!!.bufferedReader().readLines()
            .filterNot { it.startsWith("#") }
        assertEquals(0, lines.size % 4)
        for (verse in lines.chunked(4)) {
            val (name, clock, levels, expected) = verse
            val (hop, origin) = clock.split(' ').map(String::toDouble)
            val db = levels.split(' ').map(String::toFloat).toFloatArray()
            val want = expected.split(' ').filter(String::isNotEmpty).map { span ->
                val (a, b) = span.split('-').map(String::toLong)
                AudibleSilence(a, b)
            }
            assertEquals(name, want, EnglishPauses.analyze(QuietLevels.Levels(db, hop, origin)).pauses)
        }
    }
}

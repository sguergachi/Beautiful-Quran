package com.beautifulquran.ui.reader

import androidx.compose.runtime.mutableStateOf
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.domain.TajweedPacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** As-Sawaigh says 19:5's last word again and joins it: "waliyyay-yarithunī". */
class VerseArrivalTest {
    private val waliyya = "وَلِيّٗا"
    private val yarithuni = "يَرِثُنِي"
    private val fifth = Ayah(19, 5, "", "", words = listOf(Word(1, "لَّدُنكَ", "", ""), Word(2, waliyya, "", "")))
    private val sixth = Ayah(19, 6, "", "", words = listOf(Word(1, yarithuni, "", ""), Word(2, "وَيَرِثُ", "", "")))
    private val closing = ActiveWord(
        ayah = 5, wordPosition = 2, startMs = 3_000, durationMs = 1_200, spokenMs = 1_200,
        activation = 4, playbackActivation = 4, reciterId = 20, runsOnFrom = waliyya,
    )
    private val first = ActiveWord(
        ayah = 6, wordPosition = 1, startMs = 0, durationMs = 1_200, spokenMs = 1_200,
        activation = 4, playbackActivation = 4, reciterId = 20,
    )

    private fun step(held: VerseArrival?, closing: ActiveWord? = null, active: ActiveWord? = null, between: Boolean = true) =
        verseArrival(held, 19, 6, closing, active) { between }

    private fun trace(curve: TajweedPacing.Curve?) = (0..20).map { curve?.atLetters(it / 20f) }

    @Test
    fun `a join lasts from the closing word to the end of the next verse's first`() {
        val held = step(null, closing = closing)
        assertNotNull(held)
        assertSame("one arrival, not one a poll", held, step(held, closing = closing.copy()))
        assertSame("between the two files", held, step(held))
        assertSame(held, step(held, active = first))
        assertNull(step(held, active = first.copy(wordPosition = 2)))
    }

    @Test
    fun `a stop, another verse or playback gone elsewhere joins nothing`() {
        assertNull(step(null, closing = closing.copy(runsOnFrom = null)))
        assertNull(step(null, closing = closing.copy(ayah = 4)))
        val held = step(null, closing = closing)
        assertNull("the voice left", step(held, between = false))
        assertNull("a seek to the word", step(held, active = first.copy(playbackActivation = 5)))
        assertNull("a tap", step(held, active = first.copy(fromTap = true)))
        assertNull("another reciter", step(held, active = first.copy(reciterId = 1)))
    }

    @Test
    fun `the junction is the one tajweed draws inside a verse`() {
        val arrival = requireNotNull(step(null, closing = closing))
        assertEquals(InkEngine.connection(waliyya, yarithuni), InkEngine.verseConnection(arrival, sixth))
        assertNotNull(InkEngine.verseConnection(arrival, sixth))
        // Iẓhār: the nūn is said clearly, nothing to carry.
        val clear = sixth.copy(words = listOf(Word(1, "هُوَ", "", "")))
        assertNull(InkEngine.verseConnection(arrival, clear))
        assertNull(InkEngine.verseConnection(arrival, sixth.copy(words = emptyList())))
    }

    @Test
    fun `the bloom before the first word lands on the first word`() {
        val connection = InkEngine.connection(waliyya, yarithuni)
        val window = mutableStateOf(0.4f)
        val prefixes = ayahWaslPrefixes(
            wordCount = 2, activeIndex = -1, carriedIncoming = false, incomingConnection = null,
            outgoingConnection = connection, incomingHandoff = 0f, activeRevealStart = 0f, incomingLeadReach = 0f,
            outgoingLead = null, mainFeather = InkEngine.tuning.washFeather,
            fullWindow = mutableStateOf(1f), outgoingWindow = window, leadWindow = window,
        )
        assertSame(window, prefixes[0]?.windowProgress)
        assertNull(prefixes[1])
    }

    @Test
    fun `a joined closing word is not held as a stop`() {
        // Inside a verse the same word is never a stop.
        val inside = activeWordPacing(fifth.words + Word(3, yarithuni, "", ""), closing.copy(runsOnFrom = null))
        assertEquals(trace(inside), trace(activeWordPacing(fifth.words, closing)))
        val rahim = listOf(Word(1, "غَفُورٞ", "", ""), Word(2, "رَّحِيمٞ", "", ""))
        assertNotEquals(
            trace(activeWordPacing(rahim, closing.copy(runsOnFrom = null))),
            trace(activeWordPacing(rahim, closing.copy(runsOnFrom = "رَّحِيمٞ"))),
        )
    }

    @Test
    fun `the first word enters as it would inside a verse`() {
        val inside = activeWordPacing(
            listOf(Word(1, waliyya, "", ""), Word(2, yarithuni, "", ""), Word(3, "وَيَرِثُ", "", "")), first.copy(wordPosition = 2),
        )
        val joined = activeWordPacing(sixth.words, first, joinedFrom = waliyya)
        assertEquals(trace(inside), trace(joined))
        assertNotEquals(trace(activeWordPacing(sixth.words, first)), trace(joined))
        // Only the first word: the second follows the first as ever.
        val second = first.copy(wordPosition = 2)
        assertEquals(trace(activeWordPacing(sixth.words, second)), trace(activeWordPacing(sixth.words, second, joinedFrom = waliyya)))
    }

    @Test
    fun `the poll asks for a join on the last word alone and keeps one snapshot`() {
        val segments = listOf(Segment(1, 0, 1_000), Segment(2, 1_000, 3_000))
        val timings = HighlightEngine.PreparedTimings.prepare(segments)
        val cache = ActiveWordPollCache()
        var asked = 0
        var answer: String? = waliyya
        fun at(ms: Long) = cache.observed(
            ayah = 5, info = timings.activeInfo(ms), positionMs = ms, segments = segments, voiceMs = 0, activation = 1,
            runsOnFrom = { asked++; answer },
        )
        assertNull(at(500)!!.runsOnFrom)
        assertEquals(0, asked)
        val last = at(1_500)!!
        assertEquals(waliyya, last.runsOnFrom)
        assertSame(last, at(2_000))
        // Verse repeat switched on mid-word: he turns back here.
        answer = null
        assertNull(at(2_100)!!.runsOnFrom)
    }

    @Test
    fun `the page starts the next verse's clocks with the arrival`() {
        fun kind(arriving: Boolean) = mushafInkPackKind(true, 6, 5, 5, false, false, arriving = arriving)
        assertEquals(MushafInkPackKind.UPCOMING, kind(false))
        assertEquals(MushafInkPackKind.ACTIVE_WORD, kind(true))
        assertEquals(MushafInkPackKind.UPCOMING, mushafInkPackKind(true, 6, 5, 5, true, false, arriving = true))
    }
}

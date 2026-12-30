package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.EnglishWordAlignment
import com.beautifulquran.domain.FastForwardPolicy
import com.beautifulquran.domain.HighlightWash
import com.beautifulquran.domain.HighlightWashState
import com.beautifulquran.domain.HighlightWashWindow
import com.beautifulquran.domain.englishOwnedSpans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastForwardPolicyTest {

    private fun segs(count: Int, startAt: (Int) -> Long, endAt: (Int) -> Long): List<Segment> =
        List(count) { i -> Segment(position = i + 1, startMs = startAt(i), endMs = endAt(i)) }


    @Test
    fun `long ayah first skip goes to midpoint`() {
        val action = FastForwardPolicy.action(
            ayah = 5,
            positionMs = 0L,
            ayahCount = 20,
            midpointMs = 10_000L,
            midpointConsumedForAyah = 0,
        )
        assertEquals(FastForwardPolicy.Action.SeekToMidpoint(5, 10_000L), action)
        assertEquals(5, FastForwardPolicy.nextConsumedAyah(action))
    }

    @Test
    fun `second skip on same long ayah advances to next ayah even if position still early`() {
        // Regression: async seek leaves positionMs pre-midpoint; a second FF
        // must not re-issue the same midpoint seek forever.
        val action = FastForwardPolicy.action(
            ayah = 5,
            positionMs = 0L,
            ayahCount = 20,
            midpointMs = 10_000L,
            midpointConsumedForAyah = 5,
        )
        assertEquals(FastForwardPolicy.Action.SeekToAyah(6), action)
        assertEquals(0, FastForwardPolicy.nextConsumedAyah(action))
    }

    @Test
    fun `past midpoint goes to next ayah`() {
        val action = FastForwardPolicy.action(
            ayah = 5,
            positionMs = 12_000L,
            ayahCount = 20,
            midpointMs = 10_000L,
            midpointConsumedForAyah = 0,
        )
        assertEquals(FastForwardPolicy.Action.SeekToAyah(6), action)
    }

    @Test
    fun `short ayah has no midpoint and advances`() {
        val action = FastForwardPolicy.action(
            ayah = 2,
            positionMs = 0L,
            ayahCount = 7,
            midpointMs = null,
            midpointConsumedForAyah = 0,
        )
        assertEquals(FastForwardPolicy.Action.SeekToAyah(3), action)
    }

    @Test
    fun `last ayah past midpoint is none`() {
        val action = FastForwardPolicy.action(
            ayah = 7,
            positionMs = 50_000L,
            ayahCount = 7,
            midpointMs = 10_000L,
            midpointConsumedForAyah = 7,
        )
        assertEquals(FastForwardPolicy.Action.None, action)
    }

    @Test
    fun `within grace of midpoint treats as past midpoint`() {
        // position >= midpoint - grace → skip mid, go next
        val midpoint = 10_000L
        val action = FastForwardPolicy.action(
            ayah = 3,
            positionMs = midpoint - FastForwardPolicy.MIDPOINT_SEEK_GRACE_MS,
            ayahCount = 10,
            midpointMs = midpoint,
            midpointConsumedForAyah = 0,
        )
        assertEquals(FastForwardPolicy.Action.SeekToAyah(4), action)
    }

    @Test
    fun `new ayah after advance can mid-skip again`() {
        val first = FastForwardPolicy.action(
            ayah = 5,
            positionMs = 0L,
            ayahCount = 20,
            midpointMs = 8_000L,
            midpointConsumedForAyah = 0,
        )
        val consumed = FastForwardPolicy.nextConsumedAyah(first)
        val second = FastForwardPolicy.action(
            ayah = 5,
            positionMs = 0L,
            ayahCount = 20,
            midpointMs = 8_000L,
            midpointConsumedForAyah = consumed,
        )
        assertTrue(second is FastForwardPolicy.Action.SeekToAyah)
        val third = FastForwardPolicy.action(
            ayah = 6,
            positionMs = 0L,
            ayahCount = 20,
            midpointMs = 9_000L,
            midpointConsumedForAyah = FastForwardPolicy.nextConsumedAyah(second),
        )
        assertEquals(FastForwardPolicy.Action.SeekToMidpoint(6, 9_000L), third)
    }

    @Test
    fun `midpointMs is null for short ayahs`() {
        val segments = segs(10, startAt = { it * 1000L }, endAt = { it * 1000L + 900L })
        assertEquals(null, FastForwardPolicy.midpointMs(segments))
    }

    @Test
    fun `midpointMs picks first segment at or after time half`() {
        // 20 segs, 1s each → end 20_000, half 10_000 → first start >= 10_000 is index 10
        val segments = segs(20, startAt = { it * 1000L }, endAt = { it * 1000L + 1000L })
        assertEquals(10_000L, FastForwardPolicy.midpointMs(segments))
    }

    @Test
    fun `midpoint skip immediately fills every preceding word without adding glimmer`() {
        val segments = segs(40, { it * 1000L }, { it * 1000L + 1000L })
        val action = FastForwardPolicy.Action.SeekToMidpoint(5, FastForwardPolicy.midpointMs(segments)!!)
        val publication = WordInkPublication()
        publication.onPoll(ActiveWord(ayah = 5, wordPosition = 3, durationMs = 2_000, activation = 6))
        val seed = FastForwardPolicy.midpointInk(action, segments, activation = 7, reciterId = 1)!!
        publication.seed(seed, positionIntentId = 10)

        // No media acknowledgement, collector turn, or fade is needed for the skipped prefix.
        val shown = publication.activeWord.value!!
        assertEquals(21, shown.wordPosition)
        for (position in 1 until shown.wordPosition) {
            val ink = InkEngine.word(position, shown, isActiveAyah = true, dimmed = false)
            assertEquals(InkEngine.State.Recited, ink.state)
            assertFalse(ink.repeat)
            assertFalse(InkEngine.glinting(ink.state))
            // Even the word active before FF must discard its unfinished sweep now.
            val old = HighlightWash.transition(HighlightWashState(), true, false, 6,
                HighlightWashWindow(2, 5, 6, 2_000, 2_000))
            val completed = HighlightWash.transition(old, false,
                InkEngine.retainWordSweep(position, ink.state, shown), 0, null)
            assertNull(completed.window)
            assertEquals(1f, HighlightWash.progress(completed, null), 0f)
        }
        assertEquals(InkEngine.State.Active, InkEngine.wordState(21, shown, true, false))
        assertFalse(InkEngine.inTappedPrefix(21, shown))
        assertTrue(InkEngine.glinting(InkEngine.wordState(21, shown, true, false)))
        assertEquals(InkEngine.State.Upcoming, InkEngine.wordState(22, shown, true, false))
    }

    @Test
    fun `midpoint ink uses the chosen repeated occurrence and its actual successor`() {
        val segments = listOf(
            Segment(8, 1_000, 1_500),
            Segment(9, 1_500, 2_000),
            Segment(8, 10_000, 11_000),
            Segment(7, 11_000, 12_000),
        )
        val seed = FastForwardPolicy.midpointInk(
            FastForwardPolicy.Action.SeekToMidpoint(5, 10_000), segments, 7, 1)!!
        assertEquals(10_000L, seed.startMs)
        assertEquals(1_000L, seed.durationMs)
        assertEquals(7, seed.nextWordPosition)
        assertEquals(8, seed.tapStartPosition)
        assertEquals(7L, seed.playbackActivation)
        assertFalse(seed.isRepeat)
    }

    @Test
    fun `midpoint prefix survives buffering and clears on the next transport intent`() {
        val segments = segs(40, { it * 1000L }, { it * 1000L + 1000L })
        val seed = FastForwardPolicy.midpointInk(
            FastForwardPolicy.Action.SeekToMidpoint(5, 20_000), segments, 7, 1)!!
        val publication = WordInkPublication()
        publication.seed(seed, positionIntentId = 10)
        publication.onPoll(null)
        assertEquals(seed, streamWaitActiveWord(publication.activeWord.value, true))
        val heard = seed.copy(fromTap = false, tapStartPosition = null)
        publication.onPoll(heard)
        publication.onPoll(null)
        assertEquals(21, streamWaitActiveWord(publication.activeWord.value, true)?.tapStartPosition)
        publication.onPositionIntent(11)
        assertNull(publication.activeWord.value)
        publication.onPoll(heard.copy(activation = 8, playbackActivation = 8))
        assertNull(publication.activeWord.value?.tapStartPosition)
        assertNull(streamWaitActiveWord(publication.activeWord.value, true))
    }

    @Test
    fun `midpointSeek anticipates the seek's ink generation and position intent`() {
        val segments = segs(40, { it * 1000L }, { it * 1000L + 1000L })
        val packaged = FastForwardPolicy.midpointSeek(
            FastForwardPolicy.Action.SeekToMidpoint(5, 20_000), segments,
            inkId = 6, positionIntentId = 10, reciterId = 1)!!
        assertEquals(11L, packaged.positionIntentId)
        val seed = packaged.seed
        assertEquals(5, seed.ayah)
        assertEquals(21, seed.wordPosition)
        assertEquals(21, seed.tapStartPosition)
        assertEquals(7L, seed.activation)
        assertEquals(7L, seed.playbackActivation)
        assertEquals(1, seed.reciterId)
        assertTrue(seed.fromTap)
    }

    @Test
    fun `midpointSeek returns null without a matching segment`() {
        val segments = segs(40, { it * 1000L }, { it * 1000L + 1000L })
        assertNull(FastForwardPolicy.midpointSeek(
            FastForwardPolicy.Action.SeekToMidpoint(5, 20_001), segments, 6, 10, 1))
        assertNull(FastForwardPolicy.midpointSeek(
            FastForwardPolicy.Action.SeekToMidpoint(5, 20_000), emptyList(), 6, 10, 1))
    }

    @Test
    fun `packaged seed survives its own seek's intent and clears on the next`() {
        val segments = segs(40, { it * 1000L }, { it * 1000L + 1000L })
        val packaged = FastForwardPolicy.midpointSeek(
            FastForwardPolicy.Action.SeekToMidpoint(5, 20_000), segments,
            inkId = 6, positionIntentId = 10, reciterId = 1)!!
        val publication = WordInkPublication()
        publication.seed(packaged.seed, packaged.positionIntentId)
        // The seek's own intent lands on the packaged id: the prefix stays.
        publication.onPositionIntent(11)
        assertEquals(21, publication.activeWord.value?.tapStartPosition)
        // Any later transport intent is a new request: the seed lets go.
        publication.onPositionIntent(12)
        assertNull(publication.activeWord.value)
    }

    @Test
    fun `stale polls cannot release the packaged seed but the seek's generation can`() {
        val segments = segs(40, { it * 1000L }, { it * 1000L + 1000L })
        val packaged = FastForwardPolicy.midpointSeek(
            FastForwardPolicy.Action.SeekToMidpoint(5, 20_000), segments,
            inkId = 6, positionIntentId = 10, reciterId = 1)!!
        val publication = WordInkPublication()
        publication.seed(packaged.seed, packaged.positionIntentId)
        val heard = packaged.seed.copy(fromTap = false, tapStartPosition = null)
        // A pre-seek poll at the same word is stale: the seed stands.
        publication.onPoll(heard.copy(activation = 6, playbackActivation = 6))
        assertEquals(packaged.seed, publication.activeWord.value)
        // The seek's own generation acknowledges it and keeps the prefix.
        publication.onPoll(heard.copy(activation = 7, playbackActivation = 7))
        val shown = publication.activeWord.value!!
        assertFalse(shown.fromTap)
        assertEquals(21, shown.tapStartPosition)
    }

    @Test
    fun `midpoint ink keeps reordered English meanings in one completed prefix`() {
        val text = "Allah has set a seal upon their hearts"
        val alignment = EnglishWordAlignment.align(text,
            listOf("has set a seal", "Allah", "upon", "their hearts"))!!
        val spans = englishOwnedSpans(text.indices, alignment, text = text)
        val segments = segs(4, { it * 1000L }, { it * 1000L + 1000L })
        val seed = FastForwardPolicy.midpointInk(
            FastForwardPolicy.Action.SeekToMidpoint(5, 2_000), segments, 7, 1)!!
        val completed = spans.filter {
            InkEngine.wordState(it.position, seed, true, false) == InkEngine.State.Recited
        }.flatMap { it.range.toList() }
        assertTrue(completed.size >= text.indexOf("seal") + "seal".length)
        assertTrue(completed.size <= text.indexOf("upon"))
        assertEquals(text.indices.take(completed.size), completed)
    }

    @Test
    fun `past time half goes to next ayah even when word-index mid would be later`() {
        // Uneven pacing: early words short, later words long. Time half is ~10s;
        // word-index mid would land later. Past time half must advance.
        val segments = segs(
            20,
            startAt = { i -> if (i < 10) i * 500L else 10_000L + (i - 10) * 1000L },
            endAt = { i ->
                val start = if (i < 10) i * 500L else 10_000L + (i - 10) * 1000L
                if (i == 19) 20_000L else start + 500L
            },
        )
        val mid = FastForwardPolicy.midpointMs(segments)!!
        val action = FastForwardPolicy.action(
            ayah = 1,
            positionMs = mid + 1_000L,
            ayahCount = 10,
            midpointMs = mid,
            midpointConsumedForAyah = 0,
        )
        assertEquals(FastForwardPolicy.Action.SeekToAyah(2), action)
    }
}

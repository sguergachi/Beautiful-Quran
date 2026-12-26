package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.playback.NowPlaying
import com.beautifulquran.playback.PlaybackPositionEvents
import com.beautifulquran.playback.PlayerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderPollingTest {

    @Test
    fun `a verse's last word turns finished once, and stays that one word`() {
        val segments = listOf(Segment(position = 1, startMs = 0, endMs = 1_000))
        val timings = HighlightEngine.PreparedTimings.prepare(segments)
        val cache = ActiveWordPollCache()
        fun at(ms: Long): ActiveWord? {
            val lit = timings.activeInfo(ms)
            return cache.observed(ayah = 3, info = lit ?: timings.closingInfo(ms), positionMs = ms,
                segments = segments, voiceMs = 0, activation = 1, finished = lit == null)
        }
        val said = at(500)!!
        assertEquals(false, said.finished)
        val paused = at(1_000)!!
        assertEquals(said.copy(finished = true), paused)
        assertSame(paused, at(9_000))
    }

    @Test
    fun `resuming the same ayah restarts its polling flow`() {
        val nowPlaying = NowPlaying(surahId = 2, ayah = 5, reciterId = 7)
        val paused = PlayerUiState(nowPlaying = nowPlaying)
        val playing = paused.copy(isPlaying = true)

        val pausedIdentity = pollingIdentity(paused, loadedSurahId = 2) { it }
        val playingIdentity = pollingIdentity(playing, loadedSurahId = 2) { it }

        assertEquals(nowPlaying, pausedIdentity?.sampleKey)
        assertNotEquals(pausedIdentity, playingIdentity)
    }

    @Test
    fun `unrelated player state does not restart the polling flow`() {
        val playing = PlayerUiState(
            isPlaying = true,
            nowPlaying = NowPlaying(surahId = 2, ayah = 5, reciterId = 7),
        )

        assertEquals(
            pollingIdentity(playing, loadedSurahId = 2) { it },
            pollingIdentity(
                playing.copy(error = "ignored"),
                loadedSurahId = 2,
            ) { it },
        )
    }

    @Test
    fun `buffering speed and ink generation changes sample immediately`() {
        val state = PlayerUiState(isPlaying = true, nowPlaying = NowPlaying(2, 5, 7))
        for (next in listOf(state.copy(isBuffering = true), state.copy(speed = 1.5f),
            state.copy(positionEvents = PlaybackPositionEvents(inkId = 1)))) {
            assertNotEquals(pollingIdentity(state, 2) { it }, pollingIdentity(next, 2) { it })
        }
    }

    @Test
    fun `confirmed position event restarts the polling flow`() {
        val playing = PlayerUiState(
            isPlaying = true,
            nowPlaying = NowPlaying(surahId = 2, ayah = 5, reciterId = 7),
            positionEvents = PlaybackPositionEvents(clockId = 4L),
        )

        assertNotEquals(
            pollingIdentity(playing, loadedSurahId = 2) { it },
            pollingIdentity(
                playing.copy(positionEvents = PlaybackPositionEvents(clockId = 5L)),
                loadedSurahId = 2,
            ) { it },
        )
    }

    @Test
    fun `polling ignores playback from another loaded surah`() {
        val state = PlayerUiState(
            isPlaying = true,
            nowPlaying = NowPlaying(surahId = 18, ayah = 1, reciterId = 7),
        )

        assertNull(pollingIdentity(state, loadedSurahId = 2) { it })
    }

    @Test
    fun `active word poll reuses its snapshot until a real ink boundary`() {
        val timings = HighlightEngine.PreparedTimings.prepare(
            listOf(
                Segment(position = 1, startMs = 0, endMs = 1_000),
                Segment(position = 2, startMs = 1_000, endMs = 2_000),
            ),
        )
        val cache = ActiveWordPollCache()

        val first = cache.activeWord(ayah = 5, timings.activeInfo(100), activation = 7)
        assertSame(first, cache.activeWord(ayah = 5, timings.activeInfo(900), activation = 7))
        assertNotSame(first, cache.activeWord(ayah = 5, timings.activeInfo(1_100), activation = 7))
        assertNotSame(first, cache.activeWord(ayah = 5, timings.activeInfo(100), activation = 8))
    }

    @Test
    fun `opening wash runs from the voice to the next word`() {
        val timings = HighlightEngine.PreparedTimings.prepare(
            listOf(
                Segment(position = 1, startMs = 1_951, endMs = 4_790),
                Segment(position = 2, startMs = 4_790, endMs = 5_510),
            ),
        )
        val cache = ActiveWordPollCache()
        val info = timings.activeInfo(4_300)!!
        val first = cache.activeWord(ayah = 148, info = info, activation = 1, washStartMs = 4_283)
        assertEquals(4_283L, first!!.startMs)
        assertEquals(4_790L - 4_283L, first.durationMs)
        assertEquals(4_790L - 4_283L, first.spokenMs)
        assertSame(
            first,
            cache.activeWord(ayah = 148, info = timings.activeInfo(4_500), activation = 1, washStartMs = 4_283),
        )
    }

    @Test
    fun `observed word waits for the opening voice, then washes from it`() {
        val segments = listOf(
            Segment(position = 1, startMs = 1_000, endMs = 2_000),
            Segment(position = 2, startMs = 2_000, endMs = 3_000),
        )
        val timings = HighlightEngine.PreparedTimings.prepare(segments)
        val cache = ActiveWordPollCache()
        fun at(ms: Long) = cache.observed(
            ayah = 3, info = timings.activeInfo(ms), positionMs = ms,
            segments = segments, voiceMs = 1_400, activation = 1, reciterId = 9,
        )

        assertNull("no ink in the quiet before the voice", at(1_200))
        val opening = at(1_500)!!
        assertEquals(1_400L, opening.startMs)
        assertEquals(2_000L - 1_400L, opening.durationMs)
        assertEquals(9, opening.reciterId)
        assertEquals(2, opening.nextWordPosition)
        val second = at(2_500)!!
        assertEquals("later words keep their stored start", 2_000L, second.startMs)
    }
}

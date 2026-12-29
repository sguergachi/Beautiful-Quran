package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.playback.Hani214
import com.beautifulquran.playback.NowPlaying
import com.beautifulquran.playback.TarjiDetectorMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TarjiVersePulseTimingTest {
    // The pulse keeps its work per voice for the life of the process: a fresh voice each test.
    private val reciter = peer()
    private val ayah = Ayah(2, 14, "", "", words = listOf(Word(1, "مُسۡتَهۡزِءُونَ", "", "")))
    private val audio = Decoded(Hani214.pcm(), Hani214.HOP_SAMPLES, Hani214.HOP_MS)
    private var rows = mapOf(14 to listOf(Segment(1, 500, 2_200)))
    private var reads = 0
    private var decodes = 0
    private var originalMode = TarjiDetectorMode.Current

    @Before
    fun prepare() {
        originalMode = InkEngine.tarjiDetectorMode
        InkEngine.tarjiDetectorMode = TarjiDetectorMode.Recording
        InkEngine.tarjiMarkCandidates = true
    }

    @After
    fun restore() {
        InkEngine.clearTarjiTraces(ayah.surahId, ayah.number)
        InkEngine.tarjiDetectorMode = originalMode
        InkEngine.tarjiMarkCandidates = false
    }

    private fun peer() = Reciter(nextId.getAndIncrement(), "Hani_Rifai_192kbps", "Hani", "Murattal", true)
    private fun trace() = InkEngine.tarjiTrace(ayah.surahId, ayah.number, 1)
    private suspend fun compute(
        voice: Reciter = reciter,
        wanted: () -> Boolean = { true },
        decode: suspend () -> Decoded = { audio },
    ) = TarjiVersePulse.compute(ayah, voice, {
        reads++
        rows
    }, {
        decodes++
        decode()
    }, wanted)

    @Test
    fun `a verse is read, decoded and analysed once`() = runTest {
        assertEquals(TarjiVersePulse.Outcome.Done, compute())
        val line = trace().line
        assertNotNull(line)
        assertEquals(200f, trace().startMs, 0f)
        compute()
        assertSame(line, trace().line)
        assertEquals(1, reads)
        assertEquals(1, decodes)
    }

    @Test
    fun `the lab's lines are drawn only when asked for, from the verse already read`() = runTest {
        InkEngine.tarjiMarkCandidates = false
        assertEquals(TarjiVersePulse.Outcome.Done, compute())
        assertNull(trace().line)
        assertNotNull(TarjiVersePulse.light(NowPlaying(ayah.surahId, ayah.number, reciter.id)))
        InkEngine.tarjiMarkCandidates = true
        assertEquals(TarjiVersePulse.Outcome.Done, compute())
        assertNotNull(trace().line)
        assertEquals(1, decodes)
    }

    @Test
    fun `another voice without timings clears the drawn traces before returning failure`() = runTest {
        compute()
        assertNotNull(trace().line)
        rows = emptyMap()
        assertEquals(TarjiVersePulse.Outcome.Failed, compute(peer()))
        assertNull(trace().line)
        assertEquals(1, decodes)
    }

    @Test
    fun `a decode the reader stopped waiting for draws nothing`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var wanted = true
        val pending = async {
            compute(wanted = { wanted }) {
                started.complete(Unit)
                release.await()
                audio
            }
        }
        started.await()
        wanted = false
        release.complete(Unit)
        assertTrue(runCatching { pending.await() }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertNull(trace().line)
        assertEquals(0, TarjiVersePulse.working)
    }

    private companion object {
        val nextId = AtomicInteger(1_000)
    }
}

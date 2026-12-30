package com.beautifulquran.ui.reader

import com.beautifulquran.domain.WaslByVoice
import com.beautifulquran.playback.NowPlaying
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.RepeatRewind
import com.beautifulquran.domain.englishPresentationPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class EnglishPausesTest {
    /** 8 kHz voice-like tone with a quiet stretch (reverb level) between [quietFrom, quietTo) ms. */
    private fun pcm(totalMs: Int, quietFrom: Int, quietTo: Int): FloatArray = FloatArray(totalMs * 8) { i ->
        val ms = i / 8
        val level = if (ms in quietFrom until quietTo) 0.01f else 0.5f
        level * sin(i * 0.3f)
    }

    @Test
    fun `a breath inside a word is found from the audio`() {
        val found = EnglishPauses.detect(pcm(3000, 1200, 1600), 160, 20.0)
        assertEquals(1, found.size)
        assertEquals(1200.0, found[0].startMs.toDouble(), 40.0)
        assertEquals(1600.0, found[0].endMs.toDouble(), 40.0)
        // A dip shorter than a pause is speech.
        assertTrue(EnglishPauses.detect(pcm(3000, 1200, 1300), 160, 20.0).isEmpty())
    }

    // Word 1 is timed 0..1500 but the reciter stops at 1000: the timings never say so.
    private val segments = listOf(Segment(1, 0, 1500), Segment(2, 1500, 2500))
    private val pause = listOf(AudibleSilence(1000, 1500))

    private fun clock(lead: Float) = requireNotNull(EnglishScrollClock.of(intArrayOf(10, 10), intArrayOf(1, 2), { null },
        segments, 100f, pause, lead) { null })

    @Test
    fun `Scroll English lands as the voice stops and holds the whole pause`() {
        val held = clock(0f)
        assertEquals(1f, held.progress(0, 1000)!!, 0.01f)
        for (t in 1000L..1500L step 20) assertEquals(0f, held.progress(1, t)!!, 0f)
        assertTrue(held.progress(1, 1600)!! > 0f)
        // Without the heard pause the gloss was still moving at 1200.
        val blind = requireNotNull(EnglishScrollClock.of(intArrayOf(10, 10), intArrayOf(1, 2), { null },
            segments, 100f) { null })
        assertTrue(blind.progress(0, 1200)!! < 0.95f)
    }

    @Test
    fun `with a lead the next word still leaves with the voice`() {
        val lead = 200L
        val led = clock(lead.toFloat())
        // Ink time runs `lead` ahead of media time: it lands early ...
        assertEquals(1f, led.progress(0, 1000)!!, 0.01f)
        // ... but holds until the voice is back at media 1500 (ink 1700).
        for (t in 1000L..1500L + lead step 20) assertEquals(0f, led.progress(1, t)!!, 0f)
        assertTrue(led.progress(1, 1500 + lead + 60)!! > 0f)
        assertEquals(1f, led.progress(1, 2500)!!, 0.01f)
    }

    @Test
    fun `Mushaf reading clock holds a heard pause until the voice returns`() {
        val text = "aaaa bbbb cccc dddd"
        val alignment = requireNotNull(com.beautifulquran.domain.EnglishWordAlignment.align(text,
            listOf("aaaa", "bbbb", "cccc", "dddd"), emptyList()))
        val timed = listOf(Segment(1, 0, 1000), Segment(2, 1000, 2000), Segment(3, 2000, 3000), Segment(4, 3000, 4000))
        val plan = englishPresentationPlan(alignment, timed, silence = listOf(AudibleSilence(1600, 2000)),
            smoothMs = 100f, leadMs = 200f)
        val flow = plan.readingFlow ?: return
        val stop = flow.through(1600)
        for (t in 1600L..2200L step 20) assertEquals(stop, flow.through(t), 1e-4f)
        assertTrue(flow.through(2300) > stop)
    }

    @Test
    fun `pauses found after a verse starts still reach the words to come`() {
        val url = "test://late-${System.nanoTime()}"
        // Playback started before detection finished: Mushaf's set is locked empty.
        EnglishPauses.pin(1, 3, 7, 1L, url, positionMs = 500, voiceStartMs = 0)
        assertTrue(EnglishPauses.pinnedFor(3, 7).isEmpty())
        // Detection lands: only pauses after the next word (and the margin) are adopted, for Scroll.
        val field = EnglishPauses::class.java.getDeclaredField("ready").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val ready = field.get(EnglishPauses) as MutableMap<String, EnglishPauses.Loudness>
        // 20 ms hops of loud voice with deep quiet at 700–900 and 16760–17560 ms.
        val db = FloatArray(1000) { h -> if (h * 20 in 700 until 900 || h * 20 in 16760 until 17560) -30f else -3f }
        synchronized(ready) { ready[url] = EnglishPauses.Loudness(20.0, db) }
        EnglishPauses.pin(1, 3, 7, 1L, url, positionMs = 600, voiceStartMs = 0, nextWordMs = 1000)
        assertEquals(listOf(AudibleSilence(16760, 17560)), EnglishPauses.aheadFor(3, 7))
        assertTrue(EnglishPauses.pinnedFor(3, 7).isEmpty())
    }

    @Test
    fun `a marked stop is looked for where the next word is first said`() {
        val words = listOf("رَبِّنَاۗ", "وَمَا", "يَذَّكَّرُ").mapIndexed { i, w -> Word(i + 1, w, "", "") }
        val said = listOf(Segment(1, 0, 900), Segment(2, 900, 1500), Segment(1, 1500, 2400), Segment(2, 2400, 3000), Segment(3, 3000, 4000))
        assertEquals(listOf(900L), WaslByVoice.stopBoundaries(words, said))
        assertTrue(WaslByVoice.stopBoundaries(words, emptyList()).isEmpty())
    }

    @Test
    fun `a shallow breath before a jump back is found for the rewind only`() {
        // A −15 dB, 300 ms breath just before a jump at 9000 (word held from 7500),
        // and the same breath at 4000, nowhere near a jump.
        val db = FloatArray(600) { h ->
            val ms = h * 20
            if (ms in 8700 until 9000 || ms in 4000 until 4300) -15f else -3f
        }
        val loudness = EnglishPauses.Loudness(20.0, db)
        assertTrue(loudness.pauses.isEmpty())
        assertEquals(listOf(AudibleSilence(8700, 9000)), loudness.quietBeforeJump(RepeatRewind.Jump(7500, 9000, 9000)))
        // Never before the held word starts: from 8900 only 100 ms is left, too short.
        assertTrue(loudness.quietBeforeJump(RepeatRewind.Jump(8900, 9000, 9000)).isEmpty())
        // Pinned for the rewind, while English keeps the deep rule.
        val url = "test://rewind-${System.nanoTime()}"
        val field = EnglishPauses::class.java.getDeclaredField("ready").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val ready = field.get(EnglishPauses) as MutableMap<String, EnglishPauses.Loudness>
        synchronized(ready) { ready[url] = loudness }
        EnglishPauses.pin(1, 2, 9, 1L, url, positionMs = 0, voiceStartMs = 100, jumpsBack = listOf(RepeatRewind.Jump(7500, 9000, 9000)))
        val pinned = EnglishPauses.pinned.value!!
        assertTrue(pinned.ahead.isEmpty())
        assertEquals(listOf(AudibleSilence(8700, 9000)), pinned.rewindQuiet)
    }

    @Test
    fun `a quiet before a jump back is followed to where the voice returns`() {
        // Quiet 8700–9800 around a jump timed at 9000; another starting at 9500 is not before it.
        val db = FloatArray(800) { h ->
            val ms = h * 20
            if (ms in 8700 until 9800 || ms in 12500 until 12800) -15f else -3f
        }
        val loudness = EnglishPauses.Loudness(20.0, db)
        assertEquals(listOf(AudibleSilence(8700, 9800)), loudness.quietBeforeJump(RepeatRewind.Jump(7500, 9000, 9000)))
        assertTrue(loudness.quietBeforeJump(RepeatRewind.Jump(10500, 12000, 12000)).isEmpty())
    }

    @Test
    fun `a breath off the timed mark is found, a pause after the re-said word is not`() {
        fun quiet(jump: RepeatRewind.Jump, vararg spans: IntRange) = EnglishPauses.Loudness(
            20.0, FloatArray(1500) { h -> if (spans.any { h * 20 in it }) -25f else -3f },
        ).quietBeforeJump(jump)
        // The held word trails 400 ms past the mark, then 1.6 s of breath (Sudais 12:110's shape).
        val late = RepeatRewind.Jump(7500, 9000, 13000)
        assertEquals(listOf(AudibleSilence(9400, 11000)), quiet(late, 9400 until 11000))
        // The word said again, then a pause: no breath before it.
        assertTrue(quiet(RepeatRewind.Jump(7500, 9000, 11000), 9700 until 10900).isEmpty())
        // The repeat already begun inside the held word (Alafasy 78:40's shape).
        assertEquals(listOf(AudibleSilence(6000, 6600)), quiet(RepeatRewind.Jump(4000, 7500, 8300), 6000 until 6600))
        // A pause early in a long held word is not it.
        assertTrue(quiet(RepeatRewind.Jump(4000, 7500, 8300), 4400 until 5000).isEmpty())
        // A 140 ms word said again, then a stop (Hudhaify 3:114): not the breath before it.
        assertTrue(quiet(RepeatRewind.Jump(7500, 9000, 9140), 9260 until 9400)
            .none { RepeatRewind.atMark(7500, 9000, 9140, it.startMs..it.endMs) })
        // A silence longer than the usual reach is followed to its end.
        assertEquals(listOf(AudibleSilence(9000, 12400)), quiet(late, 9000 until 12400))
    }

    @Test
    fun `the quiet before a jump begins as the held word falls away`() {
        fun quiet(level: (Int) -> Float?) =
            EnglishPauses.Loudness(20.0, FloatArray(800) { h -> level(h * 20) ?: -3f }).quietBeforeJump(RepeatRewind.Jump(7500, 9500, 9500)).single()
        // As in Al-Afasy's 2:23: 120 ms of the word trailing off at -14 dB, then quiet to 9600.
        val trailing = quiet { if (it in 9080 until 9200) -14f else if (it in 9200 until 9600) -21f else null }
        assertEquals(AudibleSilence(9080, 9600), trailing)
        // A longer tail is still the word: only its last 150 ms count as quiet.
        val long = quiet { if (it in 8800 until 9200) -14f else if (it in 9200 until 9700) -21f else null }
        assertEquals(AudibleSilence(9050, 9700), long)
        // As in his 2:17: quiet at once.
        assertEquals(AudibleSilence(9200, 9600), quiet { if (it in 9200 until 9600) -21f else null })
        // A quiet that is mostly tail has nothing deeper to wait for: it starts where it did.
        assertEquals(
            AudibleSilence(9000, 9600),
            quiet { if (it in 9000 until 9400) -13f else if (it in 9400 until 9600) -40f else null },
        )
        // A late quiet does not slip out of the jump's reach.
        val late = quiet { if (it in 9760 until 9900) -14f else if (it in 9900 until 10300) -21f else null }
        assertEquals(AudibleSilence(9760, 10300), late)
    }

    @Test
    fun `a shallow quiet counts only next to a marked stop`() {
        // A −15 dB, 400 ms quiet around 53135 ms, and the same at an unmarked 25000 ms.
        val db = FloatArray(3000) { h ->
            val ms = h * 20
            if (ms in 53140 until 53540 || ms in 25000 until 25400) -15f else -3f
        }
        val loudness = EnglishPauses.Loudness(20.0, db)
        assertTrue(loudness.pauses.isEmpty())
        val marked = loudness.pausesWith(listOf(53135L))
        assertEquals(1, marked.size)
        assertEquals(53140.0, marked[0].startMs.toDouble(), 20.0)
        assertTrue(WaslByVoice.marksStop("رَبِّنَاۗ"))
        assertTrue(WaslByVoice.marksStop("مُتَشَٰبِهَٰتٞۖ"))
        assertTrue(!WaslByVoice.marksStop("رَبِّنَا"))
    }

    @Test
    fun `a word timed just before the silence does not take a sliver of ink`() {
        // 3:7: "wa ma" is timed from 53135 but the reciter is silent 53160..53560.
        val timed = listOf(Segment(1, 51875, 53135), Segment(2, 53135, 54135))
        val clock = requireNotNull(EnglishScrollClock.of(intArrayOf(8, 7), intArrayOf(1, 2), { null }, timed, 100f,
            listOf(AudibleSilence(53160, 53560)), 200f) { null })
        for (t in 53160L..53740L step 20) assertEquals(0f, clock.progress(1, t)!!, 0f)
        assertTrue(clock.progress(1, 53900)!! > 0.2f)
        assertEquals(1f, clock.progress(0, 53160)!!, 0.01f)
    }

    @Test
    fun `granule levels land pauses on the player's clock`() {
        // 44.1 kHz granules (13.06 ms) with a 400 ms quiet heard from 2000 ms;
        // the engine's origin (centre 0.8 granule, less a 1105-sample LAME trim).
        val hop = 576 * 1000.0 / 44_100
        val origin = 0.8 * hop - 1105 * 1000.0 / 44_100
        val db = FloatArray(400) { g ->
            val heard = origin + g * hop
            if (heard >= 2000 && heard < 2400) -60f else -10f
        }
        val loudness = EnglishPauses.analyze(com.beautifulquran.playback.QuietLevels.Levels(db, hop, origin))
        assertEquals(1, loudness.pauses.size)
        assertEquals(2000.0, loudness.pauses[0].startMs.toDouble(), hop)
        assertEquals(2400.0, loudness.pauses[0].endMs.toDouble(), hop)
        // A marked stop's window is found on the same clock.
        val shallow = FloatArray(400) { g ->
            val heard = origin + g * hop
            if (heard >= 3000 && heard < 3300) -16f else -3f
        }
        val marked = EnglishPauses.analyze(com.beautifulquran.playback.QuietLevels.Levels(shallow, hop, origin))
            .pausesWith(listOf(3290L))
        assertEquals(1, marked.size)
        assertEquals(3000.0, marked[0].startMs.toDouble(), hop)
    }

    @Test
    fun `pauses are asked for in the voice that is queued, whoever is chosen`() {
        val voices = listOf(
            Reciter(1, "Alafasy_128kbps", "Alafasy", "Murattal", true),
            Reciter(4, "Minshawy_Murattal_128kbps", "Minshawi", "Murattal", true),
        )
        val surah = Surah(2, "", "", "", "", 18)
        // Minshawi has just been chosen; Alafasy's file is still the one queued.
        val ui = ReaderUiState(content = SurahContent(surah, emptyList()), reciters = voices, currentReciter = voices[1])
        assertEquals(
            listOf(voices[0].audioUrl(2, 17), voices[0].audioUrl(2, 18)),
            englishPauseUrls(NowPlaying(2, 17, 1), ui),
        )
        // The same verse in his voice is another list, so the reader asks again.
        assertEquals(
            listOf(voices[1].audioUrl(2, 17), voices[1].audioUrl(2, 18)),
            englishPauseUrls(NowPlaying(2, 17, 4), ui),
        )
        // Played before the reciters load: nothing to ask for yet, then the files.
        assertTrue(englishPauseUrls(NowPlaying(2, 17, 4), ReaderUiState()).isEmpty())
    }
}

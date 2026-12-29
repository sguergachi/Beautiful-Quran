package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.domain.EnglishAlignment
import com.beautifulquran.domain.EnglishPhrase
import com.beautifulquran.domain.EnglishReadingFlow
import com.beautifulquran.domain.EnglishReadingWindow
import com.beautifulquran.domain.EnglishWashWindow
import com.beautifulquran.domain.EnglishWordSpan
import com.beautifulquran.domain.EnglishWordAlignment
import com.beautifulquran.domain.englishPauseCheckpoints
import com.beautifulquran.domain.englishPhrasePlan
import com.beautifulquran.domain.englishPresentationPlan
import com.beautifulquran.domain.englishRepeatSpans
import com.beautifulquran.domain.englishWashThrough
import com.beautifulquran.domain.englishWordExposure
import org.junit.Assert.*
import org.junit.Test

class EnglishReadingFlowTest {
    private fun aligned(vararg owners: Int): EnglishAlignment {
        val spans = owners.mapIndexed { i, owner ->
            EnglishWordSpan(i.toFloat() / owners.size, (i + 1f) / owners.size, owner)
        }
        return EnglishAlignment(FloatArray(owners.max()), spans,
            spans.map { EnglishPhrase(it.from, it.to, it.position) })
    }

    @Test
    fun `connected speech keeps one positive rate across ordinary Arabic band boundaries`() {
        val plan = englishPresentationPlan(aligned(1, 2, 3),
            listOf(Segment(1, 0, 200), Segment(2, 200, 1600), Segment(3, 1600, 2400)))
        assertNotNull(plan.readingFlow)
        for (at in listOf(100L, 190L, 200L, 500L, 1590L, 1600L, 2000L)) {
            assertEquals(10f / 2400, englishWashThrough(plan, at + 10)!! - englishWashThrough(plan, at)!!, .000001f)
        }
        assertEquals(800L, plan.windows.getValue(1).endMs)
        assertEquals(1600L, plan.windows.getValue(2).endMs)
        assertEquals(1f, englishWashThrough(plan, 2400)!!, 0f)
        // Punctuation can make a printed token cross an owner partition.
        assertEquals(EnglishWashWindow(600, 1200), englishWordExposure(plan, .25f, .5f))
    }

    @Test
    fun `swallowed owners contribute speech rather than fake pauses`() {
        val plan = englishPresentationPlan(aligned(1, 4),
            (1..4).map { Segment(it, (it - 1) * 1000L, it * 1000L) })
        assertEquals(.375f, englishWashThrough(plan, 1500)!!, .000001f)
        assertEquals(.625f, englishWashThrough(plan, 2500)!!, .000001f)
    }

    @Test
    fun `quiet strictly inside an inversion freezes its fractional edge without snapping`() {
        val alignment = aligned(2, 1, 3).copy(phrases = listOf(EnglishPhrase(0f, 2f / 3, 1, 2),
            EnglishPhrase(2f / 3, 1f, 3)))
        val plan = englishPresentationPlan(alignment,
            listOf(Segment(1, 0, 500), Segment(2, 500, 1500), Segment(3, 1500, 2000)),
            silence = listOf(AudibleSilence(600, 1100)))
        val held = englishWashThrough(plan, 600)!!
        assertEquals(.4f, held, .000001f)
        for (at in listOf(600L, 700L, 1000L, 1100L)) assertEquals(held, englishWashThrough(plan, at)!!, 0f)
        assertEquals(10f / 1500, englishWashThrough(plan, 1110)!! - held, .000001f)
        val clock = plan.readingFlow!!.clock
        assertEquals(600L, clock.mediaAt(held))
        assertEquals(1100L, clock.mediaAt(held, afterGap = true))
    }

    @Test
    fun `all source overlaps union once and clipped overlapping quiet subtracts once`() {
        val plan = englishPresentationPlan(aligned(1, 2, 3),
            listOf(Segment(1, 100, 800), Segment(2, 600, 1500), Segment(3, 1500, 2000)),
            200, listOf(AudibleSilence(-100, 300), AudibleSilence(500, 800), AudibleSilence(700, 1000),
                AudibleSilence(1800, 3000)))
        val clock = plan.readingFlow!!.clock
        assertEquals(listOf(300L..500L, 1000L..1800L), clock.spoken)
        // 200 of 1000 audible ms in, but the quiet after word 1 is a checkpoint: its English end.
        assertEquals(listOf(500L to 1f / 3), plan.readingFlow!!.pace!!.checkpoints)
        assertEquals(1f / 3, englishWashThrough(plan, 900)!!, .000001f)
        assertEquals(1f, englishWashThrough(plan, 1900)!!, 0f)
    }

    @Test
    fun `voice gate inverse and fragment follow share the same reading edge`() {
        val plan = englishPresentationPlan(aligned(1, 2),
            listOf(Segment(1, 0, 400), Segment(2, 400, 1000)), 200)
        assertEquals(0f, englishWashThrough(plan, 199)!!, 0f)
        assertEquals(.5f, englishWashThrough(plan, 600)!!, .000001f)
        assertEquals(600L, plan.windows.getValue(1).endMs)
        for (span in plan.spans) {
            val window = plan.windows.getValue(span.position)
            for (at in listOf(window.startMs, (window.startMs + window.endMs) / 2, window.endMs)) {
                val rendered = span.from + (span.to - span.from) * window.progress(at)
                assertEquals(englishWashThrough(plan, at)!!, rendered, .000001f)
            }
        }
    }

    @Test
    fun `a repeat reads only the forward speech and holds while it is re-said`() {
        val repeat = aligned(1, 2, 3)
        // 1, 2, then 1 and 2 again, then 3: the English first pass holds through the repeat.
        val timings = listOf(1, 2, 1, 2, 3).mapIndexed { i, owner -> Segment(owner, i * 1000L, (i + 1) * 1000L) }
        val plan = englishPresentationPlan(repeat, timings)
        assertNotNull("a repeat no longer drops the steady clock", plan.readingFlow)
        assertNull(plan.readingFlowFallback)
        val reached = englishWashThrough(plan, 2000)!!
        assertEquals("the first pass reaches owner 2's English before the repeat", 2f / 3, reached, .02f)
        for (at in listOf(2200L, 3000L, 3800L)) assertEquals(reached, englishWashThrough(plan, at)!!, .0001f)
        assertTrue(englishWashThrough(plan, 4500)!! > reached)
        assertEquals(1f, englishWashThrough(plan, 5000)!!, 0f)
        assertEquals(listOf(2000L..4000L), englishRepeatSpans(timings))
        // The repeat is where forward speech stops, so it is a checkpoint: the first pass has
        // owner 2 fully inked before the repeat tints it (the tint never lands on bare paper).
        assertEquals(listOf(2000L to 2f / 3), plan.readingFlow!!.pace!!.checkpoints)
    }

    @Test
    fun `a pause is a checkpoint where the English meets the word the reciter stopped on`() {
        // Word 2 is said at length, then a pause: the steady clock alone would stand at
        // 80% of the reading (2000 of 2500 audible ms), past word 2's English end at 2/3.
        val timings = listOf(Segment(1, 0, 400), Segment(2, 400, 2000), Segment(3, 2500, 3000))
        val plan = englishPresentationPlan(aligned(1, 2, 3), timings)
        assertEquals(listOf(2000L to 2f / 3), plan.readingFlow!!.pace!!.checkpoints)
        for (at in listOf(2000L, 2200L, 2500L)) assertEquals(2f / 3, englishWashThrough(plan, at)!!, .0001f)
        assertTrue(englishWashThrough(plan, 1000)!! < 2f / 3)
        assertTrue(englishWashThrough(plan, 2600)!! > 2f / 3)
        assertEquals(1f, englishWashThrough(plan, 3000)!!, 0f)
        // A pause inside a contiguous row finds the word it ends, not the next onset.
        assertEquals(listOf(1900L to 2f / 3), englishPauseCheckpoints(aligned(1, 2, 3).presentationSpans,
            listOf(Segment(1, 0, 400), Segment(2, 400, 2500), Segment(3, 2500, 3000)), listOf(0L..1900L, 2400L..3000L)))
    }

    @Test
    fun `a brisk checkpoint does not veto the word finishes after it`() {
        // Words 1-2 are said in 330 ms before a pause, so meeting word 2's end takes a
        // 4.4x catch-up: kept (checkpoints allow fivefold). Word 4's finish bends only the
        // reading after it, and judged on the whole curve that fourfold catch-up rejected it.
        val words = (0 until 5).map { EnglishWordSpan(it / 5f, (it + 1) / 5f, it + 1) }
        val alignment = EnglishAlignment(FloatArray(5), words, words.map { EnglishPhrase(it.from, it.to, it.position) },
            timingWords = listOf(words[3]))
        val timings = listOf(Segment(1, 0, 165), Segment(2, 165, 330), Segment(3, 1000, 1890),
            Segment(4, 1890, 2780), Segment(5, 2780, 3670))
        val pace = englishPresentationPlan(alignment, timings).readingFlow!!.pace!!
        assertEquals(listOf(330L to .4f), pace.checkpoints)
        assertTrue(pace.velocityBounds.second > 4.0)
        assertEquals(listOf(4), pace.finishes.map { it.word.position })
    }

    @Test
    fun `a pause at a marked stop checkpoints the marked word even when the next is timed early`() {
        // Alafasy 4:143: the timings start the word after his waqf 131 ms before the silence.
        val timings = listOf(Segment(1, 0, 400), Segment(2, 400, 2000), Segment(3, 2000, 3500))
        val silence = listOf(AudibleSilence(2130, 2500))
        val heard = listOf(0L..2130L, 2500L..3500L)
        val phrases = aligned(1, 2, 3).presentationSpans
        assertEquals("unmarked, the early onset reads as the word paused on (none here: it ends the verse)",
            emptyList<Pair<Long, Float>>(), englishPauseCheckpoints(phrases, timings, heard))
        assertEquals(listOf(2130L to 2f / 3), englishPauseCheckpoints(phrases, timings, heard, setOf(2)))
        val plan = englishPresentationPlan(aligned(1, 2, 3), timings, silence = silence, stopWords = setOf(2))
        for (at in listOf(2130L, 2300L, 2500L)) assertEquals(2f / 3, englishWashThrough(plan, at)!!, .0001f)
        // A marked word far from the pause does not claim it.
        assertEquals(emptyList<Pair<Long, Float>>(), englishPauseCheckpoints(phrases,
            listOf(Segment(1, 0, 400), Segment(2, 400, 2000), Segment(3, 2000, 5000)),
            listOf(0L..4000L, 4400L..5000L), setOf(1)))
    }

    @Test
    fun `source overlap fallbacks retain their original clocks`() {
        val overlap = aligned(1, 2, 3).copy(phrases = listOf(EnglishPhrase(0f, .6f, 1, 2), EnglishPhrase(.6f, 1f, 2)))
        val forward = listOf(Segment(1, 0, 400), Segment(2, 400, 800), Segment(3, 800, 1200))
        assertEquals(englishPhrasePlan(overlap, forward).windows, englishPresentationPlan(overlap, forward).windows)
        assertEquals("source_overlap", englishPresentationPlan(overlap, forward).readingFlowFallback)
    }

    @Test
    fun `zero audible time has an explicit fallback and never installs a zero duration reading clock`() {
        val plan = englishPresentationPlan(aligned(1, 2),
            listOf(Segment(1, 0, 400), Segment(2, 400, 1000)), silence = listOf(AudibleSilence(0, 1000)))
        assertNull(plan.readingFlow)
        assertEquals("zero_audible_time", plan.readingFlowFallback)
        assertEquals(.5f, plan.windows.getValue(1).progress(200), 0f)
    }

    @Test
    fun `real Hani pause inside a contiguous timing row freezes the shared plan`() {
        val row = javaClass.getResourceAsStream("/english-glorification-owners.tsv")!!.bufferedReader()
            .use { it.readLines().first { row -> row.startsWith("64:1\t") } }.split('\t')
        val alignment = EnglishWordAlignment.align(row[1], row[2].split('|'), row[4].split('|'))!!
        val starts = listOf(1020, 2140, 3150, 3450, 3660, 5090, 5750, 5950, 6770, 7150, 8060, 8590,
            9730, 10370, 10870, 11570, 12890, 14625)
        val segments = starts.zipWithNext().mapIndexed { i, (start, end) -> Segment(i + 1, start.toLong(), end.toLong()) }
        val plan = englishPresentationPlan(alignment, segments, 1020, listOf(AudibleSilence(9442, 9813)))
        val held = englishWashThrough(plan, 9442)!!
        // The pause is a checkpoint: word 12's English end is pinned to the pause's start
        // (it was a literal finish at the same place); word 10 keeps its literal finish.
        assertEquals(listOf(10), plan.readingFlow!!.pace!!.finishes.map { it.word.position })
        assertEquals(9442L, plan.readingFlow!!.pace!!.checkpoints.single().first)
        for (at in 9442L..9813L step 17) assertEquals(held, englishWashThrough(plan, at)!!, .000001f)
        assertEquals(held, englishWashThrough(plan, 9813)!!, .000001f)
        assertTrue(englishWashThrough(plan, 9814)!! > held)
        assertEquals(9442L, plan.readingFlow!!.mediaAt(held))
        assertEquals(9813L, plan.readingFlow!!.mediaAt(held, afterGap = true))
    }

    @Test
    fun `non binary pause ratios choose earliest finish and latest start through projection`() {
        for ((before, resume, end) in listOf(Triple(30647L, 33107L, 53017L), Triple(52524L, 53848L, 83843L))) {
            val clock = EnglishWashWindow(0, end, listOf(0L..before, resume..end))
            val held = clock.progress(before)
            assertEquals(before, clock.mediaAt(held))
            assertEquals(resume, clock.mediaAt(held, afterGap = true))
            val projected = EnglishReadingWindow(EnglishReadingFlow(clock), .1f, .9f)
            val local = projected.progress(before)
            assertEquals(before, projected.mediaAt(local, afterGap = false))
            assertEquals(resume, projected.mediaAt(local, afterGap = true))
        }
        val random = kotlin.random.Random(878)
        repeat(10000) {
            val before = random.nextLong(1, 200000)
            val resume = before + random.nextLong(1, 200000)
            val end = resume + random.nextLong(1, 200000)
            val clock = EnglishWashWindow(0, end, listOf(0L..before, resume..end))
            val held = clock.progress(before)
            assertEquals(before, clock.mediaAt(held))
            assertEquals(resume, clock.mediaAt(held, afterGap = true))
        }
    }

    @Test
    fun `a gate past a reading window retains finite completed progress`() {
        val plan = englishPresentationPlan(aligned(1, 2, 3),
            listOf(Segment(1, 0, 200), Segment(2, 200, 1600), Segment(3, 1600, 2400)))
        val first = plan.windows.getValue(1)
        assertEquals(1f, first.progress(1000, 1000), 0f)
        assertEquals(800L, first.mediaAt(.5f, voiceStartMs = 1000))
    }

    @Test
    fun `rounded inverse endpoint near quiet never gates the fractional runtime edge`() {
        val spans = listOf(EnglishWordSpan(0f, .39999f, 1), EnglishWordSpan(.39999f, 1f, 2))
        val alignment = EnglishAlignment(FloatArray(2), spans,
            spans.map { EnglishPhrase(it.from, it.to, it.position) })
        val plan = englishPresentationPlan(alignment, listOf(Segment(1, 0, 500), Segment(2, 500, 2000)),
            silence = listOf(AudibleSilence(600, 1100)))
        assertEquals(1100L, plan.windows.getValue(2).startMs)
        for (at in listOf(600L, 800L, 1099L, 1100L)) {
            assertEquals(.4f, englishWashThrough(plan, at)!!, .0000001f)
        }
    }
}

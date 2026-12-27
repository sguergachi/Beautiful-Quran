package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.BasmalahWash
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.domain.OutputLatency
import com.beautifulquran.ui.reader.InkEngine.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InkEngineTest {

    @Test
    fun `a read word releases from its flip frame and an unread one never does`() {
        // Without the paper ink a read word turning unread owns its fade, so
        // the verse's dimming a frame later cannot drop it to the floor and
        // throw it back to full ink (the flash on back in Royal Green).
        val read = InkCoverRelease(wasRead = true)
        assertTrue(read.releasing(upcoming = true)) // decided in the flip frame itself
        read.commit(upcoming = true, read = false)
        assertTrue(read.releasing(upcoming = true)) // and held while it waits
        read.commit(upcoming = false, read = true)
        assertFalse(read.releasing(upcoming = false)) // reading it again ends the release

        val ahead = InkCoverRelease(wasRead = false)
        assertFalse(ahead.releasing(upcoming = true))
        ahead.commit(upcoming = true, read = false)
        assertFalse(ahead.releasing(upcoming = true))
    }

    @Test
    fun `a word waiting at the floor in a reciting verse stays unlit through a seek`() {
        // Back mid-verse empties the active word for a moment and the stream
        // wait dims the verse. Words ahead of the voice were never above the
        // floor, so they must not take the recess cover from full ink: that
        // lit the whole verse for a second before it dissolved.
        val ahead = WordLitMemory()
        ahead.update(State.Upcoming, verseHasActiveWord = true)
        ahead.update(State.Upcoming, verseHasActiveWord = false)
        assertFalse(ahead.lit)

        // A word that was read is lit, and stays lit while the active word is
        // empty, so it dissolves from its ink instead of snapping to the floor.
        val read = WordLitMemory()
        read.update(State.Upcoming, verseHasActiveWord = true)
        read.update(State.Recited, verseHasActiveWord = true)
        read.update(State.Upcoming, verseHasActiveWord = false)
        assertTrue(read.lit)

        // Once the verse is reciting again, a reset word waits at the floor.
        read.update(State.Upcoming, verseHasActiveWord = true)
        assertFalse(read.lit)

        // The page at rest shows full ink: it is lit until playback gives it a floor.
        val rest = WordLitMemory()
        rest.update(State.Plain, verseHasActiveWord = false)
        rest.update(State.Upcoming, verseHasActiveWord = false)
        assertTrue(rest.lit)
    }

    @Test
    fun `turning off visual holds cannot disable an acoustic hold`() {
        val original = InkEngine.tuning
        try {
            InkEngine.tuning = original.copy(tajweedPacing = false, holdMadd = false, holdWaqf = false)
            assertNull(InkEngine.pacing("ٱلضَّآلِّينَ", active(9, 5000), isAyahFinal = true))
            assertTrue(InkEngine.tarjiEligible("ٱلضَّآلِّينَ", isAyahFinal = true))
            assertFalse(InkEngine.tarjiEligible("وَلَا", isAyahFinal = false))
            assertFalse(InkEngine.tarjiEligible("يَقُولُ", isAyahFinal = false))
        } finally {
            InkEngine.tuning = original
        }
    }

    @Test
    fun `paper handoff fades outgoing shaped ink without exposing future verses`() {
        val upcomingCover = 0.73f

        assertEquals(
            0f,
            shapedWordCoverAlpha(State.Upcoming, 0f, upcomingCover, softHandoff = true),
            0f,
        )
        assertEquals(
            0.4f,
            shapedWordCoverAlpha(State.Upcoming, 0.4f, upcomingCover, softHandoff = true),
            0f,
        )
        assertEquals(
            upcomingCover,
            shapedWordCoverAlpha(State.Upcoming, 0f, upcomingCover, softHandoff = false),
            0f,
        )
        assertEquals(
            0f,
            shapedWordCoverAlpha(State.Active, 0.4f, upcomingCover, softHandoff = true),
            0f,
        )
    }

    @Test
    fun `a verse at rest recedes on the recess clock, not the floor`() {
        val upcomingCover = 0.73f

        // Play pressed while this verse is showing full ink: its cover starts
        // with the recess (so the ink fades over the chrome's 520 ms) instead
        // of jumping to the Upcoming floor on the first frame.
        assertEquals(
            0f,
            shapedWordCoverAlpha(
                State.Upcoming, 0f, upcomingCover,
                softHandoff = true, keepUnreadFloor = false,
            ),
            0f,
        )
        assertEquals(
            0.3f,
            shapedWordCoverAlpha(
                State.Upcoming, 0.3f, upcomingCover,
                softHandoff = true, keepUnreadFloor = false,
            ),
            0f,
        )

        // The verse leaving the mic keeps the floor under ink it never read,
        // and a verse that mounts during playback keeps it from frame one.
        assertEquals(
            upcomingCover,
            shapedWordCoverAlpha(
                State.Upcoming, 0.1f, upcomingCover,
                softHandoff = true, keepUnreadFloor = true,
            ),
            0f,
        )
        assertEquals(
            upcomingCover,
            shapedWordCoverAlpha(
                State.Upcoming, 0.1f, upcomingCover,
                softHandoff = false, keepUnreadFloor = true,
            ),
            0f,
        )
    }

    @Test
    fun `every verse ink fade ships on the chrome recess clock`() {
        val tuning = InkEngine.Tuning()
        assertEquals(InkEngine.CHROME_RECEDE_MS, tuning.inkFadeMs)
        assertEquals(InkEngine.CHROME_RECEDE_MS, tuning.ayahMarkFadeMs)
        assertEquals(InkEngine.CHROME_RECEDE_MS, tuning.recessMs)
    }

    @Test
    fun `a finished verse is read through its pause, with nothing still live`() {
        // The reciter closed the verse by re-saying words 3 and 4.
        val closing = active(4, isRepeat = true, highWater = 4, repeatStart = 3)
        val words = 1..4
        assertEquals(InkEngine.State.Active, InkEngine.wordState(4, closing, isActiveAyah = true, dimmed = false))
        assertEquals(listOf(3, 4), words.filter { InkEngine.inRepeatChain(it, closing) })

        val finished = closing.copy(finished = true)
        for (position in words) {
            assertEquals(InkEngine.State.Recited, InkEngine.wordState(position, finished, isActiveAyah = true, dimmed = false))
            assertFalse(InkEngine.inRepeatChain(position, finished))
        }
    }

    private fun active(
        wordPosition: Int,
        durationMs: Long = 600,
        isRepeat: Boolean = false,
        highWater: Int = wordPosition,
        repeatStart: Int = wordPosition,
    ) = ActiveWord(
        ayah = 1,
        wordPosition = wordPosition,
        durationMs = durationMs,
        isRepeat = isRepeat,
        highWater = highWater,
        repeatStart = repeatStart,
    )

    private fun states(count: Int, activeWord: ActiveWord?): List<State> =
        (1..count).map {
            InkEngine.wordState(it, activeWord, isActiveAyah = true, dimmed = false)
        }

    @Test
    fun `sweep entry lifecycle arms only for a new active generation`() {
        assertEquals(
            SweepEntryAction.Arm,
            sweepEntryAction(
                wasActive = false,
                previousActivation = 0L,
                active = true,
                activation = 0L,
                hasSweep = true,
            ),
        )
        assertEquals(
            SweepEntryAction.Keep,
            sweepEntryAction(
                wasActive = true,
                previousActivation = 4L,
                active = true,
                activation = 4L,
                hasSweep = true,
            ),
        )
        assertEquals(
            SweepEntryAction.Arm,
            sweepEntryAction(
                wasActive = true,
                previousActivation = 4L,
                active = true,
                activation = 5L,
                hasSweep = true,
            ),
        )
    }

    @Test
    fun `sweep entry lifecycle clears outside a runnable active word`() {
        assertEquals(
            SweepEntryAction.Clear,
            sweepEntryAction(
                wasActive = true,
                previousActivation = 4L,
                active = false,
                activation = 4L,
                hasSweep = true,
            ),
        )
        assertEquals(
            SweepEntryAction.Clear,
            sweepEntryAction(
                wasActive = false,
                previousActivation = 0L,
                active = true,
                activation = 0L,
                hasSweep = false,
            ),
        )
    }

    @Test
    fun `pending sweep entry masks the completed animatable before reset`() {
        // Arm always masks — including re-Arm with the same activation keys.
        assertEquals(
            0f,
            displayedSweepProgress(
                entryAction = SweepEntryAction.Arm,
                applied = true,
                progress = 1f,
            ),
            0f,
        )
        // Keep before the reset effect applied still masks the idle 1f.
        assertEquals(
            0f,
            displayedSweepProgress(
                entryAction = SweepEntryAction.Keep,
                applied = false,
                progress = 1f,
            ),
            0f,
        )
        // Live wash after apply.
        assertEquals(
            0.4f,
            displayedSweepProgress(
                entryAction = SweepEntryAction.Keep,
                applied = true,
                progress = 0.4f,
            ),
            0f,
        )
        // Recited residual / clear never mask.
        assertEquals(
            1f,
            displayedSweepProgress(
                entryAction = SweepEntryAction.Clear,
                applied = true,
                progress = 1f,
            ),
            0f,
        )
        // Legacy bool overload.
        assertEquals(0f, displayedSweepProgress(entryPending = true, progress = 1f), 0f)
        assertEquals(0.4f, displayedSweepProgress(entryPending = false, progress = 0.4f), 0f)
    }

    @Test
    fun `re-arm after recited with same activation still masks full ink`() {
        // Same (active=true, activation=N) keys as the first pass — the old
        // remember() MutableState stayed false and flashed full → unread.
        val reentry = sweepEntryAction(
            wasActive = false,
            previousActivation = 1L,
            active = true,
            activation = 1L,
            hasSweep = true,
        )
        assertEquals(SweepEntryAction.Arm, reentry)
        assertEquals(
            0f,
            displayedSweepProgress(reentry, applied = true, progress = 1f),
            0f,
        )
    }

    @Test
    fun `residual only rewinds an idle full-ink animatable not a mid-wash`() {
        // Unapplied arm still sitting at the idle ceiling → start residual at 0.
        assertEquals(0f, residualSweepAnchor(applied = false, currentProgress = 1f), 0f)
        // Wash already advanced: never snap back to unread (prior-word flash).
        assertEquals(0.35f, residualSweepAnchor(applied = false, currentProgress = 0.35f), 0f)
        assertEquals(0.9f, residualSweepAnchor(applied = false, currentProgress = 0.9f), 0f)
        // Applied residual always continues from the live value.
        assertEquals(1f, residualSweepAnchor(applied = true, currentProgress = 1f), 0f)
        assertEquals(0.5f, residualSweepAnchor(applied = true, currentProgress = 0.5f), 0f)
    }

    @Test
    fun `reveal start stays latched through Active to Recited residual`() {
        val waslEdge = 0.22f
        assertEquals(
            waslEdge,
            effectiveRevealStart(
                active = true,
                finishResidual = false,
                revealStart = waslEdge,
                latchedRevealStart = 0f,
            ),
            0f,
        )
        // Handoff: caller passes 0 for non-active words; residual keeps the edge.
        assertEquals(
            waslEdge,
            effectiveRevealStart(
                active = false,
                finishResidual = true,
                revealStart = 0f,
                latchedRevealStart = waslEdge,
            ),
            0f,
        )
        // Seek / recess clears the edge.
        assertEquals(
            0f,
            effectiveRevealStart(
                active = false,
                finishResidual = false,
                revealStart = 0f,
                latchedRevealStart = waslEdge,
            ),
            0f,
        )
    }

    @Test
    fun `latched reveal start prevents wasl prefix unread flash on residual`() {
        val start = 0.2f
        // Mid residual raw progress after handoff — without the latch this
        // would display as 0.1 (rewound); with it the edge holds continuity.
        assertEquals(
            continuedSweepProgress(progress = 0.1f, start = start),
            continuedSweepProgress(
                progress = 0.1f,
                start = effectiveRevealStart(
                    active = false,
                    finishResidual = true,
                    revealStart = 0f,
                    latchedRevealStart = start,
                ),
            ),
            0f,
        )
        assertTrue(
            continuedSweepProgress(progress = 0.1f, start = start) >
                continuedSweepProgress(progress = 0.1f, start = 0f),
        )
    }

    @Test
    fun `wasl handoff continues from a supplied prefix edge`() {
        val prefix = 1f / 7f
        val mainFeather = 1.6f
        val start = waslContinuationStart(prefix, mainFeather)

        assertEquals(waslHeadTravel(prefix) / (1f + mainFeather), start, 1e-4f)
        assertEquals(start, continuedSweepProgress(progress = 0f, start = start), 0f)
        assertEquals(
            start + 0.5f * (1f - start),
            continuedSweepProgress(progress = 0.5f, start = start),
            0f,
        )
        assertEquals(1f, continuedSweepProgress(progress = 1f, start = start), 0f)
    }

    @Test
    fun `wasl wash maps the freed tail onto a short main-wash segment`() {
        val prefix = 1f / 7f
        val mainFeather = 1.6f
        val end = waslContinuationStart(prefix, mainFeather)
        // Window 0→1 only advances the main wash to the handoff edge — not a
        // full 0→1 wipe — so the soft edge has time to breathe.
        assertTrue(end < 0.35f)
        assertEquals(0f, waslWashProgress(windowProgress = 0f, endProgress = end), 0f)
        assertEquals(end * 0.5f, waslWashProgress(windowProgress = 0.5f, endProgress = end), 1e-4f)
        assertEquals(end, waslWashProgress(windowProgress = 1f, endProgress = end), 0f)
        // Head travel is one glyph plus a soft lead under main geometry.
        assertTrue(waslHeadTravel(prefix) > prefix)
        assertEquals(0.5f + 0.55f, waslHeadTravel(0.5f), 0f)
    }

    @Test
    fun `unfinished wasl bloom keeps the same edge across handoff`() {
        val fullEnd = waslContinuationStart(prefixFraction = 0.25f, mainFeather = 1.6f)
        val partialWindow = 0.35f
        val carried = waslWashProgress(partialWindow, fullEnd)

        assertTrue(carried in 0f..fullEnd)
        assertEquals(carried, continuedSweepProgress(progress = 0f, start = carried), 0f)
    }

    @Test
    fun `ordinary and sought words start their sweep at zero`() {
        assertEquals(0.4f, continuedSweepProgress(progress = 0.4f, start = 0f), 0f)
    }

    // --- wordState ---

    @Test
    fun `idle ayah words are plain, recessed ayah words are upcoming`() {
        assertEquals(
            State.Plain,
            InkEngine.wordState(1, activeWord = null, isActiveAyah = false, dimmed = false),
        )
        assertEquals(
            State.Upcoming,
            InkEngine.wordState(1, activeWord = null, isActiveAyah = false, dimmed = true),
        )
    }

    @Test
    fun `basmalah preface ink follows active and recess`() {
        assertEquals(State.Plain, InkEngine.prefaceState(isActive = false, dimmed = false))
        assertEquals(State.Active, InkEngine.prefaceState(isActive = true, dimmed = false))
        // The stream wait lets the preface waive its license to full ink: the
        // whole page — calligraphy included — waits under Upcoming paper.
        assertEquals(State.Upcoming, InkEngine.prefaceState(isActive = true, dimmed = true))
        assertEquals(State.Upcoming, InkEngine.prefaceState(isActive = false, dimmed = true))
    }

    @Test
    fun `calligraphy wash prefers the lead-in word timings`() {
        // Alafasy's 001001.mp3: nothing before the voice at 60 ms, settled as
        // the closing madd ends at 5870 — not at a fraction of the file.
        val segments = listOf(
            Segment(1, 60, 610),
            Segment(2, 610, 1439),
            Segment(3, 1439, 2532),
            Segment(4, 2532, 5870),
        )
        assertEquals(
            0f,
            InkEngine.prefaceWashProgress(positionMs = 40, durationMs = 7000, segments = segments),
            1e-4f,
        )
        // Mid-closer: inside ٱلرَّحِيمِ's band of the artwork, not near the
        // middle of the file (which the ramp would give at 3 s of 7 s).
        val closer = InkEngine.prefaceWashProgress(
            positionMs = 3000,
            durationMs = 7000,
            segments = segments,
        )
        assertTrue(closer >= BasmalahWash.WORD_END_PROGRESS[2])
        assertTrue(closer < 1f)
        // The closing word settles with the clip, not with its own mark: late
        // ink is better than ink that finishes mid-madd.
        assertTrue(
            InkEngine.prefaceWashProgress(positionMs = 5870, durationMs = 6031, segments = segments) < 1f,
        )
        assertEquals(
            1f,
            InkEngine.prefaceWashProgress(positionMs = 6031, durationMs = 6031, segments = segments),
            1e-4f,
        )
        // Unmappable timings fall back to the clip ramp.
        assertEquals(
            InkEngine.prefaceRampProgress(positionMs = 3000, durationMs = 7000),
            InkEngine.prefaceWashProgress(
                positionMs = 3000,
                durationMs = 7000,
                segments = segments.dropLast(1),
            ),
            1e-4f,
        )
    }

    @Test
    fun `calligraphy wash falls back to the lead-in playback clock`() {
        assertEquals(0f, InkEngine.prefaceWashProgress(positionMs = 0, durationMs = 5000), 1e-4f)
        assertEquals(0f, InkEngine.prefaceWashProgress(positionMs = 100, durationMs = 0), 1e-4f)
        val settleAt = (5000 * InkEngine.PREFACE_WASH_SETTLE_FRACTION).toLong()
        assertEquals(
            0.5f,
            InkEngine.prefaceWashProgress(positionMs = settleAt / 2, durationMs = 5000),
            1e-3f,
        )
        assertEquals(1f, InkEngine.prefaceWashProgress(positionMs = settleAt, durationMs = 5000), 1e-4f)
        assertEquals(1f, InkEngine.prefaceWashProgress(positionMs = 5000, durationMs = 5000), 1e-4f)
        // Settles before the clip ends so the feathered edge can finish.
        assertEquals(1f, InkEngine.prefaceWashProgress(positionMs = settleAt + 1, durationMs = 5000), 1e-4f)
        assertTrue(settleAt < 5000)
    }

    @Test
    fun `active ayah with no lit word rests every word at upcoming`() {
        // E.g. during the basmalah lead before the first word's segment.
        assertEquals(
            List(4) { State.Upcoming },
            states(4, activeWord = null),
        )
    }

    @Test
    fun `words split around the active word`() {
        assertEquals(
            listOf(State.Recited, State.Recited, State.Active, State.Upcoming),
            states(4, active(wordPosition = 3)),
        )
    }

    @Test
    fun `high-water keeps already-recited words lit during a repeat`() {
        // Reciter reached word 4, then jumped back to word 2: words 3 and 4
        // were already recited this pass, so they hold full ink.
        assertEquals(
            listOf(State.Recited, State.Active, State.Recited, State.Recited, State.Upcoming),
            states(5, active(wordPosition = 2, isRepeat = true, highWater = 4, repeatStart = 2)),
        )
    }

    // --- inRepeatChain ---

    @Test
    fun `no chain while not repeating`() {
        assertFalse(InkEngine.inRepeatChain(2, active(wordPosition = 3)))
        assertFalse(InkEngine.inRepeatChain(2, activeWord = null))
    }

    @Test
    fun `chain spans repeat start through the re-recited word`() {
        val repeating = active(wordPosition = 3, isRepeat = true, highWater = 4, repeatStart = 2)
        assertFalse(InkEngine.inRepeatChain(1, repeating))
        assertTrue(InkEngine.inRepeatChain(2, repeating))
        assertTrue(InkEngine.inRepeatChain(3, repeating))
        assertFalse(InkEngine.inRepeatChain(4, repeating))
    }

    @Test
    fun `chain releases once playback advances past the high water`() {
        // Chain complete: the reciter moved on to new words, isRepeat is false.
        val moved = active(wordPosition = 5, highWater = 5)
        for (position in 1..5) {
            assertFalse(InkEngine.inRepeatChain(position, moved))
        }
    }

    // --- word ---

    @Test
    fun `word bundles state and repeat membership`() {
        val repeating = active(wordPosition = 2, isRepeat = true, highWater = 4, repeatStart = 2)
        val word = InkEngine.word(2, repeating, isActiveAyah = true, dimmed = false)
        assertEquals(State.Active, word.state)
        assertTrue(word.repeat)
    }

    @Test
    fun `inactive ayah words never wear the repeat wash`() {
        // An ayah is inactive when it does not own the reciting word — the
        // caller passes activeWord = null for it.
        val word = InkEngine.word(2, activeWord = null, isActiveAyah = false, dimmed = true)
        assertEquals(State.Upcoming, word.state)
        assertFalse(word.repeat)
    }

    @Test
    fun `the ayah that owns the active word keeps it lit through the fade lead`() {
        // The fade-led focus bit moves to the next ayah FADE_LEAD_MS before the
        // audio boundary — during a waqf, while the closing word is still held.
        // The owning ayah's words must follow the audio (activeWord), not the
        // focus bit, or the sustained letter drops out of its paced hold early.
        val holding = active(wordPosition = 3, highWater = 3)
        assertEquals(
            listOf(State.Recited, State.Recited, State.Active),
            (1..3).map { InkEngine.wordState(it, holding, isActiveAyah = false, dimmed = true) },
        )
        // And a repeat chain keeps its orange through the same lead.
        val repeating = active(wordPosition = 2, isRepeat = true, highWater = 4, repeatStart = 2)
        assertTrue(InkEngine.word(2, repeating, isActiveAyah = false, dimmed = true).repeat)
    }

    // --- sweepMs ---

    @Test
    fun `sweep follows the word duration corrected for speed`() = withHighlightLead(0) {
        assertEquals(600, InkEngine.sweepMs(active(1, durationMs = 600), playbackSpeed = 1f))
        assertEquals(300, InkEngine.sweepMs(active(1, durationMs = 600), playbackSpeed = 2f))
        assertEquals(1200, InkEngine.sweepMs(active(1, durationMs = 600), playbackSpeed = 0.5f))
    }

    @Test
    fun `a short word blooms at the reciter's letter pace, not the word's`() {
        // 3:8 Alafasy: بَعۡدَ 579 ms, إِذۡ 503 ms, هَدَيۡتَنَا 1208 ms — an even
        // ~200-250 ms a letter, yet إِذۡ inked each letter 2.4x faster.
        assertEquals(754, InkEngine.tempoSweepMs(503, "إِذۡ", paced = false))
        // Three or more voiced letters: the word's own pace already reads even.
        assertEquals(579, InkEngine.tempoSweepMs(579, "بَعۡدَ", paced = false))
        assertEquals(1208, InkEngine.tempoSweepMs(1208, "هَدَيۡتَنَا", paced = false))
        // Paced holds are laid out in voiced time; they keep the plain sweep.
        assertEquals(503, InkEngine.tempoSweepMs(503, "إِذۡ", paced = true))
        assertNull(InkEngine.tempoSweepMs(null, "إِذۡ", paced = false))
        assertEquals(503, InkEngine.tempoSweepMs(503, null, paced = false))
        // Never past the ceiling, and at most MAX_TEMPO_STRETCH.
        assertEquals(InkEngine.tuning.maxSweepMs,
            InkEngine.tempoSweepMs(InkEngine.tuning.maxSweepMs - 10, "إِذۡ", paced = false))
        val original = InkEngine.tuning
        try {
            InkEngine.tuning = original.copy(tempoSweepLetters = 6f)
            assertEquals(1006, InkEngine.tempoSweepMs(503, "إِذۡ", paced = false))
            InkEngine.tuning = original.copy(tempoSweepLetters = 0f)
            assertEquals(503, InkEngine.tempoSweepMs(503, "إِذۡ", paced = false))
        } finally {
            InkEngine.tuning = original
        }
    }

    @Test
    fun `a short word borrows its bloom from the word before, not past its own end`() = withHighlightLead(0) {
        // 3:8 Alafasy: بَعۡدَ (579 ms) hands to إِذۡ (503 ms). The tempo floor
        // asks 754 ms for إِذۡ; up to 35 % of بَعۡدَ is lent instead of trailing.
        val lead = requireNotNull(InkEngine.shortWordLead(
            activeSweepMs = 579, activePaced = false, activeRepeat = false,
            nextArabic = "إِذۡ", nextSweepMs = 503, nextPaced = false, connected = false,
        ))
        assertEquals(202, lead.borrowMs)
        assertEquals(202f / 705f, lead.share, 1e-5f)
        assertEquals(InkEngine.sweepEasing.transform(lead.share), lead.reach, 1e-6f)
        assertEquals(0f, lead.at(0f), 0f)
        assertEquals(lead.reach, lead.at(1f), 1e-6f)
        // بَعۡدَ finishes early; إِذۡ, led in, ends with its voice (no trailing).
        assertEquals(377, InkEngine.visualSweepMs(579, "بَعۡدَ", false, ledIn = false, lending = lead))
        assertEquals(503, InkEngine.visualSweepMs(503, "إِذۡ", false, ledIn = true, lending = null))
        // Nothing to borrow from: the trailing tempo floor remains the fallback.
        assertEquals(754, InkEngine.visualSweepMs(503, "إِذۡ", false, ledIn = false, lending = null))
        // A long predecessor lends exactly what the floor asks.
        assertEquals(251, InkEngine.shortWordLead(1500, false, false, "إِذۡ", 503, false, false)?.borrowMs)
    }

    @Test
    fun `a tap-started chain still carries into the next word`() {
        // Hani 3:8 played from رَبَّنَا: the tapped word keeps the tap's pinned
        // activation (WordTapInk.resolve); لَا arrives with the media's own.
        val tapped = ActiveWordEntry(index = 0, activation = 7L, generation = 12L)
        val next = ActiveWord(ayah = 8, wordPosition = 2, durationMs = 320,
            activation = 12L, playbackActivation = 12L, tapStartPosition = 1)
        assertTrue(carriedFromPrevious(tapped, activeIndex = 1, activation = 12L, word = next))
        // A seek is a new media generation: start clean.
        assertFalse(carriedFromPrevious(tapped, 1, 13L,
            next.copy(activation = 13L, playbackActivation = 13L)))
        // Without a tap chain, only the shared activation counts.
        assertFalse(carriedFromPrevious(tapped, 1, 12L, next.copy(tapStartPosition = null)))
        // Not adjacent.
        assertFalse(carriedFromPrevious(tapped, 2, 12L, next))
        // Ordinary playback: same activation.
        assertTrue(carriedFromPrevious(ActiveWordEntry(0, 12L, generation = 12L), 1, 12L,
            next.copy(tapStartPosition = null)))
    }

    @Test
    fun `no lead where the voice or another carry already owns the timing`() {
        fun lead(activePaced: Boolean = false, repeat: Boolean = false, next: String = "إِذۡ",
                 nextPaced: Boolean = false, connected: Boolean = false, active: Int = 579) =
            InkEngine.shortWordLead(active, activePaced, repeat, next, 503, nextPaced, connected)
        assertNull(lead(activePaced = true))
        assertNull(lead(repeat = true))
        assertNull(lead(nextPaced = true))
        assertNull(lead(connected = true))
        assertNull(lead(next = "هَدَيۡتَنَا")) // not short
        assertNull(lead(active = 100)) // 35 % of 100 ms is below MIN_LEAD_MS
        assertNull(InkEngine.shortWordLead(579, false, false, "إِذۡ", null, false, false))
    }

    @Test
    fun `sweep clamps to the tuned floor and ceiling`() {
        val floor = InkEngine.minSweepFloorMs()
        assertEquals(
            floor,
            InkEngine.sweepMs(
                active(1, durationMs = floor.toLong()),
                playbackSpeed = 1f,
            ),
        )
        assertEquals(
            500,
            InkEngine.sweepMs(active(1, durationMs = 500), playbackSpeed = 1f),
        )
        assertEquals(
            InkEngine.tuning.maxSweepMs,
            InkEngine.sweepMs(active(1, durationMs = 60_000).copy(nextWordPosition = 2), playbackSpeed = 1f),
        )
    }

    @Test
    fun `a verse's last word is inked for as long as it is held`() {
        val closer = active(1, durationMs = 11_000)
        assertEquals(11_000, InkEngine.sweepMs(closer, playbackSpeed = 1f))
        assertEquals(22_000, InkEngine.sweepMs(closer, playbackSpeed = .5f))
        assertEquals(11_000, InkEngine.tempoSweepMs(11_000, "إِذۡ", paced = false))
        val shipped = InkEngine.tuning
        try {
            InkEngine.tuning = shipped.copy(waqfByVoice = false)
            assertEquals(shipped.maxSweepMs, InkEngine.sweepMs(closer, playbackSpeed = 1f))
        } finally {
            InkEngine.tuning = shipped
        }
    }

    @Test
    fun `short hold is scaled up to the min sweep floor`() {
        // Short holds (and first-word timing with almost no remaining Active
        // time) still get a visible wash. Renderers finish residual progress
        // after handoff instead of snapping to full ink. Floor includes the
        // highlight lead so early-started short words breathe longer.
        val floor = InkEngine.minSweepFloorMs()
        assertEquals(floor, InkEngine.sweepMs(active(1, durationMs = 80), playbackSpeed = 1f))
        assertEquals(floor, InkEngine.sweepMs(active(1, durationMs = 80), playbackSpeed = 2f))
        assertEquals(floor, InkEngine.sweepMs(active(1, durationMs = 10), playbackSpeed = 1f))
        assertEquals(floor, InkEngine.sweepMs(active(1, durationMs = 0), playbackSpeed = 1f))
    }

    @Test
    fun `repeat dwell never inherits the visual sweep floor`() {
        assertEquals(80, InkEngine.repeatDwellMs(active(1, durationMs = 80), 1f))
        assertEquals(40, InkEngine.repeatDwellMs(active(1, durationMs = 80), 2f))
        assertNull(InkEngine.repeatDwellMs(active(1, durationMs = 0), 1f))
        assertNull(InkEngine.repeatDwellMs(activeWord = null, playbackSpeed = 1f))
    }

    @Test
    fun `highlight lead raises the short-hold sweep floor`() {
        val savedLead = InkEngine.highlightLeadMs
        try {
            // As shipped: 260 ms of its own and the 240 ms lead.
            assertEquals(500, InkEngine.minSweepFloorMs())
            InkEngine.highlightLeadMs = 0
            assertEquals(
                InkEngine.tuning.minSweepMs,
                InkEngine.minSweepFloorMs(),
            )
            InkEngine.highlightLeadMs = 114
            assertEquals(
                InkEngine.tuning.minSweepMs + 114,
                InkEngine.minSweepFloorMs(),
            )
            assertEquals(
                InkEngine.minSweepFloorMs(),
                InkEngine.sweepMs(active(1, durationMs = 80), playbackSpeed = 1f),
            )
        } finally {
            InkEngine.highlightLeadMs = savedLead
        }
    }

    @Test
    fun `shuraym repeated la begins on the voiced boundary`() {
        // Fixed-transcript Arabic XLSR places the two spoken "لا" starts at
        // 12,485 and 31,714 ms. The preceding words must end there; otherwise
        // the repeat chain visibly remains a word behind despite correct
        // topology.
        val segments = listOf(
            Segment(position = 20, startMs = 11_900, endMs = 12_485),
            Segment(position = 21, startMs = 12_485, endMs = 12_760),
            Segment(position = 22, startMs = 12_760, endMs = 13_780),
            Segment(position = 20, startMs = 31_140, endMs = 31_714),
            Segment(position = 21, startMs = 31_714, endMs = 31_980),
            Segment(position = 22, startMs = 31_980, endMs = 32_980),
        )

        fun activeAt(mediaPositionMs: Long) = HighlightEngine.activeWord(
            segments,
            OutputLatency.highlightMs(
                mediaPositionMs = mediaPositionMs,
                latencyMs = 0,
                leadMs = InkEngine.DEFAULT_HIGHLIGHT_LEAD_MS.toLong(),
                leadNotBeforeMs = 380,
            ),
        )

        assertEquals(21, activeAt(12_485))
        assertEquals(22, activeAt(12_766))
        assertEquals(21, activeAt(31_714))
        assertEquals(22, activeAt(31_994))
    }

    @Test
    fun `no active word means no sweep`() {
        assertNull(InkEngine.sweepMs(activeWord = null, playbackSpeed = 1f))
    }

    // --- glinting ---

    @Test
    fun `every active word wears the fresh-ink glint, replays included`() {
        // Tap-to-play / seek / loop restart must never skip the reveal — full
        // ink already on the page is not a substitute for the wash motion — so
        // being Active is the whole gate. A repeat glints over its orange wash
        // on the same terms.
        assertTrue(InkEngine.glinting(State.Active))
        // Resting states never glint.
        assertFalse(InkEngine.glinting(State.Plain))
        assertFalse(InkEngine.glinting(State.Upcoming))
        assertFalse(InkEngine.glinting(State.Recited))
    }

    @Test
    fun `ink stops being wet when the voice stops`() {
        // A pause leaves the word Active — the highlight has nowhere else to
        // go — so without the voice's half of the gate the sheen of ink laid
        // "a moment ago" stood on a paused page indefinitely, one gold word
        // among cream ones.
        assertFalse(InkEngine.glinting(State.Active, wetInk = false))
        // And it comes back wet when the pen does.
        assertTrue(InkEngine.glinting(State.Active, wetInk = true))
        // A silent page cannot make a resting word glint either.
        assertFalse(InkEngine.glinting(State.Recited, wetInk = false))
        assertFalse(InkEngine.glinting(State.Upcoming, wetInk = false))
    }

    @Test
    fun `glint brightness scales sheen and crest without changing the pulse`() {
        val pulse = InkEngine.glintResonance(true, tremolo = 0.7f, tremoloGain = 0.8f)
        for (peak in listOf(0f, pulse.peak)) {
            val normal = InkEngine.glintColorAlpha(0.2f, peak, 1f)
            assertEquals(normal * 0.5f, InkEngine.glintColorAlpha(0.2f, peak, 0.5f), 0.0001f)
            assertEquals(normal * 2f, InkEngine.glintColorAlpha(0.2f, peak, 2f), 0.0001f)
            assertEquals(0f, InkEngine.glintColorAlpha(0.2f, peak, 0f), 0f)
        }
        assertEquals(1f, InkEngine.glintColorAlpha(0.88f, 1f, 2f), 0f)
        assertEquals(0f, InkEngine.glintColorAlpha(0.88f, 1f, -1f), 0f)
    }

    @Test
    fun `one hundred percent brightness preserves shipped glint alphas`() {
        for (base in listOf(0f, 0.3f, 0.78f, 0.88f)) {
            for (peak in listOf(0f, 0.5f, 1f)) {
                val shipped = (base * (1f + InkEngine.GLINT_RESONANCE_PEAK_BOOST * peak)).coerceIn(0f, 1f)
                assertEquals(shipped, InkEngine.glintColorAlpha(base, peak, 1f), 0f)
            }
        }
    }

    @Test
    fun `glint resonance is idle when not holding or disabled`() {
        assertEquals(InkEngine.GlintResonance.Idle, InkEngine.glintResonance(holding = false))
        assertEquals(
            InkEngine.GlintResonance.Idle,
            InkEngine.glintResonance(
                holding = true,
                tremolo = 1f,
                tremoloGain = 1f,
                depth = 0.4f,
                enabled = false,
            ),
        )
        assertEquals(
            InkEngine.GlintResonance.Idle,
            InkEngine.glintResonance(
                holding = true,
                tremolo = 1f,
                tremoloGain = 1f,
                depth = 0f,
            ),
        )
    }

    @Test
    fun `glint resonance follows one signed vocal envelope cycle`() {
        // Positive is the audible swell, negative the trough. The old abs()
        // mapping made both bright and therefore flickered at twice the voice.
        fun at(tremolo: Float, gain: Float = 1f, depth: Float = 1f) = InkEngine.glintResonance(
            holding = true,
            tremolo = tremolo,
            tremoloGain = gain,
            depth = depth,
        )
        val up = at(1f)
        val mid = at(0f)
        val down = at(-1f)
        assertEquals(1f, up.peak, 1e-4f)
        assertEquals(1f, up.light, 1e-4f) // vocal crest: the light lifts
        assertEquals(0f, mid.peak, 1e-4f)
        assertEquals(0f, mid.light, 1e-4f) // mean level: the ordinary sheen
        assertEquals(0f, down.peak, 1e-4f)
        assertEquals(-1f, down.light, 1e-4f) // vocal trough: it lowers
        // The light follows the voice's own curve — odd, monotonic, and with
        // no flat spot or step that would sharpen a swell into a beat.
        assertEquals(-at(0.6f).light, at(-0.6f).light, 1e-5f)
        val sweep = (-15..15).map { at(it / 10f).light }
        assertTrue(sweep.zipWithNext().all { (a, b) -> a <= b })
        assertTrue(sweep.zipWithNext().all { (a, b) -> b - a < 0.15f })
        // Depth scales the whole swing.
        assertEquals(0.4f, at(1f, depth = 0.4f).peak, 1e-4f)
        assertEquals(0.4f, at(1f, depth = 0.4f).light, 1e-4f)
        assertEquals(-0.4f, at(-1f, depth = 0.4f).light, 1e-4f)
        // The detector's gain still reports strength, but the light is fully
        // the voice's well before its one-second swell completes.
        assertEquals(0.5f, at(1f, gain = 0.5f).peak, 1e-4f)
        assertEquals(1f, at(1f, gain = 0.5f).light, 1e-4f)
        assertEquals(0.4f, at(1f, gain = 0.1f).light, 1e-4f)
        // An over-range crest eases into the top instead of flattening.
        assertEquals(1f, at(1.5f).light, 1e-4f)
        assertEquals(-1f, at(-1.5f).light, 1e-4f)
        // The mapping alone never animates: the frame loop owns the light.
        assertEquals(0f, up.glow, 0f)
    }

    @Test
    fun `glint resonance shows no tell before the voice reverberates`() {
        assertEquals(
            InkEngine.GlintResonance.Idle,
            InkEngine.glintResonance(
                holding = true,
                tremolo = 1f,
                tremoloGain = 0f,
                depth = 1f,
            ),
        )
    }

    @Test
    fun `same-word repeat masks retained clock until reveal begins`() {
        val action = repeatWashAction(
            wasRepeat = false,
            previousActivation = 4L,
            repeat = true,
            activation = 4L,
        )
        assertEquals(RepeatWashAction.Reveal, action)
        assertEquals(
            0f,
            displayedSweepProgress(
                entryPending = action == RepeatWashAction.Reveal,
                progress = 1f,
            ),
            0f,
        )
    }

    @Test
    fun `repeat wash holds on chain advance and restarts on seek`() {
        // Active handoff drops activation to 0 — must be Hold so the residual
        // 0→1 wash is not cancelled/restarted (audio-bound residual law).
        assertEquals(
            RepeatWashAction.Hold,
            repeatWashAction(
                wasRepeat = true,
                previousActivation = 4L,
                repeat = true,
                activation = 0L,
            ),
        )
        assertEquals(
            RepeatWashAction.Reveal,
            repeatWashAction(
                wasRepeat = true,
                previousActivation = 4L,
                repeat = true,
                activation = 5L,
            ),
        )
    }

    @Test
    fun `leaving the chain releases after a completed hold`() {
        assertEquals(
            RepeatWashAction.Release,
            repeatWashAction(
                wasRepeat = true,
                previousActivation = 0L,
                repeat = false,
                activation = 0L,
            ),
        )
    }

    @Test
    fun `repeat wash follows live dwell and falls back only without a clock`() {
        assertEquals(450, repeatWashDurationMs(activeSweepMs = null, fallbackMs = 450))
        assertEquals(140, repeatWashDurationMs(activeSweepMs = 140, fallbackMs = 450))
        assertEquals(1_800, repeatWashDurationMs(activeSweepMs = 1_800, fallbackMs = 450))
    }

    @Test
    fun `seek history is complete while the spoken repeat member reveals`() {
        assertEquals(RepeatWashEntryMode.Complete, repeatWashEntryMode(active = false))
        assertEquals(RepeatWashEntryMode.Reveal, repeatWashEntryMode(active = true))
    }

    @Test
    fun `shuraym repeat dwell stays on every spoken boundary`() {
        // Shuraym 7:146 repeated positions 1–18. The old 450 ms floor added
        // 670 ms of queue debt by position 17, leaving its orange wash on
        // screen after position 18 was already being recited.
        val starts = listOf(
            19_920L, 20_620L, 20_900L, 21_760L, 22_420L, 23_640L,
            23_800L, 24_360L, 24_960L, 25_540L, 26_200L, 26_620L,
            27_060L, 27_760L, 28_040L, 28_660L, 29_580L, 30_140L,
        )
        var queuedStart = starts.first()
        var oldFlooredStart = starts.first()
        for (index in 0 until starts.lastIndex) {
            assertEquals("position ${index + 1}", starts[index], queuedStart)
            val dwellMs = (starts[index + 1] - starts[index]).toInt()
            val liveDwellMs = InkEngine.repeatDwellMs(active(1, durationMs = dwellMs.toLong()), 1f)
            queuedStart += repeatWashDurationMs(liveDwellMs, fallbackMs = 450)
            oldFlooredStart += maxOf(dwellMs, 450)
        }
        assertEquals(starts.last(), queuedStart)
        assertEquals(30_810L, oldFlooredStart)
        assertEquals(670L, oldFlooredStart - starts.last())
    }

    @Test
    fun `initial glint keeps its identity and recedes behind a same-word repeat`() {
        val identity = GlintIdentity(repeat = false)
        assertFalse(identity.update(glinting = true, repeat = false))
        assertFalse(identity.update(glinting = true, repeat = true))
        assertTrue(identity.replacedByRepeat)
        assertEquals(1f, glintCarryAlpha(identity.replacedByRepeat, 0f), 0f)
        assertEquals(0.5f, glintCarryAlpha(identity.replacedByRepeat, 0.5f), 1e-4f)
        assertEquals(0f, glintCarryAlpha(identity.replacedByRepeat, 1f), 0f)

        identity.update(glinting = false, repeat = false)
        assertTrue(identity.replacedByRepeat)
        assertEquals(0f, glintCarryAlpha(identity.replacedByRepeat, 1f), 0f)
        assertTrue(identity.update(glinting = true, repeat = true))
        assertFalse(identity.replacedByRepeat)
        assertEquals(1f, glintCarryAlpha(identity.replacedByRepeat, 1f), 0f)
    }

    // --- inkAlpha ---

    @Test
    fun `only upcoming ink is faint`() {
        assertEquals(InkEngine.tuning.upcomingAlpha, State.Upcoming.inkAlpha(), 0f)
        assertEquals(1f, State.Plain.inkAlpha(), 0f)
        assertEquals(1f, State.Active.inkAlpha(), 0f)
        assertEquals(1f, State.Recited.inkAlpha(), 0f)
    }
}

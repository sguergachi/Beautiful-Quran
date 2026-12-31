package com.beautifulquran.ui.reader

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.TajweedPacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperInkMotionTest {
    private fun motion(
        state: InkEngine.State,
        progress: State<Float>,
        prefix: WaslPrefix? = null,
        previous: InkMotion? = null,
        wet: Float = 1f,
        anticipateNextWord: Boolean = true,
    ) = InkMotion(
        ink = InkEngine.Word(state, false), lyricInk = mutableStateOf(1f),
        sweep = LetterSweep(progress, mutableStateOf(null), mutableStateOf(null)),
        repeatWash = RepeatWash(mutableStateOf(0f), mutableStateOf(0f), mutableStateOf(null)),
        glintAlpha = mutableStateOf(0f), glintIsRepeat = false,
        glintReplacedByRepeat = false, waslPrefix = prefix,
        voice = VoiceLight.Still,
        paperWet = mutableStateOf(wet), previous = previous,
        anticipateNextWord = anticipateNextWord,
    )

    @Test fun englishUpcomingWordWaitsEvenAsItsPredecessorFinishes() {
        val clock = mutableStateOf(0f)
        val before = motion(InkEngine.State.Active, clock)
        val next = motion(InkEngine.State.Upcoming, mutableStateOf(0f), previous = before,
            anticipateNextWord = false)
        val arabicNext = motion(InkEngine.State.Upcoming, mutableStateOf(0f), previous = before)
        val style = PaperInkStyle(Color.Black, Color.Red)
        for (progress in listOf(.5f, .9f, .99f, 1f)) {
            clock.value = progress
            assertEquals(-1f, next.paperInkFrame(style).progress, 0f)
            assertFalse(next.paperInkLive)
            assertEquals(progress - 1f, arabicNext.paperInkFrame(style).progress, 0f)
        }
        val active = motion(InkEngine.State.Active, clock, anticipateNextWord = false)
        clock.value = .05f
        assertEquals(.05f, active.paperInkFrame(style).progress, 0f)
        assertEquals(InkEngine.tuning.paperInkLeadFade, active.paperInkFrame(style).leadFade, 0f)
    }

    @Test fun connectedOpeningContinuesTheSameWetLetterEdgeAcrossHandoff() {
        val style = PaperInkStyle(Color.Black, Color.Red)
        // The reported 64:12 pair, plus short and wrapped connected openings.
        for ((donor, target) in listOf("فَإِن" to "تَوَلَّيۡتُمۡ", "مَن" to "يَشۡرِي",
            "مِن" to "رَّبِّكُمۡ", "بِمَعۡرُوفٖ" to "وَلَا")) {
            val connection = requireNotNull(TajweedPacing.connection(donor, target))
            val handoff = connection.at(1f, .75f, .45f)
            val clock = mutableStateOf(0f)
            val before = motion(InkEngine.State.Active, mutableStateOf(1f))
            val prefix = WaslPrefix(clock, waslContinuationStart(connection.prefixFraction, 1.6f),
                1.6f, connection.prefixFraction)
            val upcoming = motion(InkEngine.State.Upcoming, mutableStateOf(0f), prefix, before)
            val samples = (0..12).map { step ->
                clock.value = handoff * step / 12
                upcoming.paperInkFrame(style).progress
            }
            assertEquals(0f, samples.first(), 0f)
            assertTrue(samples.zipWithNext().all { (a, b) -> b > a })
            assertTrue(samples.last() < connection.prefixFraction)
            val arriving = upcoming.paperInkFrame(style)
            val active = motion(InkEngine.State.Active, mutableStateOf(samples.last()))
                .paperInkFrame(style)
            assertEquals("$target must keep its deposit", active.progress, arriving.progress, 0f)
            assertEquals("$target must not suddenly change pigment", active.wet, arriving.wet, 0f)
            assertEquals(0f, arriving.retained, 0f)
            // Pausing the donor freezes this same edge and dries both sides alike.
            val pausedBefore = motion(InkEngine.State.Active, mutableStateOf(1f), wet = .4f)
            assertEquals(.4f, motion(InkEngine.State.Upcoming, mutableStateOf(0f), prefix,
                pausedBefore).paperInkFrame(style).wet, 0f)
        }
    }

    @Test fun unconnectedOpeningBeginsUnreadAndFillsGraduallyOnItsOwnClock() {
        val clock = mutableStateOf(0f)
        val style = PaperInkStyle(Color.Black, Color.Red)
        val opening = motion(InkEngine.State.Active, clock)
        assertEquals(0f, opening.paperInkFrame(style).progress, 0f)
        clock.value = .05f
        assertEquals(.05f, opening.paperInkFrame(style).progress, 0f)
        // A direct start has no predecessor's prefix to import.
        val unread = motion(InkEngine.State.Upcoming, mutableStateOf(1f))
        assertEquals(-1f, unread.paperInkFrame(style).progress, 0f)
        assertEquals(0f, unread.paperInkFrame(style).wet, 0f)
    }

    @Test fun repeatRetainsFirstCoatProgressAndItsIndependentDryingClock() {
        val first = mutableStateOf(.9f)
        val underWet = mutableStateOf(.65f)
        val repeat = mutableStateOf(0f)
        val freshWet = mutableStateOf(1f)
        val motion = InkMotion(
            ink = InkEngine.Word(InkEngine.State.Active, true),
            lyricInk = mutableStateOf(1f),
            sweep = LetterSweep(first, mutableStateOf(null), mutableStateOf(null)),
            repeatWash = RepeatWash(repeat, mutableStateOf(1f), mutableStateOf(null)),
            glintAlpha = mutableStateOf(0f), glintIsRepeat = true,
            glintReplacedByRepeat = false, waslPrefix = null,
            voice = VoiceLight.Still,
            paperWet = freshWet, paperFirstWet = underWet,
        )
        val style = PaperInkStyle(Color.Black, Color.Red)
        val initial = motion.paperInkFrame(style)
        assertEquals(.9f, initial.underProgress, 0f)
        assertEquals(.65f, initial.underWet, 0f)
        assertEquals(0f, initial.progress, 0f)
        assertEquals(1f, initial.wet, 0f)
        underWet.value = .3f
        first.value = 1f
        repeat.value = .4f
        val later = motion.paperInkFrame(style)
        assertEquals(1f, later.underProgress, 0f)
        assertEquals(.3f, later.underWet, 0f)
        assertEquals(.4f, later.progress, 0f)
        assertEquals(1f, later.wet, 0f)
    }

    @Test fun aRewoundWordTakesItsFreshCoatOverUnreadInk() {
        val shade = mutableStateOf(0f)
        val running = mutableStateOf(false)
        val keepsOrange = mutableStateOf(false)
        val repeat = mutableStateOf(.4f)
        fun word(repeating: Boolean) = InkMotion(
            ink = InkEngine.Word(if (repeating) InkEngine.State.Active else InkEngine.State.Recited, repeating),
            lyricInk = mutableStateOf(1f),
            sweep = LetterSweep(mutableStateOf(1f), mutableStateOf(null), mutableStateOf(null)),
            repeatWash = RepeatWash(repeat, mutableStateOf(if (repeating) 1f else 0f), mutableStateOf(null)),
            glintAlpha = mutableStateOf(0f), glintIsRepeat = false,
            glintReplacedByRepeat = false, waslPrefix = null,
            voice = VoiceLight.Still,
            paperFirstWet = mutableStateOf(.6f),
            rewindShade = { shade.value },
            rewindRunning = { running.value },
            rewindKeepsOrange = { keepsOrange.value },
        )
        val style = PaperInkStyle(Color.Black, Color.Red)
        // Being re-said after a rewind: no old coat under the orange.
        val said = word(repeating = true)
        assertEquals(1f, said.paperInkFrame(style).underUnread, 0f)
        // Nor its last wet film, which would draw it black again.
        assertEquals(0f, said.paperInkFrame(style).underWet, 0f)
        // Read ink shows only where the fresh coat has reached.
        assertEquals(.4f, said.rewindInk, 0f)
        // Still ahead of the voice: unread, and not the shader's to draw.
        val ahead = word(repeating = false)
        assertEquals(0f, ahead.rewindInk, 0f)
        assertEquals(0f, ahead.paperInkFrame(style).underUnread, 0f)
        // While the edge still travels it covers the word, its orange too, with
        // a soft edge: never one even dimming of the whole word.
        running.value = true
        shade.value = .3f
        assertEquals(0f, said.paperInkFrame(style).underUnread, 0f)
        assertEquals(.3f, said.rewindInk, 0f)
        assertEquals(.3f, said.repeatInkProgress, 0f)
        assertEquals(InkEngine.tuning.rewindFeather, said.rewindFeather, 0f)
        // Back at a word the last repeat left orange, before the edge is: its
        // rearmed wash stands at 0, but the orange stays until the edge takes it.
        repeat.value = 0f
        keepsOrange.value = true
        assertEquals(.3f, said.repeatInkProgress, 0f)
        assertEquals(1f, said.paperInkFrame(style).progress, 0f)
        assertEquals(0f, said.paperInkFrame(style).wet, 0f)
        keepsOrange.value = false
        repeat.value = .4f
        running.value = false
        // Once the rewind lets go, the coat beneath is plain read ink again,
        // which is what the orange fades into.
        shade.value = 1f
        assertEquals(0f, said.paperInkFrame(style).underUnread, 0f)
        assertEquals(1f, said.rewindInk, 0f)
        assertEquals(.4f, said.repeatInkProgress, 0f)
        assertEquals(.6f, said.paperInkFrame(style).underWet, 0f)
    }

    @Test fun theEnglishUnderAWordRewindsWithIt() {
        val shade = mutableStateOf(1f)
        val coat = mutableStateOf(0f)
        fun word(repeating: Boolean) = InkMotion(
            ink = InkEngine.Word(if (repeating) InkEngine.State.Active else InkEngine.State.Recited, repeating),
            lyricInk = mutableStateOf(1f),
            sweep = LetterSweep(mutableStateOf(1f), mutableStateOf(null), mutableStateOf(null)),
            repeatWash = RepeatWash(coat, mutableStateOf(if (repeating) 1f else 0f), mutableStateOf(null)),
            glintAlpha = mutableStateOf(0f), glintIsRepeat = false,
            glintReplacedByRepeat = false, waslPrefix = null,
            voice = VoiceLight.Still,
            rewindShade = { shade.value },
        )
        val unread = InkEngine.State.Upcoming.inkAlpha()
        val read = word(repeating = false)
        assertEquals(1f, read.secondaryAlpha(), 0f)
        shade.value = .5f
        assertEquals(glossFadeAlpha(.5f, unread, 1f), read.secondaryAlpha(), 1e-6f)
        shade.value = 0f
        assertEquals(unread, read.secondaryAlpha(), 1e-6f)
        // Said again, it comes back with the orange coat.
        val said = word(repeating = true)
        assertEquals(unread, said.secondaryAlpha(), 1e-6f)
        coat.value = .4f
        assertEquals(glossFadeAlpha(.4f, unread, 1f), said.secondaryAlpha(), 1e-6f)
        coat.value = 1f
        assertEquals(1f, said.secondaryAlpha(), 0f)
    }

    @Test fun aRewoundWordIsTakenBackOnceOnItsFirstInkFrameToo() {
        val said = InkMotion(
            ink = InkEngine.Word(InkEngine.State.Active, true),
            lyricInk = mutableStateOf(1f),
            sweep = LetterSweep(mutableStateOf(1f), mutableStateOf(null), mutableStateOf(null)),
            repeatWash = RepeatWash(mutableStateOf(0f), mutableStateOf(1f), mutableStateOf(null)),
            glintAlpha = mutableStateOf(0f), glintIsRepeat = false,
            glintReplacedByRepeat = false, waslPrefix = null,
            voice = VoiceLight.Still,
            rewindShade = { 0f },
        )
        val style = PaperInkStyle(Color.Black, Color.Red)
        val node = PaperInkNode(placement = 1)
        // The fade draws before the ink has: it takes the word back, so the ink must not.
        assertEquals(0f, node.rewindFade(said), 0f)
        assertEquals(0f, node.inkFrame(said, style).underUnread, 0f)
        // From the next frame the ink has it, and the fade stands aside.
        node.drawing = true
        assertEquals(1f, node.rewindFade(said), 0f)
        assertEquals(1f, node.inkFrame(said, style).underUnread, 0f)
    }

    @Test fun closingLetterUsesItsPacedPositionOnFirstAndRepeatPasses() {
        val word = ActiveWord(31, 15, durationMs = 4000)
        val pacing = requireNotNull(InkEngine.pacing("ٱلۡمُسۡرِفِينَ", word, isAyahFinal = true))
        val time = mutableStateOf(.85f)
        val wash = derivedStateOf { pacing.at(time.value) }
        val letters = derivedStateOf { pacing.atLetters(time.value) }
        for (repeat in listOf(false, true)) {
            val motion = InkMotion(
                ink = InkEngine.Word(InkEngine.State.Active, repeat),
                lyricInk = mutableStateOf(1f),
                sweep = LetterSweep(wash, mutableStateOf(1.1092f), mutableStateOf(pacing),
                    time, letters),
                repeatWash = RepeatWash(wash, mutableStateOf(if (repeat) 1f else 0f),
                    mutableStateOf(1.1092f), letters),
                glintAlpha = mutableStateOf(0f), glintIsRepeat = repeat,
                glintReplacedByRepeat = false, waslPrefix = null,
                voice = VoiceLight.Still,
            )
            val style = PaperInkStyle(Color.Black, Color.Red)
            time.value = .85f
            val held = motion.paperInkFrame(style).progress
            assertTrue("the last letter must receive ink during its hold", held >= 7f / 8f)
            assertEquals(pacing.atLetters(.85f), held, 0f)
            // Pausing retains this deposit; resuming advances it on the same clock.
            assertEquals(held, motion.paperInkFrame(style).progress, 0f)
            time.value = 1f
            assertEquals(1f, motion.paperInkFrame(style).progress, 0f)
        }
    }
}

package com.beautifulquran.ui.reader

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beautifulquran.MainActivity
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.HighlightCalibration
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.domain.HighlightItem
import com.beautifulquran.domain.HighlightPlaybackSample
import com.beautifulquran.domain.HighlightSync
import com.beautifulquran.domain.HighlightTimingContext
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 19:5 run into 19:6 as As-Sawaigh says it (waliyyay-yarithunī) moves as the
 * same two words do inside one verse: the ink of the next verse's first word,
 * lent and its own, is compared frame by frame with that control on one clock.
 */
@RunWith(AndroidJUnit4::class)
class VerseJoinInkTest {
    private val waliyya = "وَلِيّٗا"
    private val yarithuni = "يَرِثُنِي"
    private val wayarithu = "وَيَرِثُ"

    private fun verse(ayah: Int, vararg words: String) =
        Ayah(19, ayah, "", "", words = words.mapIndexed { i, w -> Word(i + 1, w, "", "") })

    /** One performance: its files one after another, each a verse on its own clock from 0. */
    private inner class Performance(val joins: Boolean, vararg val files: Pair<Ayah, List<Segment>>) {
        val timeline = HighlightTimeline()
        val word = mutableStateOf<ActiveWord?>(null)
        // The lead is added to the position, not asked of the clock: a file's opening builds it up
        // (OutputLatency.highlightMs), which has no counterpart inside a verse and would only blur
        // the comparison.
        val contexts = files.mapIndexed { i, f -> HighlightTimingContext(i + 1L, HighlightEngine.PreparedTimings.prepare(f.second), 0L) }
        private val cache = ActiveWordPollCache()
        private var file = -1

        fun at(ms: Long) {
            val next = if (files.size > 1 && ms >= FILE_MS) 1 else 0
            val local = if (next == 1) ms - FILE_MS else ms
            file = next
            val (verse, segments) = files[file]
            timeline.update(HighlightSync.sample(null,
                HighlightPlaybackSample(HighlightItem(19, verse.number, RECITER), local + LEAD_MS, 0L, isPlaying = true, inkGeneration = 1L + next, playedOn = next == 1),
                contexts[file], HighlightCalibration()))
            word.value = cache.observed(
                ayah = verse.number, info = contexts[file].timings.activeInfo(local + LEAD_MS, LEAD_MS), positionMs = local + LEAD_MS,
                segments = segments, voiceMs = segments.first().startMs, activation = 1L + next, playedOn = next == 1, reciterId = RECITER, inkLeadMs = LEAD_MS,
                runsOn = { RunsOn(verse.words.last().arabic).takeIf { joins && next == 0 } },
            )
        }
    }

    private data class Ink(val state: InkEngine.State, val lent: Float, val own: Float, val mark: Float)

    /** The watched word's ink at [ms], composed anew each step: [index] of [ayah]. */
    @Composable
    private fun Watch(@Suppress("unused") ms: Long, of: Performance, ayah: Ayah, index: Int, into: (Ink) -> Unit) {
        CompositionLocalProvider(LocalHighlightTimeline provides of.timeline) {
            val word = of.word.value
            val active = word?.takeIf { it.ayah == ayah.number }
            val arrival = rememberVerseArrival(ayah, word?.takeIf { it.runsOnFrom != null && it.ayah == ayah.number - 1 }, active)
            val pack = rememberAyahInkPack(
                ayah = ayah, activeWord = active, playbackSpeed = 1f, isActiveAyah = active != null,
                dimmed = active == null, initiallyRecessed = true, arrival = arrival,
            )
            val motion = pack.motions[index]
            into(Ink(motion.ink.state, motion.waslPrefix?.letterProgress() ?: 0f, motion.paperSweepProgress, pack.markAlpha.value))
        }
    }

    @Test
    fun aJoinAcrossAVerseEndMovesAsOneInsideAVerse() {
        val inside = Performance(false, verse(5, waliyya, yarithuni, wayarithu) to
            listOf(Segment(1, 240, 1_866), Segment(2, 1_866, 3_186), Segment(3, 3_186, 4_066)))
        // The same words, the second starting its own file as the first's voice ends. The closing
        // word is held for the ink's lead, so it too is inked until 1,866 on the ink clock.
        val fifth = verse(5, waliyya) to listOf(Segment(1, 240, FILE_MS))
        val sixth = verse(6, yarithuni, wayarithu) to listOf(Segment(1, 240, 1_560), Segment(2, 1_560, 2_440))
        val across = Performance(true, fifth, sixth)
        val stopped = Performance(false, fifth, sixth)
        val seen = Array(3) { sortedMapOf<Long, Ink>() }
        val done = CountDownLatch(1)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        instrumentation.runOnMainSync {
            val clock = mutableStateOf(0L)
            val runs = listOf(inside, across, stopped)
            runs.forEach { it.at(0L) }
            activity.setContent {
                BeautifulQuranTheme(themeMode = ThemeMode.LIGHT) {
                    Watch(clock.value, inside, inside.files[0].first, 1) { seen[0][clock.value] = it }
                    Watch(clock.value, across, sixth.first, 0) { seen[1][clock.value] = it }
                    Watch(clock.value, stopped, sixth.first, 0) { seen[2][clock.value] = it }
                    LaunchedEffect(Unit) {
                        // A frame to compose each step, whatever the device's pace.
                        while (clock.value < 4_000L) {
                            withFrameNanos { }
                            clock.value += STEP_MS
                            runs.forEach { it.at(clock.value) }
                            withFrameNanos { }
                        }
                        done.countDown()
                    }
                }
            }
        }
        assertTrue("never finished", done.await(60, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { activity.finish() }
        val (control, joined, stop) = seen.map { it.toMap() }
        val times = control.keys.filter { it in joined && it in stop }
        times.forEach { println("joins $it control ${control[it]}, joined ${joined[it]}, stopped ${stop[it]}") }
        assertTrue("too few frames: ${times.size}", times.size > 100)
        for (ms in times) {
            assertEquals("lent at $ms", control.getValue(ms).lent, joined.getValue(ms).lent, 0.02f)
            if (ms >= FILE_MS) assertEquals("own ink at $ms", control.getValue(ms).own, joined.getValue(ms).own, 0.03f)
            if (ms < FILE_MS) {
                assertEquals("still unread at $ms", InkEngine.State.Upcoming, joined.getValue(ms).state)
                assertEquals("its mark waits at $ms", stop.getValue(ms).mark, joined.getValue(ms).mark, 0.01f)
                assertEquals("a stop lends nothing", 0f, stop.getValue(ms).lent, 0f)
            }
        }
        assertTrue("nothing was lent", joined.values.maxOf { it.lent } > 0.05f)
        val afterStop = times.first { it > FILE_MS + 100 }
        assertTrue("a stop opens the next verse afresh", stop.getValue(afterStop).own != joined.getValue(afterStop).own)
    }

    private companion object {
        const val RECITER = 20
        const val LEAD_MS = 240L
        const val FILE_MS = 1_626L
        const val STEP_MS = 16L
    }
}

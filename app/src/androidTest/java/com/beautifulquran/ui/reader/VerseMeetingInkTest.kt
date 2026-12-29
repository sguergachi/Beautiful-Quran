package com.beautifulquran.ui.reader

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beautifulquran.MainActivity
import com.beautifulquran.data.ReadingMode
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
import com.beautifulquran.domain.MushafLine
import com.beautifulquran.domain.MushafToken
import com.beautifulquran.domain.VerseJoins
import com.beautifulquran.domain.silenceKey
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import com.beautifulquran.ui.theme.MushafFontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * As-Sawaigh's 19:5 closes on its last word said again and a whole second of
 * 19:6's opening yāʾ, "waliyyay—": on the page that yāʾ must be inked while it
 * is held, before 19:6's own file plays. Read off the reader's own lines as
 * they are drawn, with his shipped timings and join.
 */
@RunWith(AndroidJUnit4::class)
class VerseMeetingInkTest {
    private fun verse(ayah: Int, vararg words: String) =
        Ayah(19, ayah, words.joinToString(" "), "", words = words.mapIndexed { i, w -> Word(i + 1, w, "", "") })

    private val fifth = verse(5, "مِن", "لَّدُنكَ", "وَلِيّٗا") to
        listOf(Segment(1, 12_160, 12_320), Segment(2, 12_320, 14_240), Segment(3, 14_240, 16_240), Segment(3, 16_240, 17_866))
    private val sixth = verse(6, "يَرِثُنِي", "وَيَرِثُ", "مِنۡ") to
        listOf(Segment(1, 240, 1_320), Segment(2, 1_320, 2_200), Segment(3, 2_200, 2_640))
    private val contexts = listOf(fifth, sixth).mapIndexed { i, f ->
        HighlightTimingContext(i + 1L, HighlightEngine.PreparedTimings.prepare(f.second), f.second.first().startMs)
    }

    @Test
    fun theNextVersesLetterIsInkedWhileTheRepeatHoldsIt() = shown(ReadingMode.ARABIC_ONLY, ThemeMode.DARK)

    @Test
    fun itIsInkedInWordTilesToo() = shown(ReadingMode.ARABIC_ENGLISH, ThemeMode.DARK)

    @Test
    fun itIsInkedOnPaperToo() = shown(ReadingMode.ARABIC_ONLY, ThemeMode.LIGHT)

    @Test
    fun itIsInkedOnTheMushafPageToo() = shown(ReadingMode.ARABIC_ONLY, ThemeMode.DARK, page = true)

    @Test
    fun itIsInkedOnThePaperMushafPageToo() = shown(ReadingMode.ARABIC_ONLY, ThemeMode.LIGHT, page = true)

    private fun shown(mode: ReadingMode, theme: ThemeMode, page: Boolean = false) {
        val onDark = theme == ThemeMode.DARK
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val join = requireNotNull(instrumentation.targetContext.assets.open("joins/$RECITER.txt").bufferedReader()
            .use { VerseJoins.parse(it.readText()) }[silenceKey(19, 5)])
        val timeline = HighlightTimeline()
        val cache = ActiveWordPollCache()
        val word = mutableStateOf<ActiveWord?>(null)
        val clock = mutableStateOf(START_MS)
        fun at(ms: Long) {
            val file = if (ms >= FILE_MS) 1 else 0
            val local = if (file == 1) ms - FILE_MS else ms
            val (verse, segments) = if (file == 1) sixth else fifth
            val sync = HighlightSync.sample(null,
                HighlightPlaybackSample(HighlightItem(19, verse.number, RECITER), local, 0L, isPlaying = true, inkGeneration = 1L + file, playedOn = file == 1),
                contexts[file], HighlightCalibration(wordLeadMs = LEAD_MS))
            timeline.update(sync)
            // The reader's own clock: a verse's first word waits for its voice, unled, so for
            // a moment after the files change no verse has a word at all.
            val inkMs = HighlightSync.frame(sync, 0L).inkMs
            word.value = cache.observed(
                ayah = verse.number, info = contexts[file].timings.activeInfo(inkMs, LEAD_MS), positionMs = inkMs,
                segments = segments, voiceMs = segments.first().startMs, activation = 1L + file, playedOn = file == 1, reciterId = RECITER, inkLeadMs = LEAD_MS,
                runsOn = { InkEngine.runsOn(verse.words.last().arabic, sixth.first.words.first().arabic, join).takeIf { file == 0 } },
            )
        }
        val bounds = Rect()
        val shots = sortedMapOf<Long, Bitmap>()
        val done = CountDownLatch(1)
        val activity = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        instrumentation.runOnMainSync {
            at(START_MS)
            activity.setContent {
                BeautifulQuranTheme(themeMode = theme) {
                    CompositionLocalProvider(LocalHighlightTimeline provides timeline) {
                        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 80.dp, start = 24.dp, end = 24.dp)) {
                            for (verse in listOf(fifth.first, sixth.first)) {
                                val leading = verse.number == 6 && clock.value >= FILE_MS - 500
                                val active = word.value?.takeIf { it.ayah == verse.number }
                                val policy = word.value?.ayah == verse.number || leading
                                Column(Modifier.onGloballyPositioned { at ->
                                    if (verse.number == 6) at.boundsInWindow().let { bounds.set(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
                                }) {
                                    val closing = word.value?.takeIf { it.runsOnFrom != null && it.ayah == verse.number - 1 }
                                    if (page) PageLine(verse, active, closing) else AyahBlock(
                                        ayah = verse, readingMode = mode, activeWord = active, playbackSpeed = 1f,
                                        isActiveAyah = policy, dimmed = !policy, fontScale = 1f, showGloss = mode == ReadingMode.ARABIC_ENGLISH,
                                        showTransliteration = false, showTranslation = false,
                                        closingWord = closing,
                                        onWordClick = null, onAyahClick = {},
                                    )
                                }
                            }
                        }
                    }
                    LaunchedEffect(Unit) {
                        repeat(60) { withFrameNanos { } }
                        while (clock.value < END_MS) {
                            withFrameNanos { }
                            clock.value += STEP_MS
                            at(clock.value)
                            repeat(2) { withFrameNanos { } }
                            if ((clock.value - START_MS) % SHOT_MS == 0L) shots[clock.value] = copy(activity)
                        }
                        done.countDown()
                    }
                }
            }
        }
        assertTrue("never finished", done.await(90, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { activity.finish() }
        val folder = File(instrumentation.targetContext.getExternalFilesDir(null), "meeting-$mode-$theme-$page").apply { deleteRecursively(); mkdirs() }
        val full = columns(shots.getValue(shots.lastKey()), bounds, onDark)
        // The first word stands rightmost: its yāʾ is the first run of ink from the right.
        val right = full.indexOfLast { it > 40 }
        val ink = shots.mapValues { (_, shot) -> columns(shot, bounds, onDark) }
        val left = (right downTo 0).first { x -> (0 until GAP).all { x - it < 0 || full[x - it] <= 40 } }
        val letter = right - (right - left) / 6..right
        val rest = left + 2..left + (right - left) / 4
        fun lit(row: IntArray, xs: IntRange) = xs.sumOf { row[it] }.toFloat() / xs.sumOf { full[it] }.coerceAtLeast(1)
        ink.forEach { (ms, row) ->
            println("meeting $mode $theme ${if (page) "page " else ""}$ms yaa ${"%.2f".format(lit(row, letter))} end of word ${"%.2f".format(lit(row, rest))}")
            shots.getValue(ms).compress(Bitmap.CompressFormat.PNG, 100, File(folder, "$ms.png").outputStream())
        }
        fun near(ms: Long) = ink.getValue(ink.keys.minBy { kotlin.math.abs(it - ms) })
        val waiting = lit(near(16_600), letter)
        assertTrue("waits while the word itself is said: $waiting", waiting < 0.5f)
        val held = lit(near(17_600), letter)
        assertTrue("inked while he holds it: $held", held > 0.85f)
        assertEquals("the rest of the word still waits", lit(near(16_600), rest), lit(near(17_600), rest), 0.12f)
        val after = ink.filterKeys { it >= 17_600 }.values.map { minOf(1f, lit(it, letter)) } // Paper's wet ink stands darker than dry.
        assertTrue("never goes back: $after", after.zipWithNext().all { (a, b) -> b > a - 0.05f })
    }

    /** The verse as one line of a Mushaf page, each word its own node, inked as the page inks it. */
    @Composable
    private fun PageLine(verse: Ayah, active: ActiveWord?, closing: ActiveWord?) {
        val packs = remember { mutableStateMapOf<Pair<Int, Int>, AyahInkPack>() }
        val arrival = rememberVerseArrival(verse, closing, active)
        packs[19 to verse.number] = rememberAyahInkPack(
            ayah = verse, activeWord = active, playbackSpeed = 1f, isActiveAyah = active != null,
            dimmed = arrival != null && active == null, initiallyRecessed = true, arrival = arrival,
        )
        MushafHafsLine(
            line = MushafLine(1, verse.words.map { MushafToken(19, verse.number, it.copy(qcfV2 = it.arabic), endsAyah = false) }),
            page = 305, packs = packs, fontSize = 34.sp, measureWidthPx = 900f, liveInk = true,
            onWordClick = {}, onWordLongClick = {}, onAyahClick = {}, allowShort = true, pageFont = MushafFontFamily,
        )
    }

    /** The strongest ink in each column of the verse's first line. */
    private fun columns(shot: Bitmap, at: Rect, onDark: Boolean): IntArray {
        val height = minOf(at.height(), 260)
        val pixels = IntArray(at.width() * height)
        shot.getPixels(pixels, 0, at.width(), at.left, at.top, at.width(), height)
        return IntArray(at.width()) { x ->
            (0 until height).maxOf { y -> (pixels[y * at.width() + x] shr 8 and 0xFF).let { if (onDark) it else 0xF0 - it }.coerceAtLeast(0) }
        }
    }

    private fun copy(activity: ComponentActivity): Bitmap {
        val view = activity.window.decorView
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val copied = CountDownLatch(1)
        val thread = android.os.HandlerThread("copy").apply { start() }
        PixelCopy.request(activity.window, shot, { copied.countDown() }, Handler(thread.looper))
        copied.await(5, TimeUnit.SECONDS)
        thread.quitSafely()
        return shot
    }

    private companion object {
        const val RECITER = 20
        const val LEAD_MS = 240L
        const val FILE_MS = 18_129L
        const val START_MS = 16_300L
        const val END_MS = 20_620L
        const val STEP_MS = 20L
        const val SHOT_MS = 60L
        /** Columns of bare paper that part two words. */
        const val GAP = 14
    }
}

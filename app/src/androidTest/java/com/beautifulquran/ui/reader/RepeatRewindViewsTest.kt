package com.beautifulquran.ui.reader

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beautifulquran.MainActivity
import com.beautifulquran.QuranApp
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.ThemeMode
import com.beautifulquran.data.VerseNumberScript
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.AudibleSilence
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.domain.EnglishVerseAlignments
import com.beautifulquran.domain.EnglishVerseRun
import com.beautifulquran.domain.EnglishWashClock
import com.beautifulquran.domain.HighlightCalibration
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.domain.HighlightItem
import com.beautifulquran.domain.HighlightPlaybackSample
import com.beautifulquran.domain.HighlightSync
import com.beautifulquran.domain.HighlightTimingContext
import com.beautifulquran.domain.MushafCatalog
import com.beautifulquran.domain.MushafPage
import com.beautifulquran.domain.quranWordKey
import com.beautifulquran.ui.theme.BeautifulQuranTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * The rewind wash as each view draws it, Arabic and English, in every theme: 2:17 plays
 * through a repeat on a clock of its own (no player, no network voice). By the
 * voice's return the words said again must have lost their ink, and got it back
 * as they are re-said. The frames are kept under the app's files as
 * `rewind/<view>-<theme>/<ms>.png` for a look.
 */
@RunWith(AndroidJUnit4::class)
class RepeatRewindViewsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as QuranApp

    // Al-Minshawi's 2:17: word 12 is held to 15,500, silence, then 6–12 again.
    private val reciter = 4
    // Kept here: a device without the network has no timings for him.
    private val segments = listOf(
        1 to 1200, 2 to 2240, 3 to 3120, 4 to 3760, 5 to 4880, 6 to 6200, 7 to 8880, 8 to 11040, 9 to 11480, 10 to 12600,
        11 to 13200, 12 to 14080, 6 to 17160, 7 to 19960, 8 to 22160, 9 to 22600, 10 to 23640, 11 to 24280, 12 to 25120,
        13 to 26400, 14 to 27800, 15 to 28240, 16 to 29320, 17 to 29960, 18 to 31360,
    ).zipWithNext { (position, at), (_, next) -> Segment(position, at.toLong(), next.toLong()) }
    /** Word translations come from the network too. */
    private val glosses = listOf(
        "Their example", "(is) like (the) example", "(of) the one who", "kindled", "a fire", "then when", "it illuminated",
        "what", "(was) around him", "took away", "Allah", "their light", "and left them", "in", "darkness[es]", "(so) not", "(do) they see",
    )
    private val quiet = AudibleSilence(15_500, 17_500)

    private enum class View { TILES, ARABIC, MUSHAF, ENGLISH, ENGLISH_PAGE }

    @Test
    fun everyViewWashesTheWordsBackBeforeTheyAreSaidAgain() {
        val content = runBlocking { app.repository.surahContent(2, 17) }.let { surah ->
            surah.copy(ayahs = surah.ayahs.map { verse ->
                if (verse.number != 17) verse
                else verse.copy(words = verse.words.map { it.copy(translation = glosses[it.position - 1]) })
            })
        }
        val catalog = runBlocking { app.repository.mushafCatalog() }
        val activity = instrumentation.startActivitySync(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        val failures = ArrayList<String>()
        // `-e views ENGLISH,ENGLISH_PAGE` plays only those: every view in every theme takes two minutes.
        val asked = InstrumentationRegistry.getArguments().getString("views")?.split(',')?.map(View::valueOf) ?: View.entries
        for (view in asked) {
            if (view == View.MUSHAF && catalog.isEmpty()) continue // The page words come from the network.
            for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.ROYAL_GREEN)) {
                val ink = play(activity, view, theme, content, catalog, segments)
                val full = ink.at(quiet.startMs - 100)
                val home = ink.at(quiet.endMs - 100)
                val again = ink.at(LAST_MS)
                println("rewind $view $theme: ${ink.entries.joinToString { "${it.key}=${it.value}" }}")
                if (home > full * if (view == View.MUSHAF) 0.985 else 0.93) failures += "$view $theme: still inked at the voice's return ($full -> $home)"
                if (again < home * if (view == View.MUSHAF) 1.002 else 1.01) failures += "$view $theme: not inked again ($home -> $again)"
            }
        }
        instrumentation.runOnMainSync { activity.finish() }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        assumeTrue("no Mushaf page words on this device", !catalog.isEmpty())
    }

    private fun Map<Long, Long>.at(ms: Long): Double = getValue(keys.minBy { abs(it - ms) }).toDouble()

    /** Plays [FIRST_MS]..[LAST_MS] and returns how much ink the window held at each picture. */
    private fun play(
        activity: ComponentActivity,
        view: View,
        theme: ThemeMode,
        content: SurahContent,
        catalog: MushafCatalog,
        segments: List<Segment>,
    ): Map<Long, Long> {
        val timeline = HighlightTimeline()
        val timing = HighlightTimingContext(1L, HighlightEngine.PreparedTimings.prepare(segments), segments.first().startMs)
        val word = mutableStateOf<ActiveWord?>(null)
        val running = mutableStateOf(false)
        val done = CountDownLatch(1)
        EnglishPauses.pinned.value = EnglishPauses.Pinned(reciter, 2, 17, GENERATION, emptyList(), true, rewindQuiet = listOf(quiet))
        fun start(ms: Long, plays: Boolean, nanos: Long) {
            timeline.update(HighlightSync.sample(null,
                HighlightPlaybackSample(HighlightItem(2, 17, reciter), ms, nanos, plays, inkGeneration = GENERATION),
                timing, HighlightCalibration(wordLeadMs = InkEngine.highlightLeadMs.toLong())))
        }
        fun follow() {
            val frame = timeline.frame() ?: return
            val index = frame.occurrence ?: return
            val info = frame.active ?: return
            if (word.value?.activation == index.toLong()) return
            word.value = ActiveWord(
                ayah = 17, wordPosition = info.position, startMs = info.startMs,
                durationMs = info.holdEndMs - info.startMs, spokenMs = info.endMs - info.startMs,
                nextWordPosition = info.nextPosition, nextDurationMs = info.nextHoldMs, isRepeat = info.isRepeat,
                highWater = info.highWater, repeatStart = info.repeatStart, activation = index.toLong(), reciterId = reciter,
                playbackActivation = GENERATION, // Or the washes take the clock for another performance's.
            )
        }
        instrumentation.runOnMainSync {
            start(FIRST_MS, plays = false, nanos = 0L)
            follow()
            activity.setContent {
                // Keyed: a second setContent keeps the last run's washes, and its clock with them.
                key(timeline) {
                    BeautifulQuranTheme(themeMode = theme) { CompositionLocalProvider(LocalHighlightTimeline provides timeline) {
                        LaunchedEffect(running.value) {
                            if (!running.value) return@LaunchedEffect
                            withFrameNanos { start(FIRST_MS, plays = true, nanos = it) }
                            while ((timeline.frame()?.mediaMs ?: 0L) < LAST_MS + 200) withFrameNanos {
                                timeline.tick(it)
                                follow()
                            }
                            done.countDown()
                        }
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 48.dp)) {
                            Verse(view, content, catalog, word, segments)
                        }
                    } }
                }
            }
        }
        Thread.sleep(SETTLE_MS)
        val dir = File(app.filesDir, "rewind/${view.name.lowercase()}-${theme.name.lowercase()}").apply { deleteRecursively(); mkdirs() }
        instrumentation.runOnMainSync { running.value = true }
        val ink = sortedMapOf<Long, Long>()
        val pictures = ArrayList<Pair<Long, Bitmap>>()
        while (!done.await(EVERY_MS, TimeUnit.MILLISECONDS)) {
            var ms = 0L
            instrumentation.runOnMainSync { ms = timeline.frame()?.mediaMs ?: 0L }
            pictures += ms to picture(activity)
        }
        pictures.parallelStream().map { (ms, bitmap) ->
            FileOutputStream(File(dir, "%05d.png".format(ms))).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ms to inkIn(bitmap)
        }.collect(java.util.stream.Collectors.toList()).toMap(ink)
        return ink
    }

    @Composable
    private fun Verse(view: View, content: SurahContent, catalog: MushafCatalog, word: androidx.compose.runtime.State<ActiveWord?>, segments: List<Segment>) {
        if (view == View.MUSHAF) {
            val page = remember { requireNotNull(catalog.page(catalog.pageOf(2, 17))) }
            val playback = remember { mutableStateOf(MushafPlayback(17, reciting = true, playingHere = true, isPlaying = true, playingAyah = 17)) }
            MushafPageSheet(
                leafStill = remember { mutableStateOf(false) }, leafOverlay = remember { LeafOverlay() },
                page = page, content = content, basmalahWash = remember { MutableStateFlow(null) },
                surahsById = mapOf(2 to content.surah), liveInk = true, pageOwnsVoice = true, waitingForVoice = false,
                pageHasActiveWord = true, activeWordState = word, playback = playback, playbackSpeed = 1f,
                flashAyah = null, flashWordPosition = null, flashWordPositions = emptySet(), searchFocusActive = false,
                onWordClick = {}, onWordLongClick = {}, onAyahClick = {}, onBasmalahClick = {}, unit = 6.dp,
            )
        } else if (view == View.ENGLISH_PAGE) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val verse = content.ayahs.first { it.number == 17 }
                val playback = remember { mutableStateOf(MushafPlayback(17, reciting = true, playingHere = true, isPlaying = true, playingAyah = 17)) }
                MushafEnglishSheet(
                    page = remember { MushafPage(4, emptyList(), emptyList()) },
                    leafText = remember { mapOf(quranWordKey(2, 17, 1) to verse.translation) },
                    content = content, basmalahWash = remember { MutableStateFlow(null) }, surahsById = mapOf(2 to content.surah),
                    liveInk = true, pageOwnsVoice = true, waitingForVoice = false, pageHasActiveWord = true, activeWordState = word,
                    // No deep pause known: the shallow breath is the hard case for the English front.
                    washClock = remember { MutableStateFlow(EnglishWashClock(2, 17, GENERATION, FIRST_MS, segments.first().startMs, segments, reciter)) },
                    playback = playback, playbackSpeed = 1f, flashAyah = null, flashWordPosition = null,
                    flashWordPositions = emptySet(), searchFocusActive = false, verseNumberScript = VerseNumberScript.ARABIC,
                    wellPx = constraints.maxHeight * 0.6f, measurePx = constraints.maxWidth * 0.86f,
                    leafRuns = remember { listOf(EnglishVerseRun(2, 17, 0, verse.translation.length)) }, leafTokens = emptyMap(),
                    alignments = remember { EnglishVerseAlignments(content) },
                    onVerseSeek = { _, _, _ -> }, onVerseLongPress = { _, _, _ -> }, onBasmalahClick = {},
                )
            }
        } else {
            AyahBlock(
                ayah = content.ayahs.first { it.number == 17 },
                readingMode = when (view) {
                    View.TILES -> ReadingMode.ARABIC_ENGLISH
                    View.ENGLISH -> ReadingMode.ENGLISH_ONLY
                    else -> ReadingMode.ARABIC_ONLY
                },
                activeWord = word.value, playbackSpeed = 1f, isActiveAyah = true, dimmed = false, fontScale = 1f,
                showGloss = true, showTransliteration = false, showTranslation = false, onWordClick = null, onAyahClick = {},
            )
        }
    }

    private fun picture(activity: ComponentActivity): Bitmap {
        val decor = activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width / 2, decor.height / 4, Bitmap.Config.ARGB_8888)
        val copied = CountDownLatch(1)
        PixelCopy.request(activity.window, Rect(0, 0, decor.width, decor.height / 2), bitmap, { copied.countDown() }, Handler(Looper.getMainLooper()))
        assertTrue("no picture of the window", copied.await(5, TimeUnit.SECONDS))
        return bitmap
    }

    /** How far the window stands from its own paper, summed. */
    private fun inkIn(bitmap: Bitmap): Long {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val paper = pixels[0] // The top corner is bare in every view.
        fun off(p: Int, shift: Int) = abs((p shr shift and 0xff) - (paper shr shift and 0xff))
        var ink = 0L
        for (p in pixels) (off(p, 16) + off(p, 8) + off(p, 0)).let { if (it > 24) ink += it }
        return ink
    }

    private companion object {
        const val GENERATION = 1L
        const val FIRST_MS = 13_600L
        const val LAST_MS = 19_600L
        const val EVERY_MS = 150L
        const val SETTLE_MS = 1_500L
    }
}

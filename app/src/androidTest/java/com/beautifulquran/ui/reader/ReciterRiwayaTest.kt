package com.beautifulquran.ui.reader

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.beautifulquran.MainActivity
import com.beautifulquran.QuranApp
import com.beautifulquran.data.Bookmark
import com.beautifulquran.data.ReadingLayout
import com.beautifulquran.data.ReadingMode
import com.beautifulquran.data.model.Riwaya
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The whole app reciting in Noreen Siddique's reading (ad-Duri) and a Hafs voice's:
 * opens each place, plays it, changes the voice under way, and keeps the frames
 * as `files/riwaya/<name>-<n>.png` for a look. The network voice is needed.
 * `-e shots "name,surah/ayah,SCROLL|MUSHAF,ARABIC_ONLY|…,reciter[>reciter]"` (`;` between) asks for others.
 */
@RunWith(AndroidJUnit4::class)
class ReciterRiwayaTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as QuranApp

    @Test
    fun everyPageReadsTheRecitersWords() = runBlocking {
        val repository = app.repository
        assertEquals(listOf(26), repository.reciters().filter { it.riwaya == Riwaya.DURI }.map { it.id })
        val hafs = repository.surahContent(40)
        val duri = repository.surahContent(40, riwaya = repository.riwayaOf(26))
        assertEquals(hafs.ayahs.map { it.words.size }, duri.ayahs.map { it.words.size })
        assertEquals(hafs.ayahs.flatMap { it.words }.map { it.arabic }, duri.ayahs.flatMap { it.words }.map { it.hafs })
        // 40:26: his one word stands over two of the app's slots.
        val verse = duri.ayahs[25]
        assertEquals(listOf("وَأَن", ""), verse.words.slice(12..13).map { it.arabic })
        assertFalse("  " in verse.text)
        assertEquals(verse.text, repository.bookmarkedAyahs(listOf(Bookmark(40, 26, 0L)), Riwaya.DURI).single().text)
        assertEquals(hafs.ayahs[25].text, repository.bookmarkedAyahs(listOf(Bookmark(40, 26, 0L))).single().text)
        assertEquals(verse.words[12].arabic, repository.wordAt(40, 26, 13, Riwaya.DURI)?.arabic)
        // The word viewer always has a word to head it.
        assertEquals(hafs.ayahs[25].words[13].arabic, repository.wordAt(40, 26, 14, Riwaya.DURI)?.arabic)
    }

    @Test
    fun theWordsFollowTheReciter() {
        val dir = File(app.filesDir, "riwaya").apply { deleteRecursively(); mkdirs() }
        val before = app.settings.settings.value
        val shots = InstrumentationRegistry.getArguments().getString("shots") ?: SHOTS
        for (shot in shots.split(';')) {
            val (name, verse, layout, mode, voices) = shot.split(',')
            val reciters = voices.split('>').map(String::toInt)
            fun choose(reciter: Int) = instrumentation.runOnMainSync {
                app.settings.update {
                    it.copy(reciterId = reciter, readingLayout = ReadingLayout.valueOf(layout), readingMode = ReadingMode.valueOf(mode))
                }
            }
            choose(reciters.first())
            val open = Intent(Intent.ACTION_VIEW, Uri.parse("beautifulquran://verse/$verse?play=true"), app, MainActivity::class.java)
            // Not startActivitySync: a reciting page is never idle enough for it.
            app.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            reciters.forEachIndexed { index, reciter ->
                if (index > 0) choose(reciter)
                Thread.sleep(if (index == 0) OPEN_MS else SWITCH_MS)
                repeat(2) { frame ->
                    FileOutputStream(File(dir, "$name-$index$frame.png")).use {
                        picture(resumed()).compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    Thread.sleep(NEXT_FRAME_MS)
                }
            }
        }
        instrumentation.runOnMainSync {
            app.settings.update { before }
            resumed().finish()
        }
    }

    private fun resumed(): Activity {
        var activity: Activity? = null
        val look = { activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single() }
        if (Looper.myLooper() == Looper.getMainLooper()) look() else instrumentation.runOnMainSync(look)
        return activity!!
    }

    private fun picture(activity: Activity): Bitmap {
        val decor = activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        val copied = CountDownLatch(1)
        PixelCopy.request(activity.window, bitmap, { copied.countDown() }, Handler(Looper.getMainLooper()))
        assertTrue("no picture of the window", copied.await(5, TimeUnit.SECONDS))
        return bitmap
    }

    private companion object {
        const val OPEN_MS = 9_000L
        const val SWITCH_MS = 4_000L
        const val NEXT_FRAME_MS = 700L
        const val SHOTS = "scroll,1/2,SCROLL,ARABIC_ONLY,26>1;tiles,40/26,SCROLL,ARABIC_ENGLISH,26;mushaf,2/6,MUSHAF,ARABIC_ONLY,26>1"
    }
}

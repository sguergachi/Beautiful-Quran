package com.beautifulquran.ui.reader

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import com.beautifulquran.playback.QuietLevels
import com.beautifulquran.playback.RecitationCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * A verse's audio, read once by the C engine ([QuietLevels]) for everything the
 * page takes from it: where the reciter pauses ([EnglishPauses]) and what his
 * voice does in between ([TarjiVersePulse]). Main thread.
 */
internal object VerseReading {
    private const val KEPT = 32

    private class Asked(val voice: Boolean, val levels: Deferred<QuietLevels.Levels?>)

    private val read = object : LinkedHashMap<String, Asked>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Asked>?) = size > KEPT
    }

    /** Not the caller's: an effect restarted on the next verse must not cost this one its reading. */
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    /**
     * [url]'s levels, and its voice if [voice]; null if the engine is absent or
     * the bytes hold no MP3 audio. Throws what fetching them throws, and then
     * asks again next time.
     */
    suspend fun of(context: Context, url: String, voice: Boolean): QuietLevels.Levels? {
        val app = context.applicationContext
        val asked = read[url]?.takeIf { it.voice || !voice }
            ?: Asked(voice, scope.async { read(app, url, voice) }).also { read[url] = it }
        try {
            return asked.levels.await()
        } catch (failed: Throwable) {
            if (asked.levels.isCompleted && read[url] === asked) read.remove(url)
            throw failed
        }
    }

    private suspend fun read(context: Context, url: String, voice: Boolean): QuietLevels.Levels? {
        // Off the main thread: the first look loads the library.
        val bytes = withContext(Dispatchers.IO) {
            if (!QuietLevels.available) null else verseBytes(context, url)
        } ?: return null
        return withContext(QuietLevels.dispatcher) {
            QuietMeter.timed(native = true) {
                val levels = QuietLevels.read(bytes, voice = voice)
                levels to (levels?.audioMs ?: 0.0)
            }
        }
    }

    /**
     * The verse's MP3 as the player gets it: through the playback cache, a
     * clip verse with its gapless tag. Blocking; off the main thread.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    internal fun verseBytes(context: Context, url: String): ByteArray {
        val bytes = java.io.ByteArrayOutputStream(512 * 1024)
        val data = RecitationCache.playbackDataSourceFactory(
            context,
            com.beautifulquran.playback.VerseClipDataSource.Factory(
                DefaultHttpDataSource.Factory().setUserAgent("BeautifulQuran/1.0"),
                (context.applicationContext as com.beautifulquran.QuranApp).repository.verseClips,
            ),
        ).createDataSource()
        try {
            data.open(DataSpec(Uri.parse(url)))
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = data.read(buffer, 0, buffer.size)
                if (read < 0) break
                bytes.write(buffer, 0, read)
            }
        } finally {
            data.close()
        }
        return bytes.toByteArray()
    }
}

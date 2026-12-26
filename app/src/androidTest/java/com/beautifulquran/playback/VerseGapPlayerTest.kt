package com.beautifulquran.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The pause between verses against a real ExoPlayer: what the session reports
 * while the silence runs, above all after the queue's last verse.
 */
@RunWith(AndroidJUnit4::class)
class VerseGapPlayerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var exo: ExoPlayer
    private lateinit var player: VerseGapPlayer

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun play(wrapFrom: (Int) -> Int? = { null }) = onMain {
        exo = ExoPlayer.Builder(context).build().apply { pauseAtEndOfMediaItems = true }
        player = VerseGapPlayer(exo, context, gapMs = { GAP_MS }, gapFollows = { true }, wrapFrom = wrapFrom)
        player.setMediaItems(listOf(clip("one"), clip("two")))
        player.prepare()
        player.play()
    }

    @After
    fun tearDown() = onMain { player.release() }.let { }

    private fun session() = onMain {
        Triple(player.currentMediaItemIndex, player.playbackState, player.playWhenReady)
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (!onMain(condition)) {
            check(SystemClock.elapsedRealtime() < deadline) { "timed out: $what" }
            SystemClock.sleep(10)
        }
    }

    private fun awaitLastSilence() = await("silence after the last verse") {
        exo.playbackState == Player.STATE_ENDED
    }

    @Test
    fun theLastVersesSilenceIsNotTheEndYet() {
        play()
        awaitLastSilence()
        SystemClock.sleep(GAP_MS / 3)
        assertEquals(Triple(1, Player.STATE_READY, true), session())
        await("the ending after the silence") { player.playbackState == Player.STATE_ENDED }
    }

    @Test
    fun aPauseInTheLastSilenceStaysOnTheVerseAndPlayFinishes() {
        play()
        awaitLastSilence()
        onMain { player.pause() }
        SystemClock.sleep(GAP_MS * 2)
        assertEquals(Triple(1, Player.STATE_READY, false), session())
        onMain { player.play() }
        await("the ending on play") { player.playbackState == Player.STATE_ENDED }
    }

    @Test
    fun aRepeatTurnsBackOnlyAfterTheSilence() {
        var turned = false
        play(wrapFrom = { ended -> if (ended == 1 && !turned) 0.also { turned = true } else null })
        awaitLastSilence()
        SystemClock.sleep(GAP_MS / 3)
        assertEquals(Triple(1, Player.STATE_READY, true), session())
        await("back at the first verse") { player.currentMediaItemIndex == 0 }
    }

    /** A quarter second of silence: 8 kHz mono PCM in a WAV header. */
    private fun clip(name: String): MediaItem {
        val bytes = 4_000
        val wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(bytes)
        val file = File(context.cacheDir, "gap-$name.wav").apply { writeBytes(wav.array()) }
        return MediaItem.fromUri(Uri.fromFile(file))
    }

    private companion object {
        const val GAP_MS = 1_200L
    }
}

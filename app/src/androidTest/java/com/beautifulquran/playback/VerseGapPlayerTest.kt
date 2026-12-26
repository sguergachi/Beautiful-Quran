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
import org.junit.Assert.assertTrue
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

    /** Every item the player moved to, in order. */
    private val visited = mutableListOf<Int>()
    private var silence: VerseSilence? = null

    private fun play(wrapFrom: (Int) -> Int? = { null }) = onMain {
        exo = ExoPlayer.Builder(context).build().apply {
            pauseAtEndOfMediaItems = true
            addListener(object : Player.Listener {
                override fun onPositionDiscontinuity(
                    old: Player.PositionInfo, new: Player.PositionInfo, reason: Int,
                ) { visited += new.mediaItemIndex }
            })
        }
        player = VerseGapPlayer(
            exo, context, gapMs = { GAP_MS }, gapFollows = { true }, wrapFrom = wrapFrom,
            onSilence = { silence = it },
        )
        player.setMediaItems(listOf(clip(1), clip(2)))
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

    private fun awaitFirstSilence() = await("silence after the first verse") {
        exo.currentMediaItemIndex == 0 && silence != null
    }

    /** The next verse must not be heard on the way back, not even for a moment. */
    @Test
    fun aRepeatPausedInItsSilenceTurnsBackOnPlay() {
        var turned = false
        play(wrapFrom = { ended -> if (ended == 0 && !turned) 0.also { turned = true } else null })
        awaitFirstSilence()
        onMain { player.pause() }
        SystemClock.sleep(GAP_MS * 2)
        assertEquals(Triple(0, Player.STATE_READY, false), session())
        onMain { visited.clear(); player.play() }
        await("the first verse again") { exo.isPlaying && exo.currentPosition in 1L..200L }
        assertEquals(listOf(0), onMain { visited.toList() })
    }

    @Test
    fun aRepeatOfTheLastVersePausedInItsSilenceTurnsBackOnPlay() {
        var turned = false
        play(wrapFrom = { ended -> if (ended == 1 && !turned) 1.also { turned = true } else null })
        awaitLastSilence()
        onMain { player.pause() }
        onMain { visited.clear(); player.play() }
        await("the last verse again") { exo.isPlaying && exo.currentPosition in 1L..200L }
        assertEquals(listOf(1), onMain { visited.toList() })
    }

    @Test
    fun emptyingTheQueueInTheLastSilenceEndsIt() {
        play()
        awaitLastSilence()
        onMain { player.clearMediaItems() }
        SystemClock.sleep(GAP_MS / 3)
        assertEquals(Triple(0, Player.STATE_ENDED, true), session())
        assertEquals(null, onMain { silence })
    }

    @Test
    fun emptyingTheQueueInAnEarlierSilenceEndsIt() {
        play()
        awaitFirstSilence()
        onMain { player.clearMediaItems() }
        SystemClock.sleep(GAP_MS * 2)
        assertEquals(Triple(0, Player.STATE_ENDED, true), session())
        assertEquals(null, onMain { silence })
    }

    /** Left standing, it would keep naming a verse that is being said again. */
    @Test
    fun repeatingOneVerseWithdrawsItsSilence() {
        play()
        onMain { player.repeatMode = Player.REPEAT_MODE_ONE }
        awaitFirstSilence()
        await("the same verse again") { exo.isPlaying && exo.currentPosition in 1L..200L }
        assertEquals(0, onMain { exo.currentMediaItemIndex })
        assertEquals(null, onMain { silence })
    }

    /** The reader lifts the next verse's cover on this clock. */
    @Test
    fun theSilenceSaysWhenItEndsAndIsWithdrawnByAPause() {
        play()
        awaitFirstSilence()
        val endsAt = onMain { silence!!.endsAtMs }
        await("the second verse") { exo.currentMediaItemIndex == 1 }
        val late = SystemClock.elapsedRealtime() - endsAt
        assertTrue("next verse came $late ms after the silence was due to end", late in -50L..500L)
        awaitLastSilence()
        onMain { player.pause() }
        assertEquals(null, onMain { silence })
    }

    /** A quarter second of silence: 8 kHz mono PCM in a WAV header. */
    private fun clip(ayah: Int): MediaItem {
        val bytes = 4_000
        val wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(bytes)
        val file = File(context.cacheDir, "gap-$ayah.wav").apply { writeBytes(wav.array()) }
        return MediaItem.Builder()
            .setMediaId(PlayerController.mediaId(1, ayah, 1))
            .setUri(Uri.fromFile(file))
            .build()
    }

    private companion object {
        const val GAP_MS = 1_200L
    }
}

package com.beautifulquran.playback

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The phone's build of `native/quiet`, held to what the desktop's and the web's say of the same MP3. */
@RunWith(AndroidJUnit4::class)
class VoiceEngineTest {
    private fun bytes(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }

    private fun floats(name: String): FloatArray {
        val kept = ByteBuffer.wrap(bytes(name)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(kept.remaining()).also(kept::get)
    }

    @Test
    fun readsTheMp3AsTheOtherBuildsDo() {
        val tag = ByteBuffer.wrap(bytes("voice.tag")).order(ByteOrder.LITTLE_ENDIAN)
        val rate = tag.getInt()
        val trim = tag.getInt()
        val read = QuietLevels.read(bytes("voice.mp3"), voice = true)!!
        val voice = read.voice!!
        assertEquals(576_000.0 / rate, read.hopMs, 1e-9)
        assertEquals(-trim * 1000.0 / rate, voice.originMs, 1e-9)
        assertArrayEquals(floats("voice.levels"), read.db, 1e-3f)
        assertArrayEquals(floats("voice.hops"), voice.rows, 1e-2f)
    }

    @Test
    fun readsNothingWhereThereIsNoMp3() {
        assertNull(QuietLevels.read(ByteArray(5000), voice = true))
    }
}

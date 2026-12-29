package com.beautifulquran.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the C engine says of a clip in test resources: unit tests cannot load it (tools/test_voice_hops.py writes these). */
internal object EngineVoice {
    fun of(clip: String, hopMs: Double): VoiceHops {
        val bytes = javaClass.getResourceAsStream("/tarji/$clip.hops")!!.use { it.readBytes() }
        val rows = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return VoiceHops(FloatArray(rows.remaining()) { rows.get(it) }, hopMs, 0.0)
    }
}

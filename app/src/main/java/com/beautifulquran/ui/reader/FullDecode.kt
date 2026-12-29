package com.beautifulquran.ui.reader

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.beautifulquran.playback.Tarji
import com.beautifulquran.playback.analysisHopContentMs
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** The ordinary way to a recording's samples, kept only for [QuietMeter] to compare the C engine with. */
internal object FullDecode {
    /** Samples as the Tarjīʿ Lab records them, [hopSamples] to a hop of [hopMs]. */
    class Decoded(val pcm: FloatArray, val hopSamples: Int, val hopMs: Double)

    private class Bytes(private val bytes: ByteArray) : android.media.MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val n = minOf(size, bytes.size - position.toInt())
            System.arraycopy(bytes, position.toInt(), buffer, offset, n)
            return n
        }
        override fun getSize(): Long = bytes.size.toLong()
        override fun close() = Unit
    }

    /** A full MediaCodec decode of [bytes], decimated as the tap does. Blocking. */
    internal fun decodeBytes(bytes: ByteArray): Decoded? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(Bytes(bytes))
            val trackIndex = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val decimator = Decimator()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var idle = 0
            while (!outputDone) {
                var progressed = false
                // Never wait on one side while the other has work: a wait per
                // frame made a verse take seconds that decodes in a blink.
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(0)
                    if (inIndex >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(inIndex)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        progressed = true
                    }
                }
                while (true) {
                    val outIndex = decoder.dequeueOutputBuffer(info, 0)
                    if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        sampleRate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        continue
                    }
                    if (outIndex < 0) break
                    val pcm = decoder.getOutputBuffer(outIndex)!!
                    pcm.position(info.offset).limit(info.offset + info.size)
                    pcm.order(ByteOrder.LITTLE_ENDIAN)
                    decimator.configure(sampleRate)
                    while (pcm.remaining() >= 2 * channels) {
                        decimator.add(pcm.short / 32768f)
                        pcm.position(pcm.position() + 2 * (channels - 1))
                    }
                    decoder.releaseOutputBuffer(outIndex, false)
                    progressed = true
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                        break
                    }
                }
                if (progressed) {
                    idle = 0
                } else {
                    // Both sides busy: the decoder is working. Yield briefly.
                    Thread.sleep(1)
                    if (++idle > 5_000) break // a decoder that never ends: keep what it gave
                }
            }
            return decimator.finish()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /** The tap's own decimation ([VoiceEnergy.onPcm16]): first channel, block mean. */
    internal class Decimator {
        private var step = 0
        private var sourceRate = 0
        private var sum = 0f
        private var n = 0
        private var out = FloatArray(1 shl 16)
        private var size = 0

        fun configure(sampleRate: Int) {
            if (sourceRate != 0) return
            sourceRate = sampleRate
            step = maxOf(1, sampleRate / Tarji.SAMPLE_RATE)
        }

        fun add(sample: Float) {
            sum += sample
            if (++n < step) return
            if (size == out.size) out = out.copyOf(size * 2)
            out[size++] = sum / step
            sum = 0f
            n = 0
        }

        fun finish(): Decoded? {
            if (sourceRate == 0 || size == 0) return null
            val hopSamples = ((sourceRate / step) * (Tarji.HOP_MS / 1000f)).roundToInt().coerceAtLeast(1)
            return Decoded(out.copyOf(size), hopSamples, analysisHopContentMs(sourceRate, step, hopSamples))
        }
    }
}

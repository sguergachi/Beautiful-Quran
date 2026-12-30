package com.beautifulquran.ui.reader

import com.beautifulquran.playback.Tarji
import com.beautifulquran.playback.TarjiDetectorMode
import com.beautifulquran.playback.VoiceJudge
import com.beautifulquran.tarjilab.TarjiLabKnobs

/** Plain samples, measured by [Tarji] itself: a check's recording, where the app has the engine's. */
internal class Decoded(val pcm: FloatArray, val hopSamples: Int, override val hopMs: Double) : VoiceJudge.Heard {
    private val scratch = FloatArray(hopSamples)
    override val hops get() = pcm.size / hopSamples
    override val originMs get() = 0.0
    override fun feed(detector: Tarji, hop: Int) {
        detector.hopSamples = hopSamples
        pcm.copyInto(scratch, 0, hop * hopSamples, (hop + 1) * hopSamples)
        detector.onSamples8k(scratch)
    }
}

/** The lines the reader draws across [windows] of [audio]. */
internal fun linesOf(
    audio: VoiceJudge.Heard,
    knobs: TarjiLabKnobs,
    windows: List<TarjiVersePulse.Window>,
    mode: TarjiDetectorMode = TarjiDetectorMode.Current,
    reciterId: Int = 0,
    wanted: () -> Boolean = { true },
): List<FloatArray> = TarjiVersePulse.lines(VoiceJudge.judge(audio, knobs, mode, reciterId, wanted).voice, windows)

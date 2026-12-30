@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.ui

import com.beautifulquran.domain.InkKnobs
import com.beautifulquran.domain.JsWashClock
import com.beautifulquran.domain.newObject
import com.beautifulquran.domain.segmentsOf
import com.beautifulquran.domain.wordOf
import com.beautifulquran.playback.TarjiDetectorMode
import com.beautifulquran.playback.VerseVoice
import com.beautifulquran.playback.VoiceHops
import com.beautifulquran.playback.VoiceJudge
import com.beautifulquran.playback.VoiceTrack
import com.beautifulquran.tarjilab.SHIPPED_TARJI_KNOBS
import com.beautifulquran.tarjilab.TarjiLabKnobs
import com.beautifulquran.ui.reader.SpokenLight
import com.beautifulquran.ui.reader.VerseLight
import com.beautifulquran.ui.reader.heldFromMs
import com.beautifulquran.ui.reader.verseBeatMs
import com.beautifulquran.ui.theme.lightink.LIGHT_INK_HOT_ORANGE
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import com.beautifulquran.ui.theme.lightink.lightInkHeat

/*
 * The voice as light, for the web: a verse is judged in a worker, and its words
 * look up their light on the page.
 */

private fun knobsOf(reciterId: Int): TarjiLabKnobs = SHIPPED_TARJI_KNOBS[reciterId] ?: TarjiLabKnobs()

/**
 * What [reciterId]'s voice does through a verse the engine has read ([VoiceHops]),
 * as an object a worker can post: a [VoiceTrack], its booleans as bytes.
 */
@JsExport
fun judgeVoice(rows: FloatArray, hopMs: Double, originMs: Double, reciterId: Int): dynamic {
    val track = VoiceJudge.judge(
        VoiceJudge.Measured(VoiceHops(rows, hopMs, originMs)), knobsOf(reciterId), TarjiDetectorMode.DEFAULT, reciterId,
    ).track
    val o = newObject()
    o.hopMs = track.hopMs
    o.originMs = track.originMs
    o.rms = track.rms
    o.pitchHz = track.pitchHz
    o.pitchLeadHops = track.pitchLeadHops
    o.voiced = bytesOf(track.voiced)
    o.rateHz = track.rateHz
    o.usesAmplitude = bytesOf(track.usesAmplitude)
    o.gain = track.gain
    o.eventStart = track.eventStart
    return o
}

private fun bytesOf(flags: BooleanArray) = ByteArray(flags.size) { if (flags[it]) 1 else 0 }

private fun flagsOf(bytes: ByteArray) = BooleanArray(bytes.size) { bytes[it].toInt() != 0 }

private class ReciterKnobs(override val glintBrightness: Float, override val activeLightInk: LightInkTuning?) : InkKnobs

/** [VerseLight] of a [judgeVoice] track, over the verse's word timings. */
@JsExport
class JsVerseLight(track: dynamic, segments: Array<dynamic>, reciterId: Int) {
    internal val light = VerseLight(VerseVoice(VoiceTrack(
        track.hopMs as Double, track.originMs as Double,
        track.rms.unsafeCast<FloatArray>(), track.pitchHz.unsafeCast<FloatArray>(), track.pitchLeadHops.unsafeCast<FloatArray>(),
        flagsOf(track.voiced.unsafeCast<ByteArray>()), track.rateHz.unsafeCast<FloatArray>(),
        flagsOf(track.usesAmplitude.unsafeCast<ByteArray>()), track.gain.unsafeCast<FloatArray>(),
        track.eventStart.unsafeCast<IntArray>(),
    )), segmentsOf(segments))
    private val brightness = knobsOf(reciterId).glintBrightness
    private val lightInk = ReciterKnobs(brightness, InkKnobs.lightInk)
    private val plain = ReciterKnobs(brightness, null)

    internal fun knobs(lightInk: Boolean): InkKnobs = if (lightInk) this.lightInk else plain
}

/** The reciter's beat through a verse, or null where nothing sets one ([verseBeatMs]). */
@JsExport
fun voiceBeatMs(words: Array<dynamic>, segments: Array<dynamic>): Double? =
    verseBeatMs(words.map { wordOf(it) }, segmentsOf(segments))?.toDouble()

/** When the reciter begins to hold a letter of [arabic], said over [clock]; null where nothing is held. */
@JsExport
fun voiceHeldFromMs(arabic: String, clock: JsWashClock, beatMs: Double?, stops: Boolean, prevArabic: String?): Double? =
    heldFromMs(arabic, clock.window, beatMs?.toFloat(), stops, prevArabic)?.toDouble()

/** [SpokenLight]: one saying of the word at [position], over [clock]. */
@JsExport
class JsSpokenLight(position: Int, clock: JsWashClock, speed: Double, heldFromMs: Double?) {
    private val spoken = SpokenLight(position, clock.window, speed.toFloat(), heldFromMs?.toFloat())

    val level: Double get() = spoken.level.toDouble()
    val heat: Double get() = spoken.heat.toDouble()

    /**
     * Brings [level] and [heat] to [heardMs] of the recording. [active] or
     * drying; [light] null while the verse's voice is not yet known; without
     * [lightInk], as the plain glimmer has it.
     */
    fun hear(light: JsVerseLight?, heardMs: Double, active: Boolean, lightInk: Boolean) {
        if (light == null) {
            spoken.graph(null, InkKnobs)
            return
        }
        val knobs = light.knobs(lightInk)
        val graph = if (spoken.moves(active, knobs)) spoken.graph(light.light, knobs) else null
        if (graph == null) spoken.rest() else spoken.hear(graph, heardMs.toFloat(), knobs)
    }
}

/** How far the voice's [climb] takes a light toward white, or a repeat's toward [inkHotOrange]. */
@JsExport
fun inkHeat(climb: Double, repeat: Boolean): Double = lightInkHeat(climb.toFloat(), repeat).toDouble()

/** The gold of a repeat's own flame, `0xRRGGBB`. */
@JsExport
val inkHotOrange: Int = (LIGHT_INK_HOT_ORANGE and 0xFFFFFF).toInt()

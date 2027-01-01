@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word

/** The web's live tuning object, read as [InkKnobs]. Knobs it does not have keep their shipped values. */
private class JsInkKnobs(private val tuning: () -> dynamic) : InkKnobs {
    private val o: dynamic get() = tuning()

    override val upcomingAlpha: Float get() = (o.upcomingAlpha as Double).toFloat()
    override val inkFadeMs: Int get() = o.inkFadeMs as Int
    override val ayahMarkFadeMs: Int get() = o.ayahMarkFadeMs as Int
    override val recessMs: Int get() = o.recessMs as Int
    override val minSweepMs: Int get() = o.minSweepMs as Int
    override val maxSweepMs: Int get() = o.maxSweepMs as Int
    override val glossFadeMinMs: Int get() = o.glossFadeMinMs as Int
    override val tempoSweepLetters: Float get() = (o.tempoSweepLetters as Double).toFloat()
    override val repeatSweepMs: Int get() = o.repeatSweepMs as Int
    override val repeatFadeOutMs: Int get() = o.repeatFadeOutMs as Int
    override val glintFadeMs: Int get() = o.glintFadeMs as Int
    override val washFeather: Float get() = (o.washFeather as Double).toFloat()
    override val sweepEaseX1: Float get() = (o.sweepEaseX1 as Double).toFloat()
    override val sweepEaseY1: Float get() = (o.sweepEaseY1 as Double).toFloat()
    override val sweepEaseX2: Float get() = (o.sweepEaseX2 as Double).toFloat()
    override val sweepEaseY2: Float get() = (o.sweepEaseY2 as Double).toFloat()
    override val tajweedPacing: Boolean get() = o.tajweedPacing as Boolean
    override val pacedFeather: Float get() = (o.pacedFeather as Double).toFloat()
    override val holdMadd: Boolean get() = o.holdMadd as Boolean
    override val holdGhunnah: Boolean get() = o.holdGhunnah as Boolean
    override val holdWaqf: Boolean get() = o.holdWaqf as Boolean
    override val holdConnect: Boolean get() = o.holdConnect as Boolean
    override val silenceGate: Boolean get() = o.silenceGate as Boolean
    override val waslByVoice: Boolean get() = o.waslByVoice as Boolean
    override val waslPrefixMs: Int get() = o.waslPrefixMs as Int
    override val waslHandoff: Float get() = (o.waslHandoff as Double).toFloat()
    override val cruiseCap: Float get() = (o.cruiseCap as Double).toFloat()
    override val waqfShare: Float get() = (o.waqfShare as Double).toFloat()
    override val waqfLengthScale: Float get() = (o.waqfLengthScale as Double).toFloat()
    override val holdCreep: Float get() = (o.holdCreep as Double).toFloat()

    /** The web cannot hear a closing word's hold ([TajweedPacing.Voice]), so its cap stays on. */
    override val waqfByVoice: Boolean get() = false
}

/** The shipped tuning, as the web's `InkTuning`. */
@JsExport
fun inkTuningDefaults(): dynamic {
    val o = newObject()
    o.upcomingAlpha = InkKnobs.upcomingAlpha.toDouble()
    o.inkFadeMs = InkKnobs.inkFadeMs
    o.ayahMarkFadeMs = InkKnobs.ayahMarkFadeMs
    o.recessMs = InkKnobs.recessMs
    o.minSweepMs = InkKnobs.minSweepMs
    o.maxSweepMs = InkKnobs.maxSweepMs
    o.glossFadeMinMs = InkKnobs.glossFadeMinMs
    o.tempoSweepLetters = InkKnobs.tempoSweepLetters.toDouble()
    o.repeatSweepMs = InkKnobs.repeatSweepMs
    o.repeatFadeOutMs = InkKnobs.repeatFadeOutMs
    o.rewindPulse = InkKnobs.rewindPulse
    o.rewindFeather = InkKnobs.rewindFeather.toDouble()
    o.rewindMinWords = InkKnobs.rewindMinWords
    o.rewindLandMs = InkKnobs.rewindLandMs
    o.rewindEaseIn = InkKnobs.rewindEaseIn.toDouble()
    o.glintFadeMs = InkKnobs.glintFadeMs
    o.washFeather = InkKnobs.washFeather.toDouble()
    o.sweepEaseX1 = InkKnobs.sweepEaseX1.toDouble()
    o.sweepEaseY1 = InkKnobs.sweepEaseY1.toDouble()
    o.sweepEaseX2 = InkKnobs.sweepEaseX2.toDouble()
    o.sweepEaseY2 = InkKnobs.sweepEaseY2.toDouble()
    o.tajweedPacing = InkKnobs.tajweedPacing
    o.englishLeadMs = InkKnobs.englishLeadMs.toDouble()
    o.openingFadeMs = InkKnobs.openingFadeMs.toDouble()
    o.pacedFeather = InkKnobs.pacedFeather.toDouble()
    o.holdMadd = InkKnobs.holdMadd
    o.holdGhunnah = InkKnobs.holdGhunnah
    o.holdWaqf = InkKnobs.holdWaqf
    o.holdConnect = InkKnobs.holdConnect
    o.silenceGate = InkKnobs.silenceGate
    o.waslByVoice = InkKnobs.waslByVoice
    o.waslPrefixMs = InkKnobs.waslPrefixMs
    o.waslHandoff = InkKnobs.waslHandoff.toDouble()
    o.cruiseCap = InkKnobs.cruiseCap.toDouble()
    o.waqfShare = InkKnobs.waqfShare.toDouble()
    o.waqfLengthScale = InkKnobs.waqfLengthScale.toDouble()
    o.holdCreep = InkKnobs.holdCreep.toDouble()
    return o
}

/** The lit word, as far as the ink reads it. */
private fun activeWordOf(o: dynamic): ActiveWord? {
    if (o == null) return null
    val durationMs = (o.durationMs as Double).toLong()
    return ActiveWord(
        ayah = o.ayah as Int,
        wordPosition = o.wordPosition as Int,
        durationMs = durationMs,
        spokenMs = (o.spokenMs as? Double)?.toLong() ?: durationMs,
        nextWordPosition = o.nextWordPosition as? Int,
        nextDurationMs = (o.nextDurationMs as? Double)?.toLong(),
        isRepeat = o.isRepeat as Boolean,
        highWater = o.highWater as Int,
        repeatStart = o.repeatStart as Int,
        finished = o.finished == true,
    )
}

private fun leadOf(o: dynamic): InkPolicy.ShortWordLead? =
    if (o == null) null
    else InkPolicy.ShortWordLead(o.borrowMs as Int, (o.share as Double).toFloat(), (o.reach as Double).toFloat())

/**
 * [InkPolicy] for the web. [tuning] returns the live tuning object, [leadMs] the
 * live word lead and [ease] runs the wash's easing. States cross by name.
 */
@JsExport
class JsInkPolicy(tuning: () -> dynamic, leadMs: () -> Double, ease: (Double) -> Double) {
    private val live = JsInkKnobs(tuning)
    private val policy = object : InkPolicy() {
        override val knobs = live
        override val leadMs: Int get() = leadMs().toInt()
        override fun sweepEase(u: Float): Float = ease(u.toDouble()).toFloat()
    }

    fun inkAlpha(state: String): Double = policy.inkAlpha(InkPolicy.State.valueOf(state)).toDouble()

    fun wordState(position: Int, activeWord: dynamic, isActiveAyah: Boolean, dimmed: Boolean): String =
        policy.wordState(position, activeWordOf(activeWord), isActiveAyah, dimmed).name

    fun inRepeatChain(position: Int, activeWord: dynamic): Boolean =
        policy.inRepeatChain(position, activeWordOf(activeWord))

    fun minSweepFloorMs(): Int = policy.minSweepFloorMs()

    fun sweepMs(activeWord: dynamic, playbackSpeed: Double): Int? =
        policy.sweepMs(activeWordOf(activeWord), playbackSpeed.toFloat())

    fun nextSweepMs(activeWord: dynamic, playbackSpeed: Double): Int? =
        policy.nextSweepMs(activeWordOf(activeWord), playbackSpeed.toFloat())

    fun tempoSweepMs(sweepMs: Int?, arabic: String?, paced: Boolean): Int? =
        policy.tempoSweepMs(sweepMs, arabic, paced)

    /** `{ borrowMs, share, reach }`, or null. */
    fun shortWordLead(
        activeSweepMs: Int?,
        activePaced: Boolean,
        activeRepeat: Boolean,
        nextArabic: String?,
        nextSweepMs: Int?,
        nextPaced: Boolean,
        connected: Boolean,
    ): dynamic {
        val lead = policy.shortWordLead(
            activeSweepMs, activePaced, activeRepeat, nextArabic, nextSweepMs, nextPaced, connected,
        ) ?: return null
        val o = newObject()
        o.borrowMs = lead.borrowMs
        o.share = lead.share.toDouble()
        o.reach = lead.reach.toDouble()
        return o
    }

    fun leadAt(lead: dynamic, u: Double): Double = policy.leadAt(leadOf(lead)!!, u.toFloat()).toDouble()

    fun visualSweepMs(sweepMs: Int?, arabic: String?, paced: Boolean, ledIn: Boolean, lending: dynamic): Int? =
        policy.visualSweepMs(sweepMs, arabic, paced, ledIn, leadOf(lending))

    fun glossMinWordMs(sweepWallMs: Int?, leadShare: Double): Int =
        policy.glossMinWordMs(sweepWallMs, leadShare.toFloat())

    fun glossFade(u: Double): Double = policy.glossFade(u.toFloat()).toDouble()

    fun glossFadeInverse(v: Double): Double = policy.glossFadeInverse(v.toFloat()).toDouble()

    fun paces(arabic: String, isAyahFinal: Boolean, prevArabic: String?): Boolean =
        policy.paces(arabic, isAyahFinal, prevArabic)

    fun pacing(
        arabic: String,
        activeWord: dynamic,
        isAyahFinal: Boolean,
        prevArabic: String?,
        feather: Double,
        nextArabic: String?,
        voicedMs: Double,
        beatMs: Double?,
    ): JsPacingCurve? =
        policy.pacing(arabic, activeWordOf(activeWord)!!, isAyahFinal, prevArabic,
            voice = TajweedPacing.Voice(voicedMs.toFloat(), beatMs?.toFloat()),
            feather = feather.toFloat(), nextArabic = nextArabic)
            ?.let(::JsPacingCurve)

    /** Null where the plain clock is soon enough ([InkPolicy.washOpening]). */
    fun washOpening(voicedMs: Double, start: Double): JsWashOpening? =
        policy.washOpening(voicedMs.toLong(), start.toFloat())?.let(::JsWashOpening)

    internal fun englishTempo(words: List<Word>, segments: List<Segment>, pauses: List<AudibleSilence>) =
        policy.englishTempo(words, segments, pauses)

    fun unseenShare(paced: Boolean): Double = policy.unseenShare(paced).toDouble()

    fun heldLetterProgress(prefixFraction: Double): Double =
        policy.heldLetterProgress(prefixFraction.toFloat()).toDouble()

    fun glinting(state: String): Boolean = policy.glinting(InkPolicy.State.valueOf(state))

    fun prefaceState(isActive: Boolean, dimmed: Boolean): String = policy.prefaceState(isActive, dimmed).name

    fun prefaceWashProgress(positionMs: Double, durationMs: Double, segments: Array<dynamic>?): Double =
        policy.prefaceWashProgress(positionMs.toLong(), durationMs.toLong(), segments?.let(::segmentsOf)).toDouble()

    fun prefaceRampProgress(positionMs: Double, durationMs: Double): Double =
        policy.prefaceRampProgress(positionMs.toLong(), durationMs.toLong()).toDouble()

    fun prefaceFeather(): Double = policy.prefaceFeather().toDouble()
}

/** [InkPolicy.WashOpening] for the web. */
@JsExport
class JsWashOpening internal constructor(private val opening: InkPolicy.WashOpening) {
    fun at(linear: Double): Double = opening.at(linear.toFloat()).toDouble()
}

@JsExport
val INK_CHROME_RECEDE_MS: Int = InkPolicy.CHROME_RECEDE_MS

@JsExport
val INK_MEETING_BLOOM_MS: Int = InkPolicy.MEETING_BLOOM_MS

@JsExport
val INK_MIN_MEETING_MS: Double = InkPolicy.MIN_MEETING_MS.toDouble()

@JsExport
val INK_HELD_LETTER_FEATHER: Double = InkPolicy.HELD_LETTER_FEATHER.toDouble()

@JsExport
val INK_PREFACE_WASH_SETTLE_FRACTION: Double = InkPolicy.PREFACE_WASH_SETTLE_FRACTION.toDouble()

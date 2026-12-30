@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

/** [TajweedPacing.Curve] for the web. */
@JsExport
class JsPacingCurve internal constructor(internal val curve: TajweedPacing.Curve) {
    val letterCount: Int get() = curve.letterCount
    val hasStrongHold: Boolean get() = curve.hasStrongHold

    fun at(t: Double): Double = curve.at(t.toFloat()).toDouble()
    fun atLetters(t: Double): Double = curve.atLetters(t.toFloat()).toDouble()
    fun forWash(feather: Double): JsPacingCurve = JsPacingCurve(curve.forWash(feather.toFloat()))
    fun cutTo(share: Double): JsPacingCurve = JsPacingCurve(curve.cutTo(share.toFloat()))
    fun tempo(strength: Double, spokenFraction: Double): JsPacingCurve =
        JsPacingCurve(curve.tempo(strength.toFloat(), spokenFraction.toFloat()))
}

/** A `Partial<Hold>`: what is left out keeps [TajweedPacing.Hold]'s default. */
internal fun holdOf(o: dynamic): TajweedPacing.Hold {
    val shipped = TajweedPacing.Hold()
    return TajweedPacing.Hold(
        madd = (o.madd as? Boolean) ?: shipped.madd,
        ghunnah = (o.ghunnah as? Boolean) ?: shipped.ghunnah,
        waqf = (o.waqf as? Boolean) ?: shipped.waqf,
        connect = (o.connect as? Boolean) ?: shipped.connect,
        isAyahFinal = (o.isAyahFinal as? Boolean) ?: shipped.isAyahFinal,
        cruiseCap = (o.cruiseCap as? Double)?.toFloat() ?: shipped.cruiseCap,
        waqfShare = (o.waqfShare as? Double)?.toFloat() ?: shipped.waqfShare,
        waqfLengthScale = (o.waqfLengthScale as? Double)?.toFloat() ?: shipped.waqfLengthScale,
        creep = (o.creep as? Double)?.toFloat() ?: shipped.creep,
        maddAaridWaqf = (o.maddAaridWaqf as? Boolean) ?: shipped.maddAaridWaqf,
    )
}

@JsExport
fun tajweedCurve(arabic: String, spokenFraction: Double, hold: dynamic, prevArabic: String?): JsPacingCurve? =
    TajweedPacing.curve(arabic, spokenFraction.toFloat(), holdOf(hold), prevArabic)?.let(::JsPacingCurve)

@JsExport
fun tajweedVoicedLetters(arabic: String): Int = TajweedPacing.voicedLetters(arabic)

/** The connected opening letter's share of its word, or null when the pair does not connect. */
@JsExport
fun tajweedConnectionPrefix(prevArabic: String, arabic: String): Double? =
    TajweedPacing.connection(prevArabic, arabic)?.prefixFraction?.toDouble()

@JsExport
fun tajweedConnectionAt(t: Double, prefixStart: Double, completion: Double): Double =
    TajweedPacing.Connection(0f).at(t.toFloat(), prefixStart.toFloat(), completion.toFloat()).toDouble()

@JsExport
fun tajweedConnectionDefaultAt(t: Double): Double = TajweedPacing.Connection(0f).at(t.toFloat()).toDouble()

@JsExport
fun tajweedWaslPrefixStart(sweepMs: Double, minPrefixMs: Double): Double =
    TajweedPacing.waslPrefixStart(sweepMs.toInt(), minPrefixMs.toFloat()).toDouble()

@JsExport
fun tajweedWaslPrefixCompletion(sweepMs: Double, minPrefixMs: Double, maxCompletion: Double): Double =
    TajweedPacing.waslPrefixCompletion(sweepMs.toInt(), minPrefixMs.toFloat(), maxCompletion.toFloat()).toDouble()

@JsExport
val TAJWEED_DEFAULT_WASL_PREFIX_MS: Double = TajweedPacing.DEFAULT_WASL_PREFIX_MS.toDouble()

@JsExport
val TAJWEED_DEFAULT_WASL_HANDOFF: Double = TajweedPacing.DEFAULT_WASL_HANDOFF.toDouble()

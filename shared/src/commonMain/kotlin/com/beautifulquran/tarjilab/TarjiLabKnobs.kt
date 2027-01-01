package com.beautifulquran.tarjilab

import com.beautifulquran.playback.Tarji
import kotlinx.serialization.Serializable

/**
 * Per-reciter detector knobs and visual glint scale. Detector fields mirror
 * [Tarji] for offline replay; brightness applies only to paint.
 */
@Serializable
data class TarjiLabKnobs(
    val maxTremoloHz: Float = Tarji.MAX_TREMOLO_HZ,
    val minTremoloHz: Float = Tarji.MIN_TREMOLO_HZ,
    val holdMinMs: Float = Tarji.HOLD_MIN_MS.toFloat(),
    val minTremoloDepth: Float = Tarji.MIN_TREMOLO_DEPTH,
    val minPeriodicity: Float = Tarji.MIN_PERIODICITY,
    /** Quietest voice (RMS) a reverberation may open on; 0 is no threshold. */
    val minVolume: Float = Tarji.MIN_VOLUME,
    /** Recording method only: how dramatic a reverberation must be (`TarjiDrama`). */
    val minDrama: Float = Tarji.MIN_DRAMA,
    val maxPitchDrift: Float = Tarji.MAX_PITCH_DRIFT,
    val attackMs: Float = Tarji.ATTACK_MS,
    val releaseMs: Float = Tarji.RELEASE_MS,
    /** Visual scale only; never changes the detector or measured trace. */
    val glintBrightness: Float = 1f,
) {
    /** Apply onto a fresh detector — the analysis entry point. */
    fun applyTo(detector: Tarji) {
        detector.maxTremoloHz = maxTremoloHz
        detector.minTremoloHz = minTremoloHz
        detector.holdMinMs = holdMinMs
        detector.minTremoloDepth = minTremoloDepth
        detector.minPeriodicity = minPeriodicity
        detector.minVolume = minVolume
        detector.minDrama = minDrama
        detector.maxPitchDrift = maxPitchDrift
        detector.attackMs = attackMs
        detector.releaseMs = releaseMs
    }

    companion object
}

/**
 * Exact settings exported in tarji_7_2_14_w16.json (Hani Ar-Rifai). They
 * replace the ones tuned on 1:7 w9 alone, and pulse harder on both captures.
 */
val HANI_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.3f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1200f,
    minTremoloDepth = 0.12308814f,
    minPeriodicity = 0.15000004f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Settings exported in tarji_20_19_29_w10.json (Tawfeek As-Sawaigh, صَبِيّٗا in
 * 19:29, which they keep plain), but for the drama bar: the Lab it was set in
 * scored the word .59, where the reader, hearing the whole verse, scores it
 * .69. They replace the ones tuned on 114:2 w2.
 */
val TAWFEEK_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1091.9097f,
    minTremoloDepth = 0.03236772f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.16902551f,
    minDrama = 0.71f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_24_3_7_w36.json (Fares Abbad, ءَامَنَّا in
 * 3:7).
 */
val FARES_ABBAD_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 643.6617f,
    minTremoloDepth = 0.010000005f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.094565704f,
    minDrama = 0.42149037f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_4_5_2_w14.json (Mohamed Siddiq
 * El-Minshawi, ٱلۡقَلَـٰٓئِدَ in 5:2).
 */
val MINSHAWI_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.3f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1200f,
    minTremoloDepth = 0.17320012f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.13432698f,
    minDrama = 0.6526212f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Settings exported in tarji_9_37_8_w9.json (Yasser Al-Dosari, جَانِبٖ in
 * 37:8), but for the drama bar: his three quick turns there measure half a
 * second now that a tremble is found from where it begins to where it ends,
 * not the second around it, and score .49 where they scored .57.
 */
val DOSARI_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1041.0731f,
    minTremoloDepth = 0.045600593f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.01f,
    minDrama = 0.47f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_1_2_51_w8.json (Mishary Rashid Alafasy,
 * ٱلۡعِجۡلَ in 2:51, which they keep plain).
 */
val ALAFASY_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1200f,
    minTremoloDepth = 0.12308814f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.08432699f,
    minDrama = 0.60122895f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/** The knobs each tuned reciter ships with; every other has [TarjiLabKnobs]'s own. */
val SHIPPED_TARJI_KNOBS: Map<Int, TarjiLabKnobs> = mapOf(
    1 to ALAFASY_TUNING,
    4 to MINSHAWI_TUNING,
    7 to HANI_TUNING,
    9 to DOSARI_TUNING,
    20 to TAWFEEK_TUNING,
    24 to FARES_ABBAD_TUNING,
)

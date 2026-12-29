@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

/**
 * JS/TS facade for the Phase-1 KMP pilot modules.
 *
 * Pure common code keeps Kotlin `Long` and `internal` visibility untouched;
 * this thin `jsMain` surface exposes flat ES-module functions using JS
 * `number` (`Double`/`Int`), `boolean`, `string`, and `Float64Array`
 * (`DoubleArray`) — avoiding `BigInt` and boxed collection overhead across
 * the Kotlin/JS boundary (docs/KOTLIN_MULTIPLATFORM_PLAN.md §3).
 */

// ---- ReciterSync ----

@JsExport
val RECITER_HANI_AR_RIFAI_ID: Int = ReciterSync.HANI_AR_RIFAI_ID

@JsExport
val RECITER_HANI_ADVANCE_MS: Double = ReciterSync.HANI_ADVANCE_MS.toDouble()

@JsExport
val RECITER_YASSER_AL_DOSARI_ID: Int = ReciterSync.YASSER_AL_DOSARI_ID

@JsExport
val RECITER_YASSER_ADVANCE_MS: Double = ReciterSync.YASSER_ADVANCE_MS.toDouble()

@JsExport
val RECITER_TAWFEEK_AS_SAWAIGH_ID: Int = ReciterSync.TAWFEEK_AS_SAWAIGH_ID

@JsExport
val RECITER_TAWFEEK_ADVANCE_MS: Double = ReciterSync.TAWFEEK_ADVANCE_MS.toDouble()

@JsExport
val RECITER_OWN_ALIGNMENT_FIRST_ID: Int = ReciterSync.OWN_ALIGNMENT_IDS.first

@JsExport
val RECITER_OWN_ALIGNMENT_LAST_ID: Int = ReciterSync.OWN_ALIGNMENT_IDS.last

@JsExport
val RECITER_OWN_ALIGNMENT_ADVANCE_MS: Double = ReciterSync.OWN_ALIGNMENT_ADVANCE_MS.toDouble()

@JsExport
val RECITER_PHONEME_ALIGNED_IDS: IntArray = ReciterSync.PHONEME_ALIGNED_IDS.toIntArray()

@JsExport
val RECITER_PHONEME_ALIGNED_ADVANCE_MS: Double = ReciterSync.PHONEME_ALIGNED_ADVANCE_MS.toDouble()

@JsExport
fun reciterHighlightAdvanceMs(reciterId: Int): Double =
    ReciterSync.highlightAdvanceMs(reciterId).toDouble()

// ---- Basmalah ----

@JsExport
val BASMALAH_UTHMANI_TEXT: String = BASMALAH_UTHMANI

@JsExport
val BASMALAH_SURAH_WITHOUT: Int = SURAH_WITHOUT_BASMALAH

@JsExport
val BASMALAH_PLAYLIST_AYAH_ID: Int = BASMALAH_PLAYLIST_AYAH

@JsExport
val BASMALAH_WORD_COUNT_VALUE: Int = BASMALAH_WORD_COUNT

@JsExport
val BASMALAH_SURAH_FATIHA_ID: Int = SURAH_FATIHA

@JsExport
fun basmalahSurahOpensWithPreface(surahId: Int): Boolean =
    surahOpensWithBasmalahPreface(surahId)

// ---- WaslByVoice ----

@JsExport
val WASL_JUNCTION_MS_VALUE: Double = WaslByVoice.JUNCTION_MS.toDouble()

@JsExport
val WASL_BREATH_MS_VALUE: Double = WaslByVoice.BREATH_MS.toDouble()

@JsExport
fun waslStopped(
    boundaryMs: Double,
    pauseStarts: DoubleArray,
    pauseEnds: DoubleArray,
    marked: Boolean,
): Boolean {
    require(pauseStarts.size == pauseEnds.size) {
        "pauseStarts (${pauseStarts.size}) and pauseEnds (${pauseEnds.size}) must have equal length"
    }
    val pauses = ArrayList<AudibleSilence>(pauseStarts.size)
    for (i in pauseStarts.indices) {
        pauses.add(AudibleSilence(pauseStarts[i].toLong(), pauseEnds[i].toLong()))
    }
    return WaslByVoice.stopped(boundaryMs.toLong(), pauses, marked)
}

// ---- OutputLatency ----

@JsExport
val OUTPUT_NON_BLUETOOTH_LEAD_MS: Double = OutputLatency.NON_BLUETOOTH_LEAD_MS.toDouble()

@JsExport
fun outputRouteLeadMs(bluetoothOutput: Boolean): Double =
    OutputLatency.routeLeadMs(bluetoothOutput).toDouble()

@JsExport
fun outputMediaLagMs(additionalLagMs: Double?, playbackSpeed: Double): Double =
    OutputLatency.mediaLagMs(additionalLagMs?.toLong(), playbackSpeed.toFloat()).toDouble()

@JsExport
fun outputHeardMs(mediaPositionMs: Double, latencyMs: Double): Double =
    OutputLatency.heardMs(mediaPositionMs.toLong(), latencyMs.toLong()).toDouble()

@JsExport
fun outputHighlightMs(
    mediaPositionMs: Double,
    latencyMs: Double,
    leadMs: Double = 0.0,
    leadNotBeforeMs: Double? = null,
    openingWordMs: Double = 0.0,
    openingFadeMs: Double = 0.0,
): Double = OutputLatency.highlightMs(
    mediaPositionMs = mediaPositionMs.toLong(),
    latencyMs = latencyMs.toLong(),
    leadMs = leadMs.toLong(),
    leadNotBeforeMs = leadNotBeforeMs?.toLong(),
    openingWordMs = openingWordMs.toLong(),
    openingFadeMs = openingFadeMs.toLong(),
).toDouble()

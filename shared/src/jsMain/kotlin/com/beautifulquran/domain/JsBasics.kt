@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

/**
 * What the web imports from this module (`@bq/shared`), wrapped by
 * `web/src/shared/`. Here: constants and small helpers; the other `Js*.kt`
 * files hold one engine each.
 *
 * Common code keeps Kotlin's own types. This layer translates: `Long` becomes
 * `number` (a JS `BigInt` would infect every caller), lists become arrays and
 * data classes become plain objects, typed by the TypeScript wrapper.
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
fun waslMarksStop(arabic: String): Boolean = WaslByVoice.marksStop(arabic)

@JsExport
fun waslStopped(boundaryMs: Double, pauses: Array<dynamic>, marked: Boolean): Boolean =
    WaslByVoice.stopped(boundaryMs.toLong(), pauses.map(::silenceOf), marked)

/** [words] and [segments] are the reader's own `Word` and `Segment` objects. */
@JsExport
fun waslStopBoundaries(words: Array<dynamic>, segments: Array<dynamic>): DoubleArray =
    WaslByVoice.stopBoundaries(words.map(::wordOf), segments.map(::segmentOf))
        .map(Long::toDouble).toDoubleArray()

// ---- OutputLatency ----

@JsExport
fun outputWordLeadMs(): Double = OutputLatency.WORD_LEAD_MS.toDouble()

@JsExport
fun outputNonBluetoothLeadMs(): Double = OutputLatency.NON_BLUETOOTH_LEAD_MS.toDouble()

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

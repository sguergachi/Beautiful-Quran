@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

@JsExport
val BASMALAH_WASH_WORD_LIST: Array<String> = BasmalahWash.WORDS.toTypedArray()

@JsExport
val BASMALAH_WASH_WORD_ENDS: DoubleArray = BasmalahWash.WORD_END_PROGRESS.map(Float::toDouble).toDoubleArray()

/** [hold] is a `Partial<Hold>`, or null for the plain sweep inside each word's band. */
@JsExport
fun basmalahWashAt(positionMs: Double, segments: Array<dynamic>, clipDurationMs: Double, hold: dynamic): Double? =
    BasmalahWash.progress(
        positionMs.toLong(),
        segmentsOf(segments),
        clipDurationMs.toLong(),
        if (hold == null) null else holdOf(hold),
    )?.toDouble()

@JsExport
val BASMALAH_WASH_MAX_FEATHER: Double = BasmalahWash.MAX_FEATHER.toDouble()

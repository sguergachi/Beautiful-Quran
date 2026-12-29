@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

@JsExport
val FAST_FORWARD_MIDPOINT_GRACE_MS: Double = FastForwardPolicy.MIDPOINT_SEEK_GRACE_MS.toDouble()

@JsExport
fun fastForwardMidpointMs(segments: Array<dynamic>): Double? =
    FastForwardPolicy.midpointMs(segments.map { segmentOf(it) })?.toDouble()

/** `{ kind: 'midpoint' | 'ayah' | 'none', … }` */
@JsExport
fun fastForwardAction(
    ayah: Int,
    positionMs: Double,
    ayahCount: Int,
    midpointMs: Double?,
    midpointConsumedForAyah: Int,
    graceMs: Double,
): dynamic {
    val o = newObject()
    when (val action = FastForwardPolicy.action(
        ayah, positionMs.toLong(), ayahCount, midpointMs?.toLong(), midpointConsumedForAyah, graceMs.toLong(),
    )) {
        is FastForwardPolicy.Action.SeekToMidpoint -> {
            o.kind = "midpoint"
            o.ayah = action.ayah
            o.positionMs = action.positionMs.toDouble()
        }
        is FastForwardPolicy.Action.SeekToAyah -> {
            o.kind = "ayah"
            o.ayah = action.ayah
        }
        FastForwardPolicy.Action.None -> o.kind = "none"
    }
    return o
}

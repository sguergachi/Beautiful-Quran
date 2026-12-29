package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word

/** An empty plain object, to fill field by field: dynamic assignment keeps the names. */
internal fun newObject(): dynamic = js("({})")

internal fun segmentOf(o: dynamic): Segment =
    Segment(o.position as Int, (o.startMs as Double).toLong(), (o.endMs as Double).toLong())

internal fun segmentsOf(segments: Array<dynamic>): List<Segment> = segments.map(::segmentOf)

internal fun wordOf(o: dynamic): Word =
    Word(o.position as Int, o.arabic as String, "", "")

internal fun silenceOf(o: dynamic): AudibleSilence =
    AudibleSilence((o.startMs as Double).toLong(), (o.endMs as Double).toLong())

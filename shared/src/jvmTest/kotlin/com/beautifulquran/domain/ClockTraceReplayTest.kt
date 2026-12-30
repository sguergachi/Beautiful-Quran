package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Recorded player samples and what the ink must show between them, against
 * where the voice really was. `clockTrace.test.ts` replays the same file
 * through the web's adapter.
 */
class ClockTraceReplayTest {
    private fun JsonObject.long(key: String) = getValue(key).jsonPrimitive.long
    private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
    private fun JsonObject.flag(key: String) = getValue(key).jsonPrimitive.boolean
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun replaysEveryTrace() {
        val resource = checkNotNull(javaClass.getResource("/clock_traces.json"))
        val root = Json.parseToJsonElement(resource.readText()).jsonObject
        val segments = root.getValue("words").jsonArray.map { word ->
            val (position, start, end) = word.jsonArray.map { it.jsonPrimitive.long }
            Segment(position.toInt(), start, end)
        }
        val timing = HighlightTimingContext(0L, HighlightEngine.PreparedTimings.prepare(segments), 0L)
        for (scenario in root.getValue("scenarios").jsonArray.map { it.jsonObject }) {
            var state: HighlightSyncState? = null
            for (event in scenario.getValue("events").jsonArray.map { it.jsonObject }) {
                val label = "${scenario.text("name")}: $event"
                when (event.text("type")) {
                    "sample" -> {
                        val playing = event.flag("isPlaying")
                        state = HighlightSync.sample(
                            state,
                            HighlightPlaybackSample(
                                HighlightItem(1, 1, 1), event.long("positionMs"), event.long("readAtMs") * 1_000_000,
                                playing, event.flag("isBuffering") || playing && !event.flag("advances"),
                                event.getValue("speed").jsonPrimitive.float,
                                event.long("clockRevision"), event.long("inkGeneration"),
                            ),
                            timing,
                            HighlightCalibration(outputLagWallMs = event.long("outputLagMs"), subMillisecond = true),
                        )
                    }
                    "suspend" -> state = HighlightSync.suspendObservation(state!!, event.long("atMs") * 1_000_000)
                    else -> {
                        val frame = HighlightSync.frame(state!!, event.long("atMs") * 1_000_000)
                        val off = frame.inkMs - event.long("voiceMs")
                        assertTrue(abs(off) <= event.long("toleranceMs"), "$label was ${off}ms off the voice")
                        assertEquals(event.int("word"), frame.active?.position, label)
                        assertEquals(event.text("phase"), frame.phase.name, label)
                    }
                }
            }
        }
    }
}

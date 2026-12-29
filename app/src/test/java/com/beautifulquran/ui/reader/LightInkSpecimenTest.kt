package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.beautifulquran.ui.theme.lightink.LightInkTuning

class LightInkSpecimenTest {
    @Test
    fun wordsLightInOrderThenDryThenRepeat() {
        assertNull(lightInkSpecimenAt(100, 1, 3, 1000))
        val first = lightInkSpecimenAt(450, 0, 3, 1000)!!
        assertEquals(.5f, first.progress, 1e-4f)
        assertEquals(1f, first.layer, 0f)
        assertEquals(.5f, lightInkSpecimenAt(SPECIMEN_WORD_MS + 500, 0, 3, 1000)!!.layer, 1e-4f)
        val pass = 3 * SPECIMEN_WORD_MS + 1000 + SPECIMEN_REST_MS
        assertFalse(first.repeat)
        assertTrue(lightInkSpecimenAt(pass + 10, 0, 3, 1000)!!.repeat)
        assertFalse(lightInkSpecimenAt(pass * 2 + 10, 0, 3, 1000)!!.repeat)
    }

    @Test
    fun lightDialsSurviveASaveAndReachTheClipboard() {
        val light = LightInkTuning(enabled = true, fringe = .22f, corona = .9f, coronaRadius = 7f)
        val saved = InkLabSnapshot.capture(InkEngine.Tuning(lightInk = light))
        assertEquals(light, InkLabSnapshot.decode(InkLabSnapshot.encode(saved))!!.toTuning().lightInk)
        // Saved under its first name, before it was called light ink.
        assertEquals(light, InkLabSnapshot.decode("""{"schema":${InkLabSnapshot.SCHEMA},"light":{"enabled":true,"fringe":0.22,"corona":0.9,"coronaRadius":7.0}}""")!!.lightInk)
        // A save from before the dials gets the shipped light.
        assertEquals(LightInkTuning(), InkLabSnapshot.decode("{}")!!.lightInk)
        val copied = formatTuningCopy(InkEngine.Tuning(lightInk = light))
        assertTrue(copied.contains("lightInk = LightInkTuning("))
        assertTrue(copied.contains("fringe = 0.22f"))
        assertTrue(copied.contains("coronaRadius = 7f"))
    }
}

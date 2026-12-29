package com.beautifulquran.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReciterAudioLineTest {

    private fun reciter(
        slug: String,
        style: String = "Murattal",
        host: String = "everyayah.com",
        riwaya: Riwaya = Riwaya.HAFS,
    ) = Reciter(id = 1, slug = slug, name = "Test", style = style, hasTimings = true, sourceHost = host, riwaya = riwaya)

    @Test
    fun `bitrate is read from the catalogue slug`() {
        assertEquals(128, reciter("Alafasy_128kbps").bitrateKbps)
        assertEquals(64, reciter("Husary_64kbps").bitrateKbps)
        assertEquals(128, reciter("MaherAlMuaiqly128kbps").bitrateKbps)
        assertNull(reciter("No_Rate").bitrateKbps)
    }

    @Test
    fun `facts line names style, narration, quality and source`() {
        assertEquals(
            "Mujawwad · Hafs · 192 kbps · everyayah.com",
            reciterAudioLine(reciter("Minshawy_Mujawwad_192kbps", style = "Mujawwad")),
        )
        assertEquals(
            "Murattal · Hafs · 256 kbps · quranicaudio.com",
            reciterAudioLine(reciter("Saad_Al-Ghamdi_256kbps", host = "quranicaudio.com")),
        )
        assertEquals(
            "Murattal · ad-Duri · 128 kbps · everyayah.com",
            reciterAudioLine(reciter("Noreen_Siddiq_128kbps", riwaya = Riwaya.DURI)),
        )
        assertEquals("Murattal · Hafs · everyayah.com", reciterAudioLine(reciter("No_Rate")))
    }

    @Test
    fun `source host names the site, not its CDN`() {
        assertEquals(
            "quranicaudio.com",
            audioSourceHost("https://download.quranicaudio.com/quran/fares/001.mp3"),
        )
        assertEquals(
            "mp3quran.net",
            audioSourceHost("https://cdn.mp3quran.net/audio/tawfeeq-sayegh/r1/001.mp3"),
        )
        assertEquals("everyayah.com", audioSourceHost("https://everyayah.com/data/x/001001.mp3"))
    }
}

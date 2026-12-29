package com.beautifulquran.ui.settings

import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Riwaya
import com.beautifulquran.data.model.Surah
import com.beautifulquran.playback.ChapterDownload
import com.beautifulquran.playback.ReciterDownloads
import com.beautifulquran.playback.chaptersProgressFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReciterGroupsTest {
    private fun voice(id: Int, slug: String, name: String, style: String, riwaya: Riwaya = Riwaya.HAFS) =
        ReciterDownloads(Reciter(id, slug, name, style, hasTimings = true, riwaya = riwaya), emptyList())

    private val basitMujawwad = voice(16, "Abdul_Basit_Mujawwad_128kbps", "AbdulBaset AbdulSamad", "Mujawwad")
    private val basitMurattal = voice(3, "Abdul_Basit_Murattal_64kbps", "AbdulBaset AbdulSamad", "Murattal")
    private val alafasy = voice(1, "Alafasy_128kbps", "Mishary Rashid Alafasy", "Murattal")

    @Test
    fun oneNamePerPersonMurattalFirst() {
        val groups = reciterGroups(listOf(alafasy, basitMujawwad, basitMurattal))
        assertEquals(listOf("AbdulBaset AbdulSamad", "Mishary Rashid Alafasy"), groups.map { it.name })
        assertEquals(listOf(3, 16), groups[0].voices.map { it.reciter.id })
        assertTrue(groups[0].several)
        assertFalse(groups[1].several)
    }

    @Test
    fun groupLineSaysEachFactOnce() {
        assertEquals(
            "Murattal & Mujawwad · Hafs",
            reciterGroupLine(listOf(basitMurattal.reciter, basitMujawwad.reciter)),
        )
        // The same style in two narrations.
        val duri = voice(26, "Noreen_Siddiq_128kbps", "AbdulBaset AbdulSamad", "Murattal", Riwaya.DURI)
        assertEquals("Murattal · Hafs & ad-Duri", reciterGroupLine(listOf(basitMurattal.reciter, duri.reciter)))
    }

    @Test
    fun theVoiceInUseIsFoundInTheGroupLine() {
        fun word(voices: List<Reciter>, chosen: Reciter) =
            reciterGroupLine(voices).substring(reciterGroupPlace(voices, chosen)!!)
        val styles = listOf(basitMurattal.reciter, basitMujawwad.reciter)
        assertEquals("Murattal", word(styles, basitMurattal.reciter))
        assertEquals("Mujawwad", word(styles, basitMujawwad.reciter))
        // One style in two narrations: the narration tells them apart.
        val duri = voice(26, "Noreen_Siddiq_128kbps", "AbdulBaset AbdulSamad", "Murattal", Riwaya.DURI).reciter
        assertEquals("ad-Duri", word(listOf(basitMurattal.reciter, duri), duri))
        assertEquals("Hafs", word(listOf(basitMurattal.reciter, duri), basitMurattal.reciter))
    }

    @Test
    fun choosingTheReciterTakesTheStarredStyleElseMurattal() {
        val group = reciterGroups(listOf(basitMujawwad, basitMurattal)).single()
        assertEquals(3, group.styleToChoose(emptySet()).id)
        assertEquals(16, group.styleToChoose(setOf(1, 16)).id)
        assertEquals(3, group.styleToChoose(setOf(3, 16)).id)
    }

    @Test
    fun sharedRingCountsEveryRecording() {
        val fatiha = Surah(1, "الفاتحة", "Al-Fatihah", "The Opening", "Meccan", 7)
        val group = ReciterGroup(
            listOf(
                basitMurattal.copy(chapters = listOf(ChapterDownload(fatiha, 7))),
                basitMujawwad.copy(chapters = listOf(ChapterDownload(fatiha, 0))),
            ),
        )
        assertEquals(0.5f, chaptersProgressFraction(group.together)!!, 0f)
    }
}

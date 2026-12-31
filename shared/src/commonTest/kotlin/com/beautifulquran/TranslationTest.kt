package com.beautifulquran

import com.beautifulquran.data.Settings
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.domain.source
import com.beautifulquran.domain.textsSummary
import com.beautifulquran.domain.translationText
import com.beautifulquran.domain.translationsKept
import com.beautifulquran.domain.wantsText
import com.beautifulquran.domain.withTafsir
import com.beautifulquran.domain.withTranslation
import com.beautifulquran.domain.withoutText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranslationTest {
    @Test
    fun footnotesAndMarkupLeaveNoTrace() {
        assertEquals(
            "Praise be to Allah, the Lord of the entire universe.",
            translationText("Praise<sup foot_note=\"176998\">1</sup> be to Allah, the Lord<sup foot_note=176999>2</sup> of the entire universe. "),
        )
        assertEquals("he & I (3 < 4)", translationText("he &amp; <i class=\"s\">I</i>\u00A0 (3 < 4)"))
    }

    @Test
    fun everyWorkHasItsOwnId() {
        val ids = TranslationEdition.entries.map { it.source.resourceId } + TafsirEdition.entries.map { it.source.resourceId }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun onlyWhatIsAskedForIsWanted() {
        val settings = Settings(translationEdition = TranslationEdition.PICKTHALL, keptTexts = setOf(168))
        assertTrue(settings.wantsText(19) && settings.wantsText(168))
        assertFalse(settings.wantsText(22))
        // Chosen, but the switch is off.
        assertFalse(settings.wantsText(169))
        assertTrue(settings.copy(tafsirEnabled = true).wantsText(169))
    }

    @Test
    fun oneChosenBeforeStaysAtHand() {
        val settings = Settings().withTranslation(TranslationEdition.PICKTHALL).withTranslation(TranslationEdition.SAHEEH)
            .withTafsir(TafsirEdition.MUFTI_SHAFI)
        assertEquals(listOf(TranslationEdition.SAHEEH, TranslationEdition.PICKTHALL), settings.translationsKept())
        assertEquals("Saheeh International · Mufti Shafi", textsSummary(settings))
        assertTrue(settings.showTranslation && settings.tafsirEnabled)
    }

    @Test
    fun summaryNamesOnlyWhatIsShown() {
        assertEquals("Off", textsSummary(Settings()))
        assertEquals("Saheeh International", textsSummary(Settings(showTranslation = true)))
        assertEquals("Ibn Kathir", textsSummary(Settings(tafsirEnabled = true)))
        assertEquals(
            "Pickthall · Mufti Shafi",
            textsSummary(
                Settings(
                    showTranslation = true,
                    translationEdition = TranslationEdition.PICKTHALL,
                    tafsirEnabled = true,
                    tafsirEdition = TafsirEdition.MUFTI_SHAFI,
                ),
            ),
        )
    }

    @Test
    fun nothingDeletedIsStillWanted() {
        val settings = Settings(
            translationEdition = TranslationEdition.PICKTHALL, tafsirEnabled = true, keptTexts = setOf(19, 169, 22),
        )
        val left = settings.withoutText(19).withoutText(169)
        assertEquals(setOf(22), left.keptTexts)
        assertEquals(TranslationEdition.SAHEEH, left.translationEdition)
        assertFalse(left.wantsText(19) || left.wantsText(169))
        assertEquals(settings.copy(keptTexts = setOf(19, 169)), settings.withoutText(22))
    }

    @Test
    fun spacesTheSourceLostAreRestored() {
        assertEquals("who believe in the unseen, keep up", translationText("who believe in the unseen,keep up"))
        assertEquals("“Repentance”. We shall", translationText("“Repentance”.<sup foot_note=\"1\">2</sup>We shall"))
        assertEquals("the torment (i.e. any)", translationText("the torment (i.e. any)"))
    }
}

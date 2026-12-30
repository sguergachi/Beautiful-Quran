package com.beautifulquran.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class RiwayaLatinTest {
    private fun latin(hafs: String, duri: String, shown: String, opensVerse: Boolean = false) =
        RiwayaLatin.of(hafs, duri, shown, opensVerse)

    @Test
    fun spellsWhatAdDuriRecites() {
        // Another vowel, another letter, another length.
        assertEquals("wahwa", latin("وَهُوَ", "وَهۡوَ", "wahuwa"))
        assertEquals("yaʿmalūna", latin("تَعۡمَلُونَ", "يَعۡمَلُونَ", "taʿmalūna"))
        assertEquals("maliki", latin("مَٰلِكِ", "مَلِكِ", "māliki"))
        assertEquals("inniya", latin("إِنِّيٓ", "إِنِّيَ", "innī"))
        // The break marks a letter closed after i or u.
        assertEquals("rus'luhum", latin("رُسُلُهُم", "رُسۡلُهُم", "rusuluhum"))
        // A dropped hamza, a merged letter, a tanwīn.
        assertEquals("jā", latin("جَا\u0653ءَ", "جَا\u0653", "jāa"))
        assertEquals("labittum", latin("لَبِثۡتُمۡ", "لَبِثتُّمۡ", "labith'tum"))
        assertEquals("wathamūdan", latin("وَثَمُودَاْ", "وَثَمُودٗا", "wathamūdā"))
    }

    @Test
    fun readsAdDurisOwnMarks() {
        // The article, written with a vowelled alif.
        assertEquals("l-mukh'liṣīna", latin("ٱلۡمُخۡلَصِينَ", "اِ۬لۡمُخۡلِصِينَ", "l-mukh'laṣīna"))
        assertEquals("wal-kufāri", latin("وَٱلۡكُفَّارَ", "وَاَلۡكُفّ۪ارِ", "wal-kufāra"))
        // A vowel said in passing, and an eased second hamza that only ad-Duri has.
        assertEquals("yahaddī", latin("يَهِدِّيٓ", "يَه۬دِّيٓ", "yahiddī"))
        assertEquals("niʿimmā", latin("نِعِمَّا", "نِع۪مَّا", "niʿimmā"))
        assertEquals("biẓanīnin", latin("بِضَنِينٖ", "بِضظَنِينٖ", "biḍanīnin"))
        assertEquals("a-innakum", latin("إِنَّكُمۡ", "أَٰ۟نَّكُمۡ", "innakum"))
    }

    @Test
    fun keepsTheSpellingShownWhereTheReadingSaysTheSame() {
        for ((hafs, duri, shown) in listOf(
            Triple("ٱلَّذِينَ", "اُ۬لَّذِينَ", "alladhīna"),
            Triple("بِٱلۡحَقِّ", "بِالۡحَقِّ", "bil-ḥaqi"),
            Triple("ءَأَنتُمۡ", "ءَٰا۬نتُمۡ", "a-antum"),
            Triple("ٱلنَّاسِ", "اَ۬لنّ۪اسِ", "l-nāsi"),
            Triple("الٓرۚ", "الٓر۪ۚ", "alif-lam-ra"),
        )) assertEquals(shown, latin(hafs, duri, shown))
        assertEquals("al-lahu", latin("ٱللَّهُ", "اَ۬للَّهُ", "al-lahu", opensVerse = true))
    }

    @Test
    fun neverReplacesASpellingItCannotAccountFor() {
        assertEquals("something", latin("وَهُوَ", "وَهۡوَ", "something"))
        assertEquals("", latin("وَهُوَ", "وَهۡوَ", ""))
    }

    @Test
    fun oneWordOverTwoSlotsIsSpeltOnce() {
        assertEquals("wa-an", latin("أَوۡ", "وَأَن", "aw"))
        assertEquals("", latin("أَن", "", "an"))
    }
}

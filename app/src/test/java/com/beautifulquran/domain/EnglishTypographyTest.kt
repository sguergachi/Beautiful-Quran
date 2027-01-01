package com.beautifulquran.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishTypographyTest {
    @Test
    fun `adds no stop, and keeps the punctuation the source has`() {
        // 19:40: nothing says the sentence ends with the verse.
        val arabic = listOf("وَإِلَيۡنَا", "يُرۡجَعُونَ")
        for (glosses in listOf(listOf("and to Us", "they will be returned"), listOf("Why?", "listen!"))) {
            assertEquals(glosses, EnglishTypography.lyricize(glosses, arabic))
        }
    }

    @Test
    fun `coalesces a shared phrase spanning different Arabic words`() {
        assertEquals(
            listOf("guide", "the wrongdoing people", ""),
            EnglishTypography.lyricize(
                glosses = listOf("guide", "the wrongdoing people", "the wrongdoing people"),
                arabicWords = listOf(
                    "يَهۡدِي",
                    "ٱلۡقَوۡمَ",
                    "ٱلظَّـٰلِمِينَ",
                ),
            ),
        )
    }

    @Test
    fun `keeps a genuine repeated Arabic word`() {
        assertEquals(
            listOf("a saying", "Peace", "Peace"),
            EnglishTypography.lyricize(
                glosses = listOf("a saying", "Peace", "Peace"),
                arabicWords = listOf("قِيلٰا", "سَلَـٰمٰا", "سَلَـٰمٰا"),
            ),
        )
    }

    @Test
    fun `shared gloss flash resolves to its visible owner`() {
        val glosses = listOf("Except", "righteous deeds", "righteous deeds", "then")
        val arabic = listOf("إِلَّا", "وَعَمِلَ", "صَٰلِحٗا", "فَأُوْلَٰٓئِكَ")

        assertEquals(1, EnglishTypography.coalescedGlossOwnerIndex(glosses, arabic, 2))
        assertEquals(1, EnglishTypography.coalescedGlossOwnerIndex(glosses, arabic, 1))
        assertEquals(null, EnglishTypography.coalescedGlossOwnerIndex(glosses, arabic, -1))
    }
}

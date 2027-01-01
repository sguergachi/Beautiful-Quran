package com.beautifulquran.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReadingModeMigrationTest {
    @Test
    fun `retired bilingual mode lands on Arabic without its dependent aids`() {
        val migrated = Settings(
            readingMode = ReadingMode.ARABIC_ENGLISH,
            showWordGloss = true,
            showTransliteration = true,
        ).withoutBilingualReading()

        assertEquals(ReadingMode.ARABIC_ONLY, migrated.readingMode)
        assertFalse(migrated.showWordGloss)
        assertFalse(migrated.showTransliteration)
    }

    @Test
    fun `single-language modes pass through unchanged`() {
        val english = Settings(
            readingMode = ReadingMode.ENGLISH_ONLY,
            showTranslation = true,
        )

        assertEquals(english, english.withoutBilingualReading())
    }
}

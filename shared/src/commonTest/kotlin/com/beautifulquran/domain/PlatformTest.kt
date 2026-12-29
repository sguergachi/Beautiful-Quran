package com.beautifulquran.domain

import kotlin.test.Test
import kotlin.test.assertEquals

/** The platform layer must answer alike on the JVM and in JavaScript. */
class PlatformTest {
    @Test
    fun sha256MatchesPublishedVectors() {
        // FIPS 180-4 examples.
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", sha256Hex(ByteArray(0)))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc".encodeToByteArray()))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            sha256Hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()),
        )
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", sha256Hex(ByteArray(1_000_000) { 'a'.code.toByte() }))
    }

    /** Every length around the 64-byte block and its padding, folded into one digest. */
    @Test
    fun sha256PadsEveryLengthAlike() {
        val folded = (0..130).joinToString("") { size -> sha256Hex(ByteArray(size) { (it * 7 + 200).toByte() }) }
        assertEquals("3c60d2039b694d3c321527ec04491ff61856f7e050642c1506cf1b2574bb060a", sha256Hex(folded.encodeToByteArray()))
    }

    @Test
    fun nfdSplitsLettersFromTheirMarks() {
        assertEquals("Rah\u0323ma\u0304n", normalizeNfd("Ra\u1E25m\u0101n"))
        assertEquals("\u0627\u0653", normalizeNfd("\u0622"))
    }

    @Test
    fun concurrentMemoComputesEachKeyOnce() {
        var computed = 0
        val memo = concurrentMemo<Int, Int> { computed++; it * 2 }
        assertEquals(listOf(2, 4, 2, 4), listOf(1, 2, 1, 2).map(memo))
        assertEquals(2, computed)
    }

    /** The search normalizer keeps letters only: over the whole BMP it answers as the JVM's category test did. */
    @Test
    fun arabicNormalizerDropsEveryMark() {
        for (code in 0..0xFFFF) {
            val c = code.toChar()
            if (c.isSurrogate()) continue
            val mapped = when (code) {
                0x0671, 0x0622, 0x0623, 0x0625 -> '\u0627'
                0x0649 -> '\u064A'
                else -> c
            }
            val mark = mapped.category in setOf(CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK, CharCategory.COMBINING_SPACING_MARK)
            val expected = if (code == 0x0640 || mark || mapped !in '\u0621'..'\u064A') "" else mapped.toString()
            assertEquals(expected, normalizeArabicForSearch(c.toString()), code.toString(16))
        }
    }
}

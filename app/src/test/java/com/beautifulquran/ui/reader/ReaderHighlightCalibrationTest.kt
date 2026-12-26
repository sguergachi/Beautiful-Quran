package com.beautifulquran.ui.reader

import com.beautifulquran.data.ReadingMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderHighlightCalibrationTest {
    private fun lead(reciterId: Int, bluetooth: Boolean) =
        readerHighlightCalibration(reciterId, ReadingMode.ARABIC_ENGLISH, bluetoothOutput = bluetooth).wordLeadMs -
            InkEngine.highlightLeadMs.toLong().coerceAtLeast(0L)

    @Test
    fun `every reciter's ink leads 100 ms more off Bluetooth`() {
        // Alafasy has no advance of his own; Hani 100 ms, Yasser 200 ms.
        for ((reciterId, own) in listOf(1 to 0L, 7 to 100L, 9 to 200L, 20 to 100L, 23 to 100L)) {
            assertEquals(own + 100L, lead(reciterId, bluetooth = false))
            assertEquals(own, lead(reciterId, bluetooth = true))
        }
    }
}

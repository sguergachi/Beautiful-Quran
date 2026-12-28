package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimingSelectionTest {
    @Test
    fun `changing voice while a chapter read is suspended cannot install the previous voice marks`() = runTest {
        var selected = 1
        val release = CompletableDeferred<Unit>()
        val reads = mutableListOf<Int>()
        val pending = async {
            readStableTimingSelection({ selected }) { reciter ->
                reads += reciter
                if (reciter == 1) release.await()
                mapOf(1 to listOf(Segment(1, reciter * 100L, reciter * 100L + 50)))
            }
        }
        runCurrent()
        selected = 2
        release.complete(Unit)
        val (reciter, accepted) = pending.await()
        assertEquals(listOf(1, 2), reads)
        assertEquals(2, reciter)
        assertEquals(200L, accepted.getValue(1).single().startMs)
    }
}

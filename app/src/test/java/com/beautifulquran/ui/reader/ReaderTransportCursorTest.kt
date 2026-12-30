package com.beautifulquran.ui.reader

import androidx.media3.common.Player
import com.beautifulquran.domain.FastForwardPolicy
import com.beautifulquran.playback.PlaybackPositionEvents
import com.beautifulquran.playback.RepeatBackGrace
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTransportCursorTest {
    private val cursor = ReaderTransportCursor()

    @Test
    fun `repeat-back intent chains another back from the loop end before it lands`() {
        val grace = RepeatBackGrace()
        grace.record(9, 5, 10_000)
        cursor.seek(requireNotNull(grace.take(5, 10_400)), 0, clockId = 2)
        val position = cursor.current(5, 100, seek(2, 0))
        assertEquals(ReaderTransportCursor.Position(9, 0), position)
        cursor.seek(position.ayah - 1, 0, clockId = 2)
        assertEquals(ReaderTransportCursor.Position(8, 0), cursor.current(5, 150, seek(2, 0)))
    }

    @Test
    fun `back then forward returns to the original verse before either seek lands`() {
        cursor.seek(5, 0, clockId = 0)
        val previous = cursor.current(6, 0, seek(0, 0))
        val action = FastForwardPolicy.action(previous.ayah, previous.positionMs, 286, null, 0)
        assertEquals(FastForwardPolicy.Action.SeekToAyah(6), action)
        cursor.seek(6, 0, clockId = 0)
        assertEquals(ReaderTransportCursor.Position(6, 0), cursor.current(5, 10, seek(1, 0)))
    }

    @Test
    fun `two backs restart then go to the previous verse while the clock remains stale`() {
        cursor.seek(6, 0, clockId = 2)
        assertEquals(ReaderTransportCursor.Position(6, 0), cursor.current(6, 9_000, seek(2, 0)))
        cursor.seek(5, 0, clockId = 2)
        assertEquals(ReaderTransportCursor.Position(5, 0), cursor.current(6, 9_000, seek(2, 0)))
    }

    @Test
    fun `an earlier same-verse restart cannot acknowledge the later midpoint seek`() {
        cursor.seek(6, 20_000, clockId = 0)
        assertEquals(ReaderTransportCursor.Position(6, 20_000), cursor.current(6, 0, seek(1, 0)))
        assertEquals(ReaderTransportCursor.Position(6, 20_500), cursor.current(6, 20_500, seek(2, 20_000)))
    }

    @Test
    fun `natural playlist movement retires a pending transport`() {
        cursor.seek(6, 0, clockId = 1)
        val transition = seek(2, 0).copy(reason = Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
        assertEquals(ReaderTransportCursor.Position(7, 10), cursor.current(7, 10, transition))
    }

    @Test
    fun `a new reader seek clears the previous transport intent`() {
        cursor.seek(6, 0, clockId = 1)
        cursor.clear()
        assertEquals(ReaderTransportCursor.Position(35, 5_000), cursor.current(35, 5_000, seek(1, 0)))
    }

    @Test
    fun `a chapter restart retains the basmalah playlist position until it arrives`() {
        cursor.seek(0, 0, clockId = 1)
        assertEquals(ReaderTransportCursor.Position(0, 0), cursor.current(1, 0, seek(1, 0)))
        assertEquals(ReaderTransportCursor.Position(0, 300), cursor.current(0, 300, seek(2, 0)))
    }

    @Test
    fun `a restart landing past the skipped lead-in still retires the pending press`() {
        // Silence skipping lands the restart at 420 ms, not 0.
        cursor.seek(6, 0, clockId = 2)
        val heard = cursor.current(6, 3_200, seek(3, 420))
        assertEquals(6, heard.ayah)
        assertEquals(3_200, heard.positionMs)
        assertEquals(2_780, heard.sinceEntryMs)
    }

    @Test
    fun `back at the third word after a restart restarts again rather than leaving the verse`() {
        cursor.seek(6, 0, clockId = 2)
        val position = cursor.current(6, 2_400, seek(3, 600))
        assertEquals(position.sinceEntryMs > 1_300, true)
    }

    @Test
    fun `a quick second back after the restart lands still reaches the previous verse`() {
        cursor.seek(6, 0, clockId = 2)
        assertEquals(300, cursor.current(6, 900, seek(3, 600)).sinceEntryMs)
    }

    @Test
    fun `an earlier midpoint landing cannot acknowledge a later restart`() {
        cursor.seek(6, 0, clockId = 0)
        assertEquals(ReaderTransportCursor.Position(6, 0), cursor.current(6, 20_000, seek(1, 20_000)))
    }

    @Test
    fun `the verse entry is forgotten once the clock moves on`() {
        cursor.seek(6, 0, clockId = 2)
        cursor.current(6, 1_000, seek(3, 600))
        val transition = seek(4, 0).copy(reason = Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
        assertEquals(ReaderTransportCursor.Position(7, 500), cursor.current(7, 500, transition))
    }

    @Test
    fun `back just after running on into a verse past its quiet opening reaches the previous verse`() {
        // Hani 4:148 is entered at 3933 ms.
        val transition = seek(4, 3_933).copy(reason = Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
        assertEquals(200, cursor.current(148, 4_133, transition).sinceEntryMs)
    }

    @Test
    fun `a voice in another chapter is measured from where its verse began too`() {
        // Hani 4:148, entered at 3933 ms by running on, then by Back restarting it.
        val ranOn = seek(4, 3_933).copy(reason = Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
        assertEquals(200, ReaderTransportCursor.heardMs(4_133, ranOn))
        assertEquals(200, ReaderTransportCursor.heardMs(4_133, seek(5, 3_933)))
        assertEquals(1_400, ReaderTransportCursor.heardMs(5_333, seek(5, 3_933)))
        // A jump well into a verse is not its opening.
        assertEquals(20_100, ReaderTransportCursor.heardMs(20_100, seek(6, 20_000)))
    }

    private fun seek(clockId: Long, positionMs: Long) = PlaybackPositionEvents(
        clockId = clockId,
        reason = Player.DISCONTINUITY_REASON_SEEK,
        positionMs = positionMs,
    )
}

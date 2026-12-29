package com.beautifulquran.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Precedence table for reader follow / jump / search / annotation.
 * Screen effects must not invent competing rules.
 */
class ReaderInteractionTest {

    private val idle = ReaderInteractionState()

    @Test
    fun `English leaf numbers never choose a different Madinah chapter`() {
        val target = ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = 0,
            loadedSurahId = 19,
            heldAyah = null,
            leafFirstWord = ReaderInteraction.MushafPlayTarget(25, 68, 1),
            leafAyahs = setOf(25 to 68, 25 to 69),
            englishAyahs = listOf(19 to 1, 19 to 2),
        )
        assertEquals(ReaderInteraction.MushafPlayTarget(19, 1, null), target)
    }

    @Test
    fun `English pause resumes a verse carried by its own leaf`() {
        val target = ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = 0,
            loadedSurahId = 19,
            heldAyah = 12,
            leafFirstWord = ReaderInteraction.MushafPlayTarget(19, 1, 1),
            leafAyahs = setOf(19 to 1, 19 to 2),
            englishAyahs = listOf(19 to 11, 19 to 12),
        )
        assertEquals(null, target)
    }

    @Test
    fun `English chapter scrub starts that chapter on a shared leaf`() {
        val target = ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = 0,
            loadedSurahId = 18,
            heldAyah = 111,
            leafFirstWord = ReaderInteraction.MushafPlayTarget(18, 110, 4),
            leafAyahs = setOf(18 to 110, 18 to 111),
            englishAyahs = listOf(18 to 111, 19 to 1, 19 to 2),
            scrubbedSurahId = 19,
        )
        assertEquals(ReaderInteraction.MushafPlayTarget(19, 1, null), target)
    }

    @Test
    fun `English pause resumes inside the chapter it scrubbed to`() {
        val target = ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = 0,
            loadedSurahId = 18,
            heldAyah = 30,
            leafFirstWord = ReaderInteraction.MushafPlayTarget(18, 28, 1),
            leafAyahs = setOf(18 to 28, 18 to 30),
            englishAyahs = listOf(18 to 28, 18 to 29, 18 to 30, 18 to 31),
            scrubbedSurahId = 18,
        )
        assertEquals(null, target)
    }

    private data class ReflowCase(
        val changed: Boolean,
        val ownsPlayback: Boolean,
        val playingAyah: Int?,
        val playingTall: Boolean,
        val expected: LayoutReflowRecovery?,
    )

    @Test
    fun `hand scroll disables follow`() {
        val next = ReaderInteraction.reduce(idle, ReaderInteractionEvent.UserMovedPage)
        assertFalse(next.followEnabled)
        assertEquals(0, next.pendingJumpAyah)
    }

    @Test
    fun `jump while playing resumes follow and parks pending ayah`() {
        val next = ReaderInteraction.reduce(
            idle.copy(followEnabled = false),
            ReaderInteractionEvent.JumpRequested(ayah = 12, resumeFollowIfPlaying = true),
        )
        assertEquals(12, next.pendingJumpAyah)
        assertTrue(next.followEnabled)
    }

    @Test
    fun `jump while idle keeps follow off`() {
        val next = ReaderInteraction.reduce(
            idle.copy(followEnabled = true),
            ReaderInteractionEvent.JumpRequested(ayah = 3, resumeFollowIfPlaying = false),
        )
        assertEquals(3, next.pendingJumpAyah)
        assertFalse(next.followEnabled)
    }

    @Test
    fun `opening different bookmark in paused playlist selects it without playing`() {
        val selected = ReaderInteraction.initialState(
            requestedAyah = 8,
            isThisSurahPlaying = true,
            isPlaying = false,
            playbackAyah = 2,
        )
        assertEquals(8, selected.pendingJumpAyah)
        assertFalse(selected.followEnabled)

        val sameAyah = ReaderInteraction.initialState(2, true, false, 2)
        assertEquals(idle, sameAyah)
        assertEquals(idle, ReaderInteraction.initialState(8, false, false, 2))
        assertEquals(
            idle,
            ReaderInteraction.initialState(
                requestedAyah = 8,
                isThisSurahPlaying = true,
                isPlaying = false,
                playbackAyah = 2,
                playbackRequested = true,
            ),
        )
        // A plain open restoring the chapter's last place asked for no verse:
        // it must not seek the paused playback there.
        assertEquals(
            idle,
            ReaderInteraction.initialState(
                requestedAyah = 8,
                isThisSurahPlaying = true,
                isPlaying = false,
                playbackAyah = 2,
                restoredPlace = true,
            ),
        )
    }

    @Test
    fun `a verse opened while its chapter is recited shows that verse and leaves the voice alone`() {
        val shown = ReaderInteraction.initialState(
            requestedAyah = 8,
            isThisSurahPlaying = true,
            isPlaying = true,
            playbackAyah = 2,
        )
        assertFalse(ReaderInteraction.shouldFollowPlayback(shown))
        // A pending jump would seek the recitation to the verse.
        assertEquals(0, shown.pendingJumpAyah)

        // Opens that belong to the voice go with it.
        fun open(ayah: Int?, heard: Int = 2, play: Boolean = false, restored: Boolean = false, voice: Boolean = false) =
            ReaderInteraction.initialState(ayah, true, true, heard, play, restored, voice)
        assertEquals(idle, open(2))
        assertEquals(idle, open(null))
        assertEquals(idle, open(8, play = true))
        assertEquals(idle, open(8, restored = true))
        assertEquals("the voice moved on since the bar was drawn", idle, open(1, voice = true))
        assertEquals("verse 1 under its basmalah", idle, open(1, heard = 0))
        // Another chapter is playing: nothing here to follow or to leave.
        assertEquals(idle, ReaderInteraction.initialState(8, false, true, 2))
    }

    @Test
    fun `continue still parks a paused playlist on its verse`() {
        val parked = ReaderInteraction.initialState(8, true, false, 2, followsVoice = true)
        assertEquals(8, parked.pendingJumpAyah)
    }

    @Test
    fun `jump settled clears only matching pending`() {
        val mid = idle.copy(pendingJumpAyah = 7)
        val settled = ReaderInteraction.reduce(mid, ReaderInteractionEvent.JumpSettled(7))
        assertEquals(0, settled.pendingJumpAyah)

        val superseded = idle.copy(pendingJumpAyah = 9)
        val stale = ReaderInteraction.reduce(superseded, ReaderInteractionEvent.JumpSettled(7))
        assertEquals(9, stale.pendingJumpAyah)
    }

    @Test
    fun `search and chapter advance disable follow`() {
        assertFalse(
            ReaderInteraction.reduce(idle, ReaderInteractionEvent.SearchNavigated).followEnabled,
        )
        assertFalse(
            ReaderInteraction.reduce(idle, ReaderInteractionEvent.ChapterAdvanceStarted)
                .followEnabled,
        )
    }

    @Test
    fun `enable follow restores tracking`() {
        val off = idle.copy(followEnabled = false)
        assertTrue(
            ReaderInteraction.reduce(off, ReaderInteractionEvent.EnableFollow).followEnabled,
        )
    }

    @Test
    fun `word play cancels a pending verse seek before it can restart the word`() {
        val jumping = ReaderInteraction.reduce(
            idle,
            ReaderInteractionEvent.JumpRequested(2, resumeFollowIfPlaying = false),
        )
        val wordPlay = ReaderInteraction.reduce(jumping, ReaderInteractionEvent.WordPlayRequested)
        assertEquals(0, wordPlay.pendingJumpAyah)
        assertTrue(ReaderInteraction.shouldFollowPlayback(wordPlay))
        assertEquals(
            wordPlay,
            ReaderInteraction.reduce(wordPlay, ReaderInteractionEvent.JumpSettled(2)),
        )
    }

    @Test
    fun `return to verse keeps the pending selection until it lands`() {
        val jumping = idle.copy(followEnabled = false, pendingJumpAyah = 2)
        val following = ReaderInteraction.reduce(jumping, ReaderInteractionEvent.EnableFollow)
        assertEquals(2, following.pendingJumpAyah)
        assertTrue(following.followEnabled)
    }

    @Test
    fun `annotating blocks playback follow even when follow enabled`() {
        val annotating = idle.copy(followEnabled = true, annotating = true)
        assertFalse(ReaderInteraction.shouldFollowPlayback(annotating))

        val open = ReaderInteraction.reduce(idle, ReaderInteractionEvent.SetAnnotating(true))
        assertTrue(open.annotating)
        assertFalse(ReaderInteraction.shouldFollowPlayback(open))

        val closed = ReaderInteraction.reduce(open, ReaderInteractionEvent.SetAnnotating(false))
        assertTrue(ReaderInteraction.shouldFollowPlayback(closed))
    }

    @Test
    fun `pending jump blocks playback follow until settled`() {
        val jumping = idle.copy(followEnabled = true, pendingJumpAyah = 4)
        assertFalse(ReaderInteraction.shouldFollowPlayback(jumping))
        val settled = ReaderInteraction.reduce(jumping, ReaderInteractionEvent.JumpSettled(4))
        assertTrue(ReaderInteraction.shouldFollowPlayback(settled))
    }

    @Test
    fun `selectedPlaybackAyah prefers pending jump`() {
        val state = idle.copy(pendingJumpAyah = 8, followEnabled = true)
        assertEquals(
            8,
            ReaderInteraction.selectedPlaybackAyah(
                state = state,
                isThisSurahPlaying = true,
                activeAyah = 2,
                scrolledAyah = 5,
                fallbackAyah = 1,
                ayahCount = 20,
            ),
        )
    }

    @Test
    fun `selectedPlaybackAyah uses active ayah only when following and playing`() {
        val following = idle.copy(followEnabled = true, pendingJumpAyah = 0)
        assertEquals(
            3,
            ReaderInteraction.selectedPlaybackAyah(
                state = following,
                isThisSurahPlaying = true,
                activeAyah = 3,
                scrolledAyah = 9,
                fallbackAyah = 1,
                ayahCount = 20,
            ),
        )
        val notFollowing = following.copy(followEnabled = false)
        assertEquals(
            9,
            ReaderInteraction.selectedPlaybackAyah(
                state = notFollowing,
                isThisSurahPlaying = true,
                activeAyah = 3,
                scrolledAyah = 9,
                fallbackAyah = 1,
                ayahCount = 20,
            ),
        )
    }

    @Test
    fun `hand scroll during jump clears pending so jump effect cancels`() {
        val jumping = idle.copy(followEnabled = true, pendingJumpAyah = 11)
        val next = ReaderInteraction.reduce(jumping, ReaderInteractionEvent.UserMovedPage)
        assertEquals(0, next.pendingJumpAyah)
        assertFalse(next.followEnabled)
        assertFalse(ReaderInteraction.shouldFollowPlayback(next))
    }

    @Test
    fun `search during jump clears pending jump`() {
        val jumping = idle.copy(followEnabled = true, pendingJumpAyah = 6)
        val next = ReaderInteraction.reduce(jumping, ReaderInteractionEvent.SearchNavigated)
        assertEquals(0, next.pendingJumpAyah)
        assertFalse(next.followEnabled)
    }

    @Test
    fun `chapter advance during jump clears pending jump`() {
        val jumping = idle.copy(followEnabled = true, pendingJumpAyah = 2)
        val next = ReaderInteraction.reduce(jumping, ReaderInteractionEvent.ChapterAdvanceStarted)
        assertEquals(0, next.pendingJumpAyah)
        assertFalse(next.followEnabled)
    }

    @Test
    fun `stale JumpSettled after newer jump leaves new pending intact`() {
        var state = idle
        state = ReaderInteraction.reduce(
            state,
            ReaderInteractionEvent.JumpRequested(5, resumeFollowIfPlaying = true),
        )
        state = ReaderInteraction.reduce(
            state,
            ReaderInteractionEvent.JumpRequested(9, resumeFollowIfPlaying = true),
        )
        state = ReaderInteraction.reduce(state, ReaderInteractionEvent.JumpSettled(5))
        assertEquals(9, state.pendingJumpAyah)
    }

    @Test
    fun `annotation close preserves prior follow choice`() {
        val following = idle.copy(followEnabled = true)
        val open = ReaderInteraction.reduce(following, ReaderInteractionEvent.SetAnnotating(true))
        assertFalse(ReaderInteraction.shouldFollowPlayback(open))
        val closed = ReaderInteraction.reduce(open, ReaderInteractionEvent.SetAnnotating(false))
        assertTrue(closed.followEnabled)
        assertTrue(ReaderInteraction.shouldFollowPlayback(closed))

        val notFollowing = idle.copy(followEnabled = false)
        val openOff = ReaderInteraction.reduce(notFollowing, ReaderInteractionEvent.SetAnnotating(true))
        val closedOff = ReaderInteraction.reduce(openOff, ReaderInteractionEvent.SetAnnotating(false))
        assertFalse(closedOff.followEnabled)
        assertFalse(ReaderInteraction.shouldFollowPlayback(closedOff))
    }

    @Test
    fun `shouldFollowPlayback false while annotating even if follow on`() {
        assertFalse(
            ReaderInteraction.shouldFollowPlayback(
                idle.copy(followEnabled = true, annotating = true, pendingJumpAyah = 0),
            ),
        )
    }

    @Test
    fun `word tap waits for the seek instead of homing onto the previous ayah`() {
        assertTrue(ReaderInteraction.wordTapAwaitingSeek(target = 10, pendingWordTapAyah = 14))
        assertFalse(ReaderInteraction.wordTapAwaitingSeek(target = 14, pendingWordTapAyah = 14))
        assertFalse(ReaderInteraction.wordTapAwaitingSeek(target = 14, pendingWordTapAyah = null))
    }

    @Test
    fun `shouldHomeOntoPlaybackTarget skips same target while follow stays on`() {
        // Pause/play and seek flicker must not re-home a tall mid-verse.
        assertFalse(
            ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = 12,
                justEnabledFollow = false,
                lastHomedTarget = 12,
            ),
        )
        assertTrue(
            ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = 13,
                justEnabledFollow = false,
                lastHomedTarget = 12,
            ),
        )
        assertTrue(
            ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = 12,
                justEnabledFollow = true,
                lastHomedTarget = 12,
            ),
        )
        assertTrue(
            ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = 12,
                justEnabledFollow = false,
                lastHomedTarget = null,
            ),
        )
    }

    @Test
    fun `playback recovery restores word directly when playing ayah is visibly tall`() {
        assertTrue(
            ReaderInteraction.shouldRestoreWordBeforeVerseHome(
                verseHomeRequested = true,
                playingAyahHasLiveTallGeometry = true,
            ),
        )
        assertFalse(
            ReaderInteraction.shouldRestoreWordBeforeVerseHome(
                verseHomeRequested = false,
                playingAyahHasLiveTallGeometry = true,
            ),
        )
        // Wholly offscreen and normal-height playing ayahs still need verse focus.
        assertFalse(
            ReaderInteraction.shouldRestoreWordBeforeVerseHome(
                verseHomeRequested = true,
                playingAyahHasLiveTallGeometry = false,
            ),
        )
    }

    @Test
    fun `display reflow recovery follows the latest focus owner`() {
        listOf(
            ReflowCase(false, true, 12, true, null),
            ReflowCase(true, false, 12, true, LayoutReflowRecovery(4, false)),
            ReflowCase(true, true, null, true, LayoutReflowRecovery(4, false)),
            ReflowCase(true, true, 12, false, LayoutReflowRecovery(12, false)),
            ReflowCase(true, true, 12, true, LayoutReflowRecovery(12, true)),
            ReflowCase(true, true, 0, false, LayoutReflowRecovery(0, false)),
        ).forEach { case ->
            assertEquals(
                case.expected,
                ReaderInteraction.layoutReflowRecovery(
                    layoutChanged = case.changed,
                    playbackOwnsFocus = case.ownsPlayback,
                    playingAyah = case.playingAyah,
                    stickyAyah = 4,
                    playingAyahHasLiveTallGeometry = case.playingTall,
                ),
            )
        }
    }

    @Test
    fun `layout sticky ayah ignores other surah playback and basmalah`() {
        assertEquals(12, ReaderInteraction.layoutStickyAyah(true, 12, 4))
        assertEquals(4, ReaderInteraction.layoutStickyAyah(false, 12, 4))
        assertEquals(4, ReaderInteraction.layoutStickyAyah(true, 0, 4))
    }

    @Test
    fun `word-play seed skips verse home so tall-ayah bottom taps stay put`() {
        // Screen sets lastHomed = tapped ayah and followWasEnabled = true before
        // EnableFollow so justEnabled is false and the same target does not re-home.
        assertFalse(
            ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = 141,
                justEnabledFollow = false,
                lastHomedTarget = 141,
            ),
        )
        // Normal/offscreen return still homes once visible-tall restore does not apply.
        assertTrue(
            ReaderInteraction.shouldHomeOntoPlaybackTarget(
                target = 141,
                justEnabledFollow = true,
                lastHomedTarget = null,
            ),
        )
    }

    @Test
    fun `word follow requires actual play but resume may restore held word once`() {
        // End of last ayah: isPlaying false while chrome may still be recessed.
        assertFalse(
            ReaderInteraction.shouldKeepWordInView(
                followPlayback = true,
                isPlaying = false,
                hasActiveWord = true,
            ),
        )
        assertTrue(
            ReaderInteraction.shouldKeepWordInView(
                followPlayback = true,
                isPlaying = true,
                hasActiveWord = true,
            ),
        )
        assertTrue(
            ReaderInteraction.shouldKeepWordInView(
                followPlayback = true,
                isPlaying = false,
                hasActiveWord = true,
                restoreRequested = true,
            ),
        )
        // A pending jump, note, hand scroll, or Ink Lab freeze makes the
        // arbiter's followPlayback false; resume restoration must still yield.
        assertFalse(
            ReaderInteraction.shouldKeepWordInView(
                followPlayback = false,
                isPlaying = true,
                hasActiveWord = true,
                restoreRequested = true,
            ),
        )
        assertFalse(
            ReaderInteraction.shouldKeepWordInView(
                followPlayback = true,
                isPlaying = true,
                hasActiveWord = false,
                restoreRequested = true,
            ),
        )
    }

    // --- Pressing play on a leaf ---

    private val leafFirst = ReaderInteraction.MushafPlayTarget(18, 17, 4)

    // Page 293 as the pager sees it: al-Isra ends on it and al-Kahf opens.
    private val leaf293 = setOf(
        17 to 105, 17 to 106, 17 to 107, 17 to 108, 17 to 109, 17 to 110, 17 to 111,
        18 to 1, 18 to 2, 18 to 3, 18 to 4, 18 to 5,
    )

    @Test
    fun `a leaf of another chapter recites that chapter, not the loaded one`() {
        // Scrubbed from al-Baqarah to a leaf of al-Kahf: the target is the
        // leaf's own first word, so the caller loads surah 18 rather than
        // resuming surah 2 and turning the page away.
        val target = ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = 0,
            loadedSurahId = 2,
            heldAyah = 40,
            leafFirstWord = leafFirst,
            leafAyahs = leaf293,
        )
        assertEquals(ReaderInteraction.MushafPlayTarget(18, 17, 4), target)
    }

    @Test
    fun `a leaf deep in the loaded chapter starts on the leaf, not the chapter`() {
        // Nothing is playing, so nothing is held: page forty of al-Baqarah
        // begins at page forty and not at verse one.
        val target = ReaderInteraction.mushafPlayTarget(
            pendingJumpAyah = 0,
            loadedSurahId = 2,
            heldAyah = null,
            leafFirstWord = ReaderInteraction.MushafPlayTarget(2, 253, 3),
            leafAyahs = setOf(2 to 253, 2 to 254, 2 to 255),
        )
        assertEquals(ReaderInteraction.MushafPlayTarget(2, 253, 3), target)
    }

    @Test
    fun `pause and play in place resumes rather than restarting the page`() {
        // The held verse stands on this very leaf: play is the other half of
        // the pause, and must not seek back to the top of the page.
        assertEquals(
            null,
            ReaderInteraction.mushafPlayTarget(
                pendingJumpAyah = 0,
                loadedSurahId = 17,
                heldAyah = 108,
                leafFirstWord = leafFirst,
                leafAyahs = leaf293,
            ),
        )
    }

    @Test
    fun `a playhead left behind on another leaf does not hold the transport`() {
        // Same chapter, but the reader has turned away from where they paused.
        assertEquals(
            leafFirst,
            ReaderInteraction.mushafPlayTarget(
                pendingJumpAyah = 0,
                loadedSurahId = 17,
                heldAyah = 3,
                leafFirstWord = leafFirst,
                leafAyahs = leaf293,
            ),
        )
    }

    @Test
    fun `a verse asked for by the index outranks the leaf it lands on`() {
        // The leaf is that request's consequence; answering with its first word
        // would round the asked-for verse down to the top of its page.
        assertEquals(
            ReaderInteraction.MushafPlayTarget(18, 60, null),
            ReaderInteraction.mushafPlayTarget(
                pendingJumpAyah = 60,
                loadedSurahId = 18,
                heldAyah = null,
                leafFirstWord = leafFirst,
                leafAyahs = leaf293,
            ),
        )
    }

    @Test
    fun `a leaf with no words of its own leaves the transport alone`() {
        assertEquals(
            null,
            ReaderInteraction.mushafPlayTarget(
                pendingJumpAyah = 0,
                loadedSurahId = 2,
                heldAyah = 40,
                leafFirstWord = null,
                leafAyahs = emptySet(),
            ),
        )
    }
}

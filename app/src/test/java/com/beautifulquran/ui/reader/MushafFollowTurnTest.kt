package com.beautifulquran.ui.reader

import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.ui.theme.ReturnArrowHeading
import com.beautifulquran.ui.theme.rotationDeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the leaf turns under a recitation that is still on it. */
class MushafFollowTurnTest {

    @Test
    fun `the turn begins inside the leaf's last word, not after it`() {
        // A second-long final word is left with half a second of voice still
        // on the page it is leaving — the paper moves while the reader is
        // still hearing the leaf, which is what turning a page for someone
        // looks like.
        assertEquals(500L, mushafTurnLeadDelayMs(1_000L, 1f))
        assertEquals(1_500L, mushafTurnLeadDelayMs(2_000L, 1f))
    }

    @Test
    fun `a word shorter than the lead turns at once`() {
        // There is no negative wait to take. A word the lead outruns is a word
        // the turn should already have started under, so it starts now.
        assertEquals(0L, mushafTurnLeadDelayMs(500L, 1f))
        assertEquals(0L, mushafTurnLeadDelayMs(120L, 1f))
    }

    @Test
    fun `the wait is in the reader's own time, not the reciter's`() {
        // Playback speed shortens the word on the clock, so the dwell has to
        // be measured after it: at double speed a two-second word is one
        // second of listening, and the lead comes out of that one.
        assertEquals(500L, mushafTurnLeadDelayMs(2_000L, 2f))
        assertEquals(3_500L, mushafTurnLeadDelayMs(2_000L, 0.5f))
        // Slower listening never turns sooner than faster listening.
        assertTrue(
            mushafTurnLeadDelayMs(3_000L, 0.75f) >
                mushafTurnLeadDelayMs(3_000L, 1.5f),
        )
    }

    @Test
    fun `a nonsense speed cannot stall the turn forever`() {
        // Zero would divide the dwell into an eternity and strand the reader
        // on a leaf the voice has left.
        assertTrue(mushafTurnLeadDelayMs(1_000L, 0f) < 60_000L)
    }

    @Test
    fun `basmalah starts a voice page with every ayah waiting under paper`() {
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(
                pageOwnsVoice = true,
                ayah = 1,
                activeWordAyah = null,
                frontierAyah = null,
                basmalahActive = true,
                hasSearchFlash = false,
            ),
        )
        // A word retained from the outgoing playlist cannot steal the first
        // ayah's pack while the basmalah is the real timing owner.
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(true, 1, 1, 1, true, false),
        )
    }

    @Test
    fun `first ayah stays recessed between basmalah and its first word`() {
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(
                pageOwnsVoice = true,
                ayah = 1,
                activeWordAyah = null,
                frontierAyah = 1,
                basmalahActive = false,
                hasSearchFlash = false,
                frontierWaitingForFirstWord = true,
            ),
        )
        assertEquals(
            MushafInkPackKind.ACTIVE_WORD,
            mushafInkPackKind(true, 1, 1, 1, false, false),
        )
    }

    @Test
    fun `completed ayah stays full through its audio tail`() {
        assertEquals(
            MushafInkPackKind.STATIC,
            mushafInkPackKind(
                pageOwnsVoice = true,
                ayah = 1,
                activeWordAyah = null,
                frontierAyah = 1,
                basmalahActive = false,
                hasSearchFlash = false,
                frontierWaitingForFirstWord = false,
            ),
        )
    }

    @Test
    fun `search focus gives every non-target ayah a paper-cover pack`() {
        assertEquals(
            MushafInkPackKind.SEARCH_BACKGROUND,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 2,
                activeWordAyah = null,
                frontierAyah = null,
                basmalahActive = false,
                hasSearchFlash = false,
                hasSearchFocus = true,
            ),
        )
    }

    @Test
    fun `active pack cannot flash through an old recess-only layer`() {
        assertEquals(
            InkEngine.State.Upcoming.inkAlpha(),
            mushafLayerTransitionAlpha(
                hasWashLayer = false,
                currentPackHasMotions = true,
                resolvedAlpha = 1f,
            ),
            0f,
        )
        assertEquals(1f, mushafLayerTransitionAlpha(true, true, 1f), 0f)
        assertEquals(0.4f, mushafLayerTransitionAlpha(false, false, 0.4f), 0f)
    }

    @Test
    fun `selected ayah enters from its existing paper cover`() {
        val waitingCover = 1f - InkEngine.State.Upcoming.inkAlpha()
        assertEquals(waitingCover, ayahRecessCoverTarget(false, true), 0f)
        assertEquals(waitingCover, ayahRecessCoverTarget(true, false), 0f)
        assertEquals(0f, ayahRecessCoverTarget(false, false), 0f)
    }

    @Test
    fun `voice page retains read ayahs and covers those beyond the active word`() {
        assertEquals(
            MushafInkPackKind.STATIC,
            mushafInkPackKind(true, 4, 5, 5, false, false),
        )
        assertEquals(
            MushafInkPackKind.ACTIVE_WORD,
            mushafInkPackKind(true, 5, 5, 5, false, false),
        )
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(true, 6, 5, 5, false, false),
        )
    }

    @Test
    fun `Back retains earlier verses while the returned verse waits for its first word`() {
        for (ownsVoice in listOf(false, true)) {
            val packs = (1..12).map { ayah ->
                mushafInkPackKind(
                    pageOwnsVoice = ownsVoice,
                    ayah = ayah,
                    activeWordAyah = null,
                    frontierAyah = 11,
                    basmalahActive = false,
                    hasSearchFlash = false,
                    frontierWaitingForFirstWord = true,
                    waitingForVoice = true,
                )
            }
            assertEquals(
                List(10) { MushafInkPackKind.STATIC } + List(2) { MushafInkPackKind.UPCOMING },
                packs,
            )
        }
    }

    @Test
    fun `a waiting leaf without a known verse still cannot flash full ink`() {
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(false, 11, null, null, false, false, waitingForVoice = true),
        )
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(false, 11, null, 11, false, false, waitingForVoice = true),
        )
    }

    @Test
    fun `the verse the voice just left keeps its clocks while its glimmer dries`() {
        assertEquals(
            MushafInkPackKind.ACTIVE_WORD,
            mushafInkPackKind(true, 4, 5, 5, false, false, drying = true),
        )
        // A verse the reciter has gone back behind still waits under paper.
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(true, 6, 5, 5, false, false, drying = true),
        )
    }

    @Test
    fun `a manually browsed page remains fully readable`() {
        assertEquals(
            MushafInkPackKind.STATIC,
            mushafInkPackKind(false, 6, 5, 5, false, false),
        )
    }

    @Test
    fun `an idle search hit owns a flash pack without becoming playback`() {
        assertEquals(
            MushafInkPackKind.SEARCH_FLASH,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 8,
                activeWordAyah = null,
                frontierAyah = null,
                basmalahActive = false,
                hasSearchFlash = true,
            ),
        )
    }

    @Test
    fun `voice page keeps live clocks while the old page settles out`() {
        assertTrue(mushafUsesLiveInk(isSettled = false, isVoicePage = true))
        assertTrue(mushafUsesLiveInk(isSettled = true, isVoicePage = false))
        assertFalse(mushafUsesLiveInk(isSettled = false, isVoicePage = false))
        assertTrue(
            mushafUsesLiveInk(
                isSettled = false,
                isVoicePage = false,
                pageHasActiveWord = true,
            ),
        )
    }

    @Test
    fun `a follow-turn leaf waits under paper until the voice arrives`() {
        assertTrue(
            mushafUsesLiveInk(
                isSettled = false,
                isVoicePage = false,
                waitingForVoice = true,
            ),
        )
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 12,
                activeWordAyah = 11,
                frontierAyah = 11,
                basmalahActive = false,
                hasSearchFlash = false,
                waitingForVoice = true,
            ),
        )
        assertEquals(
            MushafInkPackKind.STATIC,
            mushafInkPackKind(false, 12, 11, 11, false, false),
        )
        assertEquals(
            MushafInkPackKind.ACTIVE_WORD,
            mushafInkPackKind(
                pageOwnsVoice = true,
                ayah = 12,
                activeWordAyah = 12,
                frontierAyah = 12,
                basmalahActive = false,
                hasSearchFlash = false,
                waitingForVoice = true,
            ),
        )
        // Tap on a dialed leaf: the word is already known, the voice page
        // is not. That ayah must wash, not sit under Upcoming paper.
        assertEquals(
            MushafInkPackKind.ACTIVE_WORD,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 12,
                activeWordAyah = 12,
                frontierAyah = 12,
                basmalahActive = false,
                hasSearchFlash = false,
                waitingForVoice = true,
            ),
        )
        // Play-start used to drop waitingForVoice before pageOwnsVoice.
        // The leaf still has the word — keep Active so the wash is not
        // disposed, and keep later ayahs recessed.
        assertEquals(
            MushafInkPackKind.ACTIVE_WORD,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 12,
                activeWordAyah = 12,
                frontierAyah = 12,
                basmalahActive = false,
                hasSearchFlash = false,
                waitingForVoice = false,
                pageHasActiveWord = true,
            ),
        )
        assertEquals(
            MushafInkPackKind.UPCOMING,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 13,
                activeWordAyah = 12,
                frontierAyah = 12,
                basmalahActive = false,
                hasSearchFlash = false,
                waitingForVoice = false,
                pageHasActiveWord = true,
            ),
        )
        // A settled leaf the reader is only browsing must stay full ink.
        assertEquals(
            MushafInkPackKind.STATIC,
            mushafInkPackKind(
                pageOwnsVoice = false,
                ayah = 80,
                activeWordAyah = 12,
                frontierAyah = 12,
                basmalahActive = false,
                hasSearchFlash = false,
                waitingForVoice = false,
                pageHasActiveWord = false,
            ),
        )
    }

    @Test
    fun `a repeat at the page tail does not turn forward`() {
        assertFalse(
            mushafTailTurnAllowed(
                nextTimingPage = 58,
                followingPage = 59,
                isFinalAyah = false,
            ),
        )
        assertTrue(
            mushafTailTurnAllowed(
                nextTimingPage = 59,
                followingPage = 59,
                isFinalAyah = false,
            ),
        )
        assertFalse(
            "a pause holds the finished verse",
            mushafTailTurnAllowed(
                nextTimingPage = null,
                followingPage = 59,
                isFinalAyah = false,
                holdsVerseEnd = true,
            ),
        )
        assertFalse(
            mushafTailTurnAllowed(
                nextTimingPage = null,
                followingPage = 59,
                isFinalAyah = true,
            ),
        )
    }

    @Test
    fun `a chapter handed on to while following turns the page, not jumps`() {
        // Al-Fatihah ends on leaf 0; al-Baqarah opens on leaf 1.
        assertTrue(mushafChapterHandOffTurns(0, 1, followingVoice = true))
        assertTrue(mushafChapterHandOffTurns(300, 298, followingVoice = true))
    }

    @Test
    fun `a chapter hand-off keeps the jump when it is far, the same leaf, or unfollowed`() {
        assertFalse(mushafChapterHandOffTurns(603, 0, followingVoice = true))
        assertFalse(mushafChapterHandOffTurns(5, 5, followingVoice = true))
        assertFalse(mushafChapterHandOffTurns(0, 1, followingVoice = false))
    }

    @Test
    fun `autoplay leaves a leaf turned to by hand where it is`() {
        fun leaves(finished: Int, opened: Int, following: Boolean, on: Set<Int>) =
            mushafHandOffLeavesLeaf(finished, opened, following, on)
        assertTrue(leaves(2, 3, following = false, on = setOf(18)))
        // Following the voice, or still on the chapter that played out.
        assertFalse(leaves(2, 3, following = true, on = setOf(18)))
        assertFalse(leaves(2, 3, following = false, on = setOf(2, 3)))
        // A chapter the reader opened, not one autoplay moved on to.
        assertFalse(leaves(0, 3, following = false, on = setOf(18)))
        assertFalse(leaves(2, 36, following = false, on = setOf(18)))
        // A leaf that names no verse says nothing about what is being read.
        assertFalse(leaves(2, 3, following = false, on = emptySet()))
    }

    @Test
    fun `a delayed turn cannot be inherited by another word or seek`() {
        val expected = ActiveWord(
            ayah = 77,
            wordPosition = 27,
            startMs = 1_000,
            durationMs = 800,
            activation = 4,
        )
        assertTrue(mushafSameActivation(expected, expected.copy()))
        assertFalse(mushafSameActivation(expected, expected.copy(wordPosition = 25)))
        assertFalse(mushafSameActivation(expected, expected.copy(activation = 5)))
        assertFalse(mushafSameActivation(expected, null))
    }

    @Test
    fun `a font wait cannot turn onto a stale leaf while fade-led focus stays unchanged`() {
        val waiting = MushafPlayback(
            activeAyah = 11, reciting = true, playingHere = true,
            playingAyah = 11, inkId = 4,
        )
        assertTrue(mushafSamePlayback(11, 4, waiting))
        // Media3 advances to the next leaf before the focus poll catches up.
        assertFalse(mushafSamePlayback(11, 4, waiting.copy(playingAyah = 12, inkId = 5)))
        // A restart or repeat changes the performance even within the same verse.
        assertFalse(mushafSamePlayback(11, 4, waiting.copy(inkId = 5)))
    }

    @Test
    fun `mushaf return points toward the playing leaf, left or right`() {
        // reverseLayout: later pages sit to the left of the leaf in view.
        // A mushaf is bound on the right, so a later leaf lies leftward.
        assertEquals(MushafReturnWay.Left, mushafReturnWay(currentPage = 45, playbackPage = 46))
        assertEquals(MushafReturnWay.Right, mushafReturnWay(currentPage = 45, playbackPage = 44))
        assertEquals(null, mushafReturnWay(currentPage = 45, playbackPage = 45))
        // A book of the translation is bound on the left, and a page number is
        // not a direction: the same two leaves lie the other way.
        assertEquals(
            MushafReturnWay.Right,
            mushafReturnWay(currentPage = 45, playbackPage = 46, rightToLeft = false),
        )
        assertEquals(
            MushafReturnWay.Left,
            mushafReturnWay(currentPage = 45, playbackPage = 44, rightToLeft = false),
        )
        assertEquals(
            null,
            mushafReturnWay(currentPage = 45, playbackPage = 45, rightToLeft = false),
        )
    }

    @Test
    fun `qalam rest pose is down so a quarter turn faces a neighbour leaf`() {
        assertEquals(0f, ReturnArrowHeading.Down.rotationDeg())
        assertEquals(90f, ReturnArrowHeading.Left.rotationDeg())
        assertEquals(180f, ReturnArrowHeading.Up.rotationDeg())
        assertEquals(270f, ReturnArrowHeading.Right.rotationDeg())
    }

    @Test
    fun `only the current leaf owns a tap`() {
        assertTrue(mushafLeafAcceptsTap(pageIndex = 11, currentPage = 11))
        assertFalse(mushafLeafAcceptsTap(pageIndex = 10, currentPage = 11))
        assertFalse(mushafLeafAcceptsTap(pageIndex = 12, currentPage = 11))
    }

    @Test
    fun `a tapped leaf waits under paper until the voice arrives`() {
        // Dialed or hand-turned: full ink. A tap must cover it the way a
        // follow turn covers the next leaf, or the wash has nothing to fill.
        assertTrue(
            mushafLeafWaitingForVoice(pageNumber = 50, waitingPage = 0, heldPage = 50),
        )
        assertTrue(
            mushafLeafWaitingForVoice(pageNumber = 50, waitingPage = 50, heldPage = null),
        )
        assertFalse(
            mushafLeafWaitingForVoice(pageNumber = 50, waitingPage = 0, heldPage = null),
        )
        assertFalse(
            mushafLeafWaitingForVoice(pageNumber = 49, waitingPage = 50, heldPage = 50),
        )
    }

    @Test
    fun `a tap seed must not release the waiting leaf`() {
        assertFalse(
            mushafWaitingLeafReleased(waitingPage = 50, voicePage = 50, fromTap = true),
        )
        assertTrue(
            mushafWaitingLeafReleased(waitingPage = 50, voicePage = 50, fromTap = false),
        )
        assertFalse(
            mushafWaitingLeafReleased(waitingPage = 50, voicePage = 49, fromTap = false),
        )
    }

    @Test
    fun `a tapped leaf holds against follow until the seek names it`() {
        assertTrue(mushafHoldBlocksFollow(heldPage = 12, voicePage = 11))
        assertTrue(mushafHoldBlocksFollow(heldPage = 12, voicePage = null))
        assertFalse(mushafHoldBlocksFollow(heldPage = 12, voicePage = 12))
        assertFalse(mushafHoldBlocksFollow(heldPage = null, voicePage = 12))
    }

    @Test
    fun `catch-up does not rewind a lead turn while the last word is still being said`() {
        // Paper is already on 12 because we turned inside page 11's last
        // word. The voice is still on 11. Rewinding would bounce: 12, 11, 12.
        assertTrue(
            mushafLeadTurnHoldsPager(voicePage = 11, visiblePage = 12, waitingPage = 12),
        )
        // Voice arrived: the wait is over, ordinary follow applies.
        assertFalse(
            mushafLeadTurnHoldsPager(voicePage = 12, visiblePage = 12, waitingPage = 12),
        )
        // Still on the spoken leaf — the turn has not happened yet.
        assertFalse(
            mushafLeadTurnHoldsPager(voicePage = 11, visiblePage = 11, waitingPage = 12),
        )
        // No lead in flight: a real seek behind the reader must catch up.
        assertFalse(
            mushafLeadTurnHoldsPager(voicePage = 11, visiblePage = 12, waitingPage = 0),
        )
    }

    @Test
    fun `follow does not steal a leaf it did not put on the paper`() {
        assertTrue(mushafFollowOwnsVisiblePage(currentPageIndex = 11, followPage = 11))
        assertFalse(mushafFollowOwnsVisiblePage(currentPageIndex = 12, followPage = 11))
    }
}

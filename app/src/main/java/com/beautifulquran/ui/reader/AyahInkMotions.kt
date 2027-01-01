package com.beautifulquran.ui.reader

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import com.beautifulquran.domain.RewindCovers
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.Word
import com.beautifulquran.domain.ActiveWord
import com.beautifulquran.domain.HighlightPlaybackSample
import com.beautifulquran.domain.TajweedPacing

/** Shared ink clocks for one ayah — used by [AyahBlock] and mushaf lines. */
internal data class AyahInkPack(
    val motions: List<InkMotion>,
    val recessCover: State<Float>,
    val markAlpha: State<Float>,
    val searchHitWash: RepeatWash,
    val searchHitWordPositions: Set<Int> = emptySet(),
    val searchFocusPositions: Set<Int>? = null,
    val searchBackgroundAlpha: State<Float>,
    /** A motionless mushaf ayah that still waits beneath the page recess. */
    val wholeAyahRecess: Boolean = false,
    /** The rewind before a repeat, for text not in Arabic word order ([englishRewindShares]); null when nothing plays. */
    val rewind: State<RewindCovers?>? = null,
)

internal fun ayahRecessCoverTarget(dimmed: Boolean, enteringFromRecess: Boolean): Float =
    if (dimmed || enteringFromRecess) 1f - InkEngine.State.Upcoming.inkAlpha() else 0f

/**
 * The active word's wash for one ayah, before [rememberInkMotions] turns it
 * into per-word clocks: its sweep, tajweed pacing, and what it carries in from
 * the word before and lends to the word after (wasl bloom, short-word lead).
 * [AyahBlock] and [rememberAyahInkPack] both build it with [rememberAyahWordWash],
 * so the scrolling reader and the mushaf can never drift apart.
 */
internal class AyahWordWash(
    val sweepMs: Int?,
    val repeatDwellMs: Int?,
    val activation: Long,
    val pacing: TajweedPacing.Curve?,
    val inks: List<InkEngine.Word>,
    val activeIndex: Int,
    val outgoingLead: InkEngine.ShortWordLead?,
    val incomingLeadReach: Float,
    val activeRevealStart: Float,
    val waslPrefixes: List<WaslPrefix?>,
    /** The letters the reciter holds in the active word, for the glow themes' light. */
    val said: SaidWord?,
)

/**
 * Letter-level tajweed pacing of the active word's sweep (Ink Lab toggle,
 * docs/TAJWEED_PACING.md): null keeps the plain constant-rate wash. Gated on
 * this ayah owning the active word — not the fade-led isActiveAyah — so a
 * waqf hold is not dropped 500 ms before the audio boundary (see
 * InkEngine.wordState). The verse-closing word is flagged so its waqf can be
 * sustained.
 */
internal fun activeWordPacing(
    words: List<Word>,
    activeWord: ActiveWord?,
    /** The reciter stopped before this word ([InkEngine.stoppedBefore]): it was started afresh. */
    stoppedBefore: Boolean = false,
    /** What is heard of a word whose end is drawn out ([drawnOutVoice]). */
    voice: TajweedPacing.Voice? = null,
    /** The last word of the verse before, when the reciter joined this verse to it. */
    joinedFrom: String? = null,
    /** The word the reciter runs on to ([nextJoined]). */
    nextArabic: String? = null,
): TajweedPacing.Curve? =
    activeWord?.let { aw ->
        val idx = words.indexOfFirst { it.position == aw.wordPosition }
        words.getOrNull(idx)?.let { word ->
            InkEngine.pacing(
                arabic = word.arabic,
                activeWord = aw,
                // Joined to the next verse it is a word like any other, not a stop.
                isAyahFinal = word.position == words.lastOrNull()?.position && aw.runsOnFrom == null,
                // No wasl entry hold on a word the reciter started afresh.
                prevArabic = (words.getOrNull(idx - 1)?.arabic ?: joinedFrom.takeIf { idx == 0 })
                    ?.takeUnless { stoppedBefore },
                voice = voice,
                nextArabic = nextArabic,
            )
        }
    }

/** The Arabic after the active word when the reciter goes straight on to it: not at a stop, nor before a repeat. */
internal fun nextJoined(words: List<Word>, activeIndex: Int, activeWord: ActiveWord?, stoppedAfter: Boolean): String? =
    words.getOrNull(activeIndex + 1)?.takeIf {
        activeIndex >= 0 && !stoppedAfter && activeWord?.nextWordPosition == it.position
    }?.arabic

/**
 * The lead a short next word takes from the active word's tail
 * ([InkEngine.shortWordLead]), or null: no adjacent next word in this ayah, a
 * tap-seeded word, a next owner that is not the following word (a repeat
 * backtrack), or [enabled] false (English Scroll's words are not Arabic).
 */
internal fun outgoingShortWordLead(
    words: List<Word>,
    activeIndex: Int,
    activeWord: ActiveWord?,
    sweepMs: Int?,
    activePaced: Boolean,
    connected: Boolean,
    playbackSpeed: Float,
    enabled: Boolean,
): InkEngine.ShortWordLead? =
    words.getOrNull(activeIndex + 1)?.takeIf {
        enabled && activeIndex >= 0 && activeWord?.fromTap != true &&
            activeWord?.nextWordPosition == it.position
    }?.let { next ->
        InkEngine.shortWordLead(
            activeSweepMs = sweepMs,
            activePaced = activePaced,
            activeRepeat = activeWord?.isRepeat == true,
            nextArabic = next.arabic,
            nextSweepMs = InkEngine.nextSweepMs(activeWord, playbackSpeed),
            nextPaced = InkEngine.paces(
                next.arabic,
                isAyahFinal = next.position == words.lastOrNull()?.position,
                prevArabic = words[activeIndex].arabic,
            ),
            connected = connected,
        )
    }

/**
 * Where the active word's main wash starts: the edge its wasl bloom reached
 * during the previous word's tail when it took over by playing on, else the
 * short-word lead's reach ([incomingLeadReach], 0 when nothing led it in).
 */
internal fun activeWashRevealStart(
    carriedIncoming: Boolean,
    incomingConnection: TajweedPacing.Connection?,
    incomingHandoff: Float,
    mainFeather: Float,
    incomingLeadReach: Float,
): Float = if (carriedIncoming && incomingConnection != null) {
    waslWashProgress(
        windowProgress = incomingHandoff,
        endProgress = waslContinuationStart(
            prefixFraction = incomingConnection.prefixFraction,
            mainFeather = mainFeather,
        ),
    )
} else {
    // A short word led in during its predecessor's tail continues from there.
    incomingLeadReach
}

/**
 * Each word's carry-in for this frame's wash, aligned with the ayah's words.
 * [fullWindow] is a latched window (1) that redraws exactly the partial edge
 * carried across handoff while the active word's ordinary sweep continues
 * from it; [outgoingWindow] and [leadWindow] are the live 0→1 windows of the
 * active word's wasl bloom and short-word lead on the next word.
 */
internal fun ayahWaslPrefixes(
    wordCount: Int,
    activeIndex: Int,
    carriedIncoming: Boolean,
    incomingConnection: TajweedPacing.Connection?,
    outgoingConnection: TajweedPacing.Connection?,
    incomingHandoff: Float,
    activeRevealStart: Float,
    incomingLeadReach: Float,
    outgoingLead: InkEngine.ShortWordLead?,
    mainFeather: Float,
    fullWindow: State<Float>,
    outgoingWindow: State<Float>,
    leadWindow: State<Float>,
    /** [InkEngine.ShortWordLead.share] of the lead that brought the active word in, or 0. */
    incomingLeadShare: Float = 0f,
    /**
     * The active word is said again, or the next was read before: neither has
     * a first letter to bring in. Its black shows wherever a rewind has washed
     * the word back ([RepeatRewind]), under ink that should be all orange.
     */
    activeRepeats: Boolean = false,
    nextRead: Boolean = false,
    /** The voice holds the lent letter where it is lent ([ActiveWord.meetingMs]): it is wholly inked there. */
    held: Boolean = false,
    /** How much of that ink the active word came in with: it stays while the word's own wash passes over it. */
    incomingHeld: Float = 0f,
): List<WaslPrefix?> = (0 until wordCount).map { index ->
    when {
        index == activeIndex && activeRepeats || index == activeIndex + 1 && nextRead -> null
        // Preserve the outgoing bloom's reached edge only across a natural
        // adjacent handoff. A seek bumps activation and starts clean.
        index == activeIndex && carriedIncoming && incomingConnection != null ->
            WaslPrefix(
                windowProgress = fullWindow,
                endProgress = activeRevealStart,
                feather = mainFeather,
                letterEndProgress = waslWashProgress(incomingHandoff, incomingConnection.prefixFraction),
                heldEndProgress = waslWashProgress(incomingHeld, InkEngine.heldLetterProgress(incomingConnection.prefixFraction)),
            )
        index == activeIndex + 1 && outgoingConnection != null ->
            WaslPrefix(
                windowProgress = outgoingWindow,
                endProgress = waslContinuationStart(
                    prefixFraction = outgoingConnection.prefixFraction,
                    mainFeather = mainFeather,
                ),
                feather = mainFeather,
                letterEndProgress = outgoingConnection.prefixFraction,
                heldEndProgress = if (held) InkEngine.heldLetterProgress(outgoingConnection.prefixFraction) else 0f,
            )
        index == activeIndex && incomingLeadReach > 0f ->
            WaslPrefix(
                windowProgress = fullWindow,
                endProgress = incomingLeadReach,
                feather = mainFeather,
                letterEndProgress = incomingLeadReach,
                glossShare = incomingLeadShare,
            )
        index == activeIndex + 1 && outgoingLead != null ->
            WaslPrefix(
                windowProgress = leadWindow,
                endProgress = outgoingLead.reach,
                feather = InkEngine.tuning.washFeather,
                letterEndProgress = outgoingLead.reach,
                glossShare = outgoingLead.share,
            )
        else -> null
    }
}

/**
 * The voice coming into a verse from the one before without a stop
 * ([ActiveWord.runsOnFrom]). For the verse coming up, [word] is the word before
 * its first: during it the verse's opening letter blooms where tajweed joins
 * the two, and its first word then washes on from there, exactly as at a
 * junction inside a verse.
 */
internal data class VerseArrival(val surahId: Int, val ayah: Int, val word: ActiveWord) {
    /** The verse left, as the wash windows know it: by its number alone. */
    val from: Ayah = Ayah(surahId = surahId, number = ayah - 1, text = "", translation = "", words = emptyList())

    /** The word whose window the letter is lent over: the last word, or the held sound after it ([ActiveWord.meetingMs]). */
    val lender: ActiveWord = word.meetingMs?.let {
        word.copy(startMs = it.first, durationMs = it.last - it.first, spokenMs = it.last - it.first)
    } ?: word

    /** Whether [first], the verse's own active word, is this arrival's: played on into, not tapped or sought. */
    fun leadsInto(first: ActiveWord): Boolean = first.wordPosition == 1 && !first.isRepeat && !first.fromTap && first.tapStartPosition == null &&
        carries(first.playbackActivation, first.playedOn) && first.reciterId == word.reciterId

    /**
     * Whether the verse is still the one the voice was carried into, in ink
     * generation [generation]. Each file is a generation of its own, the change
     * from one to the next counting as one ([PlaybackPositionEvents]), so the
     * join lives on in the next one only if the voice got there by itself.
     */
    fun carries(generation: Long, playedOn: Boolean): Boolean = playedOn && generation == word.playbackActivation + 1L

    /** [carries] for a clock reading of either file, while neither verse has a word. */
    fun carries(at: HighlightPlaybackSample): Boolean = at.item.surah == surahId && when (at.item.ayah) {
        ayah - 1 -> at.inkGeneration == word.playbackActivation
        ayah -> carries(at.inkGeneration, at.playedOn)
        else -> false
    }
}

/**
 * The arrival a verse draws by this frame: from the closing word of the verse
 * before ([closing]), through the moment between the two files when neither
 * verse has a word ([between]), to the end of the verse's own first word.
 */
internal fun verseArrival(
    held: VerseArrival?,
    surahId: Int,
    ayah: Int,
    closing: ActiveWord?,
    activeWord: ActiveWord?,
    between: () -> Boolean,
): VerseArrival? = when {
    closing?.runsOnFrom != null && closing.ayah == ayah - 1 && activeWord == null ->
        held?.takeIf { it.word == closing } ?: VerseArrival(surahId, ayah, closing)
    held == null -> null
    activeWord != null -> held.takeIf { it.leadsInto(activeWord) }
    else -> held.takeIf { between() }
}

/** [verseArrival] for [ayah], given the reader's active word when it is the closing word of the verse before. */
@Composable
internal fun rememberVerseArrival(ayah: Ayah, closing: ActiveWord?, activeWord: ActiveWord?): VerseArrival? {
    val timeline = LocalHighlightTimeline.current
    // Plain memory: every change of its inputs already recomposes the caller.
    val held = remember(ayah.surahId, ayah.number) { arrayOfNulls<VerseArrival>(1) }
    val between = remember(timeline, ayah.surahId, ayah.number) {
        derivedStateOf {
            timeline.sample.value?.sample?.let { held[0]?.carries(it) } == true
        }
    }
    val arrival = verseArrival(held[0], ayah.surahId, ayah.number, closing, activeWord) { between.value }
    SideEffect { held[0] = arrival }
    return arrival
}

/**
 * The one owner of the active word's wash clocks for an ayah ([AyahWordWash]).
 * Not restartable (it returns a value), so its reads stay in the caller's
 * recompose scope, and its remembers and SideEffect keep their order.
 * [shortWordLeads] false skips the short-word lead (English Scroll).
 */
@Composable
internal fun rememberAyahWordWash(
    ayah: Ayah,
    activeWord: ActiveWord?,
    playbackSpeed: Float,
    isActiveAyah: Boolean,
    dimmed: Boolean,
    shortWordLeads: Boolean = true,
    /** The voice running into this verse from the one before ([rememberVerseArrival]), or null. */
    arrival: VerseArrival? = null,
    /** False where the words are English: prose has no letter being held, and its phrases would blink from word to word. */
    holdsLetters: Boolean = true,
): AyahWordWash {
    // The letter fade paces itself to how long the reciter dwells on the
    // word, corrected for the chosen playback speed.
    val sweepMs = InkEngine.sweepMs(activeWord, playbackSpeed)
    // Repeat washes share the same audio handoff but must not inherit the
    // ordinary sweep's visual minimum and continue past the spoken word.
    val repeatDwellMs = InkEngine.repeatDwellMs(activeWord, playbackSpeed)
    val activation = activeWord?.activation ?: 0L
    // Each word's ink behaviour, derived once for the whole ayah. All the
    // policy (upcoming/active/recited/high-water, repeat chain) lives in
    // InkEngine; the render branches only draw what it decided.
    val inks = ayah.words.map { word ->
        InkEngine.word(
            position = word.position,
            activeWord = activeWord,
            isActiveAyah = isActiveAyah,
            dimmed = dimmed,
        )
    }
    val activeIndex = inks.indexOfFirst { it.state == InkEngine.State.Active }
    // The word before this verse's first, in the verse before: while it is said
    // it stands in for this verse's active word, and lends to the first.
    val arriving = arrival?.takeIf { activeIndex < 0 && inks.firstOrNull()?.state == InkEngine.State.Upcoming }
    val arrived = arrival?.takeIf { activeIndex == 0 }
    val previousActive = remember { ActiveWordEntry(activeIndex, activation) }
    val carriedIncoming = remember(activeIndex, activation, arrived != null) {
        arrived != null || carriedFromPrevious(previousActive, activeIndex, activation, activeWord)
    }
    // A join the text writes is drawn only if the reciter made it: a silence
    // across the junction is a stop (WaslByVoice). Settled once per word, so a
    // pause detected late never tears a bloom half drawn; a word taken over by
    // playing on inherits the answer its predecessor drew by.
    val outgoingStopped = remember(activeIndex, activation, activeWord?.wordPosition) {
        activeIndex in 0 until ayah.words.lastIndex && activeWord != null &&
            InkEngine.stoppedBefore(ayah, ayah.words[activeIndex].arabic,
                activeWord.startMs + activeWord.durationMs, activeWord.reciterId)
    }
    val incomingStopped = remember(activeIndex, activation, activeWord?.wordPosition) {
        if (carriedIncoming) previousActive.outgoingStopped
        else activeIndex > 0 && activeWord != null &&
            InkEngine.stoppedBefore(ayah, ayah.words[activeIndex - 1].arabic, activeWord.startMs, activeWord.reciterId)
    }
    val timeline = LocalHighlightTimeline.current
    val segments by remember(timeline, ayah.surahId, ayah.number) {
        derivedStateOf(referentialEqualityPolicy()) {
            timeline.sample.value?.takeIf { it.sample.item.surah == ayah.surahId && it.sample.item.ayah == ayah.number }
                ?.timing?.timings?.segments
        }
    }
    val nextArabic = nextJoined(ayah.words, activeIndex, activeWord, outgoingStopped)
    val closes = activeIndex == ayah.words.lastIndex && activeWord?.runsOnFrom == null
    val hums = nextArabic != null && TajweedPacing.hums(ayah.words[activeIndex].arabic, nextArabic)
    val voice = if (activeWord == null || !closes && !hums) null else
        remember(ayah, activeWord, sweepMs, playbackSpeed, segments, EnglishPauses.pinned.value) {
            drawnOutVoice(ayah, activeWord, sweepMs, playbackSpeed, segments)
        }
    val pacing = activeWordPacing(ayah.words, activeWord, stoppedBefore = incomingStopped, voice = voice,
        // Its opening letter was already held, and inked, at the end of the verse before.
        joinedFrom = arrived?.word?.takeIf { it.meetingMs == null }?.runsOnFrom,
        nextArabic = nextArabic)
    val incomingConnection = if (activeIndex > 0 && !incomingStopped) {
        InkEngine.connection(
            prevArabic = ayah.words[activeIndex - 1].arabic,
            arabic = ayah.words[activeIndex].arabic,
        )
    } else {
        arrived?.let { InkEngine.verseConnection(it, ayah) }
    }
    val outgoingConnection = if (activeIndex in 0 until ayah.words.lastIndex && !outgoingStopped) {
        InkEngine.connection(
            prevArabic = ayah.words[activeIndex].arabic,
            arabic = ayah.words[activeIndex + 1].arabic,
        )
    } else {
        arriving?.let { InkEngine.verseConnection(it, ayah) }
    }
    val lender = arriving?.lender ?: activeWord
    val outgoingProgress = rememberWaslProgress(
        connection = outgoingConnection,
        sweepMs = if (arriving != null) InkEngine.sweepMs(lender, playbackSpeed) else sweepMs,
        // Of another verse: a one-word verse's word must not pass for this one's first.
        identity = if (arriving != null) -arriving.word.wordPosition else activeWord?.wordPosition,
        activation = lender?.activation ?: 0L,
        activeWord = lender,
        playbackSpeed = playbackSpeed,
        verse = arriving?.from ?: ayah,
        intoVerse = arriving?.ayah,
        meeting = arriving?.word?.meetingMs != null,
    )
    // A short next word borrows its bloom time from this word's tail rather
    // than trailing past its own end (InkEngine.shortWordLead).
    val outgoingLead = remember(activeIndex, activation, activeWord?.startMs, activeWord?.reciterId, activeWord?.fromTap, playbackSpeed, outgoingStopped) {
        outgoingShortWordLead(
            words = ayah.words,
            activeIndex = activeIndex,
            activeWord = activeWord,
            sweepMs = sweepMs,
            activePaced = pacing != null,
            // Nor does a short next word lead in across a stop: it waits for its voice.
            connected = outgoingConnection != null || outgoingStopped,
            playbackSpeed = playbackSpeed,
            enabled = shortWordLeads,
        )
    }
    val leadWindow = rememberShortWordLead(
        lead = outgoingLead,
        sweepMs = sweepMs,
        activation = activation,
        activeWord = activeWord,
        playbackSpeed = playbackSpeed,
        verse = ayah,
    )
    val incomingHandoff = if (carriedIncoming) previousActive.outgoingHandoff else 0f
    // Captured at entry: the SideEffect below overwrites the entry with this
    // word's own outgoing lead after the first frame.
    val incomingHeld = remember(activeIndex, activation, arrived != null) {
        if (arrived?.word?.meetingMs != null) incomingHandoff else 0f
    }
    val incomingLeadReach = remember(activeIndex, activation) {
        if (carriedIncoming && incomingConnection == null) previousActive.outgoingLeadReach else 0f
    }
    val incomingLeadShare = remember(activeIndex, activation) {
        if (carriedIncoming && incomingConnection == null) previousActive.outgoingLeadShare else 0f
    }
    SideEffect {
        previousActive.index = activeIndex
        previousActive.activation = activation
        previousActive.generation = activeWord?.playbackActivation ?: 0L
        previousActive.outgoingHandoff = outgoingProgress.atHandoff
        previousActive.outgoingLeadReach = outgoingLead?.reach ?: 0f
        previousActive.outgoingLeadShare = outgoingLead?.share ?: 0f
        previousActive.outgoingStopped = outgoingStopped
    }
    val waslMainFeather = if (pacing != null) {
        InkEngine.pacedFeather()
    } else {
        InkEngine.tuning.washFeather
    }
    val activeRevealStart = activeWashRevealStart(
        carriedIncoming = carriedIncoming,
        incomingConnection = incomingConnection,
        incomingHandoff = incomingHandoff,
        mainFeather = waslMainFeather,
        incomingLeadReach = incomingLeadReach,
    )
    val fullWaslWindow = remember { mutableStateOf(1f) }
    val waslPrefixes = ayahWaslPrefixes(
        wordCount = ayah.words.size,
        activeIndex = activeIndex,
        carriedIncoming = carriedIncoming,
        incomingConnection = incomingConnection,
        outgoingConnection = outgoingConnection,
        incomingHandoff = incomingHandoff,
        activeRevealStart = activeRevealStart,
        incomingLeadReach = incomingLeadReach,
        outgoingLead = outgoingLead,
        mainFeather = waslMainFeather,
        fullWindow = fullWaslWindow,
        outgoingWindow = outgoingProgress.value,
        leadWindow = leadWindow,
        incomingLeadShare = incomingLeadShare,
        activeRepeats = activeWord?.isRepeat == true,
        nextRead = inks.getOrNull(activeIndex + 1)?.state != InkEngine.State.Upcoming,
        held = arriving?.word?.meetingMs != null,
        incomingHeld = incomingHeld,
    )
    val lit = com.beautifulquran.ui.theme.LocalQuranAccents.current.glintInk != null
    val said = remember(lit, holdsLetters, ayah, activeWord, activeIndex, sweepMs, playbackSpeed, segments, incomingStopped, outgoingStopped) {
        if (!lit || activeWord == null || activeIndex < 0) null else saidWord(
            verse = ayah,
            word = activeWord,
            arabic = ayah.words[activeIndex].arabic,
            voicedMs = InkEngine.repeatDwellMs(activeWord, playbackSpeed) ?: sweepMs,
            speed = playbackSpeed,
            segments = segments,
            // A stop lengthens its last letter inside a verse as at its end.
            stops = outgoingStopped || activeIndex == ayah.words.lastIndex && activeWord.runsOnFrom == null,
            prevArabic = ayah.words.getOrNull(activeIndex - 1)?.arabic?.takeUnless { incomingStopped },
            holdsLetters = holdsLetters,
        )
    }
    return AyahWordWash(
        sweepMs = sweepMs,
        repeatDwellMs = repeatDwellMs,
        activation = activation,
        pacing = pacing,
        inks = inks,
        activeIndex = activeIndex,
        outgoingLead = outgoingLead,
        incomingLeadReach = incomingLeadReach,
        activeRevealStart = activeRevealStart,
        waslPrefixes = waslPrefixes,
        said = said,
    )
}

/** The rewind wash for the verse [wash] belongs to, live only while the voice is in it. */
@Composable
internal fun rememberAyahRewind(
    ayah: Ayah,
    wash: AyahWordWash,
    activeWord: ActiveWord?,
    printedLetters: Map<Int, Float>? = null,
): RepeatRewindInk = rememberRepeatRewind(
    verse = ayah,
    live = activeWord != null && wash.inks.any { it.state == InkEngine.State.Active },
    activeWord = activeWord,
    printedLetters = printedLetters,
)

/**
 * The motion owner [AyahBlock] already uses: tajweed pacing, wasl handoff,
 * letter sweep, orange repeat. Mushaf lines must call this — never a second
 * wash clock — so the page and the scrolling reader are the same ink.
 */
@Composable
internal fun rememberAyahInkPack(
    ayah: Ayah,
    activeWord: ActiveWord?,
    playbackSpeed: Float,
    isActiveAyah: Boolean,
    dimmed: Boolean,
    flashWordPosition: Int? = null,
    flashWordPositions: Set<Int> = emptySet(),
    searchFocusPositions: Set<Int>? = null,
    searchFocusActive: Boolean = searchFocusPositions != null,
    /** True while the voice is running: the wet-ink glint dries on a pause. */
    wetInk: Boolean = true,
    /** Mushaf selection enters from the paper cover already on the ayah. */
    initiallyRecessed: Boolean = false,
    arrival: VerseArrival? = null,
    /** False on the English leaf ([rememberAyahWordWash]). */
    holdsLetters: Boolean = true,
): AyahInkPack {
    // Only the verse under the voice is judged; without `active` the page's glimmer never pulsed.
    RequestTarjiPulseLines(ayah, active = isActiveAyah)
    val wash = rememberAyahWordWash(
        ayah = ayah,
        activeWord = activeWord,
        playbackSpeed = playbackSpeed,
        isActiveAyah = isActiveAyah,
        dimmed = dimmed,
        arrival = arrival,
        holdsLetters = holdsLetters,
    )
    val rewind = rememberAyahRewind(ayah, wash, activeWord)
    val motions = rememberInkMotions(
        words = ayah.words,
        inks = wash.inks,
        rewind = rewind,
        // Short words bloom at the reciter's letter pace, borrowing from the
        // word before (InkEngine.visualSweepMs); wasl and Paper's lead-in stay
        // on the voiced sweepMs.
        activeSweepMs = InkEngine.visualSweepMs(
            wash.sweepMs,
            ayah.words.getOrNull(wash.activeIndex)?.arabic,
            paced = wash.pacing != null,
            ledIn = wash.incomingLeadReach > 0f,
            lending = wash.outgoingLead,
        ),
        activeVoicedSweepMs = wash.sweepMs,
        activeRepeatDwellMs = wash.repeatDwellMs,
        pacing = wash.pacing,
        said = wash.said,
        activeRevealStart = wash.activeRevealStart,
        waslPrefixes = wash.waslPrefixes,
        activation = wash.activation,
        activeWord = activeWord,
        playbackSpeed = playbackSpeed,
        verse = ayah,
        sequentialSweeps = false,
        animateLyricInk = false,
        wetInk = wetInk,
    )
    val enteringFromRecess = remember(initiallyRecessed) {
        mutableStateOf(initiallyRecessed)
    }
    LaunchedEffect(initiallyRecessed) {
        enteringFromRecess.value = false
    }
    val recessCover = animateFloatAsState(
        targetValue = ayahRecessCoverTarget(dimmed, enteringFromRecess.value),
        animationSpec = tween(InkEngine.tuning.recessMs, easing = FastOutSlowInEasing),
        label = "mushafRecessCover",
    )
    val searchTargets = flashWordPositions + listOfNotNull(flashWordPosition?.takeIf { it > 0 })
    val searchBackgroundAlpha = animateFloatAsState(
        targetValue = if (searchFocusActive) SearchHitFlash.BACKGROUND_ALPHA else 1f,
        animationSpec = tween(SearchHitFlash.FOCUS_FADE_MS, easing = FastOutSlowInEasing),
        label = "mushafSearchBackgroundAlpha",
    )
    return AyahInkPack(
        motions = motions,
        rewind = rewind.covers,
        recessCover = recessCover,
        markAlpha = rememberAyahMarkAlpha(focused = !dimmed && !enteringFromRecess.value),
        searchHitWash = rememberSearchHitWash(
            searchTargets.hashCode().takeIf { searchTargets.isNotEmpty() } ?: flashWordPosition,
        ),
        searchHitWordPositions = searchTargets,
        searchFocusPositions = searchFocusPositions,
        searchBackgroundAlpha = searchBackgroundAlpha,
    )
}

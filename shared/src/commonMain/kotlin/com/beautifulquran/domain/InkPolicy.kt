package com.beautifulquran.domain

import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Word as VerseWord
import com.beautifulquran.ui.reader.verseBeatMs
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * How a word's ink behaves: its state, how long its wash runs, where in the word
 * the time goes, what a repeat, a join or a held letter does to it. Pure, and the
 * same code on Android (`InkEngine`) and the web (`JsInk.kt`).
 *
 * It sits between [HighlightEngine] (which word is lit) and each app's renderers
 * (how that is drawn). An app supplies its live [knobs], its [leadMs] and the
 * easing its own animations run on ([sweepEase]). See docs/INK_ENGINE.md.
 */
abstract class InkPolicy {
    /** The tuning in force now. */
    protected abstract val knobs: InkKnobs

    /** How far word ink runs ahead of the voice, in ms. */
    protected abstract val leadMs: Int

    /** The wash's eased clock, 0..1 → 0..1, at the tuned curve. */
    protected abstract fun sweepEase(u: Float): Float

    /** The four ink states every reading mode shares. */
    enum class State {
        /** Idle page, no recitation touching this ayah: full ink. */
        Plain,

        /** Not yet recited (or a recessed ayah while another plays): faint. */
        Upcoming,

        /** The word the reciter is on: letters sweep in to full ink. */
        Active,

        /** Already recited this pass: holds full ink. */
        Recited,
    }

    /** Everything a renderer needs to draw one word's ink. */
    data class Word(
        val state: State,
        /** Whether the word is wearing the orange repeat wash. */
        val repeat: Boolean,
    )

    /**
     * How a short next word borrows its extra bloom time from the end of the
     * active word, instead of trailing past its own end (out of sync with the
     * voice): the active word's wash finishes [borrowMs] early and the short
     * word starts washing then, on its own eased curve, so by the handoff it
     * has reached [reach] and it finishes when the reciter does.
     *
     * [share] is [borrowMs] over the short word's whole visual sweep.
     */
    data class ShortWordLead(val borrowMs: Int, val share: Float, val reach: Float)

    /**
     * Apple-Music-lyrics treatment: the letters themselves carry the
     * highlight. Upcoming words rest faint on the page; the word being
     * recited breathes in to full ink; words already recited hold that
     * full strength.
     */
    fun inkAlpha(state: State): Float = if (state == State.Upcoming) knobs.upcomingAlpha else 1f

    /**
     * The ink state of the word at [position].
     *
     * [activeWord] is non-null **only for the ayah that owns the reciting
     * word** (the caller passes it filtered by `it.ayah == this ayah`), and it
     * tracks the true audio position. [isActiveAyah] is the *fade-led* focus
     * bit, which flips to the next ayah `fadeLeadMs` before the audio
     * boundary so the next verse can begin fading in early. The two disagree
     * during that lead — most visibly across a waqf, where the closing word is
     * still being held while focus has already moved on.
     *
     * So the reciting word's own state follows [activeWord], not the fade-led
     * focus: while this ayah owns the active word, its words light and hold
     * (Active / Recited by high-water) regardless of [isActiveAyah] — otherwise
     * a sustained final letter drops out of its paced hold 500 ms early. Only
     * once [activeWord] is null (this ayah is not the one reciting) does the
     * focus bit decide between the faint Upcoming wait and resting Plain ink.
     */
    fun wordState(
        position: Int,
        activeWord: ActiveWord?,
        isActiveAyah: Boolean,
        dimmed: Boolean,
    ): State = when {
        activeWord == null -> if (isActiveAyah || dimmed) State.Upcoming else State.Plain
        inTappedPrefix(position, activeWord) &&
            !(activeWord.isRepeat && position == activeWord.wordPosition) -> State.Recited
        position == activeWord.wordPosition -> if (activeWord.finished) State.Recited else State.Active
        position < activeWord.wordPosition -> State.Recited
        position <= activeWord.highWater -> State.Recited
        else -> State.Upcoming
    }

    /** A word-play intent establishes full base ink even while its media cursor settles earlier. */
    fun inTappedPrefix(position: Int, activeWord: ActiveWord?): Boolean =
        activeWord?.tapStartPosition?.let { position < it } == true

    /** Natural handoffs finish their residual; a deliberately skipped prefix is already complete. */
    fun retainWordSweep(position: Int, state: State, activeWord: ActiveWord?): Boolean =
        !inTappedPrefix(position, activeWord) &&
            (state == State.Recited || state == State.Active && activeWord?.isRepeat == true)

    /**
     * Whether the word at [position] belongs to the active repeat chain: from
     * the word the reciter jumped back to ([ActiveWord.repeatStart]) through
     * the word now being re-recited. The whole section holds orange together
     * and only releases once the chain completes and the recitation moves on
     * to new, unread words.
     */
    fun inRepeatChain(position: Int, activeWord: ActiveWord?): Boolean =
        activeWord != null &&
            activeWord.isRepeat &&
            !activeWord.finished &&
            position in activeWord.repeatStart..activeWord.wordPosition

    /** [wordState] + [inRepeatChain] bundled for the renderers. [activeWord]
     *  is already filtered to this ayah, so its presence — not the fade-led
     *  [isActiveAyah] — gates the repeat wash, keeping the orange alive through
     *  the same waqf lead that [wordState] guards. */
    fun word(
        position: Int,
        activeWord: ActiveWord?,
        isActiveAyah: Boolean,
        dimmed: Boolean,
    ): Word =
        Word(
            state = wordState(position, activeWord, isActiveAyah, dimmed),
            repeat = inRepeatChain(position, activeWord),
        )

    /**
     * Effective min letter-sweep duration. Short holds (and wasl tails that
     * inherit this word's sweep) scale up to this so the wash still breathes.
     * [leadMs] already starts word ink early; that lead is spent on
     * a longer soft reveal rather than idle full-ink before the voice arrives.
     */
    fun minSweepFloorMs(): Int =
        (knobs.minSweepMs + leadMs.coerceAtLeast(0))
            .coerceIn(1, knobs.maxSweepMs)

    /**
     * How long the active word's letter sweep should run: the time the
     * word stays lit (karaoke hold until the next word), corrected for
     * playback speed, floored at [minSweepFloorMs] so short holds (and
     * first-word timing quirks with near-zero remaining Active time) still
     * get a visible wash. The renderers finish an incomplete wash after
     * handoff rather than snapping to full ink — so scaling past the lit
     * lifetime no longer flickers Arabic-only paper cover. Long holds are
     * capped by [InkKnobs.maxSweepMs]. Null when nothing is lit.
     */
    fun sweepMs(activeWord: ActiveWord?, playbackSpeed: Float): Int? {
        val word = activeWord ?: return null
        val raw = (word.durationMs / playbackSpeed).toInt().coerceAtLeast(0)
        val floor = minSweepFloorMs()
        if (raw <= 0) return floor
        // The cap is for a word left waiting on a stretch of dead time. A
        // verse's last word paced by the voice is only as long as it is held.
        val heldToTheEnd = knobs.waqfByVoice && word.nextWordPosition == null
        return if (heldToTheEnd) maxOf(raw, floor) else raw.coerceIn(floor, knobs.maxSweepMs)
    }

    /** The next word's sweep as [sweepMs] would give it, from [ActiveWord.nextDurationMs]. */
    fun nextSweepMs(activeWord: ActiveWord?, playbackSpeed: Float): Int? {
        val next = activeWord?.nextDurationMs ?: return null
        val raw = (next / playbackSpeed).toInt().coerceAtLeast(0)
        return raw.coerceIn(minSweepFloorMs(), knobs.maxSweepMs)
    }

    /** Wall-clock dwell of the currently spoken repeat occurrence. Unlike
     * [sweepMs], this deliberately has no visual minimum: stretching every
     * short orange wash lets the rendered chain fall behind the voice. */
    fun repeatDwellMs(activeWord: ActiveWord?, playbackSpeed: Float): Int? {
        val word = activeWord ?: return null
        return (word.durationMs / playbackSpeed).toInt().takeIf { it > 0 }
    }

    /**
     * [sweepMs] stretched so a short Arabic word's letters bloom at the
     * reciter's pace instead of the word's.
     *
     * Each letter blooms over a fixed share of its word's sweep (the feather),
     * so a two-letter word like إِذۡ (3:8, ~500 ms) inked each letter in ~300 ms
     * while its six-letter neighbour هَدَيۡتَنَا took ~740 ms — at the same
     * per-letter speech rate. The sweep is floored at
     * [InkKnobs.tempoSweepLetters] × (its own duration ÷ voiced letters), at most
     * [MAX_TEMPO_STRETCH]×. The wash simply finishes after the next word takes
     * over; renderers already continue an incomplete wash past handoff.
     *
     * Visual only: clocks that must meet the voice — the wasl carry-in
     * window, Paper's next-word lead-in — keep the unstretched [sweepMs].
     * Tajweed-paced words keep it too: their holds are laid out in the word's
     * voiced time.
     */
    fun tempoSweepMs(sweepMs: Int?, arabic: String?, paced: Boolean): Int? {
        val base = sweepMs ?: return null
        val letters = knobs.tempoSweepLetters
        if (paced || arabic == null || letters <= 0f) return base
        val voiced = TajweedPacing.voicedLetters(arabic)
        if (voiced <= 0 || voiced >= letters) return base
        val stretch = (letters / voiced).coerceAtMost(MAX_TEMPO_STRETCH)
        return maxOf(base, (base * stretch).toInt()).coerceAtMost(maxOf(base, knobs.maxSweepMs))
    }

    /**
     * The lead a short next word takes from the active one ([ShortWordLead]),
     * or null: no short adjacent next word, a repeat or paced active word
     * (its holds are laid out in voiced time), a paced next word, a wasl
     * connection (that carry-in already pre-inks the opening), or too little
     * to borrow.
     */
    fun shortWordLead(
        activeSweepMs: Int?,
        activePaced: Boolean,
        activeRepeat: Boolean,
        nextArabic: String?,
        nextSweepMs: Int?,
        nextPaced: Boolean,
        connected: Boolean,
    ): ShortWordLead? {
        if (activeSweepMs == null || nextSweepMs == null || nextArabic == null) return null
        if (activePaced || activeRepeat || nextPaced || connected) return null
        val visual = tempoSweepMs(nextSweepMs, nextArabic, paced = false) ?: return null
        val want = visual - nextSweepMs
        val borrow = minOf(want, (activeSweepMs * MAX_LEAD_SHARE).toInt())
        if (borrow < MIN_LEAD_MS) return null
        val share = borrow.toFloat() / (nextSweepMs + borrow)
        return ShortWordLead(borrow, share, sweepEase(share))
    }

    /** Lead-in progress of the short word at [u] (0..1 across the borrowed tail). */
    fun leadAt(lead: ShortWordLead, u: Float): Float = sweepEase(u.coerceIn(0f, 1f) * lead.share)

    /**
     * The active Arabic word's visual wash: its voiced [sweepMs] if a lead-in
     * already gave it its bloom time ([ledIn]), else the trailing
     * [tempoSweepMs] fallback (nothing before it to borrow from); shortened by
     * whatever it lends to a short next word ([lending]).
     */
    fun visualSweepMs(
        sweepMs: Int?,
        arabic: String?,
        paced: Boolean,
        ledIn: Boolean,
        lending: ShortWordLead?,
    ): Int? {
        val base = (if (ledIn) sweepMs else tempoSweepMs(sweepMs, arabic, paced)) ?: return null
        return lending?.let { (base - it.borrowMs).coerceAtLeast(minSweepFloorMs()) } ?: base
    }

    /**
     * The gloss (English and transliteration under a word) fades on its own
     * clock: [glossFade] across the word's voiced time, a short-word lead
     * included, and never in less than [InkKnobs.glossFadeMinMs] of wall time.
     * This is the wall time the word's own part of that fade must at least
     * take, or 0 with no timing: [sweepWallMs] is the active word's wash,
     * [leadShare] the share of the whole fade a lead ran before it
     * ([ShortWordLead.share]).
     */
    fun glossMinWordMs(sweepWallMs: Int?, leadShare: Float): Int {
        if (sweepWallMs == null || sweepWallMs <= 0) return 0
        val share = leadShare.coerceIn(0f, 0.9f)
        val leadWallMs = sweepWallMs * share / (1f - share)
        return round(knobs.glossFadeMinMs - leadWallMs).toInt().coerceAtLeast(0)
    }

    /** The time 0..1 at which [glossFade] reaches [v] (it is monotone). */
    fun glossFadeInverse(v: Float): Float {
        val target = v.coerceIn(0f, 1f)
        if (target <= 0f) return 0f
        if (target >= 1f) return 1f
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (glossFade(mid) < target) lo = mid else hi = mid
        }
        return (lo + hi) / 2f
    }

    /**
     * The share of a word's wash that runs before any ink can be seen: the
     * edge's soft toe is still under [UNSEEN_TOE] of itself into the word, and
     * [sweepEasing] is slowest there, so a third of the word's time goes by. The
     * word before covers for it; a word after a rewind, or first in its verse,
     * has none, and read as starting late, so it opens here.
     */
    fun unseenShare(paced: Boolean): Float {
        val drawn = unseenTravel(if (paced) pacedFeather() else knobs.washFeather)
        return if (paced) drawn else sweepEaseInverse(drawn)
    }

    /** How far a wash of [feather] travels before its edge can be seen. */
    private fun unseenTravel(feather: Float): Float = UNSEEN_TOE * feather / (1f + feather)

    /** The time 0..1 at which [sweepEase] reaches [v] (it is monotone). */
    private fun sweepEaseInverse(v: Float): Float {
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (sweepEase(mid) < v) lo = mid else hi = mid
        }
        return lo
    }

    /**
     * How a plain word's wash begins: its clock passes the unseen toe, [clock] of
     * it, in the first [time] of the word, and runs evenly from there to its end.
     */
    class WashOpening(private val time: Float, private val clock: Float) {
        fun at(linear: Float): Float {
            val t = linear.coerceIn(0f, 1f)
            return if (t < time) clock * t / time else clock + (1f - clock) * (t - time) / (1f - time)
        }
    }

    /**
     * The unseen start of a wash ([unseenShare]) is a share of its word, and the
     * ink's lead over the voice is a fixed time: past about 0.7 s the lead no
     * longer covers it, and the first letter of a 2 s word stayed unread half a
     * second into its sound. So the toe takes no longer than [leadMs], and the
     * ink shows as the voice arrives however long the word is. What the clock
     * leads by beyond that (off Bluetooth, [OutputLatency.routeLeadMs]) shows
     * here as it does on every other word: a shade before the voice.
     *
     * [voicedMs] is the word's sounded length on the clock the lead runs on, and
     * [start] how far a wasl bloom or a short-word lead already brought it
     * ([ShortWordLead.reach]). Null where the plain clock is soon enough, and
     * for the caller to skip on a paced word, whose curve has its own opening.
     */
    fun washOpening(voicedMs: Long, start: Float): WashOpening? {
        if (voicedMs <= 0L) return null
        val toe = unseenTravel(knobs.washFeather) - start
        if (toe <= 0f) return null
        val clock = sweepEaseInverse(toe / (1f - start))
        val time = leadMs.coerceAtLeast(0) / voicedMs.toFloat()
        return if (time >= clock) null else WashOpening(time, clock)
    }

    /**
     * The gloss fade's shape, 0..1 → 0..1: smoothstep of time raised to
     * [InkKnobs.glossEaseIn]. At the shipped 1 it starts gently and settles
     * gently with a peak slope of 1.5, where [sweepEasing] — right for a moving
     * edge — holds back for a third of the word and then surges (peak 1.7,
     * squeezed later still by a lead's restart). Faded as one block, that surge
     * read as the English snapping dark. Higher powers hold the opening back
     * longer and steepen the rest. The renderer spends this in perceived ink,
     * not opacity (`glossFadeAlpha`).
     */
    fun glossFade(u: Float): Float {
        val p = knobs.glossEaseIn
        val t = u.coerceIn(0f, 1f).let { if (p == 1f) it else it.toDouble().pow(p.toDouble()).toFloat() }
        return t * t * (3f - 2f * t)
    }

    /** Whether [arabic] would be tajweed-paced as the active word (gate only). */
    fun paces(arabic: String, isAyahFinal: Boolean, prevArabic: String?): Boolean =
        letterPacing(arabic, 1f, isAyahFinal, prevArabic) != null

    /**
     * The active word's tajweed pacing curve — how the sweep's linear clock
     * maps to wash position so the ink sustains the letter the reciter is
     * sustaining — or null for the plain sweep (toggle off, no dramatic
     * letter in the word, no dwell affordable, or nothing recognisable).
     *
     * [arabic] is the active word's Hafs Uthmani text and [isAyahFinal] marks
     * the verse-closing word, whose waqf carries the only slack that is not
     * borrowed from its neighbours. [prevArabic] is the same-ayah predecessor
     * for a wasl entry hold on this opening letter. The voiced share comes
     * from [ActiveWord.spokenMs] vs the karaoke hold, so the ink settles
     * rather than smearing across a breath gap. [voice] is what is heard of a
     * closing word ([InkKnobs.waqfByVoice]), or of one that hums into
     * [nextArabic], the word the reciter runs on to (null at a stop).
     * [feather] is the edge it is drawn with.
     */
    fun pacing(
        arabic: String,
        activeWord: ActiveWord,
        isAyahFinal: Boolean,
        prevArabic: String? = null,
        voice: TajweedPacing.Voice? = null,
        feather: Float = knobs.pacedFeather,
        nextArabic: String? = null,
    ): TajweedPacing.Curve? =
        letterPacing(arabic, spokenFraction(activeWord), isAyahFinal, prevArabic,
            voice.takeIf { knobs.waqfByVoice || !isAyahFinal }, nextArabic)?.forWash(feather)

    /**
     * The reciter's tajweed tempo through each spoken word of a verse, across
     * exactly its own voiced span: what every English view's clock moves at.
     * It knows the joins on both sides of a word, as the Arabic does: a word
     * held at its opening because the one before runs into it, and one that
     * hums into the word the reciter goes on to ([TajweedPacing.hums]). There
     * the English keeps the verse's beat through the letters and slows over the
     * hum, which leads it into the next word. [pauses] are the verse's heard
     * silences: across a stop nothing joins ([WaslByVoice]).
     */
    fun englishTempo(
        words: List<VerseWord>,
        segments: List<Segment>,
        pauses: List<AudibleSilence>,
    ): (Segment) -> TajweedPacing.Curve? {
        val strength = knobs.englishTajweedTempo
        if (strength <= 0f) return { null }
        val indexOf = words.withIndex().associate { (i, word) -> word.position to i }
        val spoken = segments.sortedBy { it.startMs }
        val beat by lazy { verseBeatMs(words, segments) }
        return tempo@{ segment ->
            val index = indexOf[segment.position] ?: return@tempo null
            val word = words[index]
            // Said straight on to: not across a stop, nor before a jump back.
            val next = spoken.firstOrNull { it.startMs > segment.startMs }?.let { after ->
                words.getOrNull(index + 1)
                    ?.takeIf { it.position == after.position && heardPrev(word.arabic, after.startMs, pauses) != null }
            }?.arabic
            val voice = next?.takeIf { TajweedPacing.hums(word.arabic, it) }?.let {
                val quiet = pauses.sumOf { p ->
                    (minOf(p.endMs, segment.endMs) - maxOf(p.startMs, segment.startMs)).coerceAtLeast(0L)
                }
                TajweedPacing.Voice((segment.endMs - segment.startMs - quiet).coerceAtLeast(1L).toFloat(), beat)
            }
            letterPacing(
                arabic = word.arabic,
                spokenFraction = 1f,
                isAyahFinal = index == words.lastIndex,
                prevArabic = heardPrev(words.getOrNull(index - 1)?.arabic, segment.startMs, pauses),
                voice = voice,
                nextArabic = next,
            )?.tempo(strength, 1f)
        }
    }

    /**
     * [prevArabic], or null if [pauses] show the reciter stopping before the
     * word timed from [boundaryMs]: a word started afresh has no wasl entry.
     */
    fun heardPrev(prevArabic: String?, boundaryMs: Long?, pauses: List<AudibleSilence>): String? =
        prevArabic?.takeUnless {
            knobs.waslByVoice && boundaryMs != null &&
                WaslByVoice.stopped(boundaryMs, pauses, WaslByVoice.marksStop(it))
        }

    private fun spokenFraction(activeWord: ActiveWord): Float =
        if (activeWord.durationMs <= 0L) 1f else activeWord.spokenMs.toFloat() / activeWord.durationMs

    /** The letter map before any wash feather: where on the Arabic letters the voice is. */
    private fun letterPacing(
        arabic: String,
        spokenFraction: Float,
        isAyahFinal: Boolean,
        prevArabic: String?,
        voice: TajweedPacing.Voice? = null,
        nextArabic: String? = null,
    ): TajweedPacing.Curve? {
        val t = knobs
        if (!t.tajweedPacing) return null
        return TajweedPacing.curve(
            arabic = arabic,
            spokenFraction = spokenFraction,
            hold = TajweedPacing.Hold(
                madd = t.holdMadd,
                ghunnah = t.holdGhunnah,
                waqf = t.holdWaqf,
                connect = t.holdConnect,
                isAyahFinal = isAyahFinal,
                cruiseCap = t.cruiseCap,
                waqfShare = t.waqfShare,
                waqfLengthScale = t.waqfLengthScale,
                creep = t.holdCreep,
            ),
            prevArabic = prevArabic,
            voice = voice,
            nextArabic = nextArabic,
        )
    }

    /** Cross-word prefix bloom for a nūn/tanwīn connection, when enabled. */
    fun connection(prevArabic: String, arabic: String): TajweedPacing.Connection? {
        val t = knobs
        if (!t.tajweedPacing || !t.holdConnect) return null
        return TajweedPacing.connection(prevArabic, arabic)
    }

    /** Wash progress at which a first letter of [prefixFraction] is wholly inked, with [HELD_LETTER_FEATHER] ahead of it. */
    fun heldLetterProgress(prefixFraction: Float): Float =
        ((prefixFraction + HELD_LETTER_FEATHER) / (1f + HELD_LETTER_FEATHER)).coerceIn(0f, 1f)

    /**
     * Feather width for a tajweed-paced wash. Paced words keep the whole-word
     * breath by default: the hold reads as the bloom *stopping*, so sharpening
     * the edge is no longer the only way to see it — and sharpening is what
     * cost the reveal its ethereal quality when pacing first shipped.
     */
    fun pacedFeather(): Float = knobs.pacedFeather

    /**
     * Whether the word should wear the fresh-ink glint: the subtle white-gold
     * sheen a genuinely new word carries while its ink is still wet, dissolving
     * back to plain recited ink over [InkKnobs.glintFadeMs] once the voice moves
     * on. Themes opt in via a non-null `QuranAccents.glintInk` (Nightfall and
     * Royal Green); this predicate is the *word* half of the gate.
     *
     * [wetInk] is the voice's half. A pause does not move the highlight, so
     * the word that was being recited stays Active for as long as the reader
     * leaves it paused — and a sheen that means "this ink was laid a moment
     * ago" was still standing at full strength minutes later, reading as a
     * gold word among cream ones. Ink dries when the pen stops: false here
     * lets [InkKnobs.glintFadeMs] carry the sheen away, and pressing play wets
     * the same word again.
     *
     * Every Active entry glints, including a replay: the wash always restarts
     * on Active entry — Recited → Active when the listener taps a word again,
     * seeks backward, or a loop restarts — because skipping it made replayed
     * words look inert (full ink already, no motion). Sampling jitter that
     * used to need suppressing here is filtered upstream by
     * [HighlightClock].
     */
    fun glinting(state: State, wetInk: Boolean = true): Boolean =
        wetInk && state == State.Active

    /**
     * What a tarjīʿ asks of the word's light at one moment, before the light
     * answers ([lightGraph]): −1..1 around the ordinary sheen (0), +1 a full
     * vocal crest, −1 a full trough. The sign is load-bearing: brightness
     * follows that one cycle directly; taking `abs` would double the visual
     * rate and flash on the quiet trough as well as the loud crest. Pure and
     * unit-tested.
     *
     * @param tremolo synced tarjīʿ band signal −1..1 (0 = nothing detected)
     * @param tremoloGain 0..1 attack/release ramp of the detected signal
     */
    fun glintResonance(
        tremolo: Float,
        tremoloGain: Float,
        depth: Float = knobs.glintResonanceDepth,
        enabled: Boolean = knobs.glintResonance,
    ): Float = resonance(tremolo, tremoloGain, depth, enabled)

    /** Resting strength of a glint layer: brightness can turn it off, never up. */
    fun glintRestAlpha(base: Float, brightness: Float = knobs.glintBrightness): Float =
        (base * brightness.coerceIn(0f, 1f)).coerceIn(0f, 1f)

    /**
     * Ink for the surah-header basmalah calligraphy (a VectorDrawable, not
     * shaped text): Active while the lead-in clip plays, Upcoming while
     * another ayah is recited (same recess as verse words), Plain at rest.
     *
     * [dimmed] wins over [isActive]: while the page waits on the stream
     * download, the preface waives its license to full ink and waits under
     * Upcoming paper with everything else — the voice has not spoken yet.
     */
    fun prefaceState(isActive: Boolean, dimmed: Boolean): State = when {
        dimmed -> State.Upcoming
        isActive -> State.Active
        else -> State.Plain
    }

    /**
     * How far the calligraphy ink wash has traveled (0..1) across the SVG.
     *
     * With the lead-in clip's word [segments] (Al-Fatihah 1:1, always the same
     * file) the wash is locked to the voice: each word owns the band of artwork
     * its glyphs cover and is paced inside it by tajweed — see [BasmalahWash].
     * That is the shipped path; the ramp below is the fallback for timings that
     * are missing, still loading, or not the plain four words.
     *
     * The fallback is driven by the clip's playback clock so the feathered
     * [letterFadeIn] edge reaches full ink before the audio ends.
     * [letterFadeIn] only clears the resting floor at progress ≥ 1, and the
     * wide wash feather leaves the trailing edge faint until then; settling at
     * [PREFACE_WASH_SETTLE_FRACTION] of the clip gives that edge time to finish
     * while the basmalah is still playing.
     */
    fun prefaceWashProgress(
        positionMs: Long,
        durationMs: Long,
        segments: List<Segment>? = null,
    ): Float {
        segments
            ?.let { BasmalahWash.progress(positionMs, it, durationMs, prefaceHold()) }
            ?.let { return it }
        return prefaceRampProgress(positionMs, durationMs)
    }

    /**
     * Feather of the calligraphy wash — the Ink Lab's [InkKnobs.washFeather],
     * capped by what this four-word-wide artwork can carry without inking the
     * closing word before the reciter reaches it ([BasmalahWash.MAX_FEATHER]).
     * A verse word is one word wide, so it takes the uncapped value.
     */
    fun prefaceFeather(): Float = minOf(knobs.washFeather, BasmalahWash.MAX_FEATHER)

    /**
     * The preface wash for a rendering with no Arabic letters under it — the
     * English leaf's display line ([BasmalahWash.plainProgress]).
     *
     * Same voice, same row, same settle; only the two claims about Arabic
     * letterforms are dropped. There is no tajweed [prefaceHold] here for the
     * same reason the English verses take [InkMotion.plainSweepProgress]: the
     * curve says where inside a *word* the time goes, and a line of English
     * prose has no letter the reciter is sustaining.
     */
    fun prefaceProseWashProgress(
        positionMs: Long,
        durationMs: Long,
        segments: List<Segment>? = null,
    ): Float {
        segments
            ?.let { BasmalahWash.plainProgress(positionMs, it, durationMs) }
            ?.let { return it }
        return prefaceRampProgress(positionMs, durationMs)
    }

    /** [prefaceFeather] for that prose line's even word bands. */
    fun prefaceProseFeather(): Float =
        minOf(knobs.washFeather, BasmalahWash.PLAIN_MAX_FEATHER)

    /**
     * Tajweed pacing for the preface words, or null when Ink Lab has pacing
     * off. The closer's dwell is over half the clip and lands on one glyph, so
     * the preface parks it on the madd the stop lengthens
     * ([TajweedPacing.Hold.maddAaridWaqf]) — the ي of "ar-raḥīīīm", not the م.
     */
    private fun prefaceHold(): TajweedPacing.Hold? {
        val t = knobs
        if (!t.tajweedPacing) return null
        return TajweedPacing.Hold(
            madd = t.holdMadd,
            ghunnah = t.holdGhunnah,
            waqf = t.holdWaqf,
            connect = t.holdConnect,
            cruiseCap = t.cruiseCap,
            waqfShare = t.waqfShare,
            waqfLengthScale = t.waqfLengthScale,
            creep = t.holdCreep,
            maddAaridWaqf = true,
        )
    }

    /** Plain clip-clock ramp — the no-timings fallback of [prefaceWashProgress]. */
    fun prefaceRampProgress(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        if (positionMs <= 0L) return 0f
        val settleAt = (durationMs * PREFACE_WASH_SETTLE_FRACTION).toLong().coerceAtLeast(1L)
        if (positionMs >= settleAt) return 1f
        return (positionMs.toFloat() / settleAt.toFloat()).coerceIn(0f, 1f)
    }



    companion object {
        /** Shared duration for playback chrome and the surrounding verse ink. */
        const val CHROME_RECEDE_MS = 520

        /** At this depth into its smootherstep edge, a letter shows under a tenth of its ink. */
        private const val UNSEEN_TOE = 0.23f

        /**
         * How long the next verse's first letter takes to bloom over the held sound
         * it is met on ([ActiveWord.meetingMs]): the length of a two-count ghunnah.
         * Its ink then stands until the voice opens the letter in the next file.
         */
        const val MEETING_BLOOM_MS = 480

        /**
         * Soft edge of that letter's own ink, in word widths. The wash's edge
         * ([InkKnobs.washFeather]) is nearly two words wide: over a whole word it is a
         * breath, but a first letter it stops at is left a third inked (0.30 to 0.40
         * of 19:6's yāʾ, on screen), which is no answer to a letter held a second.
         */
        const val HELD_LETTER_FEATHER = 0.2f

        /** A shorter meeting is drawn as any junction's tail is ([InkKnobs.waslPrefixMs]). */
        const val MIN_MEETING_MS = 220L

        /**
         * How hard tarjīʿ crests boost the wet-ink sheen (0 = no pulse, 1 = full
         * peak boost). Shipped full.
         */
        const val GLINT_RESONANCE_DEPTH = 1f

        /**
         * How fast the light comes under the voice: its swing is full once the
         * detector's gain reaches 1 / this. The gain builds over a second so the
         * detector never pops; the light must not take that long to be seen.
         */
        const val GLINT_RESONANCE_PRESENCE = 4f

        /** [InkPolicy.glintResonance] at a [depth] given. */
        fun resonance(tremolo: Float, tremoloGain: Float, depth: Float, enabled: Boolean): Float {
            val g = tremoloGain.coerceIn(0f, 1f)
            if (!enabled || depth <= 0f || g <= 0f) return 0f
            // The light follows the voice's own curve. No sharpening into beats:
            // that is what made the pulse a flicker instead of a swell. A soft
            // knee, not a clamp, keeps an over-range crest from flattening.
            val raw = tremolo.coerceIn(-1.5f, 1.5f)
            val swing = (1.4142f * raw / sqrt(1f + raw * raw)).coerceIn(-1f, 1f)
            // The detector's gain is a one-second swell; the light is fully the
            // voice's a quarter of the way into it and leaves the same way.
            return (g * GLINT_RESONANCE_PRESENCE).coerceAtMost(1f) * depth.coerceIn(0f, 1f) * swing
        }

        /** Fraction of the lead-in clip at which the SVG wash must be fully settled. */
        const val PREFACE_WASH_SETTLE_FRACTION = 0.88f

        /** One-letter words would otherwise trail for three letters' time. */
        const val MAX_TEMPO_STRETCH = 2f

        /** The active word gives up at most this share of its own sweep. */
        const val MAX_LEAD_SHARE = 0.35f

        /** Below this a lead-in is imperceptible; don't reshape anything. */
        const val MIN_LEAD_MS = 40
    }
}

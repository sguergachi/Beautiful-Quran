package com.beautifulquran.domain

/**
 * Letter-level pacing of the active word's ink sweep, derived from tajweed
 * rules (docs/TAJWEED_PACING.md).
 *
 * The word-level timing measures how long the reciter dwelled on the word;
 * tajweed says *where inside that word* the time is being spent. This object
 * turns a word's Hafs Uthmani text (which carries every needed mark: shadda,
 * maddah, dagger alef, sukūn, hamzat wasl, quiescent zero) into a monotone
 * time → wash-position [Curve].
 *
 * **The model is a gated hint, not a redistribution.** Word timings are
 * contiguous — 99.8 % of segments end exactly where the next begins — so there
 * is no slack inside a word: every count handed to a madd is taken from its
 * neighbours, which then run *faster* than the plain sweep. Spreading every
 * letter by its raw counts therefore made most of each word quicker and
 * sharper, losing the whole-word breath the reveal is built around. Instead:
 *
 * - **Gate** — a word is paced only if it holds a genuinely dramatic letter
 *   ([Hold]). Everything else returns null and takes the plain sweep, so the
 *   page reads exactly as it does today almost everywhere.
 * - **Cruise** — ordinary letters move at one constant speed, capped at
 *   [Hold.cruiseCap] times the plain rate. At a cap of 1 they are untouched.
 * - **Hold** — the freed time parks the wash on the held letter, creeping
 *   ([Hold.creep]) rather than freezing so the bloom stays alive.
 * - **Waqf** — an ayah's final word is held about 2.9× longer than a mid-ayah
 *   word (median 2983 ms vs 1040 ms). That slack is real rather than
 *   borrowed, so it is budgeted separately ([Hold.waqfShare]) and spent on the
 *   closing letter — the madd ʿāriḍ the reciter is actually sustaining.
 * - **Wasl connect** — when the previous word ends in nūn sākinah or tanwīn
 *   and this word starts with an idghām / iqlāb / ikhfāʾ letter, the nūn is
 *   absorbed and the reciter sustains the **opening letter of this word**.
 *   Pass the previous word as [prevArabic]. The donor keeps its ordinary
 *   sweep; the separate cross-word bloom represents the connected handoff
 *   without accelerating the word that feeds it.
 * - **Hum into the next word** — before an iqlāb or ikhfāʾ letter the nūn is
 *   hummed first, in the donor's own time. Pass the next word as [nextArabic]
 *   and the donor's letters keep the reciter's beat, then hold on that nūn.
 * - **Waqf length scale** — [Hold.waqfLengthScale] ramps how much of
 *   [Hold.waqfShare] a closer may spend by letter count, so a high hold
 *   slider does not sprint the run-up on short/medium finals (e.g. عَظِيمًا)
 *   while long closers still get the full share.
 * - **Waqf by voice** — given a [Voice], neither share is used: the letters
 *   before the stop are inked at the beat the reciter keeps in the rest of the
 *   verse, and the hold is whatever is left of their voice ([closerHoldShare]).
 *
 * Pure Kotlin over immutable data, like [HighlightEngine] — no Android or
 * Compose dependencies, unit-tested on the JVM. The counts are murattal
 * heuristics (see the doc for calibration plans); letter widths are uniform
 * per letter in v1, which the wide feathered wash edge absorbs.
 */
object TajweedPacing {

    /**
     * A cross-word nūn/tanwīn connection whose opening letter is spoken
     * before the timing handoff reaches the next word.
     *
     * [prefixFraction] is the opening letter's approximate share of the
     * shaped word. [at] blooms that prefix over the absorbed nūn's tail,
     * smoothstepped so the letter eases across the junction instead of
     * popping on the last frames of a short donor (مِن، مَن).
     */
    data class Connection(val prefixFraction: Float) {
        /**
         * Opening-glyph bloom progress at normalized prior-word time [t].
         *
         * [prefixStart] is where the rise begins (see [waslPrefixStart]).
         * [completion] is how much of the target bloom clock fits before
         * handoff; values below one leave a soft edge for the next word.
         * Default matches a long-word late junction ([WASL_EXIT_FRACTION]).
         */
        fun at(
            t: Float,
            prefixStart: Float = WASL_EXIT_FRACTION,
            completion: Float = 1f,
        ): Float {
            val span = (1f - prefixStart).coerceAtLeast(1e-4f)
            val u = (((t - prefixStart) / span) * completion).coerceIn(0f, 1f)
            // smoothstep: zero slope at both ends — soft carry-in, soft settle.
            return u * u * (3f - 2f * u)
        }
    }

    /**
     * Normalized prior-word time when the next opening letter begins to bloom.
     *
     * Enforces a **speed ceiling** on the wasl carry-in: the bloom window aims
     * for at least [minPrefixMs] of wall-clock (and may claim up to
     * [MAX_WASL_PREFIX_WINDOW] of a short donor) so pairs like مَن يَشْرِى do
     * not race the first glyph. Longer words stay near the absorbed-nūn tail
     * ([WASL_EXIT_FRACTION]). The reader explicitly supplies its lab-tunable
     * `InkEngine.Tuning.waslPrefixMs`; omitted calls use the conservative
     * [DEFAULT_WASL_PREFIX_MS] reference used by the pure helper tests.
     */
    fun waslPrefixStart(
        sweepMs: Int,
        minPrefixMs: Float = DEFAULT_WASL_PREFIX_MS,
    ): Float {
        val window = (minPrefixMs.coerceAtLeast(1f) / sweepMs.coerceAtLeast(1).toFloat())
            .coerceIn(MIN_WASL_PREFIX_WINDOW, MAX_WASL_PREFIX_WINDOW)
        return 1f - window
    }

    /**
     * Share of the target wasl bloom clock available before word handoff.
     *
     * Very short donors keep the initial pause imposed by
     * [MAX_WASL_PREFIX_WINDOW], then hand off an incomplete bloom rather than
     * compressing the whole fade into that tail. The incoming word continues
     * from the same edge. [maxCompletion] also keeps long donors from
     * pre-forming the whole opening before activation.
     */
    fun waslPrefixCompletion(
        sweepMs: Int,
        minPrefixMs: Float = DEFAULT_WASL_PREFIX_MS,
        maxCompletion: Float = DEFAULT_WASL_HANDOFF,
    ): Float {
        val start = waslPrefixStart(sweepMs, minPrefixMs)
        val availableMs = (1f - start) * sweepMs.coerceAtLeast(1)
        return (availableMs / minPrefixMs.coerceAtLeast(1f))
            .coerceIn(0f, maxCompletion.coerceIn(0f, 1f))
    }

    /**
     * Which moments deserve a hold, and what the hold may cost.
     *
     * [cruiseCap] is the honest trade: with no slack inside a word, hold
     * length and ordinary-letter speed are the same dial. 1.0 means ordinary
     * letters never speed up, which also means a mid-word madd can buy no
     * dwell at all — leaving [waqf] as the only drama.
     */
    data class Hold(
        /** 4–6 count madds (a maddah mark) trigger a hold. */
        val madd: Boolean = true,
        /** 2-count nasal hum on a mushaddad ن/م triggers a hold. */
        val ghunnah: Boolean = false,
        /** An ayah's closing word parks the wash on its final letter. */
        val waqf: Boolean = true,
        /** Cross-word nūn rules (idghām / iqlāb / ikhfāʾ): hold this word's
         *  opening letter when [prevArabic] feeds the rule, and its closing
         *  nūn where it is hummed into [nextArabic] (iqlāb / ikhfāʾ). */
        val connect: Boolean = true,
        /** Whether this word closes its verse (drives [waqf]). */
        val isAyahFinal: Boolean = false,
        /** Ceiling on ordinary-letter speed, as a multiple of the plain rate. */
        val cruiseCap: Float = 1.25f,
        /** Share of an ayah-final word's dwell spent on the closing letter
         *  when the word is long enough (see [waqfLengthScale]). */
        val waqfShare: Float = 0.55f,
        /**
         * How strongly shorter closers reduce effective [waqfShare].
         * 0 = every ayah-final word uses the full share (run-up can sprint).
         * 1 = linear ramp from near-zero at [MIN_LETTERS] to full share at
         * [WAQF_FULL_LETTERS] pronounced letters. Default protects medium
         * closers like عَظِيمًا without muting long waqf.
         */
        val waqfLengthScale: Float = 0.7f,
        /** Fraction of its own slot the wash still crosses while holding, so
         *  the ink breathes instead of freezing dead. */
        val creep: Float = 0.08f,
        /**
         * Park the waqf hold on the **madd letter the stop lengthens** rather
         * than on the closing consonant.
         *
         * A pausal stop silences the last letter, and what the reciter actually
         * sustains is the madd before it (madd ʿāriḍ li-s-sukūn): ٱلرَّحِيمِ is
         * held on the ي of "raḥīīīm", then the م closes it. Off by default: the
         * two letters are adjacent, the wash feather blurs most of the
         * difference, and flipping it moves the park on nearly every verse
         * ending — a page-wide pacing change that wants its own review. The
         * basmalah preface ([BasmalahWash]) opts in, where the closer's dwell
         * is over half the clip and lands on a single glyph.
         */
        val maddAaridWaqf: Boolean = false,
    )

    /**
     * How the reciter is saying a verse's closing word, on the media clock:
     * [voicedMs] is how long they sound it, silence left out, and [beatMs] the
     * time they give one count in the rest of the verse ([beatMs]), or null
     * when the verse is too short to tell.
     */
    data class Voice(val voicedMs: Float, val beatMs: Float?)

    /**
     * Milliseconds the reciter gives one count, from the timed words of a verse:
     * the median over [words] (Hafs Uthmani text to timed length). Leave out the
     * closing word, whose length is the question. Null under [MIN_BEAT_WORDS]
     * usable words. A median, because a word can hold a pause or a long madd.
     */
    fun beatMs(words: List<Pair<String, Long>>): Float? {
        val beats = words.mapNotNull { (arabic, ms) ->
            val events = tokenize(arabic)
            val counts = events.indices.sumOf { beats(events, it).toDouble() }
            if (counts < MIN_BEAT_COUNTS || ms <= 0L) null else (ms / counts).toFloat()
        }.sorted()
        if (beats.size < MIN_BEAT_WORDS) return null
        val mid = beats.size / 2
        return if (beats.size % 2 == 1) beats[mid] else (beats[mid - 1] + beats[mid]) / 2f
    }

    /**
     * Monotone piecewise-linear map from normalized sweep time (0..1 of the
     * karaoke hold) to wash position (0..1 across the word). Silent letters
     * contribute width but no time of their own — their slice is folded into
     * the neighbouring pronounced letter's glide so the edge crosses them in
     * motion rather than teleporting; the plateau after the spoken span keeps
     * the ink settled while the reciter breathes before the next word.
     */
    class Curve internal constructor(
        private val times: FloatArray,
        private val positions: FloatArray,
        /** Pronounced letters — drives the paced feather width. */
        val letterCount: Int,
        /**
         * Whether the word holds a letter of its own, not only the opening one
         * an idghām hums into. The web's tarjīʿ light needs one before it
         * listens; Android lets the voice alone decide.
         */
        val hasStrongHold: Boolean,
        private val letterCurve: Curve? = null,
    ) {
        /** Centre the wash's soft edge on each letter hold. The renderer travels
         * across the word plus its feather; endpoints still start unread and
         * finish fully inked at the original voiced boundary.
         *
         * Centring shifts every interior point by half a feather, but the
         * origin stays at 0 — so the first glide must cross that half feather
         * on top of its own letter, in a sliver of time. On a wasl-entry hold
         * (3:7 `زَيۡغٞ فَيَتَّبِعُونَ`) the edge reached ~30 % of a 1.9 s word
         * in ~100 ms and then parked: the opening snapped half-inked instead
         * of fading in. [openingRamp] spreads that lead-in over the start of
         * the word, so a longer word gets a longer opening fade. */
        fun forWash(feather: Float): Curve {
            val edge = feather.coerceAtLeast(0f)
            val mapped = FloatArray(positions.size) { i ->
                val x = positions[i]
                if (x <= 0f || x >= 1f) x else (x + edge / 2f) / (1f + edge)
            }
            val (rampTimes, rampPositions) = openingRamp(times, mapped)
            return Curve(
                rampTimes,
                rampPositions,
                letterCount,
                hasStrongHold,
                letterCurve ?: this,
            )
        }

        /**
         * This curve for a wash cut to [share] of the hold (a word the voice
         * will rewind from, inked by the time it falls silent). Its letters keep
         * their time where the cut only takes the rest after them: shrunk with
         * the window as well, they finished well before the voice.
         */
        fun cutTo(share: Float): Curve {
            val settled = positions.indexOfFirst { it >= 1f }.let { if (it < 0) 1f else times[it] }
            return cutAt(maxOf(share, settled))
        }

        private fun cutAt(span: Float): Curve {
            if (span >= 1f || span <= 0f) return this
            val kept = times.indices.filter { times[it] < span }
            return Curve(
                FloatArray(kept.size + 1) { i -> if (i < kept.size) times[kept[i]] / span else 1f },
                FloatArray(kept.size + 1) { i -> if (i < kept.size) positions[kept[i]] else 1f },
                letterCount, hasStrongHold, letterCurve?.cutAt(span),
            )
        }

        /** Letter position before the paper-cover feather extends the wash's travel. */
        fun atLetters(t: Float): Float = (letterCurve ?: this).at(t)

        /**
         * The reciter's tempo through this word, for English: how far through
         * the word's *speech* the voice is, not which Arabic letter it is on.
         * The letter map parks on a held madd and then races (29c47d4e9 — prose
         * has no letter being held), so it is blended with the steady clock:
         * [strength] of the letter map's speed, the rest constant. The English
         * slows where the reciter sustains and quickens through short letters,
         * yet never stops, and still reaches 1 at the voiced end
         * ([spokenFraction] of the hold), resting there through any breath.
         */
        fun tempo(strength: Float, spokenFraction: Float): Curve {
            val share = strength.coerceIn(0f, 1f)
            val spoken = spokenFraction.coerceIn(0.001f, 1f)
            val t = ((0..TEMPO_SAMPLES).map { it.toFloat() / TEMPO_SAMPLES } + spoken).distinct().sorted()
            val x = FloatArray(t.size) { i ->
                ((1f - share) * minOf(1f, t[i] / spoken) + share * atLetters(t[i])).coerceIn(0f, 1f)
            }
            for (i in 1 until x.size) x[i] = maxOf(x[i], x[i - 1])
            x[x.lastIndex] = 1f
            return Curve(t.toFloatArray(), x, letterCount, hasStrongHold)
        }

        fun at(t: Float): Float {
            if (t >= 1f) return 1f
            val c = t.coerceAtLeast(0f)
            // Last breakpoint at or before c (a duplicate time collapses to
            // the furthest position — the settle point when spoken == 1).
            var i = times.size - 1
            while (i > 0 && times[i] > c) i--
            if (i >= times.size - 1) return 1f
            val span = times[i + 1] - times[i]
            if (span <= 0f) return positions[i + 1]
            val f = (c - times[i]) / span
            return positions[i] + (positions[i + 1] - positions[i]) * f
        }
    }

    /**
     * Letters the reciter actually voices in [arabic] (silent hamzat wasl,
     * assimilated lām and written-but-silent alifs excluded). Used to read the
     * reciter's per-letter tempo off a word's own duration.
     */
    fun voicedLetters(arabic: String): Int {
        val events = tokenize(arabic)
        return events.indices.count { weight(events, it) > 0f }
    }

    /**
     * Replace a wash curve's opening with a straight ramp from the origin.
     *
     * The ramp's slope is the larger of the plain sweep's rate (1) and
     * whatever still meets the curve by [OPENING_RAMP_SHARE] of the word, so
     * it is never slower than an unpaced word and always rejoins the curve
     * early — holds and the waqf park later in the word are untouched. Where
     * the curve already opens gently (an opening crawl), it is returned as is.
     * The result stays monotone: the ramp and the curve agree where they meet.
     */
    fun openingRamp(times: FloatArray, positions: FloatArray): Pair<FloatArray, FloatArray> {
        fun at(t: Float): Float {
            var i = times.size - 1
            while (i > 0 && times[i] > t) i--
            if (i >= times.size - 1) return positions.last()
            val span = times[i + 1] - times[i]
            if (span <= 0f) return positions[i + 1]
            return positions[i] + (positions[i + 1] - positions[i]) * (t - times[i]) / span
        }
        val limit = OPENING_RAMP_SHARE
        val slope = maxOf(OPENING_MIN_SLOPE, at(limit) / limit)
        // First point where the ramp catches the curve. Breakpoints are
        // sparse (a dozen), so walk segments and solve each line exactly.
        var meetT = Float.NaN
        for (i in 0 until times.size - 1) {
            val t0 = times[i]
            val t1 = times[i + 1]
            if (t1 <= t0) continue
            if (t0 > limit) break
            val p0 = positions[i]
            val p1 = positions[i + 1]
            val curveSlope = (p1 - p0) / (t1 - t0)
            // Solve p0 + curveSlope (t − t0) = slope t on [t0, t1].
            val gap0 = p0 - slope * t0
            if (t0 > 0f && gap0 <= 0f) { meetT = t0; break }
            val gap1 = p1 - slope * t1
            if (gap1 <= 0f) {
                val denom = slope - curveSlope
                meetT = if (denom > 0f) (t0 + gap0 / denom).coerceIn(t0, t1) else t1
                break
            }
        }
        if (meetT.isNaN() || meetT <= 0f) return times to positions
        val outTimes = ArrayList<Float>(times.size + 1)
        val outPositions = ArrayList<Float>(times.size + 1)
        outTimes += 0f
        outPositions += 0f
        outTimes += meetT
        outPositions += slope * meetT
        for (i in times.indices) {
            if (times[i] > meetT) {
                outTimes += times[i]
                outPositions += positions[i]
            }
        }
        return outTimes.toFloatArray() to outPositions.toFloatArray()
    }

    /**
     * Build the pacing curve for one word of Hafs Uthmani [arabic] text, or
     * null when the word should take the plain sweep untouched.
     *
     * [spokenFraction] is the voiced share of the sweep (spoken span ÷
     * karaoke hold). The letters are laid out across it and the curve rests at
     * 1 for the remainder, so the ink settles as the voice stops rather than
     * smearing across a breath gap. (Only ~0.2 % of segments have any gap at
     * all, but the tail costs nothing and is right when one exists.)
     *
     * Returns null — meaning "plain sweep, exactly as before" — when the word
     * holds no dramatic letter under [hold], when the hold can afford no dwell
     * (`cruiseCap` of 1 on a non-final word), when the word is too short to
     * pace, or when nothing tokenizes.
     *
     * [prevArabic] is the same-ayah predecessor (Hafs Uthmani) for wasl nūn
     * entry. Null means no predecessor — never looks across an ayah boundary.
     *
     * [voice] paces a word by the reciter's own beat where they draw out its
     * end: a verse's closing word, instead of by [Hold.waqfShare], and a word
     * that hums into [nextArabic] ([humsInto]). Other words ignore it.
     *
     * [nextArabic] is the same-ayah successor the reciter runs on to, or null
     * at a stop.
     */
    fun curve(
        arabic: String,
        spokenFraction: Float = 1f,
        hold: Hold = Hold(),
        prevArabic: String? = null,
        voice: Voice? = null,
        nextArabic: String? = null,
    ): Curve? {
        val events = tokenize(arabic)
        if (events.isEmpty()) return null
        val closing = voice.takeIf { hold.waqf && hold.isAyahFinal }
        val counts = FloatArray(events.size) { weight(events, it) }
        // Stopping on a fatḥatān sounds its alif for two counts (madd ʿiwaḍ);
        // in connected speech it is silent.
        if (closing != null) iwadIndex(events)?.let { counts[it] = MADD_TABII }
        var letters = counts.count { it > 0f }
        if (letters < MIN_LETTERS) return null
        val n = events.size
        var lastPronounced = counts.indexOfLast { it > 0f }

        // Wasl entry: previous nūn/tanwīn + this opening letter (idghām /
        // iqlāb / ikhfāʾ) — sustain the first letter, not the nūn. After an
        // iqlāb or ikhfāʾ the letter is no longer than any other ([humsInto]),
        // but the hold is also what inks it promptly: without it, it came a
        // median 0.25 s later against the voice.
        val waslEntry = hold.connect &&
            !prevArabic.isNullOrEmpty() &&
            endsWithNoonSakinOrTanween(prevArabic) &&
            isWaslNoonTarget(events[0].base)
        if (waslEntry) {
            counts[0] = maxOf(counts[0], GHUNNAH)
        }

        // A verse-closing word is sustained on its final letter (madd ʿāriḍ
        // li-s-sukūn, 2/4/6 counts), whatever that letter's mid-flow value —
        // or, with [Hold.maddAaridWaqf], on the madd letter the stop lengthens.
        val isWaqf = hold.waqf && hold.isAyahFinal
        val waqfIndex =
            if (!isWaqf || lastPronounced < 0) -1
            else if (hold.maddAaridWaqf || closing != null) maddAaridIndex(events, counts, lastPronounced)
            else lastPronounced
        if (waqfIndex >= 0) {
            counts[waqfIndex] = maxOf(counts[waqfIndex], MADD_LAZIM)
        }

        // Ikhfāʾ / iqlāb into the next word: the nūn's hum is this word's own time.
        val humIndex =
            if (isWaqf || !hold.connect || nextArabic.isNullOrEmpty() || !humsInto(events, nextArabic)) -1
            else lastPronounced
        // A tanwīn's letter is said before its nūn is hummed; a written nūn is all hum.
        if (humIndex >= 0) counts[humIndex] = (if (events[humIndex].tanween) 1f else 0f) + GHUNNAH

        val held = BooleanArray(n) { i ->
            counts[i] > 0f && when {
                waslEntry && i == 0 -> true
                i == waqfIndex || i == humIndex -> true
                hold.madd && counts[i] >= MADD_MUTTASIL -> true
                hold.ghunnah && counts[i] >= GHUNNAH && isGhunnah(events[i]) -> true
                else -> false
            }
        }
        val spoken = spokenFraction.coerceIn(MIN_SPOKEN_FRACTION, 1f)
        if (held.none { it }) return null

        val excess = FloatArray(n) { if (held[it]) (counts[it] - 1f).coerceAtLeast(0.5f) else 0f }
        val creep = hold.creep.coerceIn(0f, MAX_CREEP)
        val drawnOut = if (humIndex >= 0) humIndex else waqfIndex
        val byVoice = (if (humIndex >= 0) voice ?: BY_COUNT else closing)?.takeIf { drawnOut > 0 }?.let {
            closerHoldShare(events, counts, excess, drawnOut, lastPronounced, creep, spoken, it)
        }
        if (byVoice != null) {
            // Every hold is in counts of the same beat; the closer takes the rest.
            for (i in 0 until n) if (held[i]) excess[i] = if (i == drawnOut) byVoice.closer else excess[i] * byVoice.count
        }
        val dwellShare = if (byVoice != null) excess.sum() else (
            if (isWaqf) effectiveWaqfShare(hold.waqfShare, letters, hold.waqfLengthScale)
            else 1f - 1f / hold.cruiseCap.coerceAtLeast(1f)
            ).coerceIn(0f, MAX_DWELL_SHARE)
        if (dwellShare <= 0f) return null

        // Time each hold gets, in proportion to how far past a plain harakah
        // it reaches. Width each hold still creeps through while holding.
        val excessTotal = excess.sum()
        var creepWidth = 0f
        for (i in 0 until n) if (held[i]) creepWidth += creep * slotWidth(i, n, counts, lastPronounced)
        // Constant cruise rate: the width left over after the creeps, spread
        // across the time left over after the dwells.
        val cruiseRate = (1f - creepWidth) / (1f - dwellShare)

        // Two breakpoints per hold (arrive, release), one per plain letter,
        // plus the origin, the final glide and the settle tail. Silent letters
        // get none of their own: their width is crossed on a neighbour's glide.
        val times = ArrayList<Float>(letters + held.size + 4)
        val positions = ArrayList<Float>(letters + held.size + 4)
        times += 0f
        positions += 0f
        var t = 0f
        var x = 0f
        fun glideTo(target: Float) {
            // Opening crawl can already sit past later slot ends.
            if (target <= x) return
            t += (target - x) / cruiseRate
            x = target
            times += t * spoken
            positions += x
        }
        for (i in 0 until n) {
            if (counts[i] <= 0f) continue
            val slotEnd = if (i == lastPronounced) 1f else (i + 1f) / n
            if (!held[i]) {
                glideTo(slotEnd)
                continue
            }
            // Park mid-letter: the glyph is caught half-bloomed, visibly being
            // sustained, rather than held before or after itself.
            val slotStart = slotEnd - slotWidth(i, n, counts, lastPronounced)
            val mid = slotStart + HOLD_ANCHOR * (slotEnd - slotStart)
            val openingOwn = !waslEntry && slotStart <= 0f &&
                (counts[i] >= MADD_MUTTASIL || isGhunnah(events[i]))
            if (openingOwn) {
                // Spend the dwell crawling to a visible bloom. Parking at
                // OPENING_HOLD_MIN froze a visible edge (start-stop).
                t += dwellShare * excess[i] / excessTotal
                x = maxOf(x, OPENING_HOLD_MIN)
                times += t * spoken
                positions += x
            } else {
                glideTo(mid)
                t += dwellShare * excess[i] / excessTotal
                x += creep * (slotEnd - slotStart)
                times += t * spoken
                positions += x
            }
        }
        // A held final letter still has the tail of its own slot to cross.
        if (x < 1f) glideTo(1f)
        // Letters done at the voiced boundary; rest full until handoff.
        times[times.lastIndex] = spoken
        positions[positions.lastIndex] = 1f
        times += 1f
        positions += 1f
        return Curve(
            times = times.toFloatArray(),
            positions = positions.toFloatArray(),
            letterCount = letters,
            hasStrongHold = held.indices.any { held[it] && !(waslEntry && it == 0) },
        )
    }

    /** A stretch of a word's voice spent on one held letter, in ms from where the voice begins. */
    data class HeldSpan(val startMs: Float, val endMs: Float)

    /**
     * When the reciter is holding a letter of [arabic]: a madd of four counts
     * or more, a ghunnah, the letter a stop lengthens ([stops]), or the opening
     * letter an idghām, iqlāb or ikhfāʾ from [prevArabic] hums through.
     *
     * Unlike [curve], which only hints at a hold because the wash must still
     * cross the word, this says how long the hold really is. The other letters
     * take the [beatMs] the reciter keeps in the verse (never more than their
     * share by count) and the holds share the rest of [voicedMs], so a
     * madd drawn out longer is longer here. Empty when nothing is held.
     */
    fun holds(
        arabic: String,
        voicedMs: Float,
        beatMs: Float? = null,
        stops: Boolean = false,
        prevArabic: String? = null,
    ): List<HeldSpan> {
        val events = tokenize(arabic)
        if (events.isEmpty() || voicedMs <= 0f) return emptyList()
        val counts = FloatArray(events.size) { beats(events, it) }
        if (stops) iwadIndex(events)?.let { counts[it] = MADD_TABII }
        val held = BooleanArray(events.size) { i ->
            val e = events[i]
            counts[i] >= MADD_MUTTASIL ||
                (e.base == NOON || e.base == MEEM) && !e.madd && counts[i] >= GHUNNAH
        }
        val opening = events[0].base
        if (!prevArabic.isNullOrEmpty() && opening != LAM && opening != 'ر' && counts[0] > 0f &&
            connection(prevArabic, arabic) != null) {
            held[0] = true
            counts[0] = maxOf(counts[0], GHUNNAH)
        }
        val last = counts.indexOfLast { it > 0f }
        if (stops && last >= 0) {
            val closer = maddAaridIndex(events, counts, last)
            held[closer] = true
            counts[closer] = maxOf(counts[closer], CLOSER_COUNTS)
        }
        if (held.none { it }) return emptyList()
        var plain = 0f
        var holding = 0f
        for (i in counts.indices) if (held[i]) holding += counts[i] else plain += counts[i]
        val byCount = voicedMs / (plain + holding)
        val beat = beatMs?.takeIf { it > 0f }?.coerceAtMost(byCount) ?: byCount
        val perHeld = (voicedMs - beat * plain) / holding
        var at = 0f
        return buildList {
            for (i in counts.indices) {
                val end = at + counts[i] * if (held[i]) perHeld else beat
                if (held[i]) add(HeldSpan(at, end))
                at = end
            }
        }
    }

    /**
     * Describes the visible handoff from [prevArabic] into [arabic], or null
     * when the pair has no idghām, iqlāb, or ikhfāʾ connection.
     */
    fun connection(prevArabic: String, arabic: String): Connection? {
        if (!endsWithNoonSakinOrTanween(prevArabic)) return null
        val events = tokenize(arabic)
        if (events.isEmpty() || !isWaslNoonTarget(events.first().base)) return null
        return Connection(prefixFraction = 1f / events.size)
    }

    /**
     * Effective waqf dwell share after length scaling.
     *
     * [lengthScale] 0 → raw [share]. 1 → factor ramps from a small step at
     * [MIN_LETTERS] to 1 at [WAQF_FULL_LETTERS]. Mixed: factor = (1 − s) + s·t
     * so short/medium closers keep a readable run-up when the hold slider is
     * high without dropping the waqf gate entirely.
     */
    private fun effectiveWaqfShare(share: Float, letters: Int, lengthScale: Float): Float {
        val s = lengthScale.coerceIn(0f, 1f)
        if (s <= 0f) return share.coerceIn(0f, MAX_DWELL_SHARE)
        // +1 so the shortest paced closer (3 letters) still has a non-zero
        // factor when scale is 1 — otherwise dwellShare hits 0 and the gate
        // returns null (plain sweep).
        val span = (WAQF_FULL_LETTERS - MIN_LETTERS + 1).toFloat()
        val t = ((letters - MIN_LETTERS + 1).toFloat() / span).coerceIn(0f, 1f)
        val factor = (1f - s) + s * t
        return (share * factor).coerceIn(0f, MAX_DWELL_SHARE)
    }

    /** One count, and the closing hold, as shares of the closer's voiced time. */
    private class CloserHold(val count: Float, val closer: Float)

    /**
     * How long the reciter holds a verse's closing word, heard rather than
     * assumed. They reach the lengthened letter after the letters before it, at
     * the beat they keep in the rest of the verse, and hold it for whatever is
     * left of their voice: 1.8 s of Al-Husary's 5 s لِّلۡمُتَكَبِّرِينَ (39:60), 0.5 s
     * of Al-Minshawi's 2.5 s. A fixed share of the word inked the last letter
     * a median 0.56 s before the voice (docs/TAJWEED_PACING.md).
     *
     * The run-up is never so slow that less than [MIN_CLOSER_COUNTS] are left
     * for the hold. With no beat, the word's own counts share out its time, the
     * hold counting [CLOSER_COUNTS].
     */
    private fun closerHoldShare(
        events: List<Event>,
        counts: FloatArray,
        excess: FloatArray,
        waqfIndex: Int,
        lastPronounced: Int,
        creep: Float,
        spoken: Float,
        voice: Voice,
    ): CloserHold? {
        val n = events.size
        // A dagger alif rides its consonant, whose own vowel is still run-up.
        val own = events[waqfIndex].let { if (it.madd && it.haraka) 1f else 0f }
        val runUp = own + (0 until waqfIndex).sumOf {
            (if (excess[it] > 0f) counts[it] else beats(events, it)).toDouble()
        }.toFloat()
        val voicedMs = voice.voicedMs * spoken
        if (runUp <= 0f || voicedMs <= 0f) return null
        // What is said once the hold is over, a mushaddad closer's own ghunnah
        // included (جَآنّٞ): served in the same beat, so it is not the hold's.
        val afterHolds = (waqfIndex + 1 until n).sumOf { excess[it].toDouble() }.toFloat()
        val after = afterHolds + if (lastPronounced > waqfIndex) 0.5f else 0f
        val count = (voice.beatMs?.takeIf { it > 0f }?.div(voicedMs) ?: (1f / (runUp + CLOSER_COUNTS + after)))
            .coerceAtMost(1f / (runUp + MIN_CLOSER_COUNTS + after))
        // The curve cruises at one rate, so the hold is what remains once every
        // slot is crossed at the run-up's rate and every other hold is served.
        // Its slot runs over any silent letter after it, as the curve's does.
        val slotEnd = if (waqfIndex == lastPronounced) 1f else (waqfIndex + 1f) / n
        val slotStart = slotEnd - slotWidth(waqfIndex, n, counts, lastPronounced)
        var ownHolds = 0f
        var runUpWidth = slotStart
        for (i in 0 until waqfIndex) if (excess[i] > 0f) {
            ownHolds += excess[i]
            runUpWidth -= creep * slotWidth(i, n, counts, lastPronounced)
        }
        if (runUpWidth <= 0f) return null
        val perWidth = (runUp - ownHolds).coerceAtLeast(MIN_CLOSER_COUNTS) * count / runUpWidth
        var width = runUpWidth + 1f - slotStart - creep * slotWidth(waqfIndex, n, counts, lastPronounced)
        for (i in waqfIndex + 1 until n) if (excess[i] > 0f) width -= creep * slotWidth(i, n, counts, lastPronounced)
        val rest = 1f - perWidth * width - (ownHolds + afterHolds) * count
        return if (rest > 0f) CloserHold(count, rest) else null
    }

    /** The alif of a closing fatḥatān (كُفُورٗا), sounded only when stopped on; null if there is none. */
    private fun iwadIndex(events: List<Event>): Int? {
        val i = events.lastIndex
        val donor = events.getOrNull(i - 1) ?: return null
        return i.takeIf { donor.fathatan && (events[i].base == ALEF || events[i].base == ALEF_MAKSURA) && !events[i].haraka }
    }

    /** [weight] as a share of the reciter's time: a sākin letter still takes a full beat. */
    private fun beats(events: List<Event>, i: Int): Float {
        val w = weight(events, i)
        return if (w > 0f) w.coerceAtLeast(1f) else 0f
    }

    /**
     * Which letter a pausal stop actually lengthens (madd ʿāriḍ li-s-sukūn):
     * the madd letter immediately before the closer — the ي of ٱلرَّحِيمِ, the
     * و of يَعۡلَمُونَ's ـُونَ, the ا of ٱلۡمُتَّقِينَ-style opens — or the closer
     * itself when it is a madd letter or nothing precedes it.
     */
    private fun maddAaridIndex(
        events: List<Event>,
        counts: FloatArray,
        lastPronounced: Int,
    ): Int {
        if (isMaddLetter(events, lastPronounced)) return lastPronounced
        var i = lastPronounced - 1
        while (i >= 0 && counts[i] <= 0f) i--
        return if (i >= 0 && isMaddLetter(events, i)) i else lastPronounced
    }

    /** Whether the event at [i] is a lengthened vowel (madd letter or maddah). */
    private fun isMaddLetter(events: List<Event>, i: Int): Boolean {
        val e = events.getOrNull(i) ?: return false
        if (e.maddah || e.madd) return true
        val prev = events.getOrNull(i - 1)
        if (prev?.fathatan == true && (e.base == ALEF || e.base == ALEF_MAKSURA)) return true
        return when (e.base) {
            ALEF, ALEF_MAKSURA -> prev?.fatha == true
            WAW -> prev?.damma == true && !e.haraka
            YEH -> prev?.kasra == true && !e.haraka
            else -> false
        }
    }

    /** Width slice of the pronounced event at [i]: its own slot plus any
     *  silent letters folded into it (leading silents ride the letter after
     *  them, trailing silents the letter before). */
    private fun slotWidth(i: Int, n: Int, counts: FloatArray, lastPronounced: Int): Float {
        var start = i
        while (start > 0 && counts[start - 1] <= 0f) start--
        val end = if (i == lastPronounced) n else i + 1
        return (end - start).toFloat() / n
    }

    /** A mushaddad ن/م — the nasal hum that can be leaned on. */
    private fun isGhunnah(e: Event): Boolean =
        e.shadda && (e.base == NOON || e.base == MEEM)

    /**
     * Whether [arabic] ends in a nūn sākinah or tanwīn that can feed a wasl
     * nūn rule into the next word. Mutaharrik nūn (has a ḥaraka) does not.
     */
    private fun endsWithNoonSakinOrTanween(arabic: String): Boolean = endsWithNoonSakinOrTanween(tokenize(arabic))

    private fun endsWithNoonSakinOrTanween(events: List<Event>): Boolean {
        val lastIndex = events.indexOfLast { !it.silent }
        if (lastIndex < 0) return false
        val last = events[lastIndex]
        if (last.tanween) return true
        // Open fatḥatan can sit on the preceding letter with a written,
        // unvoiced carrier alif after it: رُّسُلٗا → مُّبَشِّرِينَ.
        if (last.base == ALEF && events.getOrNull(lastIndex - 1)?.tanween == true) return true
        return last.base == NOON && !last.haraka
    }

    /** Whether [arabic] closes on a hum held before [nextArabic] opens: [curve] holds it there. */
    fun hums(arabic: String, nextArabic: String): Boolean = humsInto(tokenize(arabic), nextArabic)

    /**
     * Whether the nūn or tanwīn closing [events] is hummed before [nextArabic]
     * opens (ikhfāʾ, iqlāb), rather than merged into its first letter (idghām).
     * The next letter is not heard until the hum is over, so the word timings
     * give the hum to this word: a median 60 to 70 % of it over eighteen voices,
     * where the next word's first letter is no longer than any other.
     */
    private fun humsInto(events: List<Event>, nextArabic: String): Boolean =
        endsWithNoonSakinOrTanween(events) &&
            tokenize(nextArabic).firstOrNull()?.let { it.base in GHUNNAH_AFTER_NOON } == true

    private fun isWaslNoonTarget(base: Char): Boolean =
        base in IDGHAM_YARMALUN || base in GHUNNAH_AFTER_NOON

    /** One base letter plus the combining marks that ride on it. */
    private class Event(base: Char) {
        var base = base
            private set
        private var marked = false
        var shadda = false
        var sukoon = false
        var maddah = false
        var fatha = false
        var damma = false
        var kasra = false
        var tanween = false
        var fathatan = false
        var madd = false
        var silent = false
        val haraka: Boolean get() = fatha || damma || kasra

        /**
         * Notes what ad-Duri's print writes otherwise than Hafs's. It has no ٱ:
         * a plain alef whose first mark is a vowel is the hamzat wasl (اَ۬لۡحَمۡدُ),
         * where an eased hamza, which is spoken, has its dot first (اَ۬وۡ). And a
         * letter bent toward yāʾ (imālah, taqlīl) wears a dot below for its fatḥa.
         */
        fun mark(ch: Char) {
            if (!marked && base == ALEF && (ch == FATHA || ch == DAMMA || ch == KASRA)) base = ALEF_WASLA
            if ((ch == IMALAH || ch == TAQLIL) && !haraka && !tanween) fatha = true
            marked = true
        }
    }

    /**
     * Character offsets of the letters [curve] paces across, in text order:
     * one per event of the tokenizer, so a renderer can put each letter's slot
     * where the font drew it (the paper ink's letter-paced fields).
     */
    fun letterOffsets(arabic: String): IntArray {
        val offsets = ArrayList<Int>(arabic.length)
        for (i in arabic.indices) {
            val ch = arabic[i]
            if (ch == ALEF_MADDA || isBaseLetter(ch)) offsets += i
        }
        return offsets.toIntArray()
    }

    private fun tokenize(arabic: String): List<Event> {
        val events = ArrayList<Event>(arabic.length)
        for (ch in arabic) {
            // The DB is always decomposed (alef + combining maddah), but NFC
            // normalization anywhere upstream would fuse them into U+0622 —
            // and as a bare base letter it would silently weigh 0.5 counts
            // instead of a madd. Unfuse it defensively.
            if (ch == ALEF_MADDA) {
                events += Event(ALEF).apply { maddah = true }
                continue
            }
            if (isBaseLetter(ch)) {
                events += Event(ch)
                continue
            }
            val e = events.lastOrNull() ?: continue // stray leading mark
            e.mark(ch)
            when (ch) {
                SHADDA -> e.shadda = true
                // QPC Hafs writes the voiced sukūn as the small dotless khah
                // (ۡ); the round U+0652 marks a letter that is *written but
                // not voiced* (the و of أُوْلَٰٓئِكَ, the plural-waw alif) —
                // same role as the rectangular zero on أَنَا۠.
                VOICED_SUKUN -> e.sukoon = true
                SILENT_SUKUN, RECTANGULAR_ZERO, ROUNDED_ZERO -> e.silent = true
                MADDAH -> e.maddah = true
                FATHA -> e.fatha = true
                DAMMA -> e.damma = true
                KASRA -> e.kasra = true
                // Sequential forms are iẓhār tanween; the un-sequenced trio
                // (U+0656/57/5E) marks ikhfāʾ/idghām tanween in this text.
                FATHATAN, DAMMATAN, KASRATAN,
                OPEN_FATHATAN, OPEN_DAMMATAN, OPEN_KASRATAN,
                SUBSCRIPT_ALEF, INVERTED_DAMMA, FATHA_TWO_DOTS,
                -> {
                    e.tanween = true
                    e.fathatan = ch == FATHATAN || ch == OPEN_FATHATAN || ch == INVERTED_DAMMA
                }
                // Dagger alef / small waw / small yeh: the elongation of a
                // harakah into a 2-count madd (مَٰ, لَهُۥ, بِهِۦ, إِبۡرَٰهِـۧمَ).
                DAGGER_ALEF, SMALL_WAW, SMALL_YEH, SMALL_HIGH_YEH -> e.madd = true
                else -> Unit // other marks carry no duration
            }
        }
        return events
    }

    private fun isBaseLetter(ch: Char): Boolean =
        ch in 'ء'..'غ' || ch in 'ف'..'ي' || ch == ALEF_WASLA

    /** The event's duration in harakah counts (0 = silent in context). */
    private fun weight(events: List<Event>, i: Int): Float {
        val e = events[i]
        val prev = events.getOrNull(i - 1)
        val next = events.getOrNull(i + 1)
        if (e.silent) return 0f
        // Hamzat wasl elides in continuous recitation; the definite article's
        // lam assimilates into a following sun letter (ٱلضَّآلِّين → "aḍ-ḍ").
        if (e.base == ALEF_WASLA) return 0f
        if (e.base == LAM && prev?.base == ALEF_WASLA && next?.shadda == true) return 0f
        // Maddah marks a madd beyond two counts: lazim when the elongation
        // runs into a sukūn/shadda, muttasil/munfasil otherwise.
        if (e.maddah) {
            return if (next != null && (next.shadda || next.sukoon)) MADD_LAZIM else MADD_MUTTASIL
        }
        var counts = 0f
        if (e.haraka || e.tanween) counts += 1f
        if (e.shadda) counts += if (e.base == NOON || e.base == MEEM) GHUNNAH else 1f
        // A small madd letter extends the harakah to 2 counts; a bare letter
        // wearing a dagger alef (the و of صَلَوٰةِ) *is* the 2-count madd.
        if (e.madd) counts += if (e.haraka) 1f else MADD_TABII
        if (e.sukoon) counts += if (e.base in QALQALAH) QALQALAH_COUNTS else SAKIN_COUNTS
        if (counts > 0f) return counts
        // Bare letter: a madd letter riding the previous harakah, a ghunnah
        // noon/meem (Hafs leaves ikhfāʾ/iqlāb noon unmarked), or plain sākin.
        return when {
            e.base == ALEF || e.base == ALEF_MAKSURA ->
                if (prev?.fatha == true) MADD_TABII else 0f
            e.base == WAW && prev?.damma == true -> MADD_TABII
            e.base == YEH && prev?.kasra == true -> MADD_TABII
            e.base == NOON && next != null && next.base in GHUNNAH_AFTER_NOON -> GHUNNAH
            e.base == MEEM && next?.base == BEH -> GHUNNAH
            else -> SAKIN_COUNTS
        }
    }

    // Counts (harakah units, murattal heuristics — docs/TAJWEED_PACING.md).
    private const val MADD_TABII = 2f
    private const val MADD_MUTTASIL = 4f
    private const val MADD_LAZIM = 6f
    private const val GHUNNAH = 2f
    private const val SAKIN_COUNTS = 0.5f
    private const val QALQALAH_COUNTS = 0.75f
    private const val MIN_LETTERS = 3
    /** Pronounced letters at which [Hold.waqfShare] is applied in full when
     * [Hold.waqfLengthScale] is 1. Medium closers (≈5) sit mid-ramp. */
    private const val WAQF_FULL_LETTERS = 8
    /** Floor on the voiced share so degenerate timing data cannot compress
     * the whole word into a blink followed by a long rest. */
    private const val MIN_SPOKEN_FRACTION = 0.25f
    /** Samples of the English tempo curve across a word: finer than any letter. */
    private const val TEMPO_SAMPLES = 48
    /** Ceiling on the dwell budget: past this the rest of the word has to
     * sprint, which is the very problem the gate exists to avoid. */
    private const val MAX_DWELL_SHARE = 0.85f
    private const val MAX_CREEP = 0.5f
    /** Counts a stop lengthens its letter by when the verse gives no beat: madd ʿāriḍ's middle length. */
    private const val CLOSER_COUNTS = 4f
    /** A stopped-on letter is sounded at least this long, whatever the run-up asks. */
    private const val MIN_CLOSER_COUNTS = 1f
    /** Words a verse must offer before its beat is believed. */
    private const val MIN_BEAT_WORDS = 3
    /** No voice to go by: the word's own counts share out its time. */
    private val BY_COUNT = Voice(voicedMs = 1f, beatMs = null)
    /** A one-count word (وَ) says too little about the beat. */
    private const val MIN_BEAT_COUNTS = 2.0
    /** Where inside its own slot the wash parks: half-way, so the held letter
     * is caught mid-bloom rather than sustained before or after itself. */
    private const val HOLD_ANCHOR = 0.5f
    /**
     * Where a word-initial madd/ghunnah crawl finishes. Mid-slot of the
     * first letter is ~0.10 (resting alpha under the paced feather); 0.28
     * is mid-bloom of the opening edge. The dwell *moves* here — it does
     * not park. 4:143 `هَـٰٓؤُلَآءِ`.
     */
    private const val OPENING_HOLD_MIN = 0.28f
    /**
     * Share of a paced word by which the wash's opening ramp must rejoin the
     * curve ([openingRamp]). The plain sweep spends about this long bringing
     * its first letter to half-bloom (half a feather of travel), so the
     * paced opening now takes a comparable, length-proportional breath.
     */
    private const val OPENING_RAMP_SHARE = 0.3f
    /** The opening ramp is never slower than the plain linear sweep. */
    private const val OPENING_MIN_SLOPE = 1f
    /** Default junction for long donors; short donors may begin earlier. */
    private const val WASL_EXIT_FRACTION = 0.82f
    /** Floor on the wasl prefix bloom window (matches 1 − [WASL_EXIT_FRACTION]). */
    private const val MIN_WASL_PREFIX_WINDOW = 1f - WASL_EXIT_FRACTION
    /**
     * Max share of a short donor spent on the next-letter bloom. Must be high
     * enough that [DEFAULT_WASL_PREFIX_MS] is reachable on مَن/مِن-scale holds
     * (~500 ms); at 0.50 the ceiling never applied (only ~250 ms of fade).
     */
    private const val MAX_WASL_PREFIX_WINDOW = 0.75f
    /**
     * Conservative reference speed ceiling (ms) for standalone helper calls.
     * The reader explicitly supplies its live `InkEngine.Tuning.waslPrefixMs`.
     */
    const val DEFAULT_WASL_PREFIX_MS = 480f
    /**
     * Max share of the wasl bloom clock laid down before the next word becomes
     * active. Smoothstep maps 0.45 clock progress to ~0.43 visible progress,
     * leaving most of the incoming word's wash observable after handoff.
     */
    const val DEFAULT_WASL_HANDOFF = 0.45f

    private const val ALEF_WASLA = 'ٱ'
    private const val ALEF = 'ا'
    private const val ALEF_MADDA = 'آ'
    private const val ALEF_MAKSURA = 'ى'
    private const val WAW = 'و'
    private const val YEH = 'ي'
    private const val NOON = 'ن'
    private const val MEEM = 'م'
    private const val LAM = 'ل'
    private const val BEH = 'ب'
    private const val SHADDA = 'ّ'
    private const val MADDAH = 'ٓ'
    private const val VOICED_SUKUN = 'ۡ'
    private const val SILENT_SUKUN = 'ْ'
    private const val FATHA = 'َ'
    private const val DAMMA = 'ُ'
    private const val KASRA = 'ِ'
    private const val FATHATAN = 'ً'
    private const val DAMMATAN = 'ٌ'
    private const val KASRATAN = 'ٍ'
    private const val OPEN_FATHATAN = 'ࣰ'
    private const val OPEN_DAMMATAN = 'ࣱ'
    private const val OPEN_KASRATAN = 'ࣲ'
    private const val INVERTED_DAMMA = 'ٗ'
    private const val FATHA_TWO_DOTS = 'ٞ'
    private const val SUBSCRIPT_ALEF = 'ٖ'
    private const val DAGGER_ALEF = 'ٰ'
    private const val SMALL_WAW = 'ۥ'
    private const val SMALL_YEH = 'ۦ'
    private const val SMALL_HIGH_YEH = 'ۧ'
    private const val ROUNDED_ZERO = '۟'
    private const val RECTANGULAR_ZERO = '۠'
    private const val IMALAH = '\u06EA'
    private const val TAQLIL = '\u06ED'

    /** Qalqalah letters (ق ط ب ج د): a sākin one bounces, slightly longer. */
    private val QALQALAH = charArrayOf('ق', 'ط', 'ب', 'ج', 'د')

    /** Letters that give an unmarked ن sākinah its ghunnah word-internally:
     * the fifteen ikhfāʾ letters plus ب (iqlāb). Idghām only occurs across
     * words (and the word-internal يرملون cases are famously iẓhār). */
    private val GHUNNAH_AFTER_NOON = charArrayOf(
        'ت', 'ث', 'ج', 'د', 'ذ', 'ز', 'س',
        'ش', 'ص', 'ض', 'ط', 'ظ', 'ف', 'ق',
        'ك', 'ب',
    )

    /** Idghām letters after nūn sākinah / tanwīn (يرملون): the next word's
     * first base letter absorbs the nūn under wasl. */
    private val IDGHAM_YARMALUN = charArrayOf('ي', 'ر', 'م', 'ل', 'و', 'ن')
}

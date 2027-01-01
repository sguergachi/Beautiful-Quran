package com.beautifulquran.ui.reader

import com.beautifulquran.domain.InkKnobs
import com.beautifulquran.domain.OutputLatency
import com.beautifulquran.domain.InkPolicy
import com.beautifulquran.domain.WaslByVoice
import com.beautifulquran.ui.theme.lightink.lightInkSupported
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.ui.theme.ContextualGuideStyle
import com.beautifulquran.ui.theme.ContextualGuideTuning

/**
 * The reader's single source of truth for *how a word's ink should behave*.
 *
 * Sits between [com.beautifulquran.domain.HighlightEngine] (pure recitation
 * timing: which word is lit, repeat/high-water facts) and the mode-specific
 * renderers in ReaderComponents.kt (how Arabic gloss, English, and Arabic-only
 * Hafs actually draw text). Every visual highlight decision routes through
 * here so the effect can be tuned in one place; the renderers consume
 * [InkEngine.Word] and never re-derive highlight semantics themselves.
 * See docs/INK_ENGINE.md.
 *
 * The decisions themselves are [InkPolicy], pure and shared with the web; this
 * object gives them the live, snapshot-backed [tuning], so the developer-mode
 * Ink Lab can retune the feel and every open animation picks the change up. It
 * also holds what only Android has: the lab's sync knobs and the tarjīʿ traces.
 *
 * What stays out (see the non-goals in docs/INK_ENGINE.md): scroll focus
 * (FocusEngine), timing lookup (HighlightEngine), Arabic shaping and draw
 * primitives (ui/theme/Fade.kt), and layout (the reader composables).
 */
object InkEngine : InkPolicy() {
    override val knobs: InkKnobs get() = tuning
    override val leadMs: Int get() = highlightLeadMs
    override fun sweepEase(u: Float): Float = sweepEasing.transform(u)

    typealias State = InkPolicy.State
    typealias Word = InkPolicy.Word
    typealias ShortWordLead = InkPolicy.ShortWordLead

    const val CHROME_RECEDE_MS = InkPolicy.CHROME_RECEDE_MS
    const val MEETING_BLOOM_MS = InkPolicy.MEETING_BLOOM_MS
    const val MIN_MEETING_MS = InkPolicy.MIN_MEETING_MS
    const val HELD_LETTER_FEATHER = InkPolicy.HELD_LETTER_FEATHER
    const val PREFACE_WASH_SETTLE_FRACTION = InkPolicy.PREFACE_WASH_SETTLE_FRACTION
    const val GLINT_RESONANCE_DEPTH = InkPolicy.GLINT_RESONANCE_DEPTH

    /**
     * How long read ink takes to leave: the paper ink's rewind evaporation and
     * the verse just recited fading back as the next begins are one effect, so
     * one pace. Slower than [CHROME_RECEDE_MS], which still paces verses that
     * were only waiting when play starts; the orange repeat ink's 1.8 s is a
     * deliberate slow move of its own.
     */
    const val INK_DEPARTURE_MS = 850

    /** A fade's duration: [ownMs] normally, [INK_DEPARTURE_MS] for the verse just recited. */
    fun fadeMs(ownMs: Int, leaving: Boolean): Int = if (leaving) INK_DEPARTURE_MS else ownMs

    /**
     * Every knob that shapes the highlight *feel*, gathered so polish is a
     * one-file affair. Defaults are the shipped values ([InkKnobs] holds the
     * ones the web shares); the developer-mode
     * Ink Lab mutates [tuning] to audition changes live. Lab edits persist
     * across process restarts via [InkLabStore] until Reset (see
     * docs/INK_ENGINE.md); **Copy values** still produces a paste-ready
     * constructor for promoting a feel into these shipped defaults.
     */
    data class Tuning(
        /** Resting ink of an upcoming / recessed word. */
        override val upcomingAlpha: Float = InkKnobs.upcomingAlpha,
        /** State tween between resting inks (Active snaps — see
         *  ReaderComponents.animatedInkAlpha for why). */
        override val inkFadeMs: Int = InkKnobs.inkFadeMs,
        /** Fade of the ﴿N﴾ ayah mark up to full when its verse gains focus. */
        override val ayahMarkFadeMs: Int = InkKnobs.ayahMarkFadeMs,
        /** Softening when a verse recesses or returns (Arabic-only paper cover).
         *  Matched to [inkFadeMs] so every reading mode moves at the same pace. */
        override val recessMs: Int = InkKnobs.recessMs,
        /** Letter-sweep duration clamps around the reciter's actual dwell. */
        override val minSweepMs: Int = InkKnobs.minSweepMs,
        override val maxSweepMs: Int = InkKnobs.maxSweepMs,
        /** Shortest wall time the gloss under a word takes to fade in ([glossMinWordMs]). */
        override val glossFadeMinMs: Int = InkKnobs.glossFadeMinMs,
        /** Power on the gloss fade's time before its smoothstep ([glossFade]): 1 even, higher holds the opening back. */
        override val glossEaseIn: Float = InkKnobs.glossEaseIn,
        /**
         * Tempo floor for short Arabic words, in voiced letters: a word's wash
         * runs at least this many of its own letters' worth of the reciter's
         * time ([tempoSweepMs]). 0 turns it off. See docs/INK_ENGINE.md.
         */
        override val tempoSweepLetters: Float = InkKnobs.tempoSweepLetters,
        /** Repeat sweep fallback when no live active-word timing exists. */
        override val repeatSweepMs: Int = InkKnobs.repeatSweepMs,
        /** Dissolve of the orange wash once the repeat chain releases. */
        override val repeatFadeOutMs: Int = InkKnobs.repeatFadeOutMs,
        /** Peak strength of the orange repeat overlay (and search-hit flash).
         *  Multiplies [com.beautifulquran.ui.theme.QuranAccents.repeatInk]
         *  so the hue stays theme-owned while visibility is live-tunable. */
        override val repeatInkAlpha: Float = InkKnobs.repeatInkAlpha,
        /** Scales the repeat wash's chroma in Oklab around the theme's own
         *  repeat ink: 1 is shipped, 0 greys it. */
        val repeatInkSaturation: Float = 1f,
        /** Scales the repeat wash's lightness in Oklab: 1 is shipped. */
        val repeatInkBrightness: Float = 1f,
        /**
         * Experiment: in the silence before a reciter goes back several words
         * to repeat them, one soft edge washes backwards over the read words,
         * newest first, reaching the word the voice returns to as it does
         * ([com.beautifulquran.domain.RepeatRewind]).
         */
        override val rewindPulse: Boolean = InkKnobs.rewindPulse,
        /**
         * Width of the rewind's edge relative to the word. Sharper than
         * [washFeather] (1.8, a whole-word breath): at that width every word
         * dimmed nearly evenly and the backward motion could not be seen.
         */
        override val rewindFeather: Float = InkKnobs.rewindFeather,
        /** A jump back of at least this many words gets a rewind. */
        override val rewindMinWords: Int = InkKnobs.rewindMinWords,
        /**
         * The rewind's edge reaches the target this long after the voice
         * returns (at most half the target's voiced span). 0: as it returns;
         * landing later puts the edge under the orange's fresh coat.
         */
        override val rewindLandMs: Int = InkKnobs.rewindLandMs,
        /** Where in the rewind its breath draws hardest ([com.beautifulquran.domain.RepeatRewind.ease]). */
        override val rewindEaseIn: Float = InkKnobs.rewindEaseIn,
        /** Dissolve of the white-gold first-gloss glint (see [glinting]) back
         *  to plain recited ink once the voice moves on to the next word. */
        override val glintFadeMs: Int = InkKnobs.glintFadeMs,
        /** Tint strength plus the glyph-outline halo around Nightfall's glint.
         *  Must read over parchment base ink mid-wash and through long holds —
         *  the old 0.62/0.49 pair was nearly invisible gold-on-parchment. */
        override val glintTintAlpha: Float = InkKnobs.glintTintAlpha,
        override val glintGlowAlpha: Float = InkKnobs.glintGlowAlpha,
        /** Halo blur radius in dp, the same in every reading mode. */
        override val glintGlowRadius: Float = InkKnobs.glintGlowRadius,
        /**
         * The rest of the glow, as a light's falloff rather than one outline:
         * a tight bloom hugging the glyphs and a wide, faint, slightly warm
         * veil, either side of the halo above ([GLOW_BLOOM_RADIUS],
         * [GLOW_VEIL_RADIUS] of its blur). Together the three fall away
         * from the ink roughly as glare does — steeply, then a long thin tail.
         */
        override val glintBloomAlpha: Float = InkKnobs.glintBloomAlpha,
        override val glintVeilAlpha: Float = InkKnobs.glintVeilAlpha,
        override val glintVeilWarmth: Float = InkKnobs.glintVeilWarmth,
        /** Glint sheen: 0 = off, 1 = shipped. Above 1 it only scales how far
         * the tarjīʿ light swings, at half weight (`glintSwingScale`) — the
         * resting glow is already where it should be. */
        override val glintBrightness: Float = InkKnobs.glintBrightness,
        /** How much brighter the glyphs' light gets on a vocal crest (fraction
         * of luminance). `GLINT_REST_LIGHT` is the headroom it rises into. */
        override val tarjiLightRise: Float = InkKnobs.tarjiLightRise,
        /** Resting light of the glyphs as a fraction of the glint colour: the
         * headroom a crest rises into (`glintLetterLight`). */
        override val glintRestLight: Float = InkKnobs.glintRestLight,
        /** How much dimmer it gets in a trough — less than the rise: the light
         * should seem to lift with the voice, not to drop out between pulses. */
        override val tarjiLightFall: Float = InkKnobs.tarjiLightFall,
        /** Smoothing of the light's motion (ms); its lag is read ahead and cancelled.
         * Tuned by eye on a Pixel with the swing above: a long smoothing takes a
         * 6 Hz pulse down to about a fifth, so the large rise reads as a soft swell. */
        override val tarjiLightSmoothMs: Float = InkKnobs.tarjiLightSmoothMs,
        /** How many times further the glow's light swings than the glyphs'. */
        override val tarjiGlowGain: Float = InkKnobs.tarjiGlowGain,
        /** Width of the ink feather relative to the word (see
         *  ui/theme/Fade.kt: the wash reads as a whole-word breath). */
        override val washFeather: Float = InkKnobs.washFeather,
        /** Control points of the sweep easing: a steady glide, softened only
         *  at the very ends so it never snaps into or out of motion. */
        override val sweepEaseX1: Float = InkKnobs.sweepEaseX1,
        override val sweepEaseY1: Float = InkKnobs.sweepEaseY1,
        override val sweepEaseX2: Float = InkKnobs.sweepEaseX2,
        override val sweepEaseY2: Float = InkKnobs.sweepEaseY2,
        /** Letter-level tajweed pacing of the active word's sweep — the ink
         *  dwells on held letters (madd, ghunnah) instead of sweeping at a
         *  constant rate. On by default; still auditionable via the Ink Lab.
         *  See docs/TAJWEED_PACING.md. */
        override val tajweedPacing: Boolean = InkKnobs.tajweedPacing,
        /** How much of the reciter's tajweed tempo English ink follows: 0 is
         *  a steady pace, 1 the full Arabic letter map (which parks on a madd).
         *  See [TajweedPacing.Curve.tempo]. */
        override val englishTajweedTempo: Float = InkKnobs.englishTajweedTempo,
        /** Gaussian σ (ms) blending English ink's speed across word boundaries
         *  and tempo kinks — see [EnglishSmoothTrack]. 0 reads the exact clock. */
        override val englishSmoothMs: Float = InkKnobs.englishSmoothMs,
        /** English ink eases to rest before a stop and from rest after it over
         *  this long, leaving half of it ahead of the voice's return. */
        override val englishEaseMs: Float = InkKnobs.englishEaseMs,
        /** How far English ink runs ahead of the voice (media ms), in English
         *  reading. A reader takes in the meaning as the word is heard; ink that
         *  only finishes as the Arabic word ends reads as behind. */
        override val englishLeadMs: Float = InkKnobs.englishLeadMs,
        /** How long a verse's first word takes to ink (ms), when the reciter
         *  gives it that long. It has no word before it to lead in from, and
         *  the highlight lead would run through it in half its time. */
        override val openingFadeMs: Float = InkKnobs.openingFadeMs,
        /** Re-time each English Mushaf verse so its light bridges the stalls
         *  between words ([EnglishConductor]). Off reads the plan as is. */
        override val englishConductor: Boolean = InkKnobs.englishConductor,
        /** How far the conductor's inertia may carry English light from the plan
         *  ([ENGLISH_CONDUCTOR_INERTIA_MS]); 0 lets its pace change at once. */
        override val englishInertiaMs: Float = InkKnobs.englishInertiaMs,
        /** Feather of a paced word. Slightly sharper than [washFeather] so
         *  holds read clearly while the edge stays soft (see
         *  docs/TAJWEED_PACING.md). */
        override val pacedFeather: Float = InkKnobs.pacedFeather,
        /** Which moments earn a hold — see [TajweedPacing.Hold]. */
        override val holdMadd: Boolean = InkKnobs.holdMadd,
        override val holdGhunnah: Boolean = InkKnobs.holdGhunnah,
        override val holdWaqf: Boolean = InkKnobs.holdWaqf,
        /** Cross-word idghām (nūn/tanwīn + يرملون): hold the next word's
         *  opening letter. See [TajweedPacing.Hold.connect]. */
        override val holdConnect: Boolean = InkKnobs.holdConnect,
        /**
         * Silence is not part of a word: the Arabic ink stands still through
         * the reciter's audible pauses (read from the verse's audio) and a
         * word starts washing when its sound starts. See [com.beautifulquran.domain.VoiceGate].
         */
        override val silenceGate: Boolean = InkKnobs.silenceGate,
        /**
         * A written nūn/tanwīn join blooms only if the reciter joined: a
         * silence across the junction (read from the verse's audio) means
         * they stopped there. See [com.beautifulquran.domain.WaslByVoice].
         */
        override val waslByVoice: Boolean = InkKnobs.waslByVoice,
        /**
         * A verse's closing word is paced by how long the reciter holds it: its
         * run-up at the verse's own beat, the rest of their voice on the letter
         * the stop lengthens ([TajweedPacing.Voice]). Off gives the closing
         * letter the fixed [waqfShare] of the word.
         */
        override val waqfByVoice: Boolean = InkKnobs.waqfByVoice,
        /**
         * Wasl next-letter bloom speed ceiling (ms). Short donors (مَن، مِن)
         * stretch their carry-in window toward this wall-clock so the next
         * opening fades instead of racing; if the donor is still too short,
         * the unfinished edge continues after handoff. See
         * [docs/TAJWEED_PACING.md] Short wasl donors.
         */
        override val waslPrefixMs: Int = InkKnobs.waslPrefixMs,
        /**
         * Maximum wasl bloom clock laid down before the connected word becomes
         * active. Lower leaves more of its opening wash visible after handoff.
         */
        override val waslHandoff: Float = InkKnobs.waslHandoff,
        /** Ceiling on ordinary-letter speed while a hold is bought, as a
         *  multiple of the plain sweep rate. Word timings are contiguous, so
         *  hold length and this cap are the same dial; 1 means ordinary
         *  letters are never hurried and only [holdWaqf] can hold. */
        override val cruiseCap: Float = InkKnobs.cruiseCap,
        /** Share of a verse-closing word spent sustaining its final letter
         *  when the word is long enough (see [waqfLengthScale]); only where
         *  [waqfByVoice] is off or cannot hear, and in the basmalah preface. */
        override val waqfShare: Float = InkKnobs.waqfShare,
        /** How strongly shorter closers reduce effective [waqfShare] — see
         *  [TajweedPacing.Hold.waqfLengthScale]. */
        override val waqfLengthScale: Float = InkKnobs.waqfLengthScale,
        /** How far the wash still creeps while holding, so it breathes. */
        override val holdCreep: Float = InkKnobs.holdCreep,
        /**
         * Tarjīʿ turns the wet-ink glimmer on and off with the reciter's
         * measured reverberation. Off: still gold, no voice-driven pulse.
         * See [glintResonance].
         */
        override val glintResonance: Boolean = InkKnobs.glintResonance,
        /**
         * How hard tarjīʿ troughs extinguish the glimmer's layer. 0 = no
         * pulse (identity); 1 = full on/off with the voice; shipped
         * [GLINT_RESONANCE_DEPTH]. Auditionable in the Tajweed Ink Lab tab.
         */
        override val glintResonanceDepth: Float = InkKnobs.glintResonanceDepth,
        /**
         * Fastest voice oscillation that still counts as tarjīʿ (Hz). Only
         * pulses at or below this rate open the shimmer — lower it to answer
         * just the slow, deep swells. Shipped [GLINT_RESONANCE_MAX_HZ].
         * Auditionable in the Tajweed Ink Lab tab.
         */
        val glintResonanceMaxHz: Float = GLINT_RESONANCE_MAX_HZ,
        /** Slowest voice oscillation that still counts (Hz). Shipped 1.5. */
        val tarjiMinHz: Float = com.beautifulquran.playback.Tarji.MIN_TREMOLO_HZ,
        /** Hold length (ms) before the detector considers tarjīʿ. Shipped 400. */
        val tarjiHoldMinMs: Float =
            com.beautifulquran.playback.Tarji.HOLD_MIN_MS.toFloat(),
        /** Minimum relative envelope AM depth to open the gate. Shipped 0.035. */
        val tarjiMinDepth: Float = com.beautifulquran.playback.Tarji.MIN_TREMOLO_DEPTH,
        /** Minimum envelope autocorrelation (0–1) to call the pulse periodic. */
        val tarjiMinPeriodicity: Float =
            com.beautifulquran.playback.Tarji.MIN_PERIODICITY,
        /** Quietest voice (RMS) a reverberation may open on; 0 is no threshold. */
        val tarjiMinVolume: Float = com.beautifulquran.playback.Tarji.MIN_VOLUME,
        /** Recording method: how dramatic a reverberation must be to light a word. */
        val tarjiMinDrama: Float = com.beautifulquran.playback.Tarji.MIN_DRAMA,
        /** Pitch glide tolerance (fraction) while holding one note. */
        val tarjiPitchDrift: Float = com.beautifulquran.playback.Tarji.MAX_PITCH_DRIFT,
        /** Attack of the detection gain ramp (ms). */
        val tarjiAttackMs: Float = com.beautifulquran.playback.Tarji.ATTACK_MS,
        /** Release of the detection gain ramp (ms). */
        val tarjiReleaseMs: Float = com.beautifulquran.playback.Tarji.RELEASE_MS,
        /** Additional wall-time trim on the pulse and its graph (ms); shipped 0. */
        override val tarjiEarDelayMs: Float = InkKnobs.tarjiEarDelayMs,
        /**
         * Paper ink (docs/PAPER_INK.md): on Paper, Android 13+, every reader
         * surface draws words through the swelling-channel ink shader. Off
         * keeps the paper-cover wash.
         */
        val paperInk: Boolean = true,
        /** Wet stroke-weight gain (study "Ink pooling"). */
        override val paperInkPooling: Float = InkKnobs.paperInkPooling,
        override val paperInkReflection: Float = InkKnobs.paperInkReflection,
        /** Fade-in ahead of the wet edge: 0.5 is one letter, 1 is two. */
        override val paperInkLeadFade: Float = InkKnobs.paperInkLeadFade,
        /** Flowing ink (quicker, cleaner swell) instead of Inside out. */
        override val paperInkFlowing: Boolean = InkKnobs.paperInkFlowing,
        /** The paper's fibres shape the wet contact line (the plain paper tooth when off). */
        override val paperInkFibreFringe: Boolean = InkKnobs.paperInkFibreFringe,
        /** The glow themes' optics: dispersion, corona, glass, film (docs/LIGHT_INK.md). */
        override val lightInk: LightInkTuning = InkKnobs.lightInk,
    ) : InkKnobs {
        /** [lightInk] where it applies: switched on, on a device that can draw it. */
        override val activeLightInk: LightInkTuning? get() = lightInk.takeIf { it.enabled && lightInkSupported }
    }

    /**
     * Optional on-device store attached from [com.beautifulquran.QuranApp].
     * When set, every lab edit auto-saves; cold start reloads the last
     * snapshot. Unit tests leave this null so mutations stay in-memory.
     */
    private var labStore: InkLabStore? = null

    /** Suppress auto-save while restoring shipped defaults or a snapshot. */
    private var suppressLabPersist = false

    /**
     * Live tuning values. Snapshot-backed so the Ink Lab's edits reach every
     * running animation. With a store attached, edits survive process death;
     * without one (tests, or before [attachLabStore]), values are in-memory.
     */
    private var tuningState by mutableStateOf(Tuning())
    var tuning: Tuning
        get() = tuningState
        set(value) {
            tuningState = value
            persistLab()
        }

    /** Progressive-vellum guide parameters, persisted by the same Ink Lab snapshot. */
    var contextualGuideTuning: ContextualGuideTuning
        get() = ContextualGuideStyle.tuning
        set(value) {
            ContextualGuideStyle.tuning = value
            persistLab()
        }

    /**
     * Highlight-tab *sync* knobs — not ink feel. Kept outside [Tuning] so
     * visual paste/copy stays about the wash, while these adjust when the
     * karaoke clock and ayah handoff fire. Persisted with Tuning via
     * [InkLabStore].
     */
    /**
     * How early word ink runs ahead of [com.beautifulquran.domain.HighlightEngine]
     * segment times (ms). Added to the playhead before the engine query so
     * the next word's wash can start before the timed startMs. The shipped
     * default is zero: a nonzero value is an explicit Ink Lab audition, never
     * a hidden change to the timing table's word boundary.
     */
    private var highlightLeadState by mutableStateOf(DEFAULT_HIGHLIGHT_LEAD_MS)
    var highlightLeadMs: Int
        get() = highlightLeadState
        set(value) {
            highlightLeadState = value
            persistLab()
        }

    /**
     * How early the *camera* moves to the next ayah before the last word ends
     * (ms).
     *
     * Separate from [fadeLeadMs] on purpose. That one prepares the next
     * verse's ink — its focus, its recess lifting — and moving the page on it
     * was explicitly refused, because ink arriving early is a promise and the
     * page arriving early is a reader looking at a verse nobody is saying yet.
     * They are different judgements about the same handoff, so they get
     * different numbers, and this one is audition-first: raise it until the
     * scroll leads the voice by as much as reads right.
     */
    private var scrollLeadState by mutableStateOf(DEFAULT_SCROLL_LEAD_MS)
    var scrollLeadMs: Int
        get() = scrollLeadState
        set(value) {
            scrollLeadState = value
            persistLab()
        }

    /** How early the next ayah prepares before the last word ends (ms). */
    private var fadeLeadState by mutableStateOf(DEFAULT_FADE_LEAD_MS)
    var fadeLeadMs: Int
        get() = fadeLeadState
        set(value) {
            fadeLeadState = value
            persistLab()
        }

    /**
     * Extra wall-time lag subtracted from Media3's presentation clock, or null
     * to use that already-corrected clock directly. Adds the same delay to the
     * tarjīʿ signal and graph cursor.
     */
    private var outputLatencyOverrideState by mutableStateOf<Int?>(null)
    var outputLatencyOverrideMs: Int?
        get() = outputLatencyOverrideState
        set(value) {
            outputLatencyOverrideState = value
            persistLab()
        }

    /**
     * Session-only Ink Lab override: when false, playback auto-scroll and
     * word-band follow stop so the page can be panned freely while auditioning
     * ink. Not part of [Tuning] — never persisted, never copied into shipped
     * defaults, and Reset on the panel does not touch it.
     */
    var focusEngineEnabled: Boolean by mutableStateOf(true)

    /**
     * The curve every fade-out uses: the glint's dissolve, the repeat tint's
     * release and the wet ink drying. It is the wash's easing as it shipped
     * before the wash got a real ease-in; run through that ease-in a fade-out
     * would hold near full strength and then drop in the middle.
     */
    val releaseEasing = CubicBezierEasing(0.3f, 0.24f, 0.7f, 0.78f)

    /** [Tuning.sweepEaseX1]..[Tuning.sweepEaseY2] as a Compose easing. */
    val sweepEasing: CubicBezierEasing
        get() = tuning.let {
            CubicBezierEasing(it.sweepEaseX1, it.sweepEaseY1, it.sweepEaseX2, it.sweepEaseY2)
        }

    /**
     * Shipped defaults for highlight sync (lab knobs start here). The word lead
     * is [OutputLatency.WORD_LEAD_MS], which the web ships too.
     */
    const val DEFAULT_HIGHLIGHT_LEAD_MS = OutputLatency.WORD_LEAD_MS
    const val DEFAULT_FADE_LEAD_MS = 500
    const val DEFAULT_SCROLL_LEAD_MS = 100

    /**
     * Attach [store] and restore any saved lab numbers. Call once from
     * application start. Subsequent lab edits write through automatically.
     */
    fun attachLabStore(store: InkLabStore) {
        labStore = store
        store.load()?.let { applyLabSnapshot(it, persist = false) }
    }

    /** Capture the live lab numbers (Tuning + Highlight knobs). */
    fun captureLabSnapshot(): InkLabSnapshot = InkLabSnapshot.capture()

    /**
     * Apply [snapshot] into the live engine. When [persist] is true and a
     * store is attached, the snapshot is written through.
     */
    fun applyLabSnapshot(snapshot: InkLabSnapshot, persist: Boolean = true) {
        val previous = suppressLabPersist
        suppressLabPersist = true
        try {
            tuningState = snapshot.toTuning()
            ContextualGuideStyle.tuning = snapshot.toContextualGuideTuning()
            highlightLeadState = snapshot.highlightLeadMs
            fadeLeadState = snapshot.fadeLeadMs
            scrollLeadState = snapshot.scrollLeadMs
            outputLatencyOverrideState = snapshot.outputLatencyOverrideMs
        } finally {
            suppressLabPersist = previous
        }
        if (persist) persistLab()
    }

    /**
     * Drop any on-device lab overrides and restore shipped defaults. Focus
     * freeze is left alone (session-only).
     */
    fun resetLabToShippedDefaults() {
        labStore?.clear()
        val previous = suppressLabPersist
        suppressLabPersist = true
        try {
            tuningState = Tuning()
            ContextualGuideStyle.tuning = ContextualGuideTuning()
            highlightLeadState = DEFAULT_HIGHLIGHT_LEAD_MS
            fadeLeadState = DEFAULT_FADE_LEAD_MS
            scrollLeadState = DEFAULT_SCROLL_LEAD_MS
            outputLatencyOverrideState = null
        } finally {
            suppressLabPersist = previous
        }
    }

    /** [value] for the chosen reciter's voice: live, but never saved as the lab's own. */
    fun applyReciterTuning(value: Tuning) {
        val previous = suppressLabPersist
        suppressLabPersist = true
        try {
            tuning = value
        } finally {
            suppressLabPersist = previous
        }
    }

    private fun persistLab() {
        if (suppressLabPersist) return
        labStore?.save(captureLabSnapshot())
    }

    private var detectorMode by mutableStateOf(com.beautifulquran.playback.TarjiDetectorMode.DEFAULT)
    /** Developer comparison only; never persisted in reciter profiles or exports. */
    var tarjiDetectorMode: com.beautifulquran.playback.TarjiDetectorMode
        get() = detectorMode
        set(value) {
            if (value == detectorMode) return
            detectorMode = value
            clearTarjiTraces()
        }

    /**
     * Ink Lab only: draw under every word the pulse of the voice in it,
     * worked out from the verse's audio before it plays. Session-only, like
     * the test pulse.
     */
    var tarjiMarkCandidates by mutableStateOf(false)

    /**
     * The light one word will be given, worked out ahead from the verse's
     * audio ([TarjiVersePulse]): what the lab draws under a candidate. [line]
     * is null until that is done. [played] is how far the voice is through it
     * while the word is being recited, 0 otherwise. Main thread only.
     */
    class TarjiTrace {
        var line by mutableStateOf<FloatArray?>(null)
            private set
        /** Where the line begins on the media-item clock, and the time its width stands for. */
        var startMs = 0f
            private set
        var spanMs = 0f
            private set
        var played by androidx.compose.runtime.mutableFloatStateOf(0f)

        fun set(line: FloatArray, startMs: Float, spanMs: Float) {
            this.startMs = startMs
            this.spanMs = spanMs
            this.line = line
        }

        fun clear() {
            line = null
            startMs = 0f
            spanMs = 0f
            played = 0f
        }
    }

    // Keyed by the word's place in the Quran, and held: a trace must outlive
    // the objects a screen happens to hold. Keyed weakly by the word itself,
    // a verse reloaded as equal-but-new objects lost its lines when the old
    // ones were collected and never asked for them again — and words equal in
    // text and position in two verses shared one line.
    private val tarjiTraces = object : LinkedHashMap<Long, TarjiTrace>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, TarjiTrace>?) = size > 8_192
    }

    /** The trace of word [position] of [surahId]:[ayah]. Main thread only. */
    fun tarjiTrace(surahId: Int, ayah: Int, position: Int): TarjiTrace =
        tarjiTraces.getOrPut(surahId * 1_000_000L + ayah * 1_000L + position) { TarjiTrace() }

    internal fun clearTarjiTraces() = tarjiTraces.values.forEach { it.clear() }

    internal fun clearTarjiTraces(surahId: Int, ayah: Int) {
        val prefix = surahId * 1_000_000L + ayah * 1_000L
        tarjiTraces.filterKeys { it in prefix until prefix + 1_000L }.values.forEach { it.clear() }
    }

    /** The word last lit by the voice, for the Ink Lab's readout. Main thread. */
    internal var litWord: SaidWord? = null

    /** Whether the Arabic needs the verse's pauses: the silence gate, joins judged by voice, or the rewind wash. */
    val readsPauses: Boolean
        get() = tuning.silenceGate || (tuning.tajweedPacing && tuning.holdConnect && tuning.waslByVoice) || tuning.rewindPulse

    /**
     * Whether the reciter stopped before the word of [verse] timed from
     * [boundaryMs], after [prevArabic] (EnglishPauses' pinned pauses,
     * [com.beautifulquran.domain.WaslByVoice]). False while unknown.
     */
    fun stoppedBefore(verse: com.beautifulquran.data.model.Ayah, prevArabic: String, boundaryMs: Long, reciterId: Int?): Boolean {
        if (!tuning.waslByVoice) return false
        val pinned = EnglishPauses.pinned.value ?: return false
        if (pinned.surahId != verse.surahId || pinned.ayah != verse.number ||
            (reciterId != null && pinned.reciterId != reciterId)) return false
        return WaslByVoice.stopped(boundaryMs, pinned.ahead, WaslByVoice.marksStop(prevArabic))
    }

    /**
     * [prevArabic], or null if [pauses] show the reciter stopping before the
     * word timed from [boundaryMs]: a word started afresh has no wasl entry.
     */
    internal fun heardPrev(prevArabic: String?, boundaryMs: Long?,
                           pauses: List<com.beautifulquran.domain.AudibleSilence>): String? =
        prevArabic?.takeUnless {
            tuning.waslByVoice && boundaryMs != null &&
                WaslByVoice.stopped(boundaryMs, pauses, WaslByVoice.marksStop(it))
        }

    /** [connection] across a verse end: from the closing word the reciter joined on, to [verse]'s first. */
    internal fun verseConnection(arrival: VerseArrival, verse: com.beautifulquran.data.model.Ayah): TajweedPacing.Connection? {
        val from = arrival.word.runsOnFrom ?: return null
        return connection(from, verse.words.firstOrNull()?.arabic ?: return null)
    }

    /** How a verse's last word [from] runs [into] the next verse's first over [join]: only a sound tajweed
     * holds between the two is the next letter's, so only then is it timed ([RunsOn.metMs]). */
    internal fun runsOn(from: String, into: String?, join: com.beautifulquran.domain.VerseJoins.Join?): RunsOn =
        RunsOn(from, join?.metMs?.takeIf { into != null && connection(from, into) != null })

    /** Shipped tarjīʿ rate ceiling (Hz) — see [Tuning.glintResonanceMaxHz]. */
    const val GLINT_RESONANCE_MAX_HZ = 10f
}

/** This state's ink at the live tuning ([InkPolicy.inkAlpha]). */
fun InkPolicy.State.inkAlpha(): Float = InkEngine.inkAlpha(this)

/** This lead's progress at the live easing ([InkPolicy.leadAt]). */
fun InkPolicy.ShortWordLead.at(u: Float): Float = InkEngine.leadAt(this, u)

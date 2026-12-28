package com.beautifulquran.ui.reader

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.BasmalahWash
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.ui.theme.ContextualGuideStyle
import com.beautifulquran.ui.theme.ContextualGuideTuning
import com.beautifulquran.ui.theme.inkSmootherstep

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
 * The word-policy core is deliberately pure — no Compose types in any
 * decision function — so it unit-tests on the JVM the same way
 * [com.beautifulquran.domain.HighlightEngine] and
 * [com.beautifulquran.ui.reader.focus.FocusEngine] do. The one Compose
 * dependency is [tuning] being snapshot-backed, so the developer-mode Ink Lab
 * can retune the feel live and every open animation picks the change up.
 *
 * What stays out (see the non-goals in docs/INK_ENGINE.md): scroll focus
 * (FocusEngine), timing lookup (HighlightEngine), Arabic shaping and draw
 * primitives (ui/theme/Fade.kt), and layout (the reader composables).
 */
object InkEngine {

    /** Shared duration for playback chrome and the surrounding verse ink. */
    const val CHROME_RECEDE_MS = 520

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
        ;

        /**
         * Apple-Music-lyrics treatment: the letters themselves carry the
         * highlight. Upcoming words rest faint on the page; the word being
         * recited breathes in to full ink; words already recited hold that
         * full strength.
         */
        fun inkAlpha(): Float = if (this == Upcoming) tuning.upcomingAlpha else 1f
    }

    /** Everything a renderer needs to draw one word's ink. */
    data class Word(
        val state: State,
        /** Whether the word is wearing the orange repeat wash. */
        val repeat: Boolean,
    )

    /**
     * Every knob that shapes the highlight *feel*, gathered so polish is a
     * one-file affair. Defaults are the shipped values; the developer-mode
     * Ink Lab mutates [tuning] to audition changes live. Lab edits persist
     * across process restarts via [InkLabStore] until Reset (see
     * docs/INK_ENGINE.md); **Copy values** still produces a paste-ready
     * constructor for promoting a feel into these shipped defaults.
     */
    data class Tuning(
        /** Resting ink of an upcoming / recessed word. */
        val upcomingAlpha: Float = 0.2661f,
        /** State tween between resting inks (Active snaps — see
         *  ReaderComponents.animatedInkAlpha for why). */
        val inkFadeMs: Int = CHROME_RECEDE_MS,
        /** Fade of the ﴿N﴾ ayah mark up to full when its verse gains focus. */
        val ayahMarkFadeMs: Int = CHROME_RECEDE_MS,
        /** Softening when a verse recesses or returns (Arabic-only paper cover).
         *  Matched to [inkFadeMs] so every reading mode moves at the same pace. */
        val recessMs: Int = CHROME_RECEDE_MS,
        /** Letter-sweep duration clamps around the reciter's actual dwell. */
        val minSweepMs: Int = 260,
        val maxSweepMs: Int = 8_000,
        /** Shortest wall time the gloss under a word takes to fade in ([glossMinWordMs]). */
        val glossFadeMinMs: Int = 1_000,
        /** Power on the gloss fade's time before its smoothstep ([glossFade]): 1 even, higher holds the opening back. */
        val glossEaseIn: Float = 1f,
        /**
         * Tempo floor for short Arabic words, in voiced letters: a word's wash
         * runs at least this many of its own letters' worth of the reciter's
         * time ([tempoSweepMs]). 0 turns it off. See docs/INK_ENGINE.md.
         */
        val tempoSweepLetters: Float = 3f,
        /** Repeat sweep fallback when no live active-word timing exists. */
        val repeatSweepMs: Int = 450,
        /** Dissolve of the orange wash once the repeat chain releases. */
        val repeatFadeOutMs: Int = 1_800,
        /** Peak strength of the orange repeat overlay (and search-hit flash).
         *  Multiplies [com.beautifulquran.ui.theme.QuranAccents.repeatInk]
         *  so the hue stays theme-owned while visibility is live-tunable. */
        val repeatInkAlpha: Float = 1f,
        /**
         * Experiment: in the silence before a reciter goes back several words
         * to repeat them, one soft edge washes backwards over the read words,
         * newest first, reaching the word the voice returns to as it does
         * ([com.beautifulquran.domain.RepeatRewind]).
         */
        val rewindPulse: Boolean = true,
        /**
         * Width of the rewind's edge relative to the word. Sharper than
         * [washFeather] (1.8, a whole-word breath): at that width every word
         * dimmed nearly evenly and the backward motion could not be seen.
         */
        val rewindFeather: Float = 0.6f,
        /** A jump back of at least this many words gets a rewind. */
        val rewindMinWords: Int = 1,
        /**
         * The rewind's edge reaches the target this long after the voice
         * returns (at most half the target's voiced span). 0: as it returns;
         * landing later puts the edge under the orange's fresh coat.
         */
        val rewindLandMs: Int = 0,
        /** Where in the rewind its breath draws hardest ([com.beautifulquran.domain.RepeatRewind.ease]). */
        val rewindEaseIn: Float = 0.35f,
        /** Dissolve of the white-gold first-gloss glint (see [glinting]) back
         *  to plain recited ink once the voice moves on to the next word. */
        val glintFadeMs: Int = 1_000,
        /** Tint strength plus the glyph-outline halo around Nightfall's glint.
         *  Must read over parchment base ink mid-wash and through long holds —
         *  the old 0.62/0.49 pair was nearly invisible gold-on-parchment. */
        val glintTintAlpha: Float = 0.88f,
        val glintGlowAlpha: Float = 0.4514f,
        /** Halo blur radius in dp, the same in every reading mode. */
        val glintGlowRadius: Float = 5f,
        /**
         * The rest of the glow, as a light's falloff rather than one outline:
         * a tight bloom hugging the glyphs and a wide, faint, slightly warm
         * veil, either side of the halo above ([GLINT_BLOOM_RADIUS],
         * [GLINT_VEIL_RADIUS] of its blur). Together the three fall away
         * from the ink roughly as glare does — steeply, then a long thin tail.
         */
        val glintBloomAlpha: Float = 0.75f,
        val glintVeilAlpha: Float = 0.6f,
        val glintVeilWarmth: Float = 0.5195f,
        /** Glint sheen: 0 = off, 1 = shipped. Above 1 it only scales how far
         * the tarjīʿ light swings, at half weight (`glintSwingScale`) — the
         * resting glow is already where it should be. */
        val glintBrightness: Float = 1f,
        /** How much brighter the glyphs' light gets on a vocal crest (fraction
         * of luminance). `GLINT_REST_LIGHT` is the headroom it rises into. */
        val tarjiLightRise: Float = 0.3f,
        /** Resting light of the glyphs as a fraction of the glint colour: the
         * headroom a crest rises into (`glintLetterLight`). */
        val glintRestLight: Float = 0.8858f,
        /** How much dimmer it gets in a trough — less than the rise: the light
         * should seem to lift with the voice, not to drop out between pulses. */
        val tarjiLightFall: Float = 0.1101f,
        /** Smoothing of the light's motion (ms); its lag is read ahead and cancelled.
         * Tuned by eye on a Pixel with the swing above: a long smoothing takes a
         * 6 Hz pulse down to about a fifth, so the large rise reads as a soft swell. */
        val tarjiLightSmoothMs: Float = 139f,
        /** How many times further the glow's light swings than the glyphs'. */
        val tarjiGlowGain: Float = 8.6696f,
        /** Width of the ink feather relative to the word (see
         *  ui/theme/Fade.kt: the wash reads as a whole-word breath). */
        val washFeather: Float = 1.8f,
        /** Control points of the sweep easing: a steady glide, softened only
         *  at the very ends so it never snaps into or out of motion. */
        val sweepEaseX1: Float = 0.55f,
        val sweepEaseY1: Float = 0.0f,
        val sweepEaseX2: Float = 0.75f,
        val sweepEaseY2: Float = 0.90f,
        /** Letter-level tajweed pacing of the active word's sweep — the ink
         *  dwells on held letters (madd, ghunnah) instead of sweeping at a
         *  constant rate. On by default; still auditionable via the Ink Lab.
         *  See docs/TAJWEED_PACING.md. */
        val tajweedPacing: Boolean = true,
        /** How much of the reciter's tajweed tempo English ink follows: 0 is
         *  a steady pace, 1 the full Arabic letter map (which parks on a madd).
         *  See [TajweedPacing.Curve.tempo]. */
        val englishTajweedTempo: Float = 0.6f,
        /** Gaussian σ (ms) blending English ink's speed across word boundaries
         *  and tempo kinks — see [EnglishSmoothTrack]. 0 reads the exact clock. */
        val englishSmoothMs: Float = 140f,
        /** English ink eases to rest before a stop and from rest after it over
         *  this long, leaving half of it ahead of the voice's return. */
        val englishEaseMs: Float = 260f,
        /** How far English ink runs ahead of the voice (media ms), in English
         *  reading. A reader takes in the meaning as the word is heard; ink that
         *  only finishes as the Arabic word ends reads as behind. */
        val englishLeadMs: Float = 200f,
        /** How long a verse's first word takes to ink (ms), when the reciter
         *  gives it that long. It has no word before it to lead in from, and
         *  the highlight lead would run through it in half its time. */
        val openingFadeMs: Float = 400f,
        /** Re-time each English Mushaf verse so its light bridges the stalls
         *  between words ([EnglishConductor]). Off reads the plan as is. */
        val englishConductor: Boolean = true,
        /** How far the conductor's inertia may carry English light from the plan
         *  ([ENGLISH_CONDUCTOR_INERTIA_MS]); 0 lets its pace change at once. */
        val englishInertiaMs: Float = ENGLISH_CONDUCTOR_INERTIA_MS,
        /** Feather of a paced word. Slightly sharper than [washFeather] so
         *  holds read clearly while the edge stays soft (see
         *  docs/TAJWEED_PACING.md). */
        val pacedFeather: Float = 1.1092f,
        /** Which moments earn a hold — see [TajweedPacing.Hold]. */
        val holdMadd: Boolean = true,
        val holdGhunnah: Boolean = true,
        val holdWaqf: Boolean = true,
        /** Cross-word idghām (nūn/tanwīn + يرملون): hold the next word's
         *  opening letter. See [TajweedPacing.Hold.connect]. */
        val holdConnect: Boolean = true,
        /**
         * Silence is not part of a word: the Arabic ink stands still through
         * the reciter's audible pauses (read from the verse's audio) and a
         * word starts washing when its sound starts. See [com.beautifulquran.domain.VoiceGate].
         */
        val silenceGate: Boolean = true,
        /**
         * A written nūn/tanwīn join blooms only if the reciter joined: a
         * silence across the junction (read from the verse's audio) means
         * they stopped there. See [com.beautifulquran.domain.WaslByVoice].
         */
        val waslByVoice: Boolean = true,
        /**
         * A verse's closing word is paced by how long the reciter holds it: its
         * run-up at the verse's own beat, the rest of their voice on the letter
         * the stop lengthens ([TajweedPacing.Voice]). Off gives the closing
         * letter the fixed [waqfShare] of the word.
         */
        val waqfByVoice: Boolean = true,
        /**
         * Wasl next-letter bloom speed ceiling (ms). Short donors (مَن، مِن)
         * stretch their carry-in window toward this wall-clock so the next
         * opening fades instead of racing; if the donor is still too short,
         * the unfinished edge continues after handoff. See
         * [docs/TAJWEED_PACING.md] Short wasl donors.
         */
        val waslPrefixMs: Int = 120,
        /**
         * Maximum wasl bloom clock laid down before the connected word becomes
         * active. Lower leaves more of its opening wash visible after handoff.
         */
        val waslHandoff: Float = TajweedPacing.DEFAULT_WASL_HANDOFF,
        /** Ceiling on ordinary-letter speed while a hold is bought, as a
         *  multiple of the plain sweep rate. Word timings are contiguous, so
         *  hold length and this cap are the same dial; 1 means ordinary
         *  letters are never hurried and only [holdWaqf] can hold. */
        val cruiseCap: Float = 1.4185f,
        /** Share of a verse-closing word spent sustaining its final letter
         *  when the word is long enough (see [waqfLengthScale]); only where
         *  [waqfByVoice] is off or cannot hear, and in the basmalah preface. */
        val waqfShare: Float = 0.5932f,
        /** How strongly shorter closers reduce effective [waqfShare] — see
         *  [TajweedPacing.Hold.waqfLengthScale]. */
        val waqfLengthScale: Float = 1f,
        /** How far the wash still creeps while holding, so it breathes. */
        val holdCreep: Float = 0.3f,
        /**
         * Tarjīʿ turns the wet-ink glimmer on and off with the reciter's
         * measured reverberation. Off: still gold, no voice-driven pulse.
         * See [glintResonance].
         */
        val glintResonance: Boolean = true,
        /**
         * How hard tarjīʿ troughs extinguish the glimmer's layer. 0 = no
         * pulse (identity); 1 = full on/off with the voice; shipped
         * [GLINT_RESONANCE_DEPTH]. Auditionable in the Tajweed Ink Lab tab.
         */
        val glintResonanceDepth: Float = GLINT_RESONANCE_DEPTH,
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
        val tarjiEarDelayMs: Float = 0f,
        /**
         * Paper ink (docs/PAPER_INK.md): on Paper, Android 13+, every reader
         * surface draws words through the swelling-channel ink shader. Off
         * keeps the paper-cover wash.
         */
        val paperInk: Boolean = true,
        /** Wet stroke-weight gain (study "Ink pooling"). */
        val paperInkPooling: Float = 0.28f,
        val paperInkReflection: Float = 0.5f,
        /** Fade-in ahead of the wet edge: 0.5 is one letter, 1 is two. */
        val paperInkLeadFade: Float = 0.5f,
        /** Flowing ink (quicker, cleaner swell) instead of Inside out. */
        val paperInkFlowing: Boolean = false,
        /** The paper's fibres shape the wet contact line (the plain paper tooth when off). */
        val paperInkFibreFringe: Boolean = true,
    )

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
            // The detector lives in the playback layer; push every Tarjīʿ knob.
            pushTarjiTuning(value)
            persistLab()
        }

    /** Mirror [Tuning] detector knobs into [com.beautifulquran.playback.VoiceEnergy]. */
    private fun pushTarjiTuning(t: Tuning) {
        val ve = com.beautifulquran.playback.VoiceEnergy
        ve.maxTremoloHz = t.glintResonanceMaxHz
        ve.minTremoloHz = t.tarjiMinHz
        ve.holdMinMs = t.tarjiHoldMinMs
        ve.minTremoloDepth = t.tarjiMinDepth
        ve.minPeriodicity = t.tarjiMinPeriodicity
        ve.minVolume = t.tarjiMinVolume
        ve.maxPitchDrift = t.tarjiPitchDrift
        ve.attackMs = t.tarjiAttackMs
        ve.releaseMs = t.tarjiReleaseMs
        ve.earDelayMs = t.tarjiEarDelayMs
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
     * is the app owner's, set in the Ink Lab on the phone (2026-12-25) for every
     * reciter and route.
     */
    const val DEFAULT_HIGHLIGHT_LEAD_MS = 240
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
            pushTarjiTuning(tuningState)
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
            pushTarjiTuning(tuningState)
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

    /**
     * The ink state of the word at [position].
     *
     * [activeWord] is non-null **only for the ayah that owns the reciting
     * word** (the caller passes it filtered by `it.ayah == this ayah`), and it
     * tracks the true audio position. [isActiveAyah] is the *fade-led* focus
     * bit, which flips to the next ayah [fadeLeadMs] before the audio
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
     * [highlightLeadMs] already starts word ink early; that lead is spent on
     * a longer soft reveal rather than idle full-ink before the voice arrives.
     */
    fun minSweepFloorMs(): Int =
        (tuning.minSweepMs + highlightLeadMs.coerceAtLeast(0))
            .coerceIn(1, tuning.maxSweepMs)

    /**
     * How long the active word's letter sweep should run: the time the
     * word stays lit (karaoke hold until the next word), corrected for
     * playback speed, floored at [minSweepFloorMs] so short holds (and
     * first-word timing quirks with near-zero remaining Active time) still
     * get a visible wash. The renderers finish an incomplete wash after
     * handoff rather than snapping to full ink — so scaling past the lit
     * lifetime no longer flickers Arabic-only paper cover. Long holds are
     * capped by [Tuning.maxSweepMs]. Null when nothing is lit.
     */
    /**
     * [sweepMs] stretched so a short Arabic word's letters bloom at the
     * reciter's pace instead of the word's.
     *
     * Each letter blooms over a fixed share of its word's sweep (the feather),
     * so a two-letter word like إِذۡ (3:8, ~500 ms) inked each letter in ~300 ms
     * while its six-letter neighbour هَدَيۡتَنَا took ~740 ms — at the same
     * per-letter speech rate. The sweep is floored at
     * [Tuning.tempoSweepLetters] × (its own duration ÷ voiced letters), at most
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
        val letters = tuning.tempoSweepLetters
        if (paced || arabic == null || letters <= 0f) return base
        val voiced = TajweedPacing.voicedLetters(arabic)
        if (voiced <= 0 || voiced >= letters) return base
        val stretch = (letters / voiced).coerceAtMost(MAX_TEMPO_STRETCH)
        return maxOf(base, (base * stretch).toInt()).coerceAtMost(maxOf(base, tuning.maxSweepMs))
    }

    /** One-letter words would otherwise trail for three letters' time. */
    const val MAX_TEMPO_STRETCH = 2f

    /**
     * How a short next word borrows its extra bloom time from the end of the
     * active word, instead of trailing past its own end (out of sync with the
     * voice): the active word's wash finishes [borrowMs] early and the short
     * word starts washing then, on its own eased curve, so by the handoff it
     * has reached [reach] and it finishes when the reciter does.
     *
     * [share] is [borrowMs] over the short word's whole visual sweep.
     */
    data class ShortWordLead(val borrowMs: Int, val share: Float, val reach: Float) {
        /** Lead-in progress of the short word at [u] (0..1 across the borrowed tail). */
        fun at(u: Float): Float = sweepEasing.transform(u.coerceIn(0f, 1f) * share)
    }

    /**
     * The gloss (English and transliteration under a word) fades on its own
     * clock: [glossFade] across the word's voiced time, a short-word lead
     * included, and never in less than [Tuning.glossFadeMinMs] of wall time.
     * This is the wall time the word's own part of that fade must at least
     * take, or 0 with no timing: [sweepWallMs] is the active word's wash,
     * [leadShare] the share of the whole fade a lead ran before it
     * ([ShortWordLead.share]).
     */
    fun glossMinWordMs(sweepWallMs: Int?, leadShare: Float): Int {
        if (sweepWallMs == null || sweepWallMs <= 0) return 0
        val share = leadShare.coerceIn(0f, 0.9f)
        val leadWallMs = sweepWallMs * share / (1f - share)
        return kotlin.math.round(tuning.glossFadeMinMs - leadWallMs).toInt().coerceAtLeast(0)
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
        val feather = if (paced) pacedFeather() else tuning.washFeather
        val drawn = UNSEEN_TOE * feather / (1f + feather)
        if (paced) return drawn
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (sweepEasing.transform(mid) < drawn) lo = mid else hi = mid
        }
        return lo
    }

    /** At this depth into its smootherstep edge, a letter shows under a tenth of its ink. */
    private const val UNSEEN_TOE = 0.23f

    /**
     * The gloss fade's shape, 0..1 → 0..1: smoothstep of time raised to
     * [Tuning.glossEaseIn]. At the shipped 1 it starts gently and settles
     * gently with a peak slope of 1.5, where [sweepEasing] — right for a moving
     * edge — holds back for a third of the word and then surges (peak 1.7,
     * squeezed later still by a lead's restart). Faded as one block, that surge
     * read as the English snapping dark. Higher powers hold the opening back
     * longer and steepen the rest. The renderer spends this in perceived ink,
     * not opacity (`glossFadeAlpha`).
     */
    fun glossFade(u: Float): Float {
        val p = tuning.glossEaseIn
        val t = u.coerceIn(0f, 1f).let { if (p == 1f) it else Math.pow(it.toDouble(), p.toDouble()).toFloat() }
        return t * t * (3f - 2f * t)
    }

    /** The active word gives up at most this share of its own sweep. */
    const val MAX_LEAD_SHARE = 0.35f
    /** Below this a lead-in is imperceptible; don't reshape anything. */
    const val MIN_LEAD_MS = 40

    /** The next word's sweep as [sweepMs] would give it, from [ActiveWord.nextDurationMs]. */
    fun nextSweepMs(activeWord: ActiveWord?, playbackSpeed: Float): Int? {
        val next = activeWord?.nextDurationMs ?: return null
        val raw = (next / playbackSpeed).toInt().coerceAtLeast(0)
        return raw.coerceIn(minSweepFloorMs(), tuning.maxSweepMs)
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
        return ShortWordLead(borrow, share, sweepEasing.transform(share))
    }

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

    /** Whether [arabic] would be tajweed-paced as the active word (gate only). */
    fun paces(arabic: String, isAyahFinal: Boolean, prevArabic: String?): Boolean =
        letterPacing(arabic, 1f, isAyahFinal, prevArabic) != null

    fun sweepMs(activeWord: ActiveWord?, playbackSpeed: Float): Int? {
        val word = activeWord ?: return null
        val raw = (word.durationMs / playbackSpeed).toInt().coerceAtLeast(0)
        val floor = minSweepFloorMs()
        if (raw <= 0) return floor
        // The cap is for a word left waiting on a stretch of dead time. A
        // verse's last word paced by the voice is only as long as it is held.
        val heldToTheEnd = tuning.waqfByVoice && word.nextWordPosition == null
        return if (heldToTheEnd) maxOf(raw, floor) else raw.coerceIn(floor, tuning.maxSweepMs)
    }

    /** Wall-clock dwell of the currently spoken repeat occurrence. Unlike
     * [sweepMs], this deliberately has no visual minimum: stretching every
     * short orange wash lets the rendered chain fall behind the voice. */
    fun repeatDwellMs(activeWord: ActiveWord?, playbackSpeed: Float): Int? {
        val word = activeWord ?: return null
        return (word.durationMs / playbackSpeed).toInt().takeIf { it > 0 }
    }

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
     * closing word ([Tuning.waqfByVoice]).
     */
    fun pacing(
        arabic: String,
        activeWord: ActiveWord,
        isAyahFinal: Boolean,
        prevArabic: String? = null,
        voice: TajweedPacing.Voice? = null,
    ): TajweedPacing.Curve? =
        letterPacing(arabic, spokenFraction(activeWord), isAyahFinal, prevArabic,
            voice.takeIf { tuning.waqfByVoice })?.forWash(tuning.pacedFeather)

    /** One spoken Arabic word's tempo across exactly its own voiced span, for the English leaf's clock. */
    fun englishSegmentTempo(arabic: String, isAyahFinal: Boolean, prevArabic: String? = null): TajweedPacing.Curve? {
        val strength = tuning.englishTajweedTempo
        if (strength <= 0f) return null
        return letterPacing(arabic, 1f, isAyahFinal, prevArabic)?.tempo(strength, 1f)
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
    ): TajweedPacing.Curve? {
        val t = tuning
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
        )
    }

    private var detectorMode by mutableStateOf(com.beautifulquran.playback.TarjiDetectorMode.DEFAULT)
    /** Developer comparison only; never persisted in reciter profiles or exports. */
    var tarjiDetectorMode: com.beautifulquran.playback.TarjiDetectorMode
        get() = detectorMode
        set(value) {
            if (value == detectorMode) return
            detectorMode = value
            com.beautifulquran.playback.VoiceEnergy.setDetectorMode(value)
            clearTarjiTraces()
        }

    /**
     * Ink Lab only: mark every word that may pulse — the ones whose own
     * letters carry a long madd, a ghunnah or the verse's closing hold
     * ([tarjiEligible]) — with a sparkline of the pulse it will be given,
     * worked out from the verse's audio before it plays. Session-only, like
     * the test pulse.
     */
    var tarjiMarkCandidates by mutableStateOf(false)

    /** Which word has shown which tarjīʿ event: one event lights one word. Main thread. */
    internal val tarjiEventLedger = TarjiEventLedger()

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

    /**
     * What the reader's light last did for the active word, for the Ink Lab's
     * readout: whether the word may pulse at all, whether the detector's event
     * was admitted, and the light it asked for. Written by the frame loop.
     */
    object TarjiProbe {
        @Volatile var wordStartMs = -1L
        @Volatile var eligible = false
        @Volatile var admitted = false
        @Volatile var gain = 0f
        @Volatile var glow = 0f
    }

    /** Acoustic hold eligibility is independent of visual wash pacing and its lab toggles. */
    fun tarjiEligible(arabic: String, isAyahFinal: Boolean): Boolean =
        TajweedPacing.curve(
            arabic = arabic,
            hold = TajweedPacing.Hold(isAyahFinal = isAyahFinal),
        )?.hasStrongHold == true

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
        return com.beautifulquran.domain.WaslByVoice.stopped(boundaryMs, pinned.ahead, EnglishPauses.marksStop(prevArabic))
    }

    /**
     * [prevArabic], or null if [pauses] show the reciter stopping before the
     * word timed from [boundaryMs]: a word started afresh has no wasl entry.
     */
    internal fun heardPrev(prevArabic: String?, boundaryMs: Long?,
                           pauses: List<com.beautifulquran.domain.AudibleSilence>): String? =
        prevArabic?.takeUnless {
            tuning.waslByVoice && boundaryMs != null &&
                com.beautifulquran.domain.WaslByVoice.stopped(boundaryMs, pauses, EnglishPauses.marksStop(it))
        }

    /** Cross-word prefix bloom for a nūn/tanwīn connection, when enabled. */
    fun connection(prevArabic: String, arabic: String): TajweedPacing.Connection? {
        val t = tuning
        if (!t.tajweedPacing || !t.holdConnect) return null
        return TajweedPacing.connection(prevArabic, arabic)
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

    /**
     * How long the next verse's first letter takes to bloom over the held sound
     * it is met on ([ActiveWord.meetingMs]): the length of a two-count ghunnah.
     * Its ink then stands until the voice opens the letter in the next file.
     */
    const val MEETING_BLOOM_MS = 480

    /**
     * Soft edge of that letter's own ink, in word widths. The wash's edge
     * ([Tuning.washFeather]) is nearly two words wide: over a whole word it is a
     * breath, but a first letter it stops at is left a third inked (0.30 to 0.40
     * of 19:6's yāʾ, on screen), which is no answer to a letter held a second.
     */
    const val HELD_LETTER_FEATHER = 0.2f

    /** Wash progress at which a first letter of [prefixFraction] is wholly inked, with [HELD_LETTER_FEATHER] ahead of it. */
    fun heldLetterProgress(prefixFraction: Float): Float =
        ((prefixFraction + HELD_LETTER_FEATHER) / (1f + HELD_LETTER_FEATHER)).coerceIn(0f, 1f)

    /** A shorter meeting is drawn as any junction's tail is ([Tuning.waslPrefixMs]). */
    const val MIN_MEETING_MS = 220L

    /**
     * Feather width for a tajweed-paced wash. Paced words keep the whole-word
     * breath by default: the hold reads as the bloom *stopping*, so sharpening
     * the edge is no longer the only way to see it — and sharpening is what
     * cost the reveal its ethereal quality when pacing first shipped.
     */
    fun pacedFeather(): Float = tuning.pacedFeather

    /**
     * Whether the word should wear the fresh-ink glint: the subtle white-gold
     * sheen a genuinely new word carries while its ink is still wet, dissolving
     * back to plain recited ink over [Tuning.glintFadeMs] once the voice moves
     * on. Themes opt in via a non-null `QuranAccents.glintInk` (Nightfall and
     * Royal Green); this predicate is the *word* half of the gate.
     *
     * [wetInk] is the voice's half. A pause does not move the highlight, so
     * the word that was being recited stays Active for as long as the reader
     * leaves it paused — and a sheen that means "this ink was laid a moment
     * ago" was still standing at full strength minutes later, reading as a
     * gold word among cream ones. Ink dries when the pen stops: false here
     * lets [Tuning.glintFadeMs] carry the sheen away, and pressing play wets
     * the same word again.
     *
     * Every Active entry glints, including a replay: the wash always restarts
     * on Active entry — Recited → Active when the listener taps a word again,
     * seeks backward, or a loop restarts — because skipping it made replayed
     * words look inert (full ink already, no motion). Sampling jitter that
     * used to need suppressing here is filtered upstream by
     * [com.beautifulquran.domain.HighlightClock].
     */
    fun glinting(state: State, wetInk: Boolean = true): Boolean =
        wetInk && state == State.Active

    /**
     * Draw values for the tarjīʿ pulse on the wet-ink glint. Detected on the
     * tapped PCM by [com.beautifulquran.playback.VoiceEnergy].
     *
     * The wet glint rides the wash for the whole Active word. Tarjīʿ moves
     * its brightness with the voice: [light] is what the voice asks this
     * instant and [glow] is the light's smooth answer, painted by
     * `glintLightLevel` and its glow layers. Idle is always [Idle] — no tell
     * before the voice reverberates.
     *
     * @param peak 0..1 how hard the pulse is cresting, scaled by the detector's
     * gain (0 = no detection / trough).
     * @param light signed −1..1 around the ordinary sheen (0): +1 a full
     * vocal crest, −1 a full trough.
     * @param glow [light] smoothed (see `GlintLight`); set by the frame loop,
     * zero in a bare mapping.
     */
    data class GlintResonance(
        val peak: Float,
        val light: Float = 0f,
        val glow: Float = 0f,
    ) {
        companion object {
            val Idle = GlintResonance(peak = 0f)
        }
    }

    /**
     * Maps the detected tarjīʿ signal into [GlintResonance] for the glint
     * paint path. The signed envelope is load-bearing: a positive value is a
     * vocal swell and a negative value is a vocal trough. Brightness follows
     * that one cycle directly; taking `abs` would double the visual rate and
     * flash on the quiet trough as well as the loud crest. Pure and unit-tested.
     *
     * @param holding true while a reverberant hold is detected on an eligible
     * word (see the glint layer in ReaderComponents)
     * @param tremolo synced tarjīʿ band signal −1..1 (0 = nothing detected)
     * @param tremoloGain 0..1 attack/release ramp of the detected signal
     */
    fun glintResonance(
        holding: Boolean,
        tremolo: Float = 0f,
        tremoloGain: Float = 0f,
        depth: Float = tuning.glintResonanceDepth,
        enabled: Boolean = tuning.glintResonance,
    ): GlintResonance {
        if (!holding || !enabled || depth <= 0f) return GlintResonance.Idle
        val g = tremoloGain.coerceIn(0f, 1f)
        if (g <= 0f) return GlintResonance.Idle
        // The light follows the voice's own curve. No sharpening into beats:
        // that is what made the pulse a flicker instead of a swell. A soft
        // knee, not a clamp, keeps an over-range crest from flattening.
        val raw = tremolo.coerceIn(-1.5f, 1.5f)
        val swing = (1.4142f * raw / kotlin.math.sqrt(1f + raw * raw)).coerceIn(-1f, 1f)
        val crest = inkSmootherstep(swing.coerceAtLeast(0f))
        val d = depth.coerceIn(0f, 1f)
        // The detector's gain is a one-second swell; the light is fully the
        // voice's a quarter of the way into it and leaves the same way.
        val presence = (g * GLINT_RESONANCE_PRESENCE).coerceAtMost(1f) * d
        return GlintResonance(peak = g * crest * d, light = presence * swing)
    }

    /** Scale tint and halo together, preserving the measured pulse and its troughs. */
    fun glintColorAlpha(base: Float, peak: Float, brightness: Float = tuning.glintBrightness): Float =
        (base * (1f + GLINT_RESONANCE_PEAK_BOOST * peak.coerceIn(0f, 1f)) *
            brightness.coerceIn(0f, 2f)).coerceIn(0f, 1f)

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

    /** Bloom and veil blur, as multiples of the halo's ([Tuning.glintGlowRadius]). */
    const val GLINT_BLOOM_RADIUS = 0.28f
    const val GLINT_VEIL_RADIUS = 4.5f

    /** Resting strength of a glint layer: brightness can turn it off, never up. */
    fun glintRestAlpha(base: Float, brightness: Float = tuning.glintBrightness): Float =
        (base * brightness.coerceIn(0f, 1f)).coerceIn(0f, 1f)

    /**
     * Extra tint/halo strength at a full tarjīʿ peak, as a fraction of the
     * shipped glint alphas. Peaks must clearly outshine the always-on wet
     * sheen or the pulse is invisible on parchment.
     */
    const val GLINT_RESONANCE_PEAK_BOOST = 1.15f

    /** Shipped tarjīʿ rate ceiling (Hz) — see [Tuning.glintResonanceMaxHz]. */
    const val GLINT_RESONANCE_MAX_HZ = 10f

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
     * Feather of the calligraphy wash — the Ink Lab's [Tuning.washFeather],
     * capped by what this four-word-wide artwork can carry without inking the
     * closing word before the reciter reaches it ([BasmalahWash.MAX_FEATHER]).
     * A verse word is one word wide, so it takes the uncapped value.
     */
    fun prefaceFeather(): Float = minOf(tuning.washFeather, BasmalahWash.MAX_FEATHER)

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
        minOf(tuning.washFeather, BasmalahWash.PLAIN_MAX_FEATHER)

    /**
     * Tajweed pacing for the preface words, or null when Ink Lab has pacing
     * off. The closer's dwell is over half the clip and lands on one glyph, so
     * the preface parks it on the madd the stop lengthens
     * ([TajweedPacing.Hold.maddAaridWaqf]) — the ي of "ar-raḥīīīm", not the م.
     */
    private fun prefaceHold(): TajweedPacing.Hold? {
        val t = tuning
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

    /** Fraction of the lead-in clip at which the SVG wash must be fully settled. */
    const val PREFACE_WASH_SETTLE_FRACTION = 0.88f
}

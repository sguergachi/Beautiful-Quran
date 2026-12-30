package com.beautifulquran.domain

import com.beautifulquran.ui.theme.GLINT_REST_LIGHT
import com.beautifulquran.ui.theme.lightink.LightInkTuning

/**
 * The numbers behind the ink's feel that [InkPolicy] reads or both apps' renderers
 * share, at their shipped values. What each one does is written on Android's
 * `InkEngine.Tuning`, which the Ink Lab edits live; a feel promoted from the lab
 * changes here, and both apps follow.
 */
interface InkKnobs {
    val upcomingAlpha: Float get() = 0.2661f
    val inkFadeMs: Int get() = InkPolicy.CHROME_RECEDE_MS
    val ayahMarkFadeMs: Int get() = InkPolicy.CHROME_RECEDE_MS
    val recessMs: Int get() = InkPolicy.CHROME_RECEDE_MS
    val minSweepMs: Int get() = 260
    val maxSweepMs: Int get() = 8_000
    val glossFadeMinMs: Int get() = 1_000
    val glossEaseIn: Float get() = 1f
    val tempoSweepLetters: Float get() = 3f
    val repeatSweepMs: Int get() = 450
    val repeatFadeOutMs: Int get() = 1_800
    val rewindPulse: Boolean get() = true
    val rewindFeather: Float get() = 0.6f
    val rewindMinWords: Int get() = 1
    val rewindLandMs: Int get() = 0
    val rewindEaseIn: Float get() = 0.35f
    val glintFadeMs: Int get() = 1_000
    val glintBrightness: Float get() = 1f
    val washFeather: Float get() = 1.8f
    val sweepEaseX1: Float get() = 0.55f
    val sweepEaseY1: Float get() = 0f
    val sweepEaseX2: Float get() = 0.75f
    val sweepEaseY2: Float get() = 0.9f
    val tajweedPacing: Boolean get() = true
    val englishTajweedTempo: Float get() = 0.6f
    val englishSmoothMs: Float get() = 140f
    val englishEaseMs: Float get() = 260f
    val englishLeadMs: Float get() = 200f
    val openingFadeMs: Float get() = 400f
    val englishConductor: Boolean get() = true
    val englishInertiaMs: Float get() = ENGLISH_CONDUCTOR_INERTIA_MS
    val pacedFeather: Float get() = 1.1092f
    val holdMadd: Boolean get() = true
    val holdGhunnah: Boolean get() = true
    val holdWaqf: Boolean get() = true
    val holdConnect: Boolean get() = true
    val silenceGate: Boolean get() = true
    val waslByVoice: Boolean get() = true
    val waqfByVoice: Boolean get() = true
    val waslPrefixMs: Int get() = 120
    val waslHandoff: Float get() = TajweedPacing.DEFAULT_WASL_HANDOFF
    val cruiseCap: Float get() = 1.4185f
    val waqfShare: Float get() = 0.5932f
    val waqfLengthScale: Float get() = 1f
    val holdCreep: Float get() = 0.3f
    val glintResonance: Boolean get() = true
    val glintResonanceDepth: Float get() = InkPolicy.GLINT_RESONANCE_DEPTH
    val repeatInkAlpha: Float get() = 1f
    val glintTintAlpha: Float get() = 0.88f
    val glintGlowAlpha: Float get() = 0.4514f
    val glintGlowRadius: Float get() = 5f
    val glintBloomAlpha: Float get() = 0.75f
    val glintVeilAlpha: Float get() = 0.6f
    val glintVeilWarmth: Float get() = 0.5195f
    val tarjiLightRise: Float get() = 0.3f
    val glintRestLight: Float get() = GLINT_REST_LIGHT
    val tarjiLightFall: Float get() = 0.1101f
    val tarjiLightSmoothMs: Float get() = 139f
    val tarjiGlowGain: Float get() = 8.6696f
    /** Additional wall-time trim on the voice's light (ms). */
    val tarjiEarDelayMs: Float get() = 0f
    val paperInkPooling: Float get() = 0.28f
    val paperInkReflection: Float get() = 0.5f
    val paperInkLeadFade: Float get() = 0.5f
    val paperInkFlowing: Boolean get() = false
    val paperInkFibreFringe: Boolean get() = true
    val lightInk: LightInkTuning get() = LightInkTuning()

    /** [lightInk] where it is drawn; null leaves the plain glimmer. */
    val activeLightInk: LightInkTuning? get() = lightInk

    /** The shipped values themselves. */
    companion object : InkKnobs
}

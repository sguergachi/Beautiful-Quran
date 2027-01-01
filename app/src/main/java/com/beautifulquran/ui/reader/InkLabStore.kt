package com.beautifulquran.ui.reader

import com.beautifulquran.ui.theme.lightink.LightInkTuning
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.beautifulquran.domain.TajweedPacing
import com.beautifulquran.playback.Tarji
import com.beautifulquran.ui.theme.ContextualGuideTuning
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * On-device store for developer-mode Ink Lab numbers — [InkEngine.Tuning]
 * plus the Highlight-tab sync knobs. Survives process death so multi-session
 * auditioning does not reset to shipped defaults. The Focus freeze stays
 * out of this store (session-only by design).
 *
 * One SharedPreferences key holding a JSON object. Missing fields on load
 * fall back to shipped defaults so new knobs pick up defaults after an
 * upgrade without wiping older saves.
 */
class InkLabStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Null when the user has never edited (or has Reset). */
    fun load(): InkLabSnapshot? {
        val raw = prefs.getString(KEY, null) ?: return null
        return InkLabSnapshot.decode(raw)
    }

    fun save(snapshot: InkLabSnapshot) {
        prefs.edit { putString(KEY, InkLabSnapshot.encode(snapshot)) }
    }

    fun clear() {
        prefs.edit { remove(KEY) }
    }

    private companion object {
        const val PREFS = "ink_lab"
        const val KEY = "snapshot"
    }
}


/**
 * The shipped ink tuning. Snapshot fields that mirror a [InkEngine.Tuning]
 * parameter take their default from it, so the Lab's "reset" and an old saved
 * snapshot missing a key can never drift from what the reader actually ships.
 */
private val TuningDefaults = InkEngine.Tuning()

/**
 * Wire format for [InkLabStore]. Field defaults match [InkEngine.Tuning] and
 * highlight-sync shipped constants so incomplete JSON still loads cleanly.
 */
@Serializable
data class InkLabSnapshot(
    val schema: Int = SCHEMA,
    val upcomingAlpha: Float = TuningDefaults.upcomingAlpha,
    val inkFadeMs: Int = TuningDefaults.inkFadeMs,
    val ayahMarkFadeMs: Int = TuningDefaults.ayahMarkFadeMs,
    val recessMs: Int = TuningDefaults.recessMs,
    val minSweepMs: Int = TuningDefaults.minSweepMs,
    val maxSweepMs: Int = TuningDefaults.maxSweepMs,
    val glossFadeMinMs: Int = TuningDefaults.glossFadeMinMs,
    val glossEaseIn: Float = TuningDefaults.glossEaseIn,
    val tempoSweepLetters: Float = TuningDefaults.tempoSweepLetters,
    val repeatSweepMs: Int = TuningDefaults.repeatSweepMs,
    val repeatFadeOutMs: Int = TuningDefaults.repeatFadeOutMs,
    val repeatInkAlpha: Float = TuningDefaults.repeatInkAlpha,
    val repeatInkSaturation: Float = TuningDefaults.repeatInkSaturation,
    val repeatInkBrightness: Float = TuningDefaults.repeatInkBrightness,
    val rewindPulse: Boolean = TuningDefaults.rewindPulse,
    val rewindFeather: Float = TuningDefaults.rewindFeather,
    val rewindMinWords: Int = TuningDefaults.rewindMinWords,
    val rewindLandMs: Int = TuningDefaults.rewindLandMs,
    val rewindEaseIn: Float = TuningDefaults.rewindEaseIn,
    val glintFadeMs: Int = TuningDefaults.glintFadeMs,
    val glintTintAlpha: Float = TuningDefaults.glintTintAlpha,
    val glintGlowAlpha: Float = TuningDefaults.glintGlowAlpha,
    val glintGlowRadius: Float = TuningDefaults.glintGlowRadius,
    val glintBrightness: Float = TuningDefaults.glintBrightness,
    val glintBloomAlpha: Float = TuningDefaults.glintBloomAlpha,
    val glintVeilAlpha: Float = TuningDefaults.glintVeilAlpha,
    val glintVeilWarmth: Float = TuningDefaults.glintVeilWarmth,
    val tarjiLightRise: Float = TuningDefaults.tarjiLightRise,
    val tarjiLightFall: Float = TuningDefaults.tarjiLightFall,
    val glintRestLight: Float = TuningDefaults.glintRestLight,
    val tarjiLightSmoothMs: Float = TuningDefaults.tarjiLightSmoothMs,
    val tarjiGlowGain: Float = TuningDefaults.tarjiGlowGain,
    val washFeather: Float = TuningDefaults.washFeather,
    val sweepEaseX1: Float = TuningDefaults.sweepEaseX1,
    val sweepEaseY1: Float = TuningDefaults.sweepEaseY1,
    val sweepEaseX2: Float = TuningDefaults.sweepEaseX2,
    val sweepEaseY2: Float = TuningDefaults.sweepEaseY2,
    val tajweedPacing: Boolean = TuningDefaults.tajweedPacing,
    val englishTajweedTempo: Float = TuningDefaults.englishTajweedTempo,
    val englishSmoothMs: Float = TuningDefaults.englishSmoothMs,
    val englishEaseMs: Float = TuningDefaults.englishEaseMs,
    val englishLeadMs: Float = TuningDefaults.englishLeadMs,
    val openingFadeMs: Float = TuningDefaults.openingFadeMs,
    val englishConductor: Boolean = TuningDefaults.englishConductor,
    val englishInertiaMs: Float = TuningDefaults.englishInertiaMs,
    val pacedFeather: Float = TuningDefaults.pacedFeather,
    val holdMadd: Boolean = TuningDefaults.holdMadd,
    val holdGhunnah: Boolean = TuningDefaults.holdGhunnah,
    val holdWaqf: Boolean = TuningDefaults.holdWaqf,
    val holdConnect: Boolean = TuningDefaults.holdConnect,
    val silenceGate: Boolean = TuningDefaults.silenceGate,
    val waslByVoice: Boolean = TuningDefaults.waslByVoice,
    val waqfByVoice: Boolean = TuningDefaults.waqfByVoice,
    val waslPrefixMs: Int = TuningDefaults.waslPrefixMs,
    val waslHandoff: Float = TuningDefaults.waslHandoff,
    val cruiseCap: Float = TuningDefaults.cruiseCap,
    val waqfShare: Float = TuningDefaults.waqfShare,
    val waqfLengthScale: Float = TuningDefaults.waqfLengthScale,
    val holdCreep: Float = TuningDefaults.holdCreep,
    val glintResonance: Boolean = TuningDefaults.glintResonance,
    val glintResonanceDepth: Float = TuningDefaults.glintResonanceDepth,
    val glintResonanceMaxHz: Float = TuningDefaults.glintResonanceMaxHz,
    val tarjiMinHz: Float = TuningDefaults.tarjiMinHz,
    val tarjiHoldMinMs: Float = TuningDefaults.tarjiHoldMinMs,
    val tarjiMinDepth: Float = TuningDefaults.tarjiMinDepth,
    val tarjiMinPeriodicity: Float = TuningDefaults.tarjiMinPeriodicity,
    val tarjiMinVolume: Float = TuningDefaults.tarjiMinVolume,
    val tarjiMinDrama: Float = TuningDefaults.tarjiMinDrama,
    val tarjiPitchDrift: Float = TuningDefaults.tarjiPitchDrift,
    val tarjiAttackMs: Float = TuningDefaults.tarjiAttackMs,
    val tarjiReleaseMs: Float = TuningDefaults.tarjiReleaseMs,
    val tarjiEarDelayMs: Float = TuningDefaults.tarjiEarDelayMs,
    val paperInk: Boolean = TuningDefaults.paperInk,
    val paperInkPooling: Float = TuningDefaults.paperInkPooling,
    val paperInkReflection: Float = TuningDefaults.paperInkReflection,
    val paperInkLeadFade: Float = TuningDefaults.paperInkLeadFade,
    val paperInkFlowing: Boolean = TuningDefaults.paperInkFlowing,
    val paperInkFibreFringe: Boolean = TuningDefaults.paperInkFibreFringe,
    /** Stored under the name it was first tuned by. */
    @SerialName("light") val lightInk: LightInkTuning = TuningDefaults.lightInk,
    val guideBodyEdge: Float = 0.5f,
    val guideFeatherWidth: Float = 0.2819f,
    val guideFadeSoftness: Float = 1.3329f,
    val guideBlurRadiusDp: Float = 24f,
    val guideBlurStrength: Float = 1f,
    val guideVellumGrain: Float = 0.0297f,
    val guideVerticalTaper: Float = 0.24f,
    val highlightLeadMs: Int = InkEngine.DEFAULT_HIGHLIGHT_LEAD_MS,
    val fadeLeadMs: Int = InkEngine.DEFAULT_FADE_LEAD_MS,
    val scrollLeadMs: Int = InkEngine.DEFAULT_SCROLL_LEAD_MS,
    /** Null means the untrimmed presentation clock; omitted on old saves → null. */
    val outputLatencyOverrideMs: Int? = null,
) {
    fun toTuning(): InkEngine.Tuning = InkEngine.Tuning(
        upcomingAlpha = upcomingAlpha,
        inkFadeMs = inkFadeMs,
        ayahMarkFadeMs = ayahMarkFadeMs,
        recessMs = recessMs,
        minSweepMs = minSweepMs,
        maxSweepMs = maxSweepMs,
        glossFadeMinMs = glossFadeMinMs,
        glossEaseIn = glossEaseIn,
        tempoSweepLetters = tempoSweepLetters,
        repeatSweepMs = repeatSweepMs,
        repeatFadeOutMs = repeatFadeOutMs,
        repeatInkAlpha = repeatInkAlpha,
        repeatInkSaturation = repeatInkSaturation,
        repeatInkBrightness = repeatInkBrightness,
        rewindPulse = rewindPulse,
        rewindFeather = rewindFeather,
        rewindMinWords = rewindMinWords,
        rewindLandMs = rewindLandMs,
        rewindEaseIn = rewindEaseIn,
        glintFadeMs = glintFadeMs,
        glintTintAlpha = glintTintAlpha,
        glintGlowAlpha = glintGlowAlpha,
        glintGlowRadius = glintGlowRadius,
        glintBrightness = glintBrightness,
        glintBloomAlpha = glintBloomAlpha,
        glintVeilAlpha = glintVeilAlpha,
        glintVeilWarmth = glintVeilWarmth,
        tarjiLightRise = tarjiLightRise,
        glintRestLight = glintRestLight,
        tarjiLightFall = tarjiLightFall,
        tarjiLightSmoothMs = tarjiLightSmoothMs,
        tarjiGlowGain = tarjiGlowGain,
        washFeather = washFeather,
        sweepEaseX1 = sweepEaseX1,
        sweepEaseY1 = sweepEaseY1,
        sweepEaseX2 = sweepEaseX2,
        sweepEaseY2 = sweepEaseY2,
        tajweedPacing = tajweedPacing,
        englishTajweedTempo = englishTajweedTempo,
        englishSmoothMs = englishSmoothMs,
        englishEaseMs = englishEaseMs,
        englishLeadMs = englishLeadMs,
        openingFadeMs = openingFadeMs,
        englishConductor = englishConductor,
        englishInertiaMs = englishInertiaMs,
        pacedFeather = pacedFeather,
        holdMadd = holdMadd,
        holdGhunnah = holdGhunnah,
        holdWaqf = holdWaqf,
        holdConnect = holdConnect,
        silenceGate = silenceGate,
        waslByVoice = waslByVoice,
        waqfByVoice = waqfByVoice,
        waslPrefixMs = waslPrefixMs,
        waslHandoff = waslHandoff,
        cruiseCap = cruiseCap,
        waqfShare = waqfShare,
        waqfLengthScale = waqfLengthScale,
        holdCreep = holdCreep,
        glintResonance = glintResonance,
        glintResonanceDepth = glintResonanceDepth,
        glintResonanceMaxHz = glintResonanceMaxHz.coerceIn(
            Tarji.MIN_TREMOLO_HZ,
            Tarji.MAX_MEASURABLE_TREMOLO_HZ,
        ),
        tarjiMinHz = tarjiMinHz,
        tarjiHoldMinMs = tarjiHoldMinMs,
        tarjiMinDepth = tarjiMinDepth,
        tarjiMinPeriodicity = tarjiMinPeriodicity,
        tarjiMinVolume = tarjiMinVolume,
        tarjiMinDrama = tarjiMinDrama,
        tarjiPitchDrift = tarjiPitchDrift,
        tarjiAttackMs = tarjiAttackMs,
        tarjiReleaseMs = tarjiReleaseMs,
        tarjiEarDelayMs = tarjiEarDelayMs,
        paperInk = paperInk,
        paperInkPooling = paperInkPooling,
        paperInkReflection = paperInkReflection,
        paperInkLeadFade = paperInkLeadFade,
        paperInkFlowing = paperInkFlowing,
        paperInkFibreFringe = paperInkFibreFringe,
        lightInk = lightInk,
    )

    fun toContextualGuideTuning(): ContextualGuideTuning = ContextualGuideTuning(
        bodyEdge = guideBodyEdge,
        featherWidth = guideFeatherWidth,
        fadeSoftness = guideFadeSoftness,
        blurRadiusDp = guideBlurRadiusDp,
        blurStrength = guideBlurStrength,
        vellumGrain = guideVellumGrain,
        verticalTaper = guideVerticalTaper,
    )

    companion object {
        /**
         * 2: the glow's numbers changed meaning — blur in dp in every reading
         * mode, swings in linear light. A save from before is dropped back to
         * shipped for those fields ([decode]); the rest of it is kept.
         * 3: adopt zero scroll lead in existing saves; later auditions persist.
         * 4: retune that scroll lead to 100 ms, preserving the other knobs.
         * 5: give the repeat wash a slower 1.8 s release without resetting the camera.
         * 6: match old default verse fades to chrome; preserve custom fade auditions.
         * 7: adopt 0.28 pooling for old stock profiles; retire the softness dial.
         * 8: raise the old stock recording-drama threshold from 50% to 53%.
         * 9: the fibre fringe ships on. Before this it was an off-by-default
         *    experiment, so an old save's "off" is the old default, not a
         *    choice; an "off" saved from 9 on is kept.
         * 10: English smoothing ships at 140 ms with a 260 ms ease. A saved 100
         *    is the old default, not a choice; any other value is kept.
         * 11: light ink cools less than its first audition did; other dials are kept.
         * 12: light ink ships on. An "off" saved before this was the old default
         *    (or a comparison), as with 9; an "off" saved from 12 on is kept.
         *    Repeat lightness changed its scale, so it starts again as shipped.
         */
        const val SCHEMA = 12

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun capture(
            tuning: InkEngine.Tuning = InkEngine.tuning,
            guide: ContextualGuideTuning = InkEngine.contextualGuideTuning,
            highlightLeadMs: Int = InkEngine.highlightLeadMs,
            fadeLeadMs: Int = InkEngine.fadeLeadMs,
            scrollLeadMs: Int = InkEngine.scrollLeadMs,
            outputLatencyOverrideMs: Int? = InkEngine.outputLatencyOverrideMs,
        ): InkLabSnapshot = InkLabSnapshot(
            upcomingAlpha = tuning.upcomingAlpha,
            inkFadeMs = tuning.inkFadeMs,
            ayahMarkFadeMs = tuning.ayahMarkFadeMs,
            recessMs = tuning.recessMs,
            minSweepMs = tuning.minSweepMs,
            maxSweepMs = tuning.maxSweepMs,
            glossFadeMinMs = tuning.glossFadeMinMs,
            glossEaseIn = tuning.glossEaseIn,
            tempoSweepLetters = tuning.tempoSweepLetters,
            repeatSweepMs = tuning.repeatSweepMs,
            repeatFadeOutMs = tuning.repeatFadeOutMs,
            repeatInkAlpha = tuning.repeatInkAlpha,
            repeatInkSaturation = tuning.repeatInkSaturation,
            repeatInkBrightness = tuning.repeatInkBrightness,
            rewindPulse = tuning.rewindPulse,
            rewindFeather = tuning.rewindFeather,
            rewindMinWords = tuning.rewindMinWords,
            rewindLandMs = tuning.rewindLandMs,
            rewindEaseIn = tuning.rewindEaseIn,
            glintFadeMs = tuning.glintFadeMs,
            glintTintAlpha = tuning.glintTintAlpha,
            glintGlowAlpha = tuning.glintGlowAlpha,
            glintGlowRadius = tuning.glintGlowRadius,
            glintBrightness = tuning.glintBrightness,
            glintBloomAlpha = tuning.glintBloomAlpha,
            glintVeilAlpha = tuning.glintVeilAlpha,
            glintVeilWarmth = tuning.glintVeilWarmth,
            tarjiLightRise = tuning.tarjiLightRise,
            glintRestLight = tuning.glintRestLight,
            tarjiLightFall = tuning.tarjiLightFall,
            tarjiLightSmoothMs = tuning.tarjiLightSmoothMs,
            tarjiGlowGain = tuning.tarjiGlowGain,
            washFeather = tuning.washFeather,
            sweepEaseX1 = tuning.sweepEaseX1,
            sweepEaseY1 = tuning.sweepEaseY1,
            sweepEaseX2 = tuning.sweepEaseX2,
            sweepEaseY2 = tuning.sweepEaseY2,
            tajweedPacing = tuning.tajweedPacing,
            englishTajweedTempo = tuning.englishTajweedTempo,
            englishSmoothMs = tuning.englishSmoothMs,
            englishEaseMs = tuning.englishEaseMs,
            englishLeadMs = tuning.englishLeadMs,
            openingFadeMs = tuning.openingFadeMs,
            englishConductor = tuning.englishConductor,
            englishInertiaMs = tuning.englishInertiaMs,
            pacedFeather = tuning.pacedFeather,
            holdMadd = tuning.holdMadd,
            holdGhunnah = tuning.holdGhunnah,
            holdWaqf = tuning.holdWaqf,
            holdConnect = tuning.holdConnect,
            silenceGate = tuning.silenceGate,
            waslByVoice = tuning.waslByVoice,
            waqfByVoice = tuning.waqfByVoice,
            waslPrefixMs = tuning.waslPrefixMs,
            waslHandoff = tuning.waslHandoff,
            cruiseCap = tuning.cruiseCap,
            waqfShare = tuning.waqfShare,
            waqfLengthScale = tuning.waqfLengthScale,
            holdCreep = tuning.holdCreep,
            glintResonance = tuning.glintResonance,
            glintResonanceDepth = tuning.glintResonanceDepth,
            glintResonanceMaxHz = tuning.glintResonanceMaxHz,
            tarjiMinHz = tuning.tarjiMinHz,
            tarjiHoldMinMs = tuning.tarjiHoldMinMs,
            tarjiMinDepth = tuning.tarjiMinDepth,
            tarjiMinPeriodicity = tuning.tarjiMinPeriodicity,
            tarjiMinVolume = tuning.tarjiMinVolume,
            tarjiMinDrama = tuning.tarjiMinDrama,
            tarjiPitchDrift = tuning.tarjiPitchDrift,
            tarjiAttackMs = tuning.tarjiAttackMs,
            tarjiReleaseMs = tuning.tarjiReleaseMs,
            tarjiEarDelayMs = tuning.tarjiEarDelayMs,
            paperInk = tuning.paperInk,
            paperInkPooling = tuning.paperInkPooling,
            paperInkReflection = tuning.paperInkReflection,
            paperInkLeadFade = tuning.paperInkLeadFade,
            paperInkFlowing = tuning.paperInkFlowing,
            paperInkFibreFringe = tuning.paperInkFibreFringe,
            lightInk = tuning.lightInk,
            guideBodyEdge = guide.bodyEdge,
            guideFeatherWidth = guide.featherWidth,
            guideFadeSoftness = guide.fadeSoftness,
            guideBlurRadiusDp = guide.blurRadiusDp,
            guideBlurStrength = guide.blurStrength,
            guideVellumGrain = guide.vellumGrain,
            guideVerticalTaper = guide.verticalTaper,
            highlightLeadMs = highlightLeadMs,
            fadeLeadMs = fadeLeadMs,
            scrollLeadMs = scrollLeadMs,
            outputLatencyOverrideMs = outputLatencyOverrideMs,
        )

        fun encode(snapshot: InkLabSnapshot): String =
            json.encodeToString(serializer(), snapshot)

        fun decode(raw: String): InkLabSnapshot? =
            runCatching { json.decodeFromString(serializer(), raw) }.getOrNull()?.let { saved ->
                val shipped = InkLabSnapshot()
                val glow = if (saved.schema >= 2) saved else saved.copy(
                    glintGlowAlpha = shipped.glintGlowAlpha,
                    glintGlowRadius = shipped.glintGlowRadius,
                    glintBloomAlpha = shipped.glintBloomAlpha,
                    glintVeilAlpha = shipped.glintVeilAlpha,
                    tarjiLightRise = shipped.tarjiLightRise,
                    tarjiLightFall = shipped.tarjiLightFall,
                    tarjiGlowGain = shipped.tarjiGlowGain,
                )
                val camera = if (saved.schema >= 4) glow else glow.copy(
                    scrollLeadMs = shipped.scrollLeadMs,
                )
                val repeat = if (saved.schema >= 5) camera else camera.copy(
                    repeatFadeOutMs = shipped.repeatFadeOutMs,
                )
                val fades = if (saved.schema >= 6) repeat else repeat.copy(
                    inkFadeMs = repeat.inkFadeMs.takeUnless { it == 400 } ?: shipped.inkFadeMs,
                    ayahMarkFadeMs = repeat.ayahMarkFadeMs.takeUnless { it == 400 } ?: shipped.ayahMarkFadeMs,
                    recessMs = repeat.recessMs.takeUnless { it == 400 } ?: shipped.recessMs,
                )
                val pooling = if (saved.schema >= 7) fades else fades.copy(
                    paperInkPooling = fades.paperInkPooling.takeUnless { it == 0.25f }
                        ?: shipped.paperInkPooling,
                )
                val drama = if (saved.schema >= 8) pooling else pooling.copy(
                    tarjiMinDrama = pooling.tarjiMinDrama.takeUnless { it == 0.5f }
                        ?: shipped.tarjiMinDrama,
                )
                val fringe = if (saved.schema >= 9) drama else drama.copy(
                    paperInkFibreFringe = shipped.paperInkFibreFringe,
                )
                val smooth = if (saved.schema >= 10) fringe else fringe.copy(
                    englishSmoothMs = fringe.englishSmoothMs.takeUnless { it == 100f } ?: shipped.englishSmoothMs,
                )
                val cooler = if (saved.schema >= 11) smooth else smooth.copy(
                    lightInk = smooth.lightInk.run { copy(cooling = cooling.takeUnless { it == 0.7f } ?: 0.3f) },
                )
                if (saved.schema >= SCHEMA) cooler else cooler.copy(
                    schema = SCHEMA,
                    lightInk = cooler.lightInk.copy(
                        enabled = shipped.lightInk.enabled, repeatLight = shipped.lightInk.repeatLight),
                )
            }
    }
}

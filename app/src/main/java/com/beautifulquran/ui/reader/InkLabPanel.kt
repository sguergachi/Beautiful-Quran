package com.beautifulquran.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import com.beautifulquran.ui.theme.GLOW_BLOOM_RADIUS
import com.beautifulquran.ui.theme.GLOW_VEIL_RADIUS
import com.beautifulquran.ui.theme.rememberMirroredSliderState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beautifulquran.playback.Tarji
import com.beautifulquran.ui.theme.ContextualGuideTuning
import com.beautifulquran.ui.theme.lightink.LightInk
import com.beautifulquran.ui.theme.lightink.LightInkTuning
import com.beautifulquran.ui.theme.quietClickable
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import com.beautifulquran.ui.theme.QuranTheme

/**
 * Developer-mode overlay for tuning the highlight feel live: sliders bound
 * straight to [InkEngine.tuning], so every change is visible on the page
 * behind it while a recitation plays. Lab numbers (Tuning + Highlight knobs)
 * persist across process restarts via [InkLabStore] until **Reset**;
 * "Copy values" puts a paste-ready [InkEngine.Tuning] constructor on the
 * clipboard (and Logcat tag `InkLab`) so tuned numbers can land in the
 * shipped defaults in InkEngine.kt.
 *
 * The action row also hosts a session-only [InkEngine.focusEngineEnabled]
 * freeze (next to Copy values) so auto-home can be parked while panning.
 * Reset does not touch it, and Focus is never persisted.
 *
 * Opened from the playbar in developer mode (unlocked by tapping the Settings
 * logo). See docs/INK_ENGINE.md.
 */
/**
 * The panel's sections. There are far too many knobs to scroll as one list,
 * and they cluster naturally by what you are listening for: the resting page,
 * the wash that reveals a word, the orange repeat chain, the experimental
 * tajweed hold, and the karaoke clock (Bluetooth lag + next-ayah lead).
 */
private enum class InkLabTab(val label: String) {
    Ink("Ink"),
    /** The glow themes' optics (docs/LIGHT_INK.md). */
    LightInk("Light ink"),
    Sweep("Sweep"),
    Repeat("Repeat"),
    Tajweed("Tajweed"),
    /** The tarjīʿ light: how the word's glow answers the voice. Detection
     * itself stays on the Tajweed tab and in the Tarjīʿ Lab. */
    Tarji("Tarjīʿ"),
    Guide("Guide"),
    /** Karaoke clock: word lead + output lag + ayah fade-lead — not wash feel. */
    Highlight("Sync"),
}

@Composable
fun InkLabPanel(
    modifier: Modifier = Modifier,
    guideActive: Boolean = false,
    /** Style Kit uses the full tab height; playbar overlays keep their compact well. */
    expanded: Boolean = false,
) {
    var tab by remember(guideActive) {
        mutableStateOf(if (guideActive) InkLabTab.Guide else InkLabTab.Ink)
    }
    var copyNote by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    Column(
        horizontalAlignment = Alignment.End,
        modifier = modifier
            .then(if (expanded) Modifier.fillMaxHeight() else Modifier)
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().then(if (expanded) Modifier.weight(1f) else Modifier),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                InkLabTabs(
                    selected = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(2.dp))
            // Over the reader the page itself is the specimen.
            if (tab == InkLabTab.LightInk && expanded) {
                LightInkSpecimen(Modifier.padding(top = 8.dp))
            }
            Column(
                modifier = Modifier
                    .then(if (expanded) Modifier.weight(1f) else Modifier.heightIn(max = 220.dp))
                    .verticalScroll(rememberScrollState(), reverseScrolling = false),
            ) {
                val t = InkEngine.tuning
                val guide = InkEngine.contextualGuideTuning
                when (tab) {
                    InkLabTab.Ink -> {
                        LabCaption("Wet ink on the Paper theme. Turn off for the soft paper-cover wash.")
                        TuningToggle("Paper ink", t.paperInk) {
                            InkEngine.tuning = t.copy(paperInk = it)
                        }
                        TuningToggle("Flowing ink", t.paperInkFlowing) {
                            InkEngine.tuning = t.copy(paperInkFlowing = it)
                        }
                        TuningToggle("Fibre fringe", t.paperInkFibreFringe) {
                            InkEngine.tuning = t.copy(paperInkFibreFringe = it)
                        }
                        LabCaption("Paper fibres shape the wet edge as it soaks in and dries. Dry type stays unchanged.")
                        TuningSlider("Ink pooling", t.paperInkPooling, 0f..1f) {
                            InkEngine.tuning = t.copy(paperInkPooling = it)
                        }
                        TuningSlider("Reflection", t.paperInkReflection, 0f..1f) {
                            InkEngine.tuning = t.copy(paperInkReflection = it)
                        }
                        TuningSlider("Lead fade", t.paperInkLeadFade, 0f..1f) {
                            InkEngine.tuning = t.copy(paperInkLeadFade = it)
                        }
                        LabCaption("Lead fade adjusts the Arabic preview. English keeps its one-letter edge.")
                        TuningSlider("Dry-down ms", t.glintFadeMs.toFloat(), 100f..2400f, integer = true) {
                            InkEngine.tuning = t.copy(glintFadeMs = it.roundToInt())
                        }
                        LabCaption("How long wet ink takes to settle. Also controls the glimmer's decay.")
                        TuningSlider("Upcoming ink", t.upcomingAlpha, 0.05f..0.6f) {
                            InkEngine.tuning = t.copy(upcomingAlpha = it)
                        }
                        TuningSlider("Ink fade ms", t.inkFadeMs.toFloat(), 0f..1200f, integer = true) {
                            InkEngine.tuning = t.copy(inkFadeMs = it.roundToInt())
                        }
                        TuningSlider("Mark fade ms", t.ayahMarkFadeMs.toFloat(), 0f..1200f, integer = true) {
                            InkEngine.tuning = t.copy(ayahMarkFadeMs = it.roundToInt())
                        }
                        TuningSlider("Recess ms", t.recessMs.toFloat(), 0f..1400f, integer = true) {
                            InkEngine.tuning = t.copy(recessMs = it.roundToInt())
                        }
                    }

                    InkLabTab.LightInk -> LightInkDials(t.lightInk) { InkEngine.tuning = t.copy(lightInk = it) }

                    InkLabTab.Sweep -> {
                        TuningSlider("Min sweep ms", t.minSweepMs.toFloat(), 40f..600f, integer = true) {
                            InkEngine.tuning = t.copy(minSweepMs = it.roundToInt())
                        }
                        TuningSlider("Max sweep ms", t.maxSweepMs.toFloat(), 1000f..12000f, integer = true) {
                            InkEngine.tuning = t.copy(maxSweepMs = it.roundToInt())
                        }
                        // The English under a short word keeps fading past its Arabic.
                        TuningSlider("Gloss fade min ms", t.glossFadeMinMs.toFloat(), 0f..2000f, integer = true) {
                            InkEngine.tuning = t.copy(glossFadeMinMs = it.roundToInt())
                        }
                        // 1 = even; higher holds the gloss's opening back longer.
                        TuningSlider("Gloss ease-in", t.glossEaseIn, 1f..3f) {
                            InkEngine.tuning = t.copy(glossEaseIn = it)
                        }
                        // Short words bloom at the reciter's letter pace (0 = off).
                        TuningSlider("Tempo floor letters", t.tempoSweepLetters, 0f..6f) {
                            InkEngine.tuning = t.copy(tempoSweepLetters = it)
                        }
                        TuningSlider("Wash feather", t.washFeather, 0.2f..3f) {
                            InkEngine.tuning = t.copy(washFeather = it)
                        }
                        TuningSlider("Glitter time ms", t.glintFadeMs.toFloat(), 100f..2400f, integer = true) {
                            InkEngine.tuning = t.copy(glintFadeMs = it.roundToInt())
                        }
                        TuningSlider("Glint tint", t.glintTintAlpha, 0f..1f) {
                            InkEngine.tuning = t.copy(glintTintAlpha = it)
                        }
                        TuningSlider("Halo strength", t.glintGlowAlpha, 0f..1f) {
                            InkEngine.tuning = t.copy(glintGlowAlpha = it)
                        }
                        TuningSlider("Halo blur", t.glintGlowRadius, 0f..10f) {
                            InkEngine.tuning = t.copy(glintGlowRadius = it)
                        }
                    }

                    InkLabTab.Repeat -> {
                        TuningSlider("Repeat fallback ms", t.repeatSweepMs.toFloat(), 100f..1500f, integer = true) {
                            InkEngine.tuning = t.copy(repeatSweepMs = it.roundToInt())
                        }
                        TuningSlider("Repeat fade ms", t.repeatFadeOutMs.toFloat(), 100f..2400f, integer = true) {
                            InkEngine.tuning = t.copy(repeatFadeOutMs = it.roundToInt())
                        }
                        TuningSlider("Repeat ink", t.repeatInkAlpha, 0.2f..1f) {
                            InkEngine.tuning = t.copy(repeatInkAlpha = it)
                        }
                        TuningSlider("Repeat wash saturation", t.repeatInkSaturation, 0f..2f) {
                            InkEngine.tuning = t.copy(repeatInkSaturation = it)
                        }
                        LabCaption("Scales how colourful the repeat wash is around the theme's own orange. 1 keeps it; 0 is grey.")
                        TuningSlider("Repeat wash brightness", t.repeatInkBrightness, 0f..2f) {
                            InkEngine.tuning = t.copy(repeatInkBrightness = it)
                        }
                        LabCaption("Scales how light the repeat wash is. 1 keeps the theme's own colour; 0 is black.")
                        TuningToggle("Rewind wash", t.rewindPulse) {
                            InkEngine.tuning = t.copy(rewindPulse = it)
                        }
                        LabCaption("In the silence before the reciter goes back to repeat, once the voice stops and the last word's wash is done, one soft edge washes backwards from its far end over the read words, taking them back to unread and reaching the word the voice returns to as it does. The orange wash then lays a fresh coat over them that fades into read ink.")
                        TuningSlider("Rewind edge", t.rewindFeather, 0.1f..2f) {
                            InkEngine.tuning = t.copy(rewindFeather = it)
                        }
                        TuningSlider("Rewind from words back", t.rewindMinWords.toFloat(), 1f..8f, integer = true) {
                            InkEngine.tuning = t.copy(rewindMinWords = it.roundToInt())
                        }
                        TuningSlider("Rewind lands after ms", t.rewindLandMs.toFloat(), 0f..800f, integer = true) {
                            InkEngine.tuning = t.copy(rewindLandMs = it.roundToInt())
                        }
                        TuningSlider("Rewind breath peak", t.rewindEaseIn, 0.05f..0.7f) {
                            InkEngine.tuning = t.copy(rewindEaseIn = it)
                        }
                    }

                    // Letter-level tajweed hold on the active sweep —
                    // experimental (docs/TAJWEED_PACING.md).
                    InkLabTab.Tajweed -> {
                        TuningToggle("Tajweed pacing", t.tajweedPacing) {
                            InkEngine.tuning = t.copy(tajweedPacing = it)
                        }
                        TuningSlider("English tajweed tempo", t.englishTajweedTempo, 0f..1f) {
                            InkEngine.tuning = t.copy(englishTajweedTempo = it)
                        }
                        LabCaption("How much English ink slows on held letters and quickens through short ones. 0 is a steady pace inside each word; 1 parks on a madd like the Arabic.")
                        TuningSlider("English smoothing (ms)", t.englishSmoothMs, 0f..250f) {
                            InkEngine.tuning = t.copy(englishSmoothMs = it)
                        }
                        LabCaption("Blends English ink's speed across word boundaries so it never jumps. 0 follows each word exactly.")
                        TuningSlider("English ease (ms)", t.englishEaseMs, 0f..500f) {
                            InkEngine.tuning = t.copy(englishEaseMs = it)
                        }
                        LabCaption("How gently English ink comes to rest before a pause and sets off after it; half of it moves ahead of the voice.")
                        TuningSlider("English lead (ms)", t.englishLeadMs, 0f..500f) {
                            InkEngine.tuning = t.copy(englishLeadMs = it)
                        }
                        LabCaption("How far English ink runs ahead of the voice, so the meaning is read as the word is heard.")
                        TuningToggle("English conductor", t.englishConductor) {
                            InkEngine.tuning = t.copy(englishConductor = it)
                        }
                        LabCaption("Re-times each English Mushaf verse so the light bridges the stalls between words: up to 200 ms where it stalls, and up to the inertia below everywhere, whichever is wider. Exact at every pause. Off follows the plan exactly.")
                        TuningSlider("English inertia (ms)", t.englishInertiaMs, 0f..300f) {
                            InkEngine.tuning = t.copy(englishInertiaMs = it)
                        }
                        LabCaption("Gives the conductor's pace weight: English light gathers and settles speed gradually, never further than this from the voice. 0 changes pace at once.")
                        TuningToggle("Hold: madd", t.holdMadd) {
                            InkEngine.tuning = t.copy(holdMadd = it)
                        }
                        TuningToggle("Hold: ghunnah", t.holdGhunnah) {
                            InkEngine.tuning = t.copy(holdGhunnah = it)
                        }
                        TuningToggle("Hold: waqf", t.holdWaqf) {
                            InkEngine.tuning = t.copy(holdWaqf = it)
                        }
                        TuningToggle("Hold: wasl connect", t.holdConnect) {
                            InkEngine.tuning = t.copy(holdConnect = it)
                        }
                        TuningToggle("Silence gate", t.silenceGate) {
                            InkEngine.tuning = t.copy(silenceGate = it)
                        }
                        LabCaption("Counts only the time the reciter is sounding: the ink stands still through a pause and a word starts when its sound does. Off spreads each word over its whole timed span, silence included.")
                        TuningToggle("Join by voice", t.waslByVoice) {
                            InkEngine.tuning = t.copy(waslByVoice = it)
                        }
                        LabCaption("A nūn or tanwīn join blooms into the next word only if the reciter joined. If they stopped there, heard as a silence, each word inks on its own. Off follows the written text.")
                        TuningToggle("Waqf by voice", t.waqfByVoice) {
                            InkEngine.tuning = t.copy(waqfByVoice = it)
                        }
                        LabCaption("A verse's last word holds the letter the reciter is holding, for as long as they hold it, judged from their pace in the rest of the verse. Off spends Waqf hold's fixed share on the last letter.")
                        TuningSlider(
                            "Wasl prefix ms",
                            t.waslPrefixMs.toFloat(),
                            120f..900f,
                            integer = true,
                        ) {
                            InkEngine.tuning = t.copy(waslPrefixMs = it.roundToInt())
                        }
                        LabCaption(
                            "Speed ceiling for the next-letter wasl bloom " +
                                "(مَن يَشْرِى, مِن رَّبِّكُم). Higher = slower " +
                                "fade into the next opening. Short donors may " +
                                "use up to 75% of their span, then continue " +
                                "the unfinished fade after handoff.",
                        )
                        TuningSlider("Wasl pre-ink", t.waslHandoff, 0f..1f) {
                            InkEngine.tuning = t.copy(waslHandoff = it)
                        }
                        LabCaption(
                            "Maximum share of the connected opening revealed " +
                                "before it becomes active. Lower leaves more " +
                                "wash visible after handoff; 0 disables the " +
                                "early carry.",
                        )
                        TuningSlider("Cruise cap", t.cruiseCap, 1f..2f) {
                            InkEngine.tuning = t.copy(cruiseCap = it)
                        }
                        TuningSlider("Waqf hold", t.waqfShare, 0f..0.8f) {
                            InkEngine.tuning = t.copy(waqfShare = it)
                        }
                        TuningSlider("Waqf length scale", t.waqfLengthScale, 0f..1f) {
                            InkEngine.tuning = t.copy(waqfLengthScale = it)
                        }
                        TuningSlider("Hold creep", t.holdCreep, 0f..0.3f) {
                            InkEngine.tuning = t.copy(holdCreep = it)
                        }
                        TuningSlider("Paced feather", t.pacedFeather, 0.3f..3f) {
                            InkEngine.tuning = t.copy(pacedFeather = it)
                        }
                        TuningToggle("Tarjīʿ", t.glintResonance) {
                            InkEngine.tuning = t.copy(glintResonance = it)
                        }
                        LabCaption(
                            "Tarjīʿ (reverberation on a held note), found in " +
                                "the verse's recording before it is said, lifts " +
                                "and lowers the word's light with the voice. No " +
                                "reverberation, no pulse: still wet gold. The look " +
                                "is tuned on the Tarjīʿ tab; these are the detector's gates.",
                        )
                        VoiceLightLine()
                        TuningSlider(
                            "Pulse depth",
                            t.glintResonanceDepth,
                            0f..1f,
                        ) {
                            InkEngine.tuning = t.copy(glintResonanceDepth = it)
                        }
                        LabCaption(
                            "Scales the whole swing of the tarjīʿ light. " +
                                "1 = full; 0 = no pulse. " +
                                "Shipped ~${"%.2f".format(InkEngine.GLINT_RESONANCE_DEPTH)}.",
                        )
                        TuningSlider(
                            "Tarjīʿ max rate",
                            t.glintResonanceMaxHz,
                            Tarji.MIN_TREMOLO_HZ..Tarji.MAX_MEASURABLE_TREMOLO_HZ,
                        ) {
                            InkEngine.tuning = t.copy(glintResonanceMaxHz = it)
                        }
                        LabCaption(
                            "Fastest voice pulse that still counts as tarjīʿ, " +
                                "in Hz. Lower it and only slow, deep swells " +
                                "move the gold; shipped ~${"%.0f".format(InkEngine.GLINT_RESONANCE_MAX_HZ)}. " +
                                "The rolling RMS envelope stays phase-safe " +
                                "through ${Tarji.MAX_MEASURABLE_TREMOLO_HZ.toInt()} Hz.",
                        )
                        TuningSlider(
                            "Tarjīʿ min rate",
                            t.tarjiMinHz,
                            Tarji.MIN_TREMOLO_HZ..5f,
                        ) {
                            InkEngine.tuning = t.copy(tarjiMinHz = it)
                        }
                        LabCaption(
                            "Slowest pulse that still counts (Hz). Raise it to " +
                                "ignore slow breath swells; the measurable " +
                                "floor and shipped value are ~1.5.",
                        )
                        TuningSlider(
                            "Hold before tarjīʿ ms",
                            t.tarjiHoldMinMs,
                            100f..1200f,
                            integer = true,
                        ) {
                            InkEngine.tuning = t.copy(tarjiHoldMinMs = it)
                        }
                        LabCaption(
                            "How long a single note must be held before the " +
                                "detector looks for reverberation. Lower for " +
                                "shorter holds; shipped 300 ms.",
                        )
                        TuningSlider("Min depth", t.tarjiMinDepth, 0.01f..0.25f) {
                            InkEngine.tuning = t.copy(tarjiMinDepth = it)
                        }
                        LabCaption(
                            "How deep the voice amplitude must pulse (relative " +
                                "AM). Lower = more sensitive; shipped ~0.035.",
                        )
                        TuningSlider(
                            "Min periodicity",
                            t.tarjiMinPeriodicity,
                            0.15f..0.85f,
                        ) {
                            InkEngine.tuning = t.copy(tarjiMinPeriodicity = it)
                        }
                        LabCaption(
                            "How regular the envelope pulse must be " +
                                "(autocorrelation 0–1). Lower admits noisier " +
                                "swells; shipped ~0.40.",
                        )
                        TuningSlider(
                            "Pitch drift",
                            t.tarjiPitchDrift,
                            0.04f..0.30f,
                        ) {
                            InkEngine.tuning = t.copy(tarjiPitchDrift = it)
                        }
                        LabCaption(
                            "How much the held note may glide without " +
                                "restarting the hold clock. Higher keeps long " +
                                "waqf holds alive; shipped ~0.12.",
                        )
                        TuningSlider(
                            "Attack ms",
                            t.tarjiAttackMs,
                            50f..600f,
                            integer = true,
                        ) {
                            InkEngine.tuning = t.copy(tarjiAttackMs = it)
                        }
                        TuningSlider(
                            "Release ms",
                            t.tarjiReleaseMs,
                            100f..2000f,
                            integer = true,
                        ) {
                            InkEngine.tuning = t.copy(tarjiReleaseMs = it)
                        }
                        TuningSlider(
                            "Ear delay ms",
                            t.tarjiEarDelayMs,
                            0f..200f,
                            integer = true,
                        ) {
                            InkEngine.tuning = t.copy(tarjiEarDelayMs = it)
                        }
                        LabCaption(
                            "Extra delay for the pulse and graph. Both follow the " +
                                "audible playback clock. Raise if the light leads " +
                                "the voice, lower if it trails. Shipped 0.",
                        )
                        LabCaption(
                                "How fast the detection gain ramps in (attack) " +
                                "and out on mid-hold lulls (release). Once the " +
                                "climactic hold ends it uses a fixed fast " +
                                "dry-down. Shipped 250 / 800 ms.",
                        )
                    }

                    InkLabTab.Tarji -> {
                        TuningToggle("Tarjīʿ light", t.glintResonance) {
                            InkEngine.tuning = t.copy(glintResonance = it)
                        }
                        LabCaption("Detection method: " + InkEngine.tarjiDetectorMode.label)
                        for (mode in com.beautifulquran.playback.TarjiDetectorMode.entries.drop(1)) {
                            TuningToggle(mode.label, InkEngine.tarjiDetectorMode == mode) {
                                InkEngine.tarjiDetectorMode = if (it) mode
                                    else com.beautifulquran.playback.TarjiDetectorMode.Current
                            }
                        }
                        LabCaption(
                            "Turn all three off for Current. Switching starts fresh evidence; replay " +
                                "the held word to compare. The choice lasts for this session.",
                        )
                        LabCaption(
                            when (InkEngine.tarjiDetectorMode) {
                                com.beautifulquran.playback.TarjiDetectorMode.Current ->
                                    "Current uses the shipped detector and its existing reciter tuning."
                                com.beautifulquran.playback.TarjiDetectorMode.Cycles ->
                                    "Cycles checks repeated peaks and troughs in amplitude or pitch."
                                com.beautifulquran.playback.TarjiDetectorMode.Spectrum ->
                                    "Spectrum checks a repeating wave against a trend, including both halves."
                                com.beautifulquran.playback.TarjiDetectorMode.Recording ->
                                    "Recording weighs the whole verse at once, the shipped way."
                            },
                        )
                        if (InkEngine.tarjiDetectorMode != com.beautifulquran.playback.TarjiDetectorMode.Current) {
                            LabCaption("Experiments use 20 ms amplitude measurements: at least 3.5% depth, " +
                                "or 10 cents of fresh pitch movement. Sensitivity differs from Current.")
                        }
                        VoiceLightLine()
                        TuningToggle("Mark candidates", InkEngine.tarjiMarkCandidates) {
                            InkEngine.tarjiMarkCandidates = it
                        }
                        if (InkEngine.tarjiMarkCandidates) {
                            // Only when there is something to say: a verse
                            // being worked out, or one that could not be.
                            val failure = TarjiVersePulse.lastFailure
                            val working = TarjiVersePulse.working
                            val report = TarjiVersePulse.lastReport
                            if (working > 0 || failure != null || report != null) {
                                LabCaption(
                                    listOfNotNull(
                                        "working out $working verse(s)".takeIf { working > 0 },
                                        failure?.let { "failed — $it" },
                                        report?.let { "last: $it" },
                                    ).joinToString(" · "),
                                )
                            }
                        }
                        LabCaption(
                            "The word's light answers the voice: brighter on " +
                                "each reverberation, slightly dimmer between. " +
                                "Brightness only — the hue never changes. Aim " +
                                "for just enough to feel it.",
                        )
                        TuningSlider("Brighten on crest", t.tarjiLightRise, 0f..0.3f) {
                            InkEngine.tuning = t.copy(tarjiLightRise = it)
                        }
                        TuningSlider("Dim in trough", t.tarjiLightFall, 0f..0.3f) {
                            InkEngine.tuning = t.copy(tarjiLightFall = it)
                        }
                        LabCaption(
                            "How far the letters' light lifts and falls, as a " +
                                "fraction of its resting brightness. Keep the " +
                                "dim under the lift.",
                        )
                        TuningSlider("Letter rest light", t.glintRestLight, 0.7f..1f) {
                            InkEngine.tuning = t.copy(glintRestLight = it)
                        }
                        LabCaption(
                            "Letters can only brighten up to their own colour. " +
                                "Resting lower leaves them room to rise: at " +
                                "0.89 they have 13%; past that only the glow lifts.",
                        )
                        TuningSlider("Smoothness ms", t.tarjiLightSmoothMs, 0f..160f, integer = true) {
                            InkEngine.tuning = t.copy(tarjiLightSmoothMs = it)
                        }
                        LabCaption(
                            "Higher is a slower, softer swell. Its lag is read " +
                                "ahead of the voice, so sync does not move.",
                        )
                        TuningSlider("Glow swing ×", t.tarjiGlowGain, 0f..16f) {
                            InkEngine.tuning = t.copy(tarjiGlowGain = it)
                        }
                        LabCaption(
                            "How many times further the glow's light moves " +
                                "than the letters'. The glow is where the eye " +
                                "reads brightness.",
                        )
                        TuningSlider("Pulse depth", t.glintResonanceDepth, 0f..1f) {
                            InkEngine.tuning = t.copy(glintResonanceDepth = it)
                        }
                        LabCaption("The glow itself, pulse or no pulse — widest to tightest:")
                        TuningSlider("Veil strength", t.glintVeilAlpha, 0f..1f) {
                            InkEngine.tuning = t.copy(glintVeilAlpha = it)
                        }
                        TuningSlider("Veil warmth", t.glintVeilWarmth, 0f..1f) {
                            InkEngine.tuning = t.copy(glintVeilWarmth = it)
                        }
                        TuningSlider("Halo strength", t.glintGlowAlpha, 0f..1f) {
                            InkEngine.tuning = t.copy(glintGlowAlpha = it)
                        }
                        TuningSlider("Halo blur", t.glintGlowRadius, 0f..10f) {
                            InkEngine.tuning = t.copy(glintGlowRadius = it)
                        }
                        TuningSlider("Bloom strength", t.glintBloomAlpha, 0f..1f) {
                            InkEngine.tuning = t.copy(glintBloomAlpha = it)
                        }
                        LabCaption(
                            "Blur is in dp. Veil is ${GLOW_VEIL_RADIUS}× the halo's blur and faintly " +
                                "warm; bloom is ${GLOW_BLOOM_RADIUS}× and hugs the letters.",
                        )
                    }
                    InkLabTab.Guide -> {
                        TuningSlider("Body edge", guide.bodyEdge, 0.2f..0.5f) {
                            InkEngine.contextualGuideTuning = guide.copy(bodyEdge = it)
                        }
                        TuningSlider("Feather width", guide.featherWidth, 0.12f..0.65f) {
                            InkEngine.contextualGuideTuning = guide.copy(featherWidth = it)
                        }
                        TuningSlider("Fade softness", guide.fadeSoftness, 0.4f..1.8f) {
                            InkEngine.contextualGuideTuning = guide.copy(fadeSoftness = it)
                        }
                        TuningSlider("Blur radius dp", guide.blurRadiusDp, 0f..24f) {
                            InkEngine.contextualGuideTuning = guide.copy(blurRadiusDp = it)
                        }
                        TuningSlider("Blur strength", guide.blurStrength, 0f..1f) {
                            InkEngine.contextualGuideTuning = guide.copy(blurStrength = it)
                        }
                        TuningSlider("Vellum grain", guide.vellumGrain, 0f..0.16f) {
                            InkEngine.contextualGuideTuning = guide.copy(vellumGrain = it)
                        }
                        TuningSlider("Contour taper", guide.verticalTaper, 0f..0.24f) {
                            InkEngine.contextualGuideTuning = guide.copy(verticalTaper = it)
                        }
                    }

                    // Karaoke clock — word lead, BT lag, ayah prepare
                    // (docs/OUTPUT_LATENCY.md).
                    InkLabTab.Highlight -> {
                        SilenceEngineLab()
                        TuningSlider(
                            "Highlight lead ms",
                            InkEngine.highlightLeadMs.toFloat(),
                            0f..1200f,
                            integer = true,
                        ) {
                            InkEngine.highlightLeadMs = it.roundToInt()
                        }
                        LabCaption(
                            "How early each word's wash starts vs the timing table. " +
                                "1200 = ink runs 1.2s ahead of HighlightEngine startMs.",
                        )
                        TuningSlider("First word fade ms", t.openingFadeMs, 0f..1000f, integer = true) {
                            InkEngine.tuning = t.copy(openingFadeMs = it)
                        }
                        LabCaption(
                            "How long a verse's first word takes to ink. Never longer than " +
                                "the reciter gives it, never shorter than half that.",
                        )
                        val override = InkEngine.outputLatencyOverrideMs
                        TuningToggle("Manual output lag", override != null) { on ->
                            InkEngine.outputLatencyOverrideMs =
                                if (on) (override ?: 180) else null
                        }
                        LabCaption(
                            if (override == null) {
                                "Auto: the player's output-corrected clock. " +
                                    "Bluetooth delay is already handled by the player."
                            } else {
                                "Extra delay after the player's output correction, in wall ms."
                            },
                        )
                        if (override != null) {
                            TuningSlider(
                                "Output lag ms",
                                override.toFloat(),
                                0f..400f,
                                integer = true,
                            ) {
                                InkEngine.outputLatencyOverrideMs = it.roundToInt()
                            }
                        }
                        TuningSlider(
                            "Ayah fade lead ms",
                            InkEngine.fadeLeadMs.toFloat(),
                            0f..1200f,
                            integer = true,
                        ) {
                            InkEngine.fadeLeadMs = it.roundToInt()
                        }
                        TuningSlider(
                            "Scroll lead ms",
                            InkEngine.scrollLeadMs.toFloat(),
                            0f..1200f,
                            integer = true,
                        ) {
                            InkEngine.scrollLeadMs = it.roundToInt()
                        }
                        LabCaption(
                            "Camera only: how early the page moves to the next verse. " +
                                "Independent of the fade lead below.",
                        )
                        LabCaption(
                            "Ayah handoff only: next verse focus/recess before last word ends. " +
                                "Does not move word washes.",
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            // Actions share one row so chrome stays thin: Reset / Copy values
            // sit beside the session-only focus freeze (not part of Tuning).
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .quietClickable {
                            // Clears on-device overrides so future shipped
                            // default changes apply; Focus freeze stays put.
                            InkEngine.resetLabToShippedDefaults()
                            copyNote = null
                        }
                        .padding(vertical = 4.dp),
                )
                Text(
                    text = "Copy values",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .quietClickable {
                            val text = formatTuningCopy(InkEngine.tuning) +
                                "\n" +
                                formatContextualGuideCopy(InkEngine.contextualGuideTuning) +
                                "\n" + formatHighlightCopy()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Ink Lab tuning", text))
                            Log.d("InkLab", text)
                            copyNote = "Copied"
                        }
                        .padding(vertical = 4.dp),
                )
                ActionToggle(
                    label = "Focus",
                    value = InkEngine.focusEngineEnabled,
                    onChange = { InkEngine.focusEngineEnabled = it },
                )
            }
            copyNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The Light ink tab: on or off, then every effect's own dial. */
@Composable
private fun LightInkDials(light: LightInkTuning, onChange: (LightInkTuning) -> Unit) {
    if (!LightInk.supported) {
        LabCaption("Needs Android 13 or newer.")
        return
    }
    LabCaption("Light bending through a glowing word on Nightfall and Royal green. Off is the plain glimmer.")
    TuningToggle("Light ink", light.enabled) { onChange(light.copy(enabled = it)) }
    // Touching a dial is asking to see it.
    fun dial(next: LightInkTuning) = onChange(next.copy(enabled = true))
    TuningSlider("Repeat lightness", light.repeatLight, 0f..1f) { dial(light.copy(repeatLight = it)) }
    LabCaption("How light the orange of a repeated word is. 0 is deep terracotta, 1 a light amber.")
    TuningSlider("Repeat saturation", light.repeatSaturation, 0f..1f) { dial(light.copy(repeatSaturation = it)) }
    LabCaption("1 is the strongest orange the screen has. 0 is pale clay.")
    TuningSlider("Warmth", light.warmth, 0f..1f) { dial(light.copy(warmth = it)) }
    LabCaption("How much of the theme's gold is in the light. 0 is white.")
    TuningSlider("Definition", light.definition, 0f..1f) { dial(light.copy(definition = it)) }
    LabCaption("How clearly the letters stand out of their own glow. 0 is soft and blurry.")
    TuningSlider("Colour fringe dp", light.fringe, 0f..1.2f) { dial(light.copy(fringe = it)) }
    LabCaption("Chromatic aberration: red and blue land either side of the letter. Green never moves.")
    TuningSlider("Dispersion", light.spread, 0f..3f) { dial(light.copy(spread = it)) }
    LabCaption("Red light spreads wider than blue, so the glow is cool near the ink and warm at its edge. 1 is real light.")
    TuningSlider("Corona", light.corona, 0f..2f) { dial(light.copy(corona = it)) }
    TuningSlider("Corona radius dp", light.coronaRadius, 3f..20f) { dial(light.copy(coronaRadius = it)) }
    LabCaption("Diffraction: the faint ring the eye sees around a bright light at night.")
    TuningSlider("Glass", light.glass, 0f..1f) { dial(light.copy(glass = it)) }
    LabCaption("Refraction: a lit shoulder on each stroke, and a thin line of light thrown past its far side.")
    TuningSlider("Film", light.film, 0f..1f) { dial(light.copy(film = it)) }
    LabCaption("Thin-film colour in wet ink. It drifts as the word dries and never dims the letter.")
    TuningSlider("Prism edge", light.front, 0f..1f) { dial(light.copy(front = it)) }
    LabCaption("Red leads and blue trails along the wash, so a word warms as it arrives.")
    TuningSlider("Cooling", light.cooling, 0f..1f) { dial(light.copy(cooling = it)) }
    LabCaption("A lamp going out: blue leaves the air first, red last. A repeat turns back to white through gold.")
    TuningSlider("Ember", light.ember, 0f..1f) { dial(light.copy(ember = it)) }
    LabCaption("The glow a repeated word keeps while its orange is held.")
    TuningSlider("Voice climb", light.held, 0f..2f) { dial(light.copy(held = it)) }
    LabCaption("While a letter is held (a long madd, a ghunnah, a stop) the light climbs with the voice, and dims a little as it falls. Arabic only.")
}

/** Paste-ready defaults for the progressive-vellum guide shader. */
internal fun formatContextualGuideCopy(t: ContextualGuideTuning): String {
    fun f(v: Float): String {
        val s = "%.4f".format(Locale.US, v).trimEnd('0').trimEnd('.')
        return "${s}f"
    }
    return buildString {
        appendLine("// Contextual guide — 02 progressive vellum")
        appendLine("ContextualGuideTuning(")
        appendLine("    bodyEdge = ${f(t.bodyEdge)},")
        appendLine("    featherWidth = ${f(t.featherWidth)},")
        appendLine("    fadeSoftness = ${f(t.fadeSoftness)},")
        appendLine("    blurRadiusDp = ${f(t.blurRadiusDp)},")
        appendLine("    blurStrength = ${f(t.blurStrength)},")
        appendLine("    vellumGrain = ${f(t.vellumGrain)},")
        appendLine("    verticalTaper = ${f(t.verticalTaper)},")
        append(")")
    }
}

/**
 * Paste-ready Kotlin for the current lab values — drop into
 * [InkEngine.Tuning] defaults or a `InkEngine.tuning = …` call.
 * Sweep-easing control points are included even though the panel has no
 * sliders for them, so a full snapshot never silently drops fields.
 */
internal fun formatTuningCopy(t: InkEngine.Tuning): String {
    fun f(v: Float): String {
        val s = "%.4f".format(Locale.US, v).trimEnd('0').trimEnd('.')
        return "${s}f"
    }
    return buildString {
        appendLine("// InkEngine.Tuning — paste into defaults or a tuning assignment")
        appendLine("InkEngine.Tuning(")
        appendLine("    upcomingAlpha = ${f(t.upcomingAlpha)},")
        appendLine("    inkFadeMs = ${t.inkFadeMs},")
        appendLine("    ayahMarkFadeMs = ${t.ayahMarkFadeMs},")
        appendLine("    recessMs = ${t.recessMs},")
        appendLine("    minSweepMs = ${t.minSweepMs},")
        appendLine("    maxSweepMs = ${t.maxSweepMs},")
        appendLine("    glossFadeMinMs = ${t.glossFadeMinMs},")
        appendLine("    glossEaseIn = ${f(t.glossEaseIn)},")
        appendLine("    tempoSweepLetters = ${f(t.tempoSweepLetters)},")
        appendLine("    repeatSweepMs = ${t.repeatSweepMs},")
        appendLine("    repeatFadeOutMs = ${t.repeatFadeOutMs},")
        appendLine("    repeatInkAlpha = ${f(t.repeatInkAlpha)},")
        appendLine("    repeatInkSaturation = ${f(t.repeatInkSaturation)},")
        appendLine("    repeatInkBrightness = ${f(t.repeatInkBrightness)},")
        appendLine("    rewindPulse = ${t.rewindPulse},")
        appendLine("    rewindFeather = ${f(t.rewindFeather)},")
        appendLine("    rewindMinWords = ${t.rewindMinWords},")
        appendLine("    rewindLandMs = ${t.rewindLandMs},")
        appendLine("    rewindEaseIn = ${f(t.rewindEaseIn)},")
        appendLine("    glintFadeMs = ${t.glintFadeMs},")
        appendLine("    glintTintAlpha = ${f(t.glintTintAlpha)},")
        appendLine("    glintGlowAlpha = ${f(t.glintGlowAlpha)},")
        appendLine("    glintGlowRadius = ${f(t.glintGlowRadius)},")
        appendLine("    glintBrightness = ${f(t.glintBrightness)},")
        appendLine("    glintBloomAlpha = ${f(t.glintBloomAlpha)},")
        appendLine("    glintVeilAlpha = ${f(t.glintVeilAlpha)},")
        appendLine("    glintVeilWarmth = ${f(t.glintVeilWarmth)},")
        appendLine("    tarjiLightRise = ${f(t.tarjiLightRise)},")
        appendLine("    glintRestLight = ${f(t.glintRestLight)},")
        appendLine("    tarjiLightFall = ${f(t.tarjiLightFall)},")
        appendLine("    tarjiLightSmoothMs = ${f(t.tarjiLightSmoothMs)},")
        appendLine("    tarjiGlowGain = ${f(t.tarjiGlowGain)},")
        appendLine("    washFeather = ${f(t.washFeather)},")
        appendLine("    sweepEaseX1 = ${f(t.sweepEaseX1)},")
        appendLine("    sweepEaseY1 = ${f(t.sweepEaseY1)},")
        appendLine("    sweepEaseX2 = ${f(t.sweepEaseX2)},")
        appendLine("    sweepEaseY2 = ${f(t.sweepEaseY2)},")
        appendLine("    tajweedPacing = ${t.tajweedPacing},")
        appendLine("    englishTajweedTempo = ${f(t.englishTajweedTempo)},")
        appendLine("    englishSmoothMs = ${f(t.englishSmoothMs)},")
        appendLine("    englishEaseMs = ${f(t.englishEaseMs)},")
        appendLine("    englishLeadMs = ${f(t.englishLeadMs)},")
        appendLine("    openingFadeMs = ${f(t.openingFadeMs)},")
        appendLine("    englishConductor = ${t.englishConductor},")
        appendLine("    englishInertiaMs = ${f(t.englishInertiaMs)},")
        appendLine("    pacedFeather = ${f(t.pacedFeather)},")
        appendLine("    holdMadd = ${t.holdMadd},")
        appendLine("    holdGhunnah = ${t.holdGhunnah},")
        appendLine("    holdWaqf = ${t.holdWaqf},")
        appendLine("    holdConnect = ${t.holdConnect},")
        appendLine("    silenceGate = ${t.silenceGate},")
        appendLine("    waslByVoice = ${t.waslByVoice},")
        appendLine("    waqfByVoice = ${t.waqfByVoice},")
        appendLine("    waslPrefixMs = ${t.waslPrefixMs},")
        appendLine("    waslHandoff = ${f(t.waslHandoff)},")
        appendLine("    cruiseCap = ${f(t.cruiseCap)},")
        appendLine("    waqfShare = ${f(t.waqfShare)},")
        appendLine("    waqfLengthScale = ${f(t.waqfLengthScale)},")
        appendLine("    holdCreep = ${f(t.holdCreep)},")
        appendLine("    glintResonance = ${t.glintResonance},")
        appendLine("    glintResonanceDepth = ${f(t.glintResonanceDepth)},")
        appendLine("    glintResonanceMaxHz = ${f(t.glintResonanceMaxHz)},")
        appendLine("    tarjiMinHz = ${f(t.tarjiMinHz)},")
        appendLine("    tarjiHoldMinMs = ${f(t.tarjiHoldMinMs)},")
        appendLine("    tarjiMinDepth = ${f(t.tarjiMinDepth)},")
        appendLine("    tarjiMinPeriodicity = ${f(t.tarjiMinPeriodicity)},")
        appendLine("    tarjiMinVolume = ${f(t.tarjiMinVolume)},")
        appendLine("    tarjiMinDrama = ${f(t.tarjiMinDrama)},")
        appendLine("    tarjiPitchDrift = ${f(t.tarjiPitchDrift)},")
        appendLine("    tarjiAttackMs = ${f(t.tarjiAttackMs)},")
        appendLine("    tarjiReleaseMs = ${f(t.tarjiReleaseMs)},")
        appendLine("    tarjiEarDelayMs = ${f(t.tarjiEarDelayMs)},")
        appendLine("    paperInk = ${t.paperInk},")
        appendLine("    paperInkPooling = ${f(t.paperInkPooling)},")
        appendLine("    paperInkReflection = ${f(t.paperInkReflection)},")
        appendLine("    paperInkLeadFade = ${f(t.paperInkLeadFade)},")
        appendLine("    paperInkFlowing = ${t.paperInkFlowing},")
        appendLine("    paperInkFibreFringe = ${t.paperInkFibreFringe},")
        val l = t.lightInk
        appendLine("    lightInk = LightInkTuning(")
        appendLine("        enabled = ${l.enabled}, warmth = ${f(l.warmth)}, definition = ${f(l.definition)},")
        appendLine("        repeatLight = ${f(l.repeatLight)}, repeatSaturation = ${f(l.repeatSaturation)}, fringe = ${f(l.fringe)}, spread = ${f(l.spread)},")
        appendLine("        corona = ${f(l.corona)}, coronaRadius = ${f(l.coronaRadius)},")
        appendLine("        glass = ${f(l.glass)}, film = ${f(l.film)}, front = ${f(l.front)},")
        appendLine("        cooling = ${f(l.cooling)}, ember = ${f(l.ember)}, held = ${f(l.held)},")
        appendLine("    ),")
        append(")")
    }
}

/** Highlight-sync knobs for the clipboard snapshot (also persisted with Tuning). */
internal fun formatHighlightCopy(): String = buildString {
    appendLine("// Highlight sync (Ink Lab → Highlight) — persisted with lab numbers")
    appendLine("InkEngine.highlightLeadMs = ${InkEngine.highlightLeadMs}")
    appendLine("InkEngine.fadeLeadMs = ${InkEngine.fadeLeadMs}")
    appendLine("InkEngine.scrollLeadMs = ${InkEngine.scrollLeadMs}")
    val lag = InkEngine.outputLatencyOverrideMs
    append(
        if (lag == null) {
            "InkEngine.outputLatencyOverrideMs = null // player presentation clock"
        } else {
            "InkEngine.outputLatencyOverrideMs = $lag"
        },
    )
}

/**
 * Section picker in the panel's quiet-ink idiom: names in a row, the current
 * one inked and underlined. No tab bar chrome, no ripple — the same paper
 * treatment as the rest of the lab (docs/DESIGN.md).
 */
@Composable
private fun InkLabTabs(
    selected: InkLabTab,
    onSelect: (InkLabTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
    ) {
        InkLabTab.entries.forEach { entry ->
            val active = entry == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .quietClickable { onSelect(entry) }
                        .padding(vertical = 2.dp),
                )
                // A hairline of ink under the live section, drawn at zero
                // height when idle so the row never reflows on selection.
                Spacer(
                    Modifier
                        .padding(top = 1.dp)
                        .width(if (active) 18.dp else 0.dp)
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

/** Compact on/off for the action row — sits beside Copy values without a
 * full-width label column. Same word idiom as [TuningToggle]. */
@Composable
private fun ActionToggle(
    label: String,
    value: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .quietClickable { onChange(!value) }
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (value) "on" else "off",
            style = MaterialTheme.typography.labelLarge,
            color = if (value) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

/** On/off knob in the panel's quiet-ink idiom — a word, not a switch. The
 * whole row is the tap target: the value word alone is too small to hit
 * reliably, and with no ripple a missed tap gives no feedback at all. */
@Composable
private fun TuningToggle(
    label: String,
    value: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable { onChange(!value) }
            .padding(vertical = 3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(112.dp),
        )
        Text(
            text = if (value) "on" else "off",
            style = MaterialTheme.typography.labelLarge,
            color = if (value) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** Quiet helper line under a toggle or slider (Ink Lab only). */
@Composable
private fun LabCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = QuranTheme.ink.muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    )
}

/**
 * What the voice is doing to the word being said: gold while it brightens it.
 * Follows the frames, so the line pulses exactly as the word does.
 */
@Composable
private fun VoiceLightLine() {
    var level by remember { mutableStateOf<Float?>(null) }
    var status by remember { mutableStateOf("…") }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos {
                val word = InkEngine.litWord
                val graph = word?.graph()
                level = if (graph == null) null else VoiceLight.levelOf(word.last)
                status = when {
                    word == null -> "no word lit yet"
                    !word.heard -> "reading the verse's recording…"
                    graph == null -> "level voice — nothing in this word to answer"
                    else -> "light %+.0f%% · up to %+.0f%% in this word".format(
                        ((level ?: 1f) - 1f) * 100f, (graph.level.max() - 1f) * 100f)
                }
            }
        }
    }
    Text(
        text = "Voice: $status",
        style = MaterialTheme.typography.labelSmall,
        color = if ((level ?: 1f) > 1.01f) com.beautifulquran.ui.theme.GlintWhiteGold
            else MaterialTheme.colorScheme.onSurfaceVariant,
        // Two lines always: the readout grows and shrinks with play and
        // pause, and must not push the dials under the finger about.
        minLines = 2,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    )
}

/**
 * Decade base for the zero-including exponential map. Higher → more track
 * spent near the low end (finer small-value control, coarser large values).
 */
private const val LOG_SLIDER_BASE = 10f

/**
 * Map a real [value] in [range] to a 0..1 slider thumb position on a log
 * scale: equal thumb travel ≈ equal *ratios* when [range.start] > 0, or more
 * precision near the floor when the range includes 0.
 */
internal fun inkLabValueToPosition(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
): Float {
    val min = range.start
    val max = range.endInclusive
    if (max <= min) return 0f
    val v = value.coerceIn(min, max)
    return if (min > 0f) {
        ln(v / min) / ln(max / min)
    } else {
        val u = (v - min) / (max - min)
        ln(1f + u * (LOG_SLIDER_BASE - 1f)) / ln(LOG_SLIDER_BASE)
    }
}

/** Inverse of [inkLabValueToPosition]: 0..1 thumb → real value in [range]. */
internal fun inkLabPositionToValue(
    position: Float,
    range: ClosedFloatingPointRange<Float>,
): Float {
    val min = range.start
    val max = range.endInclusive
    if (max <= min) return min
    val t = position.coerceIn(0f, 1f)
    return if (min > 0f) {
        min * (max / min).pow(t)
    } else {
        val u = (LOG_SLIDER_BASE.pow(t) - 1f) / (LOG_SLIDER_BASE - 1f)
        min + (max - min) * u
    }
}

@Composable
private fun TuningSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    integer: Boolean = false,
    onChange: (Float) -> Unit,
) {
    // Log track: fine grain near the low end, still reaches the high end.
    // Material Slider is linear in its valueRange; we feed it 0..1 positions.
    val position = inkLabValueToPosition(value, range)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(112.dp),
        )
        Slider(
            state = rememberMirroredSliderState(position),
            onValueChange = { t ->
                val raw = inkLabPositionToValue(t, range)
                onChange(if (integer) raw.roundToInt().toFloat() else raw)
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.primaryContainer,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (integer) value.roundToInt().toString() else "%.2f".format(value),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp),
        )
    }
}

/**
 * What finding the reciter's pauses has cost so far, and a battery
 * measurement of the native engine against a full decode ([QuietMeter]).
 */
@Composable
private fun SilenceEngineLab() {
    val context = LocalContext.current
    val tally = QuietMeter.tally.value
    LabCaption(
        if (tally.verses == 0) {
            "Pauses are read from the MP3 without decoding it. Play a verse to see the cost."
        } else {
            "%d verses, %.1f min of audio, %.1f ms of CPU: %.1f ms per audio minute.".format(
                tally.verses, tally.audioMs / 60_000, tally.cpuMs, tally.cpuMsPerAudioMinute,
            )
        },
    )
    val running = QuietMeter.running.value
    ActionToggle("Measure battery", running) { QuietMeter.measure(context) }
    QuietMeter.report.value.forEach { LabCaption(it) }
}

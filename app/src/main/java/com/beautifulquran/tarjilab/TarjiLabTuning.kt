package com.beautifulquran.tarjilab

import com.beautifulquran.ui.reader.InkEngine

/** The lab's knobs are the Ink Lab's: one source of truth. */
fun TarjiLabKnobs.Companion.fromTuning(t: InkEngine.Tuning): TarjiLabKnobs = TarjiLabKnobs(
    maxTremoloHz = t.glintResonanceMaxHz,
    minTremoloHz = t.tarjiMinHz,
    holdMinMs = t.tarjiHoldMinMs,
    minTremoloDepth = t.tarjiMinDepth,
    minPeriodicity = t.tarjiMinPeriodicity,
    minVolume = t.tarjiMinVolume,
    minDrama = t.tarjiMinDrama,
    maxPitchDrift = t.tarjiPitchDrift,
    attackMs = t.tarjiAttackMs,
    releaseMs = t.tarjiReleaseMs,
    glintBrightness = t.glintBrightness,
)

/** Apply the lab's full pulse and knobs to live playback, preserving the wash settings. */
fun TarjiLabKnobs.Companion.applyToTuning(knobs: TarjiLabKnobs, t: InkEngine.Tuning): InkEngine.Tuning =
    t.copy(
        glintResonance = true,
        glintResonanceDepth = InkEngine.GLINT_RESONANCE_DEPTH,
        glintResonanceMaxHz = knobs.maxTremoloHz,
        tarjiMinHz = knobs.minTremoloHz,
        tarjiHoldMinMs = knobs.holdMinMs,
        tarjiMinDepth = knobs.minTremoloDepth,
        tarjiMinPeriodicity = knobs.minPeriodicity,
        tarjiMinVolume = knobs.minVolume,
        tarjiMinDrama = knobs.minDrama,
        tarjiPitchDrift = knobs.maxPitchDrift,
        tarjiAttackMs = knobs.attackMs,
        tarjiReleaseMs = knobs.releaseMs,
        glintBrightness = knobs.glintBrightness,
    )

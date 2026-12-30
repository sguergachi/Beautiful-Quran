package com.beautifulquran.playback

import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.atanh
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max

/**
 * What a whole verse sets the bar by: its typical loudness and pitch, which
 * "lifted" is measured against, and the score of the last moment its
 * allowance keeps ([TarjiDramaWeights.maxPerVerse]).
 */
class TarjiVoiceReference(
    val typicalRms: Float,
    val typicalF0: Float,
    val allowanceScore: Float,
)

/** The decisions made over a whole recording, hop by hop: where a tarjīʿ is, and how strong. */
class TarjiRecordingResult(
    val gain: FloatArray,
    val rate: FloatArray,
    val amplitude: BooleanArray,
    val eventStart: IntArray,
    val volumeFloor: Float,
    val calibrated: Boolean,
    /** The bar this analysis set, for judging part of the same verse alike. */
    val reference: TarjiVoiceReference? = null,
)

/** Where a whole recording trembles ([VoiceTremble]), and which of it may light: held, heard over the room, and dramatic. */
object TarjiRecordingDetector {
    /**
     * [verse] judges drama against a whole verse when [frames] are only
     * part of one (the Tarjīʿ Lab's capture). Without it, [frames] are the
     * verse, and the result carries the reference they make.
     */
    fun analyze(
        frames: List<TarjiFrame>,
        knobs: Tarji,
        verse: TarjiVoiceReference? = null,
        wanted: () -> Boolean = { true },
    ): TarjiRecordingResult {
        val n = frames.size
        val hopMs = frames.firstOrNull()?.hopMs ?: 20.0
        val rms = FloatArray(n) { frames[it].hopRms }
        val level = FloatArray(n) { ln(max(1e-5f, rms[it])) }
        val cents = FloatArray(n) { if (frames[it].f0Valid) 1200f * log2(frames[it].f0Hz / 100f) else 0f }
        val loudest = level.maxOrNull() ?: 0f
        fun checkWanted() { if (!wanted()) throw CancellationException("retuned") }
        val quiet = rms.sortedArray()
        val p20 = quiet.getOrElse(n / 5) { 0f }
        val noise = frames.sorted({ it.hopRms < p20 && it.holdClarity < 0.5f }) { it.hopRms }
        val median = noise.getOrElse(noise.size / 2) { 0f }
        val deviations = FloatArray(noise.size) { abs(noise[it] - median) }.also { it.sort() }
        val mad = deviations.getOrElse(deviations.size / 2) { 0f }
        val calibrated = noise.size >= 25 && mad > 0f
        val floor = max(0.006f, max(knobs.minVolume, if (calibrated) median + 6f * mad else 0f))
        val trembling = VoiceTremble.of(
            level, cents, BooleanArray(n) { frames[it].f0Valid && level[it] > loudest - HUSH }, hopMs,
            knobs.minTremoloHz.coerceAtLeast(1.5f), knobs.maxTremoloHz,
            atanh(knobs.minTremoloDepth.coerceIn(0.035f, 0.95f)), CENTS, ::checkWanted,
        )
        val gain = FloatArray(n)
        val starts = IntArray(n) { -1 }
        val held = heldFor(frames, knobs.holdMinMs)
        val vowel = oneVowel(frames)
        val returns = BooleanArray(n)
        var from = 0
        while (from < n) {
            val onset = trembling.onset[from]
            var to = from + 1
            while (to < n && trembling.onset[to] == onset) to++
            if (onset >= 0) {
                onOneVowel(vowel, trembling.rateHz, hopMs, from, to, returns)
                admit(frames, from, to, held, returns, floor, gain, starts)
            }
            from = to
        }
        val made = keepDramatic(frames, knobs.minDrama, knobs.dramaWeights, gain, starts, returns, hopMs, verse)
        ease(frames, gain, vowel, (hopMs / knobs.attackMs.coerceAtLeast(1f)).toFloat(), (hopMs / knobs.releaseMs.coerceAtLeast(1f)).toFloat())
        return TarjiRecordingResult(gain, trembling.rateHz, trembling.amplitude, starts, floor, calibrated, made)
    }

    /**
     * Where the sound keeps its colour ([VoiceHops.CHANGE]): one vowel,
     * however its pitch or strength move. A glitch does not end it.
     */
    private fun oneVowel(frames: List<TarjiFrame>): BooleanArray {
        val vowel = BooleanArray(frames.size)
        var last = -1
        for (i in frames.indices) {
            if (frames[i].change >= COLOUR_CHANGE_DB) continue
            vowel[i] = true
            if (last >= 0 && i - last - 1 <= GLITCH_HOPS) vowel.fill(true, last + 1, i)
            last = i
        }
        return vowel
    }

    /**
     * Marks in [returns] what of the stretch from hop [from] to [to] returns
     * on one vowel. Loudness and pitch alone take one syllable after another
     * for a tremble; a tremble comes round [VOWEL_TURNS] times, at whatever
     * rate it has by then, before its [vowel] ends.
     */
    fun onOneVowel(vowel: BooleanArray, rateHz: FloatArray, hopMs: Double, from: Int, to: Int, returns: BooleanArray) {
        var a = from
        while (a < to) {
            var b = a
            var turns = 0.0
            while (b < to && vowel[b]) turns += rateHz[b++] * hopMs
            if (turns >= VOWEL_TURNS * 1000) returns.fill(true, a, b)
            a = b + 1
        }
    }

    /** Where the note being sung is one held for [leastMs] or more, from its first hop to its last. */
    private fun heldFor(frames: List<TarjiFrame>, leastMs: Float): BooleanArray {
        val held = BooleanArray(frames.size)
        var longest = 0f
        for (i in frames.indices.reversed()) {
            val frame = frames[i]
            val sameNote = i < frames.lastIndex && frame.holdStartHop == frames[i + 1].holdStartHop && frames[i + 1].holdMs > 0f
            longest = if (sameNote) max(longest, frame.holdMs) else frame.holdMs
            held[i] = frame.holdMs > 0f && longest >= leastMs
        }
        return held
    }

    /**
     * What of the tremble from hop [from] to [to] may light: only on a note
     * that is [held], where it [returns] on one vowel, and only while the voice
     * stands: it dims as the voice falls to half its height, and what comes
     * after is the room. A catch in the voice is dark but does not make it two
     * trembles.
     */
    private fun admit(frames: List<TarjiFrame>, from: Int, to: Int, held: BooleanArray, returns: BooleanArray,
                      floor: Float, gain: FloatArray, starts: IntArray) {
        var peak = 0f
        var heard = false
        var start = -1
        var off = 0
        for (i in from until to) {
            if (!returns[i]) off++
            val level = frames[i].level
            if (!held[i] || level < (if (heard) 0.7f * floor else floor)) continue
            heard = true
            peak = max(peak, level)
            if (!returns[i]) continue
            if (start < 0 || off > CATCH_HOPS) start = i
            off = 0
            gain[i] = ((level / peak - 0.52f) / 0.23f).coerceIn(0f, 1f)
            var hop = i
            if (gain[i] > 0f) while (hop >= start && starts[hop] < 0) starts[hop--] = start + 1
        }
    }

    /**
     * Lets [gain] come and go no faster than the knobs say, but never die away
     * into another sound: where the [vowel] ends and the voice goes on, the
     * light is out at once. Where only silence follows, it fades.
     */
    private fun ease(frames: List<TarjiFrame>, gain: FloatArray, vowel: BooleanArray, attack: Float, release: Float) {
        var now = 0f
        for (i in gain.indices) {
            val another = !vowel[i] && (i + SOUND_FROM_HOPS..i + SOUND_TO_HOPS).any { it < frames.size && frames[it].voiced }
            if (another) now = 0f
            else now += (if (gain[i] > now) attack else release).coerceAtMost(1f) * (gain[i] - now)
            gain[i] = now
        }
    }

    /**
     * Darkens every event less dramatic than [minDrama] ([TarjiDrama]), judged
     * against this recording's own voice: the whole verse is in hand, so
     * "lifted" means above how this reciter sounds in this verse.
     */
    private fun keepDramatic(frames: List<TarjiFrame>, minDrama: Float, weights: TarjiDramaWeights, gain: FloatArray,
                             starts: IntArray, returns: BooleanArray, hopMs: Double,
                             reference: TarjiVoiceReference?): TarjiVoiceReference {
        val voicedRms = frames.sorted({ it.voiced }) { it.hopRms }
        val f0 = frames.sorted({ it.f0Valid }) { it.f0Hz }
        val typicalRms = reference?.typicalRms ?: voicedRms.getOrElse(voicedRms.size / 2) { 0f }
        val typicalF0 = reference?.typicalF0 ?: f0.getOrElse(f0.size / 2) { 0f }
        if (minDrama <= 0f) return TarjiVoiceReference(typicalRms, typicalF0, Float.NEGATIVE_INFINITY)
        val events = LinkedHashMap<Int, MutableList<Int>>()
        // A catch in the voice is no part of what is scored.
        for (i in starts.indices) if (starts[i] >= 0 && returns[i]) events.getOrPut(starts[i]) { ArrayList() } += i
        val scored = ArrayList<Pair<List<Int>, Float>>(events.size)
        for ((_, hops) in events) {
            var rmsSum = 0.0
            var hold = 0f
            val pitches = ArrayList<Float>()
            for (i in hops) {
                rmsSum += frames[i].hopRms
                hold = max(hold, frames[i].holdMs)
                if (frames[i].f0Valid) pitches += frames[i].f0Hz
            }
            pitches.sort()
            val drama = TarjiDrama.score(
                eventMs = hops.size * hopMs,
                holdMs = hold.toDouble(),
                loudness = if (typicalRms > 0f) (rmsSum / hops.size / typicalRms).toFloat() else 1f,
                pitchRatio = if (typicalF0 > 0f && pitches.isNotEmpty()) pitches[pitches.size / 2] / typicalF0 else 1f,
                weights = weights,
            )
            val strong = hops.maxOf { gain[it] } >= weights.minPeak
            scored += hops to if (strong) drama else -1f
        }
        // The most dramatic first, up to the verse's allowance; the rest stay
        // dark. Part of a verse is held to the bar its whole verse set.
        val ranked = scored.filter { it.second >= minDrama }.sortedByDescending { it.second }
        val bar = reference?.allowanceScore
            ?: ranked.getOrNull(weights.maxPerVerse - 1)?.second ?: Float.NEGATIVE_INFINITY
        val kept = ranked.filter { it.second >= bar }.take(weights.maxPerVerse).map { starts[it.first[0]] }.toSet()
        for (i in starts.indices) if (starts[i] >= 0 && starts[i] !in kept) { gain[i] = 0f; starts[i] = -1 }
        return TarjiVoiceReference(typicalRms, typicalF0, bar)
    }

    /** What [value] says of the frames [kept], in order: no boxes, a verse has thousands. */
    private inline fun List<TarjiFrame>.sorted(kept: (TarjiFrame) -> Boolean, value: (TarjiFrame) -> Float): FloatArray {
        val out = FloatArray(size)
        var n = 0
        for (i in indices) if (kept(this[i])) out[n++] = value(this[i])
        return out.copyOf(n).also { it.sort() }
    }

    /** This far under the loudest (nepers: 32 dB) there is only the room. */
    private const val HUSH = 3.7f
    /** A change of colour (dB) past which it is another sound: nearly every hop of a held vowel is under it. */
    private const val COLOUR_CHANGE_DB = 4f
    /** A change this brief (hops: 40 ms) is a catch in the voice, not another sound. */
    private const val GLITCH_HOPS = 2
    /** A break off the vowel this short (hops: 200 ms) does not make one tremble two. */
    private const val CATCH_HOPS = 10
    /** The returns a tremble has to make on one vowel. */
    private const val VOWEL_TURNS = 2.5
    /** A sound this long after a change (hops: 100 to 300 ms) means the voice went on. */
    private const val SOUND_FROM_HOPS = 5
    private const val SOUND_TO_HOPS = 15
    /** The swing of pitch that counts for half. */
    private const val CENTS = 9f
}

/**
 * How dramatic one reverberation is, 0..1: the moments a reciter holds a note
 * and lifts his voice into it, against the ripples of an ordinary syllable.
 * Every term is a ramp between two values of this reciter's own voice
 * ([TarjiDramaWeights]):
 *
 *  - **Sustain**: how long the pulse itself lasts.
 *  - **Hold**: how long the note it rides is held.
 *  - **Lift**: how far the voice is raised above the verse's typical
 *    loudness or pitch, whichever is more. A pitch reading more than six
 *    semitones off is an octave error of the tracker, not a lift, and is
 *    ignored.
 */
object TarjiDrama {
    fun score(
        eventMs: Double,
        holdMs: Double,
        loudness: Float,
        pitchRatio: Float,
        weights: TarjiDramaWeights = TarjiDramaWeights.GENERIC,
    ): Float {
        val w = weights
        val sustain = ramp(eventMs.toFloat(), w.sustainFromMs, w.sustainToMs)
        val hold = ramp(holdMs.toFloat(), w.holdFromMs, w.holdToMs)
        val loudDb = if (loudness > 0f) 20f * log10(loudness) else -60f
        val semitones = if (pitchRatio > 0f) 12f * log2(pitchRatio) else 0f
        val pitchTrusted = abs(semitones) <= w.pitchLimitSt && loudDb >= w.pitchNeedsLoudDb
        val pitchLift = if (pitchTrusted) ramp(semitones, w.pitchFromSt, w.pitchToSt) else 0f
        val loudLift = ramp(loudDb, w.loudFromDb, w.loudToDb)
        val lift = if (w.pitchShare > 0f) (loudLift + w.pitchShare * pitchLift).coerceIn(0f, 1f)
            else max(loudLift, pitchLift)
        return if (w.heldAndLifted) {
            // Both or neither: a long flat note is not drama, nor is a loud blip.
            (1f - w.hold) * kotlin.math.sqrt(sustain * lift) + w.hold * hold
        } else {
            w.sustain * sustain + w.hold * hold + w.lift * lift
        }
    }

    private fun ramp(x: Float, from: Float, to: Float): Float = ((x - from) / (to - from)).coerceIn(0f, 1f)
}

/**
 * The ranges and weights behind [TarjiDrama] for one reciter. [GENERIC] was
 * set from 26 recordings by 13 reciters; a reciter with his own was fitted to
 * his whole recitation (docs/tarji-detection/hani-drama.md).
 */
data class TarjiDramaWeights(
    val sustainFromMs: Float, val sustainToMs: Float,
    val holdFromMs: Float, val holdToMs: Float,
    val loudFromDb: Float, val loudToDb: Float,
    val pitchFromSt: Float, val pitchToSt: Float,
    val sustain: Float, val hold: Float, val lift: Float,
    /** Score as held-and-lifted (geometric) plus [hold], rather than a weighted sum. */
    val heldAndLifted: Boolean = false,
    /** A pitch reading further off than this is a tracker error, not a lift. */
    val pitchLimitSt: Float = 6f,
    /** Pitch counts only when the voice is at least this much louder too. */
    val pitchNeedsLoudDb: Float = Float.NEGATIVE_INFINITY,
    /** 0: lift is loudness or pitch, whichever is more. Above 0: loudness plus this share of pitch. */
    val pitchShare: Float = 0f,
    /** Events whose detector gain never reaches this are not considered. */
    val minPeak: Float = 0f,
    /** At most this many events per verse, the most dramatic first. */
    val maxPerVerse: Int = Int.MAX_VALUE,
) {
    companion object {
        val GENERIC = TarjiDramaWeights(
            sustainFromMs = 600f, sustainToMs = 1_500f,
            holdFromMs = 1_200f, holdToMs = 3_000f,
            loudFromDb = -2f, loudToDb = 3f,
            pitchFromSt = -1f, pitchToSt = 3f,
            sustain = 0.4f, hold = 0.35f, lift = 0.25f,
        )

        /**
         * Hani Ar-Rifai (reciter 7), fitted to all 6,236 of his verses (31,019
         * detected events) and reviewed independently
         * (docs/tarji-detection/hani-drama.md). Held AND lifted: a pulse of
         * 0.4 s → 1 s, with his voice 1 → 5 dB above the verse's. Pitch is
         * supporting evidence only — within ±4 st and with the voice also
         * louder — because his falling verse cadences read as phantom +5 st
         * lifts. "Hold" is dropped: for him it measures the reciting tone, not
         * a held vowel. At most two moments a verse, of real strength.
         */
        val HANI = TarjiDramaWeights(
            sustainFromMs = 400f, sustainToMs = 1_000f,
            holdFromMs = 0f, holdToMs = 1f,
            loudFromDb = 1f, loudToDb = 5f,
            pitchFromSt = 1f, pitchToSt = 3f,
            sustain = 0f, hold = 0f, lift = 0f,
            heldAndLifted = true,
            pitchLimitSt = 4f,
            pitchNeedsLoudDb = 0.5f,
            pitchShare = 0.5f,
            minPeak = 0.3f,
            maxPerVerse = 2,
        )

        fun forReciter(reciterId: Int): TarjiDramaWeights = if (reciterId == 7) HANI else GENERIC
    }
}

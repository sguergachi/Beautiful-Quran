package com.beautifulquran.tarjilab

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.beautifulquran.playback.Tarji
import com.beautifulquran.ui.reader.InkEngine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Per-reciter detector knobs. Each reciter has a signature — voice, room,
 * and recording chain — so the lab stores one [TarjiLabKnobs] profile per
 * reciter id and writes it onto [InkEngine.tuning] when that reciter is live.
 */
class ReciterTarjiProfiles(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    fun knobsFor(reciterId: Int): TarjiLabKnobs =
        load().profiles[reciterId.toString()] ?: TarjiLabKnobs.fromTuning(InkEngine.tuning)

    fun save(reciterId: Int, knobs: TarjiLabKnobs) {
        val next = load().profiles.toMutableMap()
        next[reciterId.toString()] = knobs
        prefs.edit { putString(KEY, ReciterTarjiProfileBook.encode(ReciterTarjiProfileBook(next))) }
    }

    fun clear(reciterId: Int) {
        val next = load().profiles.toMutableMap()
        next.remove(reciterId.toString())
        if (next.isEmpty()) {
            prefs.edit { remove(KEY) }
        } else {
            prefs.edit { putString(KEY, ReciterTarjiProfileBook.encode(ReciterTarjiProfileBook(next))) }
        }
    }

    /** Whether the live knobs are a profile's; null until the first [applyToEngine]. */
    private var underProfile: Boolean? = null

    /**
     * Apply this reciter's stored knobs onto the live detector. A reciter with
     * none gets the listener's own Ink Lab knobs, never those of the reciter
     * chosen before. Not written to the Ink Lab snapshot: they are his, not
     * the lab's.
     */
    fun applyToEngine(reciterId: Int) {
        val book = load()
        val live = TarjiLabKnobs.fromTuning(InkEngine.tuning)
        // Older versions saved a profile's knobs as the lab's own, so a first look compares.
        val borrowed = underProfile
            ?: (live in book.profiles.values || SHIPPED_TARJI_TUNINGS.any { it.knobs == live })
        val own = if (borrowed) keptOwn() else live
        val stored = book.profiles[reciterId.toString()]
        if (stored != null && !borrowed) {
            prefs.edit {
                // Shipped knobs are not kept, so a later release can still change them.
                if (own == TarjiLabKnobs()) remove(OWN_KEY)
                else putString(OWN_KEY, Json.encodeToString(TarjiLabKnobs.serializer(), own))
            }
        }
        underProfile = stored != null
        val next = stored ?: own
        if (stored != null || next != live) {
            InkEngine.applyReciterTuning(TarjiLabKnobs.applyToTuning(next, InkEngine.tuning))
        }
    }

    /** The Ink Lab knobs a profile last covered, or the shipped ones. */
    private fun keptOwn(): TarjiLabKnobs = prefs.getString(OWN_KEY, null)
        ?.let { runCatching { Json.decodeFromString(TarjiLabKnobs.serializer(), it) }.getOrNull() }
        ?: TarjiLabKnobs()

    private fun load(): ReciterTarjiProfileBook {
        val book = ReciterTarjiProfileBook.decode(prefs.getString(KEY, null) ?: "{}")
        val due = SHIPPED_TARJI_TUNINGS.filterNot { prefs.getBoolean(it.appliedKey, false) }
        if (due.isEmpty()) return book
        // Install each supplied capture's tuning once; later lab edits remain yours.
        val seeded = book.copy(profiles = book.profiles + due.map { it.reciterId.toString() to it.knobs })
        prefs.edit {
            putString(KEY, ReciterTarjiProfileBook.encode(seeded))
            due.forEach { putBoolean(it.appliedKey, true) }
        }
        return seeded
    }

    private companion object {
        const val PREFS = "tarji_profiles"
        const val KEY = "book"
        const val OWN_KEY = "own"
    }
}

/**
 * Exact settings exported in tarji_7_2_14_w16.json (Hani Ar-Rifai). They
 * replace the ones tuned on 1:7 w9 alone, and pulse harder on both captures.
 */
internal val HANI_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.3f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1200f,
    minTremoloDepth = 0.12308814f,
    minPeriodicity = 0.15000004f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_20_114_2_w2.json (Tawfeek As-Sawaigh,
 * ٱلنَّاسِ in 114:2), tuned under the Recording detector.
 */
internal val TAWFEEK_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1154.7185f,
    minTremoloDepth = 0.045600593f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.01f,
    minDrama = 0.36118606f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_24_3_7_w36.json (Fares Abbad, ءَامَنَّا in
 * 3:7).
 */
internal val FARES_ABBAD_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 643.6617f,
    minTremoloDepth = 0.010000005f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.094565704f,
    minDrama = 0.42149037f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_4_5_2_w14.json (Mohamed Siddiq
 * El-Minshawi, ٱلۡقَلَـٰٓئِدَ in 5:2).
 */
internal val MINSHAWI_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.3f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1200f,
    minTremoloDepth = 0.17320012f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.13432698f,
    minDrama = 0.6526212f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Settings exported in tarji_9_37_8_w9.json (Yasser Al-Dosari, جَانِبٖ in
 * 37:8), but for the drama bar: his three quick turns there measure half a
 * second now that a tremble is found from where it begins to where it ends,
 * not the second around it, and score .49 where they scored .57.
 */
internal val DOSARI_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1041.0731f,
    minTremoloDepth = 0.045600593f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.01f,
    minDrama = 0.47f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/**
 * Exact settings exported in tarji_1_2_51_w8.json (Mishary Rashid Alafasy,
 * ٱلۡعِجۡلَ in 2:51, which they keep plain).
 */
internal val ALAFASY_TUNING = TarjiLabKnobs(
    maxTremoloHz = 8.2f,
    minTremoloHz = 2.6999998f,
    holdMinMs = 1200f,
    minTremoloDepth = 0.12308814f,
    minPeriodicity = 0.15000004f,
    minVolume = 0.08432699f,
    minDrama = 0.60122895f,
    maxPitchDrift = 0.3f,
    attackMs = 50f,
    releaseMs = 100f,
    glintBrightness = 2f,
)

/** A tuning a reciter ships with, installed once under [appliedKey]. A new
 * key re-installs it over that reciter's saved profile, once. */
internal class ShippedTarjiTuning(val reciterId: Int, val knobs: TarjiLabKnobs, val appliedKey: String)

internal val SHIPPED_TARJI_TUNINGS = listOf(
    ShippedTarjiTuning(1, ALAFASY_TUNING, "alafasy_2_51_w8_tuning_applied"),
    ShippedTarjiTuning(7, HANI_TUNING, "hani_2_14_w16_tuning_applied"),
    ShippedTarjiTuning(20, TAWFEEK_TUNING, "tawfeek_114_2_w2_tuning_applied"),
    ShippedTarjiTuning(24, FARES_ABBAD_TUNING, "abbad_3_7_w36_tuning_applied"),
    ShippedTarjiTuning(4, MINSHAWI_TUNING, "minshawi_5_2_w14_tuning_applied"),
    ShippedTarjiTuning(9, DOSARI_TUNING, "dosari_37_8_w9_tuning_applied_2"),
)

@Serializable
data class ReciterTarjiProfileBook(
    val profiles: Map<String, TarjiLabKnobs> = emptyMap(),
    /** Books before version 1 used a stock 50% drama threshold. */
    val schema: Int = 1,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun encode(book: ReciterTarjiProfileBook): String =
            json.encodeToString(serializer(), book)

        fun decode(raw: String): ReciterTarjiProfileBook = runCatching {
            val encoded = json.parseToJsonElement(raw).jsonObject
            val book = json.decodeFromJsonElement(serializer(), encoded)
            if ("schema" in encoded) book else book.copy(
                profiles = book.profiles.mapValues { (_, knobs) ->
                    if (knobs.minDrama == 0.5f) knobs.copy(minDrama = Tarji.MIN_DRAMA) else knobs
                },
            )
        }.getOrDefault(ReciterTarjiProfileBook())
    }
}

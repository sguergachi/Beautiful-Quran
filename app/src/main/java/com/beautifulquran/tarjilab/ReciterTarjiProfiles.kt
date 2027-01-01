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
            ?: (live in book.profiles.values || live in RECITER_KNOBS)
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
        ?.takeUnless { it in RECITER_KNOBS }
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

/** A tuning a reciter ships with, installed once under [appliedKey]. A new
 * key re-installs it over that reciter's saved profile, once. */
internal class ShippedTarjiTuning(val reciterId: Int, val knobs: TarjiLabKnobs, val appliedKey: String)

internal val SHIPPED_TARJI_TUNINGS = listOf(
    ShippedTarjiTuning(1, SHIPPED_TARJI_KNOBS.getValue(1), "alafasy_2_51_w8_tuning_applied"),
    ShippedTarjiTuning(7, SHIPPED_TARJI_KNOBS.getValue(7), "hani_2_14_w16_tuning_applied"),
    ShippedTarjiTuning(20, SHIPPED_TARJI_KNOBS.getValue(20), "tawfeek_19_29_w10_tuning_applied"),
    ShippedTarjiTuning(24, SHIPPED_TARJI_KNOBS.getValue(24), "abbad_3_7_w36_tuning_applied"),
    ShippedTarjiTuning(4, SHIPPED_TARJI_KNOBS.getValue(4), "minshawi_5_2_w14_tuning_applied"),
    ShippedTarjiTuning(9, SHIPPED_TARJI_KNOBS.getValue(9), "dosari_4_142_w12_tuning_applied"),
)

/**
 * Tunings a reciter no longer has. The Ink Lab's own save may still hold one, and
 * once its profile is replaced nothing else says whose it was. When a shipped
 * tuning changes, the old one goes here, and the export if it did not ship as is.
 */
internal val RETIRED_TARJI_KNOBS = listOf(
    // As-Sawaigh, from 114:2 w2.
    TAWFEEK_TUNING.copy(holdMinMs = 1154.7185f, minTremoloDepth = 0.045600593f, minVolume = 0.01f, minDrama = 0.36118606f),
    // As-Sawaigh, 19:29 w10 as exported.
    TAWFEEK_TUNING.copy(minDrama = 0.6875132f),
    // Al-Dosari, from 37:8 w9 as shipped.
    DOSARI_TUNING.copy(minVolume = 0.01f, minDrama = 0.47f),
    // Al-Dosari, 37:8 w9 as exported.
    DOSARI_TUNING.copy(minVolume = 0.01f, minDrama = 0.5643923f),
)

/** Every tuning that is, or was, a reciter's and never the listener's own. */
private val RECITER_KNOBS = SHIPPED_TARJI_TUNINGS.map { it.knobs } + RETIRED_TARJI_KNOBS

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

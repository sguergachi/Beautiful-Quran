package com.beautifulquran.tarjilab

import android.content.SharedPreferences
import com.beautifulquran.ui.reader.InkEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A reciter's shimmer settings are his alone: they never stay on for the next voice. */
class ReciterTarjiProfilesTest {
    private val before = InkEngine.captureLabSnapshot()
    private val live get() = TarjiLabKnobs.fromTuning(InkEngine.tuning)

    @Before fun shipped() { InkEngine.applyLabSnapshot(before.copy(), persist = false); InkEngine.tuning = InkEngine.Tuning() }
    @After fun restore() = InkEngine.applyLabSnapshot(before, persist = false)

    @Test
    fun `a reciter with no tuning gets the shipped knobs back`() {
        val profiles = ReciterTarjiProfiles(MemoryPreferences())
        profiles.applyToEngine(DOSARI)
        assertEquals(DOSARI_TUNING, live)
        profiles.applyToEngine(SHATRI)
        assertEquals(TarjiLabKnobs(), live)
    }

    @Test
    fun `the listener's own Ink Lab knobs outlive a tuned reciter, and a restart on him`() {
        val own = TarjiLabKnobs(holdMinMs = 777f, glintBrightness = 1.4f)
        val prefs = MemoryPreferences()
        InkEngine.tuning = TarjiLabKnobs.applyToTuning(own, InkEngine.tuning)
        ReciterTarjiProfiles(prefs).applyToEngine(DOSARI)
        // The app starts again, still on him; then two voices later an untuned one.
        val restarted = ReciterTarjiProfiles(prefs)
        restarted.applyToEngine(DOSARI)
        restarted.applyToEngine(HANI)
        assertEquals(HANI_TUNING, live)
        restarted.applyToEngine(SHATRI)
        assertEquals(own, live)
    }

    @Test
    fun `knobs an older version saved as the lab's own are recognised as a reciter's`() {
        InkEngine.tuning = TarjiLabKnobs.applyToTuning(HANI_TUNING, InkEngine.tuning)
        ReciterTarjiProfiles(MemoryPreferences()).applyToEngine(SHATRI)
        assertEquals(TarjiLabKnobs(), live)
    }

    @Test
    fun `a reciter's replaced tuning is never taken for the listener's own`() {
        // What the released app shipped for As-Sawaigh, and the one tuned on 19:29 in the Lab.
        for ((capture, at) in listOf("tawfeek_114_2_w2_tuned" to 0, "tawfeek_19_29_w10_tuned" to 1)) {
            val old = TarjiLabCodec.decode(javaClass.getResourceAsStream("/tarji/$capture.json")!!
                .bufferedReader().use { it.readText() }).knobs
            assertEquals(old, RETIRED_TARJI_KNOBS[at])
            val prefs = MemoryPreferences()
            // Each start brings the lab's old save back.
            repeat(2) {
                InkEngine.tuning = TarjiLabKnobs.applyToTuning(old, InkEngine.tuning)
                val profiles = ReciterTarjiProfiles(prefs)
                profiles.applyToEngine(TAWFEEK)
                assertEquals(TAWFEEK_TUNING, live)
                profiles.applyToEngine(SHATRI)
                assertEquals(TarjiLabKnobs(), live)
            }
            // Or an earlier build kept it as his own already.
            prefs.edit().putString("own", kotlinx.serialization.json.Json.encodeToString(TarjiLabKnobs.serializer(), old)).apply()
            InkEngine.tuning = TarjiLabKnobs.applyToTuning(TAWFEEK_TUNING, InkEngine.tuning)
            ReciterTarjiProfiles(prefs).applyToEngine(SHATRI)
            assertEquals(TarjiLabKnobs(), live)
        }
    }

    @Test
    fun `Al-Dosari's replaced tuning is never taken for the listener's own`() {
        val exported = TarjiLabCodec.decode(javaClass.getResourceAsStream("/tarji/dosari_37_8_w9_tuned.json")!!
            .bufferedReader().use { it.readText() }).knobs
        val shipped = exported.copy(minDrama = 0.47f)
        assertTrue(shipped in RETIRED_TARJI_KNOBS)
        assertTrue(exported in RETIRED_TARJI_KNOBS)
        for (old in listOf(shipped, exported)) {
            val prefs = MemoryPreferences()
            // The old knobs as the Ink Lab's own save, and live on startup.
            prefs.edit().putString("own", kotlinx.serialization.json.Json.encodeToString(TarjiLabKnobs.serializer(), old)).apply()
            InkEngine.tuning = TarjiLabKnobs.applyToTuning(old, InkEngine.tuning)
            val profiles = ReciterTarjiProfiles(prefs)
            profiles.applyToEngine(DOSARI)
            assertEquals(DOSARI_TUNING, live)
            profiles.applyToEngine(SHATRI)
            assertEquals(TarjiLabKnobs(), live)
        }
        // And the old profile an earlier build stored for him, under its old applied flag.
        val prefs = MemoryPreferences()
        prefs.edit()
            .putString("book", ReciterTarjiProfileBook.encode(ReciterTarjiProfileBook(mapOf("9" to shipped))))
            .putBoolean("dosari_37_8_w9_tuning_applied_2", true)
            .apply()
        val profiles = ReciterTarjiProfiles(prefs)
        profiles.applyToEngine(DOSARI)
        assertEquals(DOSARI_TUNING, live)
        profiles.applyToEngine(SHATRI)
        assertEquals(TarjiLabKnobs(), live)
    }

    private companion object {
        const val TAWFEEK = 20
        const val SHATRI = 14
        const val HANI = 7
        const val DOSARI = 9
    }
}

private class MemoryPreferences : SharedPreferences {
    private val values = HashMap<String, Any?>()
    override fun getAll(): Map<String, *> = values
    override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = values[key] as Boolean? ?: defValue
    override fun getStringSet(key: String, defValues: Set<String>?) = throw UnsupportedOperationException()
    override fun getInt(key: String, defValue: Int) = throw UnsupportedOperationException()
    override fun getLong(key: String, defValue: Long) = throw UnsupportedOperationException()
    override fun getFloat(key: String, defValue: Float) = throw UnsupportedOperationException()
    override fun contains(key: String) = key in values
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private fun put(key: String, value: Any?): SharedPreferences.Editor = apply { values[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun remove(key: String): SharedPreferences.Editor = apply { values.remove(key) }
        override fun clear(): SharedPreferences.Editor = apply { values.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }
}

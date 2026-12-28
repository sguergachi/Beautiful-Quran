package com.beautifulquran.tarjilab

import android.content.SharedPreferences
import com.beautifulquran.ui.reader.InkEngine
import org.junit.After
import org.junit.Assert.assertEquals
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
        profiles.applyToEngine(ALAFASY)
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
        restarted.applyToEngine(ALAFASY)
        assertEquals(own, live)
    }

    @Test
    fun `knobs an older version saved as the lab's own are recognised as a reciter's`() {
        InkEngine.tuning = TarjiLabKnobs.applyToTuning(HANI_TUNING, InkEngine.tuning)
        ReciterTarjiProfiles(MemoryPreferences()).applyToEngine(ALAFASY)
        assertEquals(TarjiLabKnobs(), live)
    }

    private companion object {
        const val ALAFASY = 1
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

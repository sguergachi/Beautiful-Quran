package com.beautifulquran.ui.reader

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.mutableStateOf
import com.beautifulquran.playback.QuietLevels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * What finding pauses costs, on the phone itself (Ink Lab, Sync tab).
 *
 * [timed] keeps a running tally of the CPU the native engine spends on the
 * verses actually played. [measure] reads the battery's own current sensor
 * while the work runs back to back, against the same phone at rest: the
 * difference is the energy the work draws, whichever process does it — a
 * MediaCodec decode runs in the media codec process, out of sight of this
 * app's CPU clock, so only the battery can compare the two fairly.
 */
internal object QuietMeter {
    data class Tally(val verses: Int = 0, val cpuMs: Double = 0.0, val audioMs: Double = 0.0) {
        val cpuMsPerAudioMinute: Double get() = if (audioMs > 0) cpuMs / (audioMs / 60_000.0) else 0.0
    }

    /** The native engine's work on the verses played so far. */
    val tally = mutableStateOf(Tally())

    /** The last verse worked out, for [measure] to fetch and work on: a name, not its audio. */
    @Volatile var sampleUrl: String? = null

    /** [measure]'s progress, then its findings, one line each. */
    val report = mutableStateOf<List<String>>(emptyList())
    val running = mutableStateOf(false)

    /** Runs [block] (its value, and the audio it covered in ms), adding its thread CPU to the tally. */
    fun <T> timed(native: Boolean, block: () -> Pair<T, Double>): T {
        val start = android.os.Debug.threadCpuTimeNanos()
        val (value, audioMs) = block()
        val cpuMs = (android.os.Debug.threadCpuTimeNanos() - start) / 1e6
        // Verses are worked out on several threads at once: add under a lock.
        if (native && audioMs > 0) synchronized(tally) {
            val t = tally.value
            tally.value = Tally(t.verses + 1, t.cpuMs + cpuMs, t.audioMs + audioMs)
        }
        return value
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    private const val SETTLE_MS = 3_000L
    private const val IDLE_MS = 15_000L
    private const val BUSY_MS = 20_000L
    private const val SAMPLE_MS = 100L

    /**
     * Measures both engines on [sampleUrl]'s audio: the phone at rest, the
     * native engine back to back on its own pinned thread, then on any core,
     * at rest again, then a full decode back to back. Keep the
     * phone unplugged, still and on this screen for the 90 s it takes.
     */
    fun measure(context: Context) {
        if (running.value) {
            job?.cancel()
            return
        }
        val app = context.applicationContext
        val url = sampleUrl
        if (url == null) {
            report.value = listOf("Play a verse first: the measurement runs on its audio.")
            return
        }
        val battery = app.getSystemService(BatteryManager::class.java)
        if (battery == null || battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) == Long.MIN_VALUE) {
            report.value = listOf("This phone does not report its battery current.")
            return
        }
        if (battery.isCharging) {
            report.value = listOf("Unplug the phone: charging hides the current the work draws.")
            return
        }
        running.value = true
        job = scope.launch {
            try {
                report.value = listOf("Measuring for about a minute and a half. Keep the phone still on this screen.")
                val bytes = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    runCatching { TarjiVersePulse.verseBytes(app, url) }.getOrNull()
                }
                if (bytes == null) {
                    report.value = listOf("Could not read the last verse's audio.")
                    return@launch
                }
                val voltage = (app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    ?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0).takeIf { it > 0 }?.div(1000.0) ?: 3.85
                val fullJoules = fullJoules(battery, voltage)
                val rest1 = phase(battery, IDLE_MS, "At rest") { 0.0 }
                val levels = QuietLevels.read(bytes)
                val nativeWork = {
                    val read = QuietLevels.read(bytes)
                    if (read != null) EnglishPauses.analyze(read)
                    read?.audioMs ?: 0.0
                }
                // As playback runs it (the engine's pinned thread), then on any core for comparison.
                val native = if (levels == null) null else phase(battery, BUSY_MS, "Native engine", QuietLevels.dispatcher, nativeWork)
                val anyCore = if (levels == null) null else phase(battery, BUSY_MS, "Native, any core", work = nativeWork)
                val rest2 = phase(battery, IDLE_MS, "At rest") { 0.0 }
                val decode = phase(battery, BUSY_MS, "Full decode") {
                    val pcm = TarjiVersePulse.decodeBytes(bytes)
                    if (pcm != null) EnglishPauses.analyze(pcm.pcm, pcm.hopSamples, pcm.hopMs)
                    pcm?.let { it.pcm.size / it.hopSamples * it.hopMs } ?: 0.0
                }
                val restMa = (rest1.ma + rest2.ma) / 2
                report.value = buildList {
                    add("At rest %.0f mA at %.2f V; battery %.0f kJ.".format(restMa, voltage, fullJoules / 1000))
                    native?.let { add(line("Native (${cores(QuietLevels.pinnedCores)})", it, restMa, voltage, fullJoules)) }
                        ?: add("Native engine: not available for this audio.")
                    anyCore?.let { add(line("Native on any core", it, restMa, voltage, fullJoules)) }
                    add(line("Full decode", decode, restMa, voltage, fullJoules))
                    if (native != null && native.audioMs > 0 && decode.audioMs > 0) {
                        val a = joulesPerAudioMinute(native, restMa, voltage)
                        val b = joulesPerAudioMinute(decode, restMa, voltage)
                        if (a > 0 && b > 0) add("Native uses %.0f× less energy per minute of audio.".format(b / a))
                    }
                    add("Back-to-back work keeps a core at full clock; playback's few-millisecond bursts cost no more than this.")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                report.value = listOf("Measurement stopped.")
            } finally {
                running.value = false
            }
        }
    }

    /** A phase's mean discharge current (mA), its length, and the audio its work covered. */
    private class Phase(val ma: Double, val wallMs: Long, val audioMs: Double)

    private suspend fun phase(
        battery: BatteryManager,
        ms: Long,
        name: String,
        on: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
        work: () -> Double,
    ): Phase =
        kotlinx.coroutines.coroutineScope {
            report.value = report.value.take(1) + "$name…"
            var audioMs = 0.0
            var workMs = 0L
            val worker = async(on) {
                val start = System.nanoTime()
                while (isActive && (System.nanoTime() - start) / 1_000_000 < ms) {
                    val done = work()
                    if (done == 0.0) delay(SAMPLE_MS) // at rest
                    audioMs += done
                }
                workMs = (System.nanoTime() - start) / 1_000_000
            }
            val samples = ArrayList<Long>()
            val start = System.nanoTime()
            while ((System.nanoTime() - start) / 1_000_000 < ms) {
                delay(SAMPLE_MS)
                if ((System.nanoTime() - start) / 1_000_000 < SETTLE_MS) continue
                battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                    .takeIf { it != Long.MIN_VALUE && it != 0L }?.let(samples::add)
            }
            worker.await()
            // Discharge reads negative on some phones, positive on others.
            val mean = if (samples.isEmpty()) 0.0 else samples.average()
            Phase(kotlin.math.abs(mean) / 1000.0, workMs, audioMs)
        }

    /** "efficiency cores 0–1" from a CPU bit mask, or "not pinned". */
    private fun cores(mask: Long): String {
        if (mask == 0L) return "not pinned"
        val cpus = (0 until 64).filter { mask and (1L shl it) != 0L }
        return "efficiency cores " + if (cpus.size > 1 && cpus.last() - cpus.first() == cpus.size - 1) {
            "${cpus.first()}–${cpus.last()}"
        } else cpus.joinToString(",")
    }

    private fun joulesPerAudioMinute(p: Phase, restMa: Double, volts: Double): Double {
        if (p.audioMs <= 0) return 0.0
        val watts = (p.ma - restMa).coerceAtLeast(0.0) / 1000.0 * volts
        return watts * (p.wallMs / 1000.0) / (p.audioMs / 60_000.0)
    }

    private fun line(name: String, p: Phase, restMa: Double, volts: Double, fullJoules: Double): String {
        if (p.audioMs <= 0) return "$name: no audio worked through."
        val perMinute = joulesPerAudioMinute(p, restMa, volts)
        val percentPerHour = perMinute * 60 / fullJoules * 100
        val speed = p.audioMs / p.wallMs
        return "$name: +%.0f mA, %.0f× real time, %.2f mJ per audio minute = %s%% of the battery per hour of listening."
            .format(p.ma - restMa, speed, perMinute * 1000, percent(percentPerHour))
    }

    private fun percent(value: Double): String = when {
        value <= 0 -> "under the sensor's resolution: ~0"
        value < 0.0001 -> "%.6f".format(value)
        value < 0.01 -> "%.5f".format(value)
        else -> "%.3f".format(value)
    }

    /** The battery's full energy, from its charge counter and level; a 19 Wh phone if it will not say. */
    private fun fullJoules(battery: BatteryManager, volts: Double): Double {
        val microAh = battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (microAh <= 0 || microAh == Long.MIN_VALUE || level <= 0) return 19.2 * 3600
        return microAh / 1e6 / (level / 100.0) * 3600 * volts
    }
}

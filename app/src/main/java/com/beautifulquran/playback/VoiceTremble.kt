package com.beautifulquran.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where a voice trembles, hop by hop: how fast ([rateHz], 0 where it does not), and in what. */
internal class Trembling(n: Int) {
    val rateHz = FloatArray(n)
    /** One of strength; otherwise one of pitch. One answer for each tremble. */
    val amplitude = BooleanArray(n)
    /** The hop each tremble begins at, −1 outside one. */
    val onset = IntArray(n) { -1 }
}

/**
 * Finds the trembles of a whole recording at once.
 *
 * At every hop, a slow curve and one sinusoid are fitted to the voice around it,
 * at each rate a tremble may have: how much of what the curve leaves the
 * sinusoid explains, for a swing of a size worth seeing, is the evidence. One
 * path is then taken through the recording, between trembling at some rate and
 * not, that gathers the most: starting and changing rate cost, so neither a
 * lone wobble nor one lost cycle decides anything, and where the hops happen to
 * fall hardly matters. Syllables come and go as fast as a tremble does, but by
 * more, and with consonants between them: neither a swing that large nor a
 * window with that much of its note missing is evidence. Rates just outside the band are weighed too, so that a
 * voice moving slower or faster than a tremble is not taken for one ([spill]).
 */
internal object VoiceTremble {
    /**
     * [level] in nepers and pitch in [cents], where [known]; [depth] and
     * [centsDepth] are the swings that count for half.
     */
    fun of(
        level: FloatArray, cents: FloatArray, known: BooleanArray, hopMs: Double,
        minHz: Float, maxHz: Float, depth: Float, centsDepth: Float, checkWanted: () -> Unit = {},
    ): Trembling {
        val n = level.size
        val found = Trembling(n)
        if (n == 0 || minHz >= maxHz) return found
        val steps = (log2(maxHz / minHz) / RATE_STEP).roundToInt().coerceAtLeast(2)
        val waves = Array(steps + 1 + 2 * GUARDS) { k ->
            val octaves = when {
                k < GUARDS -> (k - GUARDS) * GUARD_STEP
                k > GUARDS + steps -> log2(maxHz / minHz) + (k - GUARDS - steps) * GUARD_STEP
                else -> log2(maxHz / minHz) * (k - GUARDS) / steps
            }
            Wave(minHz * Math.pow(2.0, octaves.toDouble()), hopMs)
        }
        val m = waves.size
        val strong = FloatArray(n * m)
        val high = FloatArray(n * m)
        val sung = known.copyOf()
        val near = (BESIDE_MS / hopMs).roundToInt()
        for (i in 0 until n) {
            var top = level[i]
            for (j in maxOf(0, i - near)..minOf(n - 1, i + near)) top = maxOf(top, level[j])
            if (level[i] < top - DIP) for (j in maxOf(0, i - 1)..minOf(n - 1, i + 1)) sung[j] = false
        }
        val levels = filled(level, sung)
        val pitches = filled(cents, sung)
        val swings = FloatArray(n * m)
        for ((line, size, out) in listOf(Triple(levels, depth, strong), Triple(pitches, centsDepth, high))) {
            for (k in 0 until m) {
                checkWanted()
                waves[k].explain(line, sung, size, out, swings, k, m)
            }
            val most = if (out === strong) MOST_LEVEL else MOST_CENTS
            for (i in 0 until n) {
                tame(out, swings, i * m, m, most)
                spill(out, i * m, m)
            }
        }
        val path = path(strong, high, waves, n, (hopMs / 100).toFloat())

        var i = 0
        while (i < n) {
            if (path[i] !in GUARDS..GUARDS + steps) { i++; continue }
            val first = i
            var balance = 0f
            while (i < n && path[i] in GUARDS..GUARDS + steps) {
                balance += strong[i * m + path[i]] - high[i * m + path[i]]
                i++
            }
            var turns = 0.0
            for (hop in first until i) turns += waves[path[hop]].hz * hopMs / 1000
            if (turns < LEAST_TURNS) continue
            // Only a window full of trembling is evidence, so it reaches further than was decided.
            fun beyond(at: Int) = (BEYOND * 1000 / (waves[path[at]].hz * hopMs)).roundToInt()
            var from = first
            while (from > 0 && first - from < beyond(first) && sung[from - 1] && found.onset[from - 1] < 0) from--
            var to = i
            while (to < n && to - i < beyond(i - 1) && sung[to] && path[to] !in GUARDS..GUARDS + steps) to++
            for (hop in from until to) {
                found.rateHz[hop] = waves[path[hop.coerceIn(first, i - 1)]].hz.toFloat()
                found.amplitude[hop] = balance >= 0f
                found.onset[hop] = from
            }
        }
        return found
    }

    /** Takes from all rates alike as the swing at the likeliest of them nears [most]. */
    private fun tame(line: FloatArray, swings: FloatArray, from: Int, m: Int, most: Float) {
        var top = from
        for (k in from until from + m) if (line[k] > line[top]) top = k
        if (line[top] <= 0f) return
        val keep = 1f / (1f + (swings[top] / most).let { it * it * it * it })
        for (k in from until from + m) line[k] *= keep
    }

    /**
     * Takes from the band what only spills into it from outside: from the
     * likeliest rate past either end inward, for as long as the evidence falls. A tremble that rides on a slow
     * glide has a rise of its own, and keeps it.
     */
    private fun spill(line: FloatArray, from: Int, m: Int) {
        for (end in 0..1) {
            fun at(k: Int) = from + if (end == 0) k else m - 1 - k
            var k = 0
            for (g in 1 until GUARDS) if (line[at(g)] > line[at(k)]) k = g
            var before = line[at(k++)]
            while (k < m && line[at(k)] <= before) {
                before = line[at(k)]
                if (k >= GUARDS) line[at(k)] = 0f
                k++
            }
            for (g in 0 until GUARDS) line[at(g)] = 0f
        }
    }

    /** [line] drawn straight across where it is not [known]. */
    private fun filled(line: FloatArray, known: BooleanArray): FloatArray {
        val out = line.copyOf()
        var last = -1
        for (i in 0..line.size) {
            if (i < line.size && !known[i]) continue
            for (j in last + 1 until i) out[j] = when {
                last < 0 && i == line.size -> 0f
                last < 0 -> line[i]
                i == line.size -> line[last]
                else -> line[last] + (line[i] - line[last]) * (j - last) / (i - last)
            }
            last = i
        }
        return out
    }

    /** One rate: a tapered window, and in it a curve (flat, slope, bend) and a sinusoid, all square to each other. */
    private class Wave(val hz: Double, hopMs: Double) {
        private val reach = ((TURNS / hz).coerceIn(SHORTEST, LONGEST) * 1000 / hopMs).toInt().coerceAtLeast(4)
        // The even ones by their right half, the odd by theirs: index 0 is the centre.
        private val taper: FloatArray
        private val flat: FloatArray
        private val bend: FloatArray
        private val slope: FloatArray
        private val cosine: FloatArray
        private val sine: FloatArray
        /** What a swing of 1 comes to along [cosine] and [sine]. */
        private val cosineSize: Double
        private val sineSize: Double

        init {
            val size = reach + 1
            val w = DoubleArray(size) { sqrt(.5 + .5 * cos(PI * it / size)) }
            fun shape(at: (Double) -> Double) = DoubleArray(size) { w[it] * at(it * hopMs / 1000) }
            fun dot(a: DoubleArray, b: DoubleArray): Double {
                var sum = a[0] * b[0]
                for (i in 1 until size) sum += 2 * a[i] * b[i]
                return sum
            }
            fun square(a: DoubleArray, vararg to: DoubleArray): Double {
                for (b in to) { val along = dot(a, b); for (i in a.indices) a[i] -= along * b[i] }
                val long = sqrt(dot(a, a))
                for (i in a.indices) a[i] /= long
                return long
            }
            // The sound is tapered as the shapes are.
            fun DoubleArray.floats() = FloatArray(size) { (this[it] * w[it]).toFloat() }
            val f = shape { 1.0 }.also { square(it) }
            val b = shape { it * it }.also { square(it, f) }
            val s = shape { it }.also { square(it) }
            val c = shape { cos(2 * PI * hz * it) }
            cosineSize = square(c, f, b)
            val z = shape { sin(2 * PI * hz * it) }
            sineSize = square(z, s)
            taper = FloatArray(size) { (w[it] * w[it]).toFloat() }
            flat = f.floats(); bend = b.floats(); slope = s.floats(); cosine = c.floats(); sine = z.floats()
        }

        fun explain(line: FloatArray, known: BooleanArray, size: Float, out: FloatArray, swings: FloatArray, column: Int, columns: Int) {
            val n = line.size
            var heard = 0
            for (i in 0 until minOf(reach, n)) if (known[i]) heard++
            val need = KNOWN * (2 * reach + 1)
            for (i in 0 until n) {
                if (i + reach < n && known[i + reach]) heard++
                if (i - reach - 1 >= 0 && known[i - reach - 1]) heard--
                if (heard < need) continue
                val here = line[i]
                var all = 0f; var f = 0f; var b = 0f; var s = 0f; var c = 0f; var z = 0f
                for (j in 1..reach) {
                    val after = line[minOf(i + j, n - 1)] - here
                    val before = line[maxOf(i - j, 0)] - here
                    val even = after + before
                    val odd = after - before
                    all += taper[j] * (after * after + before * before)
                    f += flat[j] * even; b += bend[j] * even; c += cosine[j] * even
                    s += slope[j] * odd; z += sine[j] * odd
                }
                val left = all - f * f - b * b - s * s
                if (left <= 1e-9f) continue
                val share = ((c * c + z * z) / left).coerceAtMost(1f)
                val swing = hypot(c / cosineSize, z / sineSize).toFloat()
                out[i * columns + column] = share * swing * swing / (swing * swing + size * size)
                swings[i * columns + column] = swing
            }
        }
    }

    /** The best path: for each hop its rate, or −1. [tenths] of a second in a hop. */
    private fun path(strong: FloatArray, high: FloatArray, waves: Array<Wave>, n: Int, tenths: Float): IntArray {
        val m = waves.size
        val change = FloatArray(m) { if (it == 0) 0f else RATE_COST * log2((waves[it].hz / waves[it - 1].hz).toFloat()) }
        val from = ByteArray(n * (m + 1))
        var was = FloatArray(m + 1) { if (it == m) 0f else -1e9f }
        var now = FloatArray(m + 1)
        for (i in 0 until n) {
            var top = 0
            for (k in 1 until m) if (was[k] > was[top]) top = k
            for (k in 0 until m) {
                var best = was[k]
                var source = k
                var cost = 0f
                for (j in k - 1 downTo maxOf(0, k - 3)) {
                    cost += change[j + 1]
                    if (was[j] - cost > best) { best = was[j] - cost; source = j }
                }
                cost = 0f
                for (j in k + 1..minOf(m - 1, k + 3)) {
                    cost += change[j]
                    if (was[j] - cost > best) { best = was[j] - cost; source = j }
                }
                if (was[m] - TURN > best) { best = was[m] - TURN; source = m }
                now[k] = best + (maxOf(strong[i * m + k], high[i * m + k]) - EVEN) * tenths
                from[i * (m + 1) + k] = source.toByte()
            }
            val rests = was[top] - TURN
            now[m] = maxOf(was[m], rests)
            from[i * (m + 1) + m] = (if (rests > was[m]) top else m).toByte()
            val swap = was; was = now; now = swap
        }
        var at = 0
        for (k in 1..m) if (was[k] > was[at]) at = k
        return IntArray(n).also {
            for (i in n - 1 downTo 0) { it[i] = if (at == m) -1 else at; at = from[i * (m + 1) + at].toInt() }
        }
    }

    /** Half a window, in turns of the rate it is for, and its bounds in seconds. */
    private const val TURNS = 1.1
    private const val SHORTEST = .17
    private const val LONGEST = .75
    /** The turns a tremble is taken to go on for past where it was decided. */
    private const val BEYOND = .5
    /** The evidence at which trembling and not are as likely. */
    private const val EVEN = .6f
    /** What starting costs, and stopping: this many tenths of a second of evidence. */
    private const val TURN = .3f
    /** What an octave's change of rate costs. */
    private const val RATE_COST = 6f
    /** The octaves between rates. */
    private const val RATE_STEP = .1f
    /** Rates weighed past either end of the band, and the octaves between them. */
    private const val GUARDS = 2
    private const val GUARD_STEP = .12f
    /** Fewer returns than this are a turn of the melody. */
    private const val LEAST_TURNS = 2.0
    /** Swings (nepers, cents) past which it is syllables that come and go, not one note that trembles. */
    private const val MOST_LEVEL = .4f
    private const val MOST_CENTS = 100f
    /** This far (nepers) under the voice within [BESIDE_MS], a consonant or the room is heard, not the note. */
    private const val DIP = 1f
    private const val BESIDE_MS = 200.0
    /** The share of a window in which the note has to be heard. */
    private const val KNOWN = .75f
}

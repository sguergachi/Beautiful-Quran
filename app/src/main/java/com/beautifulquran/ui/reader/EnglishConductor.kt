package com.beautifulquran.ui.reader

import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.AudibleSilence
import kotlin.math.exp
import kotlin.math.roundToLong

/**
 * The English leaf's conductor: one verse's wash, re-timed as a whole so the
 * light runs on from word to word instead of starting and stopping.
 *
 * The plan says where the edge should be at each media time. Some plans (a
 * gloss given a fraction of its Arabic owner's period, an occurrence clock)
 * ink a word quickly and then stand still. Between each pair of stops (the
 * voice's start, the plan's end, every real pause and every stretch the
 * reciter repeats), the conductor draws the straightest monotone path that
 * never leaves the plan by more than a tolerance in time: a taut string through
 * a tube `[plan(t − τ), plan(t + τ)]`. The path is exact at every stop, the
 * tube narrows to nothing as a stop nears (so the plan's own ease into and out
 * of a pause survives), and no word is ever more than τ from its planned time.
 *
 * Each phrase gets its own τ, the smallest of [ENGLISH_CONDUCTOR_TOLERANCES_MS]
 * under which the *drawn* light (creep ramps trailing the edge, as the glow
 * themes draw them) stands still less than [ENGLISH_CONDUCTOR_IDLE_TARGET] of
 * the time. A phrase whose plan already flows keeps τ = 0 and is untouched.
 *
 * Then the pace is given inertia: within [ENGLISH_CONDUCTOR_INERTIA_MS] of the
 * plan everywhere (narrowing to the plan at each stop, as above), the path
 * becomes a damped spline ([englishInertia]), so the light's speed changes
 * gradually, gathering and settling like a mass rather than switching at every
 * word and tajweed beat. It never leaves that bound, so it stays on the voice.
 *
 * The result is a time warp, media time → plan time ([presentedMs]), so every
 * consumer of the plan (glow cover, glimmer, Paper's liquid ink and its drying
 * clocks) reads the same re-timed verse with no change of its own.
 * See docs/ENGLISH_PACING.md §10.
 */
internal class EnglishConductor(
    private val startMs: Long,
    private val stepMs: Long,
    /** Plan time at each grid step from [startMs]. */
    private val warp: FloatArray,
    /** Each phrase's chosen tolerance, for diagnostics and tests. */
    val phrases: List<EnglishConductedPhrase>,
) {
    /** The plan time to present at media [positionMs]; outside the verse, the time itself. */
    fun presentedMs(positionMs: Long): Long {
        val x = (positionMs - startMs).toFloat() / stepMs
        if (x <= 0f || x >= warp.lastIndex) return positionMs
        val i = x.toInt()
        return (warp[i] + (warp[i + 1] - warp[i]) * (x - i)).roundToLong()
    }
}

/** One phrase between stops: its tolerance, and how much its drawn light stalls as planned and as conducted. */
internal data class EnglishConductedPhrase(
    val startMs: Long, val endMs: Long, val toleranceMs: Float, val idle: Float, val planIdle: Float,
)

/** How far, in media ms, a phrase may move a word from its planned time, gentlest first. */
internal val ENGLISH_CONDUCTOR_TOLERANCES_MS = floatArrayOf(0f, 100f, 150f, 200f)

/**
 * How far, in media ms, the pace's inertia may carry the light from its planned
 * time (0 is no inertia). The smoothing it bounds reaches [INERTIA_LENGTH_SHARE]
 * of it ([englishInertia]).
 */
internal const val ENGLISH_CONDUCTOR_INERTIA_MS = 150f
private const val INERTIA_LENGTH_SHARE = 1f
private const val INERTIA_ROUNDS = 16

/** Past a stall's own tolerance the tube closes back onto the plan over this long. */
private const val STALL_TAPER_MS = 150f

/** Share of a phrase's drawn light allowed below a quarter of its mean speed. */
internal const val ENGLISH_CONDUCTOR_IDLE_TARGET = .02f

private const val GRID_MS = 20L

/** Speed is read over this many grid steps (140 ms), stalls in windows of [WINDOW] steps (600 ms). */
private const val SPAN = 7
private const val WINDOW = 30

/** Windows this close to a stop are not scored: there the path is the plan's on purpose. */
private const val STOP_MARGIN_MS = 300L

/** The taut path's corners are rounded over this σ, inside the tube. */
private const val CORNER_SIGMA_MS = 60f

/**
 * The media instants the conductor never moves across: where the voice starts,
 * where the plan ends, each end of a real pause, and each end of a stretch the
 * reciter repeats (the English first pass holds through a repeat).
 */
internal fun englishConductorStops(
    voiceStartMs: Long,
    planEndMs: Long,
    silence: List<AudibleSilence>,
    repeats: List<LongRange> = emptyList(),
): LongArray = buildList {
    add(voiceStartMs)
    add(planEndMs)
    silence.filter { it.endMs - it.startMs >= ENGLISH_PAUSE_MS }.forEach { add(it.startMs); add(it.endMs) }
    repeats.forEach { add(it.first); add(it.last) }
}.filter { it in voiceStartMs..planEndMs }.distinct().sorted().toLongArray()

/** Media spans in which the reciter is re-saying words already reached (a backward or same-word repeat). */
internal fun englishRepeatSpans(segments: List<Segment>): List<LongRange> {
    var highWater = Int.MIN_VALUE
    val spans = ArrayList<LongRange>()
    for (segment in segments.sortedBy { it.startMs }) {
        if (segment.position <= highWater) {
            val previous = spans.lastOrNull()
            if (previous != null && segment.startMs <= previous.last) {
                spans[spans.lastIndex] = previous.first..maxOf(previous.last, segment.endMs)
            } else spans += segment.startMs..segment.endMs
        }
        highWater = maxOf(highWater, segment.position)
    }
    return spans
}

/**
 * The straightest path from `(0, from)` to `(n, to)` that stays within
 * `[lower[i], upper[i]]` at every step i (a taut string through a tube).
 * Greedy funnel: extend one straight segment while some slope still fits
 * every bound seen; when none does, bend at the bound that closed the funnel.
 */
internal fun englishTautString(lower: FloatArray, upper: FloatArray, from: Float, to: Float): FloatArray {
    val n = lower.lastIndex
    val out = FloatArray(n + 1)
    out[0] = from
    if (n == 0) return out
    var start = 0
    var ys = from
    while (start < n) {
        var minSlope = Float.NEGATIVE_INFINITY
        var maxSlope = Float.POSITIVE_INFINITY
        var kLow = start
        var kHigh = start
        var end = -1
        var yEnd = 0f
        var j = start + 1
        while (j <= n) {
            val lo = if (j == n) to else lower[j]
            val hi = if (j == n) to else upper[j]
            val d = (j - start).toFloat()
            val sLo = (lo - ys) / d
            val sHi = (hi - ys) / d
            if (sLo > maxSlope) { end = kHigh; yEnd = ys + maxSlope * (kHigh - start); break }
            if (sHi < minSlope) { end = kLow; yEnd = ys + minSlope * (kLow - start); break }
            if (sLo > minSlope) { minSlope = sLo; kLow = j }
            if (sHi < maxSlope) { maxSlope = sHi; kHigh = j }
            j++
        }
        if (end < 0) { end = n; yEnd = to }
        for (k in start + 1..end) out[k] = ys + (yEnd - ys) * (k - start) / (end - start)
        start = end
        ys = yEnd
    }
    return out
}

private fun smootherstep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * c * (c * (c * 6f - 15f) + 10f)
}

/**
 * Total drawn light along a reading path in *letters*: each word a creep ramp
 * trailing the edge ([englishTrailedWordProgress]), as the glow themes draw it.
 * Letters, not printed characters: the plan crosses a blank in no time, so in
 * characters it jumps at every word, and a path smoothed across that jump has
 * no plan time to present (it held before each space, then leapt). With no
 * printed words the edge itself stands in.
 */
private class LightModel(private val words: List<IntRange>) {
    private val widths = englishWordTrails(words) { _, _ -> true }.let { t -> FloatArray(words.size) { t[words[it].first]?.width ?: 0f } }
    private val starts = IntArray(words.size) { words[it].first }
    private val before = IntArray(words.size + 1).also { counts ->
        for (i in words.indices) counts[i + 1] = counts[i] + words[i].count()
    }
    private val reach = IntArray(words.size).also { r ->
        // How many earlier words may still be lighting at a word's start.
        for (i in words.indices) {
            var k = i
            while (k > 0 && before[k] + widths[k - 1] > before[i]) k--
            r[i] = i - k
        }
    }

    /** Printed character edge -> letters inked before it (blanks count nothing). */
    fun letters(edge: Float): Float {
        if (words.isEmpty()) return edge
        val w = lastAtOrBefore(starts, edge)
        if (w < 0) return 0f
        return before[w] + minOf(edge - starts[w], words[w].count().toFloat())
    }

    fun light(letters: Float): Float {
        if (words.isEmpty()) return letters
        var hi = words.size - 1
        var lo = 0
        var last = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (before[mid] <= letters) { last = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (last < 0) return 0f
        val first = (last - reach[last] - 1).coerceAtLeast(0)
        var total = before[first].toFloat()
        for (w in first..last) {
            val n = words[w].count()
            val p = ((letters - before[w]) / (n + widths[w])).coerceIn(0f, 1f)
            if (p >= 1f) { total += n; continue }
            if (p <= 0f) continue
            val f = englishCreepFeather(n)
            for (letter in 0 until n) total += smootherstep((p * (1f + f) - (letter + .5f) / n) / f)
        }
        return total
    }

    private fun lastAtOrBefore(values: IntArray, at: Float): Int {
        var lo = 0
        var hi = values.size - 1
        var last = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (values[mid] <= at) { last = mid; lo = mid + 1 } else hi = mid - 1
        }
        return last
    }
}

/** Share of a phrase's scored windows where the light moves below a quarter of the window's mean. */
private fun idleShare(light: FloatArray, from: Int, to: Int): Float {
    val margin = (STOP_MARGIN_MS / GRID_MS).toInt()
    val a = from + margin
    val b = to - margin - SPAN
    if (b - a < WINDOW) return 0f
    var windows = 0
    var idle = 0f
    var at = a
    while (at + WINDOW <= b) {
        var mean = 0f
        for (i in at until at + WINDOW) mean += light[i + SPAN] - light[i]
        mean /= WINDOW
        if (mean > 1e-4f) {
            var slow = 0
            for (i in at until at + WINDOW) if (light[i + SPAN] - light[i] < mean * .25f) slow++
            windows++
            idle += slow.toFloat() / WINDOW
        }
        at += 3
    }
    return if (windows == 0) 0f else idle / windows
}

/**
 * Conducts one verse. [planEdge] is the plan's edge (0..1 of [length] printed
 * characters) at a media time; [words] are the printed words in those
 * characters. Returns null when there is nothing to conduct.
 */
internal fun englishConduct(
    startMs: Long,
    endMs: Long,
    stops: LongArray,
    words: List<IntRange>,
    length: Int,
    inertiaMs: Float = ENGLISH_CONDUCTOR_INERTIA_MS,
    planEdge: (Long) -> Float,
): EnglishConductor? {
    if (endMs - startMs < 4 * GRID_MS || length <= 0) return null
    val count = ((endMs - startMs) / GRID_MS).toInt() + 1
    val inertia = inertiaMs.coerceAtLeast(0f)
    val maxTau = maxOf(ENGLISH_CONDUCTOR_TOLERANCES_MS.last(), inertia)
    val pad = (maxTau / GRID_MS).toInt() + 2
    val model = LightModel(words)
    // The plan, sampled once on a padded grid and held monotone, in letters (a
    // blank is crossed in no time, so in letters the plan is continuous).
    val plan = FloatArray(count + 2 * pad)
    for (i in plan.indices) {
        plan[i] = model.letters(planEdge(startMs + (i - pad) * GRID_MS) * length)
        if (i > 0 && plan[i] < plan[i - 1]) plan[i] = plan[i - 1]
    }
    fun planAt(index: Float): Float {
        val x = (index + pad).coerceIn(0f, plan.lastIndex.toFloat())
        val i = x.toInt().coerceAtMost(plan.lastIndex - 1)
        return plan[i] + (plan[i + 1] - plan[i]) * (x - i)
    }
    val path = FloatArray(count) { plan[it + pad] }
    val tolerance = FloatArray(count)
    val marks = (stops.map { ((it - startMs) / GRID_MS).toInt().coerceIn(0, count - 1) } + listOf(0, count - 1))
        .distinct().sorted()
    val phrases = ArrayList<EnglishConductedPhrase>()
    val light = FloatArray(count)
    // Where the plan's own drawn light stalls (below a quarter of its local mean
    // speed). The tube opens only around these: everywhere else the path *is*
    // the plan, so the voice's timing and the reciter's tempo (a slow madd, a
    // quick run of short letters) are kept exactly; only the dead stops between
    // words are bridged.
    val planLight = FloatArray(count) { model.light(plan[it + pad]) }
    val stallDistance = stallDistances(planLight)
    val taper = STALL_TAPER_MS / GRID_MS
    /** The stall-local tube's half-width, in steps, at [k] of a phrase of [n] from [from]. */
    fun stallReach(from: Int, n: Int, k: Int, steps: Float): Float {
        // Open only near a stall, and narrow to the plan itself as either stop nears.
        val near = stallDistance[from + k]
        val open = when {
            near <= steps -> 1f
            near >= steps + taper -> 0f
            else -> 1f - (near - steps) / taper
        }
        return minOf(steps * open, minOf(k, n - k) / 2f)
    }
    for ((from, to) in marks.zipWithNext()) {
        if (to - from < 2 || plan[to + pad] - plan[from + pad] < .01f) continue
        val n = to - from
        var best: FloatArray? = null
        var bestTau = 0f
        var bestIdle = Float.MAX_VALUE
        var planIdle = 0f
        for (tau in ENGLISH_CONDUCTOR_TOLERANCES_MS) {
            val steps = tau / GRID_MS
            val candidate = if (tau == 0f) FloatArray(n + 1) { plan[from + it + pad] } else {
                val lower = FloatArray(n + 1)
                val upper = FloatArray(n + 1)
                for (k in 0..n) {
                    val reach = stallReach(from, n, k, steps)
                    lower[k] = planAt(from + k - reach)
                    upper[k] = planAt(from + k + reach)
                }
                val taut = englishTautString(lower, upper, plan[from + pad], plan[to + pad])
                roundCorners(taut, lower, upper)
            }
            for (k in 0..n) light[from + k] = model.light(candidate[k])
            val idle = idleShare(light, from, to)
            if (tau == 0f) planIdle = idle
            if (idle < bestIdle - .001f) { best = candidate; bestTau = tau; bestIdle = idle }
            if (idle <= ENGLISH_CONDUCTOR_IDLE_TARGET) break
        }
        var chosen = best ?: continue
        if (inertia > 0f) {
            // Inertia: the pace changes gradually everywhere, within the inertia
            // bound (or the stall tube, where wider), exact at both stops.
            val steps = inertia / GRID_MS
            val lower = FloatArray(n + 1)
            val upper = FloatArray(n + 1)
            for (k in 0..n) {
                val reach = maxOf(stallReach(from, n, k, bestTau / GRID_MS), minOf(steps, minOf(k, n - k) / 2f))
                lower[k] = planAt(from + k - reach)
                upper[k] = planAt(from + k + reach)
            }
            chosen = englishInertia(chosen, lower, upper, inertia * INERTIA_LENGTH_SHARE / GRID_MS)
        }
        val reachMs = maxOf(bestTau, inertia)
        for (k in 0..n) { path[from + k] = chosen[k]; tolerance[from + k] = reachMs }
        phrases += EnglishConductedPhrase(startMs + from * GRID_MS, startMs + to * GRID_MS, bestTau, bestIdle, planIdle)
    }
    if (inertia == 0f && phrases.none { it.toleranceMs > 0f }) {
        return EnglishConductor(startMs, GRID_MS, FloatArray(count) { (startMs + it * GRID_MS).toFloat() }, phrases)
    }
    // Media time -> plan time: the earliest plan time whose edge is the path's,
    // searched only within the phrase's tolerance (so a word is never moved further).
    val warp = FloatArray(count)
    for (i in 0 until count) {
        val t = (startMs + i * GRID_MS).toFloat()
        val target = path[i]
        if (tolerance[i] == 0f || kotlin.math.abs(target - plan[i + pad]) < 1e-4f) { warp[i] = t; continue }
        val reach = (tolerance[i] / GRID_MS).toInt() + 1
        var lo = (i + pad - reach).coerceAtLeast(0)
        var hi = (i + pad + reach).coerceAtMost(plan.lastIndex)
        if (plan[hi] < target) { warp[i] = t + (hi - i - pad) * GRID_MS; continue }
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (plan[mid] >= target) hi = mid else lo = mid + 1
        }
        val j = lo
        val at = if (j == 0 || plan[j] == plan[j - 1]) j.toFloat()
            else (j - 1) + (target - plan[j - 1]) / (plan[j] - plan[j - 1])
        warp[i] = startMs + (at - pad) * GRID_MS
    }
    for (i in 1 until count) if (warp[i] < warp[i - 1]) warp[i] = warp[i - 1]
    return EnglishConductor(startMs, GRID_MS, warp, phrases)
}

/**
 * Grid steps from each sample to the nearest stall of [light]: a sample whose
 * speed (over [SPAN] steps) is below a quarter of the mean over the [WINDOW]
 * centred on it. Infinity where nothing stalls.
 */
private fun stallDistances(light: FloatArray): FloatArray {
    val n = light.size
    val stalled = BooleanArray(n)
    val half = WINDOW / 2
    for (i in 0 until n - SPAN) {
        val a = (i - half).coerceAtLeast(0)
        val b = (i + half).coerceAtMost(n - 1 - SPAN)
        if (b - a < SPAN) continue
        val mean = (light[b + SPAN] - light[a]) / (b - a + SPAN)
        if (mean <= 1e-4f) continue
        stalled[i] = (light[i + SPAN] - light[i]) / SPAN < mean * .25f
    }
    val distance = FloatArray(n) { Float.POSITIVE_INFINITY }
    var last = Float.NEGATIVE_INFINITY
    for (i in 0 until n) { if (stalled[i]) last = i.toFloat(); distance[i] = i - last }
    last = Float.POSITIVE_INFINITY
    for (i in n - 1 downTo 0) { if (stalled[i]) last = i.toFloat(); distance[i] = minOf(distance[i], last - i) }
    return distance
}

/**
 * Gives [path] inertia: a damped spline through it, minimising
 * `Σ w·(x − path)² + λ·Σ (x[k−1] − 2x[k] + x[k+1])²`, so the light's speed (and
 * its change) is continuous, gathering and settling like a mass. λ is
 * `length⁴`, [length] in grid steps the reach of its smoothing. Where the
 * result would leave [lower, upper] its weight there is raised and it is solved
 * again, so the spline stiffens only where it must and has no kink at the
 * bound. Both ends are pinned. Monotone by a final running maximum.
 */
internal fun englishInertia(path: FloatArray, lower: FloatArray, upper: FloatArray, length: Float): FloatArray {
    val n = path.size
    if (length <= 0f || n < 5) return path
    val lambda = (length.toDouble()).let { it * it * it * it }
    val weight = DoubleArray(n) { 1.0 }
    weight[0] = 1e12
    weight[n - 1] = 1e12
    var x = DoubleArray(n)
    for (round in 0 until INERTIA_ROUNDS) {
        x = dampedSpline(path, weight, lambda)
        var out = false
        for (i in 1 until n - 1) {
            if (x[i] < lower[i] - 1e-4 || x[i] > upper[i] + 1e-4) { weight[i] *= 8.0; out = true }
        }
        if (!out) break
    }
    val result = FloatArray(n) { x[it].toFloat().coerceIn(lower[it], upper[it]) }
    result[0] = path[0]
    result[n - 1] = path[n - 1]
    for (i in 1 until n) if (result[i] < result[i - 1]) result[i] = result[i - 1]
    return result
}

/** Solves `(W + λ·DᵀD) x = W·p` (D the second difference): a banded Cholesky, O(n). */
private fun dampedSpline(p: FloatArray, w: DoubleArray, lambda: Double): DoubleArray {
    val n = p.size
    val a0 = DoubleArray(n) { w[it] }
    val a1 = DoubleArray(n) // A[i][i + 1]
    val a2 = DoubleArray(n) // A[i][i + 2]
    for (j in 1 until n - 1) {
        a0[j - 1] += lambda; a0[j] += 4 * lambda; a0[j + 1] += lambda
        a1[j - 1] -= 2 * lambda; a1[j] -= 2 * lambda
        a2[j - 1] += lambda
    }
    val d = DoubleArray(n)
    val e = DoubleArray(n)
    val f = DoubleArray(n)
    for (i in 0 until n) {
        f[i] = if (i >= 2) a2[i - 2] / d[i - 2] else 0.0
        e[i] = if (i >= 1) (a1[i - 1] - (if (i >= 2) f[i] * e[i - 1] else 0.0)) / d[i - 1] else 0.0
        d[i] = kotlin.math.sqrt(a0[i] - e[i] * e[i] - f[i] * f[i])
    }
    val y = DoubleArray(n)
    for (i in 0 until n) {
        var v = w[i] * p[i]
        if (i >= 1) v -= e[i] * y[i - 1]
        if (i >= 2) v -= f[i] * y[i - 2]
        y[i] = v / d[i]
    }
    val x = DoubleArray(n)
    for (i in n - 1 downTo 0) {
        var v = y[i]
        if (i + 1 < n) v -= e[i + 1] * x[i + 1]
        if (i + 2 < n) v -= f[i + 2] * x[i + 2]
        x[i] = v / d[i]
    }
    return x
}

/** Rounds the taut path's corners (σ [CORNER_SIGMA_MS]) without leaving the tube or running backward. */
private fun roundCorners(path: FloatArray, lower: FloatArray, upper: FloatArray): FloatArray {
    val sigma = CORNER_SIGMA_MS / GRID_MS
    val reach = (2 * sigma).toInt()
    val weights = FloatArray(2 * reach + 1) { exp(-.5f * ((it - reach) / sigma).let { x -> x * x }) }
    val out = FloatArray(path.size)
    for (i in path.indices) {
        var sum = 0f
        var weight = 0f
        for (k in -reach..reach) {
            val j = (i + k).coerceIn(0, path.lastIndex)
            sum += weights[k + reach] * path[j]
            weight += weights[k + reach]
        }
        out[i] = (sum / weight).coerceIn(lower[i], upper[i])
    }
    out[0] = path[0]
    out[out.lastIndex] = path[path.lastIndex]
    for (i in 1 until out.size) if (out[i] < out[i - 1]) out[i] = out[i - 1]
    return out
}

/**
 * [plan] with its conductor: the stops are the voice's start, the plan's end,
 * each real pause and each repeated stretch of [segments]; [readingText] gives
 * the printed words the light is scored on. Pure and thread-safe: the leaf
 * builds it off the main thread.
 */
internal fun englishConductedPlan(
    plan: EnglishWashPlan,
    voiceStartMs: Long,
    silence: List<AudibleSilence>,
    segments: List<Segment>,
    readingText: String?,
    inertiaMs: Float = ENGLISH_CONDUCTOR_INERTIA_MS,
): EnglishWashPlan {
    if (plan.spans.isEmpty() || plan.spans.any { plan.windows[it.position] == null }) return plan
    val start = maxOf(voiceStartMs, plan.windows.values.minOf { it.startMs })
    val end = plan.windows.values.maxOf { it.endMs }
    val stops = englishConductorStops(start, end, silence, englishRepeatSpans(segments))
    val text = readingText.orEmpty()
    val words = Regex("\\S+").findAll(text).map { it.range }.toList()
    val length = if (words.isEmpty()) 1000 else text.length
    val conductor = englishConduct(start, end, stops, words, length, inertiaMs) { englishWashThrough(plan, it) ?: 1f }
    return plan.copy(conductor = conductor)
}

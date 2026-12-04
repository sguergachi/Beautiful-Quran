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
 * Total drawn light along an edge path (in printed characters): each word a
 * creep ramp trailing the edge ([englishTrailedWordProgress]), as the glow
 * themes draw it. With no printed words the edge itself stands in.
 */
private class LightModel(private val words: List<IntRange>) {
    private val trails = englishWordTrails(words) { _, _ -> true }
    private val starts = IntArray(words.size) { words[it].first }
    private val before = IntArray(words.size + 1).also { counts ->
        for (i in words.indices) counts[i + 1] = counts[i] + words[i].count()
    }
    private val reach = IntArray(words.size).also { r ->
        // How many earlier words may still be lighting at a word's start.
        for (i in words.indices) {
            var k = i
            while (k > 0 && words[k - 1].last + 1 + (trails[words[k - 1].first] ?: 0f) > words[i].first) k--
            r[i] = i - k
        }
    }

    fun light(edge: Float): Float {
        if (words.isEmpty()) return edge
        var hi = starts.size - 1
        var lo = 0
        var last = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (starts[mid] <= edge) { last = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (last < 0) return 0f
        val first = (last - reach[last] - 1).coerceAtLeast(0)
        var total = before[first].toFloat()
        for (w in first..last) {
            val word = words[w]
            val n = word.count()
            val p = englishTrailedWordProgress(edge, word, trails[word.first] ?: 0f)
            if (p >= 1f) { total += n; continue }
            if (p <= 0f) continue
            val f = englishCreepFeather(n)
            for (letter in 0 until n) total += smootherstep((p * (1f + f) - (letter + .5f) / n) / f)
        }
        return total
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
    planEdge: (Long) -> Float,
): EnglishConductor? {
    if (endMs - startMs < 4 * GRID_MS || length <= 0) return null
    val count = ((endMs - startMs) / GRID_MS).toInt() + 1
    val maxTau = ENGLISH_CONDUCTOR_TOLERANCES_MS.last()
    val pad = (maxTau / GRID_MS).toInt() + 2
    // The plan, sampled once on a padded grid and held monotone, in characters.
    val plan = FloatArray(count + 2 * pad)
    for (i in plan.indices) {
        plan[i] = planEdge(startMs + (i - pad) * GRID_MS) * length
        if (i > 0 && plan[i] < plan[i - 1]) plan[i] = plan[i - 1]
    }
    fun planAt(index: Float): Float {
        val x = (index + pad).coerceIn(0f, plan.lastIndex.toFloat())
        val i = x.toInt().coerceAtMost(plan.lastIndex - 1)
        return plan[i] + (plan[i + 1] - plan[i]) * (x - i)
    }
    val model = LightModel(words)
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
                val taper = STALL_TAPER_MS / GRID_MS
                for (k in 0..n) {
                    // Open only near a stall, and narrow to the plan itself as either stop nears.
                    val near = stallDistance[from + k]
                    val open = when {
                        near <= steps -> 1f
                        near >= steps + taper -> 0f
                        else -> 1f - (near - steps) / taper
                    }
                    val reach = minOf(steps * open, minOf(k, n - k) / 2f)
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
        val chosen = best ?: continue
        for (k in 0..n) { path[from + k] = chosen[k]; tolerance[from + k] = bestTau }
        phrases += EnglishConductedPhrase(startMs + from * GRID_MS, startMs + to * GRID_MS, bestTau, bestIdle, planIdle)
    }
    if (phrases.none { it.toleranceMs > 0f }) {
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
): EnglishWashPlan {
    if (plan.spans.isEmpty() || plan.spans.any { plan.windows[it.position] == null }) return plan
    val start = maxOf(voiceStartMs, plan.windows.values.minOf { it.startMs })
    val end = plan.windows.values.maxOf { it.endMs }
    val stops = englishConductorStops(start, end, silence, englishRepeatSpans(segments))
    val text = readingText.orEmpty()
    val words = Regex("\\S+").findAll(text).map { it.range }.toList()
    val length = if (words.isEmpty()) 1000 else text.length
    val conductor = englishConduct(start, end, stops, words, length) { englishWashThrough(plan, it) ?: 1f }
    return plan.copy(conductor = conductor)
}

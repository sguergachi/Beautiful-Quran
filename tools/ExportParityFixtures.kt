import com.beautifulquran.data.model.Segment
import com.beautifulquran.domain.HighlightEngine
import com.beautifulquran.domain.TajweedPacing
import java.io.File

/**
 * Phase-0 parity fixtures: run the production Kotlin engines over a fixed
 * case set and emit JSON that the web Vitest suite consumes verbatim.
 * Regenerate with tools/export_parity_fixtures.py; never hand-edit output.
 */
private fun esc(s: String): String = buildString {
    for (c in s) when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        else -> if (c.code < 0x20) append(String.format("\\u%04x", c.code)) else append(c)
    }
}

private fun num(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(java.util.Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')

private fun infoJson(info: HighlightEngine.ActiveInfo?): String =
    if (info == null) "null" else """{"position":${info.position},"startMs":${info.startMs},"endMs":${info.endMs},"holdEndMs":${info.holdEndMs},"nextPosition":${info.nextPosition?.toString() ?: "null"},"isRepeat":${info.isRepeat},"highWater":${info.highWater},"repeatStart":${info.repeatStart},"nextHoldMs":${info.nextHoldMs?.toString() ?: "null"}}"""

private fun samples(curve: TajweedPacing.Curve, count: Int = 20): String =
    (0..count).joinToString(",") { i -> num(curve.at(i / count.toFloat()).toDouble()) }

private fun letterSamples(curve: TajweedPacing.Curve, count: Int = 20): String =
    (0..count).joinToString(",") { i -> num(curve.atLetters(i / count.toFloat()).toDouble()) }

fun main(args: Array<String>) {
    val out = StringBuilder()
    // ---- HighlightEngine ----
    val highlightCases: List<Pair<String, List<Segment>>> = listOf(
        "simple" to listOf(Segment(1, 0, 500), Segment(2, 500, 1200), Segment(3, 1200, 2000)),
        "gap" to listOf(Segment(1, 100, 400), Segment(2, 900, 1500)),
        "repeat" to listOf(
            Segment(1, 0, 400), Segment(2, 400, 800), Segment(3, 800, 1200),
            Segment(2, 1200, 1600), Segment(3, 1600, 2000), Segment(4, 2000, 2600),
        ),
        "empty" to emptyList(),
    )
    out.append("{\n  \"highlight\": [\n")
    highlightCases.forEachIndexed { ci, (name, segs) ->
        if (ci > 0) out.append(",\n")
        val prepared = HighlightEngine.PreparedTimings.prepare(segs)
        val probes = sortedSetOf<Long>()
        probes += listOf(-100L, 0L, 1L)
        for (s in segs) {
            probes += listOf(s.startMs - 1, s.startMs, s.startMs + 1, (s.startMs + s.endMs) / 2, s.endMs - 1, s.endMs)
        }
        segs.lastOrNull()?.let { probes += listOf(it.endMs + 1, it.endMs + 299, it.endMs + 300, it.endMs + 500) }
        out.append("    {\n")
        out.append("      \"name\": \"$name\",\n")
        out.append("      \"segments\": [")
        out.append(segs.joinToString(", ") { """{"position":${it.position},"startMs":${it.startMs},"endMs":${it.endMs}}""" })
        out.append("],\n")
        out.append("      \"probes\": [\n")
        probes.forEachIndexed { pi, p ->
            if (pi > 0) out.append(",\n")
            out.append("""        {"positionMs":$p,"active":${infoJson(prepared.activeInfo(p))},"closing":${infoJson(prepared.closingInfo(p))},"activeLead300":${infoJson(prepared.activeInfo(p, 300L))}}""")
        }
        out.append("\n      ]\n    }")
    }
    out.append("\n  ],\n  \"tajweed\": [\n")

    // ---- TajweedPacing ----
    data class HoldCase(
        val name: String,
        val hold: TajweedPacing.Hold,
        val prev: String?,
        val spokenFraction: Float = 1f,
    )
    val holds = listOf(
        HoldCase("default", TajweedPacing.Hold(), null),
        HoldCase("spoken07", TajweedPacing.Hold(), null, 0.7f),
        HoldCase("ghunnah", TajweedPacing.Hold(ghunnah = true), null),
        HoldCase("waqfFinal", TajweedPacing.Hold(isAyahFinal = true), null),
        HoldCase("waqfMaddAarid", TajweedPacing.Hold(isAyahFinal = true, maddAaridWaqf = true), null),
        HoldCase("noMadd", TajweedPacing.Hold(madd = false), null),
        HoldCase("wasl", TajweedPacing.Hold(), "مِنۡ"),
    )
    // Golden words: exact Hafs Uthmani literals from TajweedPacingTest (byte-identical, decomposed).
    val words = listOf(
        "ٱلضَّآلِّينَ", "صِرَٰطَ", "أَنۡعَمۡتَ", "قَالُوٓاْ", "ٱلنَّاسِ", "قُلۡ",
        "ٱلرَّحِيمِ", "عَظِيمًا", "فَيَتَّبِعُونَ", "ٱلۡحَمۡدُ", "نَسۡتَعِينُ", "",
    )
    words.forEachIndexed { wi, word ->
        if (wi > 0) out.append(",\n")
        out.append("    {\n")
        out.append("""      "word": "${esc(word)}", "voicedLetters": ${TajweedPacing.voicedLetters(word)},""")
        out.append("\n      \"cases\": [\n")
        holds.forEachIndexed { hi, hc ->
            if (hi > 0) out.append(",\n")
            val curve = TajweedPacing.curve(word, hc.spokenFraction, hc.hold, hc.prev)
            out.append("        {\n")
            out.append("""          "name": "${hc.name}", "spokenFraction": ${num(hc.spokenFraction.toDouble())}, "prev": ${if (hc.prev == null) "null" else "\"${esc(hc.prev)}\""},""")
            if (curve == null) {
                out.append(" \"curve\": null\n        }")
            } else {
                val washed = curve.forWash(1.8f)
                out.append("\n          \"curve\": {\n")
                out.append("""            "letterCount": ${curve.letterCount},""")
                out.append("\n            \"samples\": [${samples(curve)}],")
                out.append("\n            \"forWash\": [${samples(washed)}],")
                out.append("\n            \"cutToHalf\": [${samples(curve.cutTo(0.5f))}],")
                out.append("\n            \"washedCutToHalf\": [${samples(washed.cutTo(0.5f))}],")
                out.append("\n            \"tempo\": [${samples(curve.tempo(0.5f, hc.spokenFraction))}],")
                out.append("\n            \"washedTempo\": [${samples(washed.tempo(0.5f, hc.spokenFraction))}],")
                out.append("\n            \"atLettersAfterWash\": [${letterSamples(washed)}]\n")
                out.append("          }\n        }")
            }
        }
        out.append("\n      ]\n    }")
    }

    // Wasl connection + prefix helpers (both platforms expose these).
    out.append("\n  ],\n  \"wasl\": {\n    \"connections\": [\n")
    val prevs = listOf("مِنۡ", "قَالُوٓاْ", "ٱلۡحَمۡدُ")
    var firstConn = true
    for (prev in prevs) for (word in words) {
        if (!firstConn) out.append(",\n")
        firstConn = false
        val conn = TajweedPacing.connection(prev, word)
        val atSamples = if (conn == null) "null" else "[" + (0..10).joinToString(",") { i -> num(conn.at(i / 10f).toDouble()) } + "]"
        val atCustom = if (conn == null) "null" else "[" + (0..10).joinToString(",") { i -> num(conn.at(i / 10f, prefixStart = 0.6f, completion = 0.45f).toDouble()) } + "]"
        out.append("""      {"prev":"${esc(prev)}","word":"${esc(word)}","prefixFraction":${if (conn == null) "null" else num(conn.prefixFraction.toDouble())},"atSamples":$atSamples,"atCustom":$atCustom}""")
    }
    out.append("\n    ],\n    \"prefix\": [\n")
    val sweeps = listOf(200, 480, 1000, 3000)
    sweeps.forEachIndexed { si, ms ->
        if (si > 0) out.append(",\n")
        out.append("""      {"sweepMs":$ms,"start":${num(TajweedPacing.waslPrefixStart(ms).toDouble())},"completion":${num(TajweedPacing.waslPrefixCompletion(ms).toDouble())}}""")
    }
    out.append("\n    ]\n  },\n")
    out.append("  \"knownGaps\": [\n")
    out.append("    \"TajweedPacing.curve voice parameter (closer-by-voice, incl. beatMs) is Kotlin-only: the TS port has no Voice equivalent, so voice-paced closers are not parity-checked until Phase 3/4 ports or shares them.\",\n")
    out.append("    \"PacingCurve.hasStrongHold is web-only: Android lets the voice alone decide which words tremble (docs/LIGHT_INK.md), where the web still goes by spelling.\"\n")
    out.append("  ]\n}\n")
    File(args[0]).writeText(out.toString())
    println("wrote ${args[0]} (${out.length} bytes)")
}

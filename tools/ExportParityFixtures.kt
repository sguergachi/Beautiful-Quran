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
    out.append("{\"highlight\":[")
    highlightCases.forEachIndexed { ci, (name, segs) ->
        if (ci > 0) out.append(',')
        val prepared = HighlightEngine.PreparedTimings.prepare(segs)
        val probes = sortedSetOf<Long>()
        probes += listOf(-100L, 0L, 1L)
        for (s in segs) { probes += listOf(s.startMs - 1, s.startMs, s.startMs + 1, (s.startMs + s.endMs) / 2, s.endMs - 1, s.endMs) }
        segs.lastOrNull()?.let { probes += listOf(it.endMs + 1, it.endMs + 500) }
        out.append("""{"name":"$name","segments":[""")
        out.append(segs.joinToString(",") { """{"position":${it.position},"startMs":${it.startMs},"endMs":${it.endMs}}""" })
        out.append("],\"probes\":[")
        out.append(probes.joinToString(",") { p ->
            """{"positionMs":$p,"active":${infoJson(prepared.activeInfo(p))},"closing":${infoJson(prepared.closingInfo(p))}}"""
        })
        out.append("]}")
    }
    out.append("],\"tajweed\":[")
    // ---- TajweedPacing ----
    data class HoldCase(val name: String, val hold: TajweedPacing.Hold, val prev: String?)
    val holds = listOf(
        HoldCase("default", TajweedPacing.Hold(), null),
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
        if (wi > 0) out.append(',')
        out.append("""{"word":"${esc(word)}","voicedLetters":${TajweedPacing.voicedLetters(word)},"cases":[""")
        holds.forEachIndexed { hi, hc ->
            if (hi > 0) out.append(',')
            val curve = TajweedPacing.curve(word, 1f, hc.hold, hc.prev)
            out.append("""{"name":"${hc.name}","prev":${if (hc.prev == null) "null" else "\"${esc(hc.prev)}\""},"curve":""")
            if (curve == null) out.append("null") else {
                out.append("""{"letterCount":${curve.letterCount},"hasStrongHold":${curve.hasStrongHold},"samples":[""")
                out.append((0..20).joinToString(",") { i -> num(curve.at(i / 20f).toDouble()) })
                out.append("]}")
            }
            out.append("}")
        }
        out.append("]}")
    }
    out.append("]}")
    File(args[0]).writeText(out.toString() + "\n")
    println("wrote ${args[0]} (${out.length} bytes)")
}

package com.beautifulquran.domain

/**
 * The order to download a work's parts in for a reader at [verse] (1..6236): the part holding it,
 * then outward, the one ahead before the one behind. [firsts] is the first verse of each, ascending.
 */
fun partsNearest(firsts: List<Int>, verse: Int): List<Int> {
    val home = firsts.indexOfLast { it <= verse }.coerceAtLeast(0)
    return firsts.indices.sortedBy { if (it > home) 2 * (it - home) - 1 else 2 * (home - it) }
}

/** Said of a work the reader asked for that Quran Foundation has withdrawn. */
const val TEXT_WITHDRAWN = "Quran Foundation does not offer this now"

/**
 * How far a work's first download has come, in words. [share] is the part of it here, 0 to 1;
 * [verse] is the one being read about while its own passage is still to come.
 */
fun textProgress(share: Float, waiting: Boolean, verse: Int?): String {
    // Rounded down: a hundred is said only of a whole one.
    val percent = (share * 100).toInt()
    val soFar = if (percent > 0) " · $percent%" else ""
    return when {
        share >= 1f -> "Kept on this device"
        waiting -> "Interrupted, trying again$soFar"
        verse != null -> "Verse $verse is coming first$soFar"
        percent > 0 -> "$percent% downloaded"
        else -> "Downloading"
    }
}

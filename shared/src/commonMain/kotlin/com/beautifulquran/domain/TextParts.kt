package com.beautifulquran.domain

/**
 * The order to download a work's parts in for a reader at [verse] (1..6236): the part holding it,
 * then outward, the one ahead before the one behind. [firsts] is the first verse of each, ascending.
 */
fun partsNearest(firsts: List<Int>, verse: Int): List<Int> {
    val home = firsts.indexOfLast { it <= verse }.coerceAtLeast(0)
    return firsts.indices.sortedBy { if (it > home) 2 * (it - home) - 1 else 2 * (home - it) }
}

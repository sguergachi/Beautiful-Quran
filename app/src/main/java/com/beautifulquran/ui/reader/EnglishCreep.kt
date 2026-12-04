package com.beautifulquran.ui.reader

import com.beautifulquran.ui.theme.InkWashFeather

/**
 * How many printed letters wide the translation wash's soft edge is. One letter
 * (the first steady-reading width) read as a hard side wipe on the glow themes:
 * a narrow front crossing the word. Three keeps letters arriving one behind
 * another — a fading creep with a visible faded leading edge — while staying far
 * narrower than the generic 1.6-word feather whose whole-word breath left the
 * stop/go gaps the steady-reading change removed.
 */
internal const val ENGLISH_CREEP_LETTERS = 3f

/** The creep edge as a share of the word's own width; a short word is capped at the generic feather. */
internal fun englishCreepFeather(wordLength: Int, generic: Float = InkWashFeather): Float =
    (ENGLISH_CREEP_LETTERS / wordLength.coerceAtLeast(1)).coerceAtMost(generic)

/** Printed characters a word's creep ramp is wide: its [englishCreepFeather] share of the word. */
internal fun englishCreepTrail(wordLength: Int): Float = englishCreepFeather(wordLength) * wordLength

/**
 * A printed word's cover progress with its ramp trailing the edge by [trail]
 * characters. Each word's cover is its own ramp, and a ramp eases to rest at its
 * end exactly as the next word's eases in, so butted end to end the light stalled
 * at every space (21% of connected reading idle, the "start and stop" look). With
 * [trail] equal to the ramp's own width the cover's head is the edge itself: a
 * letter starts to brighten as the edge reaches it and is fully lit a ramp later,
 * the ramps of neighbouring words overlap, and the light runs on across the
 * space like one soft edge. A shift of time, never light ahead of the edge.
 * Zero reproduces [englishPaperInkWordProgress].
 */
internal fun englishTrailedWordProgress(washEdge: Float, word: IntRange, trail: Float): Float =
    if (washEdge < word.first) -1f
    else ((washEdge - word.first) / (word.count() + trail.coerceAtLeast(0f))).coerceIn(0f, 1f)

/**
 * How far each printed word's ramp trails the edge, by the word's first character.
 * Only into the next word of connected speech ([connected]): a word before a pause
 * or at the verse's end has no trail, so it is fully inked when the edge stops,
 * and a trail never outruns the end of its connected run (the edge could not
 * finish it).
 */
internal fun englishWordTrails(words: List<IntRange>, connected: (IntRange, IntRange) -> Boolean): Map<Int, Float> {
    val runEnd = IntArray(words.size)
    for (i in words.indices.reversed()) {
        runEnd[i] = if (i < words.lastIndex && connected(words[i], words[i + 1])) runEnd[i + 1] else words[i].last + 1
    }
    return buildMap {
        words.forEachIndexed { i, word ->
            val trail = minOf(englishCreepTrail(word.count()), (runEnd[i] - (word.last + 1)).toFloat())
            if (trail > 0f) put(word.first, trail)
        }
    }
}

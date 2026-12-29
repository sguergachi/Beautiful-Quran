package com.beautifulquran.domain

/** The ink wash feathers over this many times a word's own width: a whole-word breath with a directional lead. */
const val INK_WASH_FEATHER = 1.6f

/**
 * How many printed letters wide the translation wash's soft edge is. One letter
 * (the first steady-reading width) read as a hard side wipe on the glow themes:
 * a narrow front crossing the word. Three keeps letters arriving one behind
 * another — a fading creep with a visible faded leading edge — while staying far
 * narrower than the generic 1.6-word feather whose whole-word breath left the
 * stop/go gaps the steady-reading change removed.
 */
const val ENGLISH_CREEP_LETTERS = 3f

/** The creep edge as a share of the word's own width; a short word is capped at the generic feather. */
fun englishCreepFeather(wordLength: Int, generic: Float = INK_WASH_FEATHER): Float =
    (ENGLISH_CREEP_LETTERS / wordLength.coerceAtLeast(1)).coerceAtMost(generic)

/** Printed characters a word's creep ramp is wide: its [englishCreepFeather] share of the word. */
fun englishCreepTrail(wordLength: Int): Float = englishCreepFeather(wordLength) * wordLength

/**
 * How far a word's ramp trails the edge: [width] letters, counted through the
 * words [ahead] of it (the ones the trail reaches) and never through the blanks
 * between them. The plan crosses a blank in no time, so a trail measured in
 * characters jumped by a space's width at every word boundary, a tick in the
 * fade of each word still settling.
 */
class EnglishTrail(val width: Float, val ahead: List<IntRange>) {
    override fun equals(other: Any?) = other is EnglishTrail && other.width == width && other.ahead == ahead
    override fun hashCode() = 31 * width.hashCode() + ahead.hashCode()
    override fun toString() = "EnglishTrail($width, $ahead)"
}

/**
 * A printed word's cover progress with its ramp trailing the edge by [trail]
 * letters. Each word's cover is its own ramp, and a ramp eases to rest at its
 * end exactly as the next word's eases in, so butted end to end the light stalled
 * at every space (21% of connected reading idle, the "start and stop" look). With
 * [trail] equal to the ramp's own width the cover's head is the edge itself: a
 * letter starts to brighten as the edge reaches it and is fully lit a ramp later,
 * the ramps of neighbouring words overlap, and the light runs on across the
 * space like one soft edge. A shift of time, never light ahead of the edge.
 * Ink is counted in letters only, so the edge's zero-time jump across a blank
 * moves no ramp. No trail reproduces [englishPaperInkWordProgress].
 */
fun englishTrailedWordProgress(washEdge: Float, word: IntRange, trail: EnglishTrail?): Float {
    if (washEdge < word.first) return -1f
    var ink = minOf(washEdge, word.last + 1f) - word.first
    if (trail != null) for (next in trail.ahead) if (washEdge > next.first) ink += minOf(washEdge, next.last + 1f) - next.first
    return (ink / (word.count() + (trail?.width ?: 0f))).coerceIn(0f, 1f)
}

/**
 * How far each printed word's ramp trails the edge, by the word's first character,
 * in letters of the words after it.
 * Only into the next word of connected speech ([connected]): a word before a pause
 * or at the verse's end has no trail, so it is fully inked when the edge stops,
 * and a trail never outruns the end of its connected run (the edge could not
 * finish it).
 */
fun englishWordTrails(words: List<IntRange>, connected: (IntRange, IntRange) -> Boolean): Map<Int, EnglishTrail> {
    // Index of the last word of each word's connected run.
    val runEnd = IntArray(words.size)
    for (i in words.indices.reversed()) {
        runEnd[i] = if (i < words.lastIndex && connected(words[i], words[i + 1])) runEnd[i + 1] else i
    }
    return buildMap {
        words.forEachIndexed { i, word ->
            val wanted = englishCreepTrail(word.count())
            val ahead = ArrayList<IntRange>()
            var letters = 0f
            var k = i + 1
            while (k <= runEnd[i] && letters < wanted) { ahead += words[k]; letters += words[k].count(); k++ }
            val width = minOf(wanted, letters)
            if (width > 0f) put(word.first, EnglishTrail(width, ahead))
        }
    }
}

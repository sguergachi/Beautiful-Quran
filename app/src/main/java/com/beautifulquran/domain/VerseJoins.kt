package com.beautifulquran.domain

/**
 * Verse ends the reciter does not stop at.
 *
 * Most verses end on a stop: the last vowel is dropped, a tanwīn is silent or
 * read as an alif, and the next verse starts afresh. Sometimes the reciter
 * says that vowel and carries straight on, and then the tajweed of joined
 * words runs across the verse end as it does inside a verse: As-Sawaigh stops
 * on وَلِيّٗا (19:5), says it again and joins it, "waliyyay-yarithunī" (19:6).
 *
 * Whether he did cannot be read from the text, nor from silence: a clip cut
 * close to the voice has no pause after a full stop (three in five of
 * As-Sudais's verse ends). It is heard: the two recitation models spell the
 * sound across each verse end, and a verse is listed only where both hear the
 * last vowel said into the next verse's first letter, with no pause between
 * (tools/build_verse_joins.py, assets/joins/<reciter>.txt).
 */
internal object VerseJoins {
    /** One reciter's table: `surah ayah` per line, the verse that runs into the next. Malformed lines are skipped. */
    fun parse(text: String): Set<Int> {
        val out = HashSet<Int>()
        for (line in text.lineSequence()) {
            if (line.isEmpty() || line[0] == '#') continue
            val parts = line.split(' ')
            if (parts.size != 2) continue
            val surah = parts[0].toIntOrNull() ?: continue
            val ayah = parts[1].toIntOrNull() ?: continue
            out += silenceKey(surah, ayah)
        }
        return out
    }

    /**
     * Whether [ayah]'s end is heard running into the next verse in this
     * playback: the reciter joined them ([joined]), and the next verse is what
     * plays next, at once. A pause between verses, a repeat that turns back
     * here, or the chapter's end breaks the join.
     */
    fun runsOn(
        joined: Boolean,
        ayah: Int,
        ayahCount: Int,
        pausesBetweenVerses: Boolean,
        repeatsVerse: Boolean,
        repeatRangeLast: Int?,
    ): Boolean = joined && ayah in 1 until ayahCount && !pausesBetweenVerses && !repeatsVerse && repeatRangeLast != ayah
}

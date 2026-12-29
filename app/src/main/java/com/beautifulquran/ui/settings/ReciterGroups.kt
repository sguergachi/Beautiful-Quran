package com.beautifulquran.ui.settings

import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.ReciterNameOrder
import com.beautifulquran.data.model.reciterRiwaya
import com.beautifulquran.playback.ReciterDownloads

/**
 * One person on the Reciters page and every recording of theirs. Most have one.
 * Those with more, a murattal and a mujawwad say, stand on the page once, and
 * their recordings unfold beneath them.
 */
internal data class ReciterGroup(val voices: List<ReciterDownloads>) {
    val name: String get() = voices.first().reciter.name
    val several: Boolean get() = voices.size > 1

    /** All the recordings as one, for the ring round the portrait they share. */
    val together: ReciterDownloads
        get() = ReciterDownloads(voices.first().reciter, voices.flatMap { it.chapters })

    fun placeOf(chosen: Reciter): IntRange? = reciterGroupPlace(voices.map { it.reciter }, chosen)
}

/** The page's order: by name, and within a name murattal first, as the plainest reading. */
internal fun reciterGroups(rows: List<ReciterDownloads>): List<ReciterGroup> =
    rows.sortedWith(compareBy(ReciterNameOrder) { it.reciter })
        .groupBy { it.reciter.name }
        .values
        .map(::ReciterGroup)

/**
 * The style that choosing the reciter chooses: the first one starred, since
 * that is a preference already told, else the first (murattal).
 */
internal fun ReciterGroup.styleToChoose(favorites: Set<Int>): Reciter =
    voices.map { it.reciter }.let { all -> all.firstOrNull { it.id in favorites } ?: all.first() }

/**
 * A group's facts in the shape of a single voice's (`Murattal · Hafs`), each
 * said once: `Murattal & Mujawwad · Hafs`.
 */
internal fun reciterGroupLine(voices: List<Reciter>): String = listOf(
    voices.map { it.style },
    voices.mapNotNull { reciterRiwaya(it) },
).map { it.distinct().joinToString(" & ") }.filter(String::isNotEmpty).joinToString(" · ")

/**
 * Where [chosen] stands in its [reciterGroupLine]: its style, or its narration
 * where the styles are the same and do not tell the recordings apart.
 */
internal fun reciterGroupPlace(voices: List<Reciter>, chosen: Reciter): IntRange? {
    val word = chosen.style.takeIf { voices.distinctBy { it.style }.size > 1 } ?: reciterRiwaya(chosen) ?: return null
    val at = reciterGroupLine(voices).indexOf(word)
    return if (at < 0) null else at until at + word.length
}

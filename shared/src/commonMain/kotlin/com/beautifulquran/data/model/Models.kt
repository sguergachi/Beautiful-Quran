package com.beautifulquran.data.model

data class Surah(
    val id: Int,
    val nameArabic: String,
    val nameTransliteration: String,
    val nameTranslation: String,
    val revelationPlace: String,
    val ayahCount: Int,
)

data class Word(
    val position: Int,
    val arabic: String,
    val translation: String,
    val transliteration: String,
    val qcfV2: String = "",
    val qcfPage: Int = 0,
    val qcfLine: Int = 0,
    val qcfSpanEnd: Int = position,
    /** Bundled QAC head, independent of the runtime English word card. */
    val lemma: String = "",
)

data class Ayah(
    val surahId: Int,
    val number: Int,
    val text: String,
    val translation: String,
    val page: Int = 0,
    val words: List<Word>,
)

/**
 * Host of the per-verse URLs of a reciter who is not on EveryAyah and is cut
 * from a surah recording instead ([Reciter.rangeSourced]). `.invalid` never
 * resolves: nothing is ever fetched from it. `VerseClipDataSource` turns each
 * such URL into a byte range of the real surah file, so every cache, download
 * and prefetch key in the app stays one per-verse URL, exactly as for EveryAyah.
 */
const val VERSE_CLIP_HOST = "verse-clips.invalid"

data class Reciter(
    val id: Int,
    val slug: String,
    val name: String,
    val style: String,
    val hasTimings: Boolean,
    /** True when each verse is a byte range of a whole-surah recording (`audio_clips`). */
    val rangeSourced: Boolean = false,
    /** Where the recording is published, as the reader would name the site. */
    val sourceHost: String = "everyayah.com",
) {
    /** The recording's MP3 bitrate. Every catalogue slug states it, and the
     * files were measured to match (2026-12-07). */
    val bitrateKbps: Int? get() = BITRATE.find(slug)?.groupValues?.get(1)?.toInt()

    fun audioUrl(surah: Int, ayah: Int): String {
        val s = surah.toString().padStart(3, '0')
        val a = ayah.toString().padStart(3, '0')
        val host = if (rangeSourced) VERSE_CLIP_HOST else "everyayah.com"
        return "https://$host/data/$slug/$s$a.mp3"
    }

    /**
     * Basmalah lead-in audio: Al-Fatihah 1:1 (`001001.mp3`). That file is part
     * of every everyayah pack (unlike the optional `bismillah.mp3`), and its
     * word timings are already in the DB — so chapter-start playback and the
     * calligraphy ink wash share one source of truth.
     */
    fun basmalahAudioUrl(): String = audioUrl(surah = 1, ayah = 1)

    private companion object {
        val BITRATE = Regex("""(\d+)kbps""")
    }
}

/** The known narration for each packaged recording, keyed to its audio folder. */
private val RECITER_RIWAYA_BY_SLUG = mapOf(
    "Alafasy_128kbps" to "Hafs",
    "Husary_64kbps" to "Hafs",
    "Abdul_Basit_Murattal_64kbps" to "Hafs",
    "Minshawy_Murattal_128kbps" to "Hafs",
    "Abdurrahmaan_As-Sudais_192kbps" to "Hafs",
    "Saood_ash-Shuraym_128kbps" to "Hafs",
    "Hani_Rifai_192kbps" to "Hafs",
    "Yasser_Ad-Dussary_128kbps" to "Hafs",
    "Abu_Bakr_Ash-Shaatree_128kbps" to "Hafs",
    "Abdul_Basit_Mujawwad_128kbps" to "Hafs",
    "Husary_Muallim_128kbps" to "Hafs",
    "Minshawy_Mujawwad_192kbps" to "Hafs",
    "Mohammad_al_Tablaway_128kbps" to "Hafs",
    "Tawfeek_As-Sawaigh_128kbps" to "Hafs",
    "Saad_Al-Ghamdi_256kbps" to "Hafs",
    "MaherAlMuaiqly128kbps" to "Hafs",
    "Ahmed_Al-Ajmi_160kbps" to "Hafs",
    "Fares_Abbad_192kbps" to "Hafs",
    "Ali_Al-Hudhaify_192kbps" to "Hafs",
    "Noreen_Siddiq_128kbps" to "ad-Duri",
)

fun reciterRiwaya(reciter: Reciter): String? = RECITER_RIWAYA_BY_SLUG[reciter.slug]

/**
 * The order reciters are listed in, on their page and in the player: by name,
 * and within a name murattal first, as the plainest reading.
 */
val ReciterNameOrder: Comparator<Reciter> = compareBy({ it.name }, { it.style != "Murattal" }, { it.id })

/** A voice's facts under its name: style and riwāya. */
fun reciterVoiceLine(reciter: Reciter): String =
    listOfNotNull(reciter.style, reciterRiwaya(reciter)).joinToString(" · ")

/** The recording's facts, read with its chapters: audio quality and source. */
fun reciterSourceLine(reciter: Reciter): String =
    listOfNotNull(reciter.bitrateKbps?.let { "$it kbps" }, reciter.sourceHost).joinToString(" · ")

/** All of a voice's facts in one line. */
fun reciterAudioLine(reciter: Reciter): String =
    "${reciterVoiceLine(reciter)} · ${reciterSourceLine(reciter)}"

/** `https://download.quranicaudio.com/…` → `quranicaudio.com`: the site, not its CDN. */
fun audioSourceHost(url: String): String =
    url.substringAfter("://").substringBefore('/').split('.').takeLast(2).joinToString(".")

/** One highlighted span: word [position] is active from [startMs] until [endMs]. */
data class Segment(
    val position: Int,
    val startMs: Long,
    val endMs: Long,
)

data class SurahContent(
    val surah: Surah,
    val ayahs: List<Ayah>,
    /** Approved prose records; word-card English remains a separate corpus. */
    val englishAlignmentRecords: Map<Int, EnglishAlignmentRecord> = emptyMap(),
    /** AI review stays separate and is used only by the developer toggle. */
    val aiEnglishAlignmentRecords: Map<Int, EnglishAlignmentRecord> = emptyMap(),
)

/** Compiled review decisions; exact text/surface binding is checked before use. */
data class EnglishAlignmentRecord(
    val fingerprint: String,
    val inkAnchors: List<Int>,
    val heads: List<Int> = inkAnchors,
    /** Null identifies an older artifact without contributor provenance. */
    val sourceLinked: List<Boolean>? = null,
)

/** Read-only Quran text joined to one of the reader's persisted bookmarks. */
data class BookmarkedAyah(
    val surah: Surah,
    val ayahNumber: Int,
    val text: String,
    val translation: String,
    val createdAt: Long,
)

/** Morphology for one reader word, from the Quranic Arabic Corpus. */
data class WordMorphology(
    val surahId: Int,
    val ayahNumber: Int,
    val position: Int,
    val root: String,
    val lemma: String,
    val pos: String,
    val features: String,
)

/** One hit in a root concordance, joined with the word's surface form. */
data class RootOccurrence(
    val surahId: Int,
    val ayahNumber: Int,
    val position: Int,
    val arabic: String,
    val translation: String,
    val surahNameTransliteration: String,
)

data class RootSummary(
    val root: String,
    val occurrenceCount: Int,
    val occurrences: List<RootOccurrence>,
    /** Corpus lemmas annotated with this root, ordered by frequency. */
    val lemmas: List<RootLemmaSummary>,
)

/** One exact QAC lemma/POS analysis found under a root. */
data class RootLemmaSummary(
    val lemma: String,
    val pos: String,
    val occurrenceCount: Int,
    /** Most common word-by-word English rendering of this form; may be blank. */
    val gloss: String = "",
)

/** Lane's lexicon article for one root, as shipped in lexicon.db. */
data class LexiconEntry(
    val root: String,
    /** Display text: English prose with Arabic inline, Lane's own divisions. */
    val text: String,
    /** First printed page of the article, or 0 when the source records none. */
    val page: Int,
    /** Perseus' required credit line, carried with their text. */
    val credit: String,
)

/** One Wiktionary POS block for a QAC lemma. */
data class DictionarySenseGroup(
    val pos: String,
    val glosses: List<String>,
)

/** English Wiktionary Arabic entry for one QAC lemma (`dictionary.db`). */
data class DictionaryEntry(
    val lemma: String,
    /** Wiktionary headword that matched this lemma. */
    val word: String,
    val groups: List<DictionarySenseGroup>,
    /** CC-BY-SA credit line carried with the extract. */
    val credit: String,
)

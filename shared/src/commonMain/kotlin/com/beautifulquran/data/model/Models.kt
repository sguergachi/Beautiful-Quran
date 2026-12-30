package com.beautifulquran.data.model

/** Whose English the verse translation is; `domain/Translation.kt` says what each is. [SAHEEH] is bundled. */
enum class TranslationEdition { SAHEEH, ABDEL_HALEEM, HILALI_KHAN, MAUDUDI, PICKTHALL, TAQI_USMANI, YUSUF_ALI }

data class Surah(
    val id: Int,
    val nameArabic: String,
    val nameTransliteration: String,
    val nameTranslation: String,
    val revelationPlace: String,
    val ayahCount: Int,
)

/**
 * A riwāya: the Quran as one transmitter passed it on. The readings share their
 * words and word order, so each is another spelling of the same word slots
 * ([Word.position]) and every timing, gloss, root and page serves them all.
 * [key] names it in `quran.db` (tools/riwaya_text.py).
 */
enum class Riwaya(val key: String, val label: String) {
    HAFS("hafs", "Hafs"),
    DURI("duri", "ad-Duri"),
    ;

    companion object {
        fun of(key: String): Riwaya = entries.first { it.key == key }
    }
}

data class Word(
    val position: Int,
    /** As the reading on the page writes it; empty where that reading's word
     * before it covers this slot too (ad-Duri's 40:26 وَأَن for أَوۡ أَن). */
    val arabic: String,
    val translation: String,
    val transliteration: String,
    val qcfV2: String = "",
    val qcfPage: Int = 0,
    val qcfLine: Int = 0,
    val qcfSpanEnd: Int = position,
    /** Bundled QAC head, independent of the runtime English word card. */
    val lemma: String = "",
    /** The slot's Hafs word, which the reviewed English is bound to. */
    val hafs: String = arabic,
    /** The slot's English as Hafs says it, where [translation] is the reading's
     * own. The verse's published English and the English Mushaf follow this one. */
    val hafsTranslation: String = translation,
)

data class Ayah(
    val surahId: Int,
    val number: Int,
    val text: String,
    val translation: String,
    val page: Int = 0,
    val words: List<Word>,
    /** The translation the reader chose. [translation] is always Saheeh International, which the
     * English Mushaf's pages and word alignment are bound to. */
    val rendering: String = translation,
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
    /** What they recite, and so the text the reader shows with them. */
    val riwaya: Riwaya = Riwaya.HAFS,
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

/**
 * The order reciters are listed in, on their page and in the player: by name,
 * and within a name murattal first, as the plainest reading.
 */
val ReciterNameOrder: Comparator<Reciter> = compareBy({ it.name }, { it.style != "Murattal" }, { it.id })

/** A voice's facts under its name: style and riwāya. */
fun reciterVoiceLine(reciter: Reciter): String =
    "${reciter.style} · ${reciter.riwaya.label}"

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
    /** The reading its words are written in, and so the face they are set in. */
    val riwaya: Riwaya = Riwaya.HAFS,
    /** Whose [Ayah.rendering] the verses carry: the chosen one once it is on the device. */
    val renderedBy: TranslationEdition = TranslationEdition.SAHEEH,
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
    val riwaya: Riwaya = Riwaya.HAFS,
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

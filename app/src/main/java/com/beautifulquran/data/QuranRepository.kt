package com.beautifulquran.data

import android.database.Cursor
import com.beautifulquran.DevProfiling
import com.beautifulquran.data.model.Ayah
import com.beautifulquran.data.model.BookmarkedAyah
import com.beautifulquran.data.model.Reciter
import com.beautifulquran.data.model.Riwaya
import com.beautifulquran.data.model.TranslationEdition
import com.beautifulquran.data.model.audioSourceHost
import com.beautifulquran.data.model.RootOccurrence
import com.beautifulquran.data.model.RootLemmaSummary
import com.beautifulquran.data.model.RootSummary
import com.beautifulquran.data.model.Segment
import com.beautifulquran.data.model.Surah
import com.beautifulquran.data.model.SurahContent
import com.beautifulquran.data.model.Word
import com.beautifulquran.data.model.WordMorphology
import com.beautifulquran.data.model.WordSearchHit
import com.beautifulquran.domain.ENGLISH_LEAF_MARK_CHARS
import com.beautifulquran.domain.EnglishTypography
import com.beautifulquran.domain.MushafCatalog
import com.beautifulquran.domain.MushafSourceWord
import com.beautifulquran.domain.SearchConcept
import com.beautifulquran.domain.WORD_SEARCH_MAX_HITS
import com.beautifulquran.domain.WordSearchAyahContext
import com.beautifulquran.domain.WordSearchIndexEntry
import com.beautifulquran.domain.WordSearchSources
import com.beautifulquran.domain.RiwayaLatin
import com.beautifulquran.domain.buildMushafCatalog
import com.beautifulquran.domain.conceptRelevance
import com.beautifulquran.domain.isWordSearchQuery
import com.beautifulquran.domain.matchWordSearch
import com.beautifulquran.domain.normalizeArabicForSearch
import com.beautifulquran.domain.parseSearchQuery
import com.beautifulquran.domain.quickSearchFallbackTerm
import com.beautifulquran.domain.quranWordKey
import com.beautifulquran.timingslab.OverrideEntry
import com.beautifulquran.timingslab.OverrideKey
import com.beautifulquran.timingslab.TimingOverrides
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.math.abs

private fun Segment.shiftBy(ms: Long) = copy(startMs = startMs + ms, endMs = endMs + ms)

/** Move a legacy edit onto the bundled MP3 clock, keeping its word spacing.
 *
 * Every position the edit shares with the bundled row witnesses the same
 * translation, so the median of those differences carries the whole row. Two
 * conflicting witnesses cannot be arbitrated, so the smaller move wins.
 */
private fun shiftToBundledClock(
    segments: List<Segment>,
    bundled: List<Segment>,
): List<Segment> {
    val bundledStarts = buildMap {
        bundled.forEach { putIfAbsent(it.position, it.startMs) }
    }
    val firstPosition = segments.first().position
    val startOffsets = segments
        .distinctBy { it.position }
        .mapNotNull { segment ->
            bundledStarts[segment.position]
                ?.takeIf { segment.position != firstPosition }
                ?.minus(segment.startMs)
        }
    if (startOffsets.isEmpty()) return segments
    val offsets = (startOffsets + (bundled.first().endMs - segments.first().endMs)).sorted()
    val shiftMs = if (offsets.size == 2 && offsets[0] != offsets[1]) {
        offsets.minBy { abs(it) }
    } else {
        offsets[offsets.size / 2]
    }
    return if (shiftMs == 0L) segments else segments.map { it.shiftBy(shiftMs) }
}

/** Hold the opening wash behind the encoded silence without moving later words. */
private fun holdOpeningBehind(segments: List<Segment>, floorMs: Long): List<Segment> {
    val first = segments.first()
    if (first.startMs >= floorMs) return segments
    val nextStartMs = segments.getOrNull(1)?.startMs
    if (nextStartMs != null && nextStartMs <= floorMs) {
        // The second word also predates the voice, so the row itself is early.
        return segments.map { it.shiftBy(floorMs - first.startMs) }
    }
    val endMs = if (first.endMs > floorMs) {
        nextStartMs?.let { minOf(first.endMs, it) } ?: first.endMs
    } else {
        nextStartMs ?: floorMs + 1
    }
    return segments.toMutableList().apply {
        this[0] = first.copy(startMs = floorMs, endMs = maxOf(floorMs + 1, endMs))
    }
}

/** Align a saved edit to its MP3 clock without rewriting current Lab boundaries. */
internal fun alignToAudioClock(
    segments: List<Segment>,
    bundled: List<Segment>,
    onsetMs: Long,
    migrateWholeRow: Boolean,
): List<Segment> {
    if (segments.isEmpty() || bundled.isEmpty()) return segments
    val shifted =
        if (migrateWholeRow) shiftToBundledClock(segments, bundled) else segments
    return holdOpeningBehind(shifted, maxOf(onsetMs, bundled.first().startMs))
}

class QuranRepository(
    private val database: QuranDatabase,
    /** Optional on-device override store produced by the Timings Lab. When
     * set, any (reciter, surah, ayah) the user has hand-corrected is served
     * here instead of the bundled DB row. Null keeps this class usable from
     * JVM unit tests that don't ship an override store. */
    private val timingOverrides: TimingOverrides? = null,
    private val searchConcepts: SearchConceptRepository? = null,
    /** Authenticated QF word/QCF fields arrive here at runtime; the bundled database
     * carries none of them. Null keeps this class usable from JVM unit tests
     * that don't ship a cache. */
    private val runtimeMushaf: RuntimeMushafCache? = null,
    private val readingEnglish: ReadingEnglishCache? = null,
    /** A chapter in the reader's chosen translation; null while that is the bundled one, or not here yet. */
    private val rendering: suspend (surahId: Int) -> ChapterRendering? = { null },
) {

    /** Change signal for the Lab's on-device corrections: emits whenever the
     * override store changes so callers holding a [timings] snapshot can
     * re-pull it. Null when constructed without a store (JVM unit tests). */
    val timingOverridesChanged: StateFlow<Map<OverrideKey, List<Segment>>>?
        get() = timingOverrides?.overrides

    /** Emits whenever the runtime word/QCF snapshot is replaced. */
    val runtimeMushafChanged get() = runtimeMushaf?.changes

    /** Emits a reading when its own English arrives, or is withdrawn. */
    val readingEnglishChanged get() = readingEnglish?.changes

    private val runtimeViews = CacheGeneration()

    /** Where each range-sourced reciter's verses live in their surah recordings. */
    val verseClips: VerseClipIndex = VerseClipIndex { readVerseClips(database.db) }

    /** Fingerprints of those ranges; blocking, call from a background thread. */
    fun verseClipStamps(): List<VerseClipStamp> = readVerseClipStamps(database.db)

    /** Drop derived views after a runtime refresh so they rebuild from it. */
    fun invalidateRuntimeMushafViews() = runtimeViews.invalidate {
        wordSearchIndex = null
        mushafCatalog = null
        englishVerseGloss = null
        englishVerseGlossText = null
    }

    // @Volatile: read/written from Dispatchers.IO workers. Worst case without
    // a lock is one redundant query; the result is identical either way.
    @Volatile
    private var surahsCache: List<Surah>? = null

    @Volatile
    private var recitersCache: List<Reciter>? = null

    /** Lazily built once — ~77k word rows with ayah text for home search. */
    @Volatile
    private var wordSearchIndex: List<WordSearchIndexEntry>? = null

    /** Lazily built from the current runtime QCF snapshot. */
    @Volatile
    private var mushafCatalog: MushafCatalog? = null

    /** Lazily built once — 6,236 verse lengths, for the English book's leaves. */
    @Volatile
    private var englishVerseProse: Map<Long, Int>? = null
    private var englishVerseGloss: Map<Long, Int>? = null
    private var englishVerseTextCache: Map<Long, String>? = null
    private var englishVerseGlossText: Map<Long, String>? = null

    /** Verses whose open quotation runs on into the next ([EnglishTypography.typeset]). */
    @Volatile
    private var quoteContinues: Set<Long>? = null

    private fun quoteContinues(): Set<Long> = quoteContinues ?: queryList(
        "SELECT surah_id, ayah_number, translation_en FROM ayahs ORDER BY surah_id, ayah_number",
    ) { c -> Triple(c.getInt(0), c.getInt(1), c.getString(2)) }.let { rows ->
        buildSet {
            rows.forEachIndexed { i, (surah, ayah, _) ->
                val next = rows.getOrNull(i + 1)?.takeIf { it.first == surah }?.third
                if (EnglishTypography.quoteContinuesInto(next)) add(quranWordKey(surah, ayah, 1))
            }
        }
    }.also { quoteContinues = it }

    /** A verse's translation as the reader sees it; storage and search keep the raw text. */
    private fun translation(surah: Int, ayah: Int, raw: String): String =
        EnglishTypography.typeset(raw, quranWordKey(surah, ayah, 1) in quoteContinues())

    /** Runs [sql] and maps every row with [map] — the shape of every query here. */
    private fun <T> queryList(sql: String, args: Array<String>? = null, map: (Cursor) -> T): List<T> =
        database.db.rawQuery(sql, args).use { c ->
            buildList {
                while (c.moveToNext()) add(map(c))
            }
        }

    /** Finish the bundled database's full native-cache warm before the cover opens. */
    suspend fun warmDatabase() = withContext(Dispatchers.IO) {
        database.warmEntireDatabase()
    }

    /** Parse and retain every fresh QF word row before the cover opens. */
    suspend fun warmRuntimeMushaf() = withContext(Dispatchers.IO) {
        runtimeMushaf?.warm()
    }

    suspend fun surahs(): List<Surah> = withContext(Dispatchers.IO) {
        surahsCache ?: queryList(
            "SELECT id, name_arabic, name_transliteration, name_translation, revelation_place, ayah_count FROM surahs ORDER BY id",
        ) { c ->
            Surah(c.getInt(0), c.getString(1), EnglishTypography.typesetName(c.getString(2)), c.getString(3), c.getString(4), c.getInt(5))
        }.also { surahsCache = it }
    }

    suspend fun reciters(): List<Reciter> = withContext(Dispatchers.IO) {
        recitersCache ?: queryList(
            """
            SELECT id, slug, name, style, has_timings,
                   (SELECT source_url FROM audio_clips WHERE reciter_id = reciters.id LIMIT 1),
                   riwaya
            FROM reciters ORDER BY id
            """.trimIndent(),
        ) { c ->
            val clipSource = if (c.isNull(5)) null else c.getString(5)
            Reciter(
                c.getInt(0), c.getString(1), c.getString(2), c.getString(3),
                c.getInt(4) == 1, rangeSourced = clipSource != null,
                sourceHost = clipSource?.let(::audioSourceHost) ?: "everyayah.com",
                riwaya = Riwaya.of(c.getString(6)),
            )
        }.also { recitersCache = it }
    }

    /** The reading [reciterId] recites. */
    suspend fun riwayaOf(reciterId: Int): Riwaya =
        reciters().firstOrNull { it.id == reciterId }?.riwaya ?: Riwaya.HAFS

    /**
     * A chapter's verses and words, written in [riwaya]. [throughAyah] stops at that verse — for a
     * caller that only sets the opening of a chapter (the reader rehearsal)
     * and should not read all of Al-Baqarah to do it.
     */
    suspend fun surahContent(
        surahId: Int,
        throughAyah: Int = Int.MAX_VALUE,
        riwaya: Riwaya = Riwaya.HAFS,
    ): SurahContent = withContext(Dispatchers.IO) {
        val surah = surahs().first { it.id == surahId }
        val runtime = runtimeMushaf?.words(surahId).orEmpty()
        val ownEnglish = readingEnglish?.words(riwaya).orEmpty()
        val rendering = rendering(surahId)
        val words = database.db.rawQuery(
            """
            SELECT w.ayah_number, w.position, w.arabic, m.lemma, COALESCE(r.arabic, w.arabic)
            FROM words w
            LEFT JOIN word_morphology m USING (surah_id, ayah_number, position)
            LEFT JOIN riwaya_words r ON r.riwaya = '${riwaya.key}' AND r.surah_id = w.surah_id
                AND r.ayah_number = w.ayah_number AND r.position = w.position
            WHERE w.surah_id = ? AND w.ayah_number <= ?
            ORDER BY w.ayah_number, w.position
            """.trimIndent(),
            arrayOf(surahId.toString(), throughAyah.toString()),
        ).use { c ->
            val map = HashMap<Int, MutableList<Word>>()
            while (c.moveToNext()) {
                val ayah = c.getInt(0)
                val position = c.getInt(1)
                val cached = runtime[ayah to position]
                val gloss = EnglishTypography.typesetName(cached?.translation.orEmpty())
                map.getOrPut(ayah) { mutableListOf() }
                    .add(
                        Word(
                            position = position,
                            arabic = c.getString(4),
                            hafs = c.getString(2),
                            translation = ownEnglish[quranWordKey(surahId, ayah, position)]
                                ?.takeIf { cached != null }?.let(EnglishTypography::typesetName) ?: gloss,
                            hafsTranslation = gloss,
                            transliteration = RiwayaLatin.of(
                                hafs = c.getString(2), reading = c.getString(4),
                                latin = cached?.transliteration.orEmpty(), opensVerse = position == 1,
                            ),
                            qcfV2 = cached?.qcfV2.orEmpty(),
                            qcfPage = cached?.qcfPage ?: 0,
                            qcfLine = cached?.qcfLine ?: 0,
                            qcfSpanEnd = cached?.qcfSpanEnd ?: position,
                            lemma = c.getString(3).orEmpty(),
                        ),
                    )
            }
            map
        }
        val ayahs = queryList(
            "SELECT ayah_number, text_uthmani, translation_en FROM ayahs " +
                "WHERE surah_id = ? AND ayah_number <= ? ORDER BY ayah_number",
            arrayOf(surahId.toString(), throughAyah.toString()),
        ) { c ->
            val n = c.getInt(0)
            val translation = translation(surahId, n, c.getString(2))
            Ayah(
                surahId, n, verseText(riwaya, c.getString(1), words[n].orEmpty()), translation,
                runtime[n to 1]?.ayahPage ?: 0,
                words[n].orEmpty(),
                rendering?.verses?.get(n) ?: translation,
            )
        }
        SurahContent(surah, ayahs, ayahs.mapNotNull { verse ->
            database.englishAlignmentRecords["$surahId:${verse.number}"]?.let { verse.number to it }
        }.toMap(), ayahs.mapNotNull { verse ->
            database.aiEnglishAlignmentRecords["$surahId:${verse.number}"]?.let { verse.number to it }
        }.toMap(), riwaya, rendering?.edition ?: TranslationEdition.SAHEEH)
    }

    /** A verse in [riwaya]: the stored Hafs text, or that reading's [words] in line. */
    private fun verseText(riwaya: Riwaya, hafs: String, words: List<Word>): String =
        if (riwaya == Riwaya.HAFS) hafs else words.map { it.arabic }.filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * 604 Madinah pages from the separate, expiring runtime QCF cache.
     *
     * Ordered by surah as well as verse: two chapters never share a line in the
     * Madinah layout, so today this changes nothing, but ordering by verse
     * number alone would interleave their words if one ever did. The check in
     * tools/verify_mushaf_lines.py orders the same way.
     */
    suspend fun mushafCatalog(riwaya: Riwaya = Riwaya.HAFS): MushafCatalog =
        if (riwaya == Riwaya.HAFS) hafsMushafCatalog() else withContext(Dispatchers.IO) {
            val words = queryList(
                "SELECT w.surah_id, w.ayah_number, w.position, COALESCE(r.arabic, w.arabic) FROM words w " +
                    "LEFT JOIN riwaya_words r ON r.riwaya = '${riwaya.key}' AND r.surah_id = w.surah_id " +
                    "AND r.ayah_number = w.ayah_number AND r.position = w.position",
            ) { c -> quranWordKey(c.getInt(0), c.getInt(1), c.getInt(2)) to c.getString(3) }.toMap()
            hafsMushafCatalog().writtenIn(riwaya) { surah, ayah, position ->
                words[quranWordKey(surah, ayah, position)].orEmpty()
            }
        }

    private suspend fun hafsMushafCatalog(): MushafCatalog = withContext(Dispatchers.IO) {
        if (runtimeMushaf?.allWords() == null) {
            return@withContext buildMushafCatalog(emptyList())
        }
        runtimeViews.getOrBuild({ mushafCatalog }, { if (!it.isEmpty()) mushafCatalog = it }) {
            val runtime = runtimeMushaf.allWords().orEmpty()
            val arabic = queryList(
                """
                SELECT surah_id, ayah_number, position, arabic
                FROM words
                """.trimIndent(),
            ) { c -> Triple(c.getInt(0), c.getInt(1), c.getInt(2)) to c.getString(3) }.toMap()
            val sources = runtime.sortedWith(compareBy(
                { it.qcfPage }, { it.qcfLine }, { it.surahId }, { it.ayahNumber }, { it.position },
            )).map { cached ->
                MushafSourceWord(
                    surahId = cached.surahId,
                    ayah = cached.ayahNumber,
                    word = Word(
                        position = cached.position,
                        arabic = arabic[Triple(cached.surahId, cached.ayahNumber, cached.position)].orEmpty(),
                        // The leaf draws the page face and nothing else. Gloss
                        // and transliteration belong to the scrolling reader,
                        // which loads them per chapter in surahContent() — held
                        // here they were ~77,000 strings of each, retained for
                        // the process lifetime, for text no leaf ever draws.
                        translation = "",
                        transliteration = "",
                        qcfV2 = cached.qcfV2,
                        qcfPage = cached.qcfPage,
                        qcfLine = cached.qcfLine,
                        qcfSpanEnd = cached.qcfSpanEnd,
                    ),
                )
            }
            buildMushafCatalog(sources)
        }
    }

    /** How many words each verse's translation runs to, keyed like
     * [englishVerseProse]: what paces the automatic pause between verses. */
    suspend fun translationWordCounts(): Map<Long, Int> = withContext(Dispatchers.IO) {
        queryList("SELECT surah_id, ayah_number, translation_en FROM ayahs") { c ->
            quranWordKey(c.getInt(0), c.getInt(1), 1) to wordCount(c.getString(2))
        }.toMap()
    }

    /**
     * How long every verse's translation is, keyed by [quranWordKey] at
     * position 1 — what the English book is paginated by.
     *
     * Lengths, not text: 6,236 integers rather than 1.4 MB of strings, and the
     * pagination only ever asks how much paper a verse takes. Held for the
     * process lifetime because it is the book's own structure and does not
     * change.
     */
    suspend fun englishVerseProse(text: EnglishLeafText): Map<Long, Int> =
        withContext(Dispatchers.IO) {
            when (text) {
                // The text itself, not just its length: the pagination cuts a
                // carried verse at a sentence end, and only the string knows
                // where those are.
                EnglishLeafText.TRANSLATION -> englishVerseProse ?: queryList(
                    "SELECT surah_id, ayah_number, translation_en FROM ayahs",
                ) { c ->
                    quranWordKey(c.getInt(0), c.getInt(1), 1) to
                        measure(translation(c.getInt(0), c.getInt(1), c.getString(2)))
                }.toMap().also { englishVerseProse = it }

                // The gloss chain has to be built to be measured — lyricize
                // drops a phrase repeated across the words it spans, so its
                // length is not the sum of the glosses. One pass over the word
                // table, once, behind the same cache as the other.
                EnglishLeafText.GLOSS -> runtimeViews.getOrBuild(
                    { englishVerseGloss }, { englishVerseGloss = it },
                ) {
                    buildMap { forEachGlossVerse { key, chain -> put(key, measure(chain)) } }
                }
            }
        }

    /**
     * The word-by-word gloss of every verse, stitched into a line the way the
     * scrolling reader stitches it ([EnglishTypography.lyricize]) — every
     * Arabic word's own English, in the recitation's own order.
     */
    private fun forEachGlossVerse(out: (Long, String) -> Unit) {
        // Word gloss lives in the runtime cache, never in the bundled database.
        val runtime = runtimeMushaf?.snapshotWords().orEmpty()
        val rows = queryList(
            """
            SELECT w.surah_id, w.ayah_number, w.position, w.arabic, w.translation_en
            FROM words w
            ORDER BY w.surah_id, w.ayah_number, w.position
            """.trimIndent(),
        ) { c ->
            val key = "${c.getInt(0)}:${c.getInt(1)}:${c.getInt(2)}"
            GlossRow(
                c.getInt(0), c.getInt(1), c.getString(3),
                runtime[key]?.translation ?: c.getString(4),
            )
        }
        var surah = -1
        var ayah = -1
        val arabic = ArrayList<String>()
        val gloss = ArrayList<String>()
        fun flush() {
            if (surah < 0 || gloss.isEmpty()) return
            val line = EnglishTypography.lyricize(gloss, arabic)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            out(quranWordKey(surah, ayah, 1), line)
        }
        rows.forEach { row ->
            if (row.surah != surah || row.ayah != ayah) {
                flush()
                surah = row.surah
                ayah = row.ayah
                arabic.clear()
                gloss.clear()
            }
            arabic += row.arabic
            gloss += row.gloss
        }
        flush()
    }

    /**
     * Every verse's English, as the leaf sets it.
     *
     * The lengths are enough to *count* a leaf; measuring one needs the words.
     * 1.4 MB of strings against 6,236 integers, and held for the same reason —
     * it is the book's own text and does not change.
     */
    suspend fun englishVerseText(text: EnglishLeafText): Map<Long, String> =
        withContext(Dispatchers.IO) {
            when (text) {
                EnglishLeafText.TRANSLATION -> englishVerseTextCache ?: queryList(
                    "SELECT surah_id, ayah_number, translation_en FROM ayahs",
                ) { c ->
                    quranWordKey(c.getInt(0), c.getInt(1), 1) to
                        translation(c.getInt(0), c.getInt(1), c.getString(2))
                }.toMap().also { englishVerseTextCache = it }

                EnglishLeafText.GLOSS -> runtimeViews.getOrBuild(
                    { englishVerseGlossText }, { englishVerseGlossText = it },
                ) {
                    buildMap { forEachGlossVerse { key, chain -> put(key, chain) } }
                }
            }
        }

    /** What one verse's English costs the pagination. */
    private fun measure(text: String) = text.length + ENGLISH_LEAF_MARK_CHARS

    private class GlossRow(
        val surah: Int,
        val ayah: Int,
        val arabic: String,
        val gloss: String,
    )

    /**
     * Resolves user bookmark keys to their immutable Quran text and chapter
     * metadata. Keys are queried in bounded batches to stay below SQLite's
     * bind-argument limit even when a reader has marked hundreds of verses.
     */
    suspend fun bookmarkedAyahs(
        bookmarks: List<Bookmark>,
        riwaya: Riwaya = Riwaya.HAFS,
    ): List<BookmarkedAyah> =
        withContext(Dispatchers.IO) {
            if (bookmarks.isEmpty()) return@withContext emptyList()
            if (riwaya != Riwaya.HAFS) {
                val chapters = bookmarks.map { it.surahId }.distinct()
                    .associateWith { surahContent(it, riwaya = riwaya) }
                return@withContext bookmarkedAyahs(bookmarks).map { saved ->
                    val verse = chapters.getValue(saved.surah.id).ayahs.first { it.number == saved.ayahNumber }
                    saved.copy(text = verse.text, riwaya = riwaya)
                }
            }
            val createdAtByKey = bookmarks.associate { (it.surahId to it.ayah) to it.createdAt }
            bookmarks.chunked(400).flatMap { batch ->
                val placeholders = batch.joinToString(",") { "(?,?)" }
                val args = batch.flatMap { listOf(it.surahId.toString(), it.ayah.toString()) }
                    .toTypedArray()
                queryList(
                    """
                    SELECT s.id, s.name_arabic, s.name_transliteration,
                           s.name_translation, s.revelation_place, s.ayah_count,
                           a.ayah_number, a.text_uthmani, a.translation_en
                    FROM ayahs a
                    JOIN surahs s ON s.id = a.surah_id
                    WHERE (a.surah_id, a.ayah_number) IN ($placeholders)
                    ORDER BY a.surah_id, a.ayah_number
                    """.trimIndent(),
                    args,
                ) { c ->
                    val surah = Surah(
                        id = c.getInt(0),
                        nameArabic = c.getString(1),
                        nameTransliteration = EnglishTypography.typesetName(c.getString(2)),
                        nameTranslation = c.getString(3),
                        revelationPlace = c.getString(4),
                        ayahCount = c.getInt(5),
                    )
                    val ayah = c.getInt(6)
                    BookmarkedAyah(
                        surah = surah,
                        ayahNumber = ayah,
                        text = c.getString(7),
                        translation = translation(surah.id, ayah, c.getString(8)),
                        createdAt = createdAtByKey[surah.id to ayah] ?: 0L,
                    )
                }
            }.sortedWith(compareBy({ it.surah.id }, { it.ayahNumber })).let { saved ->
                val renderings = saved.map { it.surah.id }.distinct().associateWith { rendering(it) }
                saved.map { it.copy(translation = renderings[it.surah.id]?.verses?.get(it.ayahNumber) ?: it.translation) }
            }
        }

    /** Morphology for one reader word, or null when QAC had no row for that
     *  position (the known word-count mismatch ayahs). */
    suspend fun wordMorphology(surahId: Int, ayah: Int, position: Int): WordMorphology? =
        withContext(Dispatchers.IO) {
            database.db.rawQuery(
                """
                SELECT surah_id, ayah_number, position, root, lemma, pos, features
                FROM word_morphology
                WHERE surah_id = ? AND ayah_number = ? AND position = ?
                """.trimIndent(),
                arrayOf(surahId.toString(), ayah.toString(), position.toString()),
            ).use { c ->
                if (!c.moveToFirst()) return@withContext null
                WordMorphology(
                    surahId = c.getInt(0),
                    ayahNumber = c.getInt(1),
                    position = c.getInt(2),
                    root = c.getString(3),
                    lemma = c.getString(4),
                    pos = c.getString(5),
                    features = c.getString(6),
                )
            }
        }

    /** Surface form + gloss for one word — used when the Root Viewer opens
     *  before the full surah content is needed. */
    suspend fun wordAt(surahId: Int, ayah: Int, position: Int, riwaya: Riwaya = Riwaya.HAFS): Word? =
        withContext(Dispatchers.IO) {
            database.db.rawQuery(
                """
                SELECT w.position, COALESCE(NULLIF(r.arabic, ''), w.arabic), w.arabic
                FROM words w
                LEFT JOIN riwaya_words r ON r.riwaya = ? AND r.surah_id = w.surah_id
                    AND r.ayah_number = w.ayah_number AND r.position = w.position
                WHERE w.surah_id = ? AND w.ayah_number = ? AND w.position = ?
                """.trimIndent(),
                arrayOf(riwaya.key, surahId.toString(), ayah.toString(), position.toString()),
            ).use { c ->
                if (!c.moveToFirst()) return@withContext null
                val cached = runtimeMushaf?.word(surahId, ayah, position)
                Word(
                    position = c.getInt(0),
                    arabic = c.getString(1),
                    translation = readingEnglish?.words(riwaya)?.get(quranWordKey(surahId, ayah, position))
                        ?.takeIf { cached != null } ?: cached?.translation.orEmpty(),
                    transliteration = RiwayaLatin.of(
                        hafs = c.getString(2), reading = c.getString(1),
                        latin = cached?.transliteration.orEmpty(), opensVerse = position == 1,
                    ),
                )
            }
        }

    /**
     * Ranked Quran-wide search for literal text, semantic vocabulary, related
     * roots, concepts, and last-resort spelling. Quoted queries stay literal.
     * Blank / too-short / `surah:ayah` queries yield an empty list.
     */
    suspend fun searchWords(
        query: String,
        sources: WordSearchSources,
    ): List<WordSearchHit> {
        if (!isWordSearchQuery(query)) return emptyList()
        val (index, vocabulary) = searchData()
        return withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            DevProfiling.trace("searchRankFull") {
                matchWordSearch(
                    index,
                    query,
                    WORD_SEARCH_MAX_HITS,
                    vocabulary?.concepts.orEmpty(),
                    vocabulary?.thesaurus.orEmpty(),
                    checkCancelled = context::ensureActive,
                    sources = sources,
                )
            }
        }
    }

    /**
     * Small literal-first result set shown while the complete semantic index
     * finishes warming. Only matching ayahs are materialized, so first ink is
     * independent of the 77k-row full-index cost.
     */
    suspend fun searchWordsQuick(
        query: String,
        sources: WordSearchSources,
    ): List<WordSearchHit> {
        if (!isWordSearchQuery(query)) return emptyList()
        val parsed = parseSearchQuery(query)
        val literal = parsed.text.lowercase()
        val quickIndex = withContext(Dispatchers.IO) {
            var keys = literalSearchKeys(literal, sources)
            if (keys.isEmpty()) {
                val fallback = quickSearchFallbackTerm(literal)
                    ?: return@withContext emptyList()
                keys = literalSearchKeys(fallback, sources)
                if (keys.isEmpty()) keys = literalSearchKeys(fallback.take(3), sources)
            }
            if (keys.isEmpty()) return@withContext emptyList()
            loadWordSearchIndex(keys)
        }
        val literalHits = rankQuickIndex(quickIndex, query, sources)
        if (literalHits.isNotEmpty()) return literalHits
        val concepts = withContext(Dispatchers.IO) { searchConcepts?.concepts() }.orEmpty()
        val relevant = concepts.filter { conceptRelevance(it, parsed, allowFuzzy = false) > 0 }
            .ifEmpty { concepts.filter { conceptRelevance(it, parsed, allowFuzzy = true) > 0 } }
        val conceptKeys = relevant.asSequence()
            .flatMap { it.ayahKeys.asSequence() }
            .distinct()
            .take(600)
            .toList()
            .toIntArray()
        if (conceptKeys.isEmpty()) return emptyList()
        val conceptIndex = withContext(Dispatchers.IO) { loadWordSearchIndex(conceptKeys) }
        return rankQuickIndex(conceptIndex, query, sources, relevant)
    }

    private suspend fun rankQuickIndex(
        index: List<WordSearchIndexEntry>,
        query: String,
        sources: WordSearchSources,
        concepts: List<SearchConcept> = emptyList(),
    ): List<WordSearchHit> {
        if (index.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            DevProfiling.trace("searchRankQuick") {
                matchWordSearch(
                    index,
                    query,
                    WORD_SEARCH_MAX_HITS,
                    concepts = concepts,
                    checkCancelled = context::ensureActive,
                    sources = sources,
                )
            }
        }
    }

    /** Warms the compact semantic candidate set without competing with typing. */
    suspend fun warmSearch() = withContext(Dispatchers.IO) {
        searchConcepts?.concepts()
    }

    private suspend fun searchData() = coroutineScope {
        val index = async(Dispatchers.IO) { wordSearchIndex() }
        val vocabulary = async(Dispatchers.IO) { searchConcepts?.vocabulary() }
        index.await() to vocabulary.await()
    }

    @Synchronized
    private fun wordSearchIndex(): List<WordSearchIndexEntry> = runtimeViews.getOrBuild(
        { wordSearchIndex }, { wordSearchIndex = it }, { loadWordSearchIndex() },
    )

    private fun literalSearchKeys(term: String, sources: WordSearchSources): IntArray {
        val escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val selects = buildList {
            if (sources.wordGloss) {
                add("SELECT surah_id, ayah_number FROM words WHERE LOWER(translation_en) LIKE ? ESCAPE '\\'")
            }
            if (sources.verseTranslation) {
                add("SELECT surah_id, ayah_number FROM ayahs WHERE LOWER(translation_en) LIKE ? ESCAPE '\\'")
            }
        }
        if (selects.isEmpty()) return intArrayOf()
        val pattern = "%$escaped%"
        val dbKeys = queryList(
            selects.joinToString(" UNION ", postfix = " ORDER BY surah_id, ayah_number LIMIT 600"),
            Array(selects.size) { pattern },
        ) { c -> c.getInt(0) * 1_000 + c.getInt(1) }
        // The bundled word-gloss column is withheld, so gloss matches also come
        // from the fresh runtime snapshot (an in-memory substring scan).
        if (!sources.wordGloss) return dbKeys.toIntArray()
        val runtimeKeys = runtimeMushaf?.snapshotWords()?.values?.asSequence()
            ?.filter { it.translation.lowercase().contains(term) }
            ?.map { it.surahId * 1_000 + it.ayahNumber }
            ?.toList().orEmpty()
        return (dbKeys + runtimeKeys).distinct().toIntArray()
    }

    private fun loadWordSearchIndex(keys: IntArray? = null): List<WordSearchIndexEntry> = DevProfiling.trace(
        if (keys == null) "wordSearchIndexFull" else "wordSearchIndexKeys",
    ) {
        if (keys != null && keys.isEmpty()) return@trace emptyList()
        val ayahFilter = keys?.let { wordSearchAyahFilter("a", it) }.orEmpty()
        val wordFilter = keys?.let { wordSearchAyahFilter("w", it) }.orEmpty()
        // Word gloss lives in the runtime cache, never in the bundled database.
        val runtime = runtimeMushaf?.snapshotWords().orEmpty()
        // Arabic search keys: 77,428 words but only ~14.7k distinct stripped
        // forms, so share one String per form (~3 MB of duplicates saved).
        val arabicKeys = HashMap<String, String>(16_384)
        // Read ayah-wide strings only 6,236 times. Joining them onto the word
        // cursor decoded and discarded the same large strings 77,428 times,
        // making the first search pay for ~31 M transient characters.
        val contexts = HashMap<Int, WordSearchAyahContext>(keys?.size ?: 7_000)
        database.db.rawQuery(
            """
            SELECT a.surah_id, a.ayah_number, a.translation_en,
                   s.name_transliteration, s.name_arabic, a.text_uthmani
            FROM ayahs a
            JOIN surahs s ON s.id = a.surah_id
            $ayahFilter
            ORDER BY a.surah_id, a.ayah_number
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val surahId = c.getInt(0)
                val ayahNumber = c.getInt(1)
                contexts[surahId * 1_000 + ayahNumber] = WordSearchAyahContext(
                    // Arabic search shows and scans the ayah's own text;
                    // held once per ayah like the translation beside it.
                    ayahText = c.getString(5),
                    ayahTranslation = translation(surahId, ayahNumber, c.getString(2)),
                    surahNameTransliteration = EnglishTypography.typesetName(c.getString(3)),
                    surahNameArabic = c.getString(4),
                )
            }
        }
        val built = queryList(
            """
            SELECT w.surah_id, w.ayah_number, w.position, w.arabic, w.translation_en,
                   COALESCE(m.root, '')
            FROM words w
            LEFT JOIN word_morphology m
              ON m.surah_id = w.surah_id AND m.ayah_number = w.ayah_number AND m.position = w.position
            $wordFilter
            ORDER BY w.surah_id, w.ayah_number, w.position
            """.trimIndent(),
            null,
        ) { c ->
            val surahId = c.getInt(0)
            val ayahNumber = c.getInt(1)
            val arabic = c.getString(3)
            // Word gloss lives in the runtime cache; fall back to the bundled
            // column only for databases that still carry it (JVM fixtures).
            val translation = runtime["$surahId:$ayahNumber:${c.getInt(2)}"]?.translation
                ?: c.getString(4)
            WordSearchIndexEntry(
                surahId = surahId,
                ayahNumber = ayahNumber,
                position = c.getInt(2),
                arabic = arabic,
                arabicNorm = normalizeArabicForSearch(arabic).let { arabicKeys.getOrPut(it) { it } },
                translation = translation,
                translationLower = translation.lowercase(),
                transliteration = "",
                transliterationLower = "",
                root = c.getString(5),
                context = checkNotNull(contexts[surahId * 1_000 + ayahNumber]) {
                    "Missing search context for $surahId:$ayahNumber"
                },
            )
        }
        built
    }

    /** Root concordance: count + every occurrence in Quranic order, joined
     *  with the word's Arabic/gloss and surah name for the jump list. */
    suspend fun rootSummary(root: String): RootSummary? = withContext(Dispatchers.IO) {
        if (root.isBlank()) return@withContext null
        val count = database.db.rawQuery(
            "SELECT occurrence_count FROM roots WHERE root = ?",
            arrayOf(root),
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        if (count == 0) return@withContext null
        val runtime = runtimeMushaf?.snapshotWords().orEmpty()
        val occurrences = queryList(
            """
            SELECT o.surah_id, o.ayah_number, o.position,
                   w.arabic, w.translation_en, s.name_transliteration
            FROM root_occurrences o
            JOIN words w
              ON w.surah_id = o.surah_id
             AND w.ayah_number = o.ayah_number
             AND w.position = o.position
            JOIN surahs s ON s.id = o.surah_id
            WHERE o.root = ?
            ORDER BY o.surah_id, o.ayah_number, o.position
            """.trimIndent(),
            arrayOf(root),
        ) { c ->
            RootOccurrence(
                surahId = c.getInt(0),
                ayahNumber = c.getInt(1),
                position = c.getInt(2),
                arabic = c.getString(3),
                translation = EnglishTypography.typesetName(
                    runtime["${c.getInt(0)}:${c.getInt(1)}:${c.getInt(2)}"]?.translation ?: c.getString(4),
                ),
                surahNameTransliteration = EnglishTypography.typesetName(c.getString(5)),
            )
        }
        // Every rendering of every form under this root: the counts add up to
        // the form's frequency, and they elect its English gloss. Rows come
        // back ungrouped so each word's gloss can be overlaid from the runtime
        // cache; [LemmaGloss.pick] pools the single votes by normalized key,
        // which is what the former GROUP BY translation_en did in SQL.
        val renderings = queryList(
            """
            SELECT m.lemma, m.pos, m.surah_id, m.ayah_number, m.position
            FROM word_morphology m
            JOIN words w
              ON w.surah_id = m.surah_id
             AND w.ayah_number = m.ayah_number
             AND w.position = m.position
            WHERE m.root = ? AND m.lemma <> ''
            """.trimIndent(),
            arrayOf(root),
        ) { c ->
            LemmaRendering(
                lemma = c.getString(0),
                pos = c.getString(1),
                vote = GlossVote(
                    translation = runtime["${c.getInt(2)}:${c.getInt(3)}:${c.getInt(4)}"]?.translation
                        .orEmpty(),
                    count = 1,
                ),
            )
        }
        val lemmas = renderings
            .groupBy { it.lemma to it.pos }
            .map { (form, rows) ->
                RootLemmaSummary(
                    lemma = form.first,
                    pos = form.second,
                    occurrenceCount = rows.sumOf { it.vote.count },
                    gloss = LemmaGloss.pick(rows.map { it.vote }),
                )
            }
            .sortedWith(
                compareByDescending<RootLemmaSummary> { it.occurrenceCount }
                    .thenBy { it.lemma }
                    .thenBy { it.pos },
            )
        RootSummary(
            root = root,
            occurrenceCount = count,
            occurrences = occurrences,
            lemmas = lemmas,
        )
    }

    /** Verse openings marked ۞, for playback entry rather than word timing edits. */
    suspend fun hizbAyahs(surahId: Int): Set<Int> = withContext(Dispatchers.IO) {
        database.db.rawQuery(
            "SELECT ayah_number FROM ayahs WHERE surah_id = ? AND instr(text_uthmani, '۞') > 0",
            arrayOf(surahId.toString()),
        ).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getInt(0)) }
        }
    }

    private data class DefaultTimingRows(
        val segments: Map<Int, List<Segment>>,
        val audioOnsets: Map<Int, Long>,
    )

    private fun defaultTimingRows(reciterId: Int, surahId: Int): DefaultTimingRows {
        return database.db.rawQuery(
            "SELECT ayah_number, segments, audio_onset_ms FROM timings " +
                "WHERE reciter_id = ? AND surah_id = ?",
            arrayOf(reciterId.toString(), surahId.toString()),
        ).use { c ->
            val segments = mutableMapOf<Int, List<Segment>>()
            val audioOnsets = mutableMapOf<Int, Long>()
            while (c.moveToNext()) {
                val ayah = c.getInt(0)
                segments[ayah] = parseSegments(c.getString(1))
                c.getLong(2).takeIf { it > 0L }?.let { audioOnsets[ayah] = it }
            }
            DefaultTimingRows(segments, audioOnsets)
        }
    }

    /** Bundled timings with no Lab overrides; reset uses the same baseline as listening. */
    suspend fun defaultTimings(reciterId: Int, surahId: Int): Map<Int, List<Segment>> =
        withContext(Dispatchers.IO) {
            defaultTimingRows(reciterId, surahId).segments
        }

    /** ayah number -> word segments, for one reciter and surah. Any
     * hand-corrected override from the Timings Lab takes precedence over the
     * provider row, so the reader immediately reflects edits. The MP3 voice
     * onset remains authoritative; only legacy clock versions are rebased as
     * a whole, while current Lab boundaries remain exact. A rebased row is
     * written back once, so the Lab, the reader and an exported patch all
     * describe the same marks. */
    suspend fun timings(reciterId: Int, surahId: Int): Map<Int, List<Segment>> =
        withContext(Dispatchers.IO) {
            val bundled = defaultTimingRows(reciterId, surahId)
            if (timingOverrides == null) return@withContext bundled.segments
            val overrides = timingOverrides.overrides.value
            if (overrides.isEmpty() || !overrides.keys.any { it.reciterId == reciterId && it.surahId == surahId }) {
                return@withContext bundled.segments
            }
            val merged = bundled.segments.toMutableMap()
            for (entry in overrides) {
                val key = entry.key
                if (key.reciterId != reciterId || key.surahId != surahId) continue
                val bundledRow = bundled.segments[key.ayah].orEmpty()
                val migrating = timingOverrides.needsClockMigration(key)
                val aligned = alignToAudioClock(
                    segments = entry.value,
                    bundled = bundledRow,
                    onsetMs = bundled.audioOnsets[key.ayah] ?: 0L,
                    migrateWholeRow = migrating,
                )
                merged[key.ayah] = aligned
                if (migrating && bundledRow.isNotEmpty()) {
                    timingOverrides.set(OverrideEntry(key, aligned))
                }
            }
            merged
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Best-effort like the rest of the parse: a malformed row (the DB is
         * build-validated, so only conceivable via corruption) yields no
         * highlighting for that ayah rather than crashing the reader. */
        fun parseSegments(raw: String): List<Segment> =
            runCatching {
                json.decodeFromString<List<List<Long>>>(raw)
                    .filter { it.size >= 3 }
                    .map { Segment(it[0].toInt(), it[1], it[2]) }
                    .sortedBy { it.startMs }
            }.getOrDefault(emptyList())
    }
}

/** One (form, English rendering) tally row backing a root's lemma list. */
private data class LemmaRendering(val lemma: String, val pos: String, val vote: GlossVote)

/** Words as the eye reads them: runs of text between spaces. */
internal fun wordCount(text: String): Int = text.splitToSequence(' ', '\n').count { it.isNotBlank() }

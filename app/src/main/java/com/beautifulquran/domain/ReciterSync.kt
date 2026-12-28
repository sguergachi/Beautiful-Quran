package com.beautifulquran.domain

/** Visual clock calibration for a reciter whose source-aligned ink lands late. */
object ReciterSync {
    /** Hani ran 100 ms early on Quran.com's times; the phoneme aligner's 50 ms come on top. */
    internal const val HANI_AR_RIFAI_ID = 7
    internal const val HANI_ADVANCE_MS = 150L
    internal const val YASSER_AL_DOSARI_ID = 9
    internal const val YASSER_ADVANCE_MS = 200L
    internal const val TAWFEEK_AS_SAWAIGH_ID = 20
    internal const val TAWFEEK_ADVANCE_MS = 100L

    /** Ghamdi, Maher, Ajmi, Fares Abbad, Hudhaify and Noreen Siddique: our own alignment, run as Tawfeek's. */
    internal val OWN_ALIGNMENT_IDS = 21..26
    internal const val OWN_ALIGNMENT_ADVANCE_MS = 100L

    /**
     * Voices re-timed by the phoneme aligner (the Murattals of Alafasy, Husary, Abdul Basit and
     * Minshawi, As-Sudais, Ash-Shuraym, Al-Shatri, both Mujawwads, the Muallim, Al-Tablawi). It marks a word where its first letter is sure, a median 40-60 ms after the
     * times they shipped with before; this keeps their ink where it was.
     */
    internal val PHONEME_ALIGNED_IDS = setOf(1, 2, 3, 4, 5, 6, 14, 16, 17, 18, 19)
    internal const val PHONEME_ALIGNED_ADVANCE_MS = 50L

    /** Source-clock calibration only; output latency belongs to the presentation clock. */
    fun highlightAdvanceMs(reciterId: Int): Long = when (reciterId) {
        HANI_AR_RIFAI_ID -> HANI_ADVANCE_MS
        YASSER_AL_DOSARI_ID -> YASSER_ADVANCE_MS
        TAWFEEK_AS_SAWAIGH_ID -> TAWFEEK_ADVANCE_MS
        in OWN_ALIGNMENT_IDS -> OWN_ALIGNMENT_ADVANCE_MS
        in PHONEME_ALIGNED_IDS -> PHONEME_ALIGNED_ADVANCE_MS
        else -> 0L
    }
}

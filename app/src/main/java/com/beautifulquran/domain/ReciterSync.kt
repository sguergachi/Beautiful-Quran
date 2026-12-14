package com.beautifulquran.domain

/** Visual clock calibration for a reciter whose source-aligned ink lands late. */
object ReciterSync {
    internal const val HANI_AR_RIFAI_ID = 7
    internal const val HANI_ADVANCE_MS = 100L
    internal const val YASSER_AL_DOSARI_ID = 9
    internal const val YASSER_ADVANCE_MS = 200L
    internal const val TAWFEEK_AS_SAWAIGH_ID = 20
    internal const val TAWFEEK_ADVANCE_MS = 100L

    /** Ghamdi, Maher, Ajmi, Fares Abbad, Hudhaify and Noreen Siddique: our own alignment, run as Tawfeek's. */
    internal val OWN_ALIGNMENT_IDS = 21..26
    internal const val OWN_ALIGNMENT_ADVANCE_MS = 100L

    /** Source-clock calibration only; output latency belongs to the presentation clock. */
    fun highlightAdvanceMs(reciterId: Int): Long = when (reciterId) {
        HANI_AR_RIFAI_ID -> HANI_ADVANCE_MS
        YASSER_AL_DOSARI_ID -> YASSER_ADVANCE_MS
        TAWFEEK_AS_SAWAIGH_ID -> TAWFEEK_ADVANCE_MS
        in OWN_ALIGNMENT_IDS -> OWN_ALIGNMENT_ADVANCE_MS
        else -> 0L
    }
}

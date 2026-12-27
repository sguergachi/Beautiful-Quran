package com.beautifulquran.ui.reader

/**
 * A word start focuses only its requested verse; natural handoffs can prepare the next verse.
 * [openingAyah] is that preparation after a pause between verses: the next
 * verse's cover lifts late in the silence, so it is clear of its first word's
 * wash, while the verse just recited stays in hand and the page does not move.
 */
internal fun readerAyahInkPolicyActive(
    ayah: Int,
    inkAyah: Int?,
    fadeLedAyah: Int?,
    awaitingWordStart: Boolean,
    openingAyah: Int? = null,
): Boolean = ayah == inkAyah || !awaitingWordStart && (ayah == fadeLedAyah || ayah == openingAyah)

package com.beautifulquran.domain

/**
 * Quiet that the word timings still call a sounding word.
 *
 * The onset scan stores a few-millisecond click as the first letter, and the
 * verse itself starts seconds later, inside that word. A pause drawn across
 * a word boundary has the same shape. [endMs] is the next voiced sample.
 */
internal data class AudibleSilence(val startMs: Long, val endMs: Long)

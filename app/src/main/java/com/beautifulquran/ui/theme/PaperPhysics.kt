package com.beautifulquran.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * How the reader's chrome moves: away at once, most of the way there in a
 * blink, then a long soft landing. Never a bounce. docs/DESIGN.md, "Motion".
 *
 * The shape is Windows 8's cubic-bezier(0.1, 0.9, 0.2, 1), made with
 * overdamped springs rather than a timed curve: they cannot pass their mark
 * from rest, and anything touched again mid-way turns round at the speed it
 * already has, where a curve would jolt.
 */
internal object PaperPhysics {
    /** Finer than a pixel of a full-height sheet, so the tail lands and never snaps. */
    private const val FRACTION = 0.0004f

    /** A sheet of paper arriving or changing size: 80 % in ~0.12 s, landed by ~0.4 s. */
    fun <T> sheet(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(dampingRatio = 1.85f, stiffness = 1950f, visibilityThreshold = visibilityThreshold)

    /** A small mark changing shape or place, or paper going away: a little shorter. */
    fun <T> mark(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(dampingRatio = 1.6f, stiffness = 2700f, visibilityThreshold = visibilityThreshold)

    /** A mark turning into another where it stands, slow enough to be watched: landed by ~0.4 s. */
    fun <T> turn(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(dampingRatio = 1.25f, stiffness = 620f, visibilityThreshold = visibilityThreshold)

    /** A mark running once round and home again: ~0.6 s. */
    fun <T> lap(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(dampingRatio = 1.2f, stiffness = 330f, visibilityThreshold = visibilityThreshold)

    /** [sheet], [mark] and [turn] for a 0..1 progress. */
    val sheetFraction: SpringSpec<Float> = sheet(FRACTION)
    val awayFraction: SpringSpec<Float> = mark(FRACTION)
    val turnFraction: SpringSpec<Float> = turn(FRACTION)

    /** Ink arriving or changing colour. */
    fun <T> ink(): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, stiffness = 1200f)

    /** Ink leaving, clear of whatever follows it. */
    fun <T> inkOut(): SpringSpec<T> = spring(Spring.DampingRatioNoBouncy, stiffness = 3800f)
}

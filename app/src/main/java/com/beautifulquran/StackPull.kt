package com.beautifulquran

import kotlin.math.abs
import kotlin.math.sign

/**
 * How hard a sheet of the paper stack holds on to a horizontal pull.
 *
 * Distances are fractions of the sheet width, velocities are widths per second,
 * and both are signed: positive turns toward the next layer.
 */
internal class StackPull(
    /** Pull that commits the turn on release, whatever the speed. */
    private val turnPull: Float,
    /** Release speed that commits a shorter pull. */
    private val flingVelocity: Float,
    /** Least pull a fling needs; a flick shorter than this springs back. */
    private val flingPull: Float,
    /** Fraction of the finger's travel the sheet follows as the pull begins. */
    private val initialGive: Float,
    /** Pull at which the elastic has let go and the sheet is under the finger again. */
    private val elasticPull: Float,
) {
    /**
     * How far the sheet moves for a finger that has pulled [pull]. The sheet
     * lags at first, then gives way and catches up. It depends only on the
     * distance, so easing the finger back retraces the same path.
     */
    fun sheetTravel(pull: Float): Float {
        if (elasticPull <= 0f) return pull
        val t = (abs(pull) / elasticPull).coerceIn(0f, 1f)
        val released = t * t * (3f - 2f * t)
        return pull * (initialGive + (1f - initialGive) * released)
    }

    /**
     * -1 or 1 to turn one layer that way, 0 to spring back. Flinging the sheet
     * back against its own pull cancels the turn, however far it was pulled.
     */
    fun turnDirection(pull: Float, velocity: Float): Int {
        val flung = abs(velocity) > flingVelocity
        return when {
            flung && pull * velocity < 0f -> 0
            abs(pull) > turnPull -> pull.sign.toInt()
            flung && abs(pull) >= flingPull -> velocity.sign.toInt()
            else -> 0
        }
    }

    companion object {
        /** Chapters, Settings and the other sheets: a light flick turns them. */
        val Light = StackPull(
            turnPull = 0.15f,
            flingVelocity = 0.30f,
            flingPull = 0f,
            initialGive = 1f,
            elasticPull = 0f,
        )

        /**
         * From an open chapter back to Chapters. A stray sideways brush while
         * reading must not lose the page, so the sheet stretches first and needs
         * a deliberate pull.
         */
        val Reader = StackPull(
            turnPull = 0.28f,
            flingVelocity = 1.2f,
            flingPull = 0.12f,
            initialGive = 0.25f,
            elasticPull = 0.40f,
        )

        /** Settings from an open chapter: the same elastic, letting go a little sooner. */
        val ReaderToSettings = StackPull(
            turnPull = 0.23f,
            flingVelocity = 1.0f,
            flingPull = 0.10f,
            initialGive = 0.30f,
            elasticPull = 0.34f,
        )

        /**
         * The feel of a sheet pulled [pull] widths, signed as in [turnDirection].
         * [fromChapter] is a pull that began on an open chapter.
         */
        fun forPull(fromChapter: Boolean, pull: Float): StackPull = when {
            !fromChapter -> Light
            pull > 0f -> ReaderToSettings
            else -> Reader
        }
    }
}

package com.beautifulquran.ui.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext

/**
 * A ribbon as hanging cloth. docs/DESIGN.md, "Bookmark ribbon".
 *
 * Length is weight: the more cloth is out, the harder it pulls the rest after
 * it, so a tall verse's ribbon falls faster than a short one's. It falls
 * straight. Only a long drop leans, once and slightly, as the air catches the
 * cloth, and eases back as it lands: it never sways from side to side. Position,
 * speed and lean are all continuous, including when a tap turns it round
 * mid-fall. Everything is in dp and seconds.
 */
internal class RibbonCloth(down: Boolean) {
    /** Cloth out beyond the idle tip. Only meaningful while [moving]. */
    private var paid = 0f
    private var speed = 0f
    /** How far the tail leans, and how fast that is changing. */
    private var lean = 0f
    private var leanSpeed = 0f

    var down = down
        private set
    var moving = false
        private set

    /** Bumped each step, so a draw that reads it follows the cloth. */
    var frame by mutableIntStateOf(0)
        private set

    /** Cloth out beyond the tip, for a ribbon with [travel] to fall. */
    fun paidOut(travel: Float): Float = when {
        moving -> paid
        down -> travel
        else -> 0f
    }

    /** At rest, at once. */
    fun rest(down: Boolean) {
        this.down = down
        still()
    }

    /** Starts moving from wherever the cloth is now, at the speed it has. */
    fun release(down: Boolean, travel: Float) {
        if (!moving) paid = paidOut(travel)
        this.down = down
        moving = true
        frame++
    }

    /** Runs a released ribbon until it hangs still. */
    suspend fun settle(travel: () -> Float) {
        val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f) return still()
        var last = withFrameNanos { it }
        while (moving) {
            withFrameNanos { now ->
                // A dropped frame slows the fall for a moment; it never jumps.
                val seconds = ((now - last) / 1e9f / scale).coerceIn(0f, MAX_FRAME)
                last = now
                advance(seconds, travel())
            }
        }
    }

    fun advance(seconds: Float, travel: Float) {
        if (!moving) return
        val steps = (seconds / STEP).toInt() + 1
        repeat(steps) { step(seconds / steps, travel) }
        val left = abs(paid - if (down) travel else 0f)
        val leaning = abs(lean) > 0.04f || abs(leanSpeed) > 0.4f
        if (left < 0.1f && abs(speed) < 2f && !leaning) still() else frame++
    }

    private fun still() {
        moving = false
        speed = 0f
        lean = 0f
        leanSpeed = 0f
        frame++
    }

    private fun step(dt: Float, travel: Float) {
        val out = BookmarkNubLengthDp + paid.coerceAtLeast(0f)
        val heavy = out / (out + 500f)
        val pull = if (down) {
            // Gravity on what already hangs, against the air, until the fold
            // takes the weight and lets the last of it down softly.
            val terminal = 900f + 1900f * heavy
            val fall = GRAVITY * out / (out + PEEL) * (1f - speed * abs(speed) / (terminal * terminal))
            minOf(CATCH * CATCH * (travel - paid) - 2f * 0.78f * CATCH * speed, fall)
        } else {
            // Gathered up: long cloth is slow to lift, and never passes the tip.
            val lift = 9000f * (1f - 0.6f * heavy) * (1f - speed * speed / (2600f * 2600f))
            maxOf(-CATCH * CATCH * paid - 2f * 1.05f * CATCH * speed, -lift)
        }
        speed += pull * dt
        paid += speed * dt

        // The air catches the cloth once there is enough of it to catch, always
        // to the one side. Gathered up, it is drawn straight.
        val hanging = 60f + 840f * (1f - exp(-out / 840f))
        val rate = FIRST_SWING / 2f * sqrt(GRAVITY / hanging)
        val caught = ((paid - 60f) / 240f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        val push = if (down) LEAN * caught * speed.coerceAtLeast(0f) / (abs(speed) + 500f) else 0f
        leanSpeed += (rate * rate * (push - lean) - 2f * rate * leanSpeed) * dt
        lean += leanSpeed * dt
    }

    /** Sideways drift at [fromTail]: 0 at the tail, 1 at the fold, where it is held. */
    fun drift(fromTail: Float): Float {
        if (!moving) return 0f
        // The shape a hanging chain takes in its slowest swing: one clean bow.
        return lean * besselJ0Squared(FIRST_SWING * FIRST_SWING * fromTail.coerceIn(0f, 1f))
    }

    internal companion object {
        /** The lean a long fall works toward; it lands before getting there. */
        private const val LEAN = 3f
        private const val GRAVITY = 6500f
        /** Cloth that must hang before its weight beats the fold's grip. */
        private const val PEEL = 36f
        private const val CATCH = 13f
        private const val STEP = 1f / 480f
        private const val MAX_FRAME = 1f / 30f
        /** First zero of J0. */
        private const val FIRST_SWING = 2.4048f

        /** Bessel J0(sqrt([x2])) by its series; exact to a hair for the range used. */
        fun besselJ0Squared(x2: Float): Float {
            val q = -x2 / 4.0
            var term = 1.0
            var sum = 1.0
            for (k in 1..8) {
                term *= q / (k * k)
                sum += term
            }
            return sum.toFloat()
        }
    }
}

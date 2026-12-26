package com.beautifulquran.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperPhysicsTest {
    private fun run(spec: SpringSpec<Float>) =
        TargetBasedAnimation(spec, Float.VectorConverter, 0f, 1f)

    private fun TargetBasedAnimation<Float, *>.after(ms: Int) = getValueFromNanos(ms * 1_000_000L)

    @Test
    fun paperLeavesFastLandsSoftlyAndNeverBounces() {
        listOf(PaperPhysics.sheetFraction, PaperPhysics.awayFraction).forEach { spec ->
            val move = run(spec)
            val values = (0..1000).map { move.after(it) }
            assertTrue("passed its mark", values.all { it <= 1f })
            assertTrue("turned back", values.zipWithNext().all { (a, b) -> b >= a })
            // Fast: most of the way in an eighth of a second.
            assertTrue("slow off the mark: ${move.after(125)}", move.after(125) > 0.75f)
            // Soft: the last fifth takes longer than the first four.
            val most = values.indexOfFirst { it >= 0.8f }
            val landed = values.indexOfFirst { it >= 0.99f }
            assertTrue("no tail: $most, $landed", landed - most > most)
            assertTrue("drags: $landed", landed < 400)
        }
    }

    @Test
    fun inkNeverOvershoots() {
        listOf(PaperPhysics.ink<Float>(), PaperPhysics.inkOut()).forEach { spec ->
            val move = run(spec)
            assertTrue((0..600).all { move.after(it) <= 1f })
        }
    }
}

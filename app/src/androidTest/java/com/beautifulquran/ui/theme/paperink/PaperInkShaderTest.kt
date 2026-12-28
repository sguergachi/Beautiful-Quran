package com.beautifulquran.ui.theme.paperink

import android.graphics.RuntimeShader
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The paper ink shader compiles only on a device: a syntax slip, or a uniform
 * the Kotlin side sets that the shader lacks, throws as the first word is drawn.
 */
@RunWith(AndroidJUnit4::class)
class PaperInkShaderTest {
    @Test
    fun readerShaderCompilesWithEveryUniformItIsGiven() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = context.assets.open("paper-ink/ink.agsl").bufferedReader().use { it.readText() }
        val shader = RuntimeShader(source)
        for (name in listOf("progress", "wet", "underProgress", "underWet", "underUnread", "repeatPass",
            "repeatTint", "retained", "evaporation", "unreadAlpha")) {
            shader.setFloatUniform(name, 0f)
        }
    }
}

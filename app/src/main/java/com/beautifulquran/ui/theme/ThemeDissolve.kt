package com.beautifulquran.ui.theme

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import com.beautifulquran.data.ThemeMode
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** The whole screen passing from one paper to the next. */
internal const val THEME_DISSOLVE_MS = 420

/**
 * Frames the old picture holds, whole, while the new theme lays itself out
 * beneath: the verses, ornament and cached word layers re-ink over the first few.
 */
private const val THEME_SETTLE_FRAMES = 3

/** How much of the old picture is left when the system bar's icons turn over. */
private const val THEME_BARS_TURN_AT = 0.6f

/** A window that will not be copied (stopped, or no surface) changes at once instead. */
private const val THEME_COPY_TIMEOUT_MS = 250L

/** What a theme choice resolves to: SYSTEM needs the system's own light or dark. */
data class ShownTheme(val mode: ThemeMode, val systemDark: Boolean)

/**
 * A theme change as one dissolve of the whole screen.
 *
 * Parts of a sheet re-ink at different speeds, so swapping colours in view
 * shows them changing piece by piece. Instead the screen as it stands is
 * pictured, everything changes under the picture, and the picture fades. The
 * app must paint from [shown], never from the setting, or it changes early.
 */
@Stable
class ThemeDissolve(initial: ShownTheme) {
    var shown by mutableStateOf(initial)
        private set

    /**
     * The theme the system bar's icons suit. They are the system's, outside the
     * picture, so they turn over midway: with [shown] they would go pale while
     * the paper behind them was still cream, and the clock would vanish.
     */
    var bars by mutableStateOf(initial)
        private set
    var picture by mutableStateOf<ImageBitmap?>(null)
        private set
    var pictureAlpha by mutableFloatStateOf(0f)
        private set

    /**
     * Safe to cancel for a newer choice at any point: the next copy pictures
     * the half-finished dissolve, so the change carries on from what is seen.
     */
    suspend fun changeTo(wanted: ShownTheme, copyScreen: suspend () -> ImageBitmap?) {
        if (wanted != shown) {
            val copy = copyScreen()
            // One snapshot: the picture covers the screen in the frame that changes it.
            picture = copy
            pictureAlpha = 1f
            shown = wanted
        }
        if (picture == null) {
            bars = shown
            return
        }
        repeat(THEME_SETTLE_FRAMES) { withFrameNanos { } }
        animate(
            initialValue = pictureAlpha,
            targetValue = 0f,
            animationSpec = tween(THEME_DISSOLVE_MS, easing = FastOutSlowInEasing),
        ) { value, _ ->
            pictureAlpha = value
            if (value <= THEME_BARS_TURN_AT) bars = shown
        }
        picture = null
    }
}

@Composable
fun rememberThemeDissolve(mode: ThemeMode, systemDark: Boolean, window: Window): ThemeDissolve {
    val wanted = ShownTheme(mode, systemDark)
    val dissolve = remember { ThemeDissolve(wanted) }
    val view = LocalView.current
    LaunchedEffect(wanted) { dissolve.changeTo(wanted) { copyOf(view, window) } }
    return dissolve
}

/** The fading picture. Put it over everything; it takes no touches. */
@Composable
fun ThemeDissolvePicture(dissolve: ThemeDissolve, modifier: Modifier = Modifier) {
    val picture = dissolve.picture ?: return
    Canvas(modifier.fillMaxSize()) { drawImage(picture, alpha = dissolve.pictureAlpha) }
}

private suspend fun copyOf(view: View, window: Window): ImageBitmap? {
    if (view.width <= 0 || view.height <= 0) return null
    // The window's own gamut: a narrower copy would shift the gold and the
    // greens in the frame the picture goes up.
    val space = if (window.isWideColorGamut) ColorSpace.Named.DISPLAY_P3 else ColorSpace.Named.SRGB
    val bitmap = Bitmap.createBitmap(
        view.width, view.height, Bitmap.Config.ARGB_8888, false, ColorSpace.get(space),
    )
    val at = IntArray(2).also(view::getLocationInWindow)
    val source = Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
    val copied = withTimeoutOrNull(THEME_COPY_TIMEOUT_MS) {
        suspendCancellableCoroutine { waiting ->
            try {
                PixelCopy.request(
                    window, source, bitmap,
                    { result -> if (waiting.isActive) waiting.resume(result == PixelCopy.SUCCESS) },
                    Handler(Looper.getMainLooper()),
                )
            } catch (_: IllegalArgumentException) {
                // The window has no surface to copy.
                waiting.resume(false)
            }
        }
    }
    return if (copied == true) bitmap.asImageBitmap().also { it.prepareToDraw() } else null
}

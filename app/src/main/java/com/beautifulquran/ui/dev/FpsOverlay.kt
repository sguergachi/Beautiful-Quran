package com.beautifulquran.ui.dev

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beautifulquran.domain.FrameRateMeter
import com.beautifulquran.domain.FrameRateReading
import kotlinx.coroutines.delay

/**
 * Developer-only frame-rate readout (Settings → Developer → Frame rate
 * overlay). Reads the platform's per-frame metrics for this window, so the
 * number is the rate the app really presented, not a timer's guess: an ink
 * wash held at 60 Hz by the display reads 60, one that misses deadlines reads
 * "late". It takes no touches and asks for no frames of its own; its text
 * changes twice a second, so an otherwise still screen shows a couple of fps.
 */
@Composable
fun FpsOverlay(modifier: Modifier = Modifier) {
    val activity = LocalActivity.current
    val view = LocalView.current
    val meter = remember { FrameRateMeter() }
    var reading by remember { mutableStateOf<FrameRateReading?>(null) }

    DisposableEffect(activity) {
        val window: Window? = activity?.window
        if (window == null) return@DisposableEffect onDispose { }
        val thread = HandlerThread("bq-fps-overlay").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            meter.add(
                metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
                metrics.getMetric(FrameMetrics.TOTAL_DURATION),
                // The platform's own deadline for this frame (API 31+).
                if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else 0L,
            )
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
        onDispose {
            window.removeOnFrameMetricsAvailableListener(listener)
            thread.quitSafely()
        }
    }
    LaunchedEffect(meter) {
        while (true) {
            delay(500)
            reading = meter.reading(System.nanoTime(), view.display?.refreshRate ?: 0f)
        }
    }

    val shown = reading ?: return
    Column(
        modifier
            .statusBarsPadding()
            .padding(top = 4.dp, end = 8.dp)
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        shown.lines().forEach { line ->
            Text(
                line,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

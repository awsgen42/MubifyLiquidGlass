package studio.mubilabs.glasslab

import android.content.Context
import studio.mubilabs.glass.live.LiquidGlassButton
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong

internal data class FrameReport(
    val count: Int, val medianMs: Double, val p95Ms: Double,
    val overBudget: Int, val compared: Int, val estimated: Int, val lostReports: Long
)

/** Window callback data stays off the Compose snapshot system until the run ends. */
internal class FrameSeries(refreshHz: Float) {
    private val interval = if (refreshHz.isFinite() && refreshHz > 0f)
        (1_000_000_000.0 / refreshHz).roundToLong() else 0L
    private var frames = LongArray(1440)
    private var count = 0
    private var over = 0
    private var compared = 0
    private var estimated = 0
    private var lost = 0L

    @Synchronized
    fun add(durationNs: Long, deadlineNs: Long, reportsDropped: Int = 0) {
        lost += reportsDropped.coerceAtLeast(0)
        if (durationNs <= 0L) return
        if (count == frames.size) frames = frames.copyOf(frames.size * 2)
        frames[count++] = durationNs
        val budget = if (deadlineNs > 0L) deadlineNs else interval
        if (budget <= 0L) return
        compared++
        if (deadlineNs <= 0L) estimated++
        if (durationNs > budget) over++
    }

    @Synchronized
    fun report(): FrameReport? {
        if (count == 0) return null
        val sorted = frames.copyOf(count).apply { sort() }
        val median = (sorted[(count - 1) / 2].toDouble() + sorted[count / 2]) / 2.0
        val p95 = sorted[ceil(count * .95).toInt() - 1]
        return FrameReport(count, median / 1e6, p95 / 1e6, over, compared, estimated, lost)
    }
}

private tailrec fun Context.activityForFrames(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.activityForFrames()
    else -> null
}

internal sealed interface CheckState {
    data object Idle : CheckState
    data object Running : CheckState
    data object Unavailable : CheckState
    data class Finished(val report: FrameReport?) : CheckState
}

@Composable
private fun CaptureFrames(activity: ComponentActivity, mode: String, done: (CheckState) -> Unit) {
    DisposableEffect(activity, mode) {
        val window = activity.window
        val series = FrameSeries(window.decorView.display?.refreshRate ?: 0f)
        val worker = HandlerThread("Glass frame timing")
        val ui = Handler(Looper.getMainLooper())
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, lost ->
            // Android reuses the FrameMetrics object. Copy only the needed values here.
            val deadline = if (Build.VERSION.SDK_INT >= 31) frame.getMetric(FrameMetrics.DEADLINE) else -1L
            series.add(frame.getMetric(FrameMetrics.TOTAL_DURATION), deadline, lost)
        }
        var attached = false
        var closed = false
        fun close() {
            if (closed) return
            closed = true
            ui.removeCallbacksAndMessages(null)
            try {
                if (attached) window.removeOnFrameMetricsAvailableListener(listener)
            } catch (_: IllegalArgumentException) {
                // A detached window may already have discarded its observer.
            } finally {
                if (worker.isAlive) worker.quitSafely()
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && !closed) {
                close()
                done(CheckState.Idle)
            }
        }
        activity.lifecycle.addObserver(observer)
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            done(CheckState.Idle)
        } else try {
            worker.start()
            window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
            attached = true
            ui.postDelayed({
                close()
                done(CheckState.Finished(series.report()))
            }, 10_000L)
        } catch (_: RuntimeException) {
            close()
            done(CheckState.Unavailable)
        }
        onDispose {
            activity.lifecycle.removeObserver(observer)
            close()
        }
    }
}

@Stable
internal class CheckSession(val mode: String, val supported: Boolean) {
    var state by mutableStateOf<CheckState>(CheckState.Idle)
}

// Owned above LazyColumn so measurements survive scrolling the card off screen.
@Composable
internal fun rememberCheckSession(label: String): CheckSession {
    val view = LocalView.current
    val activity = remember(view) { view.context.activityForFrames() }
    val supported = activity != null && view.isHardwareAccelerated
    val session = remember(activity, label, supported) { CheckSession(label, supported) }
    if (session.state == CheckState.Running && activity != null) {
        CaptureFrames(activity, label) { session.state = it }
    }
    return session
}

@Composable
internal fun FrameCheck(dark: Boolean, session: CheckSession, modifier: Modifier = Modifier) {
    val modeLabel = session.mode
    val supported = session.supported
    val state = session.state
    val running = state == CheckState.Running
    val ink = if (dark) Color.White else Color(0xFF0C192F)
    val muted = if (dark) Color(0xFFACBCD2) else Color(0xFF4C5E74)
    val paper = if (dark) Color(0xFF182234) else Color.White
    val label = TextStyle(color = muted, fontSize = 14.sp, lineHeight = 20.sp)
    val result = state as? CheckState.Finished
    val report = result?.report
    val button = when {
        running -> "Cancel"
        result != null || state == CheckState.Unavailable -> "Retry"
        else -> "Start"
    }
    Column(modifier.fillMaxWidth().background(paper, RoundedCornerShape(24.dp))
        .padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                BasicText("Frame check", style = label.copy(color = ink, fontSize = 17.sp,
                    lineHeight = 22.sp, fontWeight = FontWeight.SemiBold))
                BasicText("$modeLabel · 10 seconds", style = label.copy(fontSize = 13.sp))
            }
            if (supported) LiquidGlassButton({
                session.state = if (running) CheckState.Idle else CheckState.Running
            }, dark = dark) { foreground ->
                BasicText(button, style = label.copy(color = foreground,
                    fontWeight = FontWeight.SemiBold))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (report == null) {
            val hint = when {
                !supported -> "Requires hardware acceleration."
                state == CheckState.Unavailable -> "Frame timing is unavailable in this window."
                running -> "Recording. Scroll or drag the lens now."
                result != null -> "No frame samples. Try again while scrolling."
                else -> "Start, then scroll or drag the lens to measure frame times."
            }
            BasicText(hint, style = label)
        } else {
            BasicText(String.format(Locale.getDefault(), "Median %.1f ms  ·  P95 %.1f ms",
                report.medianMs, report.p95Ms), style = label.copy(color = ink,
                fontWeight = FontWeight.Medium))
            BasicText("${report.count} frames sampled", style = label)
            val cost = when {
                report.compared == 0 -> "Frame budget unavailable"
                report.estimated > 0 -> "${report.overBudget} of ${report.compared} over budget (estimated)"
                else -> "${report.overBudget} of ${report.compared} over budget"
            }
            BasicText(cost, style = label)
            if (report.lostReports > 0) BasicText("${report.lostReports} timing reports missed", style = label)
        }
    }
}

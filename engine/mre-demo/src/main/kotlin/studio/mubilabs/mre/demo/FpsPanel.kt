package studio.mubilabs.mre.demo

import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import studio.mubilabs.mre.MreRenderer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class Trial(val vulkan: Boolean, val tab: Int, val value: Float, val checked: Boolean)

private const val SECOND = 1_000_000_000L
private const val PASS = 5L * SECOND

internal data class Reading(val fps: Double, val frames: Int, val p95ms: Double, val missed: Int,
                            val navbarHz: Double? = null, val sliderHz: Double? = null,
                            val switchHz: Double? = null)

// Independent streams avoid attributing a delayed texture update to a new
// backend. Callbacks fill ring buffers and never trigger a redraw.
// Each scene owns its counters. In Buttons the first two streams belong
// to the text and icon buttons, and no switch stream is required.
internal class ControlCounters {
    private val nav = Array(MreRenderer.values().size) { WindowSamples() }
    private val slider = Array(nav.size) { WindowSamples() }
    private val toggle = Array(nav.size) { WindowSamples() }
    val navbarFrame: (MreRenderer) -> Unit = { nav[it.ordinal].add(System.nanoTime(), 0) }
    val sliderFrame: (MreRenderer) -> Unit = { slider[it.ordinal].add(System.nanoTime(), 0) }
    val switchFrame: (MreRenderer) -> Unit = { toggle[it.ordinal].add(System.nanoTime(), 0) }
    fun navRate(mode: MreRenderer, from: Long, until: Long, live: Boolean = false) =
        nav[mode.ordinal].read(from, until, live)?.fps
    fun sliderRate(mode: MreRenderer, from: Long, until: Long, live: Boolean = false) =
        slider[mode.ordinal].read(from, until, live)?.fps
    fun switchRate(mode: MreRenderer, from: Long, until: Long, live: Boolean = false) =
        toggle[mode.ordinal].read(from, until, live)?.fps

    fun measured(reading: Reading, mode: MreRenderer, from: Long, until: Long,
                 buttons: Boolean = false): Reading? {
        if (mode != MreRenderer.Vulkan && mode != MreRenderer.Canvas) return null
        return reading.copy(
            navbarHz = navRate(mode, from, until) ?: return null,
            sliderHz = sliderRate(mode, from, until) ?: return null,
            switchHz = if (buttons) null else (switchRate(mode, from, until) ?: return null)
        )
    }
}
private fun rate(hz: Double?) = hz?.roundToInt()?.toString() ?: "—"

// FrameMetrics is recycled by Android. Copy only its rendered frame timestamp
// and count of lost *reports*. Lost reports are not GPU frame drops.
internal class WindowSamples {
    private val time = LongArray(4096)
    private val missing = IntArray(time.size)
    private var size = 0
    private var next = 0

    @Synchronized fun add(ns: Long, lost: Int) {
        if (ns <= 0 || (size > 0 && ns <= time[(next + time.size - 1) % time.size])) return
        time[next] = ns
        missing[next] = lost.coerceAtLeast(0)
        next = (next + 1) % time.size
        size = minOf(time.size, size + 1)
    }

    @Synchronized fun read(from: Long, until: Long, live: Boolean = false): Reading? {
        if (size < 2 || until <= from) return null
        var count = 0
        var lost = 0
        var last = 0L
        var first = 0L
        val intervals = if (live) null else LongArray(size)
        for (i in 1..size) {
            val index = (next + time.size - i) % time.size
            val stamp = time[index]
            if (stamp >= until) continue
            if (stamp < from) break
            if (count == 0) last = stamp else intervals?.set(count - 1, first - stamp)
            first = stamp
            count++
            lost += missing[index]
        }
        if (count < 2) return null
        // A static page only redraws when a label changes. Never let the
        // counter's own occasional invalidations sustain a bogus idle rate.
        if (live) {
            if (count < 6 || until - last > SECOND / 4 || last - first < SECOND / 10) return null
            return Reading((count - 1).toDouble() * SECOND / (last - first), count, 0.0, lost)
        }
        val gaps = checkNotNull(intervals)
        gaps.sort(0, count - 1)
        val p95 = gaps[ceil(.95 * (count - 1)).toInt() - 1] / 1e6
        return Reading(count.toDouble() * SECOND / (until - from), count, p95, lost)
    }
}

private tailrec fun Context.activity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.activity()
    else -> null
}

@Composable
private fun rememberMeter(): WindowSamples? {
    val host = LocalContext.current.activity()
    val view = LocalView.current
    var samples by remember(host, view) { mutableStateOf<WindowSamples?>(null) }
    DisposableEffect(host, view) {
        if (host == null || !view.isHardwareAccelerated) return@DisposableEffect onDispose {}
        val window = host.window
        var stop: (() -> Unit)? = null
        fun attach() {
            if (stop != null) return
            val collector = WindowSamples()
            val worker = HandlerThread("MRE-window-metrics").apply { start() }
            val listener = Window.OnFrameMetricsAvailableListener { _, frame, missed ->
                collector.add(frame.getMetric(FrameMetrics.VSYNC_TIMESTAMP), missed)
            }
            try {
                window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
            } catch (_: RuntimeException) {
                worker.quitSafely()
                return
            }
            samples = collector
            stop = {
                samples = null
                runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
                worker.quitSafely()
                stop = null
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> attach()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_DESTROY -> stop?.invoke()
                else -> Unit
            }
        }
        host.lifecycle.addObserver(observer)
        onDispose {
            host.lifecycle.removeObserver(observer)
            stop?.invoke()
        }
    }
    return samples
}

internal fun pose(gpu: Boolean, elapsed: Long): Trial {
    val phase = elapsed.toDouble() / SECOND
    val step = elapsed / (SECOND / 2)
    val tab = when (step % 4L) {
        1L -> 2
        3L -> 0
        else -> 1
    }
    return Trial(gpu, tab, (.5 + .42 * sin(phase * 2 * PI / 1.25)).toFloat(), step % 2L == 1L)
}

// A mixed set of surfaces is still transitioning. A single fallback prevents
// the run from being presented as a measurement of the requested renderer.
internal fun trialBackend(nav: MreRenderer, slider: MreRenderer, toggle: MreRenderer,
                          buttons: Boolean = false): MreRenderer =
    when {
        nav == MreRenderer.Fallback || slider == MreRenderer.Fallback ||
            (!buttons && toggle == MreRenderer.Fallback) -> MreRenderer.Fallback
        nav == slider && (buttons || nav == toggle) -> nav
        else -> MreRenderer.Starting
    }

@Composable
internal fun FpsPanel(dark: Boolean, vulkan: Boolean, navbar: MreRenderer, slider: MreRenderer,
                      switchBackend: MreRenderer, reduced: Boolean, counters: ControlCounters,
                      buttons: Boolean = false, onRun: (Trial?) -> Unit) {
    val meter = rememberMeter()
    val publish by rememberUpdatedState(onRun)
    val actual by rememberUpdatedState(trialBackend(navbar, slider, switchBackend, buttons))
    val firstControl = if (buttons) "Button" else "Navbar"
    val secondControl = if (buttons) "Icon" else "Slider"
    var running by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var live by remember { mutableStateOf<String?>(null) }
    var cadence by remember { mutableStateOf<String?>(null) }
    var gpu by remember { mutableStateOf<Reading?>(null) }
    var canvas by remember { mutableStateOf<Reading?>(null) }

    LaunchedEffect(meter, vulkan, navbar, slider, if (buttons) null else switchBackend, counters) {
        live = null
        cadence = null
        if (meter == null || actual == MreRenderer.Starting) return@LaunchedEffect
        val since = System.nanoTime()
        while (true) {
            delay(300)
            val now = System.nanoTime()
            val from = maxOf(since, now - SECOND)
            val sample = meter.read(from, now, live = true)
            val n = counters.navRate(navbar, from, now, true)
            val s = counters.sliderRate(slider, from, now, true)
            val w = if (buttons) null else counters.switchRate(switchBackend, from, now, true)
            cadence = when {
                n == null && s == null && w == null -> null
                buttons -> "$firstControl ${rate(n)}/s  ·  $secondControl ${rate(s)}/s"
                else -> "Nav ${rate(n)}/s  ·  Slider ${rate(s)}/s  ·  Switch ${rate(w)}/s"
            }
            live = sample?.let { (if (it.missed > 0) "~" else "") + it.fps.roundToInt() + " FPS" }
        }
    }

    // Drive both passes from elapsed time. The animation clock never contributes
    // to the FPS counts. Only completed Android window frames reach the meter.
    LaunchedEffect(running, meter, reduced) {
        if (!running) return@LaunchedEffect
        if (meter == null || reduced) {
            running = false
            return@LaunchedEffect
        }
        gpu = null
        canvas = null
        message = "Comparison interrupted."
        try {
            for (useGpu in listOf(true, false)) {
                val mode = if (useGpu) MreRenderer.Vulkan else MreRenderer.Canvas
                val name = mode.name
                message = "Warming up $name…"
                publish(pose(useGpu, 0L))
                withFrameNanos { }
                val request = System.nanoTime()
                var fallbackSince = 0L
                // The active surfaces report independently during a backend change.
                while (true) {
                    val now = System.nanoTime()
                    if (actual == mode && now - request >= SECOND / 8) break
                    if (actual != MreRenderer.Fallback) fallbackSince = 0L
                    else if (fallbackSince == 0L) fallbackSince = now
                    val stableFallback = fallbackSince != 0L && now - fallbackSince >= SECOND / 2
                    if ((useGpu && stableFallback) || now - request >= 6 * SECOND) {
                        message = "$name unavailable on at least one control."
                        return@LaunchedEffect
                    }
                    delay(32)
                }
                // Same warmup and same starting pose on each backend.
                val warm = withFrameNanos { it }
                while (true) {
                    val elapsed = withFrameNanos { it } - warm
                    if (elapsed >= SECOND) break
                    publish(pose(useGpu, elapsed))
                }
                var second = -1
                val start = withFrameNanos { it }
                val timestamp = System.nanoTime()
                var elapsed = 0L
                while (elapsed < PASS) {
                    if (actual != mode) {
                        message = "Renderer changed. Run the comparison again."
                        return@LaunchedEffect
                    }
                    val current = (elapsed / SECOND).toInt()
                    if (second != current) {
                        second = current
                        message = "$name  ·  ${current + 1} of 5 seconds"
                    }
                    publish(pose(useGpu, elapsed))
                    elapsed = withFrameNanos { it } - start
                }
                delay(150) // Drain reports still in flight without counting the drain.
                val result = meter.read(timestamp, timestamp + PASS)
                if (actual != mode || result == null) {
                    message = "Incomplete $name sample. Try again."
                    return@LaunchedEffect
                }
                val complete = counters.measured(result, mode, timestamp, timestamp + PASS, buttons)
                if (complete == null) {
                    message = "Missing $name control updates. Run the comparison again."
                    return@LaunchedEffect
                }
                if (useGpu) gpu = complete else canvas = complete
            }
            message = if ((gpu?.missed ?: 0) + (canvas?.missed ?: 0) > 0)
                "Some frame reports were lost. Rerun for a clean sample."
            else "Complete. P95 shows the 95th percentile frame interval."
        } finally {
            publish(null)
            running = false
        }
    }

    val ink = if (dark) Color(0xFFF4F7FF) else Color(0xFF101A30)
    val muted = if (dark) Color(0xFFADC0D9) else Color(0xFF526580)
    val accent = if (dark) Color(0xFF81BDFF) else Color(0xFF1269EF)
    val surface = if (dark) Color(0xFF171F30) else Color.White
    val line = if (dark) Color(0xFF2B384D) else Color(0xFFE0E8F2)
    val shape = RoundedCornerShape(28.dp)
    val requested = if (vulkan) MreRenderer.Vulkan else MreRenderer.Canvas
    val enabled = running || (meter != null && !reduced && actual == requested)
    Column(Modifier.fillMaxWidth().background(surface, shape).border(1.dp, line, shape).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MetricText("Window FPS", ink, 16, Modifier.weight(1f), true)
            MetricText(live ?: if (meter == null) "—" else "Idle", accent, 15, bold = true)
        }
        MetricText(cadence ?: (if (buttons) "Button and icon updates per second"
            else "Control updates per second"), muted, 12)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, reading) in listOf("Vulkan run" to gpu, "Canvas run" to canvas)) {
                Column(Modifier.weight(1f).background(accent.copy(.075f), RoundedCornerShape(16.dp)).padding(12.dp)) {
                    MetricText(name, muted, 12)
                    MetricText(reading?.let {
                        (if (it.missed > 0) "~" else "") + String.format(Locale.US,"%.1f FPS",it.fps)
                    } ?: "— FPS", ink, 17, bold = true)
                    MetricText(reading?.let { "${it.frames} frames" } ?: "5 seconds", muted, 12)
                    if (reading != null) {
                        MetricText(String.format(Locale.US, "P95 %.1f ms", reading.p95ms), muted, 12)
                        Spacer(Modifier.height(5.dp))
                        MetricText("$firstControl ${rate(reading.navbarHz)}/s", muted, 12)
                        MetricText("$secondControl ${rate(reading.sliderHz)}/s", muted, 12)
                        if (!buttons) MetricText("Switch ${rate(reading.switchHz)}/s", muted, 12)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        MetricText(when {
            !running && actual == MreRenderer.Fallback ->
                if (buttons) "Both buttons need Vulkan. Toggle rendering to retry."
                else "All three controls need Vulkan. Toggle rendering to retry."
            meter == null -> "Window frame metrics unavailable."
            reduced -> "Turn off Reduce motion to run the comparison."
            message.isNotEmpty() -> message
            buttons -> "Same presses for both runs. Warmup excluded."
            else -> "Same motion for both runs. Warmup excluded."
        }, muted, 12)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape)
            .background(if (enabled) Color(0xFF1061DB) else line)
            .clickable(enabled = enabled, role = Role.Button) {
                if (running) message = "Comparison stopped."
                running = !running
            }.padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            MetricText(if (running) "Stop comparison" else "Compare Vulkan and Canvas",
                if (enabled) Color.White else ink, 14, bold = true)
        }
    }
}

@Composable private fun MetricText(text: String, ink: Color, size: Int,
                                   modifier: Modifier = Modifier, bold: Boolean = false) {
    BasicText(text, modifier, style = TextStyle(color = ink, fontSize = size.sp, lineHeight = (size*1.32f).sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal))
}

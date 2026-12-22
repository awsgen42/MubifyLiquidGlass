package studio.mubilabs.mre.demo

import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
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

internal const val SECOND = 1_000_000_000L
private const val PASS = 5L * SECOND
private const val VULKAN_FALLBACK = "All three controls need Vulkan. Toggle rendering to retry."

internal data class Reading(
    val fps: Double, val frames: Int, val p95ms: Double, val lostReports: Int,
    val navbarHz: Double? = null, val sliderHz: Double? = null, val switchHz: Double? = null,
    val slowFrames: Int? = null, val missedIntervals: Int? = null
) {
    val p95Label get() = if (p95ms.isFinite()) String.format(Locale.US, "%.1f ms", p95ms) else "—"
}

// Independent streams avoid attributing a delayed texture update to a new
// backend. Callbacks fill ring buffers and never trigger a redraw.
// Each scene owns its counters. In Actions the three streams measure the
// text button, icon button and menu respectively.
internal class ControlCounters {
    private val nav = Array(MreRenderer.values().size) { WindowSamples(trackPacing = false) }
    private val slider = Array(nav.size) { WindowSamples(trackPacing = false) }
    private val toggle = Array(nav.size) { WindowSamples(trackPacing = false) }
    val navbarFrame: (MreRenderer) -> Unit = { nav[it.ordinal].add(System.nanoTime(), 0) }
    val sliderFrame: (MreRenderer) -> Unit = { slider[it.ordinal].add(System.nanoTime(), 0) }
    val switchFrame: (MreRenderer) -> Unit = { toggle[it.ordinal].add(System.nanoTime(), 0) }
    fun navRate(mode: MreRenderer, from: Long, until: Long, live: Boolean = false) =
        nav[mode.ordinal].read(from, until, live)?.fps
    fun sliderRate(mode: MreRenderer, from: Long, until: Long, live: Boolean = false) =
        slider[mode.ordinal].read(from, until, live)?.fps
    fun switchRate(mode: MreRenderer, from: Long, until: Long, live: Boolean = false) =
        toggle[mode.ordinal].read(from, until, live)?.fps

    fun measured(reading: Reading, mode: MreRenderer, from: Long, until: Long): Reading? {
        if (mode != MreRenderer.Vulkan && mode != MreRenderer.Canvas) return null
        return reading.copy(
            navbarHz = navRate(mode, from, until) ?: return null,
            sliderHz = sliderRate(mode, from, until) ?: return null,
            switchHz = switchRate(mode, from, until) ?: return null
        )
    }
}
private fun rate(hz: Double?) = hz?.roundToInt()?.toString() ?: "—"

// Android recycles FrameMetrics. Store only timestamp, lost callback count,
// refresh rate and whether the window exceeded its frame budget. Individual
// control streams need timestamps only and skip the extra arrays and sorting.
internal class WindowSamples(trackPacing: Boolean = true) {
    private val time = LongArray(4096)
    private val missing = IntArray(time.size)
    private val period = if (trackPacing) LongArray(time.size) else null
    private val slow = if (trackPacing) ByteArray(time.size) else null
    private val gaps = if (trackPacing) LongArray(time.size) else null
    private var size = 0
    private var next = 0

    @Synchronized fun add(ns: Long, lost: Int, durationNs: Long = -1L, refreshHz: Float = 0f) {
        if (ns <= 0 || (size > 0 && ns <= time[(next + time.size - 1) % time.size])) return
        time[next] = ns
        missing[next] = lost.coerceAtLeast(0)
        if (period != null && slow != null) {
            val budget = if (refreshHz in 10f..1000f) (SECOND / refreshHz.toDouble()).roundToInt() else 0
            period[next] = budget.toLong()
            slow[next] = when {
                budget == 0 || durationNs <= 0L -> -1
                durationNs > budget -> 1
                else -> 0
            }.toByte()
        }
        next = (next + 1) % time.size
        size = minOf(time.size, size + 1)
    }

    @Synchronized fun read(from: Long, until: Long, live: Boolean = false): Reading? {
        if (size < 2 || until <= from) return null
        var count = 0
        var lost = 0
        var last = 0L
        var first = 0L
        var gapCount = 0
        var over = 0
        var timed = 0
        var comparable = 0
        var skipped = 0
        var newer = -1
        for (i in 1..size) {
            val index = (next + time.size - i) % time.size
            val stamp = time[index]
            if (stamp >= until) continue
            if (stamp < from) break
            if (count == 0) {
                last = stamp
            } else {
                val gap = first - stamp
                // Only a continuous recent burst counts toward the live meter.
                // Fixed benchmark windows retain long stalls.
                if (live && gap >= SECOND / 4) break
                // Missing reports belong to the newer callback. This gap can
                // span several rendered frames and cannot indicate a skip.
                if (gaps != null && period != null && missing[newer] == 0) {
                    gaps[gapCount++] = gap
                    val budget = period[index]
                    if (budget > 0 && budget == period[newer]) {
                        comparable++
                        skipped += (gap.toDouble() / budget).roundToInt().coerceAtLeast(1) - 1
                    }
                }
            }
            if (slow != null && slow[index] >= 0) {
                timed++
                over += slow[index].toInt()
            }
            first = stamp
            newer = index
            count++
            lost += missing[index]
        }
        if (count < 2) return null
        // The label refreshes at most four times per second. Its own draws
        // should never sustain a reading after user or engine activity stops.
        if (live && (count < 6 || until - last > SECOND / 4 || last - first < SECOND / 10)) return null
        val fps = if (live) (count - 1).toDouble() * SECOND / (last - first)
            else count.toDouble() * SECOND / (until - from)
        val p95 = if (gapCount > 0 && gaps != null) {
            gaps.sort(0, gapCount)
            gaps[ceil(.95 * gapCount).toInt() - 1] / 1e6
        } else Double.NaN
        return Reading(fps, count, p95, lost, slowFrames = over.takeIf { timed > 0 },
            missedIntervals = skipped.takeIf { comparable > 0 })
    }
}

@Composable
internal fun rememberDisplayHz(): Float {
    val view = LocalView.current
    val manager = LocalContext.current.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    fun rate() = view.display?.refreshRate?.takeIf { it in 10f..1000f } ?: 0f
    var hz by remember(view) { mutableFloatStateOf(rate()) }
    DisposableEffect(view, manager) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(id: Int) { hz = rate() }
            override fun onDisplayAdded(id: Int) { hz = rate() }
            override fun onDisplayRemoved(id: Int) { hz = rate() }
        }
        manager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        hz = rate()
        onDispose { manager?.unregisterDisplayListener(listener) }
    }
    return hz
}

private tailrec fun Context.activity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.activity()
    else -> null
}

@Composable
internal fun rememberMeter(refreshHz: Float): WindowSamples? {
    val currentHz by rememberUpdatedState(refreshHz)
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
                collector.add(frame.getMetric(FrameMetrics.VSYNC_TIMESTAMP), missed,
                    frame.getMetric(FrameMetrics.TOTAL_DURATION), currentHz)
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
internal fun trialBackend(nav: MreRenderer, slider: MreRenderer, toggle: MreRenderer): MreRenderer =
    when {
        nav == MreRenderer.Fallback || slider == MreRenderer.Fallback ||
            toggle == MreRenderer.Fallback -> MreRenderer.Fallback
        nav == slider && nav == toggle -> nav
        else -> MreRenderer.Starting
    }

@Composable
internal fun FpsPanel(dark: Boolean, vulkan: Boolean, navbar: MreRenderer, slider: MreRenderer,
                      switchBackend: MreRenderer, reduced: Boolean, counters: ControlCounters,
                      buttons: Boolean = false, onRun: (Trial?) -> Unit) {
    val displayHz = rememberDisplayHz()
    val meter = rememberMeter(displayHz)
    val publish by rememberUpdatedState(onRun)
    val actual by rememberUpdatedState(trialBackend(navbar, slider, switchBackend))
    val firstControl = if (buttons) "Button" else "Navbar"
    val secondControl = if (buttons) "Icon" else "Slider"
    val thirdControl = if (buttons) "Menu" else "Switch"
    var running by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var live by remember { mutableStateOf<Reading?>(null) }
    var cadence by remember { mutableStateOf<String?>(null) }
    var gpu by remember { mutableStateOf<Reading?>(null) }
    var canvas by remember { mutableStateOf<Reading?>(null) }

    LaunchedEffect(meter, vulkan, navbar, slider, switchBackend, counters, buttons) {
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
            val w = counters.switchRate(switchBackend, from, now, true)
            cadence = if (n == null && s == null && w == null) null else
                "$firstControl ${rate(n)}/s  ·  $secondControl ${rate(s)}/s  ·  $thirdControl ${rate(w)}/s"
            live = sample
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
                        message = if (useGpu && stableFallback) VULKAN_FALLBACK
                            else "$name unavailable on at least one control."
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
                        message = if (useGpu && actual == MreRenderer.Fallback) VULKAN_FALLBACK
                            else "Renderer changed. Run the comparison again."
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
                    message = if (useGpu && actual == MreRenderer.Fallback) VULKAN_FALLBACK
                        else "Incomplete $name sample. Try again."
                    return@LaunchedEffect
                }
                val complete = counters.measured(result, mode, timestamp, timestamp + PASS)
                if (complete == null) {
                    message = "Missing $name control updates. Run the comparison again."
                    return@LaunchedEffect
                }
                if (useGpu) gpu = complete else canvas = complete
            }
            message = if ((gpu?.lostReports ?: 0) + (canvas?.lostReports ?: 0) > 0)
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
            if (displayHz > 0f) MetricText("${displayHz.roundToInt()} Hz", muted, 12, Modifier.padding(end=10.dp))
            MetricText(live?.let { (if (it.lostReports > 0) "~" else "") + it.fps.roundToInt() + " FPS" }
                ?: if (meter == null) "—" else "Idle", accent, 15, bold = true)
        }
        val current = live
        MetricText("P95 ${current?.p95Label ?: "—"}  ·  ${current?.slowFrames ?: "—"} slow  ·  ${current?.missedIntervals ?: "—"} est. missed", muted, 12)
        MetricText(when {
            current != null && current.lostReports > 0 -> "Lost metric reports  ${current.lostReports}"
            cadence != null -> cadence.orEmpty()
            buttons -> "Button, icon and menu updates per second"
            else -> "Control updates per second"
        }, muted, 12)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, reading) in listOf("Vulkan run" to gpu, "Canvas run" to canvas)) {
                Column(Modifier.weight(1f).background(accent.copy(.075f), RoundedCornerShape(16.dp)).padding(12.dp)) {
                    MetricText(name, muted, 12)
                    MetricText(reading?.let {
                        (if (it.lostReports > 0) "~" else "") + String.format(Locale.US,"%.1f FPS",it.fps)
                    } ?: "— FPS", ink, 17, bold = true)
                    MetricText(reading?.let { "${it.frames} frames" } ?: "5 seconds", muted, 12)
                    if (reading != null) {
                        MetricText("P95 ${reading.p95Label}", muted, 12)
                        MetricText("${reading.slowFrames ?: "—"} slow", muted, 12)
                        MetricText("${reading.missedIntervals ?: "—"} est. missed", muted, 12)
                        if (reading.lostReports > 0) MetricText("${reading.lostReports} lost reports", muted, 12)
                        Spacer(Modifier.height(5.dp))
                        MetricText("$firstControl ${rate(reading.navbarHz)}/s", muted, 12)
                        MetricText("$secondControl ${rate(reading.sliderHz)}/s", muted, 12)
                        MetricText("$thirdControl ${rate(reading.switchHz)}/s", muted, 12)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        MetricText(when {
            !running && actual == MreRenderer.Fallback -> VULKAN_FALLBACK
            meter == null -> "Window frame metrics unavailable."
            reduced -> "Turn off Reduce motion to run the comparison."
            message.isNotEmpty() -> message
            buttons -> "Both runs repeat the same button presses and menu transitions. Warmup excluded."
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

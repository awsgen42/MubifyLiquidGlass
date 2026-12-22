package studio.mubilabs.mre

import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.channels.Channel
import java.nio.ByteBuffer

internal object NativeBridge {
    init {
        // A JVM test may supply a host build of the same two C++ translation units.
        val host = if (System.getProperty("java.vm.name") == "Dalvik") null
            else System.getProperty("mre.hostLibrary")
        if (host == null) System.loadLibrary("mre_phase02") else System.load(host)
    }
    external fun capacity(): Int
    external fun initialize(storage: ByteBuffer, tab: Int, value: Float, tabCount: Int)
    external fun advance(storage: ByteBuffer, dt: Float, kind: Int, target: Float,
                         phase: Int, reduced: Boolean, result: FloatArray, velocity: Float): Boolean
}

internal const val NAV = 0
internal const val SLIDER = 1
internal const val SWITCH = 2
internal const val BUTTON = 3
internal const val RELEASE = 0
internal const val HOLD = 1
internal const val TAP = 2
internal const val CANCEL = 3

/** A single UI-thread owner. No callbacks cross JNI and no per-frame array is allocated. */
internal class Scene(private val kind: Int, initial: Float, val tabCount: Int = 3) {
    private val memory = ByteBuffer.allocateDirect(NativeBridge.capacity())
    private val raw = FloatArray(32)
    private val frame = FloatArray(32)
    private val budget = DispersionBudget()
    private var optics = MreOptics()
    private var revision by mutableIntStateOf(0)
    // This callback and all state changes run on the UI thread. The render
    // worker copies the 24 push constants before leaving the callback.
    // Called on the UI thread when a Canvas draw completes or a Vulkan
    // SurfaceTexture is updated. Neither event implies display scanout.
    var onFrame: ((MreRenderer) -> Unit)? = null
    var presenter: ((FloatArray) -> Unit)? = null
    fun refresh() { presenter?.invoke(frame) }
    private val events = Channel<Unit>(Channel.CONFLATED)
    private var phase = RELEASE
    private var target = initial
    private var releaseVelocity = 0f
    private var reduce = false
    private var lastExternal = initial
    val held get() = phase == HOLD
    init {
        NativeBridge.initialize(memory, initial.toInt(), initial, tabCount)
        NativeBridge.advance(memory, 0f, kind, target, RELEASE, false, raw, 0f)
        optics.project(kind, raw, frame, tabCount)
    }

    // Subscribe only the draw phase to native changes.
    fun read(): FloatArray {
        @Suppress("UNUSED_VARIABLE") val invalidate = revision
        return frame
    }
    fun input(value: Float, command: Int, velocity: Float = 0f) {
        // Repeated pointer positions need no extra wakeup once a hold settles.
        if (command == HOLD && held && value == target) return
        releaseVelocity = if (command == RELEASE) velocity else 0f
        target = value
        phase = command
        events.trySend(Unit)
    }
    fun sync(value: Float, reduced: Boolean, gains: MreOptics) {
        if (optics != gains) {
            optics = gains
            publish()
        }
        if (reduced != reduce) {
            reduce = reduced
            events.trySend(Unit)
        }
        if (lastExternal != value) {
            lastExternal = value
            if (!held && target != value) input(value, TAP)
        }
    }

    // Both paths must redraw on an optical change, even after the native
    // frame clock has settled and the next dirty mask would be zero.
    private fun publish() {
        optics.project(kind, raw, frame, tabCount)
        // Blend the immediate speed with the slower wake on both backends.
        val wake = frame[31]
        frame[31] = (wake + .18f * optics.stretch * frame[3] * (1f - kotlin.math.abs(wake))).coerceIn(-1f, 1f)
        frame[8] *= budget.gain
        revision++
        refresh()
    }

    suspend fun drive(refreshHz: Float, scale: MotionDurationScale?) {
        val first = 1f / (if (refreshHz in 24f..480f) refreshHz else 60f)
        for (wake in events) {
            var previous = -1L
            do {
                val now = withFrameNanos { it }
                // Every event delivered before this frame is already reflected in target.
                events.tryReceive()
                val dt = if (previous < 0L) first else (now - previous) * 1e-9f
                previous = now
                val rate = scale?.scaleFactor ?: 1f
                val still = reduce || rate <= 0f || !rate.isFinite()
                val active = NativeBridge.advance(memory, if (still) 0f else dt / rate,
                    kind, target, phase, still, raw, releaseVelocity)
                releaseVelocity = 0f
                if (!held) phase = RELEASE
                val qualityChanged = budget.sample(dt, first)
                if (raw[10] != 0f || qualityChanged) publish()
            } while (active)
        }
    }
}

@Composable internal fun rememberScene(kind: Int, value: Float, reduced: Boolean, onFrame: ((MreRenderer) -> Unit)?, tabCount: Int = 3): Scene {
    val scene = remember(kind, tabCount) { Scene(kind, value, tabCount) }
    val view = LocalView.current
    val gains = LocalMreOptics.current
    SideEffect {
        scene.onFrame = onFrame
        scene.sync(value, reduced, gains)
    }
    LaunchedEffect(scene, view) {
        scene.drive(view.display?.refreshRate ?: 60f, coroutineContext[MotionDurationScale])
    }
    return scene
}

// Use UI frame intervals as a pressure signal. Ignore time between gestures.
// Hysteresis keeps the extra RGB samples off until cadence stabilizes.
internal class DispersionBudget {
    private var pressure = 0
    private var economy = false
    var gain = 1f
        private set

    fun sample(dt: Float, interval: Float): Boolean {
        pressure = (pressure + if (dt > 1.5f * interval) 4 else -1).coerceIn(0, 16)
        if (pressure >= 12) economy = true
        if (pressure == 0) economy = false
        val old = gain
        gain = (gain + if (economy) -.25f else .125f).coerceIn(0f, 1f)
        return gain != old
    }
}

package studio.mubilabs.mre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView

enum class MreRenderer { Starting, Vulkan, Canvas, Fallback }

internal object VkBridge {
    val available by lazy {
        try {
            System.loadLibrary("mre_vk02")
            true
        } catch (error: LinkageError) {
            Log.w("MRE","Vulkan loader unavailable",error)
            false
        }
    }
    external fun open(surface: Surface): Long
    external fun present(handle: Long, params: FloatArray, upload: Bitmap?): Boolean
    external fun close(handle: Long)
}

// Exact 6 × vec4 layout shared by the fragment shader and the offscreen test.
internal fun packFrame(p: FloatArray, width: Int, height: Int, density: Float,
                       kind: Int, dark: Boolean, f: FloatArray, frame: BackdropFrame?) {
    p[0] = width.toFloat()
    p[1] = height.toFloat()
    p[2] = density
    p[3] = kind.toFloat()
    f.copyInto(p, 4, 0, 9)
    p[13] = f[31]
    p[14] = if (dark) 1f else 0f
    p[15] = f[19]
    f.copyInto(p, 16, 22, 26)
    if (frame == null) {
        p.fill(0f, 20, 24)
    } else {
        p[20] = frame.left / frame.bitmap.width
        p[21] = frame.top / frame.bitmap.height
        p[22] = frame.width / frame.bitmap.width
        p[23] = frame.height / frame.bitmap.height
    }
}

// Device and queue access stays serialized even when TextureViews detach
// out of order. Release the thread only after the final native close.
private object RenderDispatcher {
    private var thread: HandlerThread? = null
    private var users = 0

    @Synchronized fun acquire(): Handler {
        val owner = thread ?: HandlerThread("MRE-Vulkan").apply { start() }.also { thread = it }
        users++
        return Handler(owner.looper)
    }

    @Synchronized fun release() {
        check(users > 0)
        if (--users == 0) {
            thread?.quitSafely()
            thread = null
        }
    }
}

// Each surface has one pending pose at most. Keep a distinct handler
// for cancellation but share the render thread and its native resources.
private class RenderWorker(
    private val texture: SurfaceTexture,
    private val kind: Int,
    private val firstSubmission: (RenderWorker) -> Unit,
    private val failed: (RenderWorker) -> Unit
) {
    private val worker = RenderDispatcher.acquire()
    private val candidate = FloatArray(24)
    private val lock = Any()
    private val latest = FloatArray(24)
    private val active = FloatArray(24)
    private var latestBitmap: Bitmap? = null
    private var uploaded: Bitmap? = null
    private var queued = false
    @Volatile private var closing = false
    private var handle = 0L
    private var attempted = false
    private var submitted = false
    private val draw = Runnable {
        val pixels = synchronized(lock) {
            latest.copyInto(active)
            queued = false
            latestBitmap
        }
        if (closing) return@Runnable
        val ok = try {
            if (!attempted) {
                attempted = true
                val surface = Surface(texture)
                try {
                    if (surface.isValid) handle = VkBridge.open(surface)
                } finally {
                    surface.release()
                }
            }
            // Resolve image changes on the worker after coalescing. Dropping a
            // queued pose must never drop its source image or pair two frames.
            val upload = if (pixels !== uploaded) pixels else null
            val shown = handle != 0L && VkBridge.present(handle, active, upload)
            if (shown && upload != null) uploaded = upload
            shown
        } catch (e: RuntimeException) {
            Log.w("MRE","Window lost", e)
            false
        } catch (e: LinkageError) {
            Log.w("MRE","Vulkan entry point unavailable", e)
            false
        }
        if (ok && !closing && !submitted) {
            submitted = true
            firstSubmission(this)
        }
        if (!ok && !closing) failed(this)
    }

    fun offer(width: Int, height: Int, density: Float, dark: Boolean, frame: FloatArray, art: BackdropFrame?) {
        if (closing || width <= 0 || height <= 0) return
        synchronized(lock) {
            packFrame(candidate, width, height, density, kind, dark, frame, art)
            if (art?.bitmap === latestBitmap && candidate.contentEquals(latest)) return
            candidate.copyInto(latest)
            latestBitmap = art?.bitmap
            if (!queued) {
                queued = true
                worker.post(draw)
            }
        }
    }

    fun dispose() {
        if (closing) return
        closing = true
        worker.removeCallbacks(draw)
        worker.post {
            try {
                if (handle != 0L) VkBridge.close(handle)
                handle = 0L
            } finally {
                texture.release()
                RenderDispatcher.release()
            }
        }
    }
}

/** TextureView composes the premultiplied Vulkan image between the demo
 * artwork and the live Compose text. Only a changed image needs uploading.
 */
private class GlassTexture(context: Context, private val kind: Int, private val scene: Scene,
                           private val changed: (MreRenderer) -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private val main = Handler(Looper.getMainLooper())
    private var worker: RenderWorker? = null
    private var dark = false
    private var density = 1f
    private var art: BackdropFrame? = null
    private var submitted = false
    private var updated = false
    private var ready = false
    private var failed = false
    private val send: (FloatArray) -> Unit = { f -> worker?.offer(width, height, density, dark, f, art) }
    private val watchdog = Runnable { if (!ready && isAttachedToWindow) fallback() }

    init {
        isOpaque = false
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }
    fun bind(night: Boolean, d: Float, rtl: Boolean, backdrop: BackdropFrame?) {
        scaleX = if (rtl) -1f else 1f
        if (dark != night || density != d || art != backdrop) {
            art = backdrop
            dark = night
            density = d
            if (worker != null) scene.refresh()
        }
    }
    private fun fallback() {
        if (failed) return
        failed = true
        alpha = 0f
        main.removeCallbacks(watchdog)
        changed(MreRenderer.Fallback)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        main.postDelayed(watchdog, 5000)
    }
    override fun onDetachedFromWindow() {
        main.removeCallbacks(watchdog)
        super.onDetachedFromWindow()
    }
    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        if (failed) return
        ready = false
        changed(MreRenderer.Starting)
        submitted = false
        updated = false
        worker = RenderWorker(st, kind, firstSubmission = { who ->
            main.post {
                if (worker === who) {
                    submitted = true
                    checkVisible()
                }
            }
        }) { who ->
            main.post { if (worker === who) fallback() }
        }
        scene.presenter = send
        scene.refresh()
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog,5000)
    }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
        scene.refresh()
    }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
        updated = true
        checkVisible()
        if (ready && !failed && scene.presenter === send) scene.onFrame?.invoke(MreRenderer.Vulkan)
    }
    private fun checkVisible() {
        if (submitted && updated && !ready && !failed && worker != null) {
            ready = true
            main.removeCallbacks(watchdog)
            changed(MreRenderer.Vulkan)
        }
    }
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        main.removeCallbacks(watchdog)
        if (scene.presenter === send) scene.presenter = null
        val previous = worker
        worker = null
        ready = false
        // Return false only if the worker owns the texture until vkQueuePresent
        // and swapchain teardown finish. A failed startup can leave it unowned.
        previous?.dispose()
        if (!failed) changed(MreRenderer.Starting)
        return previous == null
    }
}

@Composable
internal fun GlassSurface(scene: Scene, kind: Int, dark: Boolean, preferVulkan: Boolean,
                          onRenderer: (MreRenderer) -> Unit, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val d = LocalDensity.current.density
    val view = LocalView.current
    val supported = remember(preferVulkan, view) {
        preferVulkan && view.isHardwareAccelerated && VkBridge.available
    }
    val notify by rememberUpdatedState(onRenderer)
    var state by remember(scene, supported, preferVulkan) {
        mutableStateOf(when {
            supported -> MreRenderer.Starting
            preferVulkan -> MreRenderer.Fallback
            else -> MreRenderer.Canvas
        })
    }
    LaunchedEffect(state) { notify(state) }
    val layer = LocalArt.current
    val live = LocalLive.current
    val anchor = layer?.anchor ?: live?.anchor
    var relative by remember(anchor) { mutableStateOf<Rect?>(null) }
    val art by remember(layer, live, rtl) {
        derivedStateOf {
            relative?.let { rect -> layer?.frame(rect,rtl) ?: live?.frame(rect,rtl) }
        }
    }
    val positioning = if (anchor == null) Modifier else Modifier.onGloballyPositioned {
        relative = anchor.relative(it)
    }
    Box(modifier.then(positioning)) {
        if (state != MreRenderer.Vulkan) {
            Canvas(Modifier.matchParentSize()) {
                val frame = scene.read()
                scale(if (rtl) -1f else 1f, 1f, center) {
                    when (kind) {
                        NAV -> drawMreNav(frame, dark, art)
                        SLIDER -> drawMreSlider(frame, dark, art)
                        SWITCH -> drawMreSwitch(frame, dark, art)
                        BUTTON -> drawMreButton(frame, dark, art)
                        MENU -> drawMreMenu(frame, dark, art)
                    }
                }
                if (state != MreRenderer.Starting) scene.onFrame?.invoke(state)
            }
        }
        if (supported && state != MreRenderer.Fallback) {
            key(scene) {
                AndroidView(
                    factory = { ctx -> GlassTexture(ctx,kind,scene) { state = it } },
                    modifier = Modifier.matchParentSize(),
                    update = { it.bind(dark,d,rtl,art) }
                )
            }
        }
    }
}

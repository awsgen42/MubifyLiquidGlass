package studio.mubilabs.mre

import android.graphics.Bitmap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal val LocalLive = compositionLocalOf<LiveSource?> { null }

private class Slice(
    val image: Bitmap, val revision: Any, val width: Int, val height: Int,
    val top: Int, val extent: Int, val view: Int
)

// A scroll changes UVs at draw time, never the composition of the chat.
// A new bitmap is published only when the model or the cached window changes.
// Old images stay immutable until the last render worker has finished staging.
internal class LiveSource(val scroll: ScrollState) {
    val anchor = Anchor()
    private var pixels by mutableStateOf<Slice?>(null)
    private var cached: Slice? = null

    fun frame(bounds: Rect, rtl: Boolean): BackdropFrame? {
        val page = pixels ?: return null
        val origin = scroll.value - page.top
        val x = if (rtl) bounds.right else bounds.left
        val sy = page.image.height.toFloat()/page.extent
        return BackdropFrame(page.image, x * page.image.width,
            (origin + bounds.top*page.view)*sy,
            page.image.width*bounds.width*(if (rtl) -1f else 1f),
            page.view*bounds.height*sy)
    }

    fun ContentDrawScope.record(revision: Any, background: Color) {
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()
        val viewport = anchor.coordinates?.size?.height?.coerceAtMost(height) ?: return
        if (width < 1 || viewport < 1) return
        val y = scroll.value.coerceIn(0, height - viewport)
        val old = cached
        if (old != null && old.revision === revision && width == old.width &&
            height == old.height && viewport == old.view && y >= old.top &&
            y+viewport <= old.top+old.extent) return
        val extent = minOf(height, 2*viewport)
        val top = (y-(extent-viewport)/2).coerceIn(0,height-extent)
        // At most 1.5 megapixels and a 2048 px texture edge, regardless of
        // transcript length. Render the normal screen at full resolution.
        val scale = minOf(1f,2048f/maxOf(width,extent),sqrt(1_500_000f / width / extent))
        val bitmap = Bitmap.createBitmap((width*scale).roundToInt().coerceAtLeast(1),
            (extent*scale).roundToInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(background.toArgb())
        val target = Canvas(bitmap.asImageBitmap())
        target.scale(bitmap.width.toFloat()/width,bitmap.height.toFloat()/extent)
        target.translate(0f,-top.toFloat())
        val original = drawContext.canvas
        try {
            drawContext.canvas = target
            drawContent()
        } finally {
            drawContext.canvas = original
        }
        val slice = Slice(bitmap,revision,width,height,top,extent,viewport)
        cached = slice
        pixels = slice
    }
}

/**
 * A bounded, vertically scrolling Compose column and stationary glass controls.
 * Pass an immutable [revision] that changes with any visual edit, including
 * same-size edits. Scrolling needs no revision. Use software-drawable children
 * such as BasicText, Canvas and software bitmaps. External surfaces, hardware
 * bitmaps and independently composited layers are not captured.
 */
@Composable
fun MreLiveBackdrop(
    revision: Any,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    background: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit
) {
    require(background.alpha == 1f)
    val source = remember(scroll) { LiveSource(scroll) }
    val stamp = remember(revision,background,androidx.compose.ui.platform.LocalDensity.current,
        androidx.compose.ui.platform.LocalLayoutDirection.current) { Any() }
    BoxWithConstraints(modifier.onPlaced { source.anchor.coordinates = it }.background(background)) {
        require(constraints.hasBoundedHeight && constraints.hasBoundedWidth)
        val minimum = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(scroll).heightIn(min=minimum)
            .drawWithContent {
                with(source) { record(stamp,background) }
                drawContent()
            },content=content)
        CompositionLocalProvider(LocalArt provides null, LocalLive provides source) { overlay() }
    }
}

/** A 44 dp optical capsule with fixed content, for titles or editable fields. */
@Composable
fun MreGlassPill(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    reducedMotion: Boolean = false,
    preferVulkan: Boolean = true,
    onRenderer: (MreRenderer) -> Unit = {},
    onFrame: ((MreRenderer) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val scene = rememberScene(BUTTON,.5f,reducedMotion,onFrame)
    Box(modifier.height(60.dp),contentAlignment=Alignment.Center) {
        GlassSurface(scene,BUTTON,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
        Box(Modifier.fillMaxSize().padding(horizontal=18.dp,vertical=8.dp),
            contentAlignment=Alignment.Center, content=content)
    }
}

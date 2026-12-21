package studio.mubilabs.glass.live

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil

/** A fallback menu only needs a low resolution copy of its own scene.
 * Capture once while open, before the scrim, without querying the Window.
 * The copy is dropped as soon as the last menu leaves the scene.
 */
internal val LocalMenuBacking = staticCompositionLocalOf<MenuBacking?> { null }

internal fun frostSize(width: Float, height: Float, density: Float): IntSize {
    val step = maxOf(2.65f * density, width / 240f, height / 384f, 1f)
    return IntSize(ceil(width / step).toInt().coerceIn(1,240),
        ceil(height / step).toInt().coerceIn(1,384))
}

internal class MenuBacking {
    var readers by mutableIntStateOf(0)
    var origin = Offset.Zero
    var texture: Bitmap? = null
    var extent = IntSize.Zero
    private var tried = false

    fun release() {
        readers--
        if (readers == 0) {
            texture = null
            tried = false
        }
    }

    fun acquire(scope: ContentDrawScope) = with(scope) {
        val bounds = IntSize(size.width.toInt(),size.height.toInt())
        if (bounds.width < 2 || bounds.height < 2 || (tried && bounds == extent)) return@with
        tried = true
        extent = bounds
        texture = null
        val target = frostSize(size.width,size.height,density)
        val original = drawContext.canvas
        try {
            val bitmap = Bitmap.createBitmap(target.width,target.height,Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.scale(target.width / size.width,target.height / size.height)
            drawContext.canvas = Canvas(canvas)
            drawContent()
            texture = soften(bitmap)
        } catch (_: RuntimeException) {
            // Some scene children, including hardware-only bitmaps, cannot
            // render on a software canvas. The tinted material remains usable.
            texture = null
        } finally {
            drawContext.canvas = original
        }
    }

    // Binomial blur, each packed channel kept independent. The source scene is opaque.
    private fun soften(src: Bitmap): Bitmap {
        val w=src.width
        val h=src.height
        val data=IntArray(w*h)
        val horizontal=IntArray(w*h)
        src.getPixels(data,0,w,0,0,w,h)
        fun combine(a: Int, b: Int, c: Int): Int {
            val rb = ((a and 0xff00ff) + 2*(b and 0xff00ff) + (c and 0xff00ff) + 0x20002) ushr 2
            val g = ((a and 0xff00) + 2*(b and 0xff00) + (c and 0xff00) + 0x200) ushr 2
            return 0xff000000.toInt() or (rb and 0xff00ff) or (g and 0xff00)
        }
        repeat(6) {
            for (y in 0 until h) for (x in 0 until w) {
                val i=y*w+x
                horizontal[i]=combine(data[if (x==0) i else i-1],data[i],data[if (x==w-1) i else i+1])
            }
            for (i in data.indices) data[i]=combine(horizontal[if(i<w) i else i-w],horizontal[i],
                horizontal[if(i>=(h-1)*w) i else i+w])
        }
        src.setPixels(data,0,w,0,0,w,h)
        return src
    }
}

internal fun Modifier.sampleForMenu(source: MenuBacking) =
    onGloballyPositioned { source.origin = it.positionInRoot() }.drawWithContent {
        drawContent()
        if (source.readers > 0) source.acquire(this)
    }

@Composable
internal fun Modifier.frostedMenu(dark: Boolean, tint: Float): Modifier {
    val source = LocalMenuBacking.current
    val location = remember(source) { mutableStateOf(Offset.Zero) }
    if (source != null) DisposableEffect(source) {
        source.readers++
        onDispose { source.release() }
    }
    return onGloballyPositioned { location.value = it.positionInRoot() }.drawWithCache {
        var last: Bitmap? = null
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix=Matrix()
        val base=if (dark) Color(0xFF0E1014) else Color(0xFFFFFEFF)
        onDrawBehind {
            val image=source?.texture
            if (source!=null && image!=null) {
                if (image !== last) {
                    paint.shader=BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
                    last=image
                }
                val delta=location.value-source.origin
                val zoom=1.032f
                matrix.setScale(source.extent.width*zoom/image.width,source.extent.height*zoom/image.height)
                matrix.postTranslate(-delta.x*zoom+center.x*(1f-zoom),-delta.y*zoom+center.y*(1f-zoom))
                paint.shader.setLocalMatrix(matrix)
                drawContext.canvas.nativeCanvas.drawRect(0f,0f,size.width,size.height,paint)
            }
            val veil=if (image==null) (if (dark) .78f else .74f)
                     else (if (dark) .50f else .415f) + .14f*tint
            drawRect(base,alpha=veil)
        }
    }
}

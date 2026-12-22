package studio.mubilabs.mre

import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// The backend consumes the C++ layer tree in draw order. All geometry below
// is in dp. Only the final canvas transform depends on screen density.
private const val RAIL = 11
private const val FILL = 16
private const val LENS = 21

private val blue = Color(0xFF1476FF)
private val shadow = Color(0xFF142134)
private val white = Color.White
private val clear = Color.White.copy(alpha = 0f)

// Per-render-thread scratch. Keep no view, context or frame references.
private class GlassInk {
    val rail = Path()
    val silhouette = Path()
    val mesh by lazy(LazyThreadSafetyMode.NONE) { Transmission() }
    val strip = Path()
    val bottom = FloatArray(25)
    val edge = Stroke(.84f)
    val hairline = Stroke(.60f)
    val bevel = Stroke(2.1f)
    val contact = Stroke(3.8f)
    val penumbra = Stroke(7.8f)
    val glint = Stroke(1.45f, cap = StrokeCap.Round)
    val shoulderGlint = Stroke(2.45f, cap = StrokeCap.Round)
    val light = Brush.verticalGradient(
        0f to white.copy(.89f), 1f to white.copy(.62f), startY = -34f, endY = 34f
    )
    val night = Brush.verticalGradient(
        0f to Color(0xB6363C4A), 1f to Color(0xAC252B38), startY = -34f, endY = 34f
    )
    // Local meniscus reflection falls to zero before the clear center.
    val lip = Brush.verticalGradient(
        0f to white.copy(.68f), .18f to white.copy(.24f), 1f to clear, startY = 0f, endY = 12f
    )
    private fun backing(ink: Color, opacity: Float) = Brush.verticalGradient(
        0f to ink.copy(.14f), .27f to ink.copy(opacity),
        .73f to ink.copy(opacity), 1f to ink.copy(.14f), startY = -1f, endY = 1f
    )
    val buttonDay = backing(white,.49f)
    val buttonNight = backing(shadow,.58f)
    val capX = FloatArray(17) { cos(it * Math.PI / 32).toFloat() }
    val capY = FloatArray(17) { sin(it * Math.PI / 32).toFloat() }
}

private val inkCache = object : ThreadLocal<GlassInk>() {
    override fun initialValue() = GlassInk()
}

// The vertices belong to the lens, not the source image. A 44 dp button
// gets the same bevel detail over a tall, moving feed as over a tiny icon.
// Only the texture transform changes while a stationary lens scrolls.
private class LensGrid(private val cols: Int, private val rows: Int) {
    private val positions = FloatArray((cols+1)*(rows+1)*2)
    private val coords = FloatArray(positions.size)
    private val split = FloatArray(positions.size)
    private val tex = FloatArray(positions.size)
    private val indices = ShortArray(cols*rows*6).also { triangles ->
        var k = 0
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = j*(cols+1)+i
            val c = a + cols + 1
            triangles[k++] = a.toShort()
            triangles[k++] = (a+1).toShort()
            triangles[k++] = c.toShort()
            triangles[k++] = c.toShort()
            triangles[k++] = (a+1).toShort()
            triangles[k++] = (c+1).toShort()
        }
    }
    private val xs = knots(cols)
    private val ys = knots(rows)
    private fun knots(count: Int) = FloatArray(count+1) {
        val u = it * 2f / count - 1f
        u * (1.35f - .35f*u*u) // denser near the two curved lips
    }

    private var lastW = -1f
    private var lastH = -1f
    private var lastR = 0f
    private var lastSlope = 0f
    private var lastZoom = 0f
    private var lastDepth = 0f
    private var lastLift = 0f
    private var lastFlex = 0f
    private var lastPrism = 0f

    fun project(half: Float, h: Float, radius: Float, slope: Float, zoom: Float,
                depth: Float, lift: Float, flex: Float, prism: Float, nav: Boolean) {
        if (lastW == half && lastH == h && lastR == radius && lastSlope == slope &&
            lastZoom == zoom && lastDepth == depth && lastLift == lift &&
            lastFlex == flex && lastPrism == prism) return
        lastW = half
        lastH = h
        lastR = radius
        lastSlope = slope
        lastZoom = zoom
        lastDepth = depth
        lastLift = lift
        lastFlex = flex
        lastPrism = prism
        val focal = 1.4f * radius
        val axisX = half-radius
        val axisY = h-radius
        val band = minOf(if (nav) 12.5f else 8.5f, radius*.6f)
        val inner = radius-band
        var k = 0
        for (j in ys.indices) {
            val qy = ys[j]*(h+1f)
            val ny = qy - qy.coerceIn(-axisY,axisY)
            for (i in xs.indices) {
                val x = xs[i]*(half+1f)
                val aspect = 1f + slope*x.coerceIn(-half,half)
                val y = qy*aspect
                positions[k] = x
                positions[k+1] = y
                val scale = 1f - zoom*focal/(focal+sqrt(x*x+y*y))
                var u = x*scale
                var v = y*scale
                var du = 0f
                var dv = 0f
                val nx = x - x.coerceIn(-axisX,axisX)
                val rr = nx*nx + ny*ny
                if (rr > inner*inner) {
                    val gy = ny/aspect
                    val gx = nx - slope*qy*gy
                    val inv = 1f/sqrt(gx*gx + gy*gy)
                    val ux = gx*inv
                    val uy = gy*inv
                    val t = ((sqrt(rr)-inner)/band).coerceAtMost(1f)
                    val edge = t*t*(3f-2f*t)
                    val a = edge*(2.4f + 2.2f*edge)
                    val n = sqrt(2.25f + 1.25f*a*a)
                    val flow = .94f + .16f*lift + .18f*ux*flex
                    val ray = depth*flow*a*(n-1f)/(n+a*a)
                    u += ux*ray
                    v += uy*ray
                    if (prism != 0f) {
                        val d = 1.38f*prism*a*(.22f + .78f*abs(ux))/sqrt(1f+a*a)
                        du = ux*d
                        dv = uy*d
                    }
                }
                coords[k] = u
                coords[k+1] = v
                split[k] = du
                split[k+1] = dv
                k += 2
            }
        }
    }

    fun paint(canvas: android.graphics.Canvas, shader: BitmapShader, paint: Paint,
              u: Float, v: Float, dx: Float, dy: Float, channel: Float) {
        var i = 0
        while (i < tex.size) {
            tex[i] = u + (coords[i] + channel*split[i])*dx
            tex[i+1] = v + (coords[i+1] + channel*split[i+1])*dy
            i += 2
        }
        paint.shader = shader
        try {
            canvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, positions.size,
                positions, 0, tex, 0, null, 0, indices, 0, indices.size, paint)
        } finally {
            paint.shader = null
        }
    }
}

// Android 8 and 9 lack hardware support for drawVertices. Their bitmap
// mesh needs a regular source grid. Bound its size for long documents.
private class LegacyGrid {
    val cols = 72
    val rows = 240
    val green = FloatArray((cols + 1)*(rows + 1)*2)
    val red = FloatArray(green.size)
    val blue = FloatArray(green.size)
}

private class Transmission {
    private val navGrid by lazy(LazyThreadSafetyMode.NONE) { LensGrid(56,28) }
    private val panelGrid by lazy(LazyThreadSafetyMode.NONE) { LensGrid(72,54) }
    private val compactGrid by lazy(LazyThreadSafetyMode.NONE) { LensGrid(24,18) }
    private val pillGrid by lazy(LazyThreadSafetyMode.NONE) { LensGrid(56,20) }
    private val wideGrid by lazy(LazyThreadSafetyMode.NONE) { LensGrid(96,20) }
    private val legacy by lazy(LazyThreadSafetyMode.NONE) { LegacyGrid() }
    // Weak on both sides since the shader itself owns its bitmap.
    private val shaders = WeakHashMap<android.graphics.Bitmap,WeakReference<BitmapShader>>()
    private val clearPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private fun channel(index: Int) = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val matrix = FloatArray(20)
        matrix[6*index] = 1f
        matrix[18] = 1f
        colorFilter = ColorMatrixColorFilter(matrix)
        if (index != 1) xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val redPaint = channel(0)
    private val greenPaint = channel(1)
    private val bluePaint = channel(2)
    private val lightBacking = backing(white)
    private val darkBacking = backing(shadow)

    private fun backing(color: Color) = Brush.horizontalGradient(
        0f to color.copy(.13f), .36f to color.copy(.50f),
        .64f to color.copy(.50f), 1f to color.copy(.13f), startX = -1f, endX = 1f
    )

    fun draw(
        scope: DrawScope, art: BackdropFrame, cx: Float, cy: Float,
        half: Float, h: Float, frame: FloatArray, dark: Boolean, nav: Boolean,
        path: Path, slope: Float, radius: Float = minOf(half,h), fullMesh: Boolean = nav
    ): Unit = with(scope) {
        if (art.width == 0f || art.height <= 0f || art.bitmap.isRecycled) return@with
        val axisX = half-radius
        val axisY = h-radius
        val band = minOf(if (nav) 12.5f else 8.5f, radius*.60f)
        val power = frame[7]
        val flex = frame[31]
        val zoom = frame[4] * (1f + frame[5]) * .31f
        val depth = power*(if (nav) 19f else 12.5f)
        val prism = frame[8] * (if (frame[3] < 0f) -1f else 1f)
        val rgb = abs(prism) > .045f
        val px = size.width / density / art.width
        val py = size.height / density / art.height
        val canvas = drawContext.canvas.nativeCanvas
        if (Build.VERSION.SDK_INT >= 29 || !canvas.isHardwareAccelerated) {
            val grid = when {
                nav -> navGrid
                fullMesh -> panelGrid
                half > 96f -> wideGrid
                half > 38f -> pillGrid
                else -> compactGrid
            }
            val shader = shaders[art.bitmap]?.get() ?: BitmapShader(art.bitmap,
                Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { shaders[art.bitmap] = WeakReference(it) }
            grid.project(half,h,radius,slope,zoom,depth,frame[2],flex,if (rgb) prism else 0f,nav)
            val u = art.left + cx/px
            val v = art.top + (size.height/(2f*density) + cy)/py
            val save = canvas.save()
            try {
                canvas.clipPath(path.asAndroidPath())
                if (rgb) {
                    val layer = canvas.saveLayer(-half,-1.16f*h,half,1.16f*h,null)
                    grid.paint(canvas,shader,greenPaint,u,v,1f/px,1f/py,0f)
                    grid.paint(canvas,shader,redPaint,u,v,1f/px,1f/py,1f)
                    grid.paint(canvas,shader,bluePaint,u,v,1f/px,1f/py,-1f)
                    canvas.restoreToCount(layer)
                } else {
                    grid.paint(canvas,shader,clearPaint,u,v,1f/px,1f/py,0f)
                }
                if (nav) scale(half, h*1.16f, pivot = Offset.Zero) {
                    drawRect(if (dark) darkBacking else lightBacking,
                        topLeft = Offset(-1f,-1f), size = Size(2f,2f))
                }
            } finally {
                canvas.restoreToCount(save)
            }
            return@with
        }

        val cols = legacy.cols
        val green = legacy.green
        val red = legacy.red
        val blue = legacy.blue
        val lines = (art.bitmap.height * py / 5f).toInt().coerceIn(if (fullMesh) 60 else 26, legacy.rows)
        val focal = 1.4f * radius
        // Solve r' = r*(1-zoom*focal/(focal+r)) for r/r'. Rationalizing
        // the quadratic keeps the central sample well-defined at r' = 0.
        fun inverseScale(x: Float, y: Float): Float {
            val d = sqrt(x*x+y*y)
            val b = d + focal*(1f-zoom)
            return 1f + (2f*zoom*focal)/(b + sqrt(b*b + 4f*zoom*focal*d))
        }
        val x0 = -art.left*px - cx
        val y0 = -art.top*py - size.height/(2f*density) - cy
        val dx = art.bitmap.width*px/cols
        val dy = art.bitmap.height*py/lines
        var vertex = 0
        for (j in 0..lines) {
            val sy = y0 + dy*j
            for (i in 0..cols) {
                val sx = x0 + dx*i
                var x = sx
                var y = sy
                var splitX = 0f
                var splitY = 0f
                if (abs(sx) < half + 2f*depth + 8f && abs(sy) < h*1.16f + 2f*depth + 8f) {
                    val scale = inverseScale(sx,sy)
                    x = sx*scale
                    y = sy*scale
                    val aspect = 1f + slope*x.coerceIn(-half,half)
                    val qy = y/aspect
                    val nx = x - x.coerceIn(-axisX,axisX)
                    val ny = qy - qy.coerceIn(-axisY,axisY)
                    val rr = nx*nx + ny*ny
                    if (rr > (radius-band)*(radius-band)) {
                        val gx = nx - slope*qy*ny/aspect
                        val gy = ny/aspect
                        val inv = 1f/sqrt(gx*gx + gy*gy)
                        val ux = gx*inv
                        val uy = gy*inv
                        val flow = depth*(.94f + .16f*frame[2] + .18f*ux*flex)
                        var lo = 0f
                        var hi = 1f
                        var edge = 0f
                        // Monotone solve along the local normal. Only the
                        // rim needs iteration, the center is a single zoom.
                        repeat(7) {
                            val t = (lo+hi)*.5f
                            edge = t*t*(3f-2f*t)
                            val a = edge*(2.4f + 2.2f*edge)
                            val k = sqrt(2.25f+1.25f*a*a)
                            val ray = flow*a*(k-1f)/(k+a*a)
                            val u = sx - ux*ray
                            val w = sy - uy*ray
                            val stretch = inverseScale(u,w)
                            x = u*stretch
                            y = w*stretch
                            val rx = x - x.coerceIn(-axisX,axisX)
                            val v = y/(1f+slope*x.coerceIn(-half,half))
                            val ry = v - v.coerceIn(-axisY,axisY)
                            val limit = radius - (1f-t)*band
                            if (rx*rx + ry*ry > limit*limit) lo = t else hi = t
                        }
                        if (rgb) {
                            val a = edge*(2.4f + 2.2f*edge)
                            val split = prism*a*(.22f + .78f*abs(ux))*.94f/sqrt(1f+a*a)
                            splitX = ux*split
                            splitY = uy*split
                        }
                    }
                }
                green[vertex] = x
                green[vertex+1] = y
                if (rgb) {
                    red[vertex] = x-splitX
                    red[vertex+1] = y-splitY
                    blue[vertex] = x+splitX
                    blue[vertex+1] = y+splitY
                }
                vertex += 2
            }
        }
        val save = canvas.save()
        try {
            canvas.clipPath(path.asAndroidPath())
            if (rgb) {
                // Isolate additive recombination to the lens area while in
                // motion. Channel separation never adds tint to solid input.
                val layer = canvas.saveLayer(-half, -1.16f*h, half, 1.16f*h, null)
                canvas.drawBitmapMesh(art.bitmap, cols, lines, green, 0, null, 0, greenPaint)
                canvas.drawBitmapMesh(art.bitmap, cols, lines, red, 0, null, 0, redPaint)
                canvas.drawBitmapMesh(art.bitmap, cols, lines, blue, 0, null, 0, bluePaint)
                canvas.restoreToCount(layer)
            } else {
                canvas.drawBitmapMesh(art.bitmap, cols, lines, green, 0, null, 0, clearPaint)
            }
            if (nav) scale(half, h*1.16f, pivot = Offset.Zero) {
                drawRect(if (dark) darkBacking else lightBacking,
                    topLeft = Offset(-1f,-1f), size = Size(2f,2f))
            }
        } finally {
            canvas.restoreToCount(save)
        }
    }
}

// Match the shader's y / (1 + slope * x) capsule. Both the clipping
// boundary and the visible edge use this exact contour.
private fun GlassInk.shape(
    half: Float, h: Float, slope: Float, radius: Float = minOf(half,h)
): Path {
    val path = silhouette
    path.reset()
    if (abs(slope*half) < .0005f || half < h) {
        path.addRoundRect(RoundRect(-half,-h,half,h,CornerRadius(radius)))
        return path
    }
    for (side in 0..1) {
        for (j in 0..33) {
            val i = if (side == 0) j else 33-j
            val x = if (i < 17) -half + radius*(1f-capX[i])
                else half - radius*(1f-capX[33-i])
            val y = capY[if (i < 17) i else 33-i]*h*(1f+slope*x)
            if (side == 0 && j == 0) path.moveTo(x,0f)
            else path.lineTo(x, if (side == 0) -y else y)
        }
    }
    path.close()
    return path
}

// A local contraction, smooth through the two shoulders and the end stops.
// The second term models the rail edge seen through the raised lens.
private fun shoulder(x: Float, lensX: Float, half: Float, waist: Float, bend: Float): Float {
    val dx = abs(x - lensX)
    val t = dx / (half + 28f)
    val q = (1f - t * t).coerceAtLeast(0f)
    val bevel = ((dx - (half - 25f).coerceAtLeast(0f)) / 18f).coerceIn(0f, 1f)
    return waist*q*q*q + bend*(1f - bevel*bevel*(3f - 2f*bevel))
}

internal fun DrawScope.drawMreNav(frame: FloatArray, dark: Boolean, backdrop: BackdropFrame? = null) {
    val d = density
    val width = size.width / d
    if (width < 30f || frame[LENS + 3] <= 0f) return
    val ink = inkCache.get()!!
    val inner = width - 10f
    val railHalf = 34f * frame[RAIL + 4]
    val half = (inner * frame[LENS + 3] * .5f).coerceAtMost(width*.5f - 2f)
    val height = 68f * frame[LENS + 4]
    val lensX = (5f + inner * frame[LENS + 1]).coerceIn(half + 2f, width - half - 2f)
    val waist = 2f * railHalf * frame[6]
    val bend = (height - railHalf*2f).coerceIn(0f, 8f) * .29f * frame[7]
    val rail = ink.rail
    val r = minOf(railHalf, width * .5f)
    val steps = ((width - r*2f) / 3f).toInt().coerceIn(1, 180)
    val end = steps + 32
    rail.reset()
    // Sample the end caps by angle so the contour remains smooth at x=0.
    for (side in 0..1) {
        for (j in 0..end) {
            val i = if (side == 0) j else end - j
            val x: Float
            val y: Float
            when {
                i < 16 -> { x = r*(1f - ink.capX[i]); y = railHalf*ink.capY[i] }
                i > end - 16 -> {
                    x = width - r*(1f - ink.capX[end-i])
                    y = railHalf*ink.capY[end-i]
                }
                else -> { x = r + (width - r*2f)*(i-16)/steps; y = railHalf }
            }
            val warped = y*(1f - shoulder(x, lensX, half, waist, bend)/railHalf)
            if (i == 0 && side == 0) rail.moveTo(0f, 0f)
            else rail.lineTo(x, if (side == 0) -warped else warped)
        }
    }
    rail.close()
    translate(top = center.y) {
        scale(d, d, pivot = Offset.Zero) {
            translate(top = 1.2f) {
                drawPath(rail, shadow, alpha = .038f, style = ink.contact)
            }
            drawPath(rail, if (dark) ink.night else ink.light)
            drawPath(rail, if (dark) white else shadow, alpha = .17f, style = ink.edge)
            translate(top = -.55f) {
                drawPath(rail, white, alpha = if (dark) .23f else .68f, style = ink.hairline)
            }
            val y = (frame[LENS + 2] - .5f) * 68f
            val slope = .115f * frame[31] / half
            val path = ink.shape(half, height*.5f, slope)
            translate(lensX, y) {
                if (backdrop != null) ink.mesh.draw(this, backdrop, lensX, y, half,
                    height*.5f, frame, dark, true, path, slope)
                lens(ink, half, height * .5f, frame, dark, true, slope)
            }
        }
    }
}

// Project both boundaries of the rail through the glass. Parameterizing
// only its intersection with the lens keeps sample count independent of
// display resolution. The two outer segments remain straight at all times.
private fun DrawScope.strip(
    ink: GlassInk, start: Float, end: Float, x: Float, half: Float,
    power: Float, velocity: Float, color: Color
) {
    val a = maxOf(start, x - half)
    val b = minOf(end, x + half)
    val path = ink.strip
    val base = 3.15f
    if (b <= a) {
        drawLine(color, Offset(start, 0f), Offset(end, 0f), 2f*base, cap = StrokeCap.Round)
        return
    }
    path.reset()
    if (start < a) path.moveTo(start, -base)
    var firstR = base
    var lastR = base
    for (i in 0..24) {
        val sx = a + (b-a)*(i/24f)
        val t = ((sx-x)/half).coerceIn(-1f, 1f)
        // Cosine ratio at the air/glass boundary (index 1.5).
        val q = 1f-t*t
        val gain = power*q*q / sqrt(1f + (5f/9f)*t*t)
        val radius = base*(1f + gain*(.52f - .8f*t*t))
        val shift = -gain*(1.15f + 3.8f*t*velocity)
        if (i == 0) firstR = radius
        if (i == 24) lastR = radius
        ink.bottom[i] = shift + radius
        if (i == 0 && a == start) path.moveTo(sx, shift-radius)
        else path.lineTo(sx, shift-radius)
    }
    if (b < end) {
        lastR = base
        path.lineTo(end, -base)
    }
    val y = ink.bottom[24]
    val right = end + 1.33333f*lastR
    path.cubicTo(right, y - 2f*lastR, right, y, end, y)
    for (i in 24 downTo 0) path.lineTo(a + (b-a)*(i/24f), ink.bottom[i])
    if (a > start) {
        firstR = base
        path.lineTo(start, base)
    }
    val bottom = ink.bottom[0]
    val left = start - 1.33333f*firstR
    path.cubicTo(left, bottom, left, bottom-2f*firstR, start, bottom-2f*firstR)
    path.close()
    drawPath(path, color)
}

internal fun DrawScope.drawMreSlider(frame: FloatArray, dark: Boolean, backdrop: BackdropFrame? = null) {
    val d = density
    val travel = size.width/d - 72f
    if (travel <= 0f || frame[LENS + 3] <= 0f) return
    val ink = inkCache.get()!!
    val x = frame[LENS + 1]*travel
    val half = 27f*frame[LENS + 3]
    val power = frame[7]
    translate(left = d * 36f, top = center.y) {
        scale(d, d, pivot = Offset.Zero) {
            val y = (frame[LENS + 2] - .5f)*36f - frame[2]*1.65f
            val h = 18f * frame[LENS + 4]
            val slope = .145f * frame[31] / half
            val path = ink.shape(half, h, slope)
            if (backdrop != null) translate(x, y) {
                ink.mesh.draw(this, backdrop, 36f + x, y, half, h, frame, dark, false, path, slope)
            }
            strip(ink, 0f, travel, x, half, power, frame[3],
                if (dark) Color.White.copy(.25f) else shadow.copy(.16f))
            if (frame[FILL + 3] > 0f) {
                strip(ink, 0f, travel * frame[FILL + 3], x, half, power, frame[3], blue)
            }
            translate(x, y) {
                lens(ink, half, h, frame, dark, false, slope)
            }
        }
    }
}

// The switch rail is closer to the thumb than the backdrop. Invert the
// 3.5 dp shader projection along its contour, then clip to the thumb. The
// uncovered portion of the rail keeps its original, stationary outline.
private fun GlassInk.switchRail(
    cx: Float, cy: Float, half: Float, h: Float, slope: Float, frame: FloatArray
): Path {
    val radius = minOf(half, h)
    val span = half - radius
    val band = minOf(8.5f, radius*.6f)
    val power = 3.5f * frame[7]
    rail.reset()
    for (side in 0..1) {
        for (j in 0..48) {
            val i = if (side == 0) j else 48-j
            val sx = when {
                i < 16 -> -14f - 14f * capX[i]
                i > 32 -> 14f + 14f * capX[48-i]
                else -> (i - 24) * 1.75f
            } - cx
            val sy = (if (side == 0) -14f else 14f) * capY[minOf(i, 48-i, 16)] - cy
            var x = sx
            var y = sy
            if (power > 0f && abs(sx) <= half + 6f) {
                // Damped iteration converges even at the maximum Bend gain.
                for (step in 0 until 5) {
                    val aspect = 1f + slope * x.coerceIn(-half, half)
                    val nx = x - x.coerceIn(-span, span)
                    val ny = y / aspect
                    val t = ((sqrt(nx*nx + ny*ny) - radius + band) / band).coerceIn(0f, 1f)
                    if (t == 0f && step == 0) break
                    val gy = ny / aspect
                    val gx = nx - slope*ny*gy
                    val inv = 1f / sqrt(maxOf(gx*gx + gy*gy, .000001f))
                    val edge = t*t*(3f - 2f*t)
                    val a = edge*(2.4f + 2.2f*edge)
                    val k = sqrt(2.25f + 1.25f*a*a)
                    val flow = .94f + .16f*frame[2] + .18f*gx*inv*frame[31]
                    val ray = power * flow * inv * a*(k-1f)/(k+a*a)
                    x += .7f * (sx - gx*ray - x)
                    y += .7f * (sy - gy*ray - y)
                }
            }
            if (j == 0 && side == 0) rail.moveTo(x,y) else rail.lineTo(x,y)
        }
    }
    rail.close()
    return rail
}

internal fun DrawScope.drawMreSwitch(frame: FloatArray, dark: Boolean, backdrop: BackdropFrame? = null) {
    val d = density
    val width = size.width/d
    val half = 18f * frame[LENS + 3]
    val h = 15f * frame[LENS + 4]
    if (width <= 56f || half <= 0f || h <= 0f) return
    val ink = inkCache.get()!!
    val x = (frame[LENS + 1] - .5f) * 28f
    val y = (frame[LENS + 2] - .5f) * 30f - frame[2]*1.2f
    val slope = .125f * frame[31] / half
    val path = ink.shape(half, h, slope)
    val t = frame[0] * frame[0] * (3f - 2f*frame[0])
    val off = if (dark) Color(0xFF62718E) else Color(0xFFADBCCC)
    val color = Color(
        off.red + t*(blue.red - off.red), off.green + t*(blue.green - off.green),
        off.blue + t*(blue.blue - off.blue), .9f + .1f*t
    )
    val cx = width*.5f + x
    translate(left = d*cx, top = center.y + d*y) {
        scale(d, d, pivot = Offset.Zero) {
            val canvas = drawContext.canvas.nativeCanvas
            val outer = canvas.save()
            canvas.clipOutPath(path.asAndroidPath())
            drawRoundRect(color, Offset(-28f-x,-14f-y), Size(56f,28f), CornerRadius(14f))
            canvas.restoreToCount(outer)
            if (backdrop != null) {
                ink.mesh.draw(this, backdrop, cx, y, half, h, frame, dark, false, path, slope)
            }
            val inner = canvas.save()
            canvas.clipPath(path.asAndroidPath())
            drawPath(ink.switchRail(x,y,half,h,slope,frame), color, alpha = .42f)
            canvas.restoreToCount(inner)
            lens(ink, half, h, frame, dark, false, slope)
        }
    }
}

// The transparent center is never painted. The lips, reflected arcs and
// contact shadow are independent of the transmitted content underneath.
private fun DrawScope.lens(
    ink: GlassInk, half: Float, h: Float, frame: FloatArray, dark: Boolean, nav: Boolean,
    slope: Float, r: Float = minOf(half, h)
) {
    val path = ink.silhouette
    val lift = frame[2].coerceIn(0f, 1f)
    val gleam = frame[31].coerceIn(-1f, 1f)
    val reflection = if (dark) .64f else .93f
    val shade = if (dark) Color.Black else shadow
    translate(top = (if (nav) 1.1f else 2f) + lift*1.4f) {
        drawPath(path, shade, alpha = .032f, style = ink.penumbra)
        drawPath(path, shade, alpha = .049f, style = ink.contact)
    }
    drawPath(path, shade, alpha = if (dark) .54f else .31f, style = ink.bevel)
    drawPath(path, white, alpha = reflection, style = ink.edge)

    val inset = 1.25f
    val innerX = -half + inset
    val innerSize = Size((half-inset)*2f, (h-inset)*2f)
    val innerR = CornerRadius(r - inset)
    for (side in 0..1) {
        val direction = if (side == 0) 1f else -1f
        scale(1f, direction, pivot = Offset.Zero) {
            val canvas = drawContext.canvas.nativeCanvas
            val saved = canvas.save()
            canvas.clipPath(path.asAndroidPath())
            canvas.skew(0f, -h*slope)
            translate(top = -h + inset) {
                drawRoundRect(ink.lip, Offset(innerX, 0f), innerSize, innerR,
                    alpha = reflection * (if (side == 0) .64f else .31f))
            }
            val span = (half - r*.71f).coerceAtLeast(3f)
            val offset = gleam*direction*2.5f
            val y = -h + 2.5f
            drawLine(shade, Offset(offset - span, y), Offset(offset + span, y),
                2.5f, cap = StrokeCap.Round, alpha = .042f + .048f*lift)
            drawLine(white, Offset(offset - span, y+1.1f), Offset(offset + span, y+1.1f),
                .92f, cap = StrokeCap.Round, alpha = reflection*(.54f+.28f*lift))
            canvas.restoreToCount(saved)
        }
        val diameter = 2f*(r - inset)
        val arcHeight = diameter*(1f - direction*slope*(half-r*.36f))
        // On a panel the corner arcs sit above and below the midline.
        val arc = Offset(if (side == 0) innerX else half - inset - diameter,
            -arcHeight*.5f - direction*(h-r))
        val arcSize = Size(diameter, arcHeight)
        val angle = (if (side == 0) 197f else 12f) + 16f * gleam
        // At the shader's specular maximum the slope is near 1.6.
        // Approximate its curved highlight with a second, softer arc.
        val shoulder = .52f * minOf(if (nav) 12.5f else 8.5f, r*.6f) - inset
        if (shoulder > 0f) {
            drawArc(white, angle+6f, 35f+12f*lift, false,
                arc+Offset(shoulder,shoulder), Size(diameter-2f*shoulder,arcHeight-2f*shoulder),
                alpha = .23f + .26f*lift, style = ink.shoulderGlint)
        }
        drawArc(white, angle, 42f + 14f*lift, false, arc, arcSize,
            alpha = .74f + .24f*lift, style = ink.glint)
    }
}

// A button is a single raised lens. Compose paints the icon or text later,
// so the refraction and color split only affect the artwork.
internal fun DrawScope.drawMreButton(frame: FloatArray, dark: Boolean, backdrop: BackdropFrame?) {
    val d = density
    val width = size.width / d
    if (width <= 24f || frame[LENS + 3] <= 0f) return
    val ink = inkCache.get()!!
    val cx = width*.5f + (frame[LENS + 1] - .5f)*4f
    val y = -1.2f*frame[2]
    val half = minOf((width - 16f)*.5f*frame[LENS + 3], width*.5f - 3.5f)
    val h = 22f*frame[LENS + 4]
    val slope = .08f*frame[31]/half
    val path = ink.shape(half,h,slope)
    translate(left = d*cx, top = center.y + d*y) {
        scale(d,d,pivot=Offset.Zero) {
            val backing = if (dark) shadow else white
            if (backdrop != null) {
                ink.mesh.draw(this,backdrop,cx,y,half,h,frame,dark,false,path,slope)
                // Center-weighted neutral backing with a clear shoulder.
                val canvas = drawContext.canvas.nativeCanvas
                val save = canvas.save()
                canvas.clipPath(path.asAndroidPath())
                scale(half,h,pivot=Offset.Zero) {
                    drawRect(if (dark) ink.buttonNight else ink.buttonDay,
                        Offset(-1f,-1.12f), Size(2f,2.24f))
                }
                canvas.restoreToCount(save)
            } else {
                drawPath(path,backing,alpha=if (dark) .60f else .50f)
            }
            lens(ink,half,h,frame,dark,false,slope)
        }
    }
}

// Morph around the top-end anchor. Resolve the position from the unscaled
// panel so spring travel expands equally on both sides of its center.
internal fun DrawScope.drawMreMenu(frame: FloatArray, dark: Boolean, backdrop: BackdropFrame?) {
    val d = density
    val width = size.width / d
    val height = size.height / d
    val progress = frame[0].coerceIn(0f, 1f)
    val baseX = 22f + (width*.5f - 30f)*progress
    val baseY = 22f + (height*.5f - 30f)*progress
    val half = minOf(baseX*frame[LENS + 3], width*.5f - 2f)
    val h = minOf(baseY*frame[LENS + 4], height*.5f - 2f)
    val radius = minOf(24f, half, h)
    if (radius <= 2f) return
    val cx = width - 8f - baseX
    val y = 8f + baseY - height*.5f
    val ink = inkCache.get()!!
    val path = ink.shape(half, h, 0f, radius)
    translate(left = d*cx, top = center.y + d*y) {
        scale(d, d, pivot = Offset.Zero) {
            if (backdrop != null) {
                ink.mesh.draw(this, backdrop, cx, y, half, h, frame, dark, false,
                    path, 0f, radius, fullMesh = true)
            }
            // Approximate the shader's edge-distance smoothstep without a
            // bitmap readback. Use midpoint contrast compensation for art.
            val backing = if (dark) shadow else white
            val opacity = (if (dark) .70f else .65f) + if (backdrop != null) .05f else 0f
            val band = minOf(8.5f, radius*.6f)
            var previous = 0f
            for (i in 0..8) {
                val t = i / 8f
                val target = .08f + (opacity - .08f)*t*t*(3f - 2f*t)
                val inset = band * ((i - .5f) / 8f).coerceAtLeast(0f)
                // Source-over accumulates opacity. Only add the difference.
                drawRoundRect(backing, Offset(inset-half, inset-h),
                    Size(2f*(half-inset), 2f*(h-inset)), CornerRadius(radius-inset),
                    alpha = (target - previous)/(1f - previous))
                previous = target
            }
            lens(ink, half, h, frame, dark, false, 0f, radius)
        }
    }
}

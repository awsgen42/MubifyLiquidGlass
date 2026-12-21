package studio.mubilabs.glass.live

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RenderEffect as NativeEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.*

// Input coordinates are relative to the stationary tab row. The alpha channel
// belongs to the glyphs, not the glass. Never blur or tint the complete row.
internal const val INK_OPTICS = """
uniform shader ink;
uniform float4 capsule;
uniform float4 optical;
uniform float2 rim;

half4 main(float2 xy) {
    float2 p = xy - capsule.xy;
    float r = p.x < 0.0 ? rim.x : rim.y;
    float dx = abs(p.x) - (capsule.z - r);
    if (dx <= 0.0 || dx >= r || optical.y <= 0.001) return ink.eval(xy);
    float2 q = float2(sign(p.x) * dx, p.y);
    float dist = length(q);
    float band = min(18.0 * optical.x, r * 0.56);
    float depth = r - dist;
    if (depth <= 0.0 || depth >= band) return ink.eval(xy);
    float2 n = q / max(dist, 0.001);
    float s = depth / band;
    float lens = smoothstep(0.0, 0.27, s) * (1.0 - smoothstep(0.27, 1.0, s));
    lens *= smoothstep(0.10, 0.78, abs(n.x)) * optical.y;
    // The middle and both limits of the transition have unit magnification.
    float2 ray = float2(n.x, n.y * 0.80) * lens;
    float2 center = xy - (0.32 * band) * ray;
    half4 g = ink.eval(center);
    // Resolve a small spread of wavelengths only where a curved edge
    // intersects ink. The radial weighting protects the horizontal lips.
    float spread = (0.78 + 0.27 * lens) * optical.x * optical.z;
    float2 delta = ray * spread;
    if (dot(delta,delta) < 0.001) return g;
    // Keep the centroid of the former two-tap wings (0.76 + 0.24*0.55).
    // The moving fringe now uses three texture lookups including green.
    half4 a = ink.eval(center + 0.892*delta);
    half4 b = ink.eval(center - 0.892*delta);
    // Preserve premultiplied alpha. The missing part of each sample is
    // transparent. Estimate its neutral backing only at the colored fringe.
    float3 coverage = float3(a.a, g.a, b.a);
    float alpha = max(max(coverage.r,coverage.g),coverage.b);
    float3 rgb = float3(a.r,g.g,b.b) + (alpha-coverage) * mix(0.975,0.085,optical.w);
    return half4(half3(clamp(rgb,float3(0.0),float3(alpha))),half(alpha));
}
"""

internal data class NavRefraction(
    val cx: Float, val cy: Float, val halfWidth: Float, val halfHeight: Float,
    val leftRadius: Float, val rightRadius: Float, val lift: Float
)

// The actual placement owns the geometry. There is no second animation clock,
// and rounding at fractional densities matches the backdrop exactly.
internal class NavField {
    val contour = mutableStateOf(Offset.Zero)
    var shape by mutableStateOf<NavRefraction?>(null)
        private set

    fun place(x: Int, y: Int, width: Int, height: Int, direction: Float,
              rise: Float, enabled: Boolean, bending: Float = 1f, shapeScale: Float = 1f) {
        val lift = rise.coerceIn(0f,1f) * bending
        if (!enabled || lift < .002f || width < 2 || height < 2) {
            shape = null
            contour.value = Offset.Zero
            return
        }
        val r = min(width,height)*.5f
        val t = navPinch(direction,width.toFloat(),height.toFloat()) * (bending * shapeScale)
        // Position, ink and background optics share one physical direction,
        // including RTL. Avoid shader updates when the silhouette is round.
        contour.value = if (t < .001f) Offset.Zero else Offset(direction, t)
        val tail = r * (1f - .105f*t)
        shape = NavRefraction(x+width*.5f,y+height*.5f,width*.5f,height*.5f,
            if (direction > 0f) tail else r, if (direction < 0f) tail else r,
            lift)
    }
}

@TargetApi(33)
internal fun compileInkOptics(): RuntimeShader = try {
    RuntimeShader(INK_OPTICS)
} catch (ex: IllegalArgumentException) {
    if (!ex.message.orEmpty().contains("cannot swizzle value of type 'shader'")) throw ex
    RuntimeShader(INK_OPTICS.replace("ink.eval(", "sample(ink, "))
}

@TargetApi(33)
private class InkLens private constructor(private val shader: RuntimeShader) {
    companion object {
        fun create(): InkLens? = try {
            // Some runtimes can compile shaders without implementing the
            // RenderEffect backend. Probe once before choosing a draw path.
            val shader=compileInkOptics()
            NativeEffect.createRuntimeShaderEffect(shader,"ink")
            InkLens(shader)
        } catch (ex: UnsatisfiedLinkError) {
            Log.w("MubifyGlass","Runtime shader effect unavailable, using local tab mesh",ex)
            null
        } catch (ex: RuntimeException) {
            Log.w("MubifyGlass","Using local tab mesh",ex)
            null
        }
    }
    private var disabled = false
    private var previousBox: NavRefraction? = null
    private var previousDensity = 0f
    private var previousSplit = 0f
    private var previousDark = false
    private var effect: RenderEffect? = null
    fun filter(box: NavRefraction, density: Float, prism: Float, dark: Boolean): RenderEffect? {
        if (disabled) return null
        // Keep native effect snapshots stable when the finger rests or only
        // the back layer updates. Match the backdrop's 1/96 colour steps.
        val split = (prism.coerceIn(-1f,1f)*96f).roundToInt()/96f
        val old = previousBox
        val sameLight = old?.lift==box.lift && previousDensity==density &&
            previousSplit==split && previousDark==dark
        if (old==box && sameLight) return effect
        return try {
            if (old==null || old.cx!=box.cx || old.cy!=box.cy ||
                old.halfWidth!=box.halfWidth || old.halfHeight!=box.halfHeight)
                shader.setFloatUniform("capsule",box.cx,box.cy,box.halfWidth,box.halfHeight)
            if (old==null || old.leftRadius!=box.leftRadius || old.rightRadius!=box.rightRadius)
                shader.setFloatUniform("rim",box.leftRadius,box.rightRadius)
            if (!sameLight)
                shader.setFloatUniform("optical",density,box.lift,split,if (dark) 1f else 0f)
            effect=NativeEffect.createRuntimeShaderEffect(shader,"ink").asComposeRenderEffect()
            previousBox=box
            previousDensity=density
            previousSplit=split
            previousDark=dark
            effect
        } catch (ex: RuntimeException) {
            disabled = true
            Log.w("MubifyGlass","Tab effect unavailable",ex)
            null
        }
    }
}

private fun ramp(x: Float): Float {
    val t=x.coerceIn(0f,1f)
    return t*t*(3f-2f*t)
}

// The fallback grid maps sources to destinations. Invert the shader's smooth
// depth mapping along the local normal. No displacement beyond the two rims.
internal fun NavRefraction.project(x: Float, y: Float, density: Float): Offset {
    val px=x-cx
    val py=y-cy
    val r=if (px<0f) leftRadius else rightRadius
    val dx=abs(px)-halfWidth+r
    val original=Offset(x,y)
    if (dx<=0f || dx>=r || r<=0f || lift<=0f) return original
    val dist=sqrt(dx*dx+py*py)
    val band=min(18f*density,r*.56f)
    val depth=r-dist
    if (depth<=0f || depth>=band) return original
    val nx=dx/dist
    val amount=.32f * ramp((nx-.1f)/.68f) * lift
    if (amount<.0001f) return original
    val wanted=depth/band
    var low=0f
    var high=wanted
    repeat(11) {
        val s=(low+high)*.5f
        val src=s+amount*ramp(s/.27f)*(1f-ramp((s-.27f)/.73f))
        if (src>wanted) high=s else low=s
    }
    val delta=band*(wanted-high)
    return Offset(x+sign(px)*nx*delta,y+py/dist*.8f*delta)
}

@Composable
internal fun Modifier.bendTabInk(
    field: NavField, motion: State<Offset>, prism: Float, dark: Boolean, reduced: Boolean
): Modifier {
    if (reduced || LocalSolid.current || LocalGlassBending.current == 0f) return this
    val px=LocalDensity.current.density
    if (Build.VERSION.SDK_INT>=33 && hasNavLens()) {
        val lens=remember { InkLens.create() }
        if (lens!=null) return graphicsLayer {
            val shape=field.shape
            renderEffect=if (shape==null) null else lens.filter(shape,px,motion.value.x*prism,dark)
        }
    }
    // In the absence of a hardware effect, rasterize only the transparent
    // tab row. Reuse the bitmap, canvas and mesh and skip them at rest.
    return drawWithCache {
        val w=size.width.roundToInt()
        val h=size.height.roundToInt()
        if (w<1 || h<1 || w.toLong()*h>1_500_000L) return@drawWithCache onDrawWithContent { drawContent() }
        val nx=ceil(w/(2f*px)).toInt().coerceIn(8,220)
        val ny=ceil(h/(2f*px)).toInt().coerceIn(4,40)
        val vertices by lazy(LazyThreadSafetyMode.NONE) { FloatArray(2*(nx+1)*(ny+1)) }
        val bitmap by lazy(LazyThreadSafetyMode.NONE) { Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888) }
        val target by lazy(LazyThreadSafetyMode.NONE) { Canvas(android.graphics.Canvas(bitmap)) }
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var unsupported=false
        var previousMesh: NavRefraction? = null
        onDrawWithContent {
            val bounds=field.shape
            if (bounds==null || unsupported) {
                drawContent()
                return@onDrawWithContent
            }
            val dest=drawContext.canvas
            bitmap.eraseColor(0)
            val tmp=target
            tmp.save()
            try {
                drawContext.canvas=tmp
                drawContent()
            } catch (_: IllegalArgumentException) {
                // A hardware-only icon cannot be captured on a bitmap canvas.
                unsupported=true
            } finally {
                drawContext.canvas=dest
                tmp.restore()
            }
            if (unsupported) {
                drawContent()
                return@onDrawWithContent
            }
            val grid=vertices
            if (bounds != previousMesh) {
                var k=0
                for (j in 0..ny) for (i in 0..nx) {
                    val point=bounds.project(i*size.width/nx,j*size.height/ny,px)
                    grid[k++]=point.x
                    grid[k++]=point.y
                }
                previousMesh=bounds
            }
            dest.nativeCanvas.drawBitmapMesh(bitmap,nx,ny,grid,0,null,0,paint)
        }
    }
}

package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Project a point on the actual track relative to the lens center. The
 * radius is normalized separately along each axis of the moving cap.
 * Central rays spread, peripheral rays compress, and the mapping stays
 * monotone so the edge never folds back on itself. Zero is the identity.
 */
internal fun switchRay(
    dx: Float, dy: Float, halfW: Float, halfH: Float,
    refraction: Float, flow: Float, lift: Float
): Offset {
    if (refraction <= 0f || halfW <= 0f || halfH <= 0f) return Offset(dx,dy)
    val x = dx / halfW
    val y = dy / halfH
    val q = x*x+y*y
    val power = refraction.coerceAtMost(1f)
    val central = 1f / (1f + 3.6f*q)
    val scale = 1f + power * (.50f * central - .337f)
    val drag = power * flow * halfW * (.07f + .085f * central)
    val rise = power * halfH * (.085f * lift + .058f * flow * x / (1f+q))
    return Offset(dx*scale-drag, dy*scale-rise)
}

/** A reusable boundary for the underlying capsule. Only the physical rail
 * needs to be refracted, never the label or neighboring rows. Coordinates
 * are centered on the rail, with its two round ends and two straight runs.
 */
private class SwitchImage(rail: SwitchRail) {
    private val arc = 22
    private val flat = 12
    private val count = 2*(arc+flat)
    private val xs = FloatArray(count)
    private val ys = FloatArray(count)
    init {
        val r = rail.height*.5f
        val c = rail.width*.5f-r
        for (side in 0..1) {
            val sign = if (side==0) 1f else -1f
            val first = side*(arc+flat)
            for (i in 0 until arc) {
                val angle = Math.PI * (i.toDouble()/arc-.5)
                xs[first+i] = sign*(c + r*cos(angle).toFloat())
                ys[first+i] = sign*r*sin(angle).toFloat()
            }
            for (i in 0 until flat) {
                xs[first+arc+i] = sign*c*(1f-2f*i/flat)
                ys[first+arc+i] = sign*r
            }
        }
    }

    fun map(path: Path, w: Float, h: Float, center: Offset, strength: Float, flow: Float, lift: Float) {
        path.reset()
        for (i in xs.indices) {
            val p = switchRay(xs[i]+center.x,ys[i]+center.y,w,h,strength,flow,lift)
            if (i==0) path.moveTo(w+p.x,h+p.y) else path.lineTo(w+p.x,h+p.y)
        }
        path.close()
    }
}

/** Cached strokes and paths, released with this switch. The optical face
 * never takes a bitmap snapshot or creates an additional render surface.
 */
internal class SwitchLens(
    private val u: Float, private val rtl: Boolean, private val dark: Boolean,
    private val solid: Boolean, heightScale: Float, trackBlur: Float,
    bubbleBlur: Float, clarity: Float
) {
    private val rail = SwitchRail(u,rtl)
    private val source = if (solid) null else SwitchImage(rail)
    private val track = Size(rail.width,rail.height)
    private val corner = CornerRadius(rail.height*.5f)
    private val baseBlur = if (solid) 0f else localDiffusion(trackBlur,1f,u)
    private val blur = if (solid) 0f else localDiffusion(bubbleBlur,clarity,u)
    private val edge = Stroke(.72f*u+baseBlur)
    private val soft = Stroke(.75f*u+2f*blur)
    private val fine = Stroke(.64f*u)
    private val rim = Stroke(1.35f*u)
    private val gleam = Stroke(1.04f*u,cap=StrokeCap.Round)
    private val thread = Stroke(.70f*u,cap=StrokeCap.Round)
    private val contact = Stroke(1.82f*u)
    private val near = Stroke(3.45f*u)
    private val halo = Stroke(4.28f*u)
    private val focus = Stroke(1.55f*u)
    private val boundary = Path()
    private val image = Path()
    private val light = Path()
    private val white = Color.White
    private val shade = if (dark) Color.Black else Color(0xFF23242B)
    private val off = if (dark) Color(0xFF515156) else Color(0xFFD3D3D9)
    private val on = if (dark) Color(0xFF2AD772) else Color(0xFF22C465)
    private val height = rail.diameter*heightScale
    private val spectrum = if (solid) null else ThumbCaustics(u,height*.5f)
    private val shell = Brush.verticalGradient(
        0f to white.copy(.61f), .19f to white.copy(.23f), .40f to white.copy(.036f),
        .63f to white.copy(.012f), .85f to shade.copy(.054f), 1f to white.copy(.32f),
        startY=0f,endY=height
    )
    private val gloss = Brush.linearGradient(
        0f to white, .36f to white.copy(.85f), .56f to white.copy(.19f),
        .78f to white.copy(.87f),1f to white, start=Offset.Zero,end=Offset(height,height)
    )
    private val well = Brush.verticalGradient(
        0f to shade.copy(.12f), .14f to shade.copy(.015f), .58f to white.copy(.006f),
        .94f to white.copy(.14f),1f to white.copy(.36f), startY=0f,endY=rail.height
    )

    private fun DrawScope.base(color: Color) {
        val feather = .44f*baseBlur
        if (feather > 0f) drawRoundRect(color,Offset.Zero,track,corner,
            alpha=.38f*(baseBlur/u).coerceAtMost(1f),style=edge)
        drawRoundRect(color,Offset(feather,feather),
            Size(track.width-2f*feather,track.height-2f*feather),CornerRadius(corner.x-feather))
        if (!solid) {
            drawRoundRect(well,Offset.Zero,track,corner)
            drawRoundRect(shade,Offset.Zero,track,corner,alpha=.095f/(1f+baseBlur/u),style=edge)
            drawRoundRect(white,Offset(.78f*u,.82f*u),Size(track.width-1.56f*u,track.height-1.64f*u),
                CornerRadius(corner.x-.8f*u),alpha=.20f,style=fine)
        }
    }

    private fun DrawScope.crescents(w: Float, h: Float, flow: Float, lift: Float) {
        val x = w*(1f-.14f*flow)
        val top = h*(.135f+.105f*abs(flow))
        light.reset()
        light.moveTo(x-.63f*w,top+.40f*h)
        light.cubicTo(x-.46f*w,top+.018f*h,x+.02f*w,top-.055f*h,x+.34f*w,top+.065f*h)
        drawPath(light,white,.82f+.15f*lift,gleam)
        light.reset()
        light.moveTo(w*.88f,h*1.84f)
        light.cubicTo(w*1.28f,h*1.91f,w*1.63f,h*1.72f,w*1.78f,h*1.38f)
        drawPath(light,white,.78f,thread)
    }

    fun draw(scope: DrawScope, t: Float, morph: SwitchMorph, style: GlassControlStyle,
             bend: Float, refraction: Float, tint: Float, prism: Float, focused: Boolean) = with(scope) {
        val lift = morph.lift
        val sign = if (rtl) -1f else 1f
        val drift = sign * morph.flow
        val flow = (drift*bend*style.gain).coerceIn(-1f,1f)
        val face = rail.face(t,lift,style.gain,style.widthScale,style.heightScale)
        val strain = morph.energy*bend*style.gain
        val w = minOf(rail.width*.5f, face.width*.5f + 1.50f*u*strain)
        val h = face.height*.5f - 1.2f*u*strain
        val x = (rail.left(t,2f*w)-flow*1.55f*u).coerceIn(-1.5f*u,rail.width-2f*w+1.5f*u)
        val y = rail.height*.5f - h
        val color = lerp(off,on,t*t*(3f-2f*t))
        // This is the same curved outline used by LiquidGlassSlider. Its
        // leading end stays round while the opposite shoulder follows.
        boundary.sliderOutline(w*2f,h*2f,flow)
        translate(center.x-rail.width*.5f,center.y-rail.height*.5f) {
            translate(x,y) {
                // The shadow only touches the exterior. Clipping out the
                // unrefracted track prevents a second line behind the glass.
                clipPath(boundary,ClipOp.Difference) {
                    translate(-x,-y) { base(color) }
                    translate(top=(.55f+.83f*lift)*u) {
                        drawPath(boundary,shade,.041f,halo)
                        drawPath(boundary,shade,.064f,near)
                        drawPath(boundary,shade,.10f,contact)
                        drawPath(boundary,shade,.13f)
                    }
                    drawPath(boundary,shade,if(dark) .49f else .18f,contact)
                }
                if (source == null) {
                    drawPath(boundary,white)
                    drawPath(boundary,shade,.10f,fine)
                } else {
                    val centerOffset = Offset(rail.width*.5f - x - w,0f)
                    source.map(image,w,h,centerOffset,refraction,flow,lift)
                    val haze = blur/u
                    val transmission = (.60f+.21f*lift-.18f*tint)/(1f+.105f*haze)
                    clipPath(boundary) {
                        drawPath(boundary,white,if (dark) .115f else .16f)
                        drawPath(image,color,transmission)
                        drawPath(image,color,transmission*.35f,soft)
                        drawPath(image,white,(.33f+.22f*lift)*refraction/(1f+.52f*haze),soft)
                        drawPath(boundary,shell,if (dark) .57f else .92f)
                        drawPath(boundary,white,if (dark) .15f else .36f,near)
                        drawPath(boundary,shade,.13f,contact)
                        crescents(w,h,flow,lift)
                    }
                    drawPath(boundary,gloss,if (dark) .82f else 1f,fine)
                    spectrum?.paint(this,boundary,w*2f,h*2f,drift*prism)
                }
            }
            if (focused) {
                val pad = 2.8f*u
                drawRoundRect(if (dark) white else Color.Black,Offset(-pad,-pad),
                    Size(track.width+pad*2f,track.height+pad*2f),CornerRadius(corner.x+pad),style=focus)
            }
        }
    }
}

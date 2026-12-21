package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.abs
import kotlin.math.sqrt

// A cross-section through the raised cap. At the lip the rail meets the
// original line exactly. In the centre the curved face enlarges its diameter.
// Refraction zero is the identity even if the moving glass is above the rail.
internal fun railProjection(
    x: Float, lift: Float, halfRail: Float, refraction: Float, flow: Float
): Offset {
    val t = x.coerceIn(-1f,1f)
    val core = 1f - t*t
    val power = refraction * core
    val y = lift * (1f - .92f*power) - halfRail * power * (.31f + 1.24f*t*flow)
    val radius = halfRail * (1f + power * (.68f - 1.08f*t*t))
    return Offset(y, radius)
}

// Compress the trailing shoulder only, keeping a horizontal tangent at
// every join. The same outline clips the transmitted rail and all highlights.
internal fun Path.sliderOutline(w: Float, h: Float, wake: Float) {
    val r = minOf(w,h) * .5f
    val y = h*.5f
    val k = .55228475f
    val left = wake.coerceIn(0f,1f)
    val right = (-wake).coerceIn(0f,1f)
    val a = r * (1f - .18f*left)
    val b = r * (1f - .18f*right)
    val ay = y * (1f - .19f*left)
    val by = y * (1f - .19f*right)
    val span = (w-a-b).coerceAtLeast(0f)
    val join = a + span * (.50f - .14f*wake)
    val waist = minOf(y*.155f*abs(wake),span*.25f)
    val c = (join-a)*.44f
    val d = (w-b-join)*.44f
    reset()
    moveTo(0f,y)
    cubicTo(0f,y-ay*k,a-a*k,y-ay,a,y-ay)
    cubicTo(a+c,y-ay,join-c,waist,join,waist)
    cubicTo(join+d,waist,w-b-d,y-by,w-b,y-by)
    cubicTo(w-b+b*k,y-by,w,y-by*k,w,y)
    cubicTo(w,y+by*k,w-b+b*k,y+by,w-b,y+by)
    cubicTo(w-b-d,y+by,join+d,h-waist,join,h-waist)
    cubicTo(join-c,h-waist,a+c,y+ay,a,y+ay)
    cubicTo(a-a*k,y+ay,0f,y+ay*k,0f,y)
    close()
}

/** Local geometry keeps the gradient and path buffers alive across drag
 * frames. No screen snapshots, bitmap mesh or per-tick offscreen layers.
 */
internal class SliderGlass(
    private val u: Float, private val dark: Boolean, enabled: Boolean,
    private val solid: Boolean, heightScale: Float, blur: Float, clarity: Float
) {
    private val rim = Path()
    private val projection = Path()
    private val shine = Path()
    private val alpha = if (enabled) 1f else .44f
    private val rail = 5.6f*u
    private val pearl = if (dark) Color(0xFFF2F4FA) else Color(0xFF171824)
    private val empty = if (dark) Color(0xFF50515C) else Color(0xFFE2E2E8)
    private val active = glassAccent(dark)
    private val shade = if (dark) Color.Black else Color(0xFF262434)
    private val white = Color.White
    private val glassBlur = if (solid) 0f else localDiffusion(blur,clarity,u)
    private val shoulder = if (glassBlur > 0f) Stroke(2.4f*glassBlur) else null
    private val blurLine = if (glassBlur > 0f) Stroke(1.15f*glassBlur) else null
    private val chroma = if (solid) null else ThumbCaustics(u,12f*u*heightScale)
    private val halo = Stroke(6.3f*u)
    private val near = Stroke(3.9f*u)
    private val contact = Stroke(1.85f*u)
    private val fine = Stroke(.72f*u)
    private val thick = Stroke(1.25f*u, cap=StrokeCap.Round)
    private val beam = Stroke(.85f*u, cap=StrokeCap.Round)
    private val focus = Stroke(1.6f*u)
    private val nominal = 24f*u*heightScale
    private val glass = Brush.verticalGradient(
        0f to white.copy(.72f), .18f to white.copy(.28f), .42f to white.copy(.055f),
        .64f to white.copy(.022f), .87f to shade.copy(.042f), 1f to white.copy(.36f),
        startY = 0f, endY = nominal
    )
    private val polish = Brush.linearGradient(
        0f to white, .26f to white.copy(.90f), .52f to white.copy(.18f),
        .75f to white.copy(.71f), 1f to white,
        start=Offset(0f,0f), end=Offset(nominal*1.25f,nominal)
    )
    private val caustic = Brush.verticalGradient(
        0f to white.copy(.50f), .29f to white.copy(.18f), .55f to white.copy(.04f),
        .91f to white.copy(.48f), 1f to white.copy(.68f), startY=0f, endY=nominal
    )

    // Project an actual portion of the rail through the thumb. The point
    // marking the selected value stays at the physical thumb center in RTL too.
    private fun DrawScope.through(
        from: Float, to: Float, refraction: Float, w: Float, h: Float,
        lift: Float, flow: Float, amount: Float, ink: Color
    ) {
        val x0 = from.coerceIn(-w,w)
        val x1 = to.coerceIn(-w,w)
        if (x1 <= x0) return
        val base = rail*.5f
        val span = x1-x0
        projection.reset()
        // Twelve samples cover at most 60 dp. The source has no texture
        // detail other than its two boundaries, so only those rays are needed.
        for (i in 0..12) {
            val x = x0 + span * (i / 12f)
            val ray = railProjection(x/w,lift,base,refraction,flow)
            val y = h + ray.x - ray.y
            if (i==0) projection.moveTo(w+x,y) else projection.lineTo(w+x,y)
        }
        val last = railProjection(x1/w,lift,base,refraction,flow)
        val first = railProjection(x0/w,lift,base,refraction,flow)
        if (to < w) {
            val cap = last.y*1.333333f
            projection.cubicTo(w+x1+cap,h+last.x-last.y,w+x1+cap,h+last.x+last.y,w+x1,h+last.x+last.y)
        }
        for (i in 12 downTo 0) {
            val x = x0 + span * (i / 12f)
            val ray = railProjection(x/w,lift,base,refraction,flow)
            projection.lineTo(w+x,h+ray.x+ray.y)
        }
        if (from > -w) {
            val cap = first.y*1.333333f
            projection.cubicTo(w+x0-cap,h+first.x+first.y,w+x0-cap,h+first.x-first.y,w+x0,h+first.x-first.y)
        }
        projection.close()
        val feather = glassBlur/(glassBlur + 1.2f*u)
        if (shoulder != null && blurLine != null) {
            drawPath(projection,ink,amount*.19f*feather,shoulder)
            drawPath(projection,ink,amount*.32f*feather,blurLine)
        }
        drawPath(projection,ink,amount*(1f-.56f*feather))
    }

    fun paint(
        scope: DrawScope, track: SliderTrack, position: Float, morph: SliderMorph, focused: Boolean,
        style: GlassControlStyle, bend: Float, refraction: Float, prism: Float, tint: Float
    ) = with(scope) {
        val baseBlur = if (solid) 0f else localDiffusion(style.trackBlur,1f,u)
        if (size.width < 2f*u || size.height < 2f*u) return@with
        val x = track.x(position)
        val press = morph.lift
        val load = press.coerceIn(0f,1f)
        val drift = morph.direction
        val speed = morph.travel
        val response = style.gain
        val flow = (drift*bend*response).coerceIn(-1f,1f)
        val room = minOf(x,size.width-x)/u
        val half = sliderFace(load,speed*bend,style.widthScale,style.heightScale,response,room)
        val w = minOf(half.width*u, x, size.width-x)
        val h = minOf((half.height + (press-load)*2f*response)*u, size.height*.41f)
        if (w < .25f*u || h < .25f*u) return@with
        val lift = ((2.28f*press + .84f*speed*bend) * response * u)
            .coerceIn(-.6f*u,(size.height*.5f-h).coerceAtLeast(0f))
        val drag = (flow*2.25f*u).coerceIn(minOf(0f,x+w-size.width),maxOf(0f,x-w))
        val left = x-w-drag
        val top = center.y-h-lift
        val y = h+lift
        val start = Offset(track.start-left,y)
        val end = Offset(track.end-left,y)
        val point = Offset(w+drag,y)
        val span = w*2f
        val depth = h*2f
        rim.sliderOutline(span,depth,flow)
        translate(left,top) {
            // Draw the outside and inside independently. A clear cap doesn't
            // leave a straight ghost line behind the refracted image.
            clipPath(rim, ClipOp.Difference) {
                softRail(empty,start,end,rail,alpha,baseBlur)
                if (position>0f) softRail(active,start,point,rail,alpha,baseBlur)
                translate(top=1.65f*u+lift*.6f) {
                    drawPath(rim,shade,.025f*alpha,halo)
                    drawPath(rim,shade,.037f*alpha,near)
                    drawPath(rim,shade,.065f*alpha,contact)
                    drawPath(rim,shade,.07f*alpha)
                }
                drawPath(rim,shade,(if (dark) .46f else .15f)*alpha,contact)
            }
            if (solid) {
                drawPath(rim,if (dark) Color(0xFF747474) else white)
                drawPath(rim,pearl,.22f*alpha,fine)
            } else {
                clipPath(rim) {
                    val substrate = if (dark) Color(0xFF686976) else white
                    drawPath(rim,substrate,(.12f+.18f*tint)*alpha)
                    val transmission = (.64f + .21f*load + .085f*speed - .15f*tint) * alpha
                    val startX = start.x-w
                    val endX = end.x-w
                    through(minOf(startX,endX),maxOf(startX,endX),refraction,
                        w,h,lift,flow,transmission,empty)
                    if (position > 0f) through(minOf(startX,drag),maxOf(startX,drag),refraction,
                        w,h,lift,flow,transmission,active)
                    drawPath(rim,glass,(if (dark) .58f else .9f)*alpha)
                    drawPath(rim,caustic,.62f*alpha,near)
                    drawPath(rim,shade,.14f*alpha,contact)
                    // A narrow moving crescent follows the upper dome. There
                    // is no rectangular reflection or hard outline in the core.
                    val glint = w - flow*minOf(3.2f*u,w*.18f)
                    val reach = .62f*w
                    val lip = maxOf(h*.14f, h*.22f*abs(flow))
                    shine.reset()
                    shine.moveTo(glint-reach,lip+h*.29f)
                    shine.cubicTo(glint-.40f*w,lip-.025f*h,glint+.26f*w,lip-.06f*h,glint+reach*.92f,lip+h*.12f)
                    if (!dark) translate(top=.42f*u) { drawPath(shine,shade,.064f*alpha,thick) }
                    drawPath(shine,white,(if(dark) .55f else .99f)*alpha,thick)
                    shine.reset()
                    shine.moveTo(w-.30f*w,depth-.17f*h)
                    shine.cubicTo(w-.04f*w,depth-.09f*h,w+.50f*w,depth-.08f*h,w+.74f*w,depth-.44f*h)
                    drawPath(shine,white,.82f*alpha,beam)
                }
                drawPath(rim,polish,(if(dark) .72f else .99f)*alpha,fine)
                if (chroma!=null) chroma.paint(this,rim,span,depth,drift*prism)
            }
            if (focused) {
                val pad = 2.5f*u
                drawRoundRect(pearl,Offset(-pad,-pad),Size(span+2*pad,depth+2*pad),CornerRadius(h+pad),style=focus)
            }
        }
    }
}

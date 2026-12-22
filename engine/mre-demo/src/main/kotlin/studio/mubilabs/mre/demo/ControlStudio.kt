package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.mubilabs.mre.*
import kotlin.math.*

private val lightNames = listOf("Dawn", "Day", "Dusk")

// Draw immutable artwork only when the time, ridge count or grid changes.
// Zoom is a UV crop. Moving the slider never rebuilds the bitmap.
private fun landscape(time: Int, layers: Int, grid: Boolean): Bitmap {
    val art = Bitmap.createBitmap(960, 660, Bitmap.Config.ARGB_8888)
    val c = Canvas(art)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val sky = when (time) {
        0 -> intArrayOf(0xff709ce5.toInt(), 0xfff6b3a5.toInt(), 0xffffe5a4.toInt())
        1 -> intArrayOf(0xff3097f6.toInt(), 0xff9fe3ff.toInt(), 0xffe6f5ff.toInt())
        else -> intArrayOf(0xff15205a.toInt(), 0xff804d9c.toInt(), 0xffff9987.toInt())
    }
    val water = when (time) {
        0 -> 0xff353972.toInt()
        1 -> 0xff075994.toInt()
        else -> 0xff171942.toInt()
    }
    val horizon = 474f
    p.shader = LinearGradient(0f, 0f, 0f, horizon, sky, floatArrayOf(0f,.66f,1f), Shader.TileMode.CLAMP)
    c.drawPaint(p)
    val x = if (time == 2) 338f else 625f
    val y = if (time == 1) 251f else 307f
    p.shader = RadialGradient(x,y,230f,0xc0ffefb7.toInt(),0x00fff5ca, Shader.TileMode.CLAMP)
    c.drawCircle(x,y,230f,p)
    p.shader = null
    p.color = 0xfffffae1.toInt()
    c.drawCircle(x,y,if (time==1) 37f else 56f,p)
    if (time == 2) {
        for (i in 1..56) {
            p.alpha = 90 + i % 5 * 30
            c.drawCircle((i*4793%960).toFloat(), (i*i*31%258).toFloat(), 1f + i%3*.55f, p)
        }
    }
    p.color = 0xa0223356.toInt()
    p.style = Paint.Style.STROKE
    p.strokeWidth = 2.8f
    p.strokeCap = Paint.Cap.ROUND
    val path = Path()
    for (i in 0..2) {
        val bx = (if(time==2) 578f else 264f) + 38f*i
        val by = 260f - i*14f + if (i == 2) 34f else 0f
        path.reset()
        path.moveTo(bx-11,by-4)
        path.quadTo(bx-3,by-6,bx,by+2)
        path.quadTo(bx+5,by-5,bx+12,by-3)
        c.drawPath(path,p)
    }
    p.style = Paint.Style.FILL
    val far = if (time == 1) 0xff72bbce.toInt() else if(time==2) 0xff93527a.toInt() else 0xffc88c9d.toInt()
    val near = if (time==1) 0xff053e57.toInt() else if(time==2) 0xff101337.toInt() else 0xff23285a.toInt()
    for (i in 0 until layers) {
        val t = if (layers == 1) .5f else i.toFloat() / (layers-1)
        val base = 326f + t*140f
        p.color = android.graphics.Color.argb(255,
            ((far shr 16 and 255)*(1-t) + (near shr 16 and 255)*t).roundToInt(),
            ((far shr 8 and 255)*(1-t) + (near shr 8 and 255)*t).roundToInt(),
            ((far and 255)*(1-t) + (near and 255)*t).roundToInt())
        path.reset()
        path.moveTo(0f,horizon)
        for (u in 0..960 step 3) {
            val z = u + i*169.0
            val ridge = 41*sin(z*.011) + 19*cos(z*.023) + 7*sin(z*.046) +
                3*cos(z*.151) + 1.8*sin(z*.329)
            val flank = abs(u-480)/480f
            path.lineTo(u.toFloat(), min(horizon,base + (ridge*(.95-.5*t)).toFloat() -
                flank*flank*(54f + 85f*t)))
        }
        path.lineTo(960f,horizon)
        path.close()
        c.drawPath(path,p)
    }
    p.shader = LinearGradient(0f,horizon,0f,660f,sky[2],water,Shader.TileMode.CLAMP)
    c.drawRect(0f,horizon,960f,660f,p)
    p.shader = null
    p.strokeWidth = 2.4f
    for (i in 0..108) {
        val yy = horizon + 2 + (i * 17 % 183)
        val xx = (i * 277 % 969).toFloat()
        p.color = 0x44ffffff
        c.drawLine(xx,yy,xx+13+i%32,yy,p)
        if (i%3 == 0) {
            p.color = 0x99fff5cb.toInt()
            val ripple = x + 34f*sin(i.toFloat())
            c.drawLine(ripple-21,yy,ripple+29,yy,p)
        }
    }
    // Near shore silhouettes frame the water.
    for (side in 0..1) {
        c.save()
        if (side == 1) c.scale(-1f,1f,480f,330f)
        val shore = if (side == 0) 393f else 251f
        p.color = near
        path.reset()
        path.moveTo(0f,395f)
        path.lineTo(shore,501f)
        path.lineTo(0f,550f)
        path.close()
        c.drawPath(path,p)
        for (i in 0..37) {
            val xx = shore * i / 39f
            val base = 404f + 104f*xx/shore
            val height = (95f + (i*47%54)) * (1f-xx/shore)
            path.reset()
            path.moveTo(xx,base-height)
            path.lineTo(xx-.12f*height,base)
            path.lineTo(xx+.12f*height,base)
            path.close()
            c.drawPath(path,p)
        }
        c.restore()
    }
    if (grid) {
        p.color = 0x80ffffff.toInt()
        p.strokeWidth = 2f
        for (i in 0..960 step 60) c.drawLine(i.toFloat(),0f,i.toFloat(),660f,p)
        for (i in 0..660 step 60) c.drawLine(0f,i.toFloat(),960f,i.toFloat(),p)
    }
    art.setHasAlpha(false)
    return art
}

@Composable
internal fun ControlStudio(time: Int, setTime: (Int) -> Unit, zoom: Float, setZoom: (Float) -> Unit,
    layers: Int, setLayers: (Int) -> Unit, grid: Boolean, setGrid: (Boolean) -> Unit,
    dark: Boolean, reduced: Boolean, vulkan: Boolean) {
    val artwork = remember(time,layers,grid) { landscape(time,layers,grid) }
    val ruler = remember(dark) { scaleArt(dark) }
    val ink = if (dark) Color(0xFFF4F7FF) else Color(0xFF101A30)
    val line = if (dark) Color(0xFF323F56) else Color(0xFFE0E8F2)
    val surface = if (dark) Color(0xFF171F30) else Color.White
    val accent = if (dark) Color(0xFF91CAFF) else Color(0xFF095DD2)
    val shape = RoundedCornerShape(26.dp)
    val inset = .16f * zoom
    MreBackdrop(artwork, Modifier.fillMaxWidth().aspectRatio(1.49f).clip(shape),
        Rect(inset,inset,1f-inset,1f-inset)) {
        MreSegmentedControl(lightNames,time,setTime,Modifier.padding(horizontal=12.dp,vertical=3.dp),
            dark=dark, reducedMotion=reduced, preferVulkan=vulkan)
    }
    Spacer(Modifier.height(12.dp))
    Column(Modifier.fillMaxWidth().background(surface,shape).border(1.dp,line,shape)
        .padding(horizontal=14.dp, vertical=10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start=6.dp,end=6.dp,top=6.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Label("Zoom",ink,16,FontWeight.SemiBold,Modifier.weight(1f))
            Label("${(100f/(1f-2f*inset)).roundToInt()}%",accent,15,FontWeight.SemiBold)
        }
        MreBackdrop(ruler, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
            MreSlider(zoom,setZoom,"Scene zoom",steps=9, dark=dark,
                reducedMotion=reduced,preferVulkan=vulkan)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        Row(Modifier.fillMaxWidth().padding(start=6.dp),verticalAlignment=Alignment.CenterVertically) {
            Label("Ridges",ink,16,FontWeight.SemiBold,Modifier.weight(1f))
            MreStepper(layers,setLayers,"Ridges",range=1..7, dark=dark,
                reducedMotion=reduced, preferVulkan=vulkan)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        MreSwitch(grid,setGrid,"Guide grid",Modifier.fillMaxWidth().padding(start=6.dp),
            dark=dark,reducedMotion=reduced,preferVulkan=vulkan) {
            Label(it,ink,16,FontWeight.SemiBold)
        }
    }
}

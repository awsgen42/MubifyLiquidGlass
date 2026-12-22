package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Three original panoramas. Fine contour lines crossing the controls make
// both the direction of the bend and the amount of magnification visible.
internal val titles = listOf("Blue hour", "Sunward", "Afterglow")

internal fun panorama(index: Int): Bitmap {
    val image = Bitmap.createBitmap(1080, 720, Bitmap.Config.ARGB_8888)
    val c = Canvas(image)
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    val path = Path()
    val random = Random(702 + index)
    val sky = when (index) {
        0 -> intArrayOf(0xFF124998.toInt(),0xFF5EBFEE.toInt(),0xFFDCFFFA.toInt())
        1 -> intArrayOf(0xFF743D57.toInt(),0xFFE57859.toInt(),0xFFFFDF99.toInt())
        else -> intArrayOf(0xFF181842.toInt(),0xFF653EAC.toInt(),0xFFF9A8CC.toInt())
    }
    val colors = when (index) {
        0 -> intArrayOf(0xFFB0F9F8.toInt(),0xFF2ECDE6.toInt(),0xFF0789D9.toInt(),
            0xFF164BBB.toInt(),0xFF092E84.toInt(),0xFF0A294C.toInt())
        1 -> intArrayOf(0xFFFFE8AF.toInt(),0xFFFFB86D.toInt(),0xFFF67744.toInt(),
            0xFFCA432A.toInt(),0xFF882644.toInt(),0xFF391937.toInt())
        else -> intArrayOf(0xFFFFC5E3.toInt(),0xFFC184EF.toInt(),0xFF8461DC.toInt(),
            0xFF443AC1.toInt(),0xFF1F266A.toInt(),0xFF0B123A.toInt())
    }
    p.shader = LinearGradient(380f,0f,480f,430f,sky,null,Shader.TileMode.CLAMP)
    c.drawPaint(p)
    p.shader=null
    val sunX = 750f - index*44
    val sunY = 208f + index*12
    p.shader = RadialGradient(sunX,sunY,300f,0xAAFFF7BE.toInt(),0x00FFEEA3,Shader.TileMode.CLAMP)
    c.drawPaint(p)
    p.shader = null
    if (index==2) {
        repeat(135) {
            p.color=0xFFFFFFFF.toInt()
            p.alpha=random.nextInt(80,222)
            c.drawCircle(random.nextFloat()*1080,random.nextFloat()*290,random.nextFloat()*1.7f+.45f,p)
        }
    }
    p.color=if(index==0) 0xE6F1FFFF.toInt() else 0xFFFFF1CA.toInt()
    c.drawCircle(sunX,sunY,if (index==1) 93f else 69f,p)
    if (index!=2) {
        p.color=0x93203560.toInt()
        repeat(5) {
            val x=395f+it*43f
            val y=236f-it*8f+sin(1.5f*it)*19
            val r=7f + random.nextFloat()*8
            path.rewind()
            path.moveTo(x-r,y-.5f*r)
            path.quadTo(x-.6f*r,y-.65f*r,x,y)
            path.quadTo(x+.55f*r,y-.65f*r,x+r,y-.5f*r)
            path.quadTo(x+.5f*r,y-.4f*r,x,y+.23f*r)
            path.quadTo(x-.5f*r,y-.4f*r,x-r,y-.5f*r)
            c.drawPath(path,p)
        }
    }
    fun ridge(n:Int, shift:Float) {
        val edge = 302f + n*70f + shift
        path.rewind()
        val a = cos(.97f*n + index*2f)
        val b = sin(1.46f*n + index)
        val h = 65f + n*12f
        val sign = if (index==1) -1 else 1
        path.moveTo(-10f,edge-a*h)
        path.cubicTo(334f,edge+sign*h*(1.6f+b),540f,edge-sign*h*(1.8f+a),
            1090f,edge+(b-.18f)*h)
    }
    repeat(5) { n ->
        val start=186f+n*75f
        p.style=Paint.Style.FILL
        p.alpha=255
        p.shader=LinearGradient(560f,start,482f,start+285f,colors[n],colors[n+1],Shader.TileMode.CLAMP)
        ridge(n,0f)
        path.lineTo(1090f,730f)
        path.lineTo(-10f,730f)
        path.close()
        c.drawPath(path,p)
        p.shader=null
        p.style=Paint.Style.STROKE
        for (i in 0..25) {
            val t=i/25f
            p.strokeWidth=if(i==0) 2.1f else if(i%5==0) 1.55f else 1.05f
            p.color=0xFFFFFFFF.toInt()
            p.alpha=if(i==0) 155 else (97*(1f-t)).toInt()
            ridge(n, 255f*t*(.48f+.52f*t))
            c.drawPath(path,p)
        }
    }
    image.setHasAlpha(false)
    return image
}

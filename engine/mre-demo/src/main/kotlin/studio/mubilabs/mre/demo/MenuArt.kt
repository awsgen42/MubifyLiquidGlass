package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.random.Random

/** Immutable optical source. The mountain silhouette is also drawn upside down in the lake. */
internal fun menuArt(time: Int): Bitmap {
    val image = Bitmap.createBitmap(900, 1020, Bitmap.Config.ARGB_8888)
    val c = Canvas(image)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val path = Path()
    val tile = Shader.TileMode.CLAMP
    val random = Random(38)
    fun tone(dawn: Int, day: Int, dusk: Int) =
        (when (time) { 1 -> day; 2 -> dusk; else -> dawn }) or Color.BLACK
    val zenith = tone(0x3967B4, 0x1469CA, 0x161B53)
    val haze = tone(0xF2A298, 0x7FD8FA, 0x9864B3)
    val light = tone(0xFFE8AB, 0xFFFCD8, 0xFF9869)
    val far = tone(0xB07491, 0x629DBD, 0x644883)
    val shadow = tone(0x405687, 0x31679A, 0x323060)
    val rock = tone(0x2E396A, 0x234C7A, 0x231C4D)
    val fir = tone(0x142949, 0x073E50, 0x121631)
    val snow = tone(0xFFF4DF, 0xFFFEF9, 0xFFB99E)
    val ice = tone(0xC695AB, 0x93C2E5, 0x9168A0)
    val lake = tone(0x4775AC, 0x069EAF, 0x48417F)
    val sunY = when (time) { 1 -> 236f; 2 -> 410f; else -> 359f }
    val sunX = if (time == 1) 579f else 623f
    val horizon = 617f

    fun solid(color: Int, opacity: Int = 255) {
        p.shader = null
        p.color = color
        p.alpha = opacity
    }
    fun polygon(color: Int, vararg xy: Int) {
        solid(color)
        path.rewind()
        path.moveTo(xy[0].toFloat(), xy[1].toFloat())
        for (i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(), xy[i+1].toFloat())
        path.close()
        c.drawPath(path,p)
    }

    p.shader = LinearGradient(0f,0f,0f,563f,
        intArrayOf(zenith,haze,light), floatArrayOf(0f,.60f,1f),tile)
    c.drawPaint(p)
    if (time == 2) {
        repeat(86) {
            solid(Color.WHITE,random.nextInt(72,213))
            c.drawCircle(random.nextFloat()*900f,random.nextFloat()*290f,
                random.nextFloat()*1.4f+.55f,p)
        }
    }
    solid(light)
    p.shader = RadialGradient(sunX,sunY,332f,
        intArrayOf(light, (light and 0xffffff) or 0x70000000, light and 0xffffff),
        floatArrayOf(0f,.34f,1f),tile)
    c.drawCircle(sunX,sunY,332f,p)
    for (i in 1..3) {
        solid(snow,26)
        c.drawCircle(sunX,sunY,57f+i*24f,p)
    }
    solid(0xFFFFFFF8.toInt())
    c.drawCircle(sunX,sunY,if (time==1) 48f else 61f,p)

    // Thin lenticular clouds, with a warm highlight on the lower edge.
    fun cloud(x: Float, y: Float, w: Float, h: Float) {
        path.rewind()
        path.moveTo(x,y)
        path.cubicTo(x+w*.31f,y-h*.1f,x+w*.40f,y-h*1.8f,x+w*.65f,y-h*.58f)
        path.quadTo(x+w*.76f,y-h*.60f,x+w,y)
        path.close()
        solid(snow,if(time==1) 149 else 82)
        c.drawPath(path,p)
        solid(light,144)
        c.drawOval(x-.03f*w,y-1f,x+1.1f*w,y+2f,p)
    }
    cloud(-73f,240f,322f,18f)
    cloud(46f,219f,105f,9f)
    cloud(675f,302f,286f,26f)
    cloud(587f,320f,212f,6f)
    cloud(344f,375f,215f,11f)

    fun peaks() {
        polygon(far, 0,475, 140,412, 251,483, 372,410, 418,424, 497,391, 565,462,
            599,443, 673,484, 810,358, 900,387, 900,618, 0,618)
        polygon(shadow, 0,344, 103,425, 171,358, 213,340, 285,260, 312,295,
            339,310, 407,412, 444,439, 469,429, 561,524, 665,563, 751,618, 0,618)
        polygon(rock, 0,362, 124,444, 243,349, 285,260, 271,349, 313,423,
            304,453, 388,535, 524,617, 0,617)
        polygon(ice, 103,425, 171,358, 213,340, 285,260, 240,355, 217,370,
            199,402, 202,372, 172,395, 169,384)
        polygon(snow, 134,396, 179,355, 214,337, 285,260, 259,307, 222,364,
            224,344, 178,380, 185,363)
        polygon(ice, 285,260, 312,295, 339,310, 407,412, 444,439, 381,411,
            314,351, 333,397, 282,351)
        polygon(snow, 285,260, 312,295, 339,310, 385,379, 339,328, 344,354,
            300,306, 302,324, 279,302)
        polygon(shadow, 900,340, 818,397, 787,405, 711,489, 686,491, 621,541,
            545,573, 463,618, 900,618)
        polygon(ice, 900,340, 818,397, 787,405, 711,489, 789,432, 778,462,
            846,409, 862,413)
        polygon(snow, 900,340, 818,397, 787,405, 752,444, 795,417, 789,433,
            830,400, 849,399)
        polygon(rock, 900,361, 845,439, 814,459, 769,547, 677,582, 566,618, 900,618)
        solid(haze,157)
        p.shader = LinearGradient(0f,425f,0f,horizon,haze and 0xffffff,haze,tile)
        c.drawRect(0f,425f,900f,horizon,p)
        polygon(shadow, 0,431, 113,459, 199,511, 297,535, 402,583, 530,618, 0,618)
        polygon(rock, 900,465, 762,513, 682,564, 592,578, 477,618, 900,618)
    }
    peaks()
    c.save()
    c.clipRect(0f,horizon,900f,1020f)
    c.scale(1f,-.78f,450f,horizon)
    peaks()
    c.restore()
    solid(lake)
    p.shader = LinearGradient(0f,horizon,0f,1010f,
        intArrayOf((light and 0xffffff) or 0x66000000, (lake and 0xffffff) or 0x77000000, fir),
        floatArrayOf(0f,.44f,1f),tile)
    c.drawRect(0f,horizon,900f,1020f,p)
    repeat(246) {
        val v = random.nextFloat()
        val y = horizon + v*360f
        val x = random.nextFloat()*900f
        solid(if(it%3==0) snow else rock, random.nextInt(21,78))
        c.drawOval(x-40f,y,x+random.nextFloat()*108f,y+1.7f+v*2f,p)
    }
    repeat(85) {
        val v = random.nextFloat()
        val y = horizon + v*242f
        val x = sunX-44f+(random.nextFloat()-.5f)*(31f+v*119f)
        val length = random.nextFloat()*(35f+v*50f)
        solid(light,(186-110*v).toInt())
        c.drawOval(x-length,y,x+length,y+1f+v*3.8f,p)
    }
    // Separate banks let the sun reflection remain visible between the pines.
    fun pine(x: Float,y: Float,height: Float) {
        path.rewind()
        path.moveTo(x,y-height)
        for (k in 0..1) {
            val side = if (k==0) 1f else -1f
            for (j in 1..5) {
                val tier = if (side>0) j else 6-j
                val w = side*(.038f+tier*.021f)*height
                val v = y-height*(.89f-tier*.16f)
                if (side<0) path.lineTo(x+w*.42f,v-height*.031f)
                path.lineTo(x+w,v)
                if (side>0) path.lineTo(x+w*.42f,v-height*.031f)
            }
            if (side>0) path.lineTo(x,y+height*.10f)
        }
        path.close()
        c.drawPath(path,p)
    }
    for (side in 0..1) {
        c.save()
        if(side==1) c.scale(-1f,1f,450f,510f)
        solid(fir)
        val reach = if (side==0) 405f else 244f
        for (i in 0..95) {
            val t = i/96f
            val y = 540f + t*96f
            c.drawRect(t*reach,y-4f,t*reach+6f,640f,p)
            pine(t*reach,y, (1f-t)*(13f+random.nextFloat()*97f)+4f)
        }
        c.drawOval(-reach,629f,reach+25f,649f,p)
        val foreground = tone(0x0D203B,0x092F3E,0x0D1024)
        polygon(foreground,0,722, 94,766, 141,802, 213,834, 237,871, 374,944, 423,1020, 0,1020)
        solid(foreground)
        for (i in 0..30) {
            val t = i/30f
            pine(t*305f, 748f+181f*t, (1f-t)*(63f+random.nextFloat()*130f))
        }
        c.restore()
    }
    solid(Color.BLACK)
    p.shader = LinearGradient(0f,737f,0f,1020f,0x000C1427,0xEF071023.toInt(),tile)
    c.drawRect(0f,737f,900f,1020f,p)
    image.setHasAlpha(false)
    return image
}

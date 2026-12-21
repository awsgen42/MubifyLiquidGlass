package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.sin
import kotlin.random.Random

/** A single opaque scroll surface. All details, including the print and the
 * contour lines, are part of the image sampled by both optical controls. */
internal fun journal(night: Boolean): Bitmap {
    val page = Bitmap.createBitmap(840, 2040, Bitmap.Config.ARGB_8888)
    FieldNotes(Canvas(page), night).draw()
    page.setHasAlpha(false)
    return page
}

private class FieldNotes(val c: Canvas, val night: Boolean) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val path = Path()
    private val random = Random(403)
    private val paper = if (night) 0x0E192A else 0xF8F8F4
    private val ink = if (night) 0xF1F6FF else 0x132947
    private val secondary = if (night) 0xACC2DD else 0x4C6782
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val body = Typeface.create("sans-serif", Typeface.NORMAL)

    private fun paint(rgb: Int, alpha: Int = 255, width: Float = 0f): Paint {
        p.shader = null
        p.color = (alpha shl 24) or rgb
        p.style = if (width > 0f) Paint.Style.STROKE else Paint.Style.FILL
        p.strokeWidth = width
        return p
    }

    private fun gradient(y: Int, bottom: Int, vararg colors: Int): Paint {
        paint(0).shader = LinearGradient(0f, y.toFloat(), 0f, bottom.toFloat(),
            IntArray(colors.size) { colors[it] or Color.BLACK }, null, Shader.TileMode.CLAMP)
        return p
    }

    private fun label(text: String, x: Int, y: Int, size: Int, color: Int, strong: Boolean = false) {
        paint(color)
        p.textSize = size.toFloat()
        p.typeface = if (strong) bold else body
        p.letterSpacing = if (size <= 24) .11f else if (strong) -.035f else 0f
        c.drawText(text, x.toFloat(), y.toFloat(), p)
    }

    private fun polygon(color: Int, vararg points: Int) {
        path.rewind()
        path.moveTo(points[0].toFloat(), points[1].toFloat())
        for (i in 2 until points.size step 2) path.lineTo(points[i].toFloat(), points[i+1].toFloat())
        path.close()
        c.drawPath(path, paint(color))
    }

    fun draw() {
        c.drawColor(paper or Color.BLACK)
        sunrise()
        label("01    /    FIRST LIGHT", 94, 81, 23, if (night) 0xFFFFFF else 0x153556, true)
        label("FIELD NOTES", 94, 749, 23, secondary, true)
        label("The valley wakes", 94, 820, 61, ink, true)
        label("A ribbon of mist follows the water.", 94, 873, 34, secondary)
        dunes()
        label("02    /    WIND STUDIES", 94, 1340, 23, secondary, true)
        label("Sand in motion", 94, 1408, 56, ink, true)
        alpine()
    }

    private fun sunrise() {
        c.save()
        c.clipRect(0, 0, 840, 690)
        c.drawPaint(gradient(0, 355, 0x76C6F3, 0xF5CBE2, 0xFFDBAE))
        p.shader = RadialGradient(595f, 192f, 266f, 0xD5FFEFAD.toInt(), 0x00FFECC2, Shader.TileMode.CLAMP)
        c.drawPaint(p)
        c.drawCircle(595f, 192f, 84f, paint(0xFFF7D7))
        repeat(9) { i ->
            val y = 112f + i*14f
            path.rewind()
            path.moveTo(0f, y)
            path.cubicTo(216f, y-77f, 428f, y+112f-i*9f, 860f, y-32f)
            c.drawPath(path, paint(0xFFFFFF, 126, if (i == 4) 3.3f else 1.6f))
        }
        // Fading ridgelines and fog, then a river valley in the foreground.
        repeat(4) { i ->
            val base = 278f + 62f*i
            val shade = intArrayOf(0x829ED6, 0x508AC9, 0x187EB1, 0x0E568C)[i]
            path.rewind()
            path.moveTo(-10f, 570f)
            for (x in -10..860 step 10) {
                val t = x*.011f + i*1.9f
                val y = base + 48f*sin(t) + 16f*sin(t*2.63f) + random.nextFloat()*7f
                path.lineTo(x.toFloat(), y)
            }
            path.lineTo(860f, 600f)
            path.close()
            c.drawPath(path, gradient(base.toInt()-52, base.toInt()+97, shade, 0xABEAF0))
        }
        c.drawRect(0f, 499f, 840f, 690f, gradient(499, 690, 0xA5EFEC, 0x36BAD0, 0x107AC0))
        repeat(90) {
            val y = 501 + random.nextFloat()*188f
            val x = 593f + (random.nextFloat()-.5f)*(y-340f)
            c.drawLine(x,y,x+random.nextFloat()*94f,y,paint(0xFFEBC2, 165, 2f))
        }
        for (i in 0..16) {
            val t = i/16f
            path.rewind()
            path.moveTo(0f, 341f + 260f*t)
            path.cubicTo(188f, 395f + 205f*t, 366f, 707f - 88f*t, 840f, 390f + 248f*t)
            if (i == 0) {
                path.lineTo(840f,700f)
                path.lineTo(0f,700f)
                path.close()
                c.drawPath(path,gradient(339,694,0x42CED0,0x158CB8,0x16427A))
                continue
            }
            c.drawPath(path, paint(0xF1FFFF, if (i % 4 == 0) 205 else 125, if (i % 4 == 0) 3f else 1.7f))
        }
        if (night) c.drawColor(0x60091942)
        c.restore()
    }

    private fun dunes() {
        c.save()
        path.rewind()
        path.addRoundRect(RectF(36f,922f,804f,1288f),40f,40f,Path.Direction.CW)
        c.clipPath(path)
        c.drawPaint(gradient(922, 1150, 0xFFAE7C, 0xFFE4A2))
        c.drawCircle(220f, 1049f, 71f, paint(0xFFF1BE))
        for (layer in 0..2) {
            val y = 1079f + 83f*layer
            if (layer > 0) c.scale(-1f,1f,420f,0f)
            val shadow = intArrayOf(0xDB6344, 0xBB4236, 0x78253D)[layer]
            path.rewind()
            path.moveTo(0f, y)
            path.cubicTo(253f,y+72f,509f,y-157f,660f,y-74f)
            path.quadTo(783f,y-29f,840f,y-35f)
            path.lineTo(840f,1310f)
            path.lineTo(0f,1310f)
            path.close()
            c.drawPath(path,gradient(y.toInt()-90,y.toInt()+95,0xFFC572,0xFC7B41,shadow))
            path.rewind()
            path.moveTo(660f, y-74f)
            path.cubicTo(442f,y-119f,602f,y+58f,126f,y+79f)
            path.lineTo(840f,1320f)
            path.lineTo(840f,y-35f)
            path.quadTo(783f,y-29f,660f,y-74f)
            c.drawPath(path,gradient(y.toInt()-75,y.toInt()+110,shadow,0x6B233F))
            repeat(8) { i ->
                path.rewind()
                path.moveTo(0f,y+21f+i*9f)
                path.cubicTo(264f,y+73f+i*12f,524f,y-148f,660f,y-74f)
                c.drawPath(path,paint(0xFFE2A9,120,1.8f))
            }
        }
        if (night) c.drawColor(0x433C0C20)
        c.restore()
    }

    private fun alpine() {
        c.save()
        c.clipRect(0,1454,840,2040)
        c.drawPaint(gradient(1454,1930,0x132950,0x4677CB,0x94F2EF))
        repeat(105) {
            c.drawCircle(random.nextFloat()*840f,1454+random.nextFloat()*320f,
                1f+random.nextFloat()*1.65f,paint(0xDDFFFF,180))
        }
        c.drawCircle(166f, 1607f, 47f, paint(0xEEFFFF))
        polygon(0x81AEEA,0,1775,138,1658,286,1755,414,1614,701,1814,840,1618,840,2040,0,2040)
        polygon(0xC8EFF9,123,1855,307,1678,353,1702,556,1515,647,1636,681,1644,840,1835,840,2040,0,2040)
        polygon(0xFFFFFE,306,1745,556,1515,489,1661,460,1648,379,1740,418,1675)
        polygon(0x315FAD,556,1515,647,1636,681,1644,840,1835,840,2040,467,1850,581,1703,535,1641)
        polygon(0x163F80,556,1515,593,1664,663,1728,629,1660,734,1792,601,1717,535,1641)
        polygon(0x397AC4,0,1780,189,1687,235,1706,307,1632,347,1698,550,1920,0,1950)
        polygon(0xF8FCFE,189,1687,235,1706,307,1632,275,1711,282,1696,246,1744)
        polygon(0x112D5F,0,1748,161,1769,381,1811,438,1789,538,1817,840,1725,840,2040,0,2040)
        c.drawRect(0f,1845f,840f,2040f,gradient(1845,2020,0x386FAD,0x0D2144))
        repeat(110) {
            val x = random.nextFloat()*840f
            val y = 1846f + random.nextFloat()*164f
            c.drawLine(x,y,x+random.nextFloat()*172f,y,paint(0x9DDCEE,70,1.7f))
        }
        label("03    /    BLUE HOUR", 94, 1926, 23, 0xBEDDFF, true)
        label("After the last light", 94, 1993, 56, 0xFFFFFF, true)
        c.restore()
    }
}

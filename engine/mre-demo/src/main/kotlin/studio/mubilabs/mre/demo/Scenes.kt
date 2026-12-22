package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.ui.geometry.Rect

// Both renderers and the visible parent read the same bitmap. Zooming around
// the midpoint increases the wave amplitude without rerasterizing the paths.
internal fun waveCrop(value: Float): Rect {
    val inset = .015f + .114f * value
    return Rect(.035f, inset, .965f, 1f - inset)
}

private fun Paint.wash(colors: IntArray, x0: Float, y0: Float, x1: Float, y1: Float) {
    style = Paint.Style.FILL
    shader = LinearGradient(x0, y0, x1, y1, colors, null, Shader.TileMode.CLAMP)
}

internal fun ocean(palette: Int, night: Boolean): Bitmap {
    val art = Bitmap.createBitmap(960, 600, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(art)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val colors = when (palette) {
        0 -> intArrayOf(0xFFACF8EF.toInt(), 0xFF29D6CA.toInt(), 0xFF1073AE.toInt())
        1 -> intArrayOf(0xFFB7F3FF.toInt(), 0xFF5CB9FF.toInt(), 0xFF3854DC.toInt())
        3 -> intArrayOf(0xFFCECAFF.toInt(), 0xFFA99AEC.toInt(), 0xFF503CB4.toInt())
        4 -> intArrayOf(0xFFFFF0BB.toInt(), 0xFFFFB45F.toInt(), 0xFFDA526A.toInt())
        else -> intArrayOf(0xFFFFE5BD.toInt(), 0xFFFF8399.toInt(), 0xFF8641DC.toInt())
    }
    val sky = if (night) intArrayOf(0xFF0C162D.toInt(), 0xFF173555.toInt(), 0xFF273F6C.toInt())
        else intArrayOf(0xFFFBFDFF.toInt(), 0xFFE5F6FF.toInt(), colors[0])
    paint.wash(sky,260f,0f,540f,560f)
    canvas.drawPaint(paint)
    paint.shader = null
    paint.color = if (night) 0x1AEEEEFF else 0x164D7195
    paint.strokeWidth = 1.7f
    for (x in 0..960 step 80) canvas.drawLine(x.toFloat(),0f,x.toFloat(),600f,paint)
    for (y in 0..600 step 80) canvas.drawLine(0f,y.toFloat(),960f,y.toFloat(),paint)
    val path = Path()
    fun crest(t: Float) {
        path.reset()
        path.moveTo(0f, 280f + t*205f)
        path.cubicTo(350f, 50f + 480f*t, 593f, 600f - 106f*t, 960f, 128f + 224f*t)
    }
    fun ribbon(t: Float, opacity: Int) {
        crest(t)
        path.lineTo(960f, 600f)
        path.lineTo(0f, 600f)
        path.close()
        paint.wash(colors, 65f, 237f, 850f, 584f)
        paint.alpha = opacity
        canvas.drawPath(path,paint)
    }
    ribbon(.0f, if (night) 98 else 152)
    ribbon(.63f, 255)
    paint.shader = null
    paint.style = Paint.Style.STROKE
    for (i in 0..19) {
        crest(i / 19f)
        paint.color = if (i % 5 == 0) 0xC0FFFFFF.toInt() else 0x87FFFFFF.toInt()
        paint.strokeWidth = if (i % 5 == 0) 3f else 1.65f
        canvas.drawPath(path, paint)
    }
    if (night) canvas.drawColor(0x57071B34)
    art.setHasAlpha(false)
    return art
}

// The varying height and spacing of each scale mark make it easy to
// distinguish a curved optical projection from a translucent white thumb.
internal fun scaleArt(night: Boolean): Bitmap {
    val bitmap = Bitmap.createBitmap(960,216,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val paper = if (night) 0xFF171F30.toInt() else 0xFFFFFFFF.toInt()
    val middle = if (night) 0xFF203858.toInt() else 0xFFDCF1FF.toInt()
    paint.wash(intArrayOf(paper, middle, paper),0f,0f,0f,216f)
    canvas.drawPaint(paint)
    paint.shader = null
    paint.strokeCap = Paint.Cap.ROUND
    for (i in -25..25) {
        val x = 480f + i*18f
        val big = (i % 5 == 0)
        val h = if (big) 56f else if (i % 2 == 0) 39f else 31f
        paint.strokeWidth = if (big) 3.5f else 2.3f
        paint.color = if (night) (if (big) 0x849BCEFF.toInt() else 0x54ADDCFF)
            else (if (big) 0x71618DC1 else 0x445F92B9)
        canvas.drawLine(x, 108f-h, x, 108f+h, paint)
    }
    bitmap.setHasAlpha(false)
    return bitmap
}

internal fun opticalGrid(night: Boolean, slider: Boolean): Bitmap {
    val height = if (slider) 216 else 600
    val bitmap = Bitmap.createBitmap(960, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val spectrum = if (night) intArrayOf(0xFF164065.toInt(),0xFF135459.toInt(),0xFF492E73.toInt(),0xFF753053.toInt())
        else intArrayOf(0xFF8CB8FF.toInt(),0xFF6FEADB.toInt(),0xFFC4A3FF.toInt(),0xFFFF9AA8.toInt())
    paint.wash(spectrum, 10f, 5f, 950f, height*.85f)
    canvas.drawPaint(paint)
    paint.shader = null
    paint.color = if (night) 0xADFFFFFF.toInt() else 0xECFFFFFF.toInt()
    paint.strokeWidth = 4f
    for (x in 0..960 step 40) canvas.drawLine(x.toFloat(),0f,x.toFloat(),height.toFloat(),paint)
    for (y in (height/2 % 40)..height step 40) canvas.drawLine(0f,y.toFloat(),960f,y.toFloat(),paint)
    if (!slider) {
        val sky = if (night) 0xFF0F1B30.toInt() else 0xFFF2FAFF.toInt()
        paint.wash(intArrayOf(sky,sky and 0x00FFFFFF),0f,45f,0f,220f)
        canvas.drawPaint(paint)
    }
    bitmap.setHasAlpha(false)
    return bitmap
}

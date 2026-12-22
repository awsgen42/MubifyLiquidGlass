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

/** Draw once per lighting change. All the overlay lenses share the same opaque pixels. */
internal fun harborArt(dusk: Boolean): Bitmap {
    val art = Bitmap.createBitmap(816, 1080, Bitmap.Config.ARGB_8888)
    Harbor(Canvas(art), dusk).draw()
    art.setHasAlpha(false)
    return art
}

private class Harbor(val canvas: Canvas, val dusk: Boolean) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Path()
    private val edge = Shader.TileMode.CLAMP
    private val random = Random(94)
    private fun tone(day: Int, night: Int) = Color.BLACK or if (dusk) night else day
    private val pearl = tone(0xFFFBE5, 0xFFF1CE)
    private val amber = tone(0xFFCE77, 0xFF9873)
    private val foam = tone(0xC2F6ED, 0xC6C6FF)
    private val granite = tone(0x485686, 0x42386C)
    private val cliff = tone(0x233765, 0x24204C)
    private val pine = tone(0x112944, 0x110F2E)
    private val deep = tone(0x092142, 0x0F0B2A)

    private fun ink(color: Int, opacity: Int = 255) {
        brush.shader = null
        brush.color = color
        brush.alpha = opacity
    }

    private fun wash(top: Float, bottom: Float, colors: IntArray, stops: FloatArray? = null) {
        ink(Color.WHITE)
        brush.shader = LinearGradient(0f, top, 0f, bottom, colors, stops, edge)
        canvas.drawRect(0f, top, 816f, bottom, brush)
    }

    private fun shape(color: Int, opacity: Int = 255, block: Path.() -> Unit) {
        ink(color, opacity)
        outline.rewind()
        outline.block()
        outline.close()
        canvas.drawPath(outline, brush)
    }

    private fun facet(color: Int, vararg xy: Int) = shape(color) {
        moveTo(xy[0].toFloat(), xy[1].toFloat())
        for (i in 2 until xy.size step 2) lineTo(xy[i].toFloat(), xy[i + 1].toFloat())
    }

    private fun line(color: Int, width: Float, x: Float, y: Float, ex: Float, ey: Float) {
        ink(color)
        brush.strokeWidth = width
        canvas.drawLine(x, y, ex, ey, brush)
    }

    fun draw() {
        sky()
        coast()
        water()
        harbor()
        headlands()
        yacht()
    }

    private fun sky() {
        wash(0f, 531f, intArrayOf(
            tone(0x092659, 0x0C1039), tone(0x2167AC, 0x332E7A),
            tone(0x85C7E3, 0xA056A1), tone(0xFFD8AB, 0xFF8B83), amber
        ), floatArrayOf(0f, .34f, .59f, .84f, 1f))
        if (dusk) {
            val stars = Random(8)
            repeat(110) {
                ink(pearl, stars.nextInt(65, 210))
                canvas.drawCircle(stars.nextFloat() * 816f, stars.nextFloat() * 292f,
                    .5f + stars.nextFloat() * 1.4f, brush)
            }
        }
        val x = 609f
        val y = if (dusk) 348f else 314f
        ink(amber)
        brush.shader = RadialGradient(x, y, 281f, intArrayOf(amber, amber and 0xffffff or
            0x77000000, amber and 0xffffff), floatArrayOf(0f, .4f, 1f), edge)
        canvas.drawCircle(x, y, 281f, brush)
        ink(pearl, 32)
        canvas.drawCircle(x, y, 77f, brush)
        ink(pearl)
        canvas.drawCircle(x, y, 61f, brush)
        fun cloud(left: Float, top: Float, scale: Float) {
            canvas.save()
            canvas.translate(left, top)
            canvas.scale(scale, scale)
            shape(pearl, 123) {
                moveTo(0f, 0f)
                quadTo(52f, -4f, 65f, -13f)
                quadTo(88f, -27f, 115f, -14f)
                quadTo(124f, -22f, 149f, -10f)
                lineTo(228f, -2f)
                lineTo(128f, 2f)
            }
            ink(amber, 150)
            canvas.drawOval(9f, -1f, 250f, 3f, brush)
            canvas.drawOval(107f, 7f, 305f, 9f, brush)
            canvas.restore()
        }
        cloud(-37f, 311f, 1.24f)
        cloud(149f, 295f, .42f)
        cloud(647f, 273f, 1.14f)
        cloud(568f, 373f, .78f)
        cloud(334f, 391f, .6f)
        // A small flock across the clear part of the sky.
        fun gull(x0: Float, y0: Float, s: Float) = shape(cliff) {
            moveTo(x0 - 19*s, y0 - 8*s)
            quadTo(x0 - 5*s, y0 - 6*s, x0, y0)
            quadTo(x0 + 5*s, y0 - 9*s, x0 + 18*s, y0 - 8*s)
            quadTo(x0 + 5*s, y0 - 6*s, x0, y0 + 5*s)
            quadTo(x0 - 8*s, y0 - 4*s, x0 - 19*s, y0 - 8*s)
        }
        gull(375f, 286f, .87f)
        gull(330f, 307f, .61f)
        gull(408f, 267f, .46f)
    }

    private fun coast() {
        facet(tone(0xD2A8AC, 0xB55F8F), 0,374, 110,420, 205,391, 282,423,
            360,411, 410,454, 498,420, 522,440, 543,438, 606,480, 735,391, 816,426,
            816,530, 0,530)
        facet(tone(0x9D91B0, 0x784C8A), 0,386, 178,397, 212,386, 264,425, 289,436,
            331,468, 381,478, 495,530, 0,530)
        facet(tone(0xAD86A3, 0x914875), 816,334, 765,376, 729,382, 660,453,
            602,467, 583,486, 518,502, 474,530, 816,530)
        wash(425f, 530f, intArrayOf(amber and 0xffffff, amber and 0xffffff or 0x66000000))
        facet(tone(0x687DAC, 0x654889), 0,321, 60,340, 84,359, 99,360, 170,422,
            227,448, 262,482, 370,517, 376,531, 0,531)
        facet(granite, 816,383, 764,394, 712,449, 696,484, 646,513, 642,531, 816,531)
    }

    private fun water() {
        wash(530f, 1080f, intArrayOf(tone(0x83CCD8, 0xD17CAE), tone(0x128BAD, 0x5857A5),
            tone(0x0AA1AB, 0x304387), tone(0x066383, 0x292865), tone(0x07294E, 0x131136)),
            floatArrayOf(0f, .19f, .43f, .71f, 1f))
        // Long broken strokes get wider as they approach the viewer.
        repeat(310) {
            val t = random.nextFloat()
            val y = 532f + 548*t
            val x = random.nextFloat() * 900f - 45f
            val w = (15f + t*128f) * (.28f + random.nextFloat())
            val h = .8f + 5.8f*t*t
            shape(if (it % 3 == 0) foam else deep, random.nextInt(20, 73)) {
                moveTo(x - w, y)
                lineTo(x - w*.27f, y - h)
                lineTo(x + w*.1f, y - h*.5f)
                lineTo(x + w, y - h*1.55f)
                lineTo(x + w*.3f, y + h*.45f)
            }
        }
        shape(amber, 45) {
            moveTo(572f,530f)
            lineTo(648f,530f)
            lineTo(721f,762f)
            lineTo(510f,776f)
        }
        repeat(191) {
            val v = random.nextFloat()
            val t = v*v
            val y = 530f + 449f*t
            val x = 607f + (random.nextFloat() - .5f) * (65f + 270f*t)
            val w = 5f + random.nextFloat() * (19f + 34f*t)
            ink(if (it % 3 == 0) pearl else amber, (218 - 157*t).toInt())
            canvas.drawOval(x-w, y, x+w, y+1.6f+3.8f*t, brush)
        }
        repeat(48) {
            val x = 534f + 183f*random.nextFloat()
            val y = 549f + 346f*random.nextFloat()
            ink(pearl, 222)
            canvas.drawCircle(x,y,.9f+random.nextFloat()*2f,brush)
        }
    }

    private fun harbor() {
        facet(granite, 0,355, 98,407, 164,475, 226,498, 248,519, 293,526,
            332,541, 337,561, 0,565)
        val sunWall = tone(0xFFE3B3, 0xD896AE)
        val coolWall = tone(0xD19A89, 0x86547E)
        val roof = tone(0xBD6457, 0x603966)
        fun villa(x: Float, y: Float, w: Float, h: Float) {
            ink(if (random.nextBoolean()) sunWall else coolWall)
            canvas.drawRect(x, y - h, x+w, y, brush)
            ink(granite, 154)
            canvas.drawRect(x, y-h, x+w*.28f, y, brush)
            shape(roof) {
                moveTo(x-1f,y-h)
                lineTo(x+w*.31f,y-h-w*.22f)
                lineTo(x+w*.78f,y-h-w*.22f)
                lineTo(x+w+1f,y-h)
            }
            ink(if (dusk) amber else cliff)
            for (i in 0..1) {
                val a = x + (.4f+i*.29f)*w
                canvas.drawRect(a,y-h*.8f,a+w*.12f,y-h*.54f,brush)
            }
        }
        for (row in 0..2) {
            for (i in 0..7) {
                val x = 116f + i*20f + row*16f
                villa(x, 455f + 39f*row + i*(10f-3.5f*row), 21f+random.nextFloat()*8f,
                    14f+random.nextFloat()*15f)
            }
        }
        ink(sunWall)
        canvas.drawRect(186f,455f,204f,542f,brush)
        ink(coolWall)
        canvas.drawRect(186f,455f,192f,542f,brush)
        facet(roof, 184,455, 195,428, 206,455)
        ink(cliff)
        canvas.drawRoundRect(193f,459f,200f,473f,3.5f,3.5f,brush)
        line(roof, 2f, 183f,477f,207f,477f)
        line(pearl, 2f, 121f,561f,331f,561f)
        for (i in 0..36) {
            val x = 131f + random.nextFloat()*190f
            val y = 565f + random.nextFloat()*38f
            ink(if (i % 2 == 0) sunWall else granite, 132)
            canvas.drawOval(x-13f,y,x+13f,y+2f,brush)
        }
    }

    private fun headlands() {
        fun umbrella(x: Float, y: Float, h: Float) {
            line(pine, h*.045f, x,y,x-h*.1f,y-h*.85f)
            line(pine, h*.026f, x-h*.05f,y-h*.5f,x+h*.27f,y-h*.87f)
            line(pine, h*.03f, x-h*.05f,y-h*.5f,x-h*.36f,y-h*.84f)
            ink(pine)
            canvas.drawOval(x-h*.52f,y-h*.95f,x+h*.35f,y-h*.74f,brush)
            canvas.drawOval(x-h*.29f,y-h*1.04f,x+h*.14f,y-h*.76f,brush)
            canvas.drawOval(x-h*.1f,y-h*.94f,x+h*.49f,y-h*.71f,brush)
        }
        for (bank in 0..1) {
            canvas.save()
            if (bank == 1) {
                canvas.translate(816f, 25f)
                canvas.scale(-.82f, .92f)
            }
            shape(cliff, 125) {
                moveTo(0f,553f)
                lineTo(203f,651f)
                lineTo(106f,680f)
                lineTo(148f,697f)
                lineTo(77f,733f)
                lineTo(90f,765f)
                lineTo(0f,804f)
            }
            facet(cliff, 0,415, 61,448, 87,494, 120,497, 132,558, 161,571, 167,603,
                189,617, 206,653, 0,670)
            facet(granite, 61,448, 87,494, 120,497, 132,558, 125,602, 112,531, 87,523)
            facet(granite, 161,571, 167,603, 189,617, 206,653, 175,646, 184,633, 156,621)
            facet(pine, 0,431, 60,455, 45,488, 87,525, 64,522, 115,588, 80,576,
                140,639, 156,645, 128,668, 0,681)
            facet(deep, 0,578, 30,609, 50,644, 72,657, 98,672, 0,686)
            for (i in 0..23) {
                val x = i*6f
                val y = 438f + x*1.03f
                umbrella(x, y, 15f + random.nextFloat()*29f)
            }
            umbrella(27f,476f,if (bank == 0) 118f else 144f)
            umbrella(74f,508f,79f)
            umbrella(129f,570f,68f)
            for (i in 0..24) {
                val x = random.nextFloat()*190f
                val y = 676f - x*.1f + random.nextFloat()*36f
                ink(if (i%4 == 0) foam else deep, 135)
                canvas.drawOval(x-31f,y,x+31f,y+2.7f,brush)
            }
            canvas.restore()
        }
    }

    private fun yacht() {
        val blue = tone(0x80A5C5, 0x8A85B8)
        val linen = tone(0xFFF5DE, 0xFFD1BC)
        val fold = tone(0xCCDAE5, 0xAEADDD)
        val rail = tone(0x9D5F43, 0x83506B)
        // Distorted mirror of the two sails and the hull.
        shape(deep, 162) {
            moveTo(178f,728f)
            lineTo(317f,708f)
            lineTo(554f,705f)
            lineTo(499f,721f)
            lineTo(521f,728f)
            lineTo(358f,740f)
        }
        repeat(89) {
            val t = random.nextFloat()
            val x = 421f + (random.nextFloat()-.5f)*(190f - 138f*t)
            val y = 735f + 191f*t
            val w = 4f + random.nextFloat()*36f
            ink(if (it%3==0) blue else linen, (142f - t*109f).toInt())
            canvas.drawOval(x-w,y,x+w,y+2f+random.nextFloat()*4f,brush)
        }
        // Stays, mast, spreaders and boom.
        line(deep, 1.35f, 290f,683f,422f,371f)
        line(deep, 1.6f, 422f,365f,582f,675f)
        line(deep, 4.5f, 422f,361f,422f,685f)
        line(linen, 1.6f, 424f,362f,424f,677f)
        line(deep, 2f, 399f,487f,445f,487f)
        line(deep, 4f, 280f,631f,422f,646f)
        // The main has a convex trailing edge and a long shaded fold.
        shape(linen) {
            moveTo(415f,381f)
            quadTo(328f,495f,283f,627f)
            lineTo(416f,641f)
        }
        shape(fold) {
            moveTo(415f,381f)
            quadTo(328f,495f,283f,627f)
            lineTo(323f,631f)
            quadTo(334f,550f,415f,381f)
        }
        shape(blue, 143) {
            moveTo(415f,381f)
            quadTo(348f,486f,314f,584f)
            quadTo(362f,468f,415f,381f)
        }
        for (i in 0..3) {
            val y = 465f + i*42f
            line(fold, 1.6f, 369f-i*18f, y-5f, 416f,y)
        }
        shape(pearl) {
            moveTo(431f,399f)
            lineTo(566f,661f)
            quadTo(503f,650f,433f,619f)
            quadTo(456f,548f,431f,399f)
        }
        shape(linen) {
            moveTo(431f,399f)
            quadTo(472f,527f,457f,615f)
            lineTo(560f,659f)
            quadTo(488f,645f,433f,619f)
            quadTo(456f,548f,431f,399f)
        }
        facet(tone(0xE64A37,0xEA7072), 419,365, 378,374, 419,381)
        line(cliff,1.6f,317f,633f,355f,683f)
        line(cliff,1.6f,433f,619f,391f,681f)
        // Cabin, teak rail and stern ladder.
        facet(fold, 333,684, 357,657, 449,657, 499,682)
        facet(pearl, 441,657, 449,657, 499,682, 470,682)
        facet(cliff, 358,662, 401,662, 401,673, 352,673)
        facet(cliff, 408,662, 441,662, 457,673, 408,673)
        for (i in 0..8) {
            val x = 292f+i*35f
            val y = 681f - (x-403f)*(x-403f)*.00042f
            line(cliff,1.5f,x,y-11f,x,y+8f)
            if (i>0) line(fold, 1.6f,x-35f,y-11f+(x-420f)*.0294f,x,y-11f)
        }
        shape(cliff) {
            moveTo(271f,678f)
            quadTo(431f,694f,593f,665f)
            lineTo(555f,704f)
            quadTo(537f,719f,480f,719f)
            lineTo(333f,719f)
            quadTo(292f,713f,271f,678f)
        }
        shape(pearl) {
            moveTo(271f,678f)
            quadTo(431f,694f,593f,665f)
            lineTo(559f,696f)
            quadTo(457f,720f,299f,705f)
        }
        shape(blue, 179) {
            moveTo(271f,678f)
            quadTo(388f,697f,507f,687f)
            quadTo(418f,706f,299f,705f)
        }
        line(rail,3f,270f,677f,403f,681f)
        for (x in listOf(373f,400f,427f,454f)) {
            ink(cliff)
            canvas.drawOval(x,689f,x+12f,695f,brush)
        }
        line(deep,2f,274f,682f,262f,709f)
        line(deep,2f,262f,708f,290f,708f)
        shape(foam, 214) {
            moveTo(160f,718f)
            lineTo(315f,713f)
            lineTo(363f,720f)
            lineTo(480f,717f)
            lineTo(557f,708f)
            lineTo(544f,716f)
            lineTo(387f,724f)
        }
    }
}

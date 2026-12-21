package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as Pixel
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.glass.live.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33],qualifiers="w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeaderSurfaceTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun headerAndTwoActionsShareOneNeutralTintWithoutAffectingOtherButtons() = with(ui) {
        var radius by mutableFloatStateOf(0f)
        var ink by mutableFloatStateOf(1f)
        var clarity by mutableFloatStateOf(0f)
        var dark by mutableStateOf(false)
        val centers = Array(4) { Offset.Zero }
        fun locate(i:Int) = Modifier.onGloballyPositioned {
            centers[i] = it.positionInWindow()+Offset(it.size.width*.5f,it.size.height*.5f)
        }
        runOnUiThread {
            activity.setContent {
                GlassEnvironment(tint=ink) {
                    GlassClarity(clarity) {
                        GlassControls(trackBlur=11.dp,bubbleBlur=0.dp) {
                            LiveGlassScene(Modifier.fillMaxSize(), scene={
                                Box(Modifier.fillMaxSize().background(Color(0xff787878)))
                            }, controls={
                                Row(Modifier.padding(top=40.dp)) {
                                    GlassHeaderBlur(radius.dp) {
                                        LiquidGlassHeader(locate(0).size(128.dp,56.dp),dark=dark)
                                        LiquidGlassIconButton("Gallery",{},locate(1),dark=dark) {}
                                        LiquidGlassToggleButton(false,{},locate(2),dark=dark,compact=true) {}
                                    }
                                    LiquidGlassIconButton("Outside",{},locate(3),dark=dark) {}
                                }
                            })
                        }
                    }
                }
            }
        }
        fun read(): List<Int> {
            waitForIdle()
            return runOnIdle {
                val view=activity.window.decorView
                val bmp=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(bmp))
                    centers.map {
                        val c=bmp.getPixel(it.x.roundToInt(),it.y.roundToInt())
                        assertTrue(abs(Pixel.red(c)-Pixel.blue(c))<=1)
                        Pixel.green(c)
                    }
                } finally { bmp.recycle() }
            }
        }
        val clear = read()
        assertEquals(listOf(120,120,120,120),clear)
        runOnIdle { radius=6f }
        val frosted = read()
        assertEquals(120,frosted.last())
        assertTrue(frosted.take(3).all { it>190 })
        runOnIdle { clarity=1f }
        val sharper = read()
        for (i in 0..2) assertTrue(sharper[i] in 121 until frosted[i])
        runOnIdle { dark=true }
        assertTrue(read().take(3).all { it<100 })
        runOnIdle { ink=0f }
        assertEquals(clear,read())
        runOnIdle { ink=1f; radius=0f }
        assertEquals(clear,read())
    }
}

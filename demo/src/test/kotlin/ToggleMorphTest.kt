package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.glass.live.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToggleMorphTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private fun exercise(row: Boolean, dark: Boolean) = with(ui) {
        var checked by mutableStateOf(false)
        var reduce by mutableStateOf(false)
        var clicks = 0
        val update: (Boolean) -> Unit = { checked=it; clicks++ }
        runOnUiThread {
            activity.setContent {
                Box(Modifier.fillMaxSize().background(if (dark) ComposeColor(0xff202020)
                    else ComposeColor.White).padding(35.dp)) {
                    val tag = Modifier.testTag("switch")
                    if (row) LiquidGlassSwitchRow(checked, update, tag, dark=dark,
                        reducedMotion=reduce) { BasicText("Setting") }
                    else LiquidGlassSwitch(checked, update, tag, dark=dark, reducedMotion=reduce)
                }
            }
        }
        waitForIdle()
        val control = onNodeWithTag("switch").assertIsOff()
        val hit = control.fetchSemanticsNode().boundsInRoot
        val w = 124
        val h = 96
        fun capture(name: String? = null): IntArray = runOnIdle {
            val image = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                canvas.translate(w-hit.right, h*.5f-hit.center.y)
                activity.window.decorView.draw(canvas)
                if (name != null) File("build/switch-$row-$name.png").outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG,100,it))
                }
                IntArray(w*h).also { image.getPixels(it,0,w,0,0,w,h) }
            } finally { image.recycle() }
        }
        val rest = capture("idle")
        fun edges(pixels: IntArray, visible: Boolean) {
            for (top in listOf(true,false)) {
                val area = if (top) 0 until 15*w else 81*w until h*w
                val n = area.count { abs(Color.green(rest[it])-Color.green(pixels[it]))>6 }
                assertTrue("top=$top changed $n expected motion=$visible", if (visible) n>18 else n<9)
            }
        }
        mainClock.autoAdvance=false
        try {
            control.performTouchInput { click() }
            mainClock.advanceTimeBy(80)
            control.assertIsOn()
            edges(capture("moving"),true)
            mainClock.advanceTimeBy(850)
            edges(capture("on"),false)
            assertEquals(hit,control.fetchSemanticsNode().boundsInRoot)
            assertEquals(1,clicks)
            runOnUiThread { reduce=true }
            mainClock.advanceTimeBy(80)
            control.performClick()
            mainClock.advanceTimeBy(80)
            control.assertIsOff()
            edges(capture(),false)
            assertEquals(2,clicks)
        } finally { mainClock.autoAdvance=true }
    }

    @Test fun lightStandaloneThumbMorphsOnTap() = exercise(false,false)
    @Test fun darkRowMorphsWhenLabelIsTapped() = exercise(true,true)
}

package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.glass.live.GlassControls
import studio.mubilabs.glass.live.LiquidGlassSlider
import studio.mubilabs.glass.live.LiquidGlassSwitch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharedThumbCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun sliderRedrawsWithoutResizingHitArea() = exercise(slider = true)
    @Test fun switchRedrawsWithoutResizingHitArea() = exercise(slider = false)

    private fun exercise(slider: Boolean) {
        var width by mutableFloatStateOf(.8f)
        var height by mutableFloatStateOf(.8f)
        var blur by mutableFloatStateOf(0f)
        val area = Rect()
        val locate = Modifier.onGloballyPositioned {
            val p = it.positionInWindow()
            val x = p.x.roundToInt()
            val y = p.y.roundToInt()
            area.set(x, y, x + it.size.width, y + it.size.height)
        }
        ui.runOnUiThread {
            ui.activity.setContent {
                Column(Modifier.background(Color(0xffeeeeee)).padding(24.dp).width(280.dp)) {
                    GlassControls(width, height, trackBlur = blur.dp, bubbleBlur = blur.dp) {
                        if (slider) LiquidGlassSlider(.5f, {}, locate)
                        else LiquidGlassSwitch(false, {}, locate)
                    }
                }
            }
        }
        ui.waitForIdle()
        val hit = Rect(area)
        fun capture(): IntArray = ui.runOnIdle {
            assertEquals(hit, area)
            val img = Bitmap.createBitmap(hit.width(), hit.height(), Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(img)
                canvas.translate(-hit.left.toFloat(), -hit.top.toFloat())
                ui.activity.window.decorView.draw(canvas)
                IntArray(img.width * img.height).also {
                    img.getPixels(it, 0, img.width, 0, 0, img.width, img.height)
                }
            } finally { img.recycle() }
        }
        var pixels = capture()
        fun checkStep(name: String, update: () -> Unit) {
            ui.runOnIdle { update() }
            ui.waitForIdle()
            val next = capture()
            assertTrue("No visible change for $name", pixels.indices.count { pixels[it] != next[it] } > 100)
            pixels = next
        }
        checkStep("width") { width = 1.2f }
        checkStep("height") { height = 1.2f }
        checkStep("blur") { blur = 12f }
    }
}

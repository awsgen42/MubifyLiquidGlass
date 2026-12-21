package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.glass.live.ElasticSelector
import studio.mubilabs.glass.live.GlassPrism

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrismCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()

    // Both rows share selection and the same frame clock. No timing or PNG goldens.
    @Test fun prismStaysOnMovingPillAndFadesAtRest() = with(compose) {
        var selected by mutableIntStateOf(0)
        val crop = android.graphics.Rect()
        runOnUiThread {
            activity.setContent {
                Column(Modifier.padding(top = 64.dp, start = 12.dp, end = 12.dp)
                    .background(androidx.compose.ui.graphics.Color.White)
                    .onGloballyPositioned {
                        val p = it.positionInWindow()
                        val x = p.x.roundToInt()
                        val y = p.y.roundToInt()
                        crop.set(x, y, x + it.size.width, y + it.size.height)
                    }) {
                    for (strength in listOf(0f, 1f)) {
                        GlassPrism(strength) {
                            ElasticSelector(listOf("Lens", "Blur", "Solid"), selected, { selected = it })
                        }
                    }
                }
            }
        }
        waitForIdle()
        fun capture(name: String): Bitmap {
            val image = runOnIdle {
                val root = activity.window.decorView
                Bitmap.createBitmap(crop.width(), crop.height(), Bitmap.Config.ARGB_8888).also {
                    val canvas = Canvas(it)
                    canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
                    root.draw(canvas)
                }
            }
            val file = File("build/prism-$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            return image
        }
        mainClock.autoAdvance = false
        try {
            onAllNodesWithText("Solid")[0].performClick()
            mainClock.advanceTimeBy(128L)
            val moving = capture("moving")
            mainClock.advanceTimeBy(1600L)
            val rest = capture("settled")
            val width = moving.width
            val height = moving.height / 2
            fun changed(a: Int, b: Int) = maxOf(abs(Color.red(a) - Color.red(b)),
                abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b))) > 5
            var inside = 0
            var outside = 0
            var settled = 0
            for (y in 0 until height) {
                // Infer the pill span from the unmodified blue row, including
                // white label gaps. Allow a small antialiasing margin on each side.
                fun blue(x: Int): Boolean {
                    val p = moving.getPixel(x, y)
                    return Color.blue(p) - Color.red(p) > 90
                }
                val left = (0 until width).firstOrNull(::blue) ?: width
                val right = (width - 1 downTo 0).firstOrNull(::blue) ?: -1
                for (x in 0 until width) {
                    if (changed(moving.getPixel(x, y), moving.getPixel(x, y + height))) {
                        if (x in (left - 5)..(right + 5)) inside++ else outside++
                    }
                    if (changed(rest.getPixel(x, y), rest.getPixel(x, y + height))) settled++
                }
            }
            moving.recycle()
            rest.recycle()
            println("Prism pixels inside=$inside outside=$outside settled=$settled")
            assertTrue("No visible prism during flight", inside > width / 32)
            assertTrue("Prism escaped moving pill", outside <= 8 + inside / 25)
            assertTrue("Prism persisted at rest", settled <= width / 40)
        } finally {
            mainClock.autoAdvance = true
        }
    }
}

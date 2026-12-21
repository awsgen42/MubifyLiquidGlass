package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import studio.mubilabs.glass.live.GlassPrism
import studio.mubilabs.glass.live.LiquidGlassNav

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiquidNavTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()

    @Test fun curvedEndsRefractForegroundButCenterAndHitTargetsStayFixed() = with(compose) {
        var selected by mutableIntStateOf(0)
        var reduce by mutableStateOf(false)
        val crop = Rect()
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
                    // Identical state and clock. The upper strip is the control.
                    for (strength in listOf(0f, 1f)) {
                        GlassPrism(strength) {
                            LiquidGlassNav(listOf("Lens", "Blur", "Solid"), selected,
                                { selected = it }, reducedMotion = reduce) { i, color -> ModeIcon(i, color) }
                        }
                    }
                }
            }
        }
        waitForIdle()
        fun frame(name: String? = null): IntArray {
            val image = runOnIdle {
                Bitmap.createBitmap(crop.width(), crop.height(), Bitmap.Config.ARGB_8888).also {
                    val canvas = Canvas(it)
                    canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
                    activity.window.decorView.draw(canvas)
                }
            }
            try {
                if (name != null) {
                    val file = File("build/liquid-$name.png")
                    file.parentFile?.mkdirs()
                    file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                }
                return IntArray(image.width * image.height).also {
                    image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
                }
            } finally {
                image.recycle()
            }
        }

        val w = crop.width()
        val h = crop.height() / 2
        val n = w * h
        fun delta(a: Int, b: Int) = maxOf(abs(Color.red(a) - Color.red(b)),
            abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
        fun differences(pixels: IntArray) = (0 until n).count { delta(pixels[it], pixels[it+n]) > 1 }
        fun chroma(p: Int) = maxOf(Color.red(p), Color.green(p), Color.blue(p)) -
            minOf(Color.red(p), Color.green(p), Color.blue(p))

        // Sample the central tab while both curved ends are outside the ink.
        // The tapered glass edge crosses the blank space above and below
        // the glyphs. Its antialiasing varies at a different window Y. Check
        // chroma across the full region and brightness on the actual strokes.
        fun verifyInterior(pixels: IntArray, name: String, band: IntRange) {
            var altered = 0
            var ink = 0
            var worstTint = 0
            for (y in band) for (x in w/2-w/22..w/2+w/22) {
                val i = y*w + x
                worstTint = maxOf(worstTint, chroma(pixels[i+n]))
                if (minOf(Color.green(pixels[i]), Color.green(pixels[i+n])) < 130) {
                    ink++
                    if (delta(pixels[i], pixels[i+n]) > 1) altered++
                }
            }
            assertTrue("Missing $name strokes", ink > 30)
            assertTrue("Prism altered $altered pixels inside $name", altered == 0)
            assertTrue("Colored $name area, channel spread $worstTint", worstTint <= 2)
        }

        // Measure the dark silhouette independently of any brightness change
        // in the plate. Fixed ink must keep its bounds, shape and position.
        fun verifyInk(reference: IntArray, sample: IntArray, name: String, band: IntRange) {
            for (tab in 0..2) {
                var ink = 0
                var changed = 0
                for (y in band) for (x in tab*w/3 until (tab+1)*w/3) {
                    val i = n + y*w + x
                    // The selected blue and black inks have similar red levels.
                    fun dark(p: Int) = Color.red(p) < 115
                    if (dark(reference[i])) ink++
                    if (dark(reference[i]) != dark(sample[i])) changed++
                }
                assertTrue("Missing $name in tab $tab", ink > 30)
                // Minor coverage shifts along antialiased contours are possible.
                assertTrue("$name in tab $tab moved or stretched ($changed of $ink pixels)",
                    changed <= 8 + ink/12)
            }
        }

        mainClock.autoAdvance = false
        try {
            onAllNodesWithText("Solid")[0].performClick()
            mainClock.advanceTimeBy(96L)
            val moving = frame("moving")
            mainClock.advanceTimeBy(1600L)
            val rest = frame("settled")

            // Hold a real finger midway along the lower strip as well as testing
            // the synchronized tap. The upper strip stays at Solid during drag.
            val last = onAllNodesWithText("Solid")[1]
            last.performTouchInput {
                down(center)
                moveBy(Offset(-width * .25f, 0f))
                moveBy(Offset(-width * .36f, 0f))
            }
            mainClock.advanceTimeBy(224L)
            val crossing=frame("crossing")
            last.assertIsSelected()
            last.performTouchInput {
                moveBy(Offset(-width * .39f, 0f))
            }
            mainClock.advanceTimeBy(64L)
            val dragged = frame()
            last.performTouchInput { up() }
            mainClock.advanceTimeBy(1600L)
            runOnUiThread { reduce = true }
            mainClock.advanceTimeBy(64L)
            onAllNodesWithText("Lens")[0].performClick()
            mainClock.advanceTimeBy(128L)
            val reduced = frame("reduced")

            // Measure actual coverage in the no-Prism row. The scan line sits
            // below the icon and above the label. Ignore the outer track border.
            fun widthOfPill(frame: IntArray): Int {
                val y = h * 55 / 100
                // Measure against the actual unselected track. The clear
                // material no longer has a dark mid-face fill.
                val background = maxOf(Color.green(frame[y*w + w/8]),
                    Color.green(frame[y*w + 7*w/8]))
                val threshold = background - 5
                // The bright bevel can interrupt the scanline. Locate its
                // two shadow edges independently, clear of the track outline.
                val range = w/90 until w-w/90
                fun inside(x: Int) = Color.green(frame[y*w + x]) <= threshold
                val first = range.firstOrNull(::inside) ?: return 0
                return range.last(::inside) - first + 1
            }
            val restWidth = widthOfPill(rest)
            val midWidth = widthOfPill(moving)
            assertTrue("Missing settled pill, width $restWidth", restWidth in w*30/100..w*35/100)
            assertTrue("Bubble width $midWidth, settled $restWidth",
                midWidth in (restWidth*1.06f).toInt()..(restWidth*1.31f).toInt())
            assertTrue("Reduced width ${widthOfPill(reduced)}, settled $restWidth",
                abs(widthOfPill(reduced) - restWidth) <= 2)
            val icon = h*16/100..h*53/100
            val label = h*58/100..h*83/100
            // A held drag moves only the bottom lens across the last tab.
            // Selection, bounding boxes and stroke color should stay intact.
            var bent=0
            var blue=0
            for (y in icon.first..label.last) for (x in 5*w/6-34..5*w/6+34) {
                val i=n+y*w+x
                if (rest[i] == 0xFF155BD9.toInt()) blue++
                if ((Color.red(rest[i])<115) != (Color.red(crossing[i])<115)) bent++
            }
            assertTrue("Selected blue accent missing",blue>100)
            assertTrue("No bend as the rim passed over Solid ($bent)",bent>12)
            verifyInterior(moving, "icon", icon)
            verifyInterior(moving, "label", label)
            for (pixels in listOf(moving, dragged, reduced)) {
                verifyInk(rest, pixels, "icon", icon)
                verifyInk(rest, pixels, "label", label)
            }
            // Check the selected plate on each side of the Solid glyph. Avoid
            // sampling the curved, intentionally chromatic rim during motion.
            for (side in listOf(-1, 1)) {
                val x = 5*w/6 + side*w/12
                val brightness = (h/3..2*h/3).map { y -> Color.green(rest[y*w+x]) }.average()
                assertTrue("Light glass still has a dark overlay ($brightness)", brightness > 234.0)
                val spread = (h/3..2*h/3).maxOf { y -> chroma(rest[y*w+x]) }
                assertTrue("Selected plate has a color wash ($spread)", spread <= 16)
            }
            assertTrue("No visible navigation movement",
                (0 until n).count { delta(moving[it], rest[it]) > 3 } > w)
            assertTrue("Prism persisted at rest", differences(rest) == 0)
            assertTrue("Reduce motion retained prism", differences(reduced) == 0)
            assertTrue("Reduced selection did not snap to Lens", selected == 0)
        } finally {
            mainClock.autoAdvance = true
        }
    }
}

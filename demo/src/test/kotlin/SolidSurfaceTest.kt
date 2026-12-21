package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color.green
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.*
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
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SolidSurfaceTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun lightDockBlocksBackdropAfterSelectingSolid() = compare(false)
    @Test fun darkDockBlocksBackdropAfterSelectingSolid() = compare(true)

    private fun compare(dark: Boolean) = with(ui) {
        var wallpaper by mutableStateOf(Color.Magenta)
        val track = Rect()
        val finder = Rect()
        fun locate(area: Rect) = Modifier.onGloballyPositioned {
            val p = it.positionInWindow()
            val x = p.x.roundToInt()
            val y = p.y.roundToInt()
            area.set(x, y, x + it.size.width, y + it.size.height)
        }
        runOnUiThread {
            activity.setContent {
                var mode by remember { mutableStateOf(GlassMode.Lens) }
                LiveGlassScene(Modifier.fillMaxSize(), mode = mode, scene = {
                    Box(Modifier.fillMaxSize().background(wallpaper))
                }, controls = {
                    Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        GlassNavBlur(6.dp, 0.dp) {
                            LiquidGlassNav(GlassMode.entries.map { it.name }, mode.ordinal,
                                { mode = GlassMode.entries[it] }, Modifier.weight(1f).then(locate(track)),
                                dark = dark) { i, color -> ModeIcon(i, color, dark) }
                        }
                        Box(locate(finder)) {
                            FinderButton(rememberLazyListState(), remember { FinderAnchors() }, dark, false)
                        }
                    }
                })
            }
        }
        onNodeWithText("Solid").performClick().assertIsSelected()
        waitForIdle()
        val dp = activity.resources.displayMetrics.density
        val pad = (5 * dp).roundToInt()
        val step = (track.width() - 2 * pad) / 3f

        // Compare every interior pixel, including the ink. Keep clear of the
        // antialiased outer contour where some wallpaper coverage is correct.
        fun capture() = runOnIdle {
            val view = activity.window.decorView
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(image))
                assertEquals("Scene did not change", wallpaper.toArgb(),
                    image.getPixel(track.centerX(), track.top - 2 * pad))
                fun crop(x: Int, y: Int, radius: Int): IntArray {
                    val r = (radius * dp).roundToInt()
                    val side = 2 * r + 1
                    return IntArray(side * side).also {
                        image.getPixels(it, 0, side, x - r, y - r, side, side)
                    }
                }
                val samples = mutableMapOf<String, IntArray>()
                for (i in 0..2) {
                    val cx = track.left + pad + ((i + .5f) * step).roundToInt()
                    samples[GlassMode.entries[i].name] = crop(cx, track.centerY(), 20)
                }
                samples["Search"] = crop(finder.centerX(), finder.centerY(), 18)
                samples
            } finally { image.recycle() }
        }
        val before = capture()
        runOnIdle { wallpaper = Color.Green }
        waitForIdle()
        val after = capture()
        for ((part, pixels) in before) {
            assertArrayEquals("Backdrop leaks through $part", pixels, after.getValue(part))
            assertTrue("Missing $part ink", pixels.maxOf { green(it) } - pixels.minOf { green(it) } > 40)
        }

        // At the far side of the center line there is no glyph or specular rim.
        // A stroked keyline would overshoot the background luminance, unlike
        // ordinary antialiasing between the surface and its foreground color.
        fun base(pixels: IntArray) = green(pixels[pixels.size / 2 - (19 * dp).roundToInt()])
        val bubble = before.getValue("Solid")
        val selected = base(bubble)
        val bar = base(before.getValue("Blur"))
        assertTrue("Selection has no distinct fill", abs(selected - bar) > 8)
        assertTrue("Halo around selected icon or label",
            if (dark) bubble.minOf { green(it) } >= selected - 3 else bubble.maxOf { green(it) } <= selected + 3)
    }
}

package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuGlassTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()

    private fun sample(): IntArray = with(compose) {
        onNodeWithContentDescription("Glass options").performClick()
        waitForIdle()
        val row = onNodeWithText("Next backdrop").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val x = (row.left + row.width*.7f).toInt()
        val y = row.center.y.toInt()
        val values = runOnIdle {
            val bitmap = Bitmap.createBitmap(40,32,Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.translate(20f-x,16f-y)
                activity.window.decorView.draw(canvas)
                val pixels = IntArray(40*32)
                bitmap.getPixels(pixels,0,40,0,0,40,32)
                intArrayOf(pixels.sumOf { Color.red(it) }/pixels.size,
                    pixels.sumOf { Color.green(it) }/pixels.size,
                    pixels.sumOf { Color.blue(it) }/pixels.size)
            } finally { bitmap.recycle() }
        }
        onNodeWithContentDescription("Dismiss menu").performTouchInput { click(Offset(8f, height*.93f)) }
        waitForIdle()
        values
    }

    private fun compare(dark: Boolean, solid: Boolean) = with(compose) {
        if (solid) {
            onNodeWithText("Solid").performClick().assertIsSelected()
        } else {
            // Request Lens on a software host. Explicit Solid has no
            // scene sampler, but this automatic fallback can still frost.
            runOnUiThread {
                val software = View(activity)
                activity.setContent {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        CompositionLocalProvider(LocalView provides software) { GlassDemo() }
                    }
                }
            }
            onNodeWithText("Lens").assertIsSelected()
            onNodeWithText("Solid fallback").assertIsDisplayed()
        }
        if (dark) onNodeWithContentDescription("Use dark theme").performClick()
        val first = sample()
        onNodeWithContentDescription("Change backdrop").performClick()
        onNodeWithContentDescription("Change backdrop").performClick()
        val second = sample()
        val change = (0..2).sumOf { kotlin.math.abs(second[it] - first[it]) }
        if (solid) {
            assertArrayEquals("Solid menu changed with its backdrop",first,second)
        } else {
            assertTrue("Expected visible wallpaper color: ${first.toList()}",first.max()-first.min() > 10)
            assertTrue("Menu must refresh after reopening: ${first.toList()} to ${second.toList()}",change>16)
        }
        for (rgb in listOf(first,second)) {
            assertTrue("Check label contrast in ${rgb.toList()}", if (dark) rgb.average()<145 else rgb.average()>126)
        }
    }

    @Test fun newSceneIsVisibleInLightGlass() = compare(false, false)
    @Test fun newSceneIsVisibleInDarkGlass() = compare(true, false)
    @Test fun lightSolidMenuBlocksWallpaper() = compare(false, true)
    @Test fun darkSolidMenuBlocksWallpaper() = compare(true, true)
}

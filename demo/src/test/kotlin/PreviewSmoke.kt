package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewSmoke {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()

    private fun capture(name: String) {
        compose.waitForIdle()
        val thumb = compose.onNodeWithContentDescription("Adjust Prism RGB").fetchSemanticsNode().boundsInRoot
        val density = compose.activity.resources.displayMetrics.density
        val image = compose.runOnIdle {
            val view = compose.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                view.draw(Canvas(it))
            }
        }
        try {
            val output = File("build/lab-$name.png")
            output.parentFile?.mkdirs()
            output.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            // Sample the curved face above the magnified track. The light
            // and dark finishes should both be distinct from solid black.
            val x = thumb.left + 22*density + (thumb.width - 44*density)*.78f
            val y = thumb.center.y - 6f*density
            val face = image.getPixel(x.toInt(), y.toInt())
            val value = Color.green(face)
            assertTrue("Missing $name thumb face ($value)", if (name == "day") value>180 else value in 48..185)
            assertTrue("Thumb should be neutral", kotlin.math.abs(Color.blue(face) - Color.red(face)) <= 5)
        } finally {
            image.recycle()
        }
    }

    @Test fun solidPreview() {
        compose.onNodeWithText("Solid").performClick()
        compose.onNodeWithText("Solid").assertIsSelected()
        capture("day")
        compose.onNodeWithContentDescription("Use dark theme").performClick()
        compose.onNodeWithContentDescription("Use light theme").assertIsDisplayed()
        capture("night")
    }
}

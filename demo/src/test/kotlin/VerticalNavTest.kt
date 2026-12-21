package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import studio.mubilabs.glass.live.LiquidGlassNav

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VerticalNavTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun bothEdgesCrossTrackOnTapAndDragThenSettle() = with(ui) {
        val bounds = Rect()
        val reduced = mutableStateOf(false)
        runOnUiThread {
            activity.setContent {
                Box(Modifier.background(Color(0xFF808080)).padding(24.dp, 72.dp)) {
                    LiquidGlassNav(listOf("Lens", "Blur", "Solid"), 1, {},
                        Modifier.onGloballyPositioned {
                            val p = it.positionInWindow()
                            val x = p.x.roundToInt()
                            val y = p.y.roundToInt()
                            bounds.set(x, y, x + it.size.width, y + it.size.height)
                        }, reducedMotion = reduced.value) { i, color -> ModeIcon(i, color) }
                }
            }
        }
        waitForIdle()
        val track = Rect(bounds)
        val tab = onNodeWithText("Blur").assertIsSelected()
        val target = tab.fetchSemanticsNode().boundsInRoot
        val w = track.width()
        val pad = 28 // 14 dp at xhdpi
        val h = track.height() + 2*pad
        fun capture() = runOnIdle {
            val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                canvas.translate(-track.left.toFloat(), (pad-track.top).toFloat())
                activity.window.decorView.draw(canvas)
                IntArray(w*h).also { image.getPixels(it, 0, w, 0, 0, w, h) }
            } finally { image.recycle() }
        }
        val rest = capture()
        fun checkEdges(stage: String, expanded: Boolean) {
            val now = capture()
            assertEquals(track, bounds)
            assertEquals(target, tab.fetchSemanticsNode().boundsInRoot)
            // Skip the first pixel outside the track to exclude edge antialiasing.
            for (top in listOf(true, false)) {
                val range = if (top) 0 until (pad-1)*w else (h-pad+1)*w until h*w
                val changed = range.count {
                    abs(android.graphics.Color.green(now[it])-android.graphics.Color.green(rest[it])) > 8
                }
                assertTrue("$stage top=$top changed $changed pixels outside the track",
                    if (expanded) changed > 40 else changed < 12)
            }
        }
        mainClock.autoAdvance = false
        try {
            tab.performTouchInput { click() }
            mainClock.advanceTimeBy(96)
            checkEdges("tap", true)
            mainClock.advanceTimeBy(1000)
            checkEdges("settled", false)
            tab.performTouchInput {
                down(center)
                moveBy(Offset(width * .24f, 0f))
                moveBy(Offset(width * .40f, 0f))
            }
            mainClock.advanceTimeBy(64)
            checkEdges("drag", true)
            tab.performTouchInput { cancel() }
            mainClock.advanceTimeBy(1200)
            checkEdges("cancelled", false)
            runOnUiThread { reduced.value = true }
            mainClock.advanceTimeBy(64)
            tab.performTouchInput { click() }
            mainClock.advanceTimeBy(96)
            checkEdges("reduced motion", false)
        } finally { mainClock.autoAdvance = true }
    }
}

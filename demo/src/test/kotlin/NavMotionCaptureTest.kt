package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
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
class NavMotionCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    private val tracks = List(2) { Rect() }
    private val labels = listOf("Lens", "Blur", "Solid")
    private data class Face(val x: Int, val width: Int)

    // A single model change drives both strips on the very same frame.
    // Solid provides a known opaque color to measure without sampling a GPU.
    private fun mount(stretch: List<Float>, speed: List<Float>) = with(ui) {
        runOnUiThread {
            activity.setContent {
                var selected by remember { mutableIntStateOf(0) }
                LiveGlassScene(Modifier.fillMaxSize(), mode = GlassMode.Solid, scene = {}, controls = {
                    Column(Modifier.align(Alignment.Center).width(330.dp),
                        verticalArrangement = Arrangement.spacedBy(36.dp)) {
                        tracks.forEachIndexed { index, rect ->
                            GlassNavMotion(stretch = stretch[index], speed = speed[index]) {
                                LiquidGlassNav(labels, selected, { selected = it },
                                    modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                                        val p = it.positionInWindow()
                                        val x = p.x.roundToInt()
                                        val y = p.y.roundToInt()
                                        rect.set(x, y, x + it.size.width, y + it.size.height)
                                    }) { i, ink -> ModeIcon(i, ink) }
                            }
                        }
                    }
                })
            }
        }
        waitForIdle()
    }

    private fun targets() = labels.flatMap { name ->
        ui.onAllNodesWithText(name).fetchSemanticsNodes().map { it.boundsInRoot }
    }

    private fun capture() = ui.runOnIdle {
        val view = ui.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bmp))
            tracks.map { rect ->
                val row = IntArray(rect.width())
                bmp.getPixels(row, 0, row.size, rect.left, rect.centerY(), row.size, 1)
                // Only the outermost pixels matter. Text and icons can cover
                // part of the interior during the transition.
                val first = row.indexOfFirst { it == 0xFFE4E5EA.toInt() }
                val last = row.indexOfLast { it == 0xFFE4E5EA.toInt() }
                assertTrue("No capsule in $rect", first >= 0 && last > first)
                Face((first + last) / 2, last - first + 1)
            }
        } finally { bmp.recycle() }
    }

    private fun transition(checkMoving: (Face, Face, Face) -> Unit) = with(ui) {
        val initial = capture()
        assertEquals(initial[0], initial[1])
        val resting = initial.first()
        val before = targets()
        assertEquals(6, before.size)
        val trackBounds = tracks.map { Rect(it) }
        mainClock.autoAdvance = false
        try {
            onAllNodesWithText("Solid")[0].performClick()
            mainClock.advanceTimeBy(96L)
            val mid = capture()
            checkMoving(resting, mid[0], mid[1])
            assertEquals(trackBounds, tracks)
            assertEquals(before, targets())
            for (index in 0..1) onAllNodesWithText("Solid")[index].assertIsSelected()
            mainClock.advanceTimeBy(2400L)
            val settled = capture()
            assertEquals(settled[0], settled[1])
            assertEquals(resting.width, settled.first().width)
            assertTrue(settled.first().x > resting.x + resting.width * 1.9f)
            assertEquals(before, targets())
        } finally { mainClock.autoAdvance = true }
    }

    @Test fun stretchExpandsOnlyTheMovingFace() {
        mount(stretch = listOf(0f, 1f), speed = listOf(1f, 1f))
        transition { rest, fixed, elastic ->
            assertEquals(rest.width.toFloat(), fixed.width.toFloat(), 2f)
            assertTrue("Stretch missing at 96 ms: $fixed, $elastic", elastic.width > fixed.width * 1.15f)
        }
    }

    @Test fun speedChangesTravelTimeWithIdenticalGeometry() {
        mount(stretch = listOf(0f, 0f), speed = listOf(.5f, 2f))
        transition { rest, slow, fast ->
            assertTrue("Slow strip never started", slow.x > rest.x)
            assertTrue("Speed settings look identical at 96 ms: $slow, $fast",
                fast.x > slow.x + rest.width * .45f)
            for (face in listOf(slow, fast)) assertEquals(rest.width.toFloat(), face.width.toFloat(), 2f)
        }
    }
}

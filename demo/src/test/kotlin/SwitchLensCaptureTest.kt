package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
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
class SwitchLensCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    private data class Sample(
        val row: Boolean = false, val dark: Boolean = false,
        val refraction: Float = 1f, val prism: Float = 1f, val reduced: Boolean = false
    )

    private var active by mutableStateOf(false)
    private val changes = mutableListOf<Boolean>()
    private val areas = mutableListOf<Rect>()

    // Reference controls share the same state and vsync. Crop to the physical
    // switch at the end of a row so text cannot affect the optical comparisons.
    private fun compare(vararg samples: Sample, shared: Boolean = true, verify: () -> Unit) = with(ui) {
        samples.forEach { areas.add(Rect()) }
        runOnUiThread {
            val width = (62 * activity.resources.displayMetrics.density).roundToInt()
            activity.setContent {
                Column(Modifier.fillMaxSize().padding(36.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    samples.forEachIndexed { index, sample ->
                        val surface = if (sample.dark) Color(0xff16171b) else Color.White
                        val tag = Modifier.testTag("cap$index").background(surface).onGloballyPositioned {
                            val p = it.positionInWindow()
                            val right = p.x.roundToInt() + it.size.width
                            val top = p.y.roundToInt()
                            areas[index].set(right - width, top, right, top + it.size.height)
                        }
                        val change: (Boolean) -> Unit = { changes.add(it); active = it }
                        val control: @Composable () -> Unit = {
                            GlassOptics(refraction = sample.refraction) {
                                GlassPrism(sample.prism) {
                                    if (sample.row) {
                                        LiquidGlassSwitchRow(active, change, tag, dark = sample.dark,
                                            reducedMotion = sample.reduced) { BasicText("Reflections") }
                                    } else {
                                        LiquidGlassSwitch(active, change, tag, dark = sample.dark,
                                            reducedMotion = sample.reduced)
                                    }
                                }
                            }
                        }
                        if (shared) GlassControls(content = control) else control()
                    }
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        try {
            frames(3)
            verify()
        } finally { mainClock.autoAdvance = true }
    }

    // Process the Android view root between clock ticks. A single jump can
    // miss the first input frame on a paused test clock.
    private fun frames(n: Int) = repeat(n) {
        ui.mainClock.advanceTimeByFrame()
        ui.waitForIdle()
    }

    private fun settle() {
        frames(4)
        ui.mainClock.advanceTimeBy(1500L)
        frames(3)
    }

    private fun capture() = ui.runOnIdle {
        val root = ui.activity.window.decorView
        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        try {
            root.draw(Canvas(image))
            areas.map { rect ->
                val w = rect.width()
                IntArray(w * rect.height()).also {
                    image.getPixels(it, 0, w, rect.left, rect.top, w, rect.height())
                }
            }
        } finally { image.recycle() }
    }

    private fun difference(a: IntArray, b: IntArray, accept: (Int) -> Boolean = { true }): Int {
        assertEquals(a.size, b.size)
        fun channel(i: Int, bits: Int) = abs(((a[i] shr bits) and 255) - ((b[i] shr bits) and 255))
        return a.indices.count { i ->
            a[i] != b[i] && accept(i) && maxOf(channel(i,0),channel(i,8),channel(i,16)) > 2
        }
    }

    @Test fun refractionStaysAtTheSelectedEndInBothThemes() = compare(
        Sample(refraction = 0f), Sample(),
        Sample(row = true, dark = true, refraction = 0f), Sample(row = true, dark = true)
    ) {
        for (on in listOf(false, true)) {
            if (on) {
                ui.runOnIdle { active = true }
                settle()
            }
            val images = capture()
            for (index in listOf(0, 2)) {
                val w = areas[index].width()
                val a = images[index]
                val b = images[index+1]
                assertTrue("Missing local refraction on=$on index=$index", difference(a,b) > 12)
                val farEnd = difference(a,b) { px ->
                    val x = px % w
                    if (on) x < w / 3 else x >= 2*w / 3
                }
                assertEquals("Refraction altered the opposite end", 0, farEnd)
            }
        }
    }

    @Test fun prismWorksWithoutSharedSizeControlsAndDisappearsAtRest() =
        compare(Sample(prism = 0f), Sample(), shared = false) {
            val off = capture()
            assertEquals(0, difference(off[0],off[1]))
            ui.runOnIdle { active = true }
            frames(5)
            val moving = capture()
            assertTrue("Missing moving Prism highlight", difference(moving[0],moving[1]) > 12)
            settle()
            val on = capture()
            assertEquals("Residual Prism after settling", 0, difference(on[0],on[1]))
        }

    @Test fun reducedRowGoesDirectlyToTheFinalGlassShape() =
        compare(Sample(row = true, reduced = true), Sample(row = true)) {
            val off = capture()
            ui.runOnIdle { active = true }
            frames(5)
            val early = capture()
            settle()
            val rest = capture()
            assertTrue(difference(off[0], early[0]) > 100)
            assertEquals(0, difference(early[0],rest[0]))
            assertTrue("Normal row missed its animated shape", difference(early[1],rest[1]) > 100)
        }

    @Test fun rowAndStandaloneRemainSingleStationaryAccessibleTargetsDuringReversal() =
        compare(Sample(row = true), Sample()) {
            val targets = (0..1).map { i ->
                ui.onNodeWithTag("cap$i").assertIsOff().assertHasClickAction()
                    .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(62.dp)
                    .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            }
            fun bounds() = targets.map { it.fetchSemanticsNode().boundsInRoot }
            val before = bounds()
            targets[0].performTouchInput { click(center) }
            frames(5)
            targets.forEach { it.assertIsOn() }
            assertEquals(before, bounds())
            targets[1].performClick()
            frames(5)
            targets.forEach { it.assertIsOff() }
            assertEquals(before, bounds())
            settle()
            assertEquals(before, bounds())
            ui.runOnIdle { assertEquals(listOf(true,false), changes) }
        }
}

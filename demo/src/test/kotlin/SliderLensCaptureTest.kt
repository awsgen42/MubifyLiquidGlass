package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class SliderLensCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    private var value by mutableFloatStateOf(.5f)
    private var finishes = 0
    private val areas = mutableListOf<Rect>()
    private data class Sample(val refraction: Float = 1f, val prism: Float = 1f,
                              val dark: Boolean = false, val reduced: Boolean = false)

    // Feed the same controlled value and frame timestamps to each reference row.
    private fun compare(vararg rows: Sample, check: () -> Unit) = with(ui) {
        rows.forEach { areas.add(Rect()) }
        runOnUiThread {
            activity.setContent {
                Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEachIndexed { i, row ->
                        val surface = if (row.dark) Color(0xff182234) else Color.White
                        val locate = Modifier.testTag("track$i").background(surface).onGloballyPositioned {
                            val p = it.positionInWindow()
                            val x = p.x.roundToInt()
                            val y = p.y.roundToInt()
                            areas[i].set(x, y, x + it.size.width, y + it.size.height)
                        }
                        GlassControls {
                            GlassEnvironment(reducedMotion = row.reduced, tint = .56f) {
                                GlassOptics(refraction = row.refraction) {
                                    GlassPrism(row.prism) {
                                        LiquidGlassSlider(value, { value = it }, locate, dark = row.dark,
                                            onValueChangeFinished = { finishes++ })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        advance(48L)
        try { check() } finally { mainClock.autoAdvance = true }
    }

    // Let the Android view root process pending input and snapshot changes
    // between vsyncs. Advancing a paused Compose clock in one jump can leave
    // the root at the previous layout for the entire observation window.
    private fun advance(millis: Long) {
        repeat(((millis + 15L) / 16L).toInt()) {
            ui.mainClock.advanceTimeByFrame()
            ui.waitForIdle()
        }
    }

    private fun frame() = ui.runOnIdle {
        val root = ui.activity.window.decorView
        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        try {
            root.draw(Canvas(image))
            areas.map { area ->
                IntArray(area.width() * area.height()).also {
                    image.getPixels(it, 0, area.width(), area.left, area.top, area.width(), area.height())
                }
            }
        } finally { image.recycle() }
    }

    // Ignore small variations from antialiasing. The comparisons need no known
    // color palette and use actual measured control bounds at the test density.
    private fun changed(a: IntArray, b: IntArray, accept: (Int) -> Boolean = { true }): Int {
        assertEquals(a.size, b.size)
        fun delta(i: Int, shift: Int) = abs(((a[i] shr shift) and 255) - ((b[i] shr shift) and 255))
        return a.indices.count { i ->
            a[i] != b[i] && accept(i) && maxOf(delta(i, 0), delta(i, 8), delta(i, 16)) > 2
        }
    }

    @Test fun refractionChangesOnlyTheLocalLensInBothThemes() = compare(
        Sample(refraction = 0f), Sample(), Sample(refraction = 0f, dark = true), Sample(dark = true)
    ) {
        val images = frame()
        for (i in listOf(0, 2)) {
            val area = areas[i]
            val a = images[i]
            val b = images[i+1]
            assertTrue("Missing refraction on row $i", changed(a, b) > area.height() / 4)
            val outside = changed(a, b) { px ->
                abs(px % area.width() - area.width() / 2) > area.height() * .6f
            }
            assertEquals("Refraction leaked along the rail on row $i", 0, outside)
        }
    }

    @Test fun prismSeparatesDuringTravelAndFadesWhenTheThumbSettles() =
        compare(Sample(prism = 0f), Sample()) {
            val start = frame()
            assertEquals(0, changed(start[0], start[1]))
            ui.runOnIdle { value = .91f }
            advance(96L)
            val moving = frame()
            assertTrue("Missing motion-dependent prism", changed(moving[0], moving[1]) > 12)
            advance(1800L)
            val rest = frame()
            assertEquals("Residual color split at rest", 0, changed(rest[0], rest[1]))
        }

    @Test fun reducedMotionDrawsTheDestinationWithoutAnIntermediateRebound() =
        compare(Sample(reduced = true), Sample()) {
            val initial = frame()
            ui.runOnIdle { value = .12f }
            advance(64L)
            val early = frame()
            advance(1800L)
            val settled = frame()
            assertTrue(changed(initial[0], early[0]) > areas[0].width())
            assertEquals(0, changed(early[0], settled[0]))
            assertTrue("Motion control never animated", changed(early[1], settled[1]) > areas[1].width())
        }

    @Test fun pressAndReversedDragKeepOneHitAreaAndOneCompletion() = compare(Sample()) {
        val target = ui.onNodeWithTag("track0").assertHeightIsAtLeast(48.dp)
        val fixed = target.fetchSemanticsNode().boundsInRoot
        val initial = frame().single()
        target.performTouchInput { down(center) }
        advance(144L)
        assertTrue("No press lift", changed(initial, frame().single()) > areas[0].height())
        for (fraction in listOf(.8f, .2f, .5f)) {
            target.performTouchInput { moveTo(Offset(width * fraction, center.y)) }
            advance(32L)
            assertEquals(fixed, target.fetchSemanticsNode().boundsInRoot)
            ui.runOnIdle {
                // The visible rail has an inset at each end.
                assertEquals(fraction, value, .075f)
                assertEquals(0, finishes)
            }
        }
        target.performTouchInput { up() }
        advance(1800L)
        ui.runOnIdle {
            assertEquals(.5f, value, .002f)
            assertEquals(1, finishes)
        }
        assertEquals(fixed, target.fetchSemanticsNode().boundsInRoot)
    }
}

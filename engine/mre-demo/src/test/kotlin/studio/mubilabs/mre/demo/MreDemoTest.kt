package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MreDemoTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tab(label: String) = ui.onNode(
        hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
    )

    @Test fun switchingBackendsPreservesBothControlsOnASoftwareHost() = with(ui) {
        val render = onNodeWithText("Vulkan rendering")
        if (!render.isDisplayed()) render.performScrollTo()
        render.assertIsOn()
        onAllNodesWithText("Canvas").assertCountEquals(2)
        render.performClick().assertIsOff()
        tab("Home").performClick().assertIsSelected()
        val slider = onNodeWithContentDescription("Intensity")
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.42f) }
        render.performClick().assertIsOn()
        waitForIdle()
        onAllNodesWithText("Canvas").assertCountEquals(2)
        tab("Home").assertIsSelected()
        assertEquals(.42f,slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
    }

    @Test fun gridChangesBothSurfacesAndFallbackNeverInventsAnFpsScore() = with(ui) {
        onNodeWithText("Patterns").performClick()
        val y = tab("Search").fetchSemanticsNode().boundsInWindow.center.y
        val slider = onNodeWithContentDescription("Intensity")
        val sy = slider.fetchSemanticsNode().boundsInWindow.center.y
        val waves = capture("waves", y)
        val scale = capture("ticks", sy)
        onNodeWithText("Show grid").performClick()
        onNodeWithText("Show waves").assertExists()
        val grid = capture("grid", y)
        val marks = capture("grid-slider", sy)
        assertTrue(waves.indices.count { waves[it] != grid[it] } > waves.size / 4)
        assertTrue(scale.indices.count { scale[it] != marks[it] } > scale.size / 4)
        tab("Search").assertIsSelected()
        onNodeWithText("Compare Vulkan and Canvas").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Both controls need Vulkan. Toggle rendering to retry.").assertExists()
        onAllNodesWithText("— FPS").assertCountEquals(2)
        capture("comparison", sy)
        Unit
    }

    @Test fun scrollMovesTheJournalBehindStationaryControls() = with(ui) {
        val panel = onNodeWithTag("moving-stage")
        val lens = tab("Search")
        val slider = onNodeWithContentDescription("Intensity")
        val region = lens.fetchSemanticsNode().boundsInWindow
        val sliderBounds = slider.fetchSemanticsNode().boundsInWindow
        val before = capture("journal",region.center.y)
        val sliderBefore = capture("scale-before",sliderBounds.center.y)
        panel.performTouchInput {
            swipe(Offset(center.x, height*.37f), Offset(center.x, height*.06f), 450)
        }
        waitForIdle()
        val after = capture("scrolled",region.center.y)
        val sliderAfter = capture("scale-after",sliderBounds.center.y)
        assertEquals(region, lens.fetchSemanticsNode().boundsInWindow)
        assertEquals(sliderBounds, slider.fetchSemanticsNode().boundsInWindow)
        assertTrue(before.indices.count { before[it] != after[it] } > before.size/6)
        assertTrue(sliderBefore.indices.count { sliderBefore[it] != sliderAfter[it] } > sliderBefore.size/6)
        lens.assertIsSelected()
        onNodeWithText("Reduce motion").performScrollTo().performClick()
        onNodeWithText("Auto pan").assertIsNotEnabled()
        Unit
    }

    @Test fun presetsAndGainsRefreshBothSettledSurfaces() = with(ui) {
        onNodeWithText("Patterns").performClick()
        onNodeWithText("Show grid").performClick()
        val y = tab("Search").fetchSemanticsNode().boundsInWindow.center.y
        val sy = onNodeWithContentDescription("Intensity").fetchSemanticsNode().boundsInWindow.center.y
        val initial = capture("natural",y)
        val initialSlider = capture("natural-thumb",sy)
        onNodeWithText("Vivid").performClick().assertIsSelected()
        val vivid = capture("vivid",y)
        val vividSlider = capture("vivid-thumb",sy)
        assertTrue(initial.indices.count { initial[it] != vivid[it] } > 200)
        assertTrue(initialSlider.indices.count { initialSlider[it] != vividSlider[it] } > 50)
        onNodeWithText("Natural").performClick()
        for ((tabName,name) in listOf("Bend" to "Refraction", "Lens" to "Magnification",
            "RGB" to "Prism RGB", "Stretch" to "Stretch")) {
            onNodeWithText(tabName).performScrollTo().performClick()
            val control = onNodeWithContentDescription("$name strength")
            control.performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
            assertEquals(1.5f,control.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
            control.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
            assertEquals(0f,control.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        }
        onNodeWithText("Natural").performScrollTo().performClick().assertIsSelected()
        tab("Search").assertIsSelected()
        Unit
    }

    @Test fun swipeAndTapSelectOneTabAtATime() {
        val search = tab("Search").assertIsSelected()
        val profile = tab("Profile").assertIsNotSelected()
        val travel = profile.fetchSemanticsNode().boundsInRoot.center -
            search.fetchSemanticsNode().boundsInRoot.center
        search.performTouchInput { swipe(center, center + travel, durationMillis = 260) }
        profile.assertIsSelected()
        search.assertIsNotSelected()
        tab("Home").performTouchInput { click(center) }.assertIsSelected()
        profile.assertIsNotSelected()
        search.assertIsNotSelected()
    }

    @Test fun sliderAcceptsTouchAndAccessibilityInputWithMotionReduced() {
        val slider = ui.onNodeWithContentDescription("Intensity")
        fun progress() = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f..1f, progress().range)
        assertEquals(.65f, progress().current, .001f)
        slider.performTouchInput { swipe(center, Offset(width * .85f, center.y)) }
        assertTrue(progress().current > .8f)
        val reduce = ui.onNode(
            (hasText("Reduce motion") or hasContentDescription("Reduce motion")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)
        )
        if (!reduce.isDisplayed()) reduce.performScrollTo()
        reduce.assertIsOff().performClick().assertIsOn()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
        assertEquals(.25f, progress().current, .001f)
        tab("Profile").performClick().assertIsSelected()
        reduce.performClick().assertIsOff()
        assertEquals(.25f, progress().current, .001f)
    }

    // Save the whole activity for inspection but compare only the navigation band.
    private fun capture(name: String, centerY: Float): IntArray = ui.runOnIdle {
        val view = ui.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(image))
            File("build/mre-$name.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            val half = (44f * view.resources.displayMetrics.density).roundToInt()
            val top = centerY.roundToInt() - half
            IntArray(image.width * half * 2).also {
                image.getPixels(it, 0, image.width, 0, top, image.width, half * 2)
            }
        } finally {
            image.recycle()
        }
    }

    @Test fun liftRedrawsBothEdgesWithoutMovingHitTargetsAndCancelKeepsSearch() {
        val search = tab("Search").assertIsDisplayed().assertIsSelected()
        val bounds = search.fetchSemanticsNode().boundsInWindow
        val rest = capture("light", bounds.center.y)
        ui.mainClock.autoAdvance = false
        try {
            // Cross touch slop, then return the finger to the center while still held.
            search.performTouchInput {
                down(center)
                moveBy(Offset(width * .21f, 0f))
                moveTo(center)
            }
            ui.mainClock.advanceTimeBy(96)
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(400)
            val raised = capture("held", bounds.center.y)
            assertEquals(bounds, search.fetchSemanticsNode().boundsInWindow)
            val edge = rest.size / 6
            for (start in listOf(0, rest.size - edge)) {
                val changed = (start until start + edge).count { rest[it] != raised[it] }
                assertTrue("No lens movement at edge $start", changed > 30)
            }
            search.performTouchInput { cancel() }
            ui.mainClock.advanceTimeBy(1000)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        search.assertIsSelected()
        ui.onNodeWithContentDescription("Switch to dark theme").performClick()
        ui.onNodeWithContentDescription("Switch to light theme").assertIsDisplayed()
        val dark = capture("dark", search.fetchSemanticsNode().boundsInWindow.center.y)
        assertTrue("Theme did not change navigation", rest.indices.count { rest[it] != dark[it] } > rest.size / 4)
        search.assertIsSelected()
    }
}

package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import studio.mubilabs.mre.MreSwitch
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

    @Test fun switchingBackendsPreservesAllControlsOnASoftwareHost() = with(ui) {
        val render = onNodeWithText("Vulkan rendering")
        if (!render.isDisplayed()) render.performScrollTo()
        render.assertIsOn()
        onAllNodesWithText("Canvas").assertCountEquals(3)
        render.performClick().assertIsOff()
        tab("Home").performClick().assertIsSelected()
        val slider = onNodeWithContentDescription("Intensity")
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.42f) }
        render.performClick().assertIsOn()
        waitForIdle()
        onAllNodesWithText("Canvas").assertCountEquals(3)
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
        onNodeWithText("Grid").performClick()
        onNodeWithText("Grid").assertIsOn()
        val grid = capture("grid", y)
        val marks = capture("grid-slider", sy)
        assertTrue(waves.indices.count { waves[it] != grid[it] } > waves.size / 4)
        assertTrue(scale.indices.count { scale[it] != marks[it] } > scale.size / 4)
        tab("Search").assertIsSelected()
        onNodeWithText("Compare Vulkan and Canvas").performScrollTo().assertIsNotEnabled()
        onNodeWithText("All three controls need Vulkan. Toggle rendering to retry.").assertExists()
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
        onNodeWithText("Grid").performClick()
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

    @Test fun switchCommitsOnlyOnReleaseAndCancelsWithoutMovingThePage() = with(ui) {
        onNodeWithText("Patterns").performClick()
        val toggle = onNodeWithText("Grid").assertIsOff().assertIsEnabled()
        val before = toggle.fetchSemanticsNode().boundsInWindow
        toggle.performTouchInput {
            down(center)
            moveBy(Offset(50f, 0f))
            cancel()
        }
        toggle.assertIsOff()
        toggle.performTouchInput {
            down(center)
            moveBy(Offset(52f, 0f))
            moveTo(center)
            up()
        }
        toggle.assertIsOff()
        toggle.performTouchInput { swipe(center, center + Offset(52f, 0f), 220) }
        toggle.assertIsOn()
        assertEquals(before, toggle.fetchSemanticsNode().boundsInWindow)
        onNodeWithText("Grid intensity").assertExists()
        toggle.performTouchInput { swipe(center, center - Offset(52f, 0f), 220) }
        toggle.assertIsOff()
        toggle.performTouchInput { click(center) }
        toggle.assertIsOn()
        onNodeWithContentDescription("Reset controls").performClick()
        onNodeWithText("Auto pan").assertIsOff()
        onNodeWithText("Patterns").performClick()
        toggle.assertIsOff()
        Unit
    }

    @Test fun panSwitchStartsScrollingAndManualPanStopsIt() = with(ui) {
        val toggle = onNodeWithText("Auto pan")
        val stage = onNodeWithTag("moving-stage")
        val y = toggle.fetchSemanticsNode().boundsInWindow.center.y
        mainClock.autoAdvance = false
        try {
            toggle.performTouchInput { swipe(center, center + Offset(50f,0f), 250) }
            mainClock.advanceTimeBy(420)
            toggle.assertIsOn()
            val before = capture("playing", y)
            mainClock.advanceTimeBy(750)
            val after = capture("playing-later", y)
            assertTrue(before.indices.count { before[it] != after[it] } > before.size/4)
            stage.performTouchInput { swipe(Offset(width*.25f,height*.37f), Offset(width*.25f,height*.12f), 360) }
            mainClock.advanceTimeBy(1000)
            toggle.assertIsOff()
        } finally {
            mainClock.autoAdvance = true
        }
        onNodeWithText("Reduce motion").performScrollTo().performClick()
        toggle.performScrollTo().assertIsNotEnabled()
        toggle.performTouchInput { click(center) }
        toggle.assertIsOff()
        Unit
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun standaloneRtlSwitchHonorsDragKeyboardAndOwner() = with(ui) {
        val state = mutableStateOf(false)
        val requests = mutableListOf<Boolean>()
        var accept = true
        runOnUiThread {
            activity.setContent {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MreSwitch(state.value, {
                        requests += it
                        if (accept) state.value = it
                    }, "Photo grid", preferVulkan=false)
                }
            }
        }
        val toggle = onNodeWithContentDescription("Photo grid").assertIsOff()
        toggle.performTouchInput { swipe(center, center - Offset(48f, 0f), 210) }
        toggle.assertIsOn()
        toggle.performSemanticsAction(SemanticsActions.RequestFocus)
        toggle.performKeyInput { pressKey(Key.DirectionRight) }
        toggle.assertIsOff()
        toggle.performKeyInput { pressKey(Key.Spacebar) }
        toggle.assertIsOn()
        toggle.performClick().assertIsOff()
        runOnIdle { accept = false }
        toggle.performTouchInput { click(center) }
        toggle.assertIsOff()
        runOnIdle { assertEquals(listOf(true, false, true, false, true), requests) }
    }

    @Test fun switchLensRespondsToLiveOpticsWithoutATap() = with(ui) {
        onNodeWithText("Patterns").performClick()
        val toggle = onNodeWithText("Grid").performClick().assertIsOn()
        val bounds = toggle.fetchSemanticsNode().boundsInWindow
        val before = capture("switch-natural", bounds.center.y)
        onNodeWithText("Vivid").performClick()
        val after = capture("switch-vivid", bounds.center.y)
        val view = activity.window.decorView
        val d = view.resources.displayMetrics.density
        // Restrict comparisons to the thumb, excluding the switch label and navigation.
        val cx = bounds.right - 28*d
        val rows = before.size / view.width
        val changed = before.indices.count {
            kotlin.math.abs(it % view.width - cx) < 15*d &&
                kotlin.math.abs(it / view.width - rows/2) < 12*d && before[it] != after[it]
        }
        assertTrue("No change inside the settled glass switch", changed > 12)
        toggle.assertIsOn()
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

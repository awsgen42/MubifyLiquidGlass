package studio.mubilabs.glasslab

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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
class NavMotionSettingsTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private val stretch get() = ui.onNodeWithContentDescription("Adjust bubble stretch")
    private val speed get() = ui.onNodeWithContentDescription("Adjust animation speed")

    private fun find(query: String, title: String) = with(ui) {
        onNodeWithContentDescription("Search controls").performClick()
        onNodeWithContentDescription("Find a control").performTextInput(query)
        onNodeWithContentDescription("Jump to $title").assertIsDisplayed().performClick()
        waitForIdle()
        onNodeWithText(title).assertIsDisplayed()
        val target = if (title == "Reduce motion") onNodeWithText(title)
            else onNodeWithContentDescription("Adjust ${title.lowercase()}")
        val bounds = target.assertIsDisplayed().assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top > onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot.bottom)
        assertTrue(bounds.bottom < onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot.top)
    }

    private fun SemanticsNodeInteraction.expect(position: Float, reading: String) {
        assertIsEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, reading))
        assertEquals(position, fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current, .001f)
    }

    private fun SemanticsNodeInteraction.seek(value: Float) {
        performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        ui.waitForIdle()
    }

    private fun stored(key: String) = ui.runOnIdle {
        ui.activity.getSharedPreferences("glass_lab", Context.MODE_PRIVATE).getFloat(key, Float.NaN)
    }

    @Test fun tapAndDragEachSliderIndependentlyAndRestoreOnRecreation() {
        find("width", "Bubble stretch")
        stretch.expect(.6f, "60%")
        speed.expect(1f / 3f, "1×")
        stretch.performTouchInput { click(center) }
        stretch.expect(.5f, "50%")
        stretch.performTouchInput { swipe(center, Offset(1f, center.y), 240L) }
        stretch.expect(0f, "0%")
        assertEquals(0f, stored("bubble_stretch"), 0f)
        assertTrue(stored("animation_speed").isNaN())
        find("rebound", "Animation speed")
        speed.performTouchInput { click(center) }
        speed.expect(.5f, "1.25×")
        speed.performTouchInput { swipe(center, Offset(width - 1f, center.y), 240L) }
        speed.expect(1f, "2×")
        assertEquals(1f, stored("animation_speed"), .001f)
        assertEquals(0f, stored("bubble_stretch"), .001f)
        assertTrue(stored("nav_blur").isNaN())
        assertTrue(stored("glass_bending").isNaN())
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        stretch.expect(0f, "0%")
        speed.expect(1f, "2×")
    }

    @Test fun solidRetainsMotionAndReducedMotionPausesThenResumes() {
        find("reduce", "Reduce motion")
        ui.onNodeWithText("Solid").performClick().assertIsSelected()
        stretch.seek(1f)
        speed.seek(0f)
        stretch.expect(1f, "100%")
        speed.expect(0f, "0.5×")
        val reduce = ui.onNodeWithText("Reduce motion")
        reduce.performTouchInput { click() }.assertIsOn()
        for (slider in listOf(stretch, speed)) {
            slider.assertIsNotEnabled().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
            slider.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Paused by Reduce motion"))
        }
        ui.onNodeWithText("Lens").performClick()
        reduce.performTouchInput { click() }.assertIsOff()
        stretch.expect(1f, "100%")
        speed.expect(0f, "0.5×")
    }

    @Test fun speedReadoutMatchesQuantizedPlaybackAndResetRestoresBoth() {
        find("stretch", "Bubble stretch")
        stretch.seek(.2f)
        speed.seek(.376f)
        speed.expect(.376f, "1.05×")
        assertEquals(.376f, stored("animation_speed"), .001f)
        assertEquals(.2f, stored("bubble_stretch"), .001f)
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.waitForIdle()
        ui.onNodeWithText("Reset").assertIsDisplayed().performTouchInput { click() }
        stretch.expect(.6f, "60%")
        speed.expect(1f / 3f, "1×")
        assertEquals(.6f, stored("bubble_stretch"), .001f)
        assertEquals(1f / 3f, stored("animation_speed"), .001f)
    }

    @Test fun normalizedValuesCoverAllSpeedStepsAndHandleInvalidInput() {
        for (step in 0..30) {
            assertEquals((10 + step) / 20f, navSpeed(step / 30f), 0f)
        }
        assertEquals(.5f, navSpeed(-1f), 0f)
        assertEquals(2f, navSpeed(9f), 0f)
        assertEquals(1f, navSpeed(Float.NaN), 0f)
        assertEquals(0, stretchPercent(.0049f))
        assertEquals(100, stretchPercent(.998f))
        assertEquals(60, stretchPercent(Float.NaN))
    }
}

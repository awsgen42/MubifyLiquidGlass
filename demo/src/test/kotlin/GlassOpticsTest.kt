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
class GlassOpticsTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private val bend get() = ui.onNodeWithContentDescription("Adjust glass bending")
    private val refraction get() = ui.onNodeWithContentDescription("Adjust refraction")

    private fun SemanticsNodeInteraction.expect(percent: Int) {
        assertIsEnabled().assert(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, "$percent%"))
        val value = fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(percent / 100f, value, .001f)
    }

    private fun SemanticsNodeInteraction.seek(value: Float) {
        performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        ui.waitForIdle()
    }

    private fun SemanticsNodeInteraction.paused() {
        assertIsNotEnabled().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
    }

    private fun stored(key: String) = ui.runOnIdle {
        ui.activity.getSharedPreferences("glass_lab", Context.MODE_PRIVATE).getFloat(key, Float.NaN)
    }

    private fun reveal(query: String, title: String) = with(ui) {
        onNodeWithContentDescription("Search controls").performClick()
        onNodeWithContentDescription("Find a control").performTextInput(query)
        onNodeWithContentDescription("Jump to $title").assertIsDisplayed().performClick()
        waitForIdle()
        onNodeWithText(title).assertIsDisplayed()
        val bounds = onNodeWithContentDescription("Adjust ${title.lowercase()}")
            .assertIsDisplayed().assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top > onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot.bottom)
        assertTrue(bounds.bottom < onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot.top)
    }

    @Test fun searchAndGesturesSaveOnlyTheSelectedEffect() {
        reveal("bend", "Glass bending")
        bend.expect(100)
        refraction.expect(100)
        bend.performTouchInput { click(center) }
        bend.expect(50)
        assertEquals(.5f, stored("glass_bending"), .001f)
        refraction.expect(100)
        assertTrue(stored("refraction").isNaN())
        reveal("refract", "Refraction")
        refraction.performTouchInput { click(center) }
        refraction.expect(50)
        refraction.performTouchInput { swipe(center, Offset(1f, center.y), 260L) }
        refraction.expect(0)
        assertEquals(0f, stored("refraction"), .001f)
        assertEquals(.5f, stored("glass_bending"), .001f)
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        bend.expect(50)
        refraction.expect(0)
    }

    @Test fun modeAndMotionPausesKeepIndividualLevels() {
        reveal("bend", "Glass bending")
        bend.seek(.25f)
        refraction.seek(.75f)
        ui.onNodeWithText("Solid").performClick()
        bend.paused()
        refraction.paused()
        ui.onNodeWithText("Blur").performClick()
        bend.expect(25)
        refraction.paused()
        ui.onNodeWithText("Lens").performClick()
        bend.expect(25)
        refraction.expect(75)
        val reduce = ui.onNodeWithText("Reduce motion")
        reduce.performClick().assertIsOn()
        bend.paused()
        refraction.expect(75)
        reduce.performClick().assertIsOff()
        bend.expect(25)
        refraction.expect(75)
    }

    @Test fun resetRestoresBothCalibratedLevels() {
        reveal("refract", "Refraction")
        bend.seek(0f)
        refraction.seek(.45f)
        bend.expect(0)
        refraction.expect(45)
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.waitForIdle()
        ui.onNodeWithText("Reset").assertIsDisplayed().performTouchInput { click() }
        bend.expect(100)
        refraction.expect(100)
        assertEquals(1f, stored("glass_bending"), .001f)
        assertEquals(1f, stored("refraction"), .001f)
    }
}

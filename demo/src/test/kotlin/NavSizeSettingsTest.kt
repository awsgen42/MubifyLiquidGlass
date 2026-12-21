package studio.mubilabs.glasslab

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavSizeSettingsTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private val horizontal get() = ui.onNodeWithContentDescription("Adjust bubble width")
    private val vertical get() = ui.onNodeWithContentDescription("Adjust bubble height")

    private fun show(query: String, title: String, keyboard: Boolean = false) = with(ui) {
        onNodeWithContentDescription("Search controls").performClick()
        val field = onNodeWithContentDescription("Find a control")
        field.performTextInput(query)
        val choice = onNodeWithContentDescription("Jump to $title").assertIsDisplayed()
        if (keyboard) field.performImeAction() else choice.performClick()
        waitForIdle()
        val target = if (title == "Reduce motion") onNodeWithText(title)
            else onNodeWithContentDescription("Adjust ${title.lowercase()}")
        val bounds = target.assertIsDisplayed().assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top > onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot.bottom)
        assertTrue(bounds.bottom < onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot.top)
        if (keyboard) {
            // "width" is also a legacy keyword for stretch. The exact
            // dimension must be the first setting shown by keyboard Search.
            val top = onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top
            assertTrue(top > onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot.bottom)
        }
    }

    private fun stored(key: String) = ui.runOnIdle {
        ui.activity.getSharedPreferences("glass_lab", Context.MODE_PRIVATE).getFloat(key, Float.NaN)
    }

    private fun SemanticsNodeInteraction.expect(fraction: Float, percent: Int) {
        assertIsEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "$percent%"))
        val info = fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(fraction, info.current, .001f)
    }

    private fun SemanticsNodeInteraction.seek(fraction: Float) {
        performSemanticsAction(SemanticsActions.SetProgress) { it(fraction) }
        ui.waitForIdle()
    }

    @Test fun independentSizeGesturesRoundTripAcrossActivityRecreation() {
        show("width", "Bubble width", keyboard = true)
        horizontal.expect(.5f, 100)
        vertical.expect(.5f, 100)
        horizontal.performTouchInput { swipe(center, Offset(1f, center.y), 280L) }
        horizontal.expect(0f, 80)
        vertical.expect(.5f, 100)
        assertEquals(0f, stored("bubble_width"), .001f)
        assertTrue(stored("bubble_height").isNaN())
        show("height", "Bubble height")
        vertical.performTouchInput { click(Offset(width - 1f, center.y)) }
        vertical.expect(1f, 120)
        horizontal.expect(0f, 80)
        assertEquals(1f, stored("bubble_height"), .001f)
        assertTrue(stored("animation_speed").isNaN())
        assertTrue(stored("bubble_stretch").isNaN())
        assertTrue(stored("nav_blur").isNaN())
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        horizontal.expect(0f, 80)
        vertical.expect(1f, 120)
    }

    @Test fun dimensionsRemainAdjustableInSolidAndReducedMotion() {
        show("reduce", "Reduce motion")
        ui.onNodeWithText("Solid").performClick().assertIsSelected()
        ui.onNodeWithText("Reduce motion").performTouchInput { click() }.assertIsOn()
        ui.onNodeWithContentDescription("Adjust bubble stretch").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Adjust animation speed").assertIsNotEnabled()
        horizontal.seek(.75f)
        vertical.seek(.25f)
        horizontal.expect(.75f, 110)
        vertical.expect(.25f, 90)
        ui.onNodeWithText("Lens").performClick().assertIsSelected()
        horizontal.expect(.75f, 110)
        vertical.expect(.25f, 90)
    }

    @Test fun roundedGeometryAndStoredResetMatchTheReadout() {
        show("vertical", "Bubble height")
        horizontal.seek(.621f)
        vertical.seek(.364f)
        horizontal.expect(.621f, 105)
        vertical.expect(.364f, 95)
        assertEquals(.621f, stored("bubble_width"), .001f)
        assertEquals(.364f, stored("bubble_height"), .001f)
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.waitForIdle()
        ui.onNodeWithText("Reset").assertIsDisplayed().performTouchInput { click() }
        horizontal.expect(.5f, 100)
        vertical.expect(.5f, 100)
        assertEquals(.5f, stored("bubble_width"), .001f)
        assertEquals(.5f, stored("bubble_height"), .001f)
    }

    @Test fun scaleMappingKeepsExactCenterAndBounds() {
        for (step in 0..40) assertEquals(80 + step, bubbleSizePercent(step / 40f))
        assertEquals(80, bubbleSizePercent(-1f))
        assertEquals(120, bubbleSizePercent(3f))
        assertEquals(100, bubbleSizePercent(Float.NaN))
        assertEquals(100, bubbleSizePercent(Float.POSITIVE_INFINITY))
    }
}

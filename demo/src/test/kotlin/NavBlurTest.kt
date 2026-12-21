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
class NavBlurTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private val nav get() = ui.onNodeWithContentDescription("Adjust nav blur")
    private val bubble get() = ui.onNodeWithContentDescription("Adjust bubble blur")

    private fun SemanticsNodeInteraction.progress() =
        fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun savedRadius(key: String) = ui.runOnIdle {
        ui.activity.getSharedPreferences("glass_lab", Context.MODE_PRIVATE)
            .getFloat(key, Float.NaN)
    }

    private fun SemanticsNodeInteraction.expect(fraction: Float, reading: String) {
        assertIsEnabled().assert(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, reading))
        assertEquals(fraction, progress(), .001f)
    }

    private fun SemanticsNodeInteraction.seek(fraction: Float) {
        performSemanticsAction(SemanticsActions.SetProgress) { it(fraction) }
        ui.waitForIdle()
    }

    private fun reveal(title: String = "Nav blur") = with(ui) {
        onNodeWithContentDescription("Search controls").performClick()
        onNodeWithContentDescription("Find a control").performTextInput(title.substringBefore(' '))
        val other = if (title == "Nav blur") "Bubble blur" else "Nav blur"
        onNodeWithContentDescription("Jump to $other").assertDoesNotExist()
        onNodeWithContentDescription("Jump to $title").assertIsDisplayed().performClick()
        waitForIdle()
        onNodeWithText(title).assertIsDisplayed()
        val slider = onNodeWithContentDescription("Adjust ${title.lowercase()}")
        val area = slider.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val header = onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot
        val dock = onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot
        assertTrue("$title must be reachable between floating bars",
            area.top > header.bottom && area.bottom < dock.top)
    }

    @Test fun searchTapAndDragChangeOnlyNavBlur() {
        reveal()
        nav.expect(.25f, "3 dp")
        bubble.expect(0f, "0 dp")
        val clarity = ui.onNodeWithContentDescription("Adjust clarity")
        val tint = ui.onNodeWithContentDescription("Adjust tint")
        val beforeClarity = clarity.progress()
        val beforeTint = tint.progress()
        nav.performTouchInput { click(center) }
        nav.expect(.5f, "6 dp")
        nav.performTouchInput { swipe(center, Offset(width - 1f, center.y), 240L) }
        nav.expect(1f, "12 dp")
        assertEquals(1f, savedRadius("nav_blur"), .001f)
        nav.performTouchInput { swipe(Offset(width - 1f,center.y), Offset(1f,center.y), 280L) }
        nav.expect(0f, "0 dp")
        assertEquals(0f, savedRadius("nav_blur"), .001f)
        bubble.expect(0f, "0 dp")
        assertTrue(savedRadius("bubble_blur").isNaN())
        assertEquals(beforeClarity, clarity.progress(), 0f)
        assertEquals(beforeTint, tint.progress(), 0f)
    }

    @Test fun bubbleCanBeBlurredAndClearedWhileTrackStaysSoft() {
        reveal("Bubble blur")
        bubble.performTouchInput { click(center) }
        bubble.expect(.5f, "6 dp")
        assertEquals(.5f, savedRadius("bubble_blur"), .001f)
        nav.expect(.25f, "3 dp")
        bubble.performTouchInput { swipe(center, Offset(1f,center.y), 240L) }
        bubble.expect(0f, "0 dp")
        assertEquals(0f, savedRadius("bubble_blur"), .001f)
        nav.expect(.25f, "3 dp")
        assertTrue(savedRadius("nav_blur").isNaN())
    }

    @Test fun solidPausesBothAndReducedMotionAllowsReset() {
        reveal()
        nav.seek(.5f)
        bubble.seek(.125f)
        ui.onNodeWithText("Solid").performClick()
        for (slider in listOf(nav, bubble)) {
            slider.assertIsNotEnabled().assert(SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription, "Unavailable in Solid mode"))
            slider.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
        }
        ui.onNodeWithText("Blur").performClick()
        nav.expect(.5f, "6 dp")
        bubble.expect(.125f, "1.5 dp")
        ui.onNodeWithText("Lens").performClick()
        nav.expect(.5f, "6 dp")
        bubble.expect(.125f, "1.5 dp")
        val reduce = ui.onNodeWithText("Reduce motion")
        reduce.performClick().assertIsOn()
        nav.seek(1f)
        nav.expect(1f, "12 dp")
        bubble.expect(.125f, "1.5 dp")
        // performScrollTo can leave the button under the floating header.
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.waitForIdle()
        val reset = ui.onNodeWithText("Reset").assertIsDisplayed()
        assertTrue(reset.fetchSemanticsNode().boundsInRoot.top >
            ui.onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot.bottom)
        reset.performTouchInput { click() }
        nav.expect(.25f, "3 dp")
        bubble.expect(0f, "0 dp")
        assertEquals(.25f, savedRadius("nav_blur"), .001f)
        assertEquals(0f, savedRadius("bubble_blur"), .001f)
        reduce.assertIsOn()
    }

    @Test fun explicitZeroAndIndependentBubbleRadiusSurviveActivityRecreation() {
        reveal()
        nav.seek(0f)
        bubble.seek(.75f)
        nav.expect(0f, "0 dp")
        bubble.expect(.75f, "9 dp")
        assertEquals(0f, savedRadius("nav_blur"), .001f)
        assertEquals(.75f, savedRadius("bubble_blur"), .001f)
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        nav.expect(0f, "0 dp")
        bubble.expect(.75f, "9 dp")
    }
}

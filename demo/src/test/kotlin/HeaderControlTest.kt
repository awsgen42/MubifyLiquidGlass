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
class HeaderControlTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private val header get() = ui.onNodeWithContentDescription("Adjust header blur")
    private val nav get() = ui.onNodeWithContentDescription("Adjust nav blur")
    private val bubble get() = ui.onNodeWithContentDescription("Adjust bubble blur")

    private fun saved() = ui.runOnIdle {
        ui.activity.getSharedPreferences("glass_lab", Context.MODE_PRIVATE)
            .getFloat("header_blur", Float.NaN)
    }

    private fun SemanticsNodeInteraction.expect(value: Float, reading: String) {
        assertIsEnabled().assert(SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, reading))
        val info = fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(value, info.current, .001f)
    }

    private fun SemanticsNodeInteraction.seek(value: Float) {
        performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        ui.waitForIdle()
    }

    private fun checkReachable() = with(ui) {
        waitForIdle()
        val label = onNodeWithText("Header blur").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val slider = header.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(label.top > onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot.bottom)
        assertTrue(slider.bottom < onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot.top)
    }

    @Test fun titleRevealsHeaderBlurAndDragOnlyChangesTheHeader() {
        ui.onNodeWithText("Mubify Glass").performClick()
        checkReachable()
        header.expect(0f, "0 dp")
        header.performTouchInput { click(center) }
        header.expect(.5f, "6 dp")
        header.performTouchInput { swipe(center, Offset(width - 1f, center.y), 260L) }
        header.expect(1f, "12 dp")
        assertEquals(1f, saved(), .001f)
        header.performTouchInput { swipe(Offset(width - 1f, center.y), Offset(1f, center.y), 280L) }
        header.expect(0f, "0 dp")
        assertEquals(0f, saved(), .001f)
        nav.expect(.25f, "3 dp")
        bubble.expect(0f, "0 dp")
    }

    @Test fun searchAndAccessibilityPreserveThreeDistinctRadiiAfterRecreation() {
        ui.onNodeWithContentDescription("Search controls").performClick()
        ui.onNodeWithContentDescription("Find a control").performTextInput("header")
        ui.onNodeWithContentDescription("Jump to Header blur").assertIsDisplayed().performClick()
        checkReachable()
        header.seek(.625f)
        nav.seek(.75f)
        bubble.seek(.125f)
        assertEquals(.625f, saved(), .001f)
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        header.expect(.625f, "7.5 dp")
        nav.expect(.75f, "9 dp")
        bubble.expect(.125f, "1.5 dp")
    }

    @Test fun solidTemporarilyDisablesHeaderBlurAndResetRestoresClearGlass() {
        ui.onNodeWithText("Mubify Glass").performClick()
        checkReachable()
        header.seek(.5f)
        ui.onNodeWithText("Solid").performClick().assertIsSelected()
        header.assertIsNotEnabled().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
        assertEquals(.5f, saved(), .001f)
        ui.onNodeWithText("Blur").performClick().assertIsSelected()
        header.expect(.5f, "6 dp")
        ui.onNodeWithText("Lens").performClick().assertIsSelected()
        header.expect(.5f, "6 dp")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.waitForIdle()
        ui.onNodeWithText("Reset").assertIsDisplayed().performTouchInput { click() }
        header.expect(0f, "0 dp")
        assertEquals(0f, saved(), .001f)
    }
}

package studio.mubilabs.glasslab

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import androidx.compose.ui.geometry.Offset
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h760dp")
class GlassLabTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()
    // LazyColumn extends behind the glass dock. Scroll a little farther
    // than performScrollTo() so the entire row is clear of the dock before tapping.
    private fun showMotionSettings() = with(compose) {
        val list = onNode(hasScrollToIndexAction())
        val row = onNodeWithText("Reduce motion").performScrollTo()
        waitForIdle()
        val nav = onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot
        val overlap = row.fetchSemanticsNode().boundsInRoot.bottom - nav.top + nav.height * .35f
        if (overlap > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap) }
        waitForIdle()
        val toggle = onNodeWithText("Reduce motion").fetchSemanticsNode().boundsInRoot
        val dock = onNodeWithText("Lens").fetchSemanticsNode().boundsInRoot
        assertTrue("Switch must be above floating dock", toggle.bottom < dock.top)
    }

    // The shape strip and Reset are above the viewport once motion settings are visible.
    private fun showTopSettings() = with(compose) {
        onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        waitForIdle()
        onNodeWithText("Orb").assertIsDisplayed()
        onNodeWithText("Reset").assertIsDisplayed()
    }

    @Test fun changeModesAndTheme() = with(compose) {
        onNodeWithText("Lens").assertIsSelected()
        onNodeWithText("Solid").performClick()
        onNodeWithText("Solid surface").assertIsDisplayed()
        onNodeWithText("Blur").performClick()
        onNodeWithText("Blur").assertIsSelected()
        onNodeWithContentDescription("Use dark theme").performClick()
        onNodeWithContentDescription("Use light theme").assertIsDisplayed().performClick()
        onNodeWithText("Lens").performClick()
        onNodeWithText("Lens").assertIsSelected()
        Unit
    }
    @Test fun scrollKeepsPanels() = with(compose) {
        onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        onNodeWithText("Grid test").assertIsDisplayed()
        onNodeWithText("Mubify Glass").assertIsDisplayed()
        onNodeWithText("Lens").assertIsDisplayed()
        Unit
    }

    @Test fun tapCyclesShapesAndRemembersSelection() = with(compose) {
        val lens = onNodeWithContentDescription("Change lens shape")
        onNodeWithText("Orb").assertIsSelected()
        val orb = lens.fetchSemanticsNode().boundsInRoot
        lens.performTouchInput { click() }
        onNodeWithText("Pill").assertIsSelected()
        val pill = lens.fetchSemanticsNode().boundsInRoot
        assertTrue(pill.width > orb.width && pill.height < orb.height)
        lens.performClick()
        onNodeWithText("Tile").assertIsSelected()
        onNodeWithText("Blur").performClick()
        onNodeWithText("Tile").assertIsSelected()
        lens.performClick()
        onNodeWithText("Orb").assertIsSelected()
        Unit
    }

    @Test fun lensMovesAndSettlesOnRelease() = with(compose) {
        val lens = onNodeWithContentDescription("Change lens shape")
        val before = lens.fetchSemanticsNode().boundsInRoot
        lens.performTouchInput {
            down(center)
            moveBy(Offset(width * .25f, 0f))
            moveBy(Offset(width * .18f, 0f))
        }
        waitForIdle()
        val during = lens.fetchSemanticsNode().boundsInRoot
        assertTrue("Lens must follow drag", during.center.x > before.center.x + 5f)
        assertTrue("Drag stretches lens", during.width > before.width)
        lens.performTouchInput { up() }
        waitForIdle()
        val after = lens.fetchSemanticsNode().boundsInRoot
        assertEquals(before.center.x, after.center.x, 1.01f)
        assertEquals(before.width, after.width, 1.01f)
        onNodeWithText("Orb").assertIsSelected()
        Unit
    }

    @Test fun dragThroughSelectorCells() = with(compose) {
        onNodeWithText("Orb").performTouchInput { swipe(center, center + Offset(width * 2f, 0f)) }
        onNodeWithText("Tile").assertIsSelected()
        onNodeWithText("Lens").performTouchInput { swipe(center, center + Offset(width * 2f, 0f)) }
        onNodeWithText("Solid").assertIsSelected()
        onNodeWithText("Tile").assertIsSelected()
        onNodeWithContentDescription("Adjust tint").assertIsNotEnabled()
        Unit
    }

    @Test fun motionToggleAndSolidAreIndependent() = with(compose) {
        showMotionSettings()
        val reduced = onNodeWithText("Reduce motion")
        reduced.assertIsOff().performClick().assertIsOn()
        onNodeWithText("Tilt reflections").assertIsNotEnabled()
        showTopSettings()
        onNodeWithText("Pill").performClick().assertIsSelected()
        onNodeWithText("Solid").performClick()
        onNodeWithText("Solid surface").assertIsDisplayed()
        showMotionSettings()
        reduced.assertIsOn().performClick().assertIsOff()
        onNodeWithText("Tilt reflections").assertIsNotEnabled()
        Unit
    }

    @Test fun backdropsAndResetRespectMotionPreference() = with(compose) {
        val art = onNodeWithContentDescription("Change backdrop")
        fun isBackdrop(label: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label)
        art.assert(isBackdrop("Waves")).performClick().assert(isBackdrop("Type"))
        onNodeWithText("Mubify").assertIsDisplayed()
        art.performClick().assert(isBackdrop("Grid"))
        showMotionSettings()
        onNodeWithText("Reduce motion").performClick().assertIsOn()
        showTopSettings()
        onNodeWithText("Tile").performClick().assertIsSelected()
        onNodeWithText("Solid").performClick().assertIsSelected()
        onNodeWithContentDescription("Adjust clarity").assertIsNotEnabled()
        onNodeWithText("Reset").performClick()
        art.assert(isBackdrop("Waves"))
        onNodeWithText("Reduce motion").assertIsOn()
        onNodeWithText("Lens").assertIsSelected()
        onNodeWithText("Orb").assertIsSelected()
        onNodeWithText("Frame check").performScrollTo().assertIsDisplayed()
        Unit
    }

    @Test fun prismResetAndMotionPausePreserveIntent() = with(compose) {
        val prism = onNodeWithContentDescription("Adjust Prism RGB")
        fun reading() = prism.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        onNodeWithText("Solid").performClick()
        prism.assertIsEnabled()
        assertEquals(.78f, reading(), .001f)
        prism.performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
        showMotionSettings()
        onNodeWithText("Reduce motion").performClick()
        prism.assertIsNotEnabled()
        prism.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,
            "Paused by Reduce motion"))
        onNodeWithText("Reduce motion").performClick()
        prism.assertIsEnabled()
        assertEquals(.25f, reading(), .001f)
        showTopSettings()
        onNodeWithText("Reset").performClick()
        assertEquals(.78f, reading(), .001f)
        Unit
    }
}

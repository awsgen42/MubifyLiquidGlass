package studio.mubilabs.glasslab

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h760dp")
class ControlFinderTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    private fun search() = with(ui) {
        onNodeWithContentDescription("Search controls").assertWidthIsAtLeast(62.dp)
            .assertHeightIsAtLeast(62.dp).assertIsEnabled().performClick()
        // Dialog has its own Android window. Its semantics can already be in
        // the tree before its first window layout and focus transfer finish.
        val field = onNodeWithContentDescription("Find a control")
        waitForIdle()
        field.assertIsDisplayed()
    }

    @Test fun filtersAndJumpsToTheRightSwitchWithoutChangingItsSetting() = with(ui) {
        search().performTextInput("animation")
        onNodeWithContentDescription("Jump to Prism RGB").assertDoesNotExist()
        onNodeWithContentDescription("Jump to Reduce motion").assertIsDisplayed().performClick()
        waitForIdle()
        onNodeWithContentDescription("Find a control").assertDoesNotExist()
        val row = onNodeWithText("Reduce motion").assertIsOff().assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val header = onNodeWithText("Mubify Glass").fetchSemanticsNode().boundsInRoot
        val dock = onNodeWithText("Lens").assertIsSelected().fetchSemanticsNode().boundsInRoot
        assertTrue("Target hidden by floating controls", row.top > header.bottom && row.bottom < dock.top)
    }

    @Test fun handlesNoMatchesAndFindsControlsAfterScrollingToTheEnd() = with(ui) {
        onNodeWithContentDescription("Use dark theme").performClick()
        search().performTextInput("xyzzy")
        onNodeWithText("No matching controls").assertIsDisplayed()
        onNodeWithContentDescription("Close search").performClick()
        onNodeWithContentDescription("Find a control").assertDoesNotExist()
        search().performTextInput("grid")
        onNodeWithContentDescription("Jump to Grid test").performClick()
        waitForIdle()
        onNodeWithText("Grid test").assertIsDisplayed()
        search().performTextInput("rgb")
        onNodeWithContentDescription("Jump to Prism RGB").performClick()
        waitForIdle()
        onNodeWithContentDescription("Prism effect").assertIsDisplayed().assertIsOn()
        onNodeWithContentDescription("Use light theme").assertIsOn()
        Unit
    }
}

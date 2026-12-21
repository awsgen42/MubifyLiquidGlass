package studio.mubilabs.glass.example

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Runs with the packaged AAR on the classpath and no Glass Lab dependencies. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EclipseTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun editsSurviveRecreationAndResetFromTheMenu() = with(ui) {
        onNodeWithText("Eclipse").assertIsDisplayed()
        onNodeWithText("Reduce motion").assertIsOff().performClick()
        onNodeWithText("Ember").performClick()
        onNodeWithContentDescription("Glow")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(.8f) }
        onNodeWithText("80%").assertIsDisplayed()
        activityRule.scenario.recreate()
        onNodeWithText("Ember").assertIsSelected()
        onNodeWithText("80%").assertIsDisplayed()
        onNodeWithText("Options").performClick()
        onNodeWithText("Reset artwork").assertIsDisplayed().performClick()
        onNodeWithText("Reset artwork").assertDoesNotExist()
        onNodeWithText("Ocean").assertIsSelected()
        onNodeWithText("65%").assertIsDisplayed()
        onNodeWithText("Reduce motion").assertIsOn()
        Unit
    }
}

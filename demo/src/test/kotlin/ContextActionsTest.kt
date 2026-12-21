package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContextActionsTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()

    private val lens get() = compose.onNodeWithContentDescription("Change lens shape")
    private val scrim get() = compose.onNodeWithContentDescription("Dismiss menu")
    private fun SemanticsNodeInteraction.tap() = assertIsDisplayed().performTouchInput { click() }

    private fun openOptions() {
        compose.onNodeWithContentDescription("Glass options").tap()
        compose.waitForIdle()
        scrim.assertExists()
        compose.onNodeWithText("Next shape").assertIsDisplayed()
    }

    private fun assertDismissed() {
        compose.waitForIdle()
        scrim.assertDoesNotExist()
        compose.onNodeWithText("Next shape").assertDoesNotExist()
    }

    private fun choose(action: String) {
        compose.onNodeWithText(action).tap()
        assertDismissed()
    }

    private fun assertBackdrop(expected: String) {
        compose.onNodeWithContentDescription("Change backdrop")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))
    }

    private fun prism() = compose.onNodeWithContentDescription("Adjust Prism RGB")
        .fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun captureMenu() {
        val image = compose.runOnIdle {
            val view = compose.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                view.draw(Canvas(it))
            }
        }
        try {
            val file = File("build/context-menu.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            image.recycle()
        }
    }

    @Test fun longPressOpensMenuAndBackPreservesTapBehavior() {
        // A bitmap canvas cannot execute Android's hardware RenderEffect.
        // Keep interaction tests below in automatic Lens / Blur routing.
        compose.onNodeWithText("Solid").performClick().assertIsSelected()
        compose.onNodeWithText("Orb").assertIsSelected()
        lens.performTouchInput { longClick() }
        compose.waitForIdle()
        scrim.assertExists()
        listOf("Next shape", "Next backdrop", "Disable prism", "Reset glass").forEach {
            compose.onNodeWithText(it).assertIsDisplayed()
        }
        captureMenu()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertDismissed()
        compose.onNodeWithText("Orb").assertIsSelected()
        lens.tap()
        compose.onNodeWithText("Pill").assertIsSelected()
        assertDismissed()
    }

    @Test fun ellipsisAndOutsideTapLeaveSelectionIntact() {
        openOptions()
        // Tap near the far lower left rather than the menu at center or top.
        scrim.performTouchInput { click(Offset(width * .04f, height * .90f)) }
        assertDismissed()
        compose.onNodeWithText("Orb").assertIsSelected()
        assertBackdrop("Waves")
        openOptions()
        choose("Next shape")
        compose.onNodeWithText("Pill").assertIsSelected()
    }

    @Test fun backdropPrismAndResetUpdateTheUnderlyingControls() {
        val initial = prism()
        assertEquals(.78f, initial, .001f)
        openOptions()
        choose("Next backdrop")
        assertBackdrop("Type")
        openOptions()
        choose("Disable prism")
        assertEquals(0f, prism(), .001f)
        openOptions()
        choose("Enable prism")
        assertEquals(initial, prism(), .001f)

        compose.onNodeWithText("Tile").tap()
        compose.onNodeWithText("Tile").assertIsSelected()
        compose.onNodeWithText("Solid").tap()
        compose.onNodeWithText("Solid").assertIsSelected()
        openOptions()
        choose("Disable prism")
        openOptions()
        choose("Reset glass")
        compose.onNodeWithText("Orb").assertIsSelected()
        compose.onNodeWithText("Lens").assertIsSelected()
        assertBackdrop("Waves")
        assertEquals(initial, prism(), .001f)
    }

    @Test fun switchAndMenuShareOneSavedPrismIntensity() {
        val toggle = compose.onNodeWithContentDescription("Prism effect")
        val slider = compose.onNodeWithContentDescription("Adjust Prism RGB")
        slider.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(.42f) }
        toggle.assertIsOn().tap()
        toggle.assertIsOff()
        assertEquals(0f, prism(), .001f)
        openOptions()
        choose("Enable prism")
        assertEquals(.42f, prism(), .001f)
        toggle.assertIsOn()
        openOptions()
        choose("Disable prism")
        toggle.assertIsOff().tap()
        assertEquals(.42f, prism(), .001f)
        compose.onNodeWithText("Reset").tap()
        assertEquals(.78f, prism(), .001f)
    }

    @Test fun themeButtonAndPrismAreIndependent() {
        val toggle = compose.onNodeWithContentDescription("Prism effect")
        toggle.assertIsOn().tap()
        compose.onNodeWithContentDescription("Use dark theme").assertIsOff().tap()
        compose.onNodeWithContentDescription("Use light theme").assertIsOn()
        toggle.assertIsOff().tap()
        assertEquals(.78f, prism(), .001f)
        compose.onNodeWithContentDescription("Use light theme").tap()
        compose.onNodeWithContentDescription("Use dark theme").assertIsOff()
        toggle.assertIsOn()
    }
}

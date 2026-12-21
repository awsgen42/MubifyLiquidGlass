package studio.mubilabs.glasslab

import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.mubilabs.glass.live.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h760dp")
class TouchControlsTest {
    @get:Rule val compose = createAndroidComposeRule<LabActivity>()
    private val calls = mutableListOf<Boolean>()
    private var checked by mutableStateOf(false)
    private var enabled by mutableStateOf(true)

    private fun update(value: Boolean) {
        calls.add(value)
        checked = value
    }

    private fun mount(content: @Composable () -> Unit) {
        compose.runOnUiThread {
            compose.activity.setContent {
                Column(Modifier.fillMaxSize().padding(24.dp)) { content() }
            }
        }
    }

    @Composable private fun TestSwitch() {
        LiquidGlassSwitch(checked, ::update, Modifier.testTag("switch"), enabled = enabled)
    }

    private fun target(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed()
        .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)

    private fun SemanticsNodeInteraction.tap() = performTouchInput { click(center) }
    private fun SemanticsNodeInteraction.drag(right: Boolean) = performTouchInput {
        val a = Offset(width * .16f, center.y)
        val b = Offset(width * .84f, center.y)
        if (right) swipe(a, b, 180L) else swipe(b, a, 180L)
    }

    @Test fun switchTapAndAccessibilityCommitOnceAndDisabledIgnoresTouch() {
        mount { TestSwitch() }
        val control = target("switch")
        control.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        control.assertIsOff().tap().assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { enabled = false }
        control.assertIsNotEnabled().tap().drag(true).assertIsOff()
        compose.runOnIdle { assertEquals(listOf(true, false), calls) }
    }

    @Test fun thumbDragsCommitBothDirectionsAndCancelDoesNotCommit() {
        mount { TestSwitch() }
        val control = target("switch")
        control.drag(true).assertIsOn().drag(false).assertIsOff()
        control.performTouchInput {
            down(Offset(width * .16f, center.y))
            moveTo(center)
            moveTo(Offset(width * .84f, center.y))
            cancel()
        }
        control.assertIsOff()
        compose.runOnIdle { assertEquals(listOf(true, false), calls) }
    }

    @Test fun rtlSwitchMirrorsDragDirection() {
        mount {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                TestSwitch()
            }
        }
        target("switch").drag(false).assertIsOn().drag(true).assertIsOff()
        compose.runOnIdle { assertEquals(listOf(true, false), calls) }
    }

    @Test fun secondTapDuringSpringUsesUpdatedState() {
        mount { TestSwitch() }
        val control = target("switch")
        compose.mainClock.autoAdvance = false
        try {
            control.tap()
            compose.mainClock.advanceTimeBy(48L)
            control.assertIsOn().tap()
            compose.mainClock.advanceTimeBy(48L)
            control.assertIsOff()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertEquals(listOf(true, false), calls) }
    }

    @Test fun verticalSwipeOnSwitchScrollsTheParentWithoutToggling() {
        val scroll = ScrollState(0)
        mount {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Spacer(Modifier.height(200.dp))
                TestSwitch()
                Spacer(Modifier.height(900.dp))
            }
        }
        target("switch").performTouchInput {
            swipe(center, center - Offset(0f, height * 2f), 250L)
        }
        compose.runOnIdle {
            assertTrue("Parent never scrolled", scroll.value > 0)
            assertTrue(calls.isEmpty())
        }
    }

    @Test fun momentaryAndToggleButtonsHonorTheirStatesAndMinimumHitAreas() {
        var count = 0
        mount {
            LiquidGlassButton({ count++ }, Modifier.testTag("action"), enabled = enabled) {
                BasicText("Go")
            }
            LiquidGlassToggleButton(checked, ::update, Modifier.testTag("toggle"), enabled = enabled) {
                BasicText("A")
            }
        }
        val action = target("action")
        val toggle = target("toggle")
        action.tap().performClick()
        toggle.assertIsOff().tap().assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { enabled = false }
        action.assertIsNotEnabled().tap()
        toggle.assertIsNotEnabled().tap().assertIsOff()
        compose.runOnIdle {
            assertEquals(2, count)
            assertEquals(listOf(true, false), calls)
        }
    }
}

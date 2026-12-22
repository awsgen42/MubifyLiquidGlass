package studio.mubilabs.mre.demo

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.mre.MreFloatingToolbar
import studio.mubilabs.mre.MreToast
import studio.mubilabs.mre.MreToolbarAction

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeedbackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun repeatedMessageGetsItsOwnTimeout() = with(ui) {
        val message = mutableStateOf<String?>("Saved")
        val event = mutableStateOf(1L)
        var dismissals = 0
        runOnUiThread {
            activity.setContent {
                // A fixed clock independent of platform accessibility preferences.
                CompositionLocalProvider(LocalAccessibilityManager provides null) {
                    MreToast(message.value, { dismissals++; message.value = null },
                        reducedMotion = true, durationMillis = 2000L, eventId = event.value)
                }
            }
        }
        onNodeWithText("Saved").assertExists()
        mainClock.advanceTimeBy(1200L)
        runOnIdle { event.value = 2L }
        onNodeWithText("Saved").assertExists()
        // The first deadline has passed, but the replacement has time left.
        mainClock.advanceTimeBy(1200L)
        onNodeWithText("Saved").assertExists()
        runOnIdle { assertEquals(0, dismissals) }
        mainClock.advanceTimeBy(1200L)
        onNodeWithText("Saved").assertDoesNotExist()
        runOnIdle { assertEquals(1, dismissals) }
    }

    @Test fun actionDismissesOnceAndDoesNotEraseTheNextMessage() = with(ui) {
        val message = mutableStateOf<String?>("Archived")
        val calls = mutableListOf<String>()
        runOnUiThread {
            activity.setContent {
                val canUndo = message.value == "Archived"
                MreToast(message.value, { calls.add("dismiss"); message.value = null },
                    actionLabel = if (canUndo) "Undo" else null,
                    onAction = if (canUndo) ({
                        calls.add("undo")
                        message.value = "Restored"
                    }) else null,
                    reducedMotion = true, durationMillis = if (canUndo) 1500L else 6000L)
            }
        }
        onNodeWithText("Undo").performClick()
        onNodeWithText("Undo").assertDoesNotExist()
        mainClock.advanceTimeBy(2100L)
        onNodeWithText("Restored").assertExists()
        runOnIdle { assertEquals(listOf("dismiss", "undo"), calls) }
    }

    @Test fun toolbarIgnoresDisabledTapsAndResizesAsToolsChange() = with(ui) {
        val expanded = mutableStateOf(false)
        val calls = mutableListOf<String>()
        runOnUiThread {
            activity.setContent {
                val tools = listOf(
                    MreToolbarAction("Locked", enabled = false, onClick = { calls.add("locked") }) {},
                    MreToolbarAction("Expand", active = expanded.value, onClick = {
                        expanded.value = !expanded.value
                    }) {},
                    MreToolbarAction("Crop", onClick = { calls.add("crop") }) {},
                    MreToolbarAction("Share", onClick = { calls.add("share") }) {},
                    MreToolbarAction("Export", onClick = { calls.add("export") }) {}
                )
                Box(Modifier.fillMaxSize()) {
                    MreFloatingToolbar(tools.take(if (expanded.value) 5 else 3),
                        Modifier.testTag("rail"), reducedMotion = true)
                }
            }
        }
        val rail = onNodeWithTag("rail")
        val width = rail.fetchSemanticsNode().boundsInWindow.width
        onNodeWithContentDescription("Locked").assertIsNotEnabled().performTouchInput { click(center) }
        val expand = onNodeWithContentDescription("Expand")
        expand.assertIsNotSelected().performClick().assertIsSelected()
        assertTrue(rail.fetchSemanticsNode().boundsInWindow.width > width)
        onNodeWithContentDescription("Export").assertIsDisplayed().performClick()
        expand.performClick()
        onNodeWithContentDescription("Export").assertDoesNotExist()
        assertEquals(width, rail.fetchSemanticsNode().boundsInWindow.width, 1f)
        runOnIdle { assertEquals(listOf("export"), calls) }
    }
}

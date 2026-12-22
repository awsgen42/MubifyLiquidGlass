package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.WindowManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
import studio.mubilabs.mre.MreDropdownMenu
import studio.mubilabs.mre.MreMenuItem
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuStudioTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @org.junit.Before fun selectMenus() {
        ui.onNodeWithText("Menus").performClick()
    }

    // A focusable Android popup is a separate window. Draw each attached
    // panel at its WindowManager position on the activity's actual canvas.
    private fun capture(name: String) = ui.runOnIdle {
        val root = ui.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            for (panel in WindowInspector.getGlobalWindowViews()) {
                val lp = panel.layoutParams as? WindowManager.LayoutParams ?: continue
                if (panel === root || !panel.isAttachedToWindow ||
                    lp.type != WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL) continue
                val checkpoint = canvas.save()
                canvas.translate(lp.x.toFloat(),lp.y.toFloat())
                panel.draw(canvas)
                canvas.restoreToCount(checkpoint)
            }
            File("build/mre-phase05-$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))
            }
        } finally { bitmap.recycle() }
    }

    @Test fun dropdownChangesTheLightAndRetainsSelection() = with(ui) {
        onNodeWithText("Menus").assertIsSelected()
        capture("scene")
        val open = onNodeWithContentDescription("Choose light")
        open.performClick()
        onNodeWithText("Day").assertIsNotSelected()
        capture("dropdown")
        onNodeWithText("Day").performClick()
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithText("Day").assertExists()
        open.performClick()
        onNode(hasText("Day") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .assertIsSelected()
        onNodeWithText("Dusk").performClick()
        onNodeWithText("Dusk").assertExists()
        Unit
    }

    @Test fun longPressAndOverflowShareTheSameActions() = with(ui) {
        onNodeWithTag("alpine-scene").performTouchInput {
            longClick(Offset(width*.21f, height*.20f))
        }
        onNodeWithText("Add favorite").assertHasClickAction()
        capture("context")
        onNodeWithText("Add favorite").performClick()
        onNodeWithText("FAVORITE").assertExists()
        val more = onNodeWithContentDescription("Scene actions")
        more.performClick()
        onNodeWithText("Remove favorite").assertExists()
        onNodeWithText("Show grid").performClick()
        more.performClick()
        onNodeWithText("Hide grid").assertExists()
        onNodeWithText("Next light").performClick()
        onNodeWithText("Day").assertExists()
        more.performClick()
        onNodeWithText("Reset scene").performClick()
        onNodeWithText("FAVORITE").assertDoesNotExist()
        onNodeWithText("Dawn").assertExists()
        Unit
    }

    @Test fun popoverKeepsChangesUntilResetAndClosesWithDone() = with(ui) {
        onNodeWithContentDescription("Switch to dark theme").performClick()
        onNodeWithContentDescription("Choose light").performClick()
        onNodeWithText("Dusk").performClick()
        val info = onNodeWithContentDescription("View options")
        info.performClick()
        onNodeWithText("Show title").assertIsOn().performClick().assertIsOff()
        onNodeWithText("Zoom in").performClick().assertIsOn()
        capture("popover")
        onNodeWithText("Done").performClick()
        onNodeWithText("Alpine Lake").assertDoesNotExist()
        onNodeWithContentDescription("Reset controls").performClick()
        onNodeWithText("Alpine Lake").assertExists()
        info.performClick()
        onNodeWithText("Zoom in").assertIsOff()
        onNodeWithText("Done").performClick()
        Unit
    }

    private fun popupWindow() = WindowInspector.getGlobalWindowViews().single {
        it.isAttachedToWindow && (it.layoutParams as? WindowManager.LayoutParams)?.type ==
            WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
    }

    @Test fun backAndOutsideTouchDismissWithoutSelecting() = with(ui) {
        onNodeWithContentDescription("Choose light").performClick()
        onNodeWithText("Day").assertExists()
        runOnIdle {
            val window = popupWindow()
            window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK))
            window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK))
        }
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithText("Dawn").assertExists()
        onNodeWithContentDescription("Scene actions").performClick()
        onNodeWithText("Add favorite").assertExists()
        runOnIdle {
            val event = MotionEvent.obtain(0L,10L,MotionEvent.ACTION_OUTSIDE,-2f,-2f,0)
            try { popupWindow().dispatchTouchEvent(event) } finally { event.recycle() }
        }
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithText("FAVORITE").assertDoesNotExist()
        Unit
    }

    @Test fun disabledChoiceAndReducedMotionWorkWithoutABackdrop() = with(ui) {
        val open = mutableStateOf(true)
        var selected = -1
        var closes = 0
        runOnUiThread {
            activity.setContent {
                Box(Modifier.size(72.dp)) {
                    MreDropdownMenu(open.value, { closes++; open.value=false },
                        listOf(MreMenuItem("Locked",enabled=false),MreMenuItem("Available")),
                        0, { selected=it }, reducedMotion=true)
                }
            }
        }
        onNodeWithText("Locked").assertIsNotEnabled()
        onNodeWithText("Available").performClick()
        onNodeWithText("Available").assertDoesNotExist()
        runOnIdle {
            assertEquals(1,selected)
            assertEquals(1,closes)
            assertTrue(!open.value)
        }
    }
}

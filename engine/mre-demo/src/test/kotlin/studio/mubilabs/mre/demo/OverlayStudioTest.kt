package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33],qualifiers="w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayStudioTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun popups() = WindowInspector.getGlobalWindowViews().filter {
        it.isAttachedToWindow && (it.layoutParams as? WindowManager.LayoutParams)?.type ==
            WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
    }

    // Draw the real Compose windows in WindowManager order, including the full-window scrim.
    private fun capture(name: String) = ui.runOnIdle {
        val root = ui.activity.window.decorView
        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            root.draw(canvas)
            for (window in popups()) {
                val p = window.layoutParams as WindowManager.LayoutParams
                val checkpoint = canvas.save()
                canvas.translate(p.x.toFloat(),p.y.toFloat())
                window.draw(canvas)
                canvas.restoreToCount(checkpoint)
            }
            File("build/mre-phase06-$name.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG,100,it))
            }
        } finally { image.recycle() }
    }

    @Test fun settingsAndShortcutChangeTheArtworkAndToolbar() = with(ui) {
        onNodeWithText("Overlays").assertIsSelected()
        capture("harbor")
        onNodeWithContentDescription("Scene settings").performClick()
        val handle = onNodeWithContentDescription("Sheet handle")
        handle.assert(hasStateDescription("Collapsed")).performClick()
        handle.assert(hasStateDescription("Expanded"))
        onNodeWithText("Show title").assertIsOn().performClick()
        onNodeWithText("Zoom in").assertIsOff().performClick()
        onNodeWithText("Grid shortcut").performScrollTo().performClick().assertIsOn()
        onNodeWithText("Done").performScrollTo().performClick()
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithText("Porto Luna").assertDoesNotExist()
        onNodeWithContentDescription("Grid").assertIsNotSelected().performClick().assertIsSelected()
        onNodeWithText("Undo").performClick()
        onNodeWithContentDescription("Grid").assertIsNotSelected()
        onNodeWithText("Menus").performClick()
        onNodeWithText("Overlays").performClick()
        onNodeWithText("Porto Luna").assertDoesNotExist()
        onNodeWithContentDescription("Reset controls").performClick()
        onNodeWithText("Porto Luna").assertExists()
        onNodeWithContentDescription("Grid").assertDoesNotExist()
    }

    @Test fun handleSwipesExpandAndDismissTheSheet() = with(ui) {
        onNodeWithText("Dark").performClick()
        onNodeWithContentDescription("Scene settings").performClick()
        val handle = onNodeWithContentDescription("Sheet handle")
        handle.performTouchInput { swipe(center, center - Offset(0f,280f), 280) }
        handle.assert(hasStateDescription("Expanded"))
        onNodeWithText("Dusk lighting").performClick().assertIsOn()
        capture("sheet")
        handle.performClick().assert(hasStateDescription("Collapsed"))
        handle.performTouchInput { swipe(center, center + Offset(0f,350f), 290) }
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithContentDescription("Dusk mode").assertIsSelected()
        Unit
    }

    @Test fun resetSupportsCancelConfirmationAndUndoWithoutLosingFavorite() = with(ui) {
        val light = onNodeWithContentDescription("Dusk mode")
        val favorite = onNodeWithContentDescription("Favorite")
        val restore = onNodeWithContentDescription("Reset scene")
        light.performClick().assertIsSelected()
        favorite.performClick().assertIsSelected()
        restore.performClick()
        onNodeWithText("Cancel").performClick()
        light.assertIsSelected()
        restore.performClick()
        onNodeWithText("Reset scene?").assertExists()
        capture("dialog")
        onNodeWithText("Reset").performClick()
        light.assertIsNotSelected()
        favorite.assertIsSelected()
        onNodeWithText("Scene reset").assertExists()
        onNodeWithText("Undo").performClick()
        light.assertIsSelected()
        favorite.assertIsSelected()
        Unit
    }

    @Test fun outsideAndBackDismissWithoutChangingTheScene() = with(ui) {
        onNodeWithContentDescription("Scene settings").performClick()
        onNode(isPopup()).performTouchInput { click(Offset(80f,100f)) }
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithContentDescription("Reset scene").performClick()
        onNodeWithText("Cancel").assertExists()
        runOnIdle {
            val window = popups().single()
            for (action in listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP))
                window.dispatchKeyEvent(KeyEvent(action,KeyEvent.KEYCODE_BACK))
        }
        onNode(isPopup()).assertDoesNotExist()
        onNodeWithText("No edits to reset").assertDoesNotExist()
    }

    @Test fun oledFeedbackAndNoChangeNotice() = with(ui) {
        onNodeWithText("AMOLED").performClick().assertIsSelected()
        onNodeWithContentDescription("Reset scene").performClick()
        onNodeWithText("Reset").performClick()
        onNodeWithText("No edits to reset").assertExists()
        onNodeWithText("Undo").assertDoesNotExist()
        onNodeWithContentDescription("Dusk mode").performClick()
        onNodeWithText("Dusk applied").assertExists()
        onNodeWithText("Undo").assertExists()
        capture("undo")
        onNodeWithText("Undo").performClick()
        onNodeWithContentDescription("Dusk mode").assertIsNotSelected()
        onNodeWithText("Light").performClick().assertIsSelected()
        Unit
    }
}

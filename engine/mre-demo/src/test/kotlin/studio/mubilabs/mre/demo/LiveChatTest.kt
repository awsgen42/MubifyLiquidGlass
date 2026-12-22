package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.mre.MreGlassPill
import studio.mubilabs.mre.MreLiveBackdrop

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[33], qualifiers="w390dp-h844dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveChatTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tab(text: String) = ui.onNode(hasText(text) and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))

    private fun capture(name: String = ""): Bitmap {
        // A software host has no display loop. Draw once to record the content
        // layer, then let the glass subscribers consume that revision.
        val view = ui.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        ui.runOnIdle { view.draw(Canvas(bitmap)) }
        ui.waitForIdle()
        ui.runOnIdle { view.draw(Canvas(bitmap)) }
        if (name.isNotEmpty()) File("build/mre-$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))
        }
        return bitmap
    }

    @Test fun liveSourceIsIndependentOfOverlaysAndTracksScrollAndSameSizeEdits() = with(ui) {
        val color=mutableStateOf(Color.Red)
        val scroll=ScrollState(0)
        runOnUiThread {
            activity.setContent {
                MreLiveBackdrop(color.value, Modifier.width(340.dp).height(240.dp),scroll,content={
                    Box(Modifier.fillMaxWidth().height(240.dp).background(color.value))
                    Box(Modifier.fillMaxWidth().height(240.dp).background(Color.Blue))
                    Box(Modifier.fillMaxWidth().height(240.dp).background(Color.Green))
                }) {
                    // Opaque blocker makes it impossible for a transparent fill
                    // to pass this test without sampling the actual background.
                    Box(Modifier.matchParentSize().background(Color.Black))
                    MreGlassPill(Modifier.align(Alignment.Center).width(230.dp).testTag("probe"),
                        preferVulkan=false) {}
                }
            }
        }
        fun sample(): Int {
            val pt=onNodeWithTag("probe").fetchSemanticsNode().boundsInWindow.center
            val bitmap=capture()
            return bitmap.getPixel(pt.x.toInt(),pt.y.toInt()).also { bitmap.recycle() }
        }
        fun channel(pixel: Int, shift: Int) = (pixel shr shift) and 255
        fun expect(shift: Int) {
            val pixel=sample()
            val dominant=channel(pixel,shift)
            for (other in listOf(0,8,16)) if (other!=shift)
                assertTrue("Expected channel $shift in #"+pixel.toUInt().toString(16),
                    dominant > channel(pixel,other)+20)
        }
        expect(16)
        runOnIdle { color.value=Color.Green }
        expect(8)
        val step=activity.resources.displayMetrics.density*240f
        runOnIdle { scroll.dispatchRawDelta(step) }
        expect(0)
        runOnIdle { scroll.dispatchRawDelta(step) }
        expect(8)
        runOnIdle { scroll.dispatchRawDelta(-2*step) }
        expect(8)
    }

    @Test fun draftSendSaveAndLiveMeter() = with(ui) {
        tab("Chat").assertIsSelected()
        capture("chat").recycle()
        onNodeWithContentDescription("Save Blue hour").performTouchInput { click(center) }
        tab("Saved").performClick()
        onNodeWithContentDescription("Unsave Blue hour").assertIsDisplayed().performClick()
        onNodeWithText("No saved scenes").assertIsDisplayed()
        onNodeWithText("Browse media").performClick()
        tab("Media").assertIsSelected()
        onNodeWithContentDescription("Save Sunward").performClick()
        tab("Saved").performClick()
        onNodeWithText("Sunward").assertIsDisplayed()
        tab("Chat").performClick()
        onNodeWithContentDescription("Send message").assertIsNotEnabled()
        onNodeWithTag("message").performTextInput("Keep the sunset.")
        onNodeWithContentDescription("Send message").performClick()
        onNodeWithText("Keep the sunset.").assertIsDisplayed()
        onNodeWithContentDescription("Send message").assertIsNotEnabled()
        onNodeWithContentDescription("Show performance").performClick()
        onNodeWithText("Est. missed").assertIsDisplayed()
        onNodeWithContentDescription("Change chat theme").performClick()
        capture("meter").recycle()
        onNodeWithContentDescription("Hide performance").performClick()
        capture("chat-night").recycle()
        onNodeWithContentDescription("Open controls").performClick()
        onNodeWithText("PHASE 09").assertIsDisplayed()
        onNodeWithContentDescription("Open live chat").performClick()
        onNodeWithText("Keep the sunset.").assertExists()
        tab("Saved").performClick()
        onNodeWithText("Sunward").assertIsDisplayed()
        Unit
    }

    @Test fun scrollUnderFixedHeaderAndRetuneItsLens() = with(ui) {
        val header=onNodeWithTag("chat-header")
        val before=header.fetchSemanticsNode().boundsInWindow
        val scene=onNodeWithTag("transcript")
        scene.performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(width*.47f,height*.52f),
                androidx.compose.ui.geometry.Offset(width*.47f,height*.18f),850)
        }
        assertEquals(before,header.fetchSemanticsNode().boundsInWindow)
        fun preset(label: String, file: String): IntArray {
            onNodeWithContentDescription("Open controls").performClick()
            onNodeWithText(label).performScrollTo().performClick()
            onNodeWithContentDescription("Open live chat").performClick()
            assertEquals(before,header.fetchSemanticsNode().boundsInWindow)
            val bmp=capture(file)
            val w=before.width.toInt()
            val h=before.height.toInt()
            return IntArray(w*h).also {
                bmp.getPixels(it,0,w,before.left.toInt(),before.top.toInt(),w,h)
                bmp.recycle()
            }
        }
        val clear=preset("Clear","chat-clear")
        val vivid=preset("Vivid","chat-vivid")
        assertTrue("Glass optics did not affect the fixed header",
            clear.indices.count { clear[it]!=vivid[it] }>100)
    }
}

package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BubbleCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    private val nav get() = ui.onNodeWithText("Solid")
    private val options get() = ui.onNodeWithContentDescription("Glass options")
    private fun SemanticsNodeInteraction.tap() = performTouchInput { click() }
    private fun record(block: () -> Unit) {
        nav.performClick().assertIsSelected()
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try { block() } finally { ui.mainClock.autoAdvance = true }
        ui.waitForIdle()
    }
    private fun capture(region: Rect, name: String? = null): IntArray {
        val image = ui.runOnIdle {
            val w = region.width.roundToInt()
            val h = region.height.roundToInt()
            val result = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            canvas.translate(-region.left,-region.top)
            ui.activity.window.decorView.draw(canvas)
            result
        }
        try {
            if (name != null) File("build/$name.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            return IntArray(image.width*image.height).also {
                image.getPixels(it,0,image.width,0,0,image.width,image.height)
            }
        } finally { image.recycle() }
    }
    private fun changed(a: IntArray, b: IntArray): Int = a.indices.count {
        abs(Color.green(a[it])-Color.green(b[it]))>6
    }

    @Test fun quickSameTabTapSwellsAndReturnsToRest() = record {
        val cell = nav.fetchSemanticsNode().boundsInRoot
        val region = Rect(cell.left-90f,cell.top-8f,cell.right,cell.bottom+8f)
        val first = capture(region)
        nav.tap()
        ui.mainClock.advanceTimeBy(96)
        val top = capture(region, "bubble-reselect")
        assertTrue("Reselect produced no visible response",changed(first,top)>650)
        nav.tap()
        ui.mainClock.advanceTimeBy(64)
        nav.assertIsSelected()
        assertTrue(changed(first,capture(region))>400)
        ui.mainClock.advanceTimeBy(1000)
        assertTrue("Nav did not settle",changed(first,capture(region))<32)
    }

    @Test fun oneFrameButtonTapReboundsWithoutMovingHitTarget() = record {
        val button = ui.onNodeWithContentDescription("Change backdrop")
        val area = button.fetchSemanticsNode().boundsInRoot
        val before = capture(area)
        button.tap()
        ui.mainClock.advanceTimeBy(96)
        val during = capture(area)
        assertEquals(area,button.fetchSemanticsNode().boundsInRoot)
        assertTrue("Button did not swell",changed(before,during)>225)
        button.tap()
        ui.mainClock.advanceTimeBy(48)
        button.tap()
        ui.mainClock.advanceTimeBy(950)
        assertTrue("Button did not settle",changed(before,capture(area))<32)
    }

    @Test fun openingCanReverseAndResumeWithoutExecutingAMenuAction() = record {
        val screen = Rect(0f,0f,780f,1640f)
        val before = capture(screen)
        options.tap()
        ui.mainClock.advanceTimeBy(80)
        val small = capture(screen,"menu-opening")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.mainClock.advanceTimeBy(550)
        ui.onNodeWithText("Next shape").assertDoesNotExist()
        ui.onNodeWithText("Orb").assertIsSelected()
        assertTrue("Backdrop changed after Back",changed(before,capture(screen))<128)
        options.tap()
        ui.mainClock.advanceTimeBy(144)
        val middle = capture(screen,"menu-growing")
        ui.mainClock.advanceTimeBy(650)
        val settled = capture(screen,"menu-open")
        assertTrue(changed(small,middle)>7500)
        assertTrue(changed(small,settled)>12000)
        ui.onNodeWithText("Next shape").assertIsEnabled().tap()
        ui.mainClock.advanceTimeBy(96)
        capture(screen,"menu-collapsing")
        ui.mainClock.advanceTimeBy(800)
        ui.onNodeWithText("Pill").assertIsSelected()
    }

    @Test fun rapidShapeChangesRetainTheLatestChoice() = record {
        val grip = ui.onNodeWithContentDescription("Change lens shape")
        val start = grip.fetchSemanticsNode().boundsInRoot
        for (name in listOf("Pill","Tile","Orb","Pill")) {
            ui.onNodeWithText(name).tap()
            ui.mainClock.advanceTimeBy(64)
            ui.onNodeWithText(name).assertIsSelected()
            val now = grip.fetchSemanticsNode().boundsInRoot
            assertTrue(abs(now.center.x-start.center.x)<2f && abs(now.center.y-start.center.y)<2f)
        }
        ui.mainClock.advanceTimeBy(1050)
        val last = grip.fetchSemanticsNode().boundsInRoot
        assertEquals(444f,last.width,2f)
        assertEquals(188f,last.height,2f)
    }
}

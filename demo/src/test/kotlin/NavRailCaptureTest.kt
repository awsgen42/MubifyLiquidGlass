package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color.green
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.mubilabs.glass.live.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h820dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavRailCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun bothEdgesFollowTheDragLocallyAndRecoverOnCancel() = with(ui) {
        val labels = listOf("Home","Calls","Chats","Media")
        val bounds = Rect()
        runOnUiThread {
            activity.setContent {
                Box(Modifier.fillMaxSize().background(Color.White).padding(15.dp,64.dp)) {
                    GlassControls(widthScale=.8f,heightScale=.8f,stretch=1f) {
                        GlassOptics(bending=1f) {
                            LiquidGlassNav(labels,1,{},Modifier.onGloballyPositioned {
                                val p = it.positionInWindow()
                                val x = p.x.roundToInt()
                                val y = p.y.roundToInt()
                                bounds.set(x,y,x+it.size.width,y+it.size.height)
                            }) { _,_ -> }
                        }
                    }
                }
            }
        }
        waitForIdle()
        val original = Rect(bounds)
        fun tabs() = labels.map { onNodeWithText(it).fetchSemanticsNode().boundsInRoot }
        val targets = tabs()
        val w = original.width()
        val h = original.height()
        val dp = activity.resources.displayMetrics.density
        fun capture() = runOnIdle {
            assertEquals(original,bounds)
            val bmp = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bmp)
                canvas.translate(-original.left.toFloat(),-original.top.toFloat())
                activity.window.decorView.draw(canvas)
                IntArray(w*h).also { bmp.getPixels(it,0,w,0,0,w,h) }
            } finally { bmp.recycle() }
        }

        // Inspect the shoulders outside the held bubble and its shadow.
        // Only the track can produce ink in these top and bottom strips.
        fun profile(): List<IntArray> {
            val pixels = capture()
            assertEquals(targets,tabs())
            return listOf(true,false).map { top ->
                IntArray(w) { x ->
                    (0 until (14*dp).roundToInt()).firstOrNull { depth ->
                        val i = (if (top) depth else h-1-depth)*w + x
                        green(pixels[i]) < 251
                    } ?: -1
                }
            }
        }
        val start = onNodeWithText("Calls").assertIsSelected()
        val dx = targets[2].center.x-targets[1].center.x
        val cx = (w*.5f+dx*.5f).roundToInt()
        val shoulders = (0 until w).filter { x -> abs(x-cx) / dp in 50f..62f }
        val far = (42*dp).roundToInt()..(68*dp).roundToInt()
        mainClock.autoAdvance = false
        try {
            val before = profile()
            start.performTouchInput {
                down(center)
                moveBy(Offset(dx*.4f,0f))
                moveBy(Offset(dx*.6f,0f))
            }
            mainClock.advanceTimeBy(640)
            val held = profile()
            for (side in before.indices) {
                val rest = before[side]
                val drag = held[side]
                val inward = shoulders.count { x ->
                    rest[x] in 0..2 && drag[x]-rest[x] >= dp
                }
                assertTrue("Edge $side moved inward in only $inward columns",inward >= shoulders.size*.85f)
                val fixed = far.count { x -> rest[x] in 0..2 && abs(rest[x]-drag[x]) <= 1 && drag[x]>=0 }
                assertTrue("Distant edge $side moved or vanished",fixed >= far.count()*.95f)
            }
            start.performTouchInput { cancel() }
            // Let the host dispatch ACTION_CANCEL and place the frames
            // between clock advances before comparing the recovered path.
            waitForIdle()
            repeat(12) {
                mainClock.advanceTimeBy(80)
                waitForIdle()
            }
            start.assertIsSelected()
            val restored = profile()
            for (side in before.indices) assertArrayEquals("Rail $side",before[side],restored[side])
        } finally { mainClock.autoAdvance = true }
    }
}

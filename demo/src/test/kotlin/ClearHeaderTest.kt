package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas as Art
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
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
class ClearHeaderTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun lightHeaderPreservesDetailUntilSolid() = inspect(false)
    @Test fun darkHeaderPreservesDetailUntilSolid() = inspect(true)

    // The native software path must leave every interior pixel intact even
    // when neighboring components request the highest possible diffusion.
    private fun inspect(dark: Boolean) = with(ui) {
        val area = Rect()
        var mode by mutableStateOf(GlassMode.Lens)
        var visible by mutableStateOf(false)
        var paper by mutableStateOf(Color(0xff125bea))
        var clicks = 0
        runOnUiThread {
            activity.setContent {
                val panel = Modifier.size(262.dp,56.dp).onGloballyPositioned {
                    val origin = it.positionInWindow()
                    val x = origin.x.roundToInt()
                    val y = origin.y.roundToInt()
                    area.set(x,y,x+it.size.width,y+it.size.height)
                }
                Box(Modifier.padding(26.dp)) {
                    LiveGlassScene(panel, mode = mode, scene = {
                        Art(Modifier.fillMaxSize()) {
                            drawRect(paper)
                            for (x in 0 until size.width.toInt() step 11)
                                drawRect(Color.White,Offset(x.toFloat(),0f),Size(1f,size.height))
                        }
                    }, controls = {
                        if (visible) GlassControls(trackBlur = 12.dp, bubbleBlur = 12.dp) {
                            GlassClarity(0f) {
                                GlassPrism(1f) {
                                    LiquidGlassHeader(Modifier.fillMaxSize(), dark = dark) {
                                        Box(Modifier.fillMaxSize().testTag("header").clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { clicks++ })
                                    }
                                }
                            }
                        }
                    })
                }
            }
        }
        fun capture() = runOnIdle {
            val view = activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bmp))
                val w = area.width()-area.height()
                val h = area.height()/2
                IntArray(w*h).also {
                    bmp.getPixels(it,0,w,area.left + area.height()/2,area.top + h/2,w,h)
                }
            } finally { bmp.recycle() }
        }
        waitForIdle()
        val baseline = capture()
        assertTrue("Missing test stripes",baseline.any { it != baseline.first() })
        runOnIdle { visible = true }
        waitForIdle()
        assertArrayEquals("Rest",baseline,capture())
        val child = onNodeWithTag("header")
        mainClock.autoAdvance = false
        try {
            child.performTouchInput { down(center) }
            mainClock.advanceTimeBy(96)
            assertArrayEquals("Press",baseline,capture())
            child.performTouchInput { up() }
            mainClock.advanceTimeBy(80)
            assertArrayEquals("Rebound",baseline,capture())
            assertEquals(1,clicks)
        } finally { mainClock.autoAdvance = true }
        runOnIdle { mode = GlassMode.Blur }
        waitForIdle()
        assertArrayEquals("Blur mode",baseline,capture())
        runOnIdle { mode = GlassMode.Solid }
        waitForIdle()
        val solid = capture()
        assertFalse("No opaque face",solid.contentEquals(baseline))
        runOnIdle { paper = Color.Magenta }
        waitForIdle()
        assertArrayEquals("Solid leaked the scene",solid,capture())
        runOnIdle { mode = GlassMode.Lens }
        waitForIdle()
        val changed = capture()
        runOnIdle { visible = false }
        waitForIdle()
        assertFalse("Scene stayed unchanged",baseline.contentEquals(changed))
        assertArrayEquals("Lens restored",capture(),changed)
    }
}

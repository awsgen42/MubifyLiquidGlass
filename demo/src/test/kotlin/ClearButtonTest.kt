package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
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
class ClearButtonTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()

    @Test fun clearCentersAtRestDuringPressAndDuringRebound() = with(ui) {
        val centers = mutableMapOf<String,Pair<Int,Int>>()
        val day = Color(0xFFEDF7FB)
        val night = Color(0xFF102337)
        fun target(tag: String, width: Int) = Modifier.size(width.dp,64.dp).testTag(tag)
            .onGloballyPositioned {
                val origin = it.positionInWindow()
                centers[tag] = (origin.x + it.size.width / 2).roundToInt() to
                    (origin.y + it.size.height / 2).roundToInt()
            }
        runOnUiThread {
            activity.setContent {
                val glyph: @Composable (Color) -> Unit = { Box(Modifier.size(4.dp).background(it)) }
                Column(Modifier.padding(12.dp)) {
                    for (dark in listOf(false,true)) {
                        Row(Modifier.background(if (dark) night else day)) {
                            LiquidGlassButton({},target("action-$dark",96),dark=dark,content=glyph)
                            LiquidGlassIconButton("Search",{},target("icon-$dark",64),dark=dark,icon=glyph)
                            for (checked in listOf(false,true)) {
                                LiquidGlassToggleButton(checked,{},target("toggle-$checked-$dark",80),
                                    dark=dark,content=glyph)
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        fun inspect() = runOnIdle {
            val view = activity.window.decorView
            val image = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(image))
                assertEquals(8,centers.size)
                for ((tag,center) in centers) {
                    val (x,y) = center
                    val dark = tag.endsWith("-true")
                    val expected = if (dark) night else day
                    val ink = if (dark) Color(0xFFFDFDFE) else Color(0xFF16181D)
                    assertEquals("Missing glyph on $tag",ink.toArgb(),image.getPixel(x,y))
                    // Sample both sides and the lower face, outside the 4 dp glyph.
                    for (dy in listOf(-12,0,12,24)) for (dx in listOf(-14,14)) {
                        assertEquals("Tint on $tag at ($dx,$dy)",expected.toArgb(),image.getPixel(x+dx,y+dy))
                    }
                }
            } finally { image.recycle() }
        }
        inspect()
        mainClock.autoAdvance = false
        try {
            for (tag in listOf("action-false","icon-false","toggle-false-true","toggle-true-false")) {
                val button = onNodeWithTag(tag)
                button.performTouchInput { down(center) }
                mainClock.advanceTimeBy(64)
                inspect()
                button.performTouchInput { up() }
                mainClock.advanceTimeBy(96)
                inspect()
            }
        } finally { mainClock.autoAdvance = true }
        waitForIdle()
        inspect()
    }
}

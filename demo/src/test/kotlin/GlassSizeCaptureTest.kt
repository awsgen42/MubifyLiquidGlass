package studio.mubilabs.glasslab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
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
class GlassSizeCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<LabActivity>()
    private val track = Rect()
    private val button = Rect()
    private var axes by mutableStateOf(1f to 1f)
    private var clicks = 0
    private val labels = listOf("Lens", "Blur", "Solid")

    private fun locate(rect: Rect) = Modifier.onGloballyPositioned {
        val p = it.positionInWindow()
        val x = p.x.roundToInt()
        val y = p.y.roundToInt()
        rect.set(x, y, x + it.size.width, y + it.size.height)
    }

    private fun mount(direction: LayoutDirection = LayoutDirection.Ltr) = with(ui) {
        runOnUiThread {
            activity.setContent {
                var tab by remember { mutableIntStateOf(1) }
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    GlassControls(widthScale = axes.first, heightScale = axes.second,
                        stretch = .6f, speed = 1f, trackBlur = 3.dp, bubbleBlur = 0.dp) {
                        LiveGlassScene(Modifier.fillMaxSize(), mode = GlassMode.Solid, scene = {}, controls = {
                            Column(Modifier.align(Alignment.Center).width(310.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(48.dp)) {
                                LiquidGlassNav(labels, tab, { tab = it },
                                    Modifier.fillMaxWidth().then(locate(track))) { i, ink -> ModeIcon(i, ink) }
                                LiquidGlassIconButton("Action", { clicks++ },
                                    Modifier.size(64.dp).then(locate(button)), dark = true) { ink ->
                                    Box(Modifier.size(12.dp).background(ink))
                                }
                            }
                        })
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun targets() = labels.map { ui.onNodeWithText(it).fetchSemanticsNode().boundsInRoot } +
        ui.onNodeWithContentDescription("Action").fetchSemanticsNode().boundsInRoot

    // Capture beyond the target on all sides to detect an unclamped cap.
    // Ignore the antialiased perimeter. Solid gives each fill an exact color.
    private data class Sample(val nav: Rect, val accent: Rect, val cap: Rect, val glyph: Rect)
    private fun measure(width: Float, height: Float): Sample = with(ui) {
        runOnIdle { axes = width to height }
        waitForIdle()
        runOnIdle {
            val view = activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bmp))
                fun coverage(target: Rect, color: Int): Rect {
                    val region = Rect(target).apply { inset(-20, -20) }
                    val w = region.width()
                    val pixels = IntArray(w * region.height())
                    bmp.getPixels(pixels, 0, w, region.left, region.top, w, region.height())
                    val result = Rect()
                    for (i in pixels.indices) if (pixels[i] == color) {
                        val x = region.left + i % w
                        val y = region.top + i / w
                        result.union(x, y, x + 1, y + 1)
                    }
                    assertFalse("Expected fill ${color.toUInt().toString(16)} inside $region", result.isEmpty)
                    return result
                }
                Sample(coverage(track, 0xFFE4E5EA.toInt()), coverage(track, 0xFF155BD9.toInt()),
                    coverage(button, 0xFF252528.toInt()), coverage(button, 0xFFFDFDFE.toInt()))
            } finally { bmp.recycle() }
        }
    }

    @Test fun independentlySizedCenterCellKeepsInkAndTapTargetsStationary() {
        mount()
        val initial = targets()
        val trackAtRest = Rect(track)
        val baseline = measure(1f, 1f)
        val dp = ui.activity.resources.displayMetrics.density
        assertTrue(baseline.accent.width() > 14 * dp && baseline.accent.height() > 28 * dp)
        for ((w, h) in listOf(.8f to 1f, 1.2f to 1f, 1f to .8f, 1f to 1.2f, .8f to 1.2f)) {
            val result = measure(w, h)
            assertEquals("Rest width at $w", 100f * dp * w, result.nav.width().toFloat(), 3f)
            assertEquals("Rest height at $h", 56f * dp * h, result.nav.height().toFloat(), 3f)
            assertEquals(track.centerX().toFloat(), result.nav.exactCenterX(), 1f)
            assertEquals(track.centerY().toFloat(), result.nav.exactCenterY(), 1f)
            assertEquals(baseline.accent, result.accent)
            assertEquals(initial, targets())
            assertEquals(trackAtRest, track)
        }
    }

    @Test fun sharedScaleReachesButtonGlassWithoutScalingTheGlyphOrHitBox() {
        mount()
        val bounds = Rect(button)
        val baseline = measure(1f, 1f)
        val narrow = measure(.8f, 1f)
        val short = measure(1f, .8f)
        val large = measure(1.2f, 1.2f)
        assertTrue(narrow.cap.width() < baseline.cap.width())
        assertEquals(baseline.cap.height(), narrow.cap.height())
        assertTrue(short.cap.height() < baseline.cap.height())
        assertEquals(baseline.cap.width(), short.cap.width())
        assertTrue(large.cap.width() > baseline.cap.width())
        assertTrue(large.cap.height() > baseline.cap.height())
        for (sample in listOf(narrow, short, large)) {
            assertEquals(baseline.glyph, sample.glyph)
            assertTrue(bounds.contains(sample.cap))
            assertTrue(sample.cap.contains(sample.glyph))
        }
        assertEquals(bounds, button)
        measure(.8f, .8f)
        ui.onNodeWithContentDescription("Action").assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp).performTouchInput { click(center * .1f) }
        ui.runOnIdle { assertEquals(1, clicks) }
    }

    @Test fun wideCapsuleStopsInsideBothEndsOfAnRtlStrip() {
        mount(LayoutDirection.Rtl)
        val initial = targets()
        val middle = measure(1.2f, 1f)
        fun select(index: Int): Rect {
            ui.onNodeWithText(labels[index]).performClick().assertIsSelected()
            val face = measure(1.2f, 1f).nav
            assertEquals(initial, targets())
            assertTrue(track.contains(face))
            assertEquals(middle.nav.width().toFloat(), face.width().toFloat(), 2f)
            return face
        }
        val right = select(0)
        val left = select(2)
        assertTrue(right.centerX() > middle.nav.centerX())
        assertTrue(left.centerX() < middle.nav.centerX())
        assertEquals((right.left - track.left).toFloat(), (track.right - left.right).toFloat(), 2f)
    }
}

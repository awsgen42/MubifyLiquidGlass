package studio.mubilabs.glass.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** Only callers that opt into GlassControls share the dock's sizing and
 * motion outside navigation. Existing GlassNavMotion and GlassNavBlur
 * wrappers still work as local overrides on nested strips.
 */
@Immutable
internal data class GlassControlStyle(
    val shared: Boolean = false,
    val widthScale: Float = 1f,
    val heightScale: Float = 1f,
    val stretch: Float = DefaultStretch,
    val speed: Float = 1f,
    val trackBlur: Float = 0f,
    val bubbleBlur: Float = 0f
) {
    val gain get() = stretch / DefaultStretch

    // A single Gaussian for the material and the selected extra softness.
    // Preserve the readability floor of panels and the clarity curve of the lens.
    fun surfaceBlur(base: Float, moving: Boolean): Float {
        val extra = if (moving) bubbleBlur else trackBlur
        if (!shared || extra == 0f) return base
        return sqrt(base * base + extra * extra).coerceAtMost(20f)
    }
}

internal val LocalGlassControls = compositionLocalOf { GlassControlStyle() }

/**
 * Scope visual dimensions and dynamics to a family of glass controls.
 * The two independent axes scale the visible material. Components constrain
 * it to their available space without scaling content or pointer coordinates.
 * Track blur applies to bases, bubble blur to moving caps and buttons.
 */
@Composable
fun GlassControls(
    widthScale: Float = 1f,
    heightScale: Float = 1f,
    stretch: Float = DefaultStretch,
    speed: Float = 1f,
    trackBlur: Dp = 3.dp,
    bubbleBlur: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    require(widthScale in .8f..1.2f && heightScale in .8f..1.2f) {
        "Width and height scales must be 0.8..1.2"
    }
    val style = remember(widthScale, heightScale, stretch, speed, trackBlur, bubbleBlur) {
        GlassControlStyle(true, widthScale, heightScale, stretch, speed, trackBlur.value, bubbleBlur.value)
    }
    CompositionLocalProvider(LocalGlassControls provides style) {
        GlassNavBlur(trackBlur, bubbleBlur) {
            GlassNavMotion(stretch = stretch, speed = speed, content = content)
        }
    }
}

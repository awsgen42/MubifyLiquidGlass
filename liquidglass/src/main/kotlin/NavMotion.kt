package studio.mubilabs.glass.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf

internal const val DefaultStretch = .60f
internal val LocalNavStretch = compositionLocalOf { DefaultStretch }
internal val LocalNavSpeed = compositionLocalOf { 1f }

/**
 * Configure just the navigation capsule. Stretch is normalized: at one
 * the moving face can span 1.5 cells. Speed scales animation time, never
 * the drag distance or the point at which a selection commits.
 */
@Composable
fun GlassNavMotion(stretch: Float = DefaultStretch, speed: Float = 1f, content: @Composable () -> Unit) {
    require(stretch in 0f..1f) { "Bubble stretch must be 0..1" }
    require(speed in .5f..2f) { "Animation speed must be 0.5..2" }
    CompositionLocalProvider(
        LocalNavStretch provides stretch,
        LocalNavSpeed provides speed,
        content = content
    )
}

internal fun navTimeScale(system: Float, speed: Float) =
    if (system.isFinite() && system > 0f && speed in .5f..2f) system / speed else 0f

// Preserve the calibrated rise at 60%. Extra stretch mostly feeds the
// trailing shoulder so a larger bubble cannot collide with adjacent UI.
internal fun navLiftScale(stretch: Float): Float {
    val s = stretch.coerceIn(0f,1f)
    return (1.4f * s) / (.36f + .8f * s)
}

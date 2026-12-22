package studio.mubilabs.mre

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/**
 * Optical gains for the glass components below [LocalMreOptics]. Each factor
 * runs from 0 (off) through 1 (standard) to 1.5 (enhanced).
 *
 * [refraction] controls bevel deflection and track bending. [magnification]
 * controls the optical enlargement of the shared backdrop, independently of
 * the stage's pan and zoom. [prism] separates colors only in motion. [stretch]
 * changes the elastic silhouette, preserving the resting size and hit boxes.
 */
@Immutable
data class MreOptics(
    val refraction: Float = 1f,
    val magnification: Float = 1f,
    val prism: Float = 1f,
    val stretch: Float = 1f
) {
    init {
        require(refraction in 0f..1.5f && magnification in 0f..1.5f &&
            prism in 0f..1.5f && stretch in 0f..1.5f) {
            "Every optical gain must be between 0 and 1.5"
        }
    }
}

val LocalMreOptics = compositionLocalOf { MreOptics() }

// Convert a retained native pose to the shared renderer layout. The original
// scale slots become base lens power and magnification delta. Resolved layer
// bounds already contain the scales. Always start from the native pose to
// prevent compounding when users change settings while a spring is at rest.
internal fun MreOptics.project(kind: Int, raw: FloatArray, out: FloatArray, tabCount: Int = 3) {
    raw.copyInto(out)
    out[4] = raw[7]
    out[5] = magnification - 1f
    out[6] = raw[6] * stretch
    out[7] = raw[7] * refraction
    out[8] = raw[8] * prism
    if (stretch == 1f) return
    val nav = kind == NAV
    val baseWidth = if (nav) 1f / tabCount else 1f
    val baseHeight = if (nav) 58f / 68f else 1f
    out[24] = baseWidth + (raw[24] - baseWidth) * stretch
    out[25] = baseHeight + (raw[25] - baseHeight) * stretch
    if (!nav) {
        // With a 27 dp thumb radius and 36 dp inset this stays inside the
        // slider at both endpoints. Keep the highlight aligned with the thumb.
        out[24] = out[24].coerceAtMost(1.30f)
        out[29] = out[24]
        out[30] = out[25]
    }
    out[31] = (raw[31] * stretch).coerceIn(-1f, 1f)
}

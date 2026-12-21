package studio.mubilabs.glasslab

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import studio.mubilabs.glass.live.LiquidGlassSlider
import studio.mubilabs.glass.live.MaxNavBlurDp

// Keep the displayed precision and the actual GPU radius in sync. The
// thumb still follows the unrounded pointer, even on high-density screens.
internal fun navBlurRadius(value: Float): Float =
    if (!value.isFinite()) 0f else (value.coerceIn(0f,1f)*MaxNavBlurDp*10f).roundToInt()/10f

// The continuous rail has 30 equal intervals from 0.5× to 2×. Derive
// the multiplier from an integer step to avoid imprecise readouts.
internal fun navSpeed(value: Float): Float =
    if (value.isFinite()) (10 + (30 * value.coerceIn(0f, 1f)).roundToInt()) / 20f else 1f

// The same integer percentage drives the readout and the glass geometry.
internal fun bubbleSizePercent(value: Float): Int =
    if (value.isFinite()) 80 + (40f * value.coerceIn(0f, 1f)).roundToInt() else 100

internal fun stretchPercent(value: Float): Int =
    if (value.isFinite()) (100 * value.coerceIn(0f, 1f)).roundToInt() else 60

@Composable
internal fun OpticsBar(target: LabTarget, state: MutableFloatState, enabled: Boolean, ink: Color, mute: Color,
                        reducedMotion: Boolean, modifier: Modifier = Modifier,
                        disabledReason: String = "Unavailable in Solid mode", onFinished: (Float) -> Unit) {
    val value = state.floatValue
    val reading = when (target) {
        LabTarget.HEADER_BLUR, LabTarget.NAV_BLUR, LabTarget.BUBBLE_BLUR -> {
            val radius = navBlurRadius(value)
            val display = if (radius == radius.toInt().toFloat()) radius.toInt().toString() else radius.toString()
            "$display dp"
        }
        LabTarget.SPEED -> navSpeed(value).toString().removeSuffix(".0") + "×"
        LabTarget.WIDTH, LabTarget.HEIGHT -> "${bubbleSizePercent(value)}%"
        LabTarget.STRETCH -> "${stretchPercent(value)}%"
        else -> "${(value * 100).roundToInt()}%"
    }
    val hint = when {
        !enabled && target == LabTarget.REFRACTION -> disabledReason
        !enabled && reducedMotion && (target == LabTarget.BENDING ||
            target == LabTarget.STRETCH || target == LabTarget.SPEED) -> disabledReason
        target == LabTarget.HEADER_BLUR && !enabled -> "Available in Lens and Blur modes"
        target == LabTarget.HEADER_BLUR -> if (navBlurRadius(value) == 0f)
            "Clear glass. Try 6 dp over text." else "Adjust with Glass tint and Clarity"
        target == LabTarget.NAV_BLUR -> "Softens the bottom bar, rails and menu"
        target == LabTarget.BUBBLE_BLUR -> "Softens the glass behind moving controls"
        target == LabTarget.WIDTH -> "Adjusts glass width across controls"
        target == LabTarget.HEIGHT -> "Adjusts glass height across controls"
        target == LabTarget.STRETCH -> "Expands glass during taps and swipes"
        target == LabTarget.SPEED -> "Sets the pace of glass animations"
        target == LabTarget.BENDING -> "Curves glass during motion"
        target == LabTarget.REFRACTION -> "Bends the background at glass edges"
        else -> null
    }
    Column(modifier.fillMaxWidth().padding(start=17.dp,end=17.dp,top=8.dp,bottom=1.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            BasicText(target.title,Modifier.weight(1f),style=TextStyle(
                color=if (enabled) ink else mute,fontSize=16.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium))
            BasicText(if (enabled) reading else "Unavailable",style=TextStyle(
                color=mute,fontSize=14.sp,lineHeight=18.sp,fontWeight=FontWeight.Medium))
        }
        if (hint != null) BasicText(hint, style=TextStyle(
            color=mute, fontSize=13.sp, lineHeight=18.sp))
        LiquidGlassSlider(value=value, onValueChange={ state.floatValue = it },
            modifier=Modifier.semantics {
                contentDescription="Adjust ${target.title.lowercase()}"
                stateDescription=if (enabled) reading else disabledReason
            },enabled=enabled,dark=ink.luminance()>.5f,reducedMotion=reducedMotion,
            onValueChangeFinished={ onFinished(state.floatValue) })
    }
}

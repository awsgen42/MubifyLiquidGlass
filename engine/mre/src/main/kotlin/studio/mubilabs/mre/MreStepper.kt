package studio.mubilabs.mre

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A controlled, bounded integer editor. Hold either glass button to repeat. */
@Composable
fun MreStepper(
    value: Int, onValueChange: (Int) -> Unit, label: String,
    modifier: Modifier = Modifier, range: IntRange = 0..100, step: Int = 1,
    dark: Boolean = false, reducedMotion: Boolean = false, preferVulkan: Boolean = true,
    enabled: Boolean = true
) {
    require(label.isNotBlank())
    require(step > 0 && value in range) { "Expected a positive step and a value in range" }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun adjust(increase: Boolean) {
        if (!enabled) return
        // Accumulate as Long so a step near either Int limit never wraps.
        val delta = if (increase) step.toLong() else -step.toLong()
        val next = (value + delta).coerceIn(range.first.toLong(), range.last.toLong()).toInt()
        if (next != value) onValueChange(next)
    }
    Row(modifier.width(190.dp).height(60.dp).onPreviewKeyEvent { event ->
        if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionRight -> adjust(!rtl)
            Key.DirectionLeft -> adjust(rtl)
            Key.DirectionUp -> adjust(true)
            Key.DirectionDown -> adjust(false)
            else -> return@onPreviewKeyEvent false
        }
        true
    }, verticalAlignment = Alignment.CenterVertically) {
        StepButton(false, label, dark, reducedMotion, preferVulkan, enabled && value > range.first) {
            adjust(false)
        }
        Box(Modifier.weight(1f).clearAndSetSemantics {
            contentDescription = label
            stateDescription = value.toString()
            if (!enabled || range.first == range.last) disabled()
        }, contentAlignment = Alignment.Center) {
            BasicText(value.toString(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = (if (dark) Color.White else Color(0xFF0B1A32))
                    .copy(alpha = if (enabled) 1f else .52f),
                    fontSize = 19.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"))
        }
        StepButton(true, label, dark, reducedMotion, preferVulkan, enabled && value < range.last) {
            adjust(true)
        }
    }
}

@Composable
private fun StepButton(
    increase: Boolean, label: String, dark: Boolean, reducedMotion: Boolean,
    preferVulkan: Boolean, enabled: Boolean, change: () -> Unit
) {
    val latest by rememberUpdatedState(change)
    // Observe before clickable. Ordinary taps, keyboard presses and accessibility
    // clicks keep the button's existing semantics and press animation.
    val repeat = if (!enabled) Modifier else Modifier.pointerInput(increase) {
        coroutineScope {
            val scope = this
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                var repeated = false
                val job = scope.launch {
                    delay(viewConfiguration.longPressTimeoutMillis)
                    while (true) {
                        repeated = true
                        latest()
                        delay(120L)
                    }
                }
                try {
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val p = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (p.isConsumed || event.changes.size > 1 ||
                            (p.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            cancelled = true
                            job.cancel()
                        }
                        if (!p.pressed) {
                            // Prevent the button from counting a hold as a final extra tap.
                            if (repeated || cancelled) p.consume()
                            break
                        }
                    }
                } finally {
                    job.cancel()
                }
            }
        }
    }
    MreIconButton(if (increase) "Increase $label" else "Decrease $label", change,
        modifier = repeat, dark = dark, reducedMotion = reducedMotion,
        preferVulkan = preferVulkan, enabled = enabled) { ink ->
        Canvas(Modifier.size(20.dp)) {
            val x = Offset(size.width * .36f, 0f)
            val y = Offset(0f, size.height * .36f)
            drawLine(ink, center - x, center + x, 2.dp.toPx(), StrokeCap.Round)
            if (increase) drawLine(ink, center - y, center + y, 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

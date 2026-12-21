package studio.mubilabs.glass.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.mubilabs.glass.live.*
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { Eclipse() }
    }
}

private val night = Color(0xFF070F22)
private val colors = listOf(Color(0xFF219EFF), Color(0xFFA47AFF), Color(0xFFFF7051))
private val labels = listOf("Ocean", "Iris", "Ember")

@Composable
private fun Eclipse() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var glow by rememberSaveable { mutableFloatStateOf(.65f) }
    var mirrored by rememberSaveable { mutableStateOf(false) }
    var reduced by rememberSaveable { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Rect.Zero) }

    GlassEnvironment(reducedMotion = reduced) {
        GlassControls(trackBlur = 4.dp, bubbleBlur = 0.dp) {
            LiveGlassScene(
                modifier = Modifier.fillMaxSize(),
                background = night,
                scene = { Artwork(colors[selected], glow, mirrored) },
                controls = {
                    Column(
                        Modifier.align(Alignment.Center).safeDrawingPadding()
                            .widthIn(max = 440.dp).fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        GlassHeaderBlur(6.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LiquidGlassHeader(Modifier.weight(1f), dark = true) {
                                    BasicText("Eclipse", Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
                                        style = TextStyle(Color.White, 20.sp, FontWeight.Bold))
                                }
                                LiquidGlassButton(
                                    onClick = { expanded = true },
                                    modifier = Modifier.onGloballyPositioned { anchor = it.boundsInRoot() },
                                    dark = true
                                ) { Label("Options", it) }
                            }
                        }
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Settings(glow, { glow = it }, reduced, { reduced = it })
                        }
                        LiquidGlassNav(labels, selected, { selected = it }, dark = true) { index, ink ->
                            Canvas(Modifier.size(22.dp)) {
                                drawCircle(ink, size.width * .42f, style = Stroke(2.dp.toPx()))
                                drawCircle(ink, size.width * (.1f + index * .08f))
                            }
                        }
                    }
                    // Keep the menu in the same scene, above the controls, even while closing.
                    LiquidGlassContextMenu(
                        expanded = expanded,
                        anchor = anchor,
                        dark = true,
                        modifier = Modifier.safeDrawingPadding(),
                        items = listOf(
                            GlassMenuAction("Mirror artwork", { mirrored = !mirrored }),
                            GlassMenuAction("Reset artwork", {
                                selected = 0
                                glow = .65f
                                mirrored = false
                            })
                        ),
                        onDismissRequest = { expanded = false }
                    )
                }
            )
        }
    }
}

@Composable
private fun Settings(glow: Float, onGlow: (Float) -> Unit, reduced: Boolean, onReduced: (Boolean) -> Unit) {
    LiveGlassPane(Modifier.fillMaxWidth(), dark = true) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Label("Glow")
                Label("${(glow * 100).roundToInt()}%", glassAccent(dark = true))
            }
            LiquidGlassSlider(
                value = glow,
                onValueChange = onGlow,
                modifier = Modifier.semantics { contentDescription = "Glow" },
                dark = true
            )
            LiquidGlassSwitchRow(reduced, onReduced, dark = true) { Label("Reduce motion") }
        }
    }
}

@Composable
private fun Label(text: String, ink: Color = Color.White) {
    BasicText(text, style = TextStyle(ink, 16.sp, FontWeight.Medium))
}

@Composable
private fun Artwork(color: Color, glow: Float, mirrored: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val origin = Offset(size.width * (if (mirrored) .65f else .35f), size.height * .34f)
        val radius = size.minDimension * .18f
        drawRect(Brush.radialGradient(listOf(color, night), origin, radius * (2f + 3f * glow)))
        drawCircle(night, radius, origin)
        drawCircle(Color.White, radius, origin, style = Stroke(1.dp.toPx()), alpha = .85f)
        repeat(24) { index ->
            drawCircle(Color.White, radius * (1.3f + index * .2f), origin,
                style = Stroke(.75.dp.toPx()), alpha = .16f)
        }
    }
}

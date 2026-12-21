package studio.mubilabs.mre.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.mubilabs.mre.MreBackdrop
import studio.mubilabs.mre.LocalMreOptics
import studio.mubilabs.mre.MreOptics
import studio.mubilabs.mre.MreNavigation
import studio.mubilabs.mre.MreSlider
import studio.mubilabs.mre.MreRenderer
import kotlin.math.roundToInt

private val tabs = listOf("Home", "Search", "Profile")
private val blue = Color(0xFF1269EF)
private val tint = Color(0xFF81BDFF)
private val textDay = Color(0xFF101A30)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var dark by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.BLACK)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            Lab(dark) { dark = !dark }
        }
    }
}

@Composable
internal fun Label(value: String, color: Color, size: Int, weight: FontWeight = FontWeight.Normal,
                  modifier: Modifier = Modifier, spacing: Float = 0f) {
    BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp,
        fontWeight = weight, letterSpacing = spacing.sp, lineHeight = (size*1.25f).sp))
}

@Composable
private fun RoundAction(icon: String, name: String, ink: Color, paper: Color, action: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(paper)
        .semantics { contentDescription = name }.clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) { Symbol(icon, ink, Modifier.size(23.dp)) }
}

@Composable
private fun Lab(dark: Boolean, theme: () -> Unit) {
    var tuning by rememberSaveable(stateSaver=opticalState) { mutableStateOf(MreOptics()) }
    var userTab by rememberSaveable { mutableIntStateOf(1) }
    var userIntensity by rememberSaveable { mutableFloatStateOf(.65f) }
    var reduced by rememberSaveable { mutableStateOf(false) }
    var preferGpu by rememberSaveable { mutableStateOf(true) }
    var navBackend by remember { mutableStateOf(MreRenderer.Starting) }
    var sliderBackend by remember { mutableStateOf(MreRenderer.Starting) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var mode by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    val pick = rememberPhoto({
        chosen = it
        mode = 1
        playing = false
        photoError = null
    }, { photoError = it })
    val counters = remember { ControlCounters() }
    var trial by remember { mutableStateOf<Trial?>(null) }
    val running = trial != null
    val selected = trial?.tab ?: userTab
    val intensity = trial?.value ?: userIntensity
    val vulkan = trial?.vulkan ?: preferGpu
    val page = if (dark) Color(0xFF090F1B) else Color(0xFFF3F6FB)
    val surface = if (dark) Color(0xFF171F30) else Color.White
    val ink = if (dark) Color(0xFFF4F7FF) else textDay
    val muted = if (dark) Color(0xFFADC0D9) else Color(0xFF526580)
    val accent = if (dark) tint else blue
    val outline = if (dark) Color(0xFF2B384D) else Color(0xFFE0E8F2)
    val wash = if (dark) Color(0xFF193558) else Color(0xFFE2EDFF)
    val radius = RoundedCornerShape(28.dp)
    val scroll = rememberScrollState()
    var testing by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (running) {
            testing = true
            scroll.scrollTo(0)
        } else if (testing) {
            withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
            testing = false
        }
    }
    Box(Modifier.fillMaxSize().background(page).safeDrawingPadding(), contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=540.dp).fillMaxWidth().verticalScroll(scroll)
            .padding(horizontal=18.dp, vertical=16.dp)) {
            if (!running) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(blue),
                        contentAlignment=Alignment.Center) {
                        Image(painterResource(R.drawable.mre_mark),null,Modifier.requiredSize(55.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Label("MRE Lab",ink,19,FontWeight.Bold, spacing=-.5f)
                        Label("By MubiLabs",muted,12,FontWeight.Medium)
                    }
                    RoundAction("reset","Reset controls",ink,surface) {
                        tuning=MreOptics()
                        userTab=1
                        userIntensity=.65f
                        reduced=false
                        preferGpu=true
                        grid=false
                        mode=0
                        playing=false
                        chosen=null
                        photoError=null
                    }
                    Spacer(Modifier.width(8.dp))
                    RoundAction(if(dark)"day" else "night",
                        if(dark)"Switch to light theme" else "Switch to dark theme",ink,surface,theme)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(accent,CircleShape))
                    Spacer(Modifier.width(7.dp))
                    Label("PHASE 05",accent,11,FontWeight.Bold,spacing=1.6f)
                }
                Label("Live glass",ink,32,FontWeight.Bold,Modifier.padding(top=2.dp),-1.2f)
                Spacer(Modifier.height(14.dp))
            }
            if (!running) {
                Modes(mode, dark) { next ->
                    playing = false
                    photoError = null
                    if (next == 1) pick() else {
                        mode = next
                        chosen = null
                    }
                }
                photoError?.let { Label(it,muted,13,modifier=Modifier.padding(vertical=6.dp)) }
                Spacer(Modifier.height(12.dp))
            }
            CompositionLocalProvider(LocalMreOptics provides tuning) {
                if (mode == 2) {
                    // Keep all three palettes resident for repeated tab changes.
                    val art = remember(dark,grid) {
                        if (grid) listOf(opticalGrid(dark,false)) else List(3) { ocean(it,dark) }
                    }
                    val scale = remember(dark,grid) { if (grid) opticalGrid(dark,true) else scaleArt(dark) }
                    MreBackdrop(art[if (grid) 0 else selected],
                        Modifier.fillMaxWidth().clip(radius).border(1.dp, outline.copy(.43f), radius),
                        waveCrop(intensity)) {
                        Column {
                            Row(Modifier.fillMaxWidth().padding(start=18.dp,end=12.dp,top=7.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Label("Navigation",ink,18,FontWeight.SemiBold,Modifier.weight(1f),-.45f)
                                Box(Modifier.heightIn(min=44.dp).clip(CircleShape)
                                    .clickable(enabled=!running,role=Role.Button) { grid = !grid },
                                    contentAlignment=Alignment.Center) {
                                    Label(if(grid) "Show waves" else "Show grid",accent,13,FontWeight.SemiBold,
                                        Modifier.background(surface.copy(.93f),CircleShape)
                                            .padding(horizontal=14.dp,vertical=7.dp))
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            MreNavigation(tabs,selected,{ if (!running) userTab=it }, Modifier.padding(horizontal=12.dp),
                                dark=dark,reducedMotion=reduced,preferVulkan=vulkan,enabled=!running,
                                onFrame=counters.navbarFrame, onRenderer={navBackend=it}) { i,color -> Symbol(tabs[i],color,Modifier.size(25.dp)) }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                    if (!running) Label("Drag the lens to bend the lines beneath it.",muted,13,
                        modifier=Modifier.padding(start=5.dp,top=8.dp,bottom=14.dp))
                    else Spacer(Modifier.height(10.dp))
                    Column(Modifier.fillMaxWidth().background(surface,radius).border(1.dp,outline,radius)
                        .padding(top=18.dp,bottom=10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically) {
                            Label(if(grid) "Grid intensity" else "Wave intensity",ink,17,FontWeight.SemiBold,Modifier.weight(1f),-.25f)
                            Label("${(intensity*100).roundToInt()}%",accent,15,FontWeight.SemiBold,
                                Modifier.background(wash,CircleShape).padding(horizontal=12.dp,vertical=6.dp))
                        }
                        MreBackdrop(scale, Modifier.padding(horizontal=10.dp,vertical=6.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp)), if (grid) waveCrop(intensity)
                            else androidx.compose.ui.geometry.Rect(0f,0f,1f,1f)) {
                            MreSlider(intensity,{ if (!running) userIntensity=it },"Intensity",
                                dark=dark,reducedMotion=reduced,preferVulkan=vulkan,enabled=!running,
                                onFrame=counters.sliderFrame, onRenderer={sliderBackend=it})
                        }
                    }
                } else {
                    val bitmap = chosen ?: remember(dark) { journal(dark) }
                    LiveStage(bitmap, mode==1, dark, reduced, playing, { playing=it },
                        selected,intensity,vulkan,running,counters,
                        { if (!running) userTab=it },{ if (!running) userIntensity=it },
                        { navBackend=it },{ sliderBackend=it })
                }
            }
            if (!running) {
                if (mode == 2) Spacer(Modifier.height(12.dp))
                OpticsPanel(tuning,dark,reduced) { tuning=it }
                Spacer(Modifier.height(12.dp))
            }
            if (!running) {
                Column(Modifier.fillMaxWidth().background(surface,radius).border(1.dp,outline,radius)) {
                    Row(Modifier.fillMaxWidth().toggleable(value=reduced,role=Role.Switch,onValueChange={reduced=it; if (it) playing=false})
                        .padding(horizontal=20.dp).heightIn(min=58.dp),verticalAlignment=Alignment.CenterVertically) {
                        Symbol("motion",accent,Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Label("Reduce motion",ink,15,FontWeight.Medium,Modifier.weight(1f))
                        Box(Modifier.size(47.dp,28.dp).background(if (reduced) blue else
                            if (dark) Color(0xFF475673) else Color(0xFFD2DAE6),CircleShape).padding(3.dp),
                            contentAlignment=if(reduced) Alignment.CenterEnd else Alignment.CenterStart) {
                            Box(Modifier.size(22.dp).background(Color.White,CircleShape))
                        }
                    }
                }
            }
            if (!running) {
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().background(surface,radius).border(1.dp,outline,radius)
                    .padding(bottom=16.dp)) {
                    Row(Modifier.fillMaxWidth().toggleable(value=vulkan,role=Role.Switch,onValueChange={preferGpu=it})
                        .heightIn(min=58.dp).padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically) {
                        Label("Vulkan rendering",ink,16,FontWeight.SemiBold,Modifier.weight(1f))
                        Box(Modifier.size(47.dp,28.dp).background(if (vulkan) blue else
                            if (dark) Color(0xFF475673) else Color(0xFFD2DAE6),CircleShape).padding(3.dp),
                            contentAlignment=if(vulkan) Alignment.CenterEnd else Alignment.CenterStart) {
                            Box(Modifier.size(22.dp).background(Color.White,CircleShape))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically) {
                        Backend("Navbar",navBackend,muted,accent,Modifier.weight(1f))
                        Backend("Slider",sliderBackend,muted,accent,Modifier.weight(1f))
                    }
                    if (vulkan && (navBackend == MreRenderer.Fallback || sliderBackend == MreRenderer.Fallback)) {
                        Label("Vulkan unavailable. Canvas is handling the affected controls.",muted,12,
                            modifier=Modifier.padding(start=20.dp,end=20.dp,top=10.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            FpsPanel(dark, vulkan, navBackend, sliderBackend, reduced, counters) { trial = it }
        }
    }
}

@Composable
private fun Backend(name: String, mode: MreRenderer, muted: Color, accent: Color, modifier: Modifier) {
    val label = when (mode) {
        MreRenderer.Starting -> "Starting…"
        MreRenderer.Vulkan -> "Vulkan"
        MreRenderer.Canvas, MreRenderer.Fallback -> "Canvas"
    }
    Row(modifier,verticalAlignment=Alignment.CenterVertically) {
        Label(name,muted,13)
        Spacer(Modifier.width(7.dp))
        Box(Modifier.size(6.dp).background(if(mode==MreRenderer.Vulkan) Color(0xFF16B780)
            else muted.copy(.55f),CircleShape))
        Spacer(Modifier.width(4.dp))
        Label(label,if(mode==MreRenderer.Vulkan)accent else muted,13,FontWeight.SemiBold)
    }
}

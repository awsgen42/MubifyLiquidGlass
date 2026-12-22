package studio.mubilabs.mre.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import studio.mubilabs.mre.MreSwitch
import studio.mubilabs.mre.MreIconButton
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
private fun RoundAction(icon: String, name: String, dark: Boolean, reduced: Boolean,
                        tuning: MreOptics, action: () -> Unit) {
    CompositionLocalProvider(LocalMreOptics provides tuning) {
        MreIconButton(name, action, dark=dark, reducedMotion=reduced, preferVulkan=false) {
            Symbol(icon,it,Modifier.size(22.dp))
        }
    }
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
    var switchBackend by remember { mutableStateOf(MreRenderer.Starting) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var mode by remember { mutableIntStateOf(3) }
    val buttons = mode == 3
    var cardIndex by rememberSaveable { mutableIntStateOf(0) }
    var favorites by rememberSaveable { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    val pick = rememberPhoto({
        chosen = it
        mode = 1
        playing = false
        photoError = null
    }, { photoError = it })
    val counters = remember(mode) { ControlCounters() }
    var trial by remember { mutableStateOf<Trial?>(null) }
    val running = trial != null
    val selected = trial?.tab ?: userTab
    val intensity = trial?.value ?: userIntensity
    val vulkan = trial?.vulkan ?: preferGpu
    var chat by rememberSaveable { mutableStateOf(true) }
    val chatState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    if (chat) {
        CompositionLocalProvider(LocalMreOptics provides tuning) {
            chatState.SaveableStateProvider("conversation") {
                ChatLab(dark,reduced,preferGpu, { chat=false }, theme)
            }
        }
        return
    }
    BackHandler(enabled=!running) { chat = true }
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
    var menuOpen by remember(mode,running) { mutableStateOf(false) }
    val menuVisible by rememberUpdatedState(menuOpen)
    val dismiss by rememberUpdatedState({ menuOpen = false })
    var host by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var stage by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BackHandler(enabled=menuOpen) { menuOpen = false }
    Box(Modifier.fillMaxSize().background(page).onGloballyPositioned { host = it }
        .pointerInput(Unit) {
            // Outside the artwork, close on down and swallow the dismissal
            // gesture so it cannot also reset the demo or launch a picker.
            awaitPointerEventScope {
                var blocking = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                    if (!blocking && menuVisible && down != null) {
                        val card = stage?.takeIf { it.isAttached }
                        val bounds = if (card != null) host?.localBoundingBoxOf(card) else null
                        if (bounds?.contains(down.position) != true) {
                            dismiss()
                            blocking = true
                        }
                    }
                    if (blocking) event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) blocking = false
                }
            }
        }.safeDrawingPadding(), contentAlignment=Alignment.TopCenter) {
        Column(Modifier.widthIn(max=540.dp).fillMaxWidth().verticalScroll(scroll)
            .padding(horizontal=18.dp, vertical=16.dp)) {
            if (!running) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(blue),
                        contentAlignment=Alignment.Center) {
                        Image(painterResource(R.drawable.mre_mark),null,Modifier.requiredSize(55.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f).clickable { chat = true }
                        .semantics { contentDescription = "Open live chat" }) {
                        Label("MRE Lab",ink,19,FontWeight.Bold, spacing=-.5f)
                        Label("‹  Live chat",accent,13,FontWeight.Medium)
                    }
                    RoundAction("reset","Reset controls",dark,reduced,tuning) {
                        tuning=MreOptics()
                        userTab=1
                        userIntensity=.65f
                        reduced=false
                        preferGpu=true
                        grid=false
                        mode=3
                        cardIndex=0
                        playing=false
                        chosen=null
                        photoError=null
                    }
                    RoundAction(if(dark)"day" else "night",
                        if(dark)"Switch to light theme" else "Switch to dark theme",dark,reduced,tuning,theme)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(accent,CircleShape))
                    Spacer(Modifier.width(7.dp))
                    Label("PHASE 09",accent,11,FontWeight.Bold,spacing=1.6f)
                }
                Label(if(buttons) "Glass actions" else "Glass in motion",ink,32,FontWeight.Bold,Modifier.padding(top=2.dp),-1.2f)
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
                if (buttons) {
                    Actions(cardIndex,favorites,
                        { cardIndex = (cardIndex + 1) % titles.size },
                        { favorites = favorites xor (1 shl cardIndex) },
                        { cardIndex = (cardIndex + titles.size - 1) % titles.size }, theme,
                        menuOpen, { menuOpen = it }, { stage = it },
                        dark,reduced,vulkan,trial,counters,
                        { navBackend=it }, { sliderBackend=it }, { switchBackend=it })
                } else if (mode == 2) {
                    // Keep all three palettes resident for repeated tab changes.
                    val art = remember(dark,grid) {
                        if (grid) listOf(opticalGrid(dark,false)) else List(3) { ocean(it,dark) }
                    }
                    val scale = remember(dark,grid) { if (grid) opticalGrid(dark,true) else scaleArt(dark) }
                    MreBackdrop(art[if (grid) 0 else selected],
                        Modifier.fillMaxWidth().clip(radius).border(1.dp, outline.copy(.43f), radius),
                        waveCrop(intensity)) {
                        Column {
                            Row(Modifier.fillMaxWidth().padding(start=18.dp,end=4.dp,top=4.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                Label("Navigation",ink,18,FontWeight.SemiBold,Modifier.weight(1f),-.45f)
                                StageSwitch(trial?.checked ?: grid, { grid = it },
                                    if (running) "Switch" else "Grid", dark, reduced, vulkan,
                                    !running, counters, { switchBackend=it })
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
                    LiveStage(bitmap, mode==1, dark, reduced, trial?.checked ?: playing, { playing=it },
                        selected,intensity,vulkan,running,counters,
                        { if (!running) userTab=it },{ if (!running) userIntensity=it },
                        { navBackend=it },{ sliderBackend=it },{ switchBackend=it })
                }
            }
            if (!running) {
                if (mode == 2) Spacer(Modifier.height(12.dp))
                OpticsPanel(tuning,dark,reduced) { tuning=it }
                Spacer(Modifier.height(12.dp))
            }
            if (!running) {
                // These two controls configure the renderer. Keep them on Canvas so
                // changing the backend never tears down the switch under the finger.
                CompositionLocalProvider(LocalMreOptics provides tuning) {
                    Column(Modifier.fillMaxWidth().background(surface,radius).border(1.dp,outline,radius)
                        .padding(start=18.dp,end=6.dp,top=4.dp,bottom=14.dp)) {
                        MreSwitch(reduced, { reduced=it; if (it) playing=false }, "Reduce motion",
                            Modifier.fillMaxWidth(), dark=dark, reducedMotion=reduced,
                            preferVulkan=false) {
                            Label(it,ink,15,FontWeight.Medium)
                        }
                        Box(Modifier.padding(end=12.dp).fillMaxWidth().height(1.dp).background(outline))
                        MreSwitch(vulkan, { preferGpu=it }, "Vulkan rendering",
                            Modifier.fillMaxWidth(), dark=dark, reducedMotion=reduced,
                            preferVulkan=false) {
                            Label(it,ink,15,FontWeight.Medium)
                        }
                        Row(Modifier.fillMaxWidth().padding(end=12.dp,top=2.dp)) {
                            Backend(if (buttons) "Button" else "Navbar",navBackend,muted,accent,Modifier.weight(1f))
                            Backend(if (buttons) "Icon" else "Slider",sliderBackend,muted,accent,Modifier.weight(1f))
                            Backend(if (buttons) "Menu" else "Switch",switchBackend,muted,accent,Modifier.weight(1f))
                        }
                        if (vulkan && trialBackend(navBackend,sliderBackend,switchBackend) == MreRenderer.Fallback) {
                            Label("Vulkan unavailable. Canvas is handling the affected controls.",muted,12,
                                modifier=Modifier.padding(end=12.dp,top=10.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            key(mode) {
                FpsPanel(dark, vulkan, navBackend, sliderBackend, switchBackend, reduced,
                    counters, buttons) { trial = it }
            }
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
    Column(modifier) {
        Label(name,muted,12)
        Row(Modifier.padding(top=3.dp),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(if(mode==MreRenderer.Vulkan) Color(0xFF16B780)
                else muted.copy(.55f),CircleShape))
            Spacer(Modifier.width(5.dp))
            Label(label,if(mode==MreRenderer.Vulkan)accent else muted,13,FontWeight.SemiBold)
        }
    }
}

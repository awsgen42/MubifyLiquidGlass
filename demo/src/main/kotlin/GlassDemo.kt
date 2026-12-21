package studio.mubilabs.glasslab

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.snap
import androidx.compose.ui.semantics.*
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.mubilabs.glass.live.*

private val blue = Color(0xFF175EE0)
private const val initialPrism = .78f
private const val headerBlurKey = "header_blur"
private const val navBlurKey = "nav_blur"
private const val bubbleBlurKey = "bubble_blur"
private const val bendingKey = "glass_bending"
private const val refractionKey = "refraction"
private const val widthKey = "bubble_width"
private const val heightKey = "bubble_height"
private const val defaultSizePosition = .5f // 100% on either 80–120% rail
private const val stretchKey = "bubble_stretch"
private const val speedKey = "animation_speed"
private const val defaultStretch = .60f
private const val defaultSpeedPosition = 1f / 3f // 1× on the 0.5×–2× rail
private const val defaultOptics = 1f
private const val defaultNavBlur = 3f / MaxNavBlurDp
private const val defaultBubbleBlur = 0f
private val swatches = listOf(
    Color(0xFFFF7860), Color(0xFFFFB730), Color(0xFF5ADAC2),
    Color(0xFF2786FF), Color(0xFF6954F9), Color(0xFFFB83C1)
)

@Composable
fun GlassDemo() {
    var dark by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(GlassMode.Lens.name) }
    var form by rememberSaveable { mutableStateOf(LensShape.Orb.name) }
    val shape = LensShape.valueOf(form)
    var motion by rememberSaveable { mutableStateOf(true) }
    var reduce by rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("glass_lab", android.content.Context.MODE_PRIVATE) }
    // Keep the v0.14 normalized value, including a deliberate zero.
    fun readSetting(key: String, default: Float): Float =
        prefs.getFloat(key, default).let { if (it.isFinite()) it.coerceIn(0f, 1f) else default }
    val headerBlur = rememberSaveable { mutableFloatStateOf(readSetting(headerBlurKey, 0f)) }
    val headerScope = rememberCoroutineScope()
    val titleClearance = with(LocalDensity.current) { 96.dp.roundToPx() }
    val navBlur = rememberSaveable { mutableFloatStateOf(readSetting(navBlurKey, defaultNavBlur)) }
    val bubbleBlur = rememberSaveable { mutableFloatStateOf(readSetting(bubbleBlurKey, defaultBubbleBlur)) }
    val bending = rememberSaveable { mutableFloatStateOf(readSetting(bendingKey, defaultOptics)) }
    val refraction = rememberSaveable { mutableFloatStateOf(readSetting(refractionKey, defaultOptics)) }
    val bubbleWidth = rememberSaveable { mutableFloatStateOf(readSetting(widthKey, defaultSizePosition)) }
    val bubbleHeight = rememberSaveable { mutableFloatStateOf(readSetting(heightKey, defaultSizePosition)) }
    val stretch = rememberSaveable { mutableFloatStateOf(readSetting(stretchKey, defaultStretch)) }
    val speed = rememberSaveable { mutableFloatStateOf(readSetting(speedKey, defaultSpeedPosition)) }
    // Persist only the released slider. Another control may still be under a finger.
    fun saveSetting(key: String, value: Float) {
        prefs.edit().putFloat(key, value).apply()
    }
    var tint by rememberSaveable { mutableFloatStateOf(.56f) }
    var prism by rememberSaveable { mutableFloatStateOf(initialPrism) }
    var clarity by rememberSaveable { mutableFloatStateOf(.90f) }
    var backdrop by rememberSaveable { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    val lensAnchor = remember { mutableStateOf(Rect.Zero) }
    val moreAnchor = remember { mutableStateOf(Rect.Zero) }
    var lastPrism by rememberSaveable { mutableFloatStateOf(initialPrism) }
    fun showOptions(at: Rect) {
        menuAnchor = at
        menuOpen = true
    }
    fun setPrismEnabled(enabled: Boolean) {
        if (enabled) {
            if (prism == 0f) prism = lastPrism
        } else if (prism > 0f) {
            lastPrism = prism
            prism = 0f
        }
    }
    fun resetGlass() {
        prism = initialPrism
        lastPrism = initialPrism
        clarity = .90f
        tint = .56f
        headerBlur.floatValue = 0f
        navBlur.floatValue = defaultNavBlur
        bubbleBlur.floatValue = defaultBubbleBlur
        bending.floatValue = defaultOptics
        refraction.floatValue = defaultOptics
        bubbleWidth.floatValue = defaultSizePosition
        bubbleHeight.floatValue = defaultSizePosition
        stretch.floatValue = defaultStretch
        speed.floatValue = defaultSpeedPosition
        prefs.edit().putFloat(headerBlurKey, 0f)
            .putFloat(navBlurKey, defaultNavBlur)
            .putFloat(bubbleBlurKey, defaultBubbleBlur)
            .putFloat(bendingKey, defaultOptics)
            .putFloat(refractionKey, defaultOptics)
            .putFloat(widthKey, defaultSizePosition)
            .putFloat(heightKey, defaultSizePosition)
            .putFloat(stretchKey, defaultStretch)
            .putFloat(speedKey, defaultSpeedPosition).apply()
        motion = true
        form = LensShape.Orb.name
        backdrop = 0
        selected = GlassMode.Lens.name
    }
    fun nextShape() { form = LensShape.entries[(shape.ordinal+1) % LensShape.entries.size].name }
    val requested = GlassMode.valueOf(selected)
    val available = if (androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated)
        effectiveGlassMode(requested) else GlassMode.Solid
    val check = rememberCheckSession(available.name)
    val list = rememberLazyListState()
    val anchors = remember { FinderAnchors() }
    val paper = if (dark) Color(0xFF0B101A) else Color(0xFFF2F5FB)
    val ink = if (dark) Color.White else Color(0xFF0C192F)
    val status = when {
        available == GlassMode.Solid && requested != available -> "Solid fallback"
        available != requested -> "${available.name} · lens needs Android 13+"
        requested == GlassMode.Lens -> "Lens mode"
        requested == GlassMode.Blur -> "Blur mode"
        else -> "Solid surface"
    }
    val active = available != GlassMode.Solid
    val tilt = rememberGlassTilt(motion && !reduce && active)
    val mute = if (dark) Color(0xFFACBCD2) else Color(0xFF4C5E74)
    val surface by animateColorAsState(if (dark) Color(0xFF182234) else Color.White,
        if (reduce) snap() else tween(170), label = "Theme surface")
    val hint = when {
        !active -> "Available with glass effects"
        reduce -> "Paused by Reduce motion"
        !motion -> "Off"
        else -> when (tilt.source) {
            TiltSource.Gyroscope -> "Gyroscope active"
            TiltSource.Gravity -> "Using gravity sensor"
            TiltSource.Accelerometer -> "Using accelerometer"
            TiltSource.Unavailable -> "No motion sensor available"
            TiltSource.Off -> "Waiting for motion sensor"
        }
    }
    LabControls(navBlur, bubbleBlur, bubbleWidth, bubbleHeight, stretch, speed,
        bending, refraction, if (reduce) 0f else prism) {
        GlassClarity(clarity) {
            GlassEnvironment(if (motion) tilt else null, reduce, tint) {
                LiveGlassScene(
                    modifier = Modifier.fillMaxSize(),
                    mode = requested, background = paper,
                    scene = {
                        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 104.dp)) {
                            item("optics") {
                                LiveGlassScene(
                                    anchors.mark(LabTarget.LENS).fillMaxWidth().height(324.dp), mode = requested,
                                    background = Color(0xFF174DCE),
                                    scene = {
                                        Crossfade(backdrop, Modifier.matchParentSize().clipToBounds(),
                                            if (reduce) snap() else tween(245), label = "Test background") { index ->
                                            LabArt(index, Modifier.fillMaxSize())
                                        }
                                    },
                                    controls = {
                                        MorphingGlassLens(
                                            shape, { nextShape() }, onLongClick = { showOptions(lensAnchor.value) },
                                            modifier = Modifier.fillMaxSize().padding(top = 76.dp, bottom = 34.dp),
                                            dark = dark
                                        ) {
                                            Canvas(Modifier.align(Alignment.Center).size(34.dp)
                                                .onGloballyPositioned { lensAnchor.value = it.boundsInRoot() }
                                                .semantics {
                                                    contentDescription = "Change lens shape"
                                                    stateDescription = form
                                                }) {
                                                val grip = if (active) Color.White else ink
                                                val step = 6.dp.toPx()
                                                for (i in -1..1) for (j in 0..1) {
                                                    val at = center + Offset(i * step, (j - .5f) * step)
                                                    if (active) drawCircle(Color(0x6008235F), 2.55.dp.toPx(), at)
                                                    drawCircle(grip, 1.6.dp.toPx(), at)
                                                }
                                            }
                                        }
                                        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 17.dp)) {
                                            Label("Drag to move · Tap to reshape · Hold for menu", Color.White, 13, FontWeight.Medium, 1)
                                        }
                                    }
                                )
                                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                                    NeutralSelector(LensShape.entries.map { it.name }, shape.ordinal,
                                        { form = LensShape.entries[it].name },
                                        anchors.mark(LabTarget.SHAPE).background(surface, RoundedCornerShape(34.dp)),
                                        dark = dark, reducedMotion = reduce)
                                    Spacer(Modifier.height(12.dp))
                                    StretchPreview(dark, reduce, requested)
                                    Spacer(Modifier.height(5.dp))
                                    Label("Tap or drag between tabs", mute, 13, lines = 2)
                                    Spacer(Modifier.height(9.dp))
                                    Row(anchors.mark(LabTarget.OPTIONS).fillMaxWidth().padding(start = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween) {
                                        Box(Modifier.weight(1f)) {
                                            Label("Glass settings", ink, 19, FontWeight.SemiBold, 2)
                                        }
                                        LiquidGlassButton({ resetGlass() }, dark = dark) { color ->
                                            Label("Reset", color, 15, FontWeight.SemiBold, 1)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        LiquidGlassIconButton(
                                            "Glass options", { showOptions(moreAnchor.value) },
                                            Modifier.onGloballyPositioned { moreAnchor.value = it.boundsInRoot() },
                                            dark = dark
                                        ) { color ->
                                            Canvas(Modifier.size(22.dp)) {
                                                for (i in -1..1) drawCircle(color, 1.8.dp.toPx(),
                                                    center + Offset(i * 6.2.dp.toPx(),0f))
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(9.dp))
                                    Column(Modifier.fillMaxWidth().background(surface, RoundedCornerShape(24.dp))) {
                                        TintBar(prism, !reduce, ink, mute, prism = true, reducedMotion = reduce,
                                            onToggle = ::setPrismEnabled, modifier = anchors.mark(LabTarget.PRISM)) {
                                            prism = it
                                            if (it > 0f) lastPrism = it
                                        }
                                        Divider(mute)
                                        TintBar(clarity, active, ink, mute, clarity = true, reducedMotion = reduce,
                                            modifier = anchors.mark(LabTarget.CLARITY)) { clarity = it }
                                        Divider(mute)
                                        TintBar(tint, active, ink, mute, reducedMotion = reduce,
                                            modifier = anchors.mark(LabTarget.TINT)) { tint = it }
                                        Divider(mute)
                                        OpticsBar(LabTarget.HEADER_BLUR, headerBlur, active, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.HEADER_BLUR)
                                        ) { saveSetting(headerBlurKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.NAV_BLUR, navBlur, active, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.NAV_BLUR)
                                        ) { saveSetting(navBlurKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.BUBBLE_BLUR, bubbleBlur, active, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.BUBBLE_BLUR)
                                        ) { saveSetting(bubbleBlurKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.BENDING, bending, requested != GlassMode.Solid && !reduce,
                                            ink, mute, reduce, modifier = anchors.mark(LabTarget.BENDING),
                                            disabledReason = if (reduce) "Paused by Reduce motion" else "Unavailable in Solid mode"
                                        ) { saveSetting(bendingKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.REFRACTION, refraction, available == GlassMode.Lens,
                                            ink, mute, reduce, modifier = anchors.mark(LabTarget.REFRACTION),
                                            disabledReason = "Requires Lens mode on Android 13 or newer"
                                        ) { saveSetting(refractionKey, it) }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Column(Modifier.fillMaxWidth().background(surface, RoundedCornerShape(24.dp))) {
                                        Setting("Tilt reflections", hint, motion && !reduce && active, !reduce && active,
                                            ink, mute, reduce, anchors.mark(LabTarget.TILT)) { motion = it }
                                        Divider(mute)
                                        Setting("Reduce motion", null, reduce, true, ink, mute, reduce, anchors.mark(LabTarget.REDUCE)) { reduce = it }
                                        Divider(mute)
                                        OpticsBar(LabTarget.WIDTH, bubbleWidth, true, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.WIDTH)
                                        ) { saveSetting(widthKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.HEIGHT, bubbleHeight, true, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.HEIGHT)
                                        ) { saveSetting(heightKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.STRETCH, stretch, !reduce, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.STRETCH),
                                            disabledReason = "Paused by Reduce motion"
                                        ) { saveSetting(stretchKey, it) }
                                        Divider(mute)
                                        OpticsBar(LabTarget.SPEED, speed, !reduce, ink, mute, reduce,
                                            modifier = anchors.mark(LabTarget.SPEED),
                                            disabledReason = "Paused by Reduce motion"
                                        ) { saveSetting(speedKey, it) }
                                    }
                                    FrameCheck(dark, check, Modifier.padding(top = 14.dp).then(anchors.mark(LabTarget.FRAMES)))
                                }
                            }
                            item {
                                Column(Modifier.fillMaxWidth().padding(18.dp, 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Label("Message preview", ink, 18, FontWeight.Bold)
                                    Bubble("Got the colors for the new theme?", ink, if (dark) Color(0xFF212C3E) else Color.White)
                                    Bubble("Here’s the palette.", Color.White, blue, true)
                                    Box(Modifier.align(Alignment.End).fillMaxWidth(.82f).clip(RoundedCornerShape(20.dp))) {
                                        ColorBoard(Modifier.fillMaxWidth().height(156.dp))
                                    }
                                    Bubble("I like that blue.", ink, if (dark) Color(0xFF212C3E) else Color.White)
                                }
                            }
                            item {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                                    Label("Grid test", ink, 18, FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Label("Scroll the grid under the title. In Lens mode, watch the lines bend at the edges.", ink, 15)
                                    Spacer(Modifier.height(14.dp))
                                    Grid(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(22.dp)))
                                }
                            }
                            item {
                                GlassGroupLab(dark, reduce, ink, GlassMode.valueOf(selected))
                            }
                        }
                    },
                    controls = {
                        val headerRadius by remember(headerBlur) {
                            derivedStateOf { navBlurRadius(headerBlur.floatValue).dp }
                        }
                        GlassHeaderBlur(headerRadius) {
                            Row(Modifier.align(Alignment.TopCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LiquidGlassHeader(Modifier.weight(1f).clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null, role = Role.Button, onClickLabel = "Adjust header glass"
                                ) {
                                    headerScope.launch {
                                        anchors.show(LabTarget.HEADER_BLUR, list, titleClearance, reduce)
                                    }
                                }, dark = dark) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                        .padding(start = 13.dp, end = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Canvas(Modifier.size(32.dp)) {
                                            drawCircle(blue)
                                            for (i in 0..2) drawCircle(
                                                Color.White.copy(alpha = 1f - .22f * i), size.width * .225f,
                                                center.copy(x = size.width * (.39f + .11f * i)), style = Stroke(1.4.dp.toPx())
                                            )
                                        }
                                        Column(Modifier.weight(1f).padding(start = 9.dp, top = 6.dp, bottom = 6.dp)) {
                                            Label("Mubify Glass", ink, 17, FontWeight.Bold, 1)
                                            Label(if (check.state == CheckState.Running) "Measuring frames" else status,
                                                ink, 12, lines = 2)
                                        }
                                    }
                                }
                                LiquidGlassIconButton("Change backdrop", { backdrop = (backdrop+1) % 3 },
                                    Modifier.semantics {
                                        stateDescription = when (backdrop) { 0 -> "Waves"; 1 -> "Type"; else -> "Grid" }
                                    }, dark = dark
                                ) { color -> BackdropIcon(color, Modifier.size(22.dp)) }
                                val description = if (dark) "Use light theme" else "Use dark theme"
                                LiquidGlassToggleButton(dark, { dark = it },
                                    Modifier.semantics { contentDescription = description },
                                    dark = dark, compact = true
                                ) { color ->
                                    Canvas(Modifier.size(22.dp)) {
                                        val r = size.minDimension / 2f
                                        if (dark) {
                                            drawCircle(color, r * .46f)
                                            repeat(8) {
                                                val a = it * Math.PI / 4
                                                val ray = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
                                                drawLine(color, center + ray * (.7f * r), center + ray * r, 2.dp.toPx(), StrokeCap.Round)
                                            }
                                        } else {
                                            val disk = Path().apply { addOval(Rect(center, r * .90f)) }
                                            val cut = Path().apply { addOval(Rect(Offset(r * 1.47f, r * .59f), r * .82f)) }
                                            drawPath(Path.combine(PathOperation.Difference, disk, cut), color)
                                        }
                                    }
                                }
                            }
                        }
                        Row(Modifier.align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .widthIn(max = 430.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassNav(
                                labels = GlassMode.entries.map { it.name },
                                selected = requested.ordinal,
                                onSelect = { selected = GlassMode.entries[it].name },
                                modifier = Modifier.weight(1f),
                                dark = dark,
                                reducedMotion = reduce,
                                icon = { i, color -> ModeIcon(i, color, dark) }
                            )
                            FinderButton(list, anchors, dark, reduce)
                        }
                        LiquidGlassContextMenu(
                            expanded = menuOpen, anchor = menuAnchor, title = "Glass options",
                            items = listOf(
                                GlassMenuAction("Next shape", { nextShape() },
                                    icon = { MenuMark(0, it) }),
                                GlassMenuAction("Next backdrop", { backdrop = (backdrop+1) % 3 },
                                    icon = { BackdropIcon(it,Modifier.size(22.dp)) }),
                                GlassMenuAction(if (prism > 0f) "Disable prism" else "Enable prism", {
                                    setPrismEnabled(prism == 0f)
                                }, icon = { MenuMark(1, it) }, enabled = !reduce),
                                GlassMenuAction("Reset glass", { resetGlass() },
                                    icon = { MenuMark(2, it) }, dividerBefore = true)
                            ),
                            onDismissRequest = { menuOpen = false }, dark = dark, reducedMotion = reduce
                        )
                    }
                )
            }
        }
    }
}

// One scope covers the scrolling controls, nested lens, header, menu and
// bottom bar. A movement within a displayed step stays local to the thumb.
@Composable
private fun LabControls(
    nav: FloatState, bubble: FloatState, width: FloatState, height: FloatState,
    stretch: FloatState, speed: FloatState, bending: FloatState, refraction: FloatState,
    prism: Float, content: @Composable () -> Unit
) {
    val barRadius by remember(nav) { derivedStateOf { navBlurRadius(nav.floatValue) } }
    val bubbleRadius by remember(bubble) { derivedStateOf { navBlurRadius(bubble.floatValue) } }
    val widthScale by remember(width) { derivedStateOf { bubbleSizePercent(width.floatValue) / 100f } }
    val heightScale by remember(height) { derivedStateOf { bubbleSizePercent(height.floatValue) / 100f } }
    val expansion by remember(stretch) { derivedStateOf { stretchPercent(stretch.floatValue) / 100f } }
    val multiplier by remember(speed) { derivedStateOf { navSpeed(speed.floatValue) } }
    GlassOptics(bending = bending.floatValue, refraction = refraction.floatValue) {
        GlassPrism(prism) {
            GlassControls(widthScale = widthScale, heightScale = heightScale,
                stretch = expansion, speed = multiplier,
                trackBlur = barRadius.dp, bubbleBlur = bubbleRadius.dp, content = content)
        }
    }
}

@Composable
private fun Divider(mute: Color) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 17.dp).height(1.dp)
        .background(mute.copy(alpha = .13f)))
}

@Composable
private fun Setting(
    title: String, sub: String?, checked: Boolean, enabled: Boolean, ink: Color,
    mute: Color, reduce: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit
) {
    LiquidGlassSwitchRow(checked, onChange,
        modifier.fillMaxWidth().heightIn(min = if (sub == null) 58.dp else 68.dp)
            .padding(horizontal = 14.dp), enabled, ink.luminance() > .5f, reduce
    ) {
        Column(Modifier.padding(start = 3.dp, top = 8.dp, bottom = 8.dp, end = 8.dp)) {
            Label(title, if (enabled) ink else mute, 16, FontWeight.Medium, 2)
            if (sub != null) Label(sub, mute, 13, lines = 2)
        }
    }
}

@Composable
internal fun TintBar(value: Float, enabled: Boolean, ink: Color, mute: Color,
                    clarity: Boolean = false, reducedMotion: Boolean = false,
                    prism: Boolean = false, onToggle: ((Boolean) -> Unit)? = null,
                    modifier: Modifier = Modifier, update: (Float) -> Unit) {
    val title = when {
        prism -> "Prism RGB"
        clarity -> "Clarity"
        else -> "Glass tint"
    }
    val paused = prism && !enabled
    val reading = when {
        paused -> "Paused by Reduce motion"
        !enabled -> "Opaque"
        prism && value == 0f -> "Off"
        else -> "${(value*100).roundToInt()}%"
    }
    Column(modifier.fillMaxWidth().padding(start=17.dp, end=17.dp,
        top=if (onToggle == null) 8.dp else 3.dp, bottom=1.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Label(title, if (enabled) ink else mute, 16, FontWeight.Medium)
            }
            if (!paused) Label(reading, mute, 14, FontWeight.Medium)
            if (onToggle != null) {
                Spacer(Modifier.width(8.dp))
                LiquidGlassSwitch(enabled && value > 0f, onToggle, Modifier.semantics {
                    contentDescription = "Prism effect"
                }, enabled, ink.luminance() > .5f, reducedMotion)
            }
        }
        if (paused) Label(reading, mute, 13, lines = 2)
        LiquidGlassSlider(
            value = value,
            onValueChange = update,
            enabled = enabled,
            dark = ink.luminance() > .5f,
            reducedMotion = reducedMotion,
            modifier = Modifier.semantics {
                contentDescription = when {
                    prism -> "Adjust Prism RGB"
                    clarity -> "Adjust clarity"
                    else -> "Adjust tint"
                }
                stateDescription = reading
            }
        )
    }
}

@Composable
private fun MenuMark(kind: Int, ink: Color) {
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        val stroke = Stroke(1.8f*u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun pt(x: Float,y: Float) = Offset(u*x,u*y)
        when (kind) {
            0 -> {
                drawCircle(ink, 6f*u, pt(8.25f, 8.25f), style = stroke)
                drawRoundRect(ink, pt(10f,10f), Size(11.4f*u,11.4f*u),
                    androidx.compose.ui.geometry.CornerRadius(3f*u),style = stroke)
            }
            1 -> {
                val prism = Path().apply {
                    moveTo(u*12,u*2.6f); lineTo(u*22,u*20f)
                    lineTo(u*2,u*20f); close()
                }
                drawPath(prism, ink, style = stroke)
                drawLine(ink,pt(12f,2.6f),pt(15f,20f),1.6f*u)
            }
            else -> {
                drawArc(ink, -132f, 290f, false, pt(3f,3f), Size(u*18,u*18), style = stroke)
                val arrow = Path().apply {
                    moveTo(5.1f*u,1.9f*u); lineTo(5.1f*u,7.5f*u); lineTo(10.5f*u,7.5f*u)
                }
                drawPath(arrow,ink,style=stroke)
            }
        }
    }
}

@Composable
private fun ColumnScope.Bubble(text: String, ink: Color, surface: Color, sent: Boolean = false) {
    Box(Modifier.align(if (sent) Alignment.End else Alignment.Start).widthIn(max = 274.dp)
        .background(surface, RoundedCornerShape(19.dp, 19.dp, if (sent) 5.dp else 19.dp, if (sent) 19.dp else 5.dp))
        .padding(horizontal = 15.dp, vertical = 11.dp)) {
        Label(text, ink, 15)
    }
}

@Composable
private fun Label(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.Normal, lines: Int = 6) {
    BasicText(text, style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight,
        lineHeight = (size + 5).sp), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ColorBoard(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width / swatches.size
        val h = size.height / 4
        swatches.forEachIndexed { i, color ->
            for (j in 0..3) {
                val tone = when (j) {
                    0 -> lerp(color, Color.White, .52f)
                    1 -> color
                    else -> lerp(color, Color(0xFF101333), (j - 1) * .27f)
                }
                drawRect(tone, Offset(i * w, j * h), Size(w + 1f, h + 1f))
            }
        }
    }
}

@Composable
private fun Grid(modifier: Modifier) {
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(Color(0xFF1ECAED), blue, Color(0xFF5B36CE), Color(0xFFFA779B))))
        val step = 16.dp.toPx()
        for (i in 0..(size.width / step).toInt())
            drawLine(Color.White, Offset(i * step, 0f), Offset(i * step, size.height), 1.dp.toPx())
        for (i in 0..(size.height / step).toInt())
            drawLine(Color.White, Offset(0f, i * step), Offset(size.width, i * step), 1.dp.toPx())
    }
}

@Composable
private fun GlassGroupLab(dark: Boolean, reduce: Boolean, ink: Color, mode: GlassMode) {
    var page by rememberSaveable { mutableIntStateOf(2) }
    var value by rememberSaveable { mutableIntStateOf(5) }
    var action by rememberSaveable { mutableStateOf("Ready") }
    val bg = if (dark) Color(0xFF18283C) else Color(0xFFE5F0F4)
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Label("Glass controls", ink, 18, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LiveGlassScene(Modifier.fillMaxWidth().height(246.dp).clip(RoundedCornerShape(22.dp)),
            mode = mode, background = bg, scene = {
                Canvas(Modifier.fillMaxSize()) {
                    val pitch = 30.dp.toPx()
                    val line = if (dark) Color.White.copy(alpha=.12f) else Color(0xFF7A98A6).copy(alpha=.22f)
                    for (i in 0..(size.width/pitch).toInt()) drawLine(line, Offset(i*pitch,0f), Offset(i*pitch,size.height), 1.dp.toPx())
                    for (i in 0..(size.height/pitch).toInt()) drawLine(line, Offset(0f,i*pitch), Offset(size.width,i*pitch), 1.dp.toPx())
                }
            }, controls = {
                Column(Modifier.align(Alignment.Center), horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    LiquidGlassActionGroup(listOf(
                        GlassGroupAction("Favorite", { action = "Favorited" }) { c -> Label("♡",c,25) },
                        GlassGroupAction("Share", { action = "Share selected" }) { c -> Label("↗",c,25) },
                        GlassGroupAction("Add", { action = "Added" }) { c -> Label("+",c,25) }
                    ), dark=dark,reducedMotion=reduce)
                    LiquidGlassPageIndicator(6,page,{ page=it },dark=dark,reducedMotion=reduce)
                    LiquidGlassStepper(value,{ value=it },dark=dark,reducedMotion=reduce)
                    Label("$action · Page ${page+1} · $value",ink,13,lines=1)
                }
            })
    }
}

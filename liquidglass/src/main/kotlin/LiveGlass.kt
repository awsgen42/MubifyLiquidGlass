package studio.mubilabs.glass.live

import android.os.Build
import android.app.ActivityManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.sqrt
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

internal val LocalClarity = compositionLocalOf { .85f }

/** 0 is softer diffusion, 1 gives the clearest lens. Existing 0.2 calls stay valid. */
@Composable
fun GlassClarity(value: Float, content: @Composable () -> Unit) {
    require(value in 0f..1f)
    CompositionLocalProvider(LocalClarity provides value, content = content)
}

internal fun diffusionDp(mode: GlassMode, loupe: Boolean, clarity: Float): Float {
    val soft = (1f - clarity.coerceIn(0f, 1f))
    return when {
        mode == GlassMode.Solid -> 0f
        mode == GlassMode.Blur -> 1.30f + 10.70f * soft * (.63f + .37f * soft)
        loupe -> {
            // Fade continuously to a zero-slope shoulder at 80% clarity.
            val amount = ((.8f - clarity).coerceIn(0f, .8f)) / .8f
            4f * amount * amount
        }
        else -> .82f + 7.18f * soft * (.58f + .42f * soft)
    }
}

/** Maximum background blur for a navigation strip, in dp. */
const val MaxNavBlurDp = 12f
private val LocalNavBlur = compositionLocalOf { 0f }
private val LocalBubbleBlur = compositionLocalOf { 0f }
// Only a change between zero and non-zero track blur affects the clear
// fallback. Dragging the track slider should not rebuild the bubble.
private val LocalBlurredTrack = compositionLocalOf { false }
internal val LocalSolid = compositionLocalOf { false }

internal val LocalGlassBending = compositionLocalOf { 1f }
internal val LocalRefraction = compositionLocalOf { 1f }

/**
 * Scale curved-edge deformation in moving navigation and the background
 * refraction of lens surfaces independently. Zero leaves a round capsule
 * with stationary ink or an undisplaced edge sample, respectively.
 */
@Composable
fun GlassOptics(bending: Float = 1f, refraction: Float = 1f, content: @Composable () -> Unit) {
    require(bending in 0f..1f) { "Glass bending must be 0..1" }
    require(refraction in 0f..1f) { "Refraction must be 0..1" }
    CompositionLocalProvider(
        LocalGlassBending provides bending,
        LocalRefraction provides refraction,
        content = content
    )
}

/** Preserve the single-radius API for clients that want matching surfaces. */
@Composable
fun GlassNavBlur(radius: Dp, content: @Composable () -> Unit) {
    GlassNavBlur(radius, radius, content)
}

/**
 * The track and moving lens read the original scene independently.
 * Both radii are in 0..12 dp. A zero bubble radius exposes a sharp view,
 * even when the track is blurred. Neither filter processes foreground ink.
 */
@Composable
fun GlassNavBlur(radius: Dp, bubbleRadius: Dp, content: @Composable () -> Unit) {
    require(radius.value in 0f..MaxNavBlurDp) { "Track blur must be 0..12 dp" }
    require(bubbleRadius.value in 0f..MaxNavBlurDp) { "Bubble blur must be 0..12 dp" }
    CompositionLocalProvider(
        LocalNavBlur provides radius.value,
        LocalBubbleBlur provides bubbleRadius.value,
        LocalBlurredTrack provides (radius.value > 0f),
        content = content
    )
}

// Bypassing a zero Gaussian is safe. Bypassing the source draw is not
// safe when an already-blurred strip sits under the clear capsule.
internal fun restoreNavSource(mode: GlassMode, bubble: Boolean, blur: Float,
                              blurredTrack: Boolean) =
    mode != GlassMode.Solid && bubble && blur == 0f && blurredTrack

internal fun plateDiffusionDp(mode: GlassMode, loupe: Boolean, clarity: Float,
                              clearControl: Boolean, menu: Boolean,
                              navigationBlur: Float = 0f): Float {
    if (clearControl) return if (mode==GlassMode.Solid || !navigationBlur.isFinite()) 0f
        else navigationBlur.coerceIn(0f,MaxNavBlurDp)
    val base=diffusionDp(mode,loupe,clarity)
    return if (menu && base>0f) 1.65f + 1.24f*base else base
}

// A focused lens can already have zero blur. Continue recovering contrast
// through the last part of the control without another texture lookup.
internal fun definitionGain(clarity: Float): Float {
    val t = ((clarity - .45f) / .55f).coerceIn(0f, 1f)
    return t * t
}

internal data class Lighting(val tilt: GlassTilt?, val reduced: Boolean, val tint: Float)
internal val GlassLighting = compositionLocalOf { Lighting(null, false, 1f) }

/** Share one tilt subscription between all panes. Tint scales the adaptive scrim. */
@Composable
fun GlassEnvironment(
    tilt: GlassTilt? = null,
    reducedMotion: Boolean = false,
    tint: Float = 1f,
    content: @Composable () -> Unit
) {
    require(tint in 0f..1f)
    val lighting = remember(tilt, reducedMotion, tint) {
        Lighting(if (reducedMotion) null else tilt, reducedMotion, tint)
    }
    CompositionLocalProvider(GlassLighting provides lighting, content = content)
}

internal fun lightVector(input: Offset): Offset {
    val x = -.60f + input.x.coerceIn(-1f, 1f) * 1.6f
    val y = -.80f + input.y.coerceIn(-1f, 1f) * .57f
    return Offset(x, y) / sqrt(x*x + y*y)
}

/** Auto conserves shader work on Android low-RAM devices. Full preserves
 * all optical channels; Economy preserves geometry and the central sample
 * but opts out of chromatic ray sampling and caps general pane diffusion. */
enum class GlassRenderQuality { Auto, Full, Economy }
private val LocalRenderQuality = compositionLocalOf { GlassRenderQuality.Auto }
internal val LocalEconomyOptics = compositionLocalOf { false }

@Composable
fun GlassQuality(quality: GlassRenderQuality = GlassRenderQuality.Auto,
                 content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRenderQuality provides quality, content = content)
}

internal fun economyOptics(quality: GlassRenderQuality, lowRam: Boolean): Boolean =
    quality == GlassRenderQuality.Economy || (quality == GlassRenderQuality.Auto && lowRam)

internal fun qualityDiffusion(radius: Float, economy: Boolean, explicitControl: Boolean): Float =
    if (economy && !explicitControl) radius.coerceAtMost(5f) else radius

enum class GlassMode { Lens, Blur, Solid }

/** OS capability ceiling. A software canvas or GPU failure can further reduce quality. */
fun effectiveGlassMode(requested: GlassMode): GlassMode = chooseMode(requested, Build.VERSION.SDK_INT)

internal fun chooseMode(requested: GlassMode, sdk: Int) = when {
    sdk < 31 || requested == GlassMode.Solid -> GlassMode.Solid
    sdk < 33 || requested == GlassMode.Blur -> GlassMode.Blur
    else -> GlassMode.Lens
}

// Gaussian support plus the bilinear footprint. Only the colour rays
// need lateral travel beyond the crop. Keep the halo stable during a drag.
internal fun cropPaddingPx(blurPx: Float, density: Float, chromatic: Boolean): Int =
    ceil(3f * blurPx + if (chromatic) maxOf(1f, 2f * density) else 1f).toInt()

// Inside a scene its opaque background already covers the crop. At an
// edge we keep the fill, including when a fractional offset exposes a seam.
internal fun needsBackdropFill(offset: Offset, crop: IntSize, pad: Int, scene: IntSize): Boolean {
    val x = offset.x - pad
    val y = offset.y - pad
    return x < 0f || y < 0f || x + crop.width > scene.width || y + crop.height > scene.height
}

private class Backdrop(val layer: GraphicsLayer, val mode: GlassMode, val fill: Color) {
    var origin by mutableStateOf<Offset?>(null)
}
private val CurrentBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
internal fun hasNavLens() = CurrentBackdrop.current?.mode == GlassMode.Lens

/**
 * Give this scene a bounded size. Place every moving backdrop in scene and all
 * panes in controls. A single retained drawing layer is shared by the panes.
 * Each host isolates its overlays. A nested host can sample a separate local scene.
 */
@Composable
fun LiveGlassScene(
    modifier: Modifier = Modifier,
    mode: GlassMode = GlassMode.Lens,
    background: Color = Color.White,
    scene: @Composable BoxScope.() -> Unit,
    controls: @Composable BoxScope.() -> Unit
) {
    require(background.isSpecified && background.alpha == 1f)
    val context = LocalContext.current
    val requestedQuality = LocalRenderQuality.current
    val economy = remember(context, requestedQuality) {
        val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.isLowRamDevice == true
        economyOptics(requestedQuality, lowRam)
    }
    val quality = if (LocalView.current.isHardwareAccelerated) effectiveGlassMode(mode)
                  else GlassMode.Solid
    val backdrop = if (quality != GlassMode.Solid) {
        val layer = rememberGraphicsLayer()
        remember(layer, quality, background) { Backdrop(layer, quality, background) }
    } else null
    // Explicit Solid needs no scene recording, even for a menu. Keep
    // software menu sampling available for a requested glass mode.
    val solid = mode == GlassMode.Solid
    val frostSource = if (backdrop == null && !solid) remember { MenuBacking() } else null
    CompositionLocalProvider(LocalSolid provides solid, LocalEconomyOptics provides economy,
        LocalPrism provides (if (economy) 0f else LocalPrism.current)) {
        Box(modifier) {
            val capture = when {
                backdrop != null -> Modifier
                    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
                    .drawWithContent {
                        if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                            backdrop.layer.record { this@drawWithContent.drawContent() }
                            drawLayer(backdrop.layer)
                        } else drawContent()
                    }
                frostSource != null -> Modifier.sampleForMenu(frostSource)
                else -> Modifier
            }
            Box(Modifier.matchParentSize().then(capture).background(background), content = scene)
            CompositionLocalProvider(CurrentBackdrop provides backdrop, LocalMenuBacking provides frostSource) {
                controls()
            }
        }
    }
}

/**
 * A rounded plate that keeps foreground composables outside the filter.
 * Use unrotated, unscaled panes. Position by layout. Strength is in 0..1.
 * Pane touch observation never consumes child clicks, scrolls or long presses.
 */
@Composable
fun LiveGlassPane(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    radius: Dp = 28.dp,
    strength: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    GlassPlate(modifier, dark, radius, strength, 0f, content)
}

/**
 * A clear title plate by default. GlassHeaderBlur sets an independent
 * radius for the title and its controls. The glass responds to shared
 * motion, size and optical settings. Explicit Solid stays opaque.
 *
 * Place this in the controls of a LiveGlassScene. Content is drawn above
 * the glass, outside the shader, and is responsible for its own contrast.
 */
@Composable
fun LiquidGlassHeader(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    radius: Dp = 36.dp,
    content: @Composable BoxScope.() -> Unit = {}
) {
    HeaderPlate(modifier, dark, radius, content)
}

@Composable
internal fun GlassPlate(
    modifier: Modifier, dark: Boolean, radius: Dp, strength: Float,
    magnification: Float, content: @Composable BoxScope.() -> Unit,
    prism: State<Offset>? = null, navigation: Boolean = false,
    navigationTrack: Boolean = false,
    menu: Boolean = false,
    navMotion: State<Offset>? = null,
    navContour: State<Offset>? = null,
    button: Boolean = false,
    header: Boolean = false,
    trackWaist: State<NavWaist>? = null
) {
    val lighting = GlassLighting.current
    val clearControl = navigation || navigationTrack || button || header
    val loupe = magnification > 0f && !clearControl && !menu
    val clarity = if (clearControl) 1f else LocalClarity.current
    val definition = if (loupe) definitionGain(clarity) else 0f
    val solid = LocalSolid.current
    val style = LocalGlassControls.current
    val headerRadius = if (header || button) LocalHeaderBlur.current else null
    val top = header || headerRadius != null
    val requestedNavBlur = when {
        solid || menu -> 0f
        top -> headerRadius ?: 0f
        button -> if (style.shared) style.bubbleBlur else 0f
        navigation -> LocalBubbleBlur.current
        navigationTrack -> LocalNavBlur.current
        else -> 0f
    }
    require(radius.value.isFinite() && radius.value >= 0f && strength in 0f..1f)
    val backdrop = if (solid) null else CurrentBackdrop.current
    val mode = backdrop?.mode ?: GlassMode.Solid
    val baseBlur = plateDiffusionDp(mode, loupe, clarity, clearControl, menu, requestedNavBlur)
    val economy = LocalEconomyOptics.current
    val diffusion = qualityDiffusion(
        if (clearControl || mode == GlassMode.Solid) baseBlur
        else style.surfaceBlur(baseBlur, moving = loupe), economy, clearControl || menu)
    val program = if (mode == GlassMode.Lens && Build.VERSION.SDK_INT >= 33)
        remember { Lens.create() } else null
    val refraction = if (program == null) 0f else LocalRefraction.current
    val allowPrism = !solid && !lighting.reduced && !economy && LocalPrism.current > 0f &&
        LocalRefraction.current > 0f
    val samplePrism = prism != null && allowPrism && program != null
    val restoreSharp = restoreNavSource(mode, navigation, diffusion, navigation && LocalBlurredTrack.current)
    val skipSample = clearControl && program == null && diffusion <= 0f && !restoreSharp
    val plate = if (mode == GlassMode.Solid || skipSample) null else rememberGraphicsLayer()
    // The Gaussian depends on the radius and density, never the size of
    // the moving capsule. Keep one lazy effect across its size changes.
    val frost = if (plate != null && Build.VERSION.SDK_INT >= 31 && (!clearControl || diffusion > 0f)) {
        val sigma = (if (clearControl) diffusion else diffusion.coerceAtLeast(1f)) * LocalDensity.current.density
        remember(sigma) { lazy(LazyThreadSafetyMode.NONE) { Frost.filter(sigma) } }
    } else null
    var location by remember(backdrop) { mutableStateOf<Offset?>(null) }
    val shape = remember(radius) { RoundedCornerShape(radius) }
    val neutral = clearControl || menu
    val surface = if (neutral) {
        if (dark) Color(0xFF191919) else Color(0xFFFAFAFA)
    } else if (dark) Color(0xFF101723) else Color(0xFFF8FAFF)
    val fallback = when {
        solid && navigation -> if (dark) Color(0xFF404045) else Color(0xFFE4E5EA)
        solid && navigationTrack -> if (dark) Color(0xFF1C1C1E) else Color(0xFFF8F8FA)
        solid && button -> if (dark) Color(0xFF252528) else Color.White
        solid -> surface
        clearControl -> Color.Transparent
        else -> surface
    }
    val rim = remember(dark, clearControl) {
        if (clearControl) {
            // Only the outline separates clear glass from a white surface.
            Brush.linearGradient(listOf(Color.White.copy(.96f),Color.White.copy(.52f),
                Color.Black.copy(if(dark) .10f else .12f),Color.White.copy(.76f)))
        } else {
            val light = if (dark) 0.31f else 0.67f
            Brush.linearGradient(listOf(Color.White.copy(alpha = light),
                Color.White.copy(alpha = light * .14f), Color.Black.copy(alpha = .13f),
                Color.White.copy(alpha = light * .64f)))
        }
    }
    var down by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf(Offset.Zero) }
    val pressure = animateFloatAsState(if (down) 1f else 0f,
        if (lighting.reduced) snap() else spring(.84f,
            (if (down) 1050f else 440f) * style.speed * style.speed), label = "Glass glint")
    val observesPress = !lighting.reduced && !solid &&
        (header || (!clearControl && mode != GlassMode.Solid))
    val touch = if (!observesPress) Modifier else Modifier.pointerInput(Unit) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val finger = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.firstOrNull { it.pressed }
                    if (finger != null) point = finger.position
                    down = finger != null
                }
            }
        } finally { down = false }
    }
    // Elevation darkens transparent interiors on some renderers. A
    // hairline beneath the bevel gives depth without a full shape shadow.
    val edge = if (solid && clearControl) Modifier else if (!clearControl) Modifier.shadow(6.dp,shape,clip=false)
        else if (navigation) Modifier
        else Modifier.drawWithCache {
            val width=1.dp.toPx()
            val outline=Stroke(width)
            val start=Offset(width*.5f,width*.5f)
            val extent=androidx.compose.ui.geometry.Size((size.width-width).coerceAtLeast(0f),
                (size.height-width).coerceAtLeast(0f))
            val curve=CornerRadius(if (header) (radius.toPx()-width*.5f).coerceIn(0f, extent.minDimension*.5f)
                else extent.minDimension*.5f)
            onDrawBehind {
                drawRoundRect(if(dark) Color.White else Color.Black, start, extent, curve,
                    alpha=if (dark) .18f else .12f, style=outline)
            }
        }
    val border = when {
        !solid -> Modifier.border(.66.dp, rim, shape)
        navigation -> Modifier
        else -> Modifier.border(.65.dp, if (dark) Color(0xFF424245) else Color(0xFFDBDCE0), shape)
    }
    val material = if (trackWaist != null) modifier.navRail(trackWaist, dark, solid, rim,
        if (plate != null && !lighting.reduced) lighting else null)
        else modifier.then(edge).clip(shape).then(touch).then(border)
    Box(material) {
        val paint = if (plate == null || backdrop == null || Build.VERSION.SDK_INT < 31) {
            when {
                solid -> Modifier.background(fallback)
                clearControl -> Modifier
                menu -> Modifier.frostedMenu(dark, lighting.tint)
                else -> Modifier.background(fallback)
            }
        } else Modifier.onGloballyPositioned { location = it.positionInRoot() }
            .drawWithCache {
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                if (w <= 1 || h <= 1) return@drawWithCache onDrawBehind { drawRect(fallback) }
                val blur = diffusion.dp.toPx()
                val pad = cropPaddingPx(blur, density, samplePrism)
                val padded = IntSize(w + 2 * pad, h + 2 * pad)
                val ink = surface.copy(alpha = if (menu) (if (dark) .53f else .44f) + .16f * lighting.tint
                    else if (loupe) (.12f + .27f * lighting.tint) * (1f - .44f * definition)
                    else if (dark) .67f + .12f * lighting.tint else .55f + .18f * lighting.tint)
                val tint = if (clearControl) 0f else if (loupe) .20f * lighting.tint else lighting.tint
                // Resolve once for these optical parameters. The primary path
                // never allocates an unused blur fallback. Touch and tilt do not
                // change this cache, the recorded scene or the shader uniforms.
                val frame = if (program != null && Build.VERSION.SDK_INT >= 33)
                    Lens.Frame(size.width, size.height, radius.toPx(),
                        pad.toFloat(), density, strength, dark, blur, magnification, tint, navigation = neutral, definition = definition,
                        // The top row uses button optics with its own radius.
                        menu = menu, indicator = navigation, button = button || header,
                        navBlurPx = if (requestedNavBlur > 0f) blur else 0f, refraction = refraction,
                        shared = top || style.shared) else null
                // Choose exactly one uniform snapshot per draw. A changing
                // thumb width must not also rebuild an unused neutral effect.
                onDrawBehind {
                    val host = backdrop.origin
                    val pos = location
                    if (host == null || pos == null || !drawContext.canvas.nativeCanvas.isHardwareAccelerated
                        || backdrop.layer.size == IntSize.Zero) {
                        drawRect(fallback)
                    } else {
                        val offset = pos - host
                        val filter = if (program != null && frame != null && Build.VERSION.SDK_INT >= 33) {
                            // Only a moving cap or a transitioning panel supplies
                            // color motion. A stationary surface stays neutral.
                            val colorMotion = if (samplePrism) prism?.value ?: Offset.Zero else Offset.Zero
                            val drift = navMotion?.value?.x ?: 0f
                            val waist = trackWaist?.value
                            val active = if (waist != null && waist.inset > 0f) frame.copy(waist = waist)
                                else frame.withMotion(colorMotion, drift, lighting.reduced,
                                    navContour?.value ?: Offset.Zero,
                                    interactive = prism != null && (header || style.shared && (button || menu)))
                            program.filter(active)
                        } else null
                        // A plain blur must honour exactly the same radius, including
                        // the zero fast path. It must not paint a fallback tint.
                        if (filter == null && clearControl && blur <= 0f && !restoreSharp) return@onDrawBehind
                        // A null effect here copies the original (sharp) scene
                        // over the track. No zero-radius native filter is made.
                        plate.renderEffect = filter ?: frost?.value
                        plate.clip = true
                        val fillEdges = needsBackdropFill(offset, padded, pad, backdrop.layer.size)
                        plate.record(padded) {
                            if (fillEdges) drawRect(backdrop.fill)
                            translate(pad - offset.x, pad - offset.y) { drawLayer(backdrop.layer) }
                        }
                        translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(plate) }
                        if (filter == null && !clearControl) drawRect(ink)
                    }
                }
            }
        Box(Modifier.matchParentSize().then(paint))
        if (top && !solid && diffusion > 0f) {
            val alpha = headerVeil(diffusion,lighting.tint,LocalClarity.current,dark)
            if (alpha > 0f) Box(Modifier.matchParentSize().background(
                (if (dark) Color.Black else Color.White).copy(alpha=alpha)))
        }
        if (plate != null && !lighting.reduced && trackWaist == null) {
            // This separate render node owns the moving light. In particular,
            // a 50 Hz tilt stream does not rebuild the backdrop filter chain.
            Box(Modifier.matchParentSize().graphicsLayer().drawWithCache {
                val corner = CornerRadius(radius.toPx().coerceAtMost(size.minDimension * .5f))
                val reach = size.minDimension * if (loupe) .58f else 1.20f
                val flashRadius = 70.dp.toPx()
                val glint = Brush.radialGradient(
                    listOf(Color.White, Color.White.copy(alpha = .34f), Color.White.copy(alpha = 0f)),
                    center = Offset.Zero, radius = reach.coerceAtLeast(1f)
                )
                val flash = Brush.radialGradient(
                    listOf(Color.White, Color.White.copy(alpha = 0f)),
                    center = Offset.Zero, radius = flashRadius
                )
                val rimStroke = Stroke(1.65.dp.toPx())
                val spotStrength = if (loupe) .16f else if (dark) .04f else .11f
                val tapStrength = if (loupe) .16f else if (dark) .048f else .13f
                onDrawBehind {
                    val amount = pressure.value.coerceIn(0f, 1f)
                    val light = lightVector(lighting.tilt?.offset ?: Offset.Zero)
                    val spot = Offset(center.x + light.x * size.width * .48f,
                        center.y + light.y * size.height * .48f)
                    translate(spot.x, spot.y) {
                        if (!clearControl) drawCircle(glint, reach, Offset.Zero, alpha = spotStrength)
                        drawRoundRect(glint, -spot, size, corner, alpha = .82f, style = rimStroke)
                    }
                    if ((!clearControl || header) && amount > .001f) {
                        val hit = point
                        translate(hit.x, hit.y) {
                            if (!header) drawCircle(flash, flashRadius, Offset.Zero, alpha = amount * tapStrength)
                            drawRoundRect(flash, -hit, size, corner,
                                alpha = amount * .78f, style = rimStroke)
                        }
                    }
                }
            })
        }
        // A stationary header only reflects the press on its rim. Its
        // backdrop and foreground remain stable as the pressure settles.
        val pane = header || style.shared && !clearControl && !loupe && !menu
        val pressGain = if (pane) LocalPrism.current * LocalRefraction.current else 0f
        if (allowPrism && (prism != null || pressGain > 0f)) {
            // The same colored glints also work on a software canvas. Draw
            // under controls. NavInk handles tab refraction separately.
            val px = LocalDensity.current.density
            val glints = remember(px) { PrismGlints(px) }
            Box(Modifier.matchParentSize().graphicsLayer().drawWithCache {
                val corner = radius.toPx()
                val gain = when {
                    (navigation || button || header || menu) && program != null -> .25f
                    navigation || button || header || menu -> .60f
                    program == null -> 1f
                    else -> .68f
                }
                val inset = 1.9.dp.toPx()
                val interior = if ((navigation || button || menu || pane) && size.minDimension > 2f * inset) {
                    val r = (corner.coerceAtMost(size.minDimension * .5f) - inset).coerceAtLeast(0f)
                    Path().apply {
                        addRoundRect(RoundRect(inset, inset, size.width - inset,
                            size.height - inset, CornerRadius(r)))
                    }
                } else null
                onDrawBehind {
                    val vector = if (prism != null) prism.value * gain else {
                        val strength = pressure.value * pressGain
                        if (strength <= .001f) Offset.Zero else {
                            val dx = (point.x / size.width.coerceAtLeast(1f) - .5f) * 1.6f
                            val dy = (point.y / size.height.coerceAtLeast(1f) - .5f) * .6f - .55f
                            Offset(dx, dy) * strength
                        }
                    }
                    if (vector != Offset.Zero) {
                        if (interior == null) drawPrismGlints(glints, vector, corner)
                        else clipPath(interior, ClipOp.Difference) {
                            drawPrismGlints(glints, vector, corner)
                        }
                    }
                }
            })
        }
        content()
    }
}

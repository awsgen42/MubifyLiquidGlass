# Compose component guide

Use one `LiveGlassScene` per backdrop. Give it bounded dimensions and an opaque `background`. Put the content to be sampled, such as wallpaper or a scrolling list, in `scene`. Put glass overlays in `controls`. The overlays share one recording of the scene and never sample one another. A nested scene can capture its own backdrop.

## A controlled screen

The slider changes how far the navigation bubble stretches. The switch changes motion throughout the screen. The title and menu trigger share a blur radius, while the bar and moving bubble use separate radii. This example uses Compose Foundation.

```kotlin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import studio.mubilabs.glass.live.*

@Composable
fun GlassSettings() {
    val tabs = listOf("Work", "Personal")
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var stretch by rememberSaveable { mutableFloatStateOf(0.6f) }
    var reduced by rememberSaveable { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Rect.Zero) }

    GlassEnvironment(reducedMotion = reduced) {
        GlassControls(stretch = stretch, trackBlur = 5.dp, bubbleBlur = 0.dp) {
            LiveGlassScene(
                modifier = Modifier.fillMaxSize(),
                mode = GlassMode.Lens,
                background = Color.White,
                scene = {
                    val sky = Brush.verticalGradient(listOf(Color(0xFFD1E7FF), Color.White))
                    Column(Modifier.fillMaxSize().background(sky).safeDrawingPadding()
                        .padding(horizontal = 24.dp, vertical = 96.dp)) {
                        BasicText("Bubble stretch")
                        LiquidGlassSlider(
                            value = stretch,
                            onValueChange = { stretch = it },
                            modifier = Modifier.semantics { contentDescription = "Bubble stretch" }
                        )
                        LiquidGlassSwitchRow(reduced, { reduced = it }) {
                            BasicText("Reduce motion")
                        }
                    }
                },
                controls = {
                    GlassHeaderBlur(6.dp) {
                        Row(Modifier.statusBarsPadding().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassHeader(Modifier.weight(1f)) {
                                BasicText(tabs[selected], Modifier.padding(16.dp))
                            }
                            LiquidGlassButton(
                                onClick = { open = true },
                                modifier = Modifier.onGloballyPositioned {
                                    anchor = it.boundsInRoot()
                                }
                            ) { ink -> BasicText("Options", style = TextStyle(color = ink)) }
                        }
                    }
                    LiquidGlassNav(
                        labels = tabs,
                        selected = selected,
                        onSelect = { selected = it },
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .navigationBarsPadding().padding(16.dp)
                    ) { index, ink ->
                        Canvas(Modifier.size(16.dp)) {
                            if (index == 0) drawRect(ink) else drawCircle(ink)
                        }
                    }
                    LiquidGlassContextMenu(
                        expanded = open,
                        anchor = anchor,
                        items = listOf(GlassMenuAction("Reset stretch", { stretch = 0.6f })),
                        onDismissRequest = { open = false },
                        title = "Motion options"
                    )
                }
            )
        }
    }
}
```

## Choosing controls

| Component | Integration notes |
| --- | --- |
| `LiveGlassPane` | Rounded surface with a default 28 dp corner radius and `strength` from 0 to 1. Foreground content stays outside the filter. Position by layout and keep the pane unscaled and unrotated. |
| `LiquidGlassHeader` | Clear title plate with a default 36 dp corner radius. Add your own title, foreground color and optional click action. Allow space for press expansion. |
| `MorphingGlassLens` | Supply `shape` (`LensShape.Orb`, `Pill` or `Tile`) and `onClick`. The optional `onLongClick` overload supports a context action. Give the lens a bounded drag area. |
| `LiquidGlassButton`, `LiquidGlassIconButton` | Use the supplied foreground color. For an icon button, pass a localized `description` and keep the icon decorative. |
| `LiquidGlassToggleButton` | Pass `checked` and `onCheckedChange`. With `compact = true`, add a meaningful content description for icon-only content. |
| `LiquidGlassSwitch`, `LiquidGlassSwitchRow` | Both take `checked` and `onCheckedChange`. Label a standalone switch through semantics. A row exposes one switch target, so keep its label non-interactive. |
| `LiquidGlassSlider` | Supply a normalized `Float` from 0 to 1. Update state on every `onValueChange`. Use `onValueChangeFinished` for expensive persistence. Sliders and switches render their own tracks without a scene host. |
| `LiquidGlassNav` | Provide a nonempty label list, a valid selected index, and an icon for each tab. Use the supplied color in the 24 dp icon slot. Leave 16 dp above and below the bar for motion. Set `drawTrack = false` to supply your own base. |
| `ElasticSelector`, `NeutralSelector` | Text-only alternatives using the same `labels`, `selected` and `onSelect` contract. Pass `reducedMotion` directly to `ElasticSelector`. |
| `LiquidGlassContextMenu` | Use the trigger's `boundsInRoot()` in pixels. Keep the menu composed as the last overlay through dismissal. An enabled action requests dismissal before calling its `onClick`. `GlassMenuAction` also supports an icon, disabled state, divider and destructive styling. |

## Tuning

Wrap the relevant subtree in the following composables. Range checks reject invalid values. Convert a normalized slider to a blur radius with `(12f * value).dp`.

| Scope | Defaults and ranges |
| --- | --- |
| `GlassControls` | Shares width and height scales (each 1, range 0.8–1.2), stretch (0.6, range 0–1), speed (1, range 0.5–2), track blur (3 dp) and bubble blur (0 dp). The scales affect the material while preserving touch coordinates. |
| `GlassNavBlur` | Each radius accepts 0–12 dp. With no provider both radii start at zero. One argument sets both. Use `GlassNavBlur(5.dp, 0.dp)` inside `GlassControls` to override just the navigation strip. |
| `GlassNavMotion` | Overrides navigation stretch and speed locally using the same ranges as `GlassControls`. |
| `GlassHeaderBlur` | 0–12 dp. At zero the title stays clear. A positive radius permits a neutral tint adjusted by clarity. Wrap adjacent buttons in the same scope to match the title. |
| `GlassOptics` | `bending` and `refraction` each default to 1 and accept 0–1. They control shape deformation and displacement of sampled pixels respectively. |
| `GlassPrism`, `GlassClarity` | Each accepts 0–1. Prism highlights are off by default. Clarity defaults to 0.85. Higher values reduce diffusion on panes and lenses. |
| `GlassEnvironment` | Defaults to no tilt, motion enabled and `tint = 1f` (range 0–1). For sensor lighting, share one `rememberGlassTilt(enabled = !reduced)` through the `tilt` parameter. |

## Rendering and readability

`effectiveGlassMode(GlassMode.Lens)` reports the OS capability ceiling. Android 13+ supports shader refraction, Android 12 supports backdrop blur and Android 8–11 use fallback rendering. Hardware acceleration is required for live backdrop effects. Clear controls can remain transparent on fallback paths. Request `GlassMode.Solid` explicitly for opaque plates.

Pass `dark = true` to components on dark surfaces and choose contrasting colors for custom content. `glassAccent(dark)` returns the matching blue. Check text against the busiest part of a scrolling backdrop, test large fonts and screen reader labels, and expose a reduced-motion choice.

## Shared glass controls (0.22.0)

Mount inside `LiveGlassScene.controls`. The caller owns all state. Group actions are independent; page indicators select one index; steppers prevent values outside their inclusive range.

```kotlin
LiquidGlassActionGroup(listOf(
    GlassGroupAction("Favorite", onFavorite) { ink ->
        BasicText("♡", style = TextStyle(color = ink))
    },
    GlassGroupAction("More", onMore) { ink ->
        BasicText("⋯", style = TextStyle(color = ink))
    }
))
LiquidGlassPageIndicator(6, page, { page = it })
LiquidGlassStepper(quantity, { quantity = it }, range = 0..10)
```

All three accept `dark` and `reducedMotion`. The shared tray uses the existing navigation track optics; group contact and page movement respect shared motion settings. Use the same Android fallback modes as the rest of the library.

## Optical Engine 2.0 (0.23.0)

Wrap any `LiveGlassScene` in `GlassQuality(GlassRenderQuality.Auto)` (default), `Full`, or `Economy`. Auto uses Android's low-RAM flag. Economy limits chromatic shader samples and general pane diffusion, without changing explicit nav, bubble, header or menu blur. All public glass surfaces share the revised optical shader; Android 8–11 retain the solid fallback, Android 12 uses blur. No API migration is required.

## Stretch navigation and edge optics (0.24.0)

Use the existing `LiquidGlassNav` inside the controls of a `LiveGlassScene`. Keep 16 dp of free space above and below the bar so a parent clip cannot cut off the stretched lens. See the [three-tab example](../demo/src/main/kotlin/StretchPreview.kt) for a working layout with the center tab selected.

At default settings a held center lens is about 1.25 times the inner tab width and 1.11 times the bar height. Its top and bottom edges extend past the bar while the rail curves gently inward beneath it. At the ends the lens stays anchored to the outer cap. Use `GlassControls(stretch = 0f)` to suppress stretch or enable reduced motion to avoid the moving deformation. Navigation icons and labels keep their touch targets.

The surface shader estimates the ray displacement through a finite thickness of glass. Reflection increases at shallow angles. Dispersion separates existing color detail near the edge. Local slider, switch and toggle lenses estimate displacement directly from their tracks. Set `bubbleBlur = 0.dp` for a clear center and adjust `trackBlur` independently. Keep the scene opaque for edge-to-edge coverage.

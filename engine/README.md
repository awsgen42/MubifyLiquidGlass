# Mubify Render Engine V2 · Phase 06

MRE V2 Lab 06 by MubiLabs is an Android 8+ development build. Its application ID is `studio.mubilabs.mre.demo.v2phase06`. Phase 05 can stay installed. The downloads directory contains a build from the earlier series.

## Glass overlays

[Porto Luna](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/OverlayStudio.kt) combines four Compose components in one editing flow. The app draws the [harbor](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/HarborArt.kt) locally. All favorites, edits and Undo actions are local demo state.

| In the Overlays tab | What happens |
| --- | --- |
| Tap the sliders | [MreBottomSheet](mre/src/main/kotlin/studio/mubilabs/mre/MreBottomSheet.kt) opens. Drag or tap the handle to expand or collapse it. Drag down from the lower stop to close. The settings below the handle scroll independently. |
| Enable Grid shortcut | [MreFloatingToolbar](mre/src/main/kotlin/studio/mubilabs/mre/MreFeedback.kt) grows from four tools to five. The extra grid button toggles guide lines. The component accepts three to five actions and scrolls on narrow screens. |
| Tap the moon or star | Change lighting or toggle the favorite. [MreToast](mre/src/main/kotlin/studio/mubilabs/mre/MreFeedback.kt) offers Undo for the most recent toolbar change. The notice stays in the app and honors the accessibility timeout. |
| Tap the curved arrow on the toolbar | [MreDialog](mre/src/main/kotlin/studio/mubilabs/mre/MreModal.kt) asks for confirmation. Reset restores the composition and toolbar, preserving the favorite. Undo restores the previous edit. Resetting an unchanged scene shows the error variant. |
| Choose Light, Dark or AMOLED below the image | Change the lab theme. AMOLED uses a black page and dark glass. The icon in the header switches between light and dark. |
| Turn on Reduce motion | The sheet, dialog, toolbar and feedback skip animated transitions. Drag input remains available. |

The sheet uses 270 dp and 440 dp stops where space allows. It shrinks them in compact windows. `MreSheetMotion.landing` projects the vertical release velocity for 145 ms and caps its influence so a short flick from full height lands at the lower stop. The spring starts with the release velocity. Back, Escape and taps on the scrim request dismissal.

### Using a confirmation dialog

Keep the component in composition while changing `visible` so the exit animation can finish. The owner handles both dismissal and confirmation. The owner also supplies the previous value for Undo.

```kotlin
var ask by remember { mutableStateOf(false) }
var zoomed by rememberSaveable { mutableStateOf(false) }
MreButton("Reset view", onClick = { ask = true })
MreDialog(
    visible = ask,
    onDismissRequest = { ask = false },
    title = "Reset view?",
    text = "Return to the original framing.",
    confirmLabel = "Reset",
    onConfirm = { zoomed = false; ask = false }
)
```

For a repeated toast, advance `eventId` even if the message is unchanged. Set the message to null on dismissal. When the user taps Undo, the toast requests dismissal before invoking the action. A replacement notice may be installed by the action.

### Material and validation

The overlays use the [Canvas glass renderer](mre/src/main/kotlin/studio/mubilabs/mre/MenuGlass.kt) with a cached, reduced-resolution diffusion texture, a weighted nine-tap filter, a refractive mesh and a directional rim. Inline controls and modal windows map into the same `MreBackdrop` artwork. Beyond the shared image, the panel draws a tinted surface. Other apps and live screen pixels are never captured. Vulkan frame results belong to the earlier native controls.

The Android JVM tests exercise [drag and dismissal](mre-demo/src/test/kotlin/studio/mubilabs/mre/demo/OverlayStudioTest.kt), [sheet release decisions](mre-demo/src/test/kotlin/studio/mubilabs/mre/demo/SheetMotionTest.kt), and [timeout replacement and toolbar input](mre-demo/src/test/kotlin/studio/mubilabs/mre/demo/FeedbackTest.kt). Their images are produced from the activity and popup windows by Robolectric with native graphics. Hardware latency, device-specific insets and actual frame rates need physical hardware.

## Glass menus

| Try in the lake demo | Expected response |
| --- | --- |
| Tap the light selector | A checked dropdown opens. Choose Dawn, Day or Dusk to replace the shared artwork. |
| Hold the illustration or tap the three dots | The context menu opens near the press or overflow button. Mark a favorite, toggle grid lines, change the light or reset the scene. |
| Tap the info button | Toggle the title and crop in the popover. Done, Back or a tap outside closes the panel. Changes apply immediately. |
| Toggle Reduce motion | Menus open and close without the scale and fade transition. |
| Change the optics preset | Reopen a menu to inspect refraction at its edges and magnification inside. |

The scene changes are local to the demo. The favorite applies to this illustration across all light choices. Choose Reset scene in the context menu to clear it.

### Add a dropdown

Use the [menu components](mre/src/main/kotlin/studio/mubilabs/mre/MreMenus.kt) inside the same box as their trigger. The owner provides the expanded state and updates the selected index. Menu actions request dismissal before dispatching the selected index.

```kotlin
val choices = remember { listOf(MreMenuItem("Dawn"), MreMenuItem("Day"), MreMenuItem("Dusk")) }
var light by rememberSaveable { mutableIntStateOf(0) }
var open by remember { mutableStateOf(false) }
Box {
    MreButton(choices[light].label, onClick = { open = true })
    MreDropdownMenu(
        expanded = open, onDismissRequest = { open = false },
        items = choices, selectedIndex = light, onSelect = { light = it }
    )
}
```

For `MreContextMenu`, pass the press point as a physical pixel `IntOffset` relative to its parent. The [position provider](mre/src/main/kotlin/studio/mubilabs/mre/MenuPosition.kt) follows the layout direction, prefers space below the trigger and flips above when necessary. `MrePopover` accepts custom column content. Set `preferAbove = true` to open over the artwork when the trigger sits at the bottom of the scene. The panel still moves below if there is insufficient space above. See [MenuStudio](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/MenuStudio.kt) for long press, accessible overflow and live controls.

### Rendering scope

The menus use a focusable Compose Popup and a [Canvas material](mre/src/main/kotlin/studio/mubilabs/mre/MenuGlass.kt). Inside `MreBackdrop`, the panel maps its window position onto the supplied bitmap and viewport. It uses a small cached diffusion buffer and refractive mesh. Text, other views and other windows are excluded from sampling. Outside the shared viewport, a nearly opaque tint keeps the underlying controls from showing through the menu. The existing Vulkan controls remain accessible through the other demos. The offscreen Vulkan tests cover those controls, while the new popup interactions run in Android JVM tests.

## Glass controls

In **Controls**, switch between **Dawn**, **Day** and **Dusk**. The segment lens previews a drag. Release to commit a choice or cancel to keep the previous time. Drag **Zoom** to crop the landscape. Tap or hold the **Ridges** buttons to change the layer count from 1 to 7. Enable **Guide grid** to inspect the optical displacement at the edge of the selected segment. Reset restores the initial values.

The [scene](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/ControlStudio.kt) draws its own bitmap. A time, layer or grid change replaces the image. Zoom only updates the viewport. The glass surfaces use the existing MRE navigation, button, slider and switch renderers. Use **Patterns** or **Buttons** for the renderer comparison. Its figures apply to those demos only.

| Compose control | Input and behavior |
| --- | --- |
| [MreSegmentedControl](mre/src/main/kotlin/studio/mubilabs/mre/MreSegmentedControl.kt) | Two to five short labels, selected index and selection callback. Allow 48 dp per option plus 10 dp for the rail. Supports directional keys and mirrored drag. |
| [MreSlider](mre/src/main/kotlin/studio/mubilabs/mre/Controls.kt) | Normalized value from 0 to 1. The continuous API remains available. The overload with `steps = 9` has nine intermediate stops plus both endpoints. Keyboard and accessibility changes use the same stops. |
| [MreStepper](mre/src/main/kotlin/studio/mubilabs/mre/MreStepper.kt) | Integer value, inclusive range and positive step. Hold either button past the system long-press delay for repeats at 120 ms intervals. Arrow keys work when a button has focus. |
| [MreSwitch](mre/src/main/kotlin/studio/mubilabs/mre/MreSwitch.kt) | Toggle by tapping or sliding. Near the midpoint a recent flick can influence the landing by up to 17% of the track. A cancelled drag makes no request. |

```kotlin
var time by rememberSaveable { mutableIntStateOf(0) }
var layers by rememberSaveable { mutableIntStateOf(4) }
var zoom by rememberSaveable { mutableFloatStateOf(.3f) }
var grid by rememberSaveable { mutableStateOf(false) }
Column {
    MreSegmentedControl(listOf("Dawn", "Day", "Dusk"), time, { time = it })
    MreSlider(zoom, { zoom = it }, "Scene zoom", steps = 9)
    MreStepper(layers, { layers = it }, "Ridges", range = 1..7)
    MreSwitch(grid, { grid = it }, "Guide grid")
}
```

Wrap the content in `MreBackdrop` to refract a shared image. The host owns the selected values. Provide dark mode, reduced motion and backend preferences using the same parameters as the other controls.

## LiquidLens navigation

1. Open **Patterns** and select a count from **2** through **5**. Reducing the count keeps the current selection when possible, then clamps to the last remaining destination.
2. Hold the lens, slide between tabs and release. The label selection commits on lift. Pull past either end to see the lens compress. Drag vertically to scroll the page or cancel the touch to keep the previous selection.
3. Turn on **Grid** to inspect refraction. Open **Journal** to scroll behind the lens, then compare **Canvas** with **Vulkan** on a supported phone.
4. Try **Reduce motion** for immediate position changes. Reset restores three tabs with Search selected.

Use [MreNavigation](mre/src/main/kotlin/studio/mubilabs/mre/Controls.kt) with two to five labels and a valid selected index. Give each destination at least 48 dp plus 10 dp total horizontal rail padding. Keep the selected index in the host and update it in `onSelect`. The demo uses **Home**, **Search**, **Profile**, **Saved** and **Inbox**. The sample below uses the host's icon composable.

```kotlin
val tabs = listOf("Home", "Search", "Profile", "Saved", "Inbox")
var selected by rememberSaveable { mutableIntStateOf(1) }
MreNavigation(tabs, selected, onSelect = { selected = it }) { index, ink ->
    Symbol(tabs[index], ink)
}
```

The native frame still has 32 floats. Lens coordinates are normalized by the actual count. Excess travel drives a bounded spring that narrows the lens and tilts its rim while keeping selection inside the rail. Release projects up to 0.36 of one tab based on recent velocity. A stationary hold skips duplicate updates. Rebuild Kotlin and native libraries together because the internal JNI signatures changed.

## Glass buttons

Open **Buttons**. Hold **Next scene** and watch the contour lines through the glass. Release it to move from Blue hour to Sunward to Afterglow. Tap the heart to mark a scene as a favorite for this demo session. Drag the image under the buttons to inspect their edges. Try **Clear** and **Vivid** to compare the same artwork with different optics.

<img width="265" src="previews/phase07-buttons.png" alt="Blue hour with a refractive Next scene button and heart"> <img width="265" src="previews/phase07-afterglow.png" alt="Afterglow in dark mode with two saved scenes">

The screenshots show the Canvas fallback in Robolectric. The [button components](mre/src/main/kotlin/studio/mubilabs/mre/MreButton.kt) use a native pressure spring, a stationary Compose label or icon and a transparent optical layer. A centered tap produces a short radial color split. A sustained press settles with the glass raised. A cancelled press returns to rest without invoking the action. Reduce motion keeps the controls interactive and removes the spring motion.

```kotlin
var saved by rememberSaveable { mutableStateOf(false) }
MreBackdrop(bitmap = artwork, modifier = Modifier.fillMaxWidth().height(220.dp)) {
    Row(Modifier.align(Alignment.Center)) {
        MreButton(label = "Next scene", onClick = onNext)
        MreIconButton(
            contentDescription = if (saved) "Remove favorite" else "Add favorite",
            onClick = { saved = !saved }
        ) { ink ->
            HeartIcon(filled = saved, color = ink)
        }
    }
}
```

The host provides `artwork`, `onNext` and `HeartIcon`. The controls use 60 dp of layout height with a 44 dp resting glass surface. The extra space accommodates expansion without moving neighboring hit targets. See [Actions](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Actions.kt) for the complete demo. Each control accepts a Compose interaction source and reports its own renderer and frame callbacks.

## Glass switch

In **Journal** or **Photo**, drag **Auto pan** to the right. Swipe the image to stop the movement. In **Patterns**, turn on **Grid** and switch from **Clear** to **Vivid**. Look at the grid lines through the switch, the slider thumb and the Search lens. Drag a control to see the color split and stretch. **Natural** restores the default settings.

<img width="265" src="previews/phase06-journal.png" alt="Journal with Auto pan, zoom and glass navigation"> <img width="265" src="previews/phase06-vivid.png" alt="Vivid preset bending the grid underneath all three controls">

Robolectric captures using the Canvas fallback. Device results depend on the selected backend.

[MreSwitch](mre/src/main/kotlin/studio/mubilabs/mre/MreSwitch.kt) accepts a Boolean state. A drag previews intermediate positions. The midpoint and recent horizontal velocity determine the destination. A tap toggles once, a cancelled gesture returns to the previous value, and vertical swipes can scroll the parent. It supports right-to-left layouts, switch accessibility actions, Space, Enter and directional keys.

```kotlin
var autoPan by rememberSaveable { mutableStateOf(false) }

MreScrollingBackdrop(
    bitmap = artwork,
    modifier = Modifier.fillMaxWidth().height(300.dp),
    autoPan = autoPan,
    onManualPan = { autoPan = false }
) {
    MreSwitch(
        checked = autoPan,
        onCheckedChange = { autoPan = it },
        label = "Auto pan",
        modifier = Modifier.align(Alignment.TopEnd)
    )
}
```

The optional trailing composable displays a label next to the switch. See [StageSwitch](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Stage.kt) for the labeled version. Like the slider, the switch samples its nearest MRE backdrop. On a plain surface it still bends the track.

## Tune the glass

The **Optics** panel lets you adjust each effect from 0% to 150% on both Vulkan and Canvas. Changes reach all five controls even when the springs are at rest.

| Control | What changes | Clear | Natural | Vivid |
| --- | --- | ---: | ---: | ---: |
| Bend | Edge refraction and rail bending | 35% | 100% | 134% |
| Lens | Magnification inside the lens, independent of scene zoom | 25% | 100% | 130% |
| RGB | Color separation during motion | 0% | 100% | 150% |
| Stretch | Elastic shape during a hold or swipe | 65% | 100% | 124% |

**Reduce motion** suppresses RGB and Stretch. In Compose, scope [MreOptics](mre/src/main/kotlin/studio/mubilabs/mre/MreOptics.kt) to the controls you want to tune. Each gain accepts 0f through 1.5f and defaults to 1f.

```kotlin
CompositionLocalProvider(
    LocalMreOptics provides MreOptics(
        refraction = 1.2f, magnification = 1f, prism = 0.8f, stretch = 1.1f
    )
) {
    // Place MRE buttons, switches, navigation and sliders here.
}
```

## Try the optics

**Journal** starts with a mountain sunrise. Swipe the artwork vertically to move its captions, contours and panels behind the three controls. The slider changes the zoom. **Auto pan** moves the scene until you pause or drag the background. Enabling Reduce motion stops the automatic movement.

**Photo** opens the system picker. Drag to pan a selected image and use the slider for zoom. Selecting Photo again opens the picker for a replacement. The app decodes the selected photo locally with EXIF orientation correction, limits its long edge to 1,440 pixels and holds it in memory for the current scene. It requests no broad media permission. Changing scenes or recreating the activity clears the photo.

Choose **Patterns** and turn on **Grid**. Hold Search, drag toward Home and then reverse direction. Watch the grid at each end of the lens and the inward bend of the rail. Move the slider across the vertical lines. Turning off **Grid** restores the artwork and ruler. Each tab selects a different palette.

<img src="previews/phase03-grid.png" width="440" alt="Two navigation and two slider captures. Straight lines magnify through each lens and curve toward its edges when background sampling is enabled.">

Offscreen Vulkan captures on Mesa lavapipe. Each pair shows the same grid with background sampling disabled and enabled. Both frames in each pair use Vulkan. The Compose text and icons are separate.

## Measure your phone

1. Turn off **Reduce motion** and tap **Compare Vulkan and Canvas**. Keep the app in the foreground. The demo waits for every measured control to confirm its backend. An unavailable Vulkan surface interrupts the comparison.
2. Each pass has a one-second warmup and five seconds of the same timed gestures. In Buttons the two presses alternate every half second without invoking the actions. In the other tabs the switch changes state every half second alongside the navbar and slider. The sequence runs Vulkan first, then Canvas. Both passes use a timed sweep independent of the live switch setting. The app restores the original controls after the run or cancellation.
3. **Window FPS** counts Android window frame reports within the measured interval. **P95** is the 95th percentile of the time between those frame timestamps. A tilde flags missed reports. Repeat the test if reports are missing.
4. The separate control rates count TextureView updates for Vulkan and draw callbacks for Canvas. These are update rates. They cannot measure display scanout or GPU execution time. A stationary control can update less often than its window. Idle values clear automatically. On a software-only host the comparison is disabled.

The **Reduce motion** and **Vulkan rendering** settings use Canvas switches. They stay available if a Vulkan surface fails. The FPS panel measures only the controls on the artwork. Reset and theme buttons use Canvas to avoid allocating additional Vulkan surfaces.

Compare builds on the same screen, refresh setting and power mode. A debug build carries overhead and one pair of runs cannot establish a general performance ranking.

## Scroll a shared backdrop

Use [MreScrollingBackdrop](mre/src/main/kotlin/studio/mubilabs/mre/ScrollingBackdrop.kt) to move an opaque ARGB_8888 image behind fixed glass controls. It fits the image without stretching it and forwards excess scroll distance to the parent. The visible image and optical projections use the same normalized crop. Scrolling and zooming reuse the GPU texture. The demo supplies a pre-rendered illustrated journal or your chosen photo. It does not capture the screen or unrelated Compose views.

```kotlin
MreScrollingBackdrop(
    bitmap = artwork,
    modifier = Modifier.fillMaxWidth().height(300.dp),
    zoom = 1f + level * 0.85f,
    autoPan = playing && !reducedMotion,
    onManualPan = { playing = false }
) {
    Column(Modifier.align(Alignment.BottomCenter)) {
        MreSlider(level, { level = it }, "Zoom", reducedMotion = reducedMotion)
        MreNavigation(labels, tab, { tab = it }, reducedMotion = reducedMotion) { i, color ->
            TabIcon(i, color)
        }
    }
}
```

The app supplies the bitmap, state and icons. The optional sweep argument (0 to 1) drives the longer axis for matched timing runs. See [LiveStage](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/Stage.kt) for a working example.

## Reuse a backdrop

Pass an opaque software ARGB_8888 bitmap to [MreBackdrop](mre/src/main/kotlin/studio/mubilabs/mre/Backdrop.kt). It draws the background and shares that same image with its descendant glass controls. Keep the bitmap immutable during use and supply a new instance when the image changes. A normalized viewport can move or zoom the image without uploading it again.

```kotlin
MreBackdrop(bitmap = artwork, modifier = Modifier.fillMaxWidth()) {
    Column {
        MreNavigation(
            labels = listOf("Home", "Search", "Profile"),
            selectedIndex = tab, onSelect = { tab = it },
            preferVulkan = useVulkan
        ) { index, color -> TabIcon(index, color) }
        MreSlider(
            value = level, onValueChange = { level = it },
            label = "Intensity", preferVulkan = useVulkan
        )
    }
}
```

The host supplies the artwork, state and TabIcon composable. The renderer samples the backdrop layer, excluding labels, icons, arbitrary sibling views and other windows. Without a backdrop the shapes, highlights and shadows still render.

## Implementation

- [Motion](mre/src/main/cpp/mre.cpp) integrates the springs and a short-lived directional response. Reversals preserve the stretch while highlights change direction. Motion dispersion reaches zero at rest.
- [Surface](mre/src/main/kotlin/studio/mubilabs/mre/VulkanSurface.kt) coalesces the latest bitmap reference and 96 bytes of frame parameters together. Each control owns a worker. Its Vulkan label requires a successful present and a texture update.
- [Vulkan](mre/src/main/cpp/vulkan.cpp) reuses the sampled image and stages changed pixels into a fenced upload buffer. Each slot releases staging buffers of 4 MiB or larger after twelve idle reuses with a signalled fence. The sampled texture stays resident. The [fragment shader](mre/src/main/shaders/mre.frag) samples the actual art through a curved bevel, magnifies the center and separates red and blue samples during motion. Specular highlights follow the deformed normal.
- [Canvas](mre/src/main/kotlin/studio/mubilabs/mre/Render.kt) approximates the optical projection with a clipped bitmap mesh. A failed Vulkan surface falls back independently. Android may accelerate Canvas on the GPU.
- [Frame meter](mre-demo/src/main/kotlin/studio/mubilabs/mre/demo/FpsPanel.kt) reads Android FrameMetrics on a worker, rejects stale reports and keeps separate per-control counters.

## Build and verify

From the repository root use JDK 17, SDK 35 and NDK 27.3.13750724. Gradle compiles the shaders with the NDK tools and embeds them for arm64-v8a, armeabi-v7a, x86 and x86_64.

```sh
./gradlew -p engine :mre-demo:assembleDebug
```

On Linux with a C++20 compiler, a Vulkan loader and an ICD, run

```sh
cd engine
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.3.13750724"
bash scripts/test-host.sh
bash scripts/test-vulkan.sh
../gradlew :mre-demo:testDebugUnitTest -PmreTestLib="$PWD/build/host/libmre_phase02.so"
```

The existing native library filenames are retained. The host tests cover motion, JNI, the Compose fallback and frame statistics. The offscreen suite renders 95 frames and checks backdrop sampling, magnification, edge bending and motion dispersion on all five controls. Android swapchain behavior, driver performance and actual refresh rates require device testing.

[MIT](../LICENSE) · MubiLabs
